package cl.farus.farusfly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class SessionFilesTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    private File write(File folder, String name, long modified, String content) throws IOException {
        File file = new File(folder, name);
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
        assertTrue(file.setLastModified(modified));
        return file;
    }

    @Test
    public void emptyOrMissingFolderHasNoLatestSession() throws IOException {
        File folder = temporary.newFolder("vacia");
        assertNull(SessionFiles.latest(folder));
        assertTrue(SessionFiles.all(folder).isEmpty());
        assertNull(SessionFiles.latest(new File(folder, "no-existe")));
        assertNull(SessionFiles.latest(null));
        assertEquals("Aún no hay registros de sesión guardados.", SessionFiles.describe(folder));
    }

    @Test
    public void latestIsTheNewestSessionLogIgnoringOtherFiles() throws IOException {
        File folder = temporary.newFolder("sesiones");
        write(folder, "session-20261208-100000.jsonl", 1_000L, "{}\n");
        File newest = write(folder, "session-20261208-110000.jsonl", 3_000L, "{}\n");
        write(folder, "session-20261208-120000.jsonl", 2_000L, "{}\n");
        write(folder, "notas.txt", 9_000L, "no es una sesión");
        assertTrue(new File(folder, "subcarpeta").mkdirs());

        assertEquals(newest, SessionFiles.latest(folder));
        List<File> all = SessionFiles.all(folder);
        assertEquals(3, all.size());
        assertEquals("session-20261208-110000.jsonl", all.get(0).getName());
        assertEquals("session-20261208-120000.jsonl", all.get(1).getName());
        assertEquals("session-20261208-100000.jsonl", all.get(2).getName());
    }

    @Test
    public void describeReportsCountAndLatestWithHumanSize() throws IOException {
        File folder = temporary.newFolder("resumen");
        write(folder, "session-20261208-100000.jsonl", 1_000L, "{}\n");
        write(folder, "session-20261208-110000.jsonl", 2_000L, "0123456789");

        String summary = SessionFiles.describe(folder);
        assertTrue(summary, summary.startsWith("2 registro(s)"));
        assertTrue(summary, summary.contains("session-20261208-110000.jsonl"));
        assertTrue(summary, summary.contains("10 B"));
    }

    @Test
    public void humanSizeFormatsBytesKilobytesAndMegabytes() {
        assertEquals("0 B", SessionFiles.humanSize(-5L));
        assertEquals("512 B", SessionFiles.humanSize(512L));
        assertEquals("1 KB", SessionFiles.humanSize(1024L));
        assertEquals("12 KB", SessionFiles.humanSize(12_345L));
        assertEquals("1.4 MB", SessionFiles.humanSize(1_468_006L));
    }
}
