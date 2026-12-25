package dev.nihil.divineorder.domain;

import java.util.*;

/** One named character owned by exactly one player. The name is data supplied when the character is created. */
public record Character(UUID id, UUID player, String name) {
    public Character {
        Objects.requireNonNull(id);
        Objects.requireNonNull(player);
        Objects.requireNonNull(name);
        name = name.strip();
        if (name.isEmpty() || name.length() > 64 || name.chars().anyMatch(Character::isControl))
            throw new IllegalArgumentException("Invalid character name");
    }
    private static boolean isControl(int codePoint) { return java.lang.Character.isISOControl(codePoint); }
}
