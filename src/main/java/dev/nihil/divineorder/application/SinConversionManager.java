package dev.nihil.divineorder.application;

import dev.nihil.divineorder.domain.SinConversion;
import java.util.*;

/**
 * Server-thread storage of the per-character sin conversions. Whether a conversion is allowed is decided by the
 * {@link SinbearerRegistry} before it records anything here; entries are never removed or rewritten while their
 * character exists, which is what makes a conversion irreversible.
 */
public final class SinConversionManager {
    private final Map<UUID, SinConversion> conversions = new LinkedHashMap<>();
    private boolean dirty;

    Optional<SinConversion> find(UUID characterId) {
        return Optional.ofNullable(conversions.get(Objects.requireNonNull(characterId)));
    }
    void record(UUID characterId, SinConversion conversion) {
        conversions.put(Objects.requireNonNull(characterId), Objects.requireNonNull(conversion));
        dirty = true;
    }
    void remove(UUID characterId) {
        if (conversions.remove(Objects.requireNonNull(characterId)) != null) dirty = true;
    }
    public Map<UUID, SinConversion> snapshot() { return Map.copyOf(conversions); }
    public boolean dirty() { return dirty; }
    public void saved() { dirty = false; }
    public static SinConversionManager restore(Map<UUID, SinConversion> conversions) {
        var manager = new SinConversionManager();
        manager.conversions.putAll(Objects.requireNonNull(conversions));
        return manager;
    }
}
