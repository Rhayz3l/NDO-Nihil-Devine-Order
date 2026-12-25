package dev.nihil.divineorder.domain;

import java.util.*;

/**
 * One bearer of one sin, through one character. A bearer is active while alive; at most one bearer of a sin is alive
 * at a time, which the registry enforces. Death is final: it is what opens the sin to a successor.
 */
public record Sinbearer(UUID id, Sin sin, UUID character, Vital vital) {
    public enum Vital { ALIVE, DEAD }

    public Sinbearer {
        Objects.requireNonNull(id);
        Objects.requireNonNull(sin);
        Objects.requireNonNull(character);
        Objects.requireNonNull(vital);
    }
    public boolean active() { return vital == Vital.ALIVE; }
    public Sinbearer markDead() {
        if (!active()) throw new IllegalStateException("Sin-bearer is not alive");
        return new Sinbearer(id, sin, character, Vital.DEAD);
    }
}
