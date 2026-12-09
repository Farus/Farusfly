package cl.farus.farusfly;

import java.util.Locale;

/**
 * One advisory hazard observation produced by the visual pipeline.
 *
 * <p>It is evidence for later analysis, never a flight command. Coordinates are
 * normalized to 0..1 and the class names are stable strings so the log can be read by
 * simple tools.</p>
 */
public final class HazardEvent {
    public static final String SOURCE_COCO = "coco";
    public static final String SOURCE_LARGE_OBJECT = "objeto_grande";
    public static final String SOURCE_UNIFORM_SURFACE = "superficie_sin_textura";
    public static final String SOURCE_VEGETATION = "vegetacion";
    public static final String SOURCE_BRANCH = "rama";

    public final long timestampMs;
    public final String source;
    public final String label;
    public final float confidence;
    public final float left;
    public final float top;
    public final float right;
    public final float bottom;
    public final String detail;

    public HazardEvent(long timestampMs, String source, String label, float confidence,
                       float left, float top, float right, float bottom, String detail) {
        this.timestampMs = timestampMs;
        this.source = source == null ? "desconocido" : source;
        this.label = label == null ? "" : label.trim();
        this.confidence = clamp(confidence);
        this.left = clamp(left);
        this.top = clamp(top);
        this.right = clamp(right);
        this.bottom = clamp(bottom);
        this.detail = detail == null ? "" : detail;
    }

    private static float clamp(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return 0f;
        return Math.max(0f, Math.min(1f, value));
    }

    /** Key used for temporal suppression: the same class from the same source. */
    public String key() {
        return source + '|' + label;
    }

    /** JSON line for the session log. {@code sessionStartMs} anchors the relative time. */
    public String toJsonLine(long sessionStartMs) {
        StringBuilder json = new StringBuilder(256);
        json.append('{');
        json.append("\"type\":\"hazard\"");
        json.append(",\"t\":").append(String.format(Locale.ROOT, "%.3f",
                Math.max(0L, timestampMs - sessionStartMs) / 1000.0));
        json.append(",\"ts\":").append(timestampMs);
        json.append(",\"source\":").append(quote(source));
        json.append(",\"label\":").append(quote(label));
        json.append(",\"conf\":").append(String.format(Locale.ROOT, "%.3f", confidence));
        json.append(",\"box\":[").append(String.format(Locale.ROOT, "%.4f,%.4f,%.4f,%.4f",
                left, top, right, bottom)).append(']');
        if (!detail.isEmpty()) json.append(",\"detail\":").append(quote(detail));
        json.append('}');
        return json.toString();
    }

    static String quote(String value) {
        StringBuilder out = new StringBuilder(value.length() + 2);
        out.append('"');
        for (int index = 0; index < value.length(); index++) {
            char current = value.charAt(index);
            switch (current) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default:
                    if (current < 0x20) {
                        out.append(String.format(Locale.ROOT, "\\u%04x", (int) current));
                    } else {
                        out.append(current);
                    }
            }
        }
        out.append('"');
        return out.toString();
    }

    @Override public String toString() {
        return source + ":" + label + " " + String.format(Locale.ROOT, "%.2f", confidence);
    }
}
