package dev.nihil.divineorder.domain;

import dev.nihil.divineorder.domain.DivineRelations.Pair;
import java.util.Objects;
import java.util.UUID;

/** A local, time-limited event anchored where its cause happened. Active for start <= tick < end. */
public record DivineEvent(UUID id, Type type, Divinity divinity, Divinity other, Site site, long start, long end) {
    /** Ticks between two pulses, and how long the mark given by a pulse outlives it. */
    public static final long PULSE = 100, PULSE_MARK = 300;
    public static final int RADIUS = 48;
    public enum Type {
        /** A divinity becomes patron of a village. */
        ASCENDANCY("event_ascendancy", 6000, 6000),
        /** Two divinities become allied. */
        CONCORD("event_concord", 4800, 24_000),
        /** Two divinities become hostile. */
        DISCORD("event_discord", 2400, 24_000);
        private final String path;
        public final long duration, cooldown;
        Type(String path, long duration, long cooldown) { this.path = path; this.duration = duration; this.cooldown = cooldown; }
        public String id() { return "nihil:" + path; }
        public String path() { return path; }
        public static Type byId(String id) {
            for (var type : values()) if (type.id().equals(id)) return type;
            throw new IllegalArgumentException("Unknown event: " + id);
        }
    }
    public record Site(String dimension, int x, int y, int z) {
        public Site {
            if (dimension == null || dimension.isBlank() || dimension.length() > 256) throw new IllegalArgumentException("Invalid dimension");
        }
    }
    /** Deduplication key. At most 36 distinct keys exist. */
    public record Key(Type type, Divinity divinity, Divinity other) {
        public Key {
            Objects.requireNonNull(type); Objects.requireNonNull(divinity);
            if ((type == Type.ASCENDANCY) != (other == null)) throw new IllegalArgumentException("Invalid event participants");
            if (other != null) { var pair = new Pair(divinity, other); divinity = pair.first(); other = pair.second(); }
        }
    }
    public DivineEvent {
        Objects.requireNonNull(id); Objects.requireNonNull(site);
        var key = new Key(type, divinity, other);
        divinity = key.divinity(); other = key.other();
        if (start < 0 || end <= start || end - start > type.duration) throw new IllegalArgumentException("Invalid event time");
    }
    public static DivineEvent begin(UUID id, Key key, Site site, long tick) {
        return new DivineEvent(id, key.type(), key.divinity(), key.other(), site, tick, Math.addExact(tick, key.type().duration));
    }
    public Key key() { return new Key(type, divinity, other); }
    public boolean activeAt(long tick) { return tick < end; }
    /** Ordinal of the pulse that covers this tick, or -1 outside the event. */
    public long pulseAt(long tick) { return tick < start || tick >= end ? -1 : (tick - start) / PULSE; }
    public DivineEvent rebase(long from, long to) {
        if (to >= from) return this;
        long shift = from - to;
        return new DivineEvent(id, type, divinity, other, site, Math.max(0, start - shift), end - shift);
    }
}
