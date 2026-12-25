package dev.nihil.divineorder.domain;

import java.util.*;

/**
 * One appointment to a sin. The first appointment of a sin has no predecessor; every later one succeeds the bearer
 * appointed before it. Appointments are append-only: the register never rewrites them.
 */
public record Succession(Sin sin, UUID previous, UUID next, Reason reason, long tick) {
    public enum Reason { FIRST, SUCCESSION }

    public Succession {
        Objects.requireNonNull(sin);
        Objects.requireNonNull(next);
        Objects.requireNonNull(reason);
        if (tick < 0) throw new IllegalArgumentException("Invalid succession tick");
        if (reason == Reason.FIRST && previous != null) throw new IllegalArgumentException("First bearer has no predecessor");
        if (reason == Reason.SUCCESSION && (previous == null || previous.equals(next)))
            throw new IllegalArgumentException("A successor needs a different predecessor");
    }
}
