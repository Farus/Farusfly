package cl.farus.farusfly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Map;
import org.junit.Test;

public class SessionLogTest {

    private static HazardEvent event(long timestamp, String source, String label) {
        return new HazardEvent(timestamp, source, label, 0.8f,
                0.1f, 0.1f, 0.5f, 0.5f, "detalle");
    }

    @Test
    public void recordsFirstEventAndSuppressesRepeatWithinCooldown() {
        SessionLog log = new SessionLog(1000L, 100);
        assertTrue(log.record(event(0L, HazardEvent.SOURCE_COCO, "PERSONA")));
        assertFalse(log.record(event(500L, HazardEvent.SOURCE_COCO, "PERSONA")));
        assertEquals(1, log.size());
        assertEquals(1, log.suppressedCount());
    }

    @Test
    public void recordsAgainAfterCooldown() {
        SessionLog log = new SessionLog(1000L, 100);
        assertTrue(log.record(event(0L, HazardEvent.SOURCE_COCO, "PERSONA")));
        assertTrue(log.record(event(1000L, HazardEvent.SOURCE_COCO, "PERSONA")));
        assertEquals(2, log.size());
        assertEquals(0, log.suppressedCount());
    }

    @Test
    public void differentSourcesAreIndependent() {
        SessionLog log = new SessionLog(1000L, 100);
        assertTrue(log.record(event(0L, HazardEvent.SOURCE_COCO, "ARBOL")));
        assertTrue(log.record(event(10L, HazardEvent.SOURCE_VEGETATION, "ARBOL")));
        assertEquals(2, log.size());
    }

    @Test
    public void zeroCooldownKeepsEveryEvent() {
        SessionLog log = new SessionLog(0L, 100);
        assertTrue(log.record(event(0L, HazardEvent.SOURCE_COCO, "AUTO")));
        assertTrue(log.record(event(0L, HazardEvent.SOURCE_COCO, "AUTO")));
        assertEquals(2, log.size());
    }

    @Test
    public void capsAtMaximumAndFlagsSaturation() {
        SessionLog log = new SessionLog(0L, 2);
        assertTrue(log.record(event(0L, HazardEvent.SOURCE_COCO, "UNO")));
        assertTrue(log.record(event(0L, HazardEvent.SOURCE_COCO, "DOS")));
        assertFalse(log.record(event(0L, HazardEvent.SOURCE_COCO, "TRES")));
        assertEquals(2, log.size());
        assertTrue(log.saturated());
    }

    @Test
    public void ignoresNullEvent() {
        SessionLog log = new SessionLog();
        assertFalse(log.record(null));
        assertEquals(0, log.size());
    }

    @Test
    public void summaryReportsCountsAndDuration() {
        SessionLog log = new SessionLog(0L, 100);
        log.record(event(1000L, HazardEvent.SOURCE_COCO, "PERSONA"));
        log.record(event(2000L, HazardEvent.SOURCE_BRANCH, "POSIBLE RAMA"));

        String summary = log.summaryJson(1000L, 6000L, "");

        assertTrue(summary.contains("\"type\":\"summary\""));
        assertTrue(summary.contains("\"duration_s\":5.0"));
        assertTrue(summary.contains("\"events\":2"));
        Map<String, Integer> counts = log.counts();
        assertEquals(Integer.valueOf(1), counts.get("coco|PERSONA"));
        assertEquals(Integer.valueOf(1), counts.get("rama|POSIBLE RAMA"));
    }

    @Test
    public void summaryIncludesErrorWhenPresent() {
        SessionLog log = new SessionLog();
        String summary = log.summaryJson(0L, 1000L, "fallo de registro: IOException");
        assertTrue(summary.contains("\"error\":\"fallo de registro: IOException\""));
    }
}
