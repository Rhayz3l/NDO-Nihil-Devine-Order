package dev.nihil.divineorder.application;

import dev.nihil.divineorder.domain.Sin;
import dev.nihil.divineorder.domain.SinAffinities;
import java.util.*;

/**
 * Server-thread owner of the per-character sin affinities. Entries are created lazily on the first change; a known
 * character without an entry reads as neutral. Whether a character exists at all is decided by the
 * {@link SinbearerRegistry} that composes this manager, so affinities can never point at an unknown character.
 */
public final class SinAffinityManager {
    private final Map<UUID, SinAffinities> affinities = new LinkedHashMap<>();
    private boolean dirty;

    SinAffinities find(UUID characterId) {
        return affinities.getOrDefault(Objects.requireNonNull(characterId), SinAffinities.neutral());
    }
    boolean set(UUID characterId, Sin sin, int value) {
        Objects.requireNonNull(characterId);
        SinAffinities next;
        try { next = find(characterId).with(sin, value); }
        catch (IllegalArgumentException invalid) { return false; }
        if (next.equals(find(characterId))) return false;
        affinities.put(characterId, next);
        dirty = true;
        return true;
    }
    boolean adjust(UUID characterId, Sin sin, int delta) {
        Objects.requireNonNull(characterId);
        Objects.requireNonNull(sin);
        var next = find(characterId).adjust(sin, delta);
        if (next.equals(find(characterId))) return false;
        affinities.put(characterId, next);
        dirty = true;
        return true;
    }
    void remove(UUID characterId) {
        if (affinities.remove(Objects.requireNonNull(characterId)) != null) dirty = true;
    }
    public Map<UUID, SinAffinities> snapshot() { return Map.copyOf(affinities); }
    public boolean dirty() { return dirty; }
    public void saved() { dirty = false; }
    public static SinAffinityManager restore(Map<UUID, SinAffinities> affinities) {
        var manager = new SinAffinityManager();
        manager.affinities.putAll(Objects.requireNonNull(affinities));
        return manager;
    }
}
