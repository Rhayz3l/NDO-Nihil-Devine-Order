package dev.nihil.divineorder.platform;

import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Decides how far each installed mod is trusted. A mod is trusted only on evidence: somebody read its source, or the
 * server owner answers for it. Saying nothing about protection is no evidence, so every other mod stays unknown, and
 * an unknown mod is a refusal.
 */
final class ModSurvey {
    private ModSurvey() {}
    enum Kind {
        /** Verified, or declared by the owner, to protect nothing. It grants nothing: it only stops being a refusal. */
        NON_PROTECTION,
        /** Hides ores from players, which concerns only a private reveal. */
        HIDDEN_ORES,
        /** Decides who may change an area. Until it answers, every manifestation is denied. */
        PROTECTION,
        /** Nobody knows what it does. Until it answers or is declared, every manifestation is denied. */
        UNKNOWN
    }
    /** @param library packed inside another mod, without any code that starts by itself */
    record Mod(String id, String name, String description, boolean library) {}
    /** What the server owner declared. */
    record Decisions(Set<String> protection, Set<String> nonProtection) {
        static final Decisions NONE = new Decisions(Set.of(), Set.of());
    }

    /** Verified claim mods. Nobody can declare them harmless. */
    static final Set<String> KNOWN = Set.of("flan", "goml", "openpartiesandclaims", "ftbchunks", "cadmus", "itsours",
        "yawp", "leukocyte", "factions");
    /** Verified in the source of AntiXray for 1.21: it filters the chunks sent to players and refuses no action. */
    private static final Set<String> ORE_HIDING = Set.of("antixray");
    /** Its description speaks of protection, but it only passes questions on to the claim mods that register with it. */
    static final String COMMON_API = "common-protection-api";
    /**
     * Mods that decide on no action of a player. A mod enters this list only when its source was checked and the build
     * runs NDO next to it. For every other mod the owner decides. The rest of the list is the loader and Fabric API.
     */
    static final Set<String> VERIFIED = Set.of(("""
        nihil sodium lithium ferritecore lingua_bib fabricloader mixinextras fabric-api fabric-api-base
        fabric-api-lookup-api-v1 fabric-biome-api-v1 fabric-block-api-v1 fabric-block-view-api-v2 fabric-blockrenderlayer-v1
        fabric-client-tags-api-v1 fabric-command-api-v1 fabric-command-api-v2 fabric-commands-v0 fabric-content-registries-v0
        fabric-convention-tags-v1 fabric-convention-tags-v2 fabric-crash-report-info-v1 fabric-data-attachment-api-v1
        fabric-data-generation-api-v1 fabric-dimensions-v1 fabric-entity-events-v1 fabric-events-interaction-v0
        fabric-game-rule-api-v1 fabric-gametest-api-v1 fabric-item-api-v1 fabric-item-group-api-v1 fabric-key-binding-api-v1
        fabric-keybindings-v0 fabric-lifecycle-events-v1 fabric-loot-api-v2 fabric-loot-api-v3 fabric-message-api-v1
        fabric-model-loading-api-v1 fabric-networking-api-v1 fabric-object-builder-api-v1 fabric-particles-v1
        fabric-recipe-api-v1 fabric-registry-sync-v0 fabric-renderer-api-v1 fabric-renderer-indigo
        fabric-renderer-registries-v1 fabric-rendering-data-attachment-v1 fabric-rendering-fluids-v1 fabric-rendering-v0
        fabric-rendering-v1 fabric-resource-conditions-api-v1 fabric-resource-loader-v0 fabric-screen-api-v1
        fabric-screen-handler-api-v1 fabric-sound-api-v1 fabric-tag-api-v1 fabric-transfer-api-v1
        fabric-transitive-access-wideners-v1""").strip().split("\\s+"));
    private static final Pattern NAME = Pattern.compile("\\b(\\w*claims|claim|claiming|\\w*protect\\w*|factions?|\\w*grief\\w*)\\b");
    private static final String LAND = "(land|chunks?|regions?|areas?|territor\\w+|bases?|builds?|creations?|spawn|plots?)";
    private static final Pattern DESCRIPTION = Pattern.compile("\\b" + LAND + "\\W+(claim|protect)\\w*|\\bworld protect\\w*|" +
        "\\b(claim|protect)\\w*\\W+((your|their|the|my|own|an?|his|her|other|players?|s)\\W+)*" + LAND + "\\b|" +
        "\\bclaiming mod\\b|\\b(anti\\W?)?grief\\w*");
    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9-_]{1,63}");
    /** Entries of fabric.mod.json that cannot start code or change a class. */
    private static final Set<String> PASSIVE = Set.of("schemaVersion", "id", "version", "provides", "environment", "jars", "depends",
        "recommends", "suggests", "conflicts", "breaks", "name", "description", "authors", "contributors", "contact", "license", "icon", "custom");

    static Kind kind(Mod mod, Decisions decisions) {
        if (KNOWN.contains(mod.id()) || decisions.protection().contains(mod.id())) return Kind.PROTECTION;
        if (VERIFIED.contains(mod.id()) || mod.id().equals(COMMON_API) || decisions.nonProtection().contains(mod.id())) return Kind.NON_PROTECTION;
        if (ORE_HIDING.contains(mod.id())) return Kind.HIDDEN_ORES;
        if (describesProtection(mod)) return Kind.PROTECTION;
        // Its code runs only when another mod calls it, and that mod is judged by itself.
        return mod.library() ? Kind.NON_PROTECTION : Kind.UNKNOWN;
    }
    /** The signs are wide on purpose. They never make a mod trusted, they only tell the owner to look twice. */
    static boolean describesProtection(Mod mod) {
        return NAME.matcher(words(mod.id() + " " + mod.name())).find() || DESCRIPTION.matcher(words(mod.description())).find();
    }
    private static String words(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT).replace('_', ' ').replace('-', ' ');
    }
    /** Whether a mod declares nothing but data about itself. Anything unexpected in the file counts as active. */
    static boolean passive(Path metadata) {
        try (var in = Files.newBufferedReader(metadata)) {
            var json = JsonParser.parseReader(in).getAsJsonObject();
            return json.has("schemaVersion") && json.get("schemaVersion").getAsInt() == 1 && PASSIVE.containsAll(json.keySet());
        } catch (IOException | JsonParseException | IllegalStateException | UnsupportedOperationException | NumberFormatException unreadable) { return false; }
    }
    /** Reads the keys "protection" and "non-protection", two lists of mod ids. A file with a mistake is refused as a whole. */
    static Decisions read(Path file) throws IOException {
        if (Files.notExists(file)) return Decisions.NONE;
        // The last of two equal keys would win and silently drop what the first one declared.
        var values = new Properties() {
            @Override public synchronized Object put(Object key, Object value) {
                if (containsKey(key)) throw new IllegalArgumentException("Key written twice: " + key);
                return super.put(key, value);
            }
        };
        try (var in = Files.newBufferedReader(file)) { values.load(in); }
        catch (IllegalArgumentException malformed) { throw new IOException("Invalid file " + file + ": " + malformed.getMessage(), malformed); }
        var unknown = new TreeSet<>(values.stringPropertyNames());
        unknown.removeAll(Set.of("protection", "non-protection"));
        if (!unknown.isEmpty()) throw new IOException("Unknown keys in " + file + ": " + unknown);
        var decisions = new Decisions(ids(file, values.getProperty("protection", "")), ids(file, values.getProperty("non-protection", "")));
        var both = new TreeSet<>(decisions.protection()); both.retainAll(decisions.nonProtection());
        if (!both.isEmpty()) throw new IOException("Mods in both lists of " + file + ": " + both);
        return decisions;
    }
    private static Set<String> ids(Path file, String list) throws IOException {
        var ids = new TreeSet<String>();
        for (var part : list.split(",")) {
            var id = part.strip();
            if (id.isEmpty()) continue;
            // Also refuses wildcards. Each mod is a decision of its own.
            if (!ID.matcher(id).matches()) throw new IOException("Not a mod id in " + file + ": " + id);
            ids.add(id);
        }
        return Collections.unmodifiableSet(ids);
    }
}
