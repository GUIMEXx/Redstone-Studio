package fr.guimex.redstoneengineering.client.autodust;

/** Interpole une valeur jusqu’à sa destination selon le temps réel écoulé. */
public final class PanelTransition {
    public static final int SLIDE_DISTANCE = 32;
    public static final long OPEN_NS = 220_000_000L;
    public static final long CLOSE_NS = 160_000_000L;
    public static final long SCROLL_NS = 150_000_000L;

    public enum Curve { EASE_OUT, EASE_IN }

    private float start;
    private float target;
    private long startedAt;
    private long duration;
    private Curve curve = Curve.EASE_OUT;

    public void snap(float value) {
        start = value;
        target = value;
        duration = 0;
    }

    public void animateTo(float destination, long now, long durationNanos) {
        animateTo(destination, now, durationNanos, Curve.EASE_OUT);
    }

    public void animateTo(float destination, long now, long durationNanos, Curve nextCurve) {
        if (target == destination) {
            return;
        }
        start = valueAt(now);
        target = destination;
        startedAt = now;
        duration = start == target ? 0 : durationNanos;
        curve = nextCurve;
    }

    public float valueAt(long now) {
        if (duration == 0) {
            return target;
        }
        long elapsed = now - startedAt;
        if (elapsed >= duration) {
            snap(target);
            return target;
        }
        float progress = (float) Math.max(0, elapsed) / duration;
        if (curve == Curve.EASE_IN) {
            return start + (target - start) * progress * progress * progress;
        }
        float remaining = 1 - progress;
        return target + (start - target) * remaining * remaining * remaining;
    }

    public float target() {
        return target;
    }
}
