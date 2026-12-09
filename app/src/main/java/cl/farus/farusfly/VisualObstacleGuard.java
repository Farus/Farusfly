package cl.farus.farusfly;

import android.graphics.Bitmap;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.TextureView;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.components.containers.Category;
import com.google.mediapipe.tasks.components.containers.Detection;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector;
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetectorResult;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

/** Local COCO object detection for visual assistance only; never controls aircraft flight. */
public final class VisualObstacleGuard {
    public interface StatusListener { void onStatus(String message, boolean alert); }

    private static final long FRAME_INTERVAL_MS = 300;
    private static final long ERROR_RETRY_MS = 1200;
    private static final int MAX_FRAME_DIMENSION = 640;
    static final String MODEL_ASSET = "efficientdet_lite2_int8.tflite";
    private static final long SIDE_MEMORY_MS = 3500L;
    private static final int VEGETATION_SAMPLE_WIDTH = 176;
    private static final RectF CENTRAL_ZONE = new RectF(0.25f, 0.25f, 0.75f, 0.75f);

    private final TextureView preview;
    private final ObstacleOverlayView overlay;
    private final BooleanSupplier hasRecentFrame;
    private final StatusListener status;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicLong generation = new AtomicLong();
    private final AtomicBoolean inferenceBusy = new AtomicBoolean(false);
    private final ExecutorService inferenceExecutor = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "FarusFly-object-detection");
        thread.setDaemon(true);
        return thread;
    });
    private final Runnable frameTask = this::analyzeFrame;
    private volatile ObjectDetector detector;
    private volatile boolean running;
    private int framesAnalyzed;
    private int uniformSurfaceFrames;
    private int vegetationAlertFrames;
    private volatile HazardSink hazardSink;
    private final VisualTargetTracker targetTracker = new VisualTargetTracker();
    private final VisualSideMemory sideMemory = new VisualSideMemory(SIDE_MEMORY_MS);
    private int selectedTrackId = -1;

    private static final class FrameAppearance {
        final boolean lowTexture;
        final boolean leftSideCue;
        final boolean rightSideCue;

        FrameAppearance(boolean lowTexture, boolean leftSideCue, boolean rightSideCue) {
            this.lowTexture = lowTexture;
            this.leftSideCue = leftSideCue;
            this.rightSideCue = rightSideCue;
        }
    }

    public VisualObstacleGuard(TextureView preview, ObstacleOverlayView overlay,
                               BooleanSupplier hasRecentFrame, StatusListener status) {
        this.preview = preview;
        this.overlay = overlay;
        this.hasRecentFrame = hasRecentFrame;
        this.status = status;
        overlay.setTargetSelectionListener(this::selectTarget);
    }

    /** Optional evidence sink. Recording failures never affect the visual alerts. */
    public void setHazardSink(HazardSink sink) {
        this.hazardSink = sink;
    }

    public void start() {
        if (running) return;
        running = true;
        long token = generation.incrementAndGet();
        framesAnalyzed = 0;
        uniformSurfaceFrames = 0;
        vegetationAlertFrames = 0;
        targetTracker.reset();
        sideMemory.reset();
        selectedTrackId = -1;
        overlay.setSelectedTrackId(-1);
        overlay.setSideMemory(false, false);
        status.onStatus("IA local: cargando EfficientDet-Lite2…", false);
        inferenceExecutor.execute(() -> initializeDetector(token));
    }

    private void initializeDetector(long token) {
        ObjectDetector loaded;
        try {
            BaseOptions baseOptions = BaseOptions.builder()
                    .setModelAssetPath(MODEL_ASSET)
                    .build();
            ObjectDetector.ObjectDetectorOptions options =
                    ObjectDetector.ObjectDetectorOptions.builder()
                            .setBaseOptions(baseOptions)
                            .setRunningMode(RunningMode.IMAGE)
                            .setScoreThreshold(0.40f)
                            .setMaxResults(5)
                            .build();
            loaded = ObjectDetector.createFromOptions(
                    preview.getContext().getApplicationContext(), options);
        } catch (Exception | LinkageError error) {
            String message = "IA Lite2 no pudo abrir el modelo local ("
                    + error.getClass().getSimpleName() + ").";
            main.post(() -> {
                if (isCurrent(token)) status.onStatus(message, false);
            });
            return;
        }

        if (!isCurrent(token)) {
            loaded.close();
            return;
        }
        detector = loaded;
        main.post(() -> {
            if (!isCurrent(token) || detector != loaded) return;
            status.onStatus("IA Lite2 lista. Toca una caja PERSONA, BICICLETA o MOTOCICLETA "
                    + "para seguimiento visual. También estima vegetación y ramas por color y textura; "
                    + "no controla el dron.", false);
            main.post(frameTask);
        });
    }

    public void stop() {
        running = false;
        uniformSurfaceFrames = 0;
        vegetationAlertFrames = 0;
        targetTracker.reset();
        sideMemory.reset();
        selectedTrackId = -1;
        overlay.setSelectedTrackId(-1);
        overlay.setSideMemory(false, false);
        generation.incrementAndGet();
        main.removeCallbacks(frameTask);
        ObjectDetector previous = detector;
        detector = null;
        if (previous != null) {
            try { inferenceExecutor.execute(previous::close); }
            catch (RuntimeException ignored) { previous.close(); }
        }
        overlay.setDetections(Collections.emptyList(), false);
        status.onStatus("IA pausada.", false);
    }

    private boolean isCurrent(long token) {
        return running && generation.get() == token;
    }

    private void analyzeFrame() {
        ObjectDetector current = detector;
        long token = generation.get();
        if (!running) return;
        if (current == null) {
            main.postDelayed(frameTask, FRAME_INTERVAL_MS);
            return;
        }

        int width = preview.getWidth();
        int height = preview.getHeight();
        if (!hasRecentFrame.getAsBoolean() || !preview.isAvailable() || width <= 0 || height <= 0) {
            clearAndRetry("IA en espera de imagen DJI en vivo.", FRAME_INTERVAL_MS);
            return;
        }

        float scale = Math.min(1f, MAX_FRAME_DIMENSION / (float) Math.max(width, height));
        Bitmap frame;
        try {
            frame = preview.getBitmap(Math.max(1, Math.round(width * scale)),
                    Math.max(1, Math.round(height * scale)));
        } catch (RuntimeException error) {
            clearAndRetry("IA: no se pudo leer el cuadro ("
                    + error.getClass().getSimpleName() + ").", ERROR_RETRY_MS);
            return;
        }
        if (frame == null) {
            clearAndRetry("IA: la vista DJI aún no entrega un cuadro.", FRAME_INTERVAL_MS);
            return;
        }

        if (!inferenceBusy.compareAndSet(false, true)) {
            frame.recycle();
            main.postDelayed(frameTask, FRAME_INTERVAL_MS);
            return;
        }
        inferenceExecutor.execute(() -> {
            try {
                if (!isCurrent(token) || detector != current) return;
                ObjectDetectorResult result = current.detect(new BitmapImageBuilder(frame).build());
                int frameWidth = frame.getWidth();
                int frameHeight = frame.getHeight();
                FrameAppearance appearance = analyzeFrameAppearance(frame);
                VegetationEstimator.Result vegetation = estimateVegetation(frame);
                main.post(() -> {
                    if (!isCurrent(token) || detector != current) return;
                    showDetections(result, frameWidth, frameHeight, appearance, vegetation);
                    main.postDelayed(frameTask, FRAME_INTERVAL_MS);
                });
            } catch (Exception | LinkageError error) {
                String message = "IA Lite2: error al analizar el cuadro ("
                        + error.getClass().getSimpleName() + ").";
                main.post(() -> {
                    if (!isCurrent(token) || detector != current) return;
                    clearAndRetry(message, ERROR_RETRY_MS);
                });
            } finally {
                frame.recycle();
                inferenceBusy.set(false);
            }
        });
    }

    private void showDetections(ObjectDetectorResult result, int width, int height,
                                FrameAppearance appearance,
                                VegetationEstimator.Result vegetation) {
        List<ObstacleOverlayView.Detection> detections = new ArrayList<>();
        List<VisualTargetTracker.Candidate> targetCandidates = new ArrayList<>();
        List<Integer> targetDetectionIndexes = new ArrayList<>();
        List<RectF> normalizedBoxes = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        List<Float> confidences = new ArrayList<>();
        Set<String> classes = new LinkedHashSet<>();
        float largestObjectHeight = 0f;
        float largestObjectCoverage = 0f;
        String largestObjectLabel = "OBJETO";
        if (appearance.lowTexture) uniformSurfaceFrames++;
        else uniformSurfaceFrames = 0;
        boolean uniformSurfaceAlert = uniformSurfaceFrames >= 2;
        if (vegetation.level() == VegetationEstimator.LEVEL_ALERT) vegetationAlertFrames++;
        else vegetationAlertFrames = 0;
        boolean vegetationAlert = vegetationAlertFrames >= 2;
        for (Detection object : result.detections()) {
            RectF box = object.boundingBox();
            RectF normalized = new RectF(box.left / (float) width, box.top / (float) height,
                    box.right / (float) width, box.bottom / (float) height);
            if (!normalized.intersect(0f, 0f, 1f, 1f)) continue;

            Category category = object.categories().isEmpty() ? null : object.categories().get(0);
            String rawLabel = category == null ? "" : category.categoryName();
            if (rawLabel == null || rawLabel.trim().isEmpty()) rawLabel = "OBJETO COCO";
            float confidence = category == null ? 0f : category.score();
            String label = spanishLabel(rawLabel);
            classes.add(label);
            largestObjectHeight = Math.max(largestObjectHeight, normalized.height());
            float coverage = normalized.width() * normalized.height();
            if (coverage > largestObjectCoverage) {
                largestObjectCoverage = coverage;
                largestObjectLabel = label;
            }
            int detectionIndex = normalizedBoxes.size();
            normalizedBoxes.add(normalized);
            labels.add(label);
            confidences.add(confidence);
            if (VisualTargetTracker.isTrackable(label)) {
                targetDetectionIndexes.add(detectionIndex);
                targetCandidates.add(new VisualTargetTracker.Candidate(label,
                        normalized.left, normalized.top, normalized.right, normalized.bottom));
            }
        }

        boolean leftSideCue = appearance.leftSideCue;
        boolean rightSideCue = appearance.rightSideCue;
        for (RectF box : normalizedBoxes) {
            if (box.left <= 0.28f) leftSideCue = true;
            if (box.right >= 0.72f) rightSideCue = true;
        }
        VisualSideMemory.Snapshot sideSnapshot = sideMemory.observe(
                SystemClock.elapsedRealtime(), leftSideCue, rightSideCue);
        overlay.setSideMemory(sideSnapshot.left, sideSnapshot.right);

        int[] trackIds = new int[normalizedBoxes.size()];
        List<VisualTargetTracker.Match> matches = targetTracker.update(targetCandidates);
        for (VisualTargetTracker.Match match : matches) {
            int detectionIndex = targetDetectionIndexes.get(match.candidateIndex);
            trackIds[detectionIndex] = match.trackId;
        }
        boolean selectedVisible = false;
        String selectedLabel = "OBJETIVO";
        for (int index = 0; index < normalizedBoxes.size(); index++) {
            int trackId = trackIds[index];
            String label = labels.get(index);
            String tag = String.format(Locale.ROOT, "%s%s %.0f%%", label,
                    trackId > 0 ? " #" + trackId : "", confidences.get(index) * 100f);
            detections.add(new ObstacleOverlayView.Detection(normalizedBoxes.get(index), tag,
                    trackId, trackId > 0));
            if (trackId > 0 && trackId == selectedTrackId) {
                selectedVisible = true;
                selectedLabel = label;
            }
        }
        boolean selectionExpired = selectedTrackId > 0 && !targetTracker.containsTrack(selectedTrackId);
        boolean selectedTemporarilyLost = selectedTrackId > 0 && !selectedVisible && !selectionExpired;
        if (selectionExpired) {
            selectedTrackId = -1;
            overlay.setSelectedTrackId(-1);
        }

        boolean largeObjectAlert = largestObjectCoverage >= 0.55f;
        List<ObstacleOverlayView.Detection> overlayDetections = new ArrayList<>(detections);
        if (uniformSurfaceAlert) {
            overlayDetections.add(new ObstacleOverlayView.Detection(
                    new RectF(0f, 0f, 1f, 1f), "SUPERFICIE SIN TEXTURA"));
        }
        if (vegetation.hasRegion() && vegetation.right > vegetation.left
                && vegetation.bottom > vegetation.top) {
            overlayDetections.add(new ObstacleOverlayView.Detection(
                    new RectF(vegetation.left, vegetation.top,
                            vegetation.right, vegetation.bottom), vegetation.tag));
        }
        boolean alert = overlay.setDetections(overlayDetections, true)
                || largeObjectAlert || uniformSurfaceAlert || vegetationAlert
                || selectedTemporarilyLost || selectionExpired;
        emitHazards(normalizedBoxes, labels, confidences, largeObjectAlert, largestObjectLabel,
                largestObjectCoverage, uniformSurfaceAlert, vegetation);
        framesAnalyzed++;
        String summary;
        boolean vegetationSummaryUsed = false;
        if (selectionExpired) {
            summary = "SEGUIMIENTO VISUAL PERDIDO. Mantén el vuelo manual y toca nuevamente el objetivo.";
        } else if (selectedTemporarilyLost) {
            summary = "OBJETIVO #" + selectedTrackId
                    + " temporalmente oculto; buscando en cuadros siguientes. Mantén el vuelo manual.";
        } else if (selectedVisible) {
            summary = "SEGUIMIENTO VISUAL #" + selectedTrackId + ": " + selectedLabel
                    + " localizado. La caja no envía órdenes de vuelo.";
        } else if (uniformSurfaceAlert) {
            summary = "ALERTA PREVENTIVA: imagen casi completa sin textura; posible pared u otra superficie. "
                    + "Reduce el avance y toma control manual.";
        } else if (largeObjectAlert) {
            summary = String.format(Locale.ROOT,
                    "ALERTA PREVENTIVA: %s ocupa %.0f%% del encuadre. Reduce el avance y maniobra manualmente.",
                    largestObjectLabel, largestObjectCoverage * 100f);
        } else if (vegetation.hasRegion()) {
            summary = vegetation.detail;
            vegetationSummaryUsed = true;
        } else if (alert) {
            summary = "ALERTA VISUAL: " + String.join(", ", classes)
                    + " cruza la zona central; reduce el avance y maniobra manualmente.";
        } else if (detections.isEmpty()) {
            summary = "IA Lite2: no encontró una clase COCO clara en este cuadro.";
        } else {
            summary = "IA Lite2: " + String.join(", ", classes)
                    + " · " + detections.size() + " detección(es).";
        }
        if (!detections.isEmpty()) {
            summary += String.format(Locale.ROOT, " Tamaño aparente %.0f%% del cuadro.",
                    largestObjectHeight * 100f);
        }
        if (!vegetationSummaryUsed && vegetation.hasRegion()) {
            summary += " " + vegetation.detail;
        }
        summary += " Sin distancia validada ni frenado automático; vegetación y ramas se estiman"
                + " por color y textura, no con un modelo entrenado.";
        if (!sideSnapshot.sides().isEmpty()) {
            summary += " Recordatorio reciente: revisa el lado " + sideSnapshot.sides()
                    + "; puede ser textura u objeto y no cubre lo que está fuera de cámara.";
        }
        status.onStatus(summary, alert);
    }

    /**
     * Turns the current advisory state into structured evidence. It never throws and
     * never influences the alert: if the sink fails, the preview continues normally.
     */
    private void emitHazards(List<RectF> boxes, List<String> labels, List<Float> confidences,
                             boolean largeObjectAlert, String largeObjectLabel,
                             float largestObjectCoverage, boolean uniformSurfaceAlert,
                             VegetationEstimator.Result vegetation) {
        HazardSink sink = hazardSink;
        if (sink == null) return;
        try {
            long now = System.currentTimeMillis();
            List<HazardEvent> events = new ArrayList<>();
            for (int index = 0; index < boxes.size(); index++) {
                RectF box = boxes.get(index);
                if (!RectF.intersects(box, CENTRAL_ZONE)) continue;
                events.add(new HazardEvent(now, HazardEvent.SOURCE_COCO, labels.get(index),
                        confidences.get(index), box.left, box.top, box.right, box.bottom,
                        "deteccion en zona central"));
            }
            if (uniformSurfaceAlert) {
                events.add(new HazardEvent(now, HazardEvent.SOURCE_UNIFORM_SURFACE,
                        "sin_textura", 1f, 0f, 0f, 1f, 1f, "imagen casi sin textura"));
            }
            if (largeObjectAlert) {
                events.add(new HazardEvent(now, HazardEvent.SOURCE_LARGE_OBJECT,
                        largeObjectLabel, largestObjectCoverage, 0f, 0f, 1f, 1f,
                        "objeto grande en el encuadre"));
            }
            if (vegetation.hasRegion()) {
                boolean branch = vegetation.tag != null && vegetation.tag.contains("RAMA");
                float score = vegetation.level() == VegetationEstimator.LEVEL_ALERT ? 1f : 0.5f;
                events.add(new HazardEvent(now,
                        branch ? HazardEvent.SOURCE_BRANCH : HazardEvent.SOURCE_VEGETATION,
                        vegetation.tag, score, vegetation.left, vegetation.top,
                        vegetation.right, vegetation.bottom, vegetation.detail));
            }
            sink.onHazards(events);
        } catch (RuntimeException ignored) {
            // Evidence must never interfere with the live view or the alerts.
        }
    }

    private void selectTarget(int trackId, String tag) {
        if (!running || trackId <= 0) return;
        if (selectedTrackId == trackId) {
            selectedTrackId = -1;
            overlay.setSelectedTrackId(-1);
            status.onStatus("Seguimiento visual desmarcado. La IA continúa detectando objetos.", false);
            return;
        }
        selectedTrackId = trackId;
        overlay.setSelectedTrackId(trackId);
        status.onStatus("SEGUIMIENTO VISUAL seleccionado: " + tag
                + ". Solo mantiene la caja en pantalla; pilota el Mini 2 manualmente.", false);
    }

    /**
     * Estimates vegetation and branch presence on a small copy of the frame.
     * Runs on the inference thread; failures never interrupt the COCO detector.
     */
    private static VegetationEstimator.Result estimateVegetation(Bitmap frame) {
        try {
            int targetWidth = Math.min(VEGETATION_SAMPLE_WIDTH, frame.getWidth());
            int targetHeight = Math.max(1,
                    Math.round(frame.getHeight() * (targetWidth / (float) frame.getWidth())));
            Bitmap scaled = targetWidth == frame.getWidth() && targetHeight == frame.getHeight()
                    ? frame
                    : Bitmap.createScaledBitmap(frame, targetWidth, targetHeight, true);
            int[] pixels = new int[targetWidth * targetHeight];
            scaled.getPixels(pixels, 0, targetWidth, 0, 0, targetWidth, targetHeight);
            if (scaled != frame) scaled.recycle();
            return VegetationEstimator.analyze(pixels, targetWidth, targetHeight);
        } catch (RuntimeException | OutOfMemoryError error) {
            return VegetationEstimator.analyze(null, 0, 0);
        }
    }

    private FrameAppearance analyzeFrameAppearance(Bitmap frame) {
        final int columns = 32;
        final int rows = 18;
        int[] luminance = new int[columns * rows];
        double sum = 0d;
        double sumSquared = 0d;
        for (int row = 0; row < rows; row++) {
            int y = Math.min(frame.getHeight() - 1,
                    Math.round((row + 0.5f) * frame.getHeight() / rows));
            for (int column = 0; column < columns; column++) {
                int x = Math.min(frame.getWidth() - 1,
                        Math.round((column + 0.5f) * frame.getWidth() / columns));
                int pixel = frame.getPixel(x, y);
                int red = (pixel >> 16) & 0xFF;
                int green = (pixel >> 8) & 0xFF;
                int blue = pixel & 0xFF;
                int light = (red * 299 + green * 587 + blue * 114) / 1000;
                luminance[row * columns + column] = light;
                sum += light;
                sumSquared += light * light;
            }
        }
        double count = luminance.length;
        double mean = sum / count;
        double variance = Math.max(0d, sumSquared / count - mean * mean);
        double standardDeviation = Math.sqrt(variance);
        int edges = 0;
        int comparisons = 0;
        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                int current = luminance[row * columns + column];
                if (column + 1 < columns) {
                    comparisons++;
                    if (Math.abs(current - luminance[row * columns + column + 1]) >= 18) edges++;
                }
                if (row + 1 < rows) {
                    comparisons++;
                    if (Math.abs(current - luminance[(row + 1) * columns + column]) >= 18) edges++;
                }
            }
        }
        double edgeFraction = comparisons == 0 ? 1d : edges / (double) comparisons;
        boolean lowTexture = standardDeviation <= 22d && edgeFraction <= 0.08d;
        return new FrameAppearance(lowTexture,
                hasSuspiciousSideTexture(luminance, columns, rows, 0, columns / 4),
                hasSuspiciousSideTexture(luminance, columns, rows, columns * 3 / 4, columns));
    }

    private static boolean hasSuspiciousSideTexture(int[] luminance, int columns, int rows,
                                                    int startColumn, int endColumn) {
        double sum = 0d;
        double sumSquared = 0d;
        int count = 0;
        int edges = 0;
        int comparisons = 0;
        for (int row = 0; row < rows; row++) {
            for (int column = startColumn; column < endColumn; column++) {
                int current = luminance[row * columns + column];
                sum += current;
                sumSquared += current * current;
                count++;
                if (column + 1 < endColumn) {
                    comparisons++;
                    if (Math.abs(current - luminance[row * columns + column + 1]) >= 18) edges++;
                }
                if (row + 1 < rows) {
                    comparisons++;
                    if (Math.abs(current - luminance[(row + 1) * columns + column]) >= 18) edges++;
                }
            }
        }
        if (count == 0) return false;
        double mean = sum / count;
        double deviation = Math.sqrt(Math.max(0d, sumSquared / count - mean * mean));
        double edgeFraction = comparisons == 0 ? 0d : edges / (double) comparisons;
        boolean wallLike = deviation <= 20d && edgeFraction <= 0.07d;
        boolean complexTexture = deviation >= 28d && edgeFraction >= 0.24d;
        return wallLike || complexTexture;
    }

    static String spanishLabel(String label) {
        switch (label.trim().toLowerCase(Locale.ROOT)) {
            case "person": return "PERSONA";
            case "bicycle": return "BICICLETA";
            case "motorcycle": return "MOTOCICLETA";
            case "car": return "AUTO";
            case "truck": return "CAMIÓN";
            case "bus": return "BUS";
            case "potted plant": return "PLANTA EN MACETA";
            default: return label.trim().toUpperCase(Locale.ROOT);
        }
    }

    private void clearAndRetry(String message, long delayMs) {
        uniformSurfaceFrames = 0;
        vegetationAlertFrames = 0;
        overlay.setDetections(Collections.emptyList(), true);
        VisualSideMemory.Snapshot remembered = sideMemory.snapshot(SystemClock.elapsedRealtime());
        overlay.setSideMemory(remembered.left, remembered.right);
        status.onStatus(message, false);
        main.postDelayed(frameTask, delayMs);
    }
}
