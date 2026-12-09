package cl.farus.farusfly;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Bounded, de-duplicated list of hazard events for one session.
 *
 * <p>Pure Java so the suppression and summary rules can be tested without Android.
 * The same class from the same source is recorded at most once per cooldown window,
 * which keeps a sustained detection from flooding the log.</p>
 */
public final class SessionLog {
    public static final long DEFAULT_COOLDOWN_MS = 2000L;
    public static final int DEFAULT_MAX_EVENTS = 2000;

    private final long cooldownMs;
    private final int maxEvents;
    private final List<HazardEvent> events = new ArrayList<>();
    private final Map<String, Long> lastSeen = new LinkedHashMap<>();
    private final Map<String, Integer> counts = new LinkedHashMap<>();
    private int suppressed;
    private boolean saturated;

    public SessionLog() {
        this(DEFAULT_COOLDOWN_MS, DEFAULT_MAX_EVENTS);
    }

    public SessionLog(long cooldownMs, int maxEvents) {
        this.cooldownMs = Math.max(0L, cooldownMs);
        this.maxEvents = Math.max(1, maxEvents);
    }

    /** @return true when the event was stored, false when suppressed or the log is full */
    public boolean record(HazardEvent event) {
        if (event == null) return false;
        String key = event.key();
        Long previous = lastSeen.get(key);
        if (previous != null && cooldownMs > 0L
                && event.timestampMs - previous < cooldownMs) {
            suppressed++;
            return false;
        }
        if (events.size() >= maxEvents) {
            saturated = true;
            suppressed++;
            return false;
        }
        lastSeen.put(key, event.timestampMs);
        events.add(event);
        counts.merge(key, 1, Integer::sum);
        return true;
    }

    public List<HazardEvent> events() {
        return Collections.unmodifiableList(events);
    }

    public int size() {
        return events.size();
    }

    public int suppressedCount() {
        return suppressed;
    }

    public boolean saturated() {
        return saturated;
    }

    public Map<String, Integer> counts() {
        return Collections.unmodifiableMap(counts);
    }

    /** Summary line written when the session ends. */
    public String summaryJson(long startedAtMs, long endedAtMs, String outcome) {
        StringBuilder json = new StringBuilder(256);
        json.append('{');
        json.append("\"type\":\"summary\"");
        json.append(",\"started_at\":").append(startedAtMs);
        json.append(",\"ended_at\":").append(endedAtMs);
        json.append(",\"duration_s\":").append(String.format(Locale.ROOT, "%.1f",
                Math.max(0L, endedAtMs - startedAtMs) / 1000.0));
        json.append(",\"events\":").append(events.size());
        json.append(",\"suppressed\":").append(suppressed);
        json.append(",\"saturated\":").append(saturated);
        if (outcome != null && !outcome.isEmpty()) {
            json.append(",\"error\":").append(HazardEvent.quote(outcome));
        }
        json.append(",\"counts\":{");
        boolean first = true;
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (!first) json.append(',');
            first = false;
            json.append(HazardEvent.quote(entry.getKey())).append(':').append(entry.getValue());
        }
        json.append('}');
        json.append('}');
        return json.toString();
    }
}
