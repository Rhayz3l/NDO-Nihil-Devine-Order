package dev.nihil.divineorder.platform;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Decides how far each loaded mod is trusted. A mod is trusted only on evidence: somebody read its source, or the
 * server owner answers for it. Evidence concerns one exact version, because an update can change what a mod does.
 * Saying nothing about protection is no evidence, so every other mod stays unknown, and an unknown mod is a refusal.
 *
 * <p>A mod packed inside another one is judged like all others. The mod around it does not vouch for it, and neither does
 * its fabric.mod.json: a library that declares no code can still run, as a Java service, as a data pack or because
 * another mod calls it.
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
        /** Nobody knows what it does. Until the owner classifies it, every manifestation is denied, whoever answers for it. */
        UNKNOWN("unknown");
        final String words;
        Kind(String words) { this.words = words; }
    }
    /**
     * One loaded mod.
     * @param provides other ids that it claims to stand for
     * @param container the mod whose file holds this one, as "id@version", or null. Shown to the owner, and the origin
     *     that the exception for the modules of Fabric API requires; it never vouches for this mod by itself
     * @param content SHA-256 of its file, or nothing. Read only for the files that {@link FabricApi} lists
     */
    record Mod(String id, String version, String name, String description, Set<String> provides, String container, String content) {
        /** The way every list names a mod in one version. */
        String at() { return id + "@" + version; }
        /** Exactly the text that the owner can write. Anything else, such as an unfilled placeholder, is no version. */
        boolean readable() { return version != null && VERSION.matcher(version).matches(); }
        /** All the ids that other mods can take it for. */
        Set<String> ids() { var ids = new TreeSet<>(provides); ids.add(id); return ids; }
    }
    /**
     * @param reason in plain words, for the owner
     * @param key where the owner can name this mod in this version to change the verdict, or nothing when no line can
     */
    record Verdict(Kind kind, String reason, String key) {
        Verdict(Kind kind, String reason) { this(kind, reason, ""); }
        /** Neither NDO nor a line of the owner can say which mod this is. */
        boolean undecidable() { return kind == Kind.UNKNOWN && key.isEmpty(); }
    }
    /** One mod and why it stands where it stands. */
    record Found(Mod mod, Verdict verdict) {}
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
    /**
     * Mods that decide on no action of a player. An entry needs the source of that version and a run of the build next to
     * it. The files of Fabric API are in {@link FabricApi}.
     */
    static final Set<String> VERIFIED = Set.of(("""
        sodium@0.6.13+mc1.21.1 lithium@0.15.4+mc1.21.1 ferritecore@7.0.2-hotfix common-protection-api@1.0.0
        lingua_bib@1.21.1-1.0.0 rtree-3i-lite-fabric@0.3.0 fabricloader@0.20.1 mixinextras@0.5.5""").strip().split("\\s+"));
    private static final Pattern NAME = Pattern.compile("\\b(\\w*claims|claim|claiming|\\w*protect\\w*|factions?|\\w*grief\\w*)\\b");
    private static final String LAND = "(land|chunks?|regions?|areas?|territor\\w+|bases?|builds?|creations?|spawn|plots?)";
    private static final Pattern DESCRIPTION = Pattern.compile("\\b" + LAND + "\\W+(claim|protect)\\w*|\\bworld protect\\w*|" +
        "\\b(claim|protect)\\w*\\W+((your|their|the|my|own|an?|his|her|other|players?|s)\\W+)*" + LAND + "\\b|" +
        "\\bclaiming mod\\b|\\b(anti\\W?)?grief\\w*");
    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9-_]{1,63}");
    private static final Pattern VERSION = Pattern.compile("(?=.*[0-9])[0-9A-Za-z][0-9A-Za-z.+_~-]{0,127}");
    static final String PROTECTION_KEY = "protection", HARMLESS_KEY = "non-protection",
        OVERRULE_KEY = "non-protection-despite-description", PROVIDERS_KEY = "providers";

    /**
     * Judges every loaded mod by itself. Together they matter in two ways only: no two may claim the same id, and the
     * modules of Fabric API need the Fabric API that was verified, and must come from it.
     */
    static List<Found> judge(List<Mod> mods, Decisions decisions) {
        var claims = new HashMap<String, Integer>();
        for (var mod : mods) for (var id : mod.ids()) claims.merge(id, 1, Integer::sum);
        boolean fabricApi = mods.stream().anyMatch(FabricApi::distributed);
        return mods.stream().map(mod -> {
            var shared = mod.ids(); shared.removeIf(id -> claims.get(id) == 1);
            return new Found(mod, shared.isEmpty() ? judge(mod, decisions, fabricApi)
                : new Verdict(Kind.UNKNOWN, "more than one mod claims the id " + String.join(", ", shared)));
        }).toList();
    }
    private static Verdict judge(Mod mod, Decisions decisions, boolean fabricApi) {
        if (KNOWN.contains(mod.id())) return new Verdict(Kind.PROTECTION, "a known claim mod");
        for (var other : mod.provides()) if (KNOWN.contains(other)) return new Verdict(Kind.PROTECTION, "stands in for the claim mod " + other);
        if (!Collections.disjoint(mod.ids(), decisions.protection())) return new Verdict(Kind.PROTECTION, "declared under " + PROTECTION_KEY);
        if (mod.id().equals("nihil")) return new Verdict(Kind.NON_PROTECTION, "NDO itself");
        var declared = versions(mod.id(), decisions.nonProtection()); boolean file = FabricApi.FILES.containsKey(mod.at());
        boolean described = !mod.id().equals(COMMON_API) && describesProtection(mod);
        if (mod.readable()) {
            if (VERIFIED.contains(mod.at())) return new Verdict(Kind.NON_PROTECTION, "verified in this version");
            if (file && fabricApi && FabricApi.expectedOrigin(mod) && FabricApi.unchanged(mod)) return new Verdict(Kind.NON_PROTECTION, "verified in this version, file unchanged");
            if (decisions.despiteDescription().contains(mod.at())) return new Verdict(Kind.NON_PROTECTION, "declared under " + OVERRULE_KEY + " for this version");
            if (!described && declared.contains(mod.version())) return new Verdict(Kind.NON_PROTECTION, "declared under " + HARMLESS_KEY + " for this version");
            if (ORE_HIDING.contains(mod.at())) return new Verdict(Kind.HIDDEN_ORES, "verified in this version");
        }
        var overruled = versions(mod.id(), decisions.despiteDescription());
        if (described) return new Verdict(Kind.PROTECTION, "describes itself as a protection" +
            (!overruled.isEmpty() ? ", and " + OVERRULE_KEY + " names only version " + String.join(", ", overruled)
                : declared.isEmpty() ? "" : ", which " + HARMLESS_KEY + " cannot overrule"), mod.readable() ? OVERRULE_KEY : "");
        if (!mod.readable()) return new Verdict(Kind.UNKNOWN, "its version cannot be read");
        // Whoever answers questions about protection is one. It denies until it really answers.
        if (mayAsk(mod, decisions)) return new Verdict(Kind.PROTECTION, "declared under " + PROVIDERS_KEY + " for this version");
        if (file) return new Verdict(Kind.UNKNOWN, !FabricApi.unchanged(mod) ? "its file is not the verified one of Fabric API"
            : !FabricApi.expectedOrigin(mod) ? "it does not come from the verified Fabric API"
            : "the verified Fabric API that holds it is not installed", HARMLESS_KEY);
        var other = new TreeSet<>(declared); other.addAll(overruled);
        for (var list : List.of(VERIFIED, FabricApi.FILES.keySet(), ORE_HIDING, PROVIDERS, decisions.providers())) other.addAll(versions(mod.id(), list));
        return new Verdict(Kind.UNKNOWN, other.isEmpty() ? "nobody has classified it" : "classified only for version " + String.join(", ", other), HARMLESS_KEY);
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
        for (var harmless : List.of(decisions.nonProtection(), decisions.despiteDescription())) for (var entry : harmless) {
            if (decisions.protection().contains(id(entry))) throw new IOException("Both a protection and none in " + file + ": " + id(entry));
            // Whoever is asked about protection is a protection. Harmless as well, it would pass even when it never answers.
            if (decisions.providers().stream().anyMatch(other -> id(other).equals(id(entry)))) throw new IOException("Both a provider and harmless in " + file + ": " + id(entry));
            if (KNOWN.contains(id(entry))) throw new IOException("A known claim mod cannot be declared harmless, as in " + file + ": " + entry);
        }
        for (var entry : decisions.nonProtection())
            if (decisions.despiteDescription().contains(entry)) throw new IOException("Declared harmless in two ways in " + file + ": " + entry);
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
            if (!entries.add(entry)) throw new IOException("In " + file + " the key " + key + " names " + entry + " twice");
        }
        return Collections.unmodifiableSet(entries);
    }
}
