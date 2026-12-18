package cl.farus.farusfly;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java helpers to locate and describe the session log files. Kept free of Android
 * types so the selection and formatting rules can be tested on the JVM.
 */
public final class SessionFiles {
    private SessionFiles() { }

    /** @return the most recent {@code session-*.jsonl} file, or {@code null} */
    public static File latest(File folder) {
        List<File> files = all(folder);
        return files.isEmpty() ? null : files.get(0);
    }

    /** @return every {@code session-*.jsonl} file, newest first. Never {@code null}. */
    public static List<File> all(File folder) {
        if (folder == null || !folder.isDirectory()) return Collections.emptyList();
        File[] entries = folder.listFiles();
        if (entries == null) return Collections.emptyList();
        List<File> sessions = new ArrayList<>();
        for (File entry : entries) {
            if (entry == null || !entry.isFile()) continue;
            String name = entry.getName();
            if (name.startsWith("session-") && name.endsWith(".jsonl")) sessions.add(entry);
        }
        sessions.sort(new Comparator<File>() {
            @Override public int compare(File left, File right) {
                int byTime = Long.compare(right.lastModified(), left.lastModified());
                return byTime != 0 ? byTime : left.getName().compareTo(right.getName());
            }
        });
        return sessions;
    }

    /** Short human-readable size such as {@code 12 KB} or {@code 1.4 MB}. */
    public static String humanSize(long bytes) {
        if (bytes < 1024L) return Math.max(0L, bytes) + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024.0) return String.format(Locale.ROOT, "%.0f KB", kb);
        return String.format(Locale.ROOT, "%.1f MB", kb / 1024.0);
    }

    /** Summary shown in the tools screen. Never throws on an empty or missing folder. */
    public static String describe(File folder) {
        List<File> files = all(folder);
        if (files.isEmpty()) return "Aún no hay registros de sesión guardados.";
        File latest = files.get(0);
        return String.format(Locale.ROOT, "%d registro(s) · último: %s (%s)",
                files.size(), latest.getName(), humanSize(latest.length()));
    }
}
