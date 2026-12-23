package dev.nihil.divineorder.domain;

import java.util.Objects;

/** A blessing or curse on one player. Active for since <= tick < until, in overworld game time. */
public record DivineMark(MarkType type, long since, long until) {
    public static final long MAX_DURATION = 24_000;
    public DivineMark {
        Objects.requireNonNull(type);
        if (since < 0 || until <= since || until - since > MAX_DURATION) throw new IllegalArgumentException("Invalid mark");
    }
    public static DivineMark granted(MarkType type, long tick, long duration) {
        return new DivineMark(type, tick, Math.addExact(tick, duration));
    }
    public boolean activeAt(long tick) { return tick < until; }
    public boolean blessing() { return type.kind() == MarkType.Kind.BLESSING; }
    /** Renewal never shortens a mark and never accumulates beyond the new duration. */
    public DivineMark renew(long tick, long duration) {
        long end = Math.max(until, Math.addExact(tick, duration));
        return end == until ? this : new DivineMark(type, tick, end);
    }
    /** Keeps the residual duration when the world clock is older than the checkpoint. */
    public DivineMark rebase(long from, long to) {
        if (to >= from) return this;
        long shift = from - to;
        return new DivineMark(type, Math.max(0, since - shift), until - shift);
    }
}
