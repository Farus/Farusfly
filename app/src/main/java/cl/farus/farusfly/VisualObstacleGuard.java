package cl.farus.farusfly;

import android.graphics.Bitmap;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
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

    private static final long FRAME_INTERVAL_MS = 450;
    private static final long ERROR_RETRY_MS = 1200;
    private static final int MAX_FRAME_DIMENSION = 640;
    private static final String MODEL_ASSET = "efficientdet_lite2_int8.tflite";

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

    private static final class FrameAppearance {
        final boolean lowTexture;
        FrameAppearance(boolean lowTexture) { this.lowTexture = lowTexture; }
    }

    public VisualObstacleGuard(TextureView preview, ObstacleOverlayView overlay,
                               BooleanSupplier hasRecentFrame, StatusListener status) {
        this.preview = preview;
        this.overlay = overlay;
        this.hasRecentFrame = hasRecentFrame;
        this.status = status;
    }

    public void start() {
        if (running) return;
        running = true;
        long token = generation.incrementAndGet();
        framesAnalyzed = 0;
        uniformSurfaceFrames = 0;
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
            status.onStatus("IA Lite2 lista: personas, bicicletas y vehículos COCO. "
                    + "Árboles/ramas no incluidos; metros sin validar.", false);
            main.post(frameTask);
        });
    }

    public void stop() {
        running = false;
        uniformSurfaceFrames = 0;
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
                main.post(() -> {
                    if (!isCurrent(token) || detector != current) return;
                    showDetections(result, frameWidth, frameHeight, appearance);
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
                                FrameAppearance appearance) {
        List<ObstacleOverlayView.Detection> detections = new ArrayList<>();
        Set<String> classes = new LinkedHashSet<>();
        float largestObjectHeight = 0f;
        float largestObjectCoverage = 0f;
        String largestObjectLabel = "OBJETO";
        if (appearance.lowTexture) uniformSurfaceFrames++;
        else uniformSurfaceFrames = 0;
        boolean uniformSurfaceAlert = uniformSurfaceFrames >= 2;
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
            String tag = String.format(Locale.ROOT, "%s %.0f%%", label, confidence * 100f);
            largestObjectHeight = Math.max(largestObjectHeight, normalized.height());
            float coverage = normalized.width() * normalized.height();
            if (coverage > largestObjectCoverage) {
                largestObjectCoverage = coverage;
                largestObjectLabel = label;
            }
            detections.add(new ObstacleOverlayView.Detection(normalized, tag));
        }

        boolean largeObjectAlert = largestObjectCoverage >= 0.55f;
        List<ObstacleOverlayView.Detection> overlayDetections = new ArrayList<>(detections);
        if (uniformSurfaceAlert) {
            overlayDetections.add(new ObstacleOverlayView.Detection(
                    new RectF(0f, 0f, 1f, 1f), "SUPERFICIE SIN TEXTURA"));
        }
        boolean alert = overlay.setDetections(overlayDetections, true)
                || largeObjectAlert || uniformSurfaceAlert;
        framesAnalyzed++;
        String summary;
        if (uniformSurfaceAlert) {
            summary = "ALERTA PREVENTIVA: imagen casi completa sin textura; posible pared u otra superficie. "
                    + "Reduce el avance y toma control manual.";
        } else if (largeObjectAlert) {
            summary = String.format(Locale.ROOT,
                    "ALERTA PREVENTIVA: %s ocupa %.0f%% del encuadre. Reduce el avance y maniobra manualmente.",
                    largestObjectLabel, largestObjectCoverage * 100f);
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
        summary += " Sin distancia validada ni frenado automático; árboles/ramas no están cubiertos por el modelo.";
        status.onStatus(summary, alert);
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
        return new FrameAppearance(standardDeviation <= 22d && edgeFraction <= 0.08d);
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
        overlay.setDetections(Collections.emptyList(), true);
        status.onStatus(message, false);
        main.postDelayed(frameTask, delayMs);
    }
}
