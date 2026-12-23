package dev.nihil.divineorder.domain;

import dev.nihil.divineorder.domain.Religion.Village;
import java.util.Objects;
import java.util.UUID;

/** How the faithful of one consecrated village regard one player. Independent of affinity and village support. */
public final class Reputation {
    private Reputation() {}
    public enum Regard {
        SHUNNED, STRANGER, WELCOMED, REVERED;
        public static Regard of(int value) {
            return value <= -30 ? SHUNNED : value >= 70 ? REVERED : value >= 30 ? WELCOMED : STRANGER;
        }
    }
    public record Key(UUID player, Village village) {
        public Key { Objects.requireNonNull(player); Objects.requireNonNull(village); }
    }
}
