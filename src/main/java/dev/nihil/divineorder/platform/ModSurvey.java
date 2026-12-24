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
 * server owner answers for it. Evidence concerns one exact version, because an update can change what a mod does.
 * Saying nothing about protection is no evidence, so every other mod stays unknown, and an unknown mod is a refusal.
 */
final class ModSurvey {
    private ModSurvey() {}
    enum Kind {
        /** Verified, or declared by the owner, to protect nothing. It grants nothing: it only stops being a refusal. */
        NON_PROTECTION("protects nothing"),
        /** Hides ores from players, which concerns only a private reveal. */
        HIDDEN_ORES("hides ores"),
        /** Decides who may change an area. Until it answers, every manifestation is denied. */
        PROTECTION("protection"),
        /** Nobody knows what it does. Until it answers or is declared, every manifestation is denied. */
        UNKNOWN("unknown");
        final String words;
        Kind(String words) { this.words = words; }
    }
    /**
     * One installed mod.
     * @param library packed inside another mod, without any code that starts by itself
     * @param container the mod whose file holds this one, or null
     */
    record Mod(String id, String version, String name, String description, boolean library, Mod container) {
        /** The way every list names a mod in one version. */
        String at() { return id + "@" + version; }
        /** Exactly the text that the owner can write. Anything else, such as an unfilled placeholder, is no version. */
        boolean readable() { return version != null && VERSION.matcher(version).matches(); }
    }
    /** @param reason in plain words, for the owner */
    record Verdict(Kind kind, String reason) {}
    /**
     * What the server owner declared. Trust names a mod in one version, as in "some_mod@1.2.3".
     * @param protection ids alone, because a refusal holds for every version
     * @param providers the mods whose provider NDO may call on the server thread
     */
    record Decisions(Set<String> protection, Set<String> nonProtection, Set<String> despiteDescription, Set<String> providers) {
        static final Decisions NONE = new Decisions(Set.of(), Set.of(), Set.of(), Set.of());
    }

    /** Verified claim mods. Nobody can declare them harmless. */
    static final Set<String> KNOWN = Set.of("flan", "goml", "openpartiesandclaims", "ftbchunks", "cadmus", "itsours",
        "yawp", "leukocyte", "factions");
    /** Verified in the source of AntiXray: it filters the chunks sent to players and refuses no action. */
    private static final Set<String> ORE_HIDING = Set.of("antixray@1.4.8");
    /**
     * Mods whose provider was followed in the source of this version, down to every call: it answers from memory, and
     * never waits for a file, the network, a lock or another thread. NDO calls no other provider, because the server
     * thread cannot take back a call that does not return.
     */
    static final Set<String> PROVIDERS = Set.of("flan@1.21.1-1.11.0");
    /** Its description speaks of protection, but it only passes questions on to the claim mods that register with it. */
    static final String COMMON_API = "common-protection-api";
    /** Mods that decide on no action of a player. An entry needs the source of that version and a run of the build next to it. */
    static final Set<String> VERIFIED = Set.of(("""
        sodium@0.6.13+mc1.21.1 lithium@0.15.4+mc1.21.1 ferritecore@7.0.2-hotfix common-protection-api@1.0.0
        lingua_bib@1.21.1-1.0.0 fabricloader@0.20.1 mixinextras@0.5.5
        fabric-api@0.116.19+1.21.1 fabric-api-base@0.4.42+6573ed8c19 fabric-api-lookup-api-v1@1.6.72+7b3d111d19
        fabric-biome-api-v1@13.0.31+d527f9fd19 fabric-block-api-v1@1.1.0+0bc3503219 fabric-block-view-api-v2@1.0.11+ebb2264e19
        fabric-blockrenderlayer-v1@1.1.52+0af3f5a719 fabric-client-tags-api-v1@1.2.1+1eb36c0719
        fabric-command-api-v1@1.2.49+f71b366f19 fabric-command-api-v2@2.2.28+6ced4dd919 fabric-commands-v0@0.2.66+df3654b319
        fabric-content-registries-v0@8.0.20+b559734419 fabric-convention-tags-v1@2.1.7+7f945d5b19
        fabric-convention-tags-v2@2.12.0+c3656daa19 fabric-crash-report-info-v1@0.2.29+0af3f5a719
        fabric-data-attachment-api-v1@1.4.8+5b36e0f719 fabric-data-generation-api-v1@20.3.2+7439032a19
        fabric-dimensions-v1@4.0.1+65213ef819 fabric-entity-events-v1@1.8.0+2b27e0a419
        fabric-events-interaction-v0@0.7.14+ba9dae0619 fabric-game-rule-api-v1@1.0.53+6ced4dd919
        fabric-gametest-api-v1@2.0.6+6fc22b9919 fabric-item-api-v1@11.3.1+467044f319 fabric-item-group-api-v1@4.1.8+def88e3a19
        fabric-key-binding-api-v1@1.0.47+0af3f5a719 fabric-keybindings-v0@0.2.45+df3654b319
        fabric-lifecycle-events-v1@2.6.0+0865547519 fabric-loot-api-v2@3.0.16+3f89f5a519 fabric-loot-api-v3@1.0.4+3f89f5a519
        fabric-message-api-v1@6.0.14+8aaf3aca19 fabric-model-loading-api-v1@2.1.0+b4d813fc19
        fabric-networking-api-v1@4.3.1+d30f6a7919 fabric-object-builder-api-v1@15.2.2+40875a9319
        fabric-particles-v1@4.0.2+6573ed8c19 fabric-recipe-api-v1@5.0.16+2475392c19 fabric-registry-sync-v0@5.3.2+e3eddc2119
        fabric-renderer-api-v1@3.4.1+b4d813fc19 fabric-renderer-indigo@1.7.1+c705a49c19
        fabric-renderer-registries-v1@3.2.71+df3654b319 fabric-rendering-data-attachment-v1@0.3.49+73761d2e19
        fabric-rendering-fluids-v1@3.1.6+1daea21519 fabric-rendering-v0@1.1.74+df3654b319 fabric-rendering-v1@5.2.1+f44c2eea19
        fabric-resource-conditions-api-v1@4.4.0+7439032a19 fabric-resource-loader-v0@1.3.2+c57a902519
        fabric-screen-api-v1@2.0.26+639b4c0719 fabric-screen-handler-api-v1@1.3.91+b559734419
        fabric-sound-api-v1@1.0.23+6573ed8c19 fabric-tag-api-v1@1.3.1+1eb36c0719 fabric-transfer-api-v1@5.4.5+9eaf054019
        fabric-transitive-access-wideners-v1@6.2.0+45b9699719""").strip().split("\\s+"));
    private static final Pattern NAME = Pattern.compile("\\b(\\w*claims|claim|claiming|\\w*protect\\w*|factions?|\\w*grief\\w*)\\b");
    private static final String LAND = "(land|chunks?|regions?|areas?|territor\\w+|bases?|builds?|creations?|spawn|plots?)";
    private static final Pattern DESCRIPTION = Pattern.compile("\\b" + LAND + "\\W+(claim|protect)\\w*|\\bworld protect\\w*|" +
        "\\b(claim|protect)\\w*\\W+((your|their|the|my|own|an?|his|her|other|players?|s)\\W+)*" + LAND + "\\b|" +
        "\\bclaiming mod\\b|\\b(anti\\W?)?grief\\w*");
    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9-_]{1,63}");
    private static final Pattern VERSION = Pattern.compile("(?=.*[0-9])[0-9A-Za-z][0-9A-Za-z.+_~-]{0,127}");
    private static final String PROTECTION_KEY = "protection", HARMLESS_KEY = "non-protection",
        OVERRULE_KEY = "non-protection-despite-description", PROVIDERS_KEY = "providers";
    /** Entries of fabric.mod.json that cannot start code or change a class. */
    private static final Set<String> PASSIVE = Set.of("schemaVersion", "id", "version", "provides", "environment", "jars", "depends",
        "recommends", "suggests", "conflicts", "breaks", "name", "description", "authors", "contributors", "contact", "license", "icon", "custom");

    static Verdict judge(Mod mod, Decisions decisions) {
        if (KNOWN.contains(mod.id())) return new Verdict(Kind.PROTECTION, "a known claim mod");
        if (decisions.protection().contains(mod.id())) return new Verdict(Kind.PROTECTION, "declared under " + PROTECTION_KEY);
        if (mod.id().equals("nihil")) return new Verdict(Kind.NON_PROTECTION, "NDO itself");
        var verified = versions(mod.id(), VERIFIED); var declared = versions(mod.id(), decisions.nonProtection());
        boolean described = !mod.id().equals(COMMON_API) && describesProtection(mod);
        if (mod.readable()) {
            if (VERIFIED.contains(mod.at())) return new Verdict(Kind.NON_PROTECTION, "verified in this version");
            if (decisions.despiteDescription().contains(mod.at())) return new Verdict(Kind.NON_PROTECTION, "declared under " + OVERRULE_KEY + " for this version");
            if (!described && declared.contains(mod.version())) return new Verdict(Kind.NON_PROTECTION, "declared under " + HARMLESS_KEY + " for this version");
            if (ORE_HIDING.contains(mod.at())) return new Verdict(Kind.HIDDEN_ORES, "verified in this version");
        }
        var overruled = versions(mod.id(), decisions.despiteDescription());
        if (described) return new Verdict(Kind.PROTECTION, "describes itself as a protection" +
            (!overruled.isEmpty() ? ", and " + OVERRULE_KEY + " names only version " + String.join(", ", overruled)
                : declared.isEmpty() ? "" : ", which " + HARMLESS_KEY + " cannot overrule"));
        // Its code runs only when another mod calls it, and that mod is judged by itself.
        if (mod.library()) return new Verdict(Kind.NON_PROTECTION, "a library that starts no code");
        // A file trusted in one version is trusted with its known parts. Fabric API alone has fifty of them.
        if (!verified.isEmpty() && mod.container() != null && judge(mod.container(), decisions).kind() == Kind.NON_PROTECTION)
            return new Verdict(Kind.NON_PROTECTION, "part of " + mod.container().id() + " " + mod.container().version());
        if (!mod.readable()) return new Verdict(Kind.UNKNOWN, "its version cannot be read");
        var other = new TreeSet<>(verified); other.addAll(declared); other.addAll(overruled); other.addAll(versions(mod.id(), ORE_HIDING));
        return new Verdict(Kind.UNKNOWN, other.isEmpty() ? "nobody has classified it" : "classified only for version " + String.join(", ", other));
    }
    /** Whether NDO may run the provider of a mod on the server thread, where nobody can stop it. */
    static boolean mayAsk(Mod mod, Decisions decisions) {
        return mod.readable() && (PROVIDERS.contains(mod.at()) || decisions.providers().contains(mod.at()));
    }
    private static Set<String> versions(String id, Set<String> entries) {
        var versions = new TreeSet<String>();
        for (var entry : entries) if (id(entry).equals(id)) versions.add(entry.substring(id.length() + 1));
        return versions;
    }
    static String id(String entry) { return entry.contains("@") ? entry.substring(0, entry.indexOf('@')) : entry; }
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
    /**
     * Reads the four lists. A file with a mistake is refused as a whole, because a line that means something else than
     * its author thinks is worse than no line.
     */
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
        unknown.removeAll(Set.of(PROTECTION_KEY, HARMLESS_KEY, OVERRULE_KEY, PROVIDERS_KEY));
        if (!unknown.isEmpty()) throw new IOException("Unknown keys in " + file + ": " + unknown);
        var decisions = new Decisions(entries(file, values, PROTECTION_KEY), entries(file, values, HARMLESS_KEY),
            entries(file, values, OVERRULE_KEY), entries(file, values, PROVIDERS_KEY));
        for (var harmless : List.of(decisions.nonProtection(), decisions.despiteDescription())) for (var entry : harmless)
            if (decisions.protection().contains(id(entry))) throw new IOException("Both a protection and none in " + file + ": " + id(entry));
        return decisions;
    }
    private static Set<String> entries(Path file, Properties values, String key) throws IOException {
        var entries = new TreeSet<String>();
        for (var part : values.getProperty(key, "").split(",")) {
            var entry = part.strip();
            if (entry.isEmpty()) continue;
            // Also refuses wildcards and ranges. Each mod in each version is a decision of its own.
            var words = entry.split("@", -1); boolean versioned = !key.equals(PROTECTION_KEY);
            if (words.length != (versioned ? 2 : 1) || !ID.matcher(words[0]).matches() || versioned && !VERSION.matcher(words[1]).matches())
                throw new IOException("In " + file + " the key " + key + " takes " + (versioned ? "id@version" : "ids without a version") + ", not " + entry);
            entries.add(entry);
        }
        return Collections.unmodifiableSet(entries);
    }
}
