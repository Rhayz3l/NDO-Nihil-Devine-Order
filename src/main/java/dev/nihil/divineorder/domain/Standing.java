package dev.nihil.divineorder.domain;

/** Bounded value that drifts one point toward zero per world day. Evaluated on read, never ticked. */
public record Standing(int value, long updated) {
    public static final int MIN = -100, MAX = 100;
    public static final long DRIFT = 24_000;
    public static final Standing NEUTRAL = new Standing(0, 0);
    public Standing {
        if (value < MIN || value > MAX || updated < 0) throw new IllegalArgumentException("Invalid standing");
    }
    public Standing at(long tick) {
        if (value == 0 || tick < updated || tick - updated < DRIFT) return this;
        long steps = (tick - updated) / DRIFT;
        if (steps >= Math.abs(value)) return new Standing(0, tick);
        return new Standing(value - Integer.signum(value) * (int) steps, updated + steps * DRIFT);
    }
    public Standing adjust(int delta, long tick) {
        var current = at(tick);
        int next = Math.max(MIN, Math.min(MAX, current.value + delta));
        // The drift clock keeps running unless the value leaves zero or changes side.
        boolean restart = Integer.signum(next) != Integer.signum(current.value);
        return new Standing(next, restart ? tick : current.updated);
    }
    /** Keeps the elapsed drift when the world clock is older than the checkpoint. */
    public Standing rebase(long from, long to) {
        return to >= from ? this : new Standing(value, Math.max(0, updated - (from - to)));
    }
}
