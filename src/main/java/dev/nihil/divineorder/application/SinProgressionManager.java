package dev.nihil.divineorder.application;

import dev.nihil.divineorder.domain.Sin;
import dev.nihil.divineorder.domain.SinProgression;
import java.util.*;

/**
 * Server-thread storage of the per-character sin progressions. Whether an unlock is allowed — affinity,
 * prerequisite, current definitions — is decided by the {@link SinbearerRegistry} before it records anything here,
 * so this manager only ever stores validated unlocks. Entries appear lazily on the first unlock.
 */
public final class SinProgressionManager {
    private final Map<UUID, SinProgression> progressions = new LinkedHashMap<>();
    private boolean dirty;

    SinProgression find(UUID characterId) {
        return progressions.getOrDefault(Objects.requireNonNull(characterId), SinProgression.empty());
    }
    void recordUnlock(UUID characterId, Sin sin, String abilityId, int revision) {
        progressions.put(characterId, find(characterId).withUnlocked(sin, abilityId, revision));
        dirty = true;
    }
    /** Drops every unlock outside the chosen sin, as a conversion does; no entry is created when nothing changes. */
    void clearOtherTrees(UUID characterId, Sin chosen) {
        var next = find(characterId);
        for (var sin : Sin.values()) if (sin != chosen) next = next.cleared(sin);
        if (next.equals(find(characterId))) return;
        progressions.put(characterId, next);
        dirty = true;
    }
    void remove(UUID characterId) {
        if (progressions.remove(Objects.requireNonNull(characterId)) != null) dirty = true;
    }
    public Map<UUID, SinProgression> snapshot() { return Map.copyOf(progressions); }
    public boolean dirty() { return dirty; }
    public void saved() { dirty = false; }
    public static SinProgressionManager restore(Map<UUID, SinProgression> progressions) {
        var manager = new SinProgressionManager();
        manager.progressions.putAll(Objects.requireNonNull(progressions));
        return manager;
    }
}
