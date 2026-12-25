package dev.nihil.divineorder.domain;

import java.util.*;

/**
 * One character's irreversible conversion to a sin's path. It records the dead bearer whose vacancy the conversion
 * follows and the tick it happened at; there is no transition out of it in 0.3.0.
 */
public record SinConversion(Sin sin, UUID deceasedBearer, long tick) {
    public SinConversion {
        Objects.requireNonNull(sin);
        Objects.requireNonNull(deceasedBearer);
        if (tick < 0) throw new IllegalArgumentException("Invalid conversion tick");
    }
}
