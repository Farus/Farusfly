package cl.farus.farusfly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class AppKeyDiagnosticsTest {
    @Test public void recognisesWellFormedDjiKey() {
        assertEquals("24 caracteres hexadecimales",
                AppKeyDiagnostics.describeKey("0123456789abcdef01234567"));
    }

    @Test public void detectsWhitespaceAroundKey() {
        assertEquals("24 caracteres hexadecimales con espacios o saltos añadidos",
                AppKeyDiagnostics.describeKey("0123456789abcdef01234567\n"));
    }

    @Test public void rejectsPlaceholderAndWrongLength() {
        assertEquals("24 caracteres, formato inesperado",
                AppKeyDiagnostics.describeKey("REPLACE_WITH_DJI_APP_KEY"));
        assertEquals("12 caracteres, formato inesperado",
                AppKeyDiagnostics.describeKey("0123456789ab"));
        assertEquals("ausente", AppKeyDiagnostics.describeKey(null));
    }

    @Test public void messageNeverContainsTheKey() {
        String key = "0123456789abcdef01234567";
        String message = AppKeyDiagnostics.buildMessage("invalid app key (255)",
                "cl.farus.farusfly", key);
        assertFalse(message.contains(key));
        assertTrue(message.contains("cl.farus.farusfly"));
        assertTrue(message.contains("24 caracteres hexadecimales"));
        assertTrue(message.contains("255"));
    }
}
