package cl.farus.farusfly;

/** Short-lived image-edge reminder; it is not a world map or collision sensor. */
final class VisualSideMemory {
    private final long retentionMs;
    private long leftUntilMs;
    private long rightUntilMs;

    VisualSideMemory(long retentionMs) {
        this.retentionMs = Math.max(0L, retentionMs);
    }

    Snapshot observe(long nowMs, boolean leftCue, boolean rightCue) {
        if (leftCue) leftUntilMs = Math.max(leftUntilMs, nowMs + retentionMs);
        if (rightCue) rightUntilMs = Math.max(rightUntilMs, nowMs + retentionMs);
        return snapshot(nowMs);
    }

    Snapshot snapshot(long nowMs) {
        return new Snapshot(nowMs <= leftUntilMs, nowMs <= rightUntilMs);
    }

    void reset() {
        leftUntilMs = 0L;
        rightUntilMs = 0L;
    }

    static final class Snapshot {
        final boolean left;
        final boolean right;

        Snapshot(boolean left, boolean right) {
            this.left = left;
            this.right = right;
        }

        String sides() {
            if (left && right) return "IZQUIERDO Y DERECHO";
            if (left) return "IZQUIERDO";
            if (right) return "DERECHO";
            return "";
        }
    }
}
