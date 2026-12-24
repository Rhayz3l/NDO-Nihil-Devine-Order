package dev.nihil.divineorder.domain;

import java.util.Objects;

/** Relations between divinities start neutral in every world and change only through recorded acts of faith. */
public final class DivineRelations {
    private DivineRelations() {}
    public static final int THRESHOLD = 30;
    public enum Stance {
        HOSTILE, NEUTRAL, ALLIED;
        public static Stance of(int value) { return value <= -THRESHOLD ? HOSTILE : value >= THRESHOLD ? ALLIED : NEUTRAL; }
    }
    /** Unordered pair of distinct divinities, stored in catalog order. */
    public record Pair(Divinity first, Divinity second) {
        public Pair {
            Objects.requireNonNull(first); Objects.requireNonNull(second);
            if (first == second) throw new IllegalArgumentException("A relation needs two divinities");
            if (first.ordinal() > second.ordinal()) { var swap = first; first = second; second = swap; }
        }
    }
}
