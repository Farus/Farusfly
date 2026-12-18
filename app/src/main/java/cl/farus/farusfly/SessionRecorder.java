package cl.farus.farusfly;

import android.content.Context;
import android.os.Build;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Writes a local JSONL record of one app session: versions, model hash and advisory
 * hazard events. It is deliberately fail-safe: any I/O problem disables recording and
 * never interrupts the preview or the visual alerts.
 *
 * <p>Files go to the app-specific external folder {@code sessions/}, which can be
 * pulled with adb and needs no storage permission.</p>
 */
public final class SessionRecorder implements HazardSink {
    private static final String FOLDER = "sessions";
    private static final int MAX_BUFFER = 1 << 16;
    private static final long NOTE_COOLDOWN_MS = 2000L;

    private final File file;
    private final long startedAtMs;
    private final String version;
    private final String modelAsset;
    private final Context context;
    private final SessionLog log = new SessionLog();
    private final Map<String, Long> lastNoteAt = new java.util.HashMap<>();
    private final Object noteLock = new Object();
    private final ExecutorService writer = Executors.newSingleThreadExecutor();
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile String failure = "";
    private BufferedWriter out;

    private SessionRecorder(File file, String version, String modelAsset, Context context) {
        this.file = file;
        this.version = version == null ? "" : version;
        this.modelAsset = modelAsset == null ? "" : modelAsset;
        this.context = context;
        this.startedAtMs = System.currentTimeMillis();
    }

    /** App-specific folder where session logs are written; no storage permission needed. */
    public static File sessionsFolder(Context context) {
        File base = context.getExternalFilesDir(null);
        if (base == null) base = context.getFilesDir();
        return new File(base, FOLDER);
    }

    /** @return a working recorder, or {@code null} when local storage is unavailable */
    public static SessionRecorder start(Context context, String version, String modelAsset) {
        try {
            File folder = sessionsFolder(context);
            if (!folder.isDirectory() && !folder.mkdirs()) return null;
            String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
            File target = new File(folder, "session-" + stamp + ".jsonl");
            SessionRecorder recorder = new SessionRecorder(target, version, modelAsset,
                    context.getApplicationContext());
            recorder.startWriter();
            return recorder;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void startWriter() {
        writer.execute(() -> {
            try {
                openWriter();
                StringBuilder header = new StringBuilder(256);
                header.append('{');
                header.append("\"type\":\"start\"");
                header.append(",\"app\":").append(HazardEvent.quote(version));
                header.append(",\"started_at\":").append(startedAtMs);
                header.append(",\"device\":").append(HazardEvent.quote(
                        Build.MANUFACTURER + " " + Build.MODEL));
                header.append(",\"sdk\":").append(Build.VERSION.SDK_INT);
                header.append(",\"model\":").append(HazardEvent.quote(modelAsset));
                header.append(",\"model_sha256\":").append(HazardEvent.quote(hashAsset()));
                header.append('}');
                writeLine(header.toString());
            } catch (Throwable error) {
                fail(error);
            }
        });
    }

    private void openWriter() throws IOException {
        if (out != null) return;
        FileOutputStream stream = new FileOutputStream(file, true);
        out = new BufferedWriter(new OutputStreamWriter(stream, StandardCharsets.UTF_8),
                MAX_BUFFER);
    }

    private String hashAsset() {
        if (modelAsset.isEmpty()) return "";
        try (java.io.InputStream input = context.getAssets().open(modelAsset)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) > 0) digest.update(buffer, 0, read);
            byte[] bytes = digest.digest();
            StringBuilder hex = new StringBuilder(bytes.length * 2);
            for (byte value : bytes) hex.append(String.format(Locale.ROOT, "%02x", value));
            return hex.toString();
        } catch (Throwable ignored) {
            return "";
        }
    }

    @Override public void onHazards(List<HazardEvent> events) {
        if (events == null || events.isEmpty()) return;
        for (HazardEvent event : events) {
            if (!log.record(event)) continue;
            String line = event.toJsonLine(startedAtMs);
            queue(line);
        }
    }

    /**
     * Records a non-hazard milestone (connection, start or stop of the guard) so the
     * evidence shows why the alert stream changed. Repeated identical notes within two
     * seconds are collapsed to keep the file readable.
     */
    public void note(String name, String detail) {
        if (closed.get() || name == null || name.isEmpty()) return;
        long now = System.currentTimeMillis();
        String key = name + '|' + detail;
        synchronized (noteLock) {
            Long previous = lastNoteAt.get(key);
            if (previous != null && now - previous < NOTE_COOLDOWN_MS) return;
            lastNoteAt.put(key, now);
        }
        StringBuilder json = new StringBuilder(128);
        json.append('{');
        json.append("\"type\":\"event\"");
        json.append(",\"t\":").append(String.format(Locale.ROOT, "%.3f",
                Math.max(0L, now - startedAtMs) / 1000.0));
        json.append(",\"name\":").append(HazardEvent.quote(name));
        if (detail != null && !detail.isEmpty()) {
            json.append(",\"detail\":").append(HazardEvent.quote(detail));
        }
        json.append('}');
        queue(json.toString());
    }

    private void queue(String line) {
        if (closed.get()) return;
        try {
            writer.execute(() -> {
                try {
                    writeLine(line);
                } catch (Throwable error) {
                    fail(error);
                }
            });
        } catch (RuntimeException ignored) {
            // Executor already shut down; recording stops without affecting the app.
        }
    }

    private void writeLine(String line) throws IOException {
        openWriter();
        out.write(line);
        out.newLine();
        out.flush();
    }

    private void fail(Throwable error) {
        if (failure.isEmpty()) {
            failure = "fallo de registro: " + error.getClass().getSimpleName();
        }
    }

    public String filePath() {
        return file.getAbsolutePath();
    }

    public boolean isActive() {
        return failure.isEmpty() && !closed.get();
    }

    /** Flushes the summary and closes the file. Safe to call more than once. */
    public void close() {
        if (!closed.compareAndSet(false, true)) return;
        long endedAtMs = System.currentTimeMillis();
        String summary;
        try {
            summary = log.summaryJson(startedAtMs, endedAtMs, failure);
        } catch (Throwable ignored) {
            summary = "";
        }
        final String summaryLine = summary;
        try {
            writer.execute(() -> {
                try {
                    if (!summaryLine.isEmpty()) writeLine(summaryLine);
                } catch (Throwable error) {
                    fail(error);
                }
                try {
                    if (out != null) out.close();
                } catch (Throwable ignored) {
                }
            });
        } catch (RuntimeException ignored) {
        }
        writer.shutdown();
        try {
            writer.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
