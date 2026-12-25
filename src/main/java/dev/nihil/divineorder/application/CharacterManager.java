package dev.nihil.divineorder.application;

import dev.nihil.divineorder.domain.Character;
import java.util.*;

/**
 * Server-thread owner of the named characters. A character belongs to exactly one player. Who may create or remove
 * one, and what a character already committed to a sin may still do, is decided by the {@link SinbearerRegistry}
 * that composes this manager.
 */
public final class CharacterManager {
    private final Map<UUID, Character> characters = new LinkedHashMap<>();
    private boolean dirty;

    public boolean create(UUID id, UUID player, String name) {
        Objects.requireNonNull(id);
        Objects.requireNonNull(player);
        if (characters.containsKey(id)) return false;
        Character character;
        try { character = new Character(id, player, name); }
        catch (IllegalArgumentException invalid) { return false; }
        characters.put(id, character);
        dirty = true;
        return true;
    }
    public Optional<Character> find(UUID id) { return Optional.ofNullable(characters.get(Objects.requireNonNull(id))); }
    public List<Character> ofPlayer(UUID player) {
        Objects.requireNonNull(player);
        return characters.values().stream().filter(c -> c.player().equals(player)).toList();
    }
    public List<Character> characters() { return List.copyOf(characters.values()); }
    /** Removes a character. Callers who must protect registered bearers check that before calling this. */
    boolean remove(UUID id) {
        if (characters.remove(Objects.requireNonNull(id)) == null) return false;
        dirty = true;
        return true;
    }
    public boolean dirty() { return dirty; }
    public void saved() { dirty = false; }
    public static CharacterManager restore(List<Character> characters) {
        var manager = new CharacterManager();
        for (var character : characters) manager.characters.put(character.id(), character);
        return manager;
    }
}
