package dev.nihil.divineorder.domain;

import java.util.*;

/**
 * One character's affinities toward the seven sins: a value for every sin, missing ones neutral. The bounds are the
 * ones already used for divinity affinities ({@link Religion#MIN_AFFINITY}..{@link Religion#MAX_AFFINITY}); what
 * moves these values is a server-side decision of later blocks, not a rule defined here.
 */
public record SinAffinities(Map<Sin, Integer> values) {
    public SinAffinities {
        Objects.requireNonNull(values);
        var copy = new EnumMap<Sin, Integer>(Sin.class);
        for (var sin : Sin.values()) {
            int n = values.getOrDefault(sin, 0);
            if (n < Religion.MIN_AFFINITY || n > Religion.MAX_AFFINITY) throw new IllegalArgumentException("Invalid sin affinity");
            copy.put(sin, n);
        }
        values = Collections.unmodifiableMap(copy);
    }
    public static SinAffinities neutral() { return new SinAffinities(Map.of()); }
    public int get(Sin sin) { return values.get(Objects.requireNonNull(sin)); }
    public SinAffinities with(Sin sin, int value) {
        Objects.requireNonNull(sin);
        if (value < Religion.MIN_AFFINITY || value > Religion.MAX_AFFINITY) throw new IllegalArgumentException("Invalid sin affinity");
        var copy = new EnumMap<Sin, Integer>(values);
        copy.put(sin, value);
        return new SinAffinities(copy);
    }
    /** Moves one affinity by {@code delta}, clamped to the same bounds used everywhere else. */
    public SinAffinities adjust(Sin sin, int delta) {
        long next = (long) get(sin) + delta;
        int clamped = (int) Math.max(Religion.MIN_AFFINITY, Math.min(Religion.MAX_AFFINITY, next));
        return with(sin, clamped);
    }
    /** The sin with the highest affinity; ties break in {@link Sin} declaration order. */
    public Sin strongest() {
        Sin best = Sin.PRIDE;
        for (var sin : Sin.values()) if (get(sin) > get(best)) best = sin;
        return best;
    }
}
