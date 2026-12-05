package cl.farus.farusfly;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.TextureView;
import com.google.mlkit.common.MlKitException;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.objects.DetectedObject;
import com.google.mlkit.vision.objects.ObjectDetection;
import com.google.mlkit.vision.objects.ObjectDetector;
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/** Experimental on-device visual detections; this class never controls aircraft flight. */
public final class VisualObstacleGuard {
    public interface StatusListener { void onStatus(String message, boolean alert); }

    private static final long FRAME_INTERVAL_MS = 250;
    private static final int MAX_FRAME_DIMENSION = 640;
    private final TextureView preview;
    private final ObstacleOverlayView overlay;
    private final BooleanSupplier hasRecentFrame;
    private final StatusListener status;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable frameTask = this::analyzeFrame;
    private ObjectDetector detector;
    private int framesAnalyzed;

    public VisualObstacleGuard(TextureView preview, ObstacleOverlayView overlay,
                               BooleanSupplier hasRecentFrame, StatusListener status) {
        this.preview = preview;
        this.overlay = overlay;
        this.hasRecentFrame = hasRecentFrame;
        this.status = status;
    }

    public void start() {
        if (detector != null) return;
        try {
            ObjectDetectorOptions options = new ObjectDetectorOptions.Builder()
                    .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
                    .build();
            detector = ObjectDetection.getClient(options);
        } catch (RuntimeException error) {
            status.onStatus("No se pudo iniciar la IA: " + error.getClass().getSimpleName(), false);
            return;
        }
        framesAnalyzed = 0;
        status.onStatus("IA visual preparando el modelo local; espera unos segundos a que aparezcan los recuadros.", false);
        main.post(frameTask);
    }

    public void stop() {
        main.removeCallbacks(frameTask);
        ObjectDetector previous = detector;
        detector = null;
        if (previous != null) previous.close();
        overlay.setDetections(Collections.emptyList(), false);
        status.onStatus("IA detenida.", false);
    }

    private void analyzeFrame() {
        ObjectDetector current = detector;
        if (current == null) return;

        int width = preview.getWidth();
        int height = preview.getHeight();
        if (!hasRecentFrame.getAsBoolean() || !preview.isAvailable() || width <= 0 || height <= 0) {
            clearAndRetry("IA en espera de imagen en directo.");
            return;
        }

        float scale = Math.min(1f, MAX_FRAME_DIMENSION / (float) Math.max(width, height));
        Bitmap frame;
        try {
            frame = preview.getBitmap(Math.max(1, Math.round(width * scale)),
                    Math.max(1, Math.round(height * scale)));
        } catch (RuntimeException error) {
            clearAndRetry("IA: no se pudo leer la imagen (" + error.getClass().getSimpleName() + ").");
            return;
        }
        if (frame == null) {
            clearAndRetry("IA: la vista est� abierta, pero a�n no entrega una imagen para analizar.");
            return;
        }

        if (isNearlyBlack(frame)) {
            frame.recycle();
            clearAndRetry("IA recibe un cuadro casi negro; revisa que el video DJI muestre la escena antes de analizar.");
            return;
        }
        try {
            current.process(InputImage.fromBitmap(frame, 0)).addOnCompleteListener(task -> {
                try {
                    if (detector != current) return;
                    if (!hasRecentFrame.getAsBoolean()) {
                        clearAndRetry("IA en espera de imagen en directo.");
                    } else if (task.isSuccessful()) {
                        showDetections(task.getResult(), frame.getWidth(), frame.getHeight());
                        main.postDelayed(frameTask, FRAME_INTERVAL_MS);
                    } else {
                        clearAndRetry(modelError(task.getException()));
                    }
                } finally {
                    frame.recycle();
                }
            });
        } catch (RuntimeException error) {
            frame.recycle();
            clearAndRetry(modelError(error));
        }
    }

    private void showDetections(List<DetectedObject> objects, int width, int height) {
        List<ObstacleOverlayView.Detection> detections = new ArrayList<>();
        float largestObjectHeight = 0f;
        for (DetectedObject object : objects) {
            Rect box = object.getBoundingBox();
            RectF normalized = new RectF(box.left / (float) width, box.top / (float) height,
                    box.right / (float) width, box.bottom / (float) height);
            if (!normalized.intersect(0f, 0f, 1f, 1f)) continue;
            largestObjectHeight = Math.max(largestObjectHeight, normalized.height());
            Integer trackingId = object.getTrackingId();
            String label = object.getLabels().isEmpty() ? "OBJETO" : object.getLabels().get(0).getText();
            String tag = trackingId == null ? label : label + " #" + trackingId;
            tag += String.format(Locale.ROOT, " � alto %.0f%%", normalized.height() * 100f);
            detections.add(new ObstacleOverlayView.Detection(normalized, tag));
        }
        boolean alert = overlay.setDetections(detections, true);
        framesAnalyzed++;
        String result = alert ? "ALERTA VISUAL: objeto detectado en la zona central."
                : detections.isEmpty() ? "IA activa: el modelo respondi�, pero no detect� un objeto claro en este cuadro. Prueba con un objeto grande, iluminado y cercano."
                : "Seguimiento visual activo � objetos: " + detections.size() + ".";
        if (!detections.isEmpty()) {
            float apparentHeightPercent = largestObjectHeight * 100f;
            String relativeRange = apparentHeightPercent >= 38f ? "pr�ximo en imagen"
                    : apparentHeightPercent >= 15f ? "distancia media en imagen" : "lejano en imagen";
            result += String.format(Locale.ROOT,
                    " Rango relativo: %s (%.0f%% de alto; no equivale a metros).",
                    relativeRange, apparentHeightPercent);
        }
        status.onStatus(result + " Im�genes analizadas: " + framesAnalyzed, alert);
    }

    private void clearAndRetry(String message) {
        overlay.setDetections(Collections.emptyList(), true);
        status.onStatus(message, false);
        main.postDelayed(frameTask, FRAME_INTERVAL_MS);
    }

    private boolean isNearlyBlack(Bitmap frame) {
        long luminanceSum = 0L;
        int samples = 0;
        int stepX = Math.max(1, frame.getWidth() / 8);
        int stepY = Math.max(1, frame.getHeight() / 8);
        for (int y = stepY / 2; y < frame.getHeight(); y += stepY) {
            for (int x = stepX / 2; x < frame.getWidth(); x += stepX) {
                int pixel = frame.getPixel(x, y);
                luminanceSum += ((pixel >> 16) & 0xFF) + ((pixel >> 8) & 0xFF) + (pixel & 0xFF);
                samples++;
            }
        }
        return samples > 0 && luminanceSum / (samples * 3L) < 3L;
    }

    private String modelError(Exception error) {
        if (error instanceof MlKitException) {
            MlKitException mlError = (MlKitException) error;
            String detail = mlError.getMessage();
            return "IA: error ML Kit " + mlError.getErrorCode()
                    + (detail == null || detail.trim().isEmpty() ? "." : " � " + detail);
        }
        return "IA: no se pudo analizar el cuadro"
                + (error == null ? "." : " (" + error.getClass().getSimpleName()
                        + (error.getMessage() == null ? "" : ": " + error.getMessage()) + ").");
    }
}

