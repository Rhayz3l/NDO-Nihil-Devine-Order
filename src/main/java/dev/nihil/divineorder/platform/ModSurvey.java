package dev.nihil.divineorder.platform;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Separates the mods that protect the world from every other mod, by what they say about themselves. A generic mod
 * grants nothing: it only stops being a reason to refuse. The signs are wide on purpose, because a mod wrongly taken
 * for a protection costs one line of configuration, and a missed protection costs a change nobody allowed.
 */
final class ModSurvey {
    private ModSurvey() {}
    enum Kind {
        /** No sign of protecting anything. */
        GENERIC,
        /** Hides ores from players, which concerns only a private reveal. */
        HIDDEN_ORES,
        /** Decides who may change an area. Until it answers, every manifestation is denied. */
        PROTECTION
    }
    record Mod(String id, String name, String description, boolean clientOnly) {}
    /** What the server owner decided about mods that these signs judge wrongly. */
    record Decisions(Set<String> protection, Set<String> generic) {
        static final Decisions NONE = new Decisions(Set.of(), Set.of());
    }

    /** Verified claim mods. Nobody can declare them generic. */
    static final Set<String> KNOWN = Set.of("flan", "goml", "openpartiesandclaims", "ftbchunks", "cadmus", "itsours",
        "yawp", "leukocyte", "factions");
    private static final Set<String> ORE_HIDING = Set.of("antixray");
    /** Its description speaks of protection, but it only passes questions on to the claim mods that register with it. */
    static final String COMMON_API = "common-protection-api";
    private static final Pattern NAME = Pattern.compile("\\b(\\w*claims|claim|claiming|\\w*protect\\w*|factions?|\\w*grief\\w*)\\b");
    private static final String LAND = "(land|chunks?|regions?|areas?|territor\\w+|bases?|builds?|creations?|spawn|plots?)";
    private static final Pattern DESCRIPTION = Pattern.compile("\\b" + LAND + "\\W+(claim|protect)\\w*|\\bworld protect\\w*|" +
        "\\b(claim|protect)\\w*\\W+((your|their|the|my|own|an?|his|her|other|players?|s)\\W+)*" + LAND + "\\b|" +
        "\\bclaiming mod\\b|\\b(anti\\W?)?grief\\w*");

    static Kind kind(Mod mod, Decisions decisions) {
        if (KNOWN.contains(mod.id()) || decisions.protection().contains(mod.id())) return Kind.PROTECTION;
        // A client mod is absent from the server and cannot protect it from anyone.
        if (mod.clientOnly() || mod.id().equals(COMMON_API) || decisions.generic().contains(mod.id())) return Kind.GENERIC;
        if (ORE_HIDING.contains(mod.id())) return Kind.HIDDEN_ORES;
        return NAME.matcher(words(mod.id() + " " + mod.name())).find() || DESCRIPTION.matcher(words(mod.description())).find()
            ? Kind.PROTECTION : Kind.GENERIC;
    }
    private static String words(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT).replace('_', ' ').replace('-', ' ');
    }
    /** Reads the keys "protection" and "generic", two lists of mod ids. A file with a mistake is refused as a whole. */
    static Decisions read(Path file) throws IOException {
        if (Files.notExists(file)) return Decisions.NONE;
        var values = new Properties();
        try (var in = Files.newBufferedReader(file)) { values.load(in); }
        catch (IllegalArgumentException malformed) { throw new IOException("Invalid file: " + file, malformed); }
        var unknown = new TreeSet<>(values.stringPropertyNames());
        unknown.removeAll(Set.of("protection", "generic"));
        if (!unknown.isEmpty()) throw new IOException("Unknown keys in " + file + ": " + unknown);
        return new Decisions(ids(values.getProperty("protection", "")), ids(values.getProperty("generic", "")));
    }
    private static Set<String> ids(String list) {
        var ids = new TreeSet<String>();
        for (var id : list.split(",")) if (!id.isBlank()) ids.add(id.strip());
        return Collections.unmodifiableSet(ids);
    }
}
