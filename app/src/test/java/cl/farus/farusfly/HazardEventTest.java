package cl.farus.farusfly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HazardEventTest {

    @Test
    public void clampsCoordinatesAndConfidence() {
        HazardEvent event = new HazardEvent(0L, HazardEvent.SOURCE_COCO, "PERSONA", 1.7f,
                -0.4f, 0.2f, 1.9f, Float.NaN, "detalle");

        assertEquals(1f, event.confidence, 0.0001f);
        assertEquals(0f, event.left, 0.0001f);
        assertEquals(0.2f, event.top, 0.0001f);
        assertEquals(1f, event.right, 0.0001f);
        assertEquals(0f, event.bottom, 0.0001f);
    }

    @Test
    public void keepsLabelAndSourceStable() {
        HazardEvent event = new HazardEvent(0L, HazardEvent.SOURCE_BRANCH, "  POSIBLE RAMA  ",
                0.6f, 0f, 0f, 1f, 1f, "");
        assertEquals("rama|POSIBLE RAMA", event.key());
    }

    @Test
    public void escapesQuotesAndBackslashes() {
        HazardEvent event = new HazardEvent(0L, "fuente", "a\"b\\c",
                0.5f, 0f, 0f, 0.5f, 0.5f, "linea\nnueva");
        String json = event.toJsonLine(0L);

        assertTrue(json.contains("\"label\":\"a\\\"b\\\\c\""));
        assertTrue(json.contains("linea\\nnueva"));
    }

    @Test
    public void jsonLineIsSingleLineWithStableFields() {
        HazardEvent event = new HazardEvent(5000L, HazardEvent.SOURCE_COCO, "AUTO", 0.42f,
                0.1f, 0.2f, 0.3f, 0.4f, "detalle");
        String json = event.toJsonLine(1000L);

        assertFalse(json.contains("\n"));
        assertTrue(json.startsWith("{\"type\":\"hazard\""));
        assertTrue(json.contains("\"t\":4.000"));
        assertTrue(json.contains("\"ts\":5000"));
        assertTrue(json.contains("\"source\":\"coco\""));
        assertTrue(json.contains("\"conf\":0.420"));
        assertTrue(json.contains("\"box\":[0.1000,0.2000,0.3000,0.4000]"));
    }

    @Test
    public void relativeTimeNeverGoesNegative() {
        HazardEvent event = new HazardEvent(1000L, "x", "y", 0.1f, 0f, 0f, 0.1f, 0.1f, "");
        assertTrue(event.toJsonLine(5000L).contains("\"t\":0.000"));
    }
}
