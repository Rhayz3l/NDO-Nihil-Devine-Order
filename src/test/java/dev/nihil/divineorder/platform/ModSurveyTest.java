package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.platform.ModSurvey.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Almost all of these mods exist and describe themselves in this way. */
class ModSurveyTest {
    @TempDir Path temp;
    private static final Set<String> TRUSTED = new TreeSet<>(ModSurvey.VERIFIED);
    static { TRUSTED.addAll(FabricApi.FILES.keySet()); }
    private static String version(String entry) { return entry.substring(ModSurvey.id(entry).length() + 1); }
    /** In the version and with the content that NDO verified, if there are any. A module of Fabric API then also comes from it, as the loader finds it. */
    private static Mod mod(String id, String name, String description) {
        var at = TRUSTED.stream().filter(entry -> ModSurvey.id(entry).equals(id)).findFirst().orElse(id + "@1.2.3");
        var container = FabricApi.FILES.containsKey(at) && !at.equals(FabricApi.FILE) ? FabricApi.FILE : null;
        return new Mod(id, version(at), name, description, Set.of(), container, FabricApi.FILES.getOrDefault(at, ""));
    }
    private static Mod trusted(String at) { return mod(ModSurvey.id(at), "", ""); }
    private static Mod in(String version, Mod mod) { return new Mod(mod.id(), version, mod.name(), mod.description(), mod.provides(), mod.container(), mod.content()); }
    private static Mod inside(Mod container, Mod mod) { return new Mod(mod.id(), mod.version(), mod.name(), mod.description(), mod.provides(), container.at(), mod.content()); }
    private static Mod standingFor(String other, Mod mod) { return new Mod(mod.id(), mod.version(), mod.name(), mod.description(), Set.of(other), mod.container(), mod.content()); }
    private static Mod changed(Mod mod) { return new Mod(mod.id(), mod.version(), mod.name(), mod.description(), mod.provides(), mod.container(), "0".repeat(64)); }
    private static final Mod FABRIC_API = trusted("fabric-api@0.116.19+1.21.1");
    /** The verdict about the first of these mods when all of them are loaded. */
    private static Verdict verdict(Decisions decisions, Mod mod, Mod... others) {
        var loaded = new ArrayList<>(List.of(mod)); loaded.addAll(List.of(others));
        var found = ModSurvey.judge(loaded, decisions);
        // Every mod has a verdict of its own, in the order of the loader.
        assertEquals(loaded, found.stream().map(Found::mod).toList());
        return found.getFirst().verdict();
    }
    /** Next to the verified Fabric API, without which NDO does not start. */
    private static Verdict judge(Mod mod, Decisions decisions) {
        return mod.id().equals(FABRIC_API.id()) ? verdict(decisions, mod) : verdict(decisions, mod, FABRIC_API);
    }
    private static Kind kind(Mod mod, Decisions decisions) { return judge(mod, decisions).kind(); }
    private static final Mod SODIUM = mod("sodium", "Sodium", "Sodium is a powerful rendering engine for Minecraft which greatly improves frame rates and micro-stutter, while fixing many graphical issues");
    /** None of them speaks of protecting land. Only some were verified. */
    private static final List<Mod> SILENT = List.of(SODIUM,
        mod("lithium", "Lithium", "Lithium is a free and open-source optimization mod for Minecraft which makes a wide range of performance improvements to the game."),
        mod("ferritecore", "FerriteCore", "Reduces memory usage"),
        mod("indium", "Indium", "Sodium addon providing support for the Fabric Rendering API, based on Indigo"),
        mod("modmenu", "Mod Menu", "Adds a mod menu to view the list of mods you have installed."),
        mod("fabric-api", "Fabric API", "Core API module providing key hooks and intercompatibility features."),
        mod("fabric-events-interaction-v0", "Fabric Events Interaction (v0)", "Events for player interaction with blocks and entities."),
        mod("carpet", "Carpet Mod", "Carpet made out of fabric"),
        mod("create", "Create", "Technology that empowers the player."),
        mod("trinkets", "Trinkets", "Adds a data-driven accessory system to Minecraft"),
        mod("voicechat", "Simple Voice Chat", "A working voice chat in Minecraft!"),
        mod("worldedit", "WorldEdit", "WorldEdit is an easy-to-use in-game world editor for Minecraft, supporting both single- and multi-player."),
        mod("bluemap", "BlueMap", "A 3d-map of your Minecraft worlds view-able in your browser using three.js (WebGL)"),
        mod("universal-graves", "Universal Graves", "Fully customisable grave mod that works server side!"),
        // These speak of protection or claims, but not of the world.
        mod("armor-nerf", "Armor Nerf", "Nerfs armor and protection by a configurable amount to make PvP less of a slap fight."),
        mod("thornsrework", "Thorns Rework", "Reworks Thorns retaliation and adds projectile protection."),
        mod("dailyrewards", "DailyRewards", "DailyRewards allow you to claim your Hypixel daily rewards in game."),
        mod("clickvillagers", "ClickVillagers", "Pick villagers up, change their biomes, claim them and much more!"),
        // Locks on containers, which no manifestation touches.
        mod("htm", "Hey That's Mine", "Serverside container locking mod for fabric"),
        mod("common-protection-api", "Common Protection API", "General API for mods to check area protection"),
        mod("silent", null, null));
    private static final List<Mod> PROTECTION = List.of(
        mod("flan", "Flan", "A claiming mod for fabric"),
        mod("goml", "Get Off My Lawn ReServed", "Keep people off your lawn with claims!"),
        mod("ftbchunks", "FTB Chunks", "Claim chunks to protect your base from griefers!"),
        mod("cadmus", "Cadmus", "A land claiming mod that allows users to claim land to protect your home from thieves, bandits and monsters, and admins to claim land with region flags and advanced protection."),
        mod("itsours", "ItsOurs", "Claim your land!"),
        mod("yawp", "Yet Another World Protector", "Yet Another World Protector (YAWP) is a server-side mod to protect your creations."),
        mod("leukocyte", "Leukocyte", "World protection"),
        mod("factions", "Factions Mod", "Highly customizable, lightweight and elegant Factions mod for the Fabric loader"),
        mod("openpartiesandclaims", "Open Parties and Claims", "Adds a party system and chunk claims."),
        // Small mods that no list knows.
        mod("estate", "Estate", "Land claims for survival servers: a flat claim budget for everyone"),
        mod("safe-zone", "Safe Zone", "Server-side land-claim protection for Fabric with Golden Hoe claiming"),
        mod("bigbangregions", "BigBang Regions", "Territorial protection system for BigBang Craft"),
        mod("orbis", "Orbis", "A modern, multi-platform region protection plugin for Minecraft: Java Edition."),
        mod("libreria_claims", "Libreria Claims", "Protects against others building"),
        mod("sewing-machine", "Sewing Machine", "A mod for sewing your worlds chunks together. Provides chunk claiming and other server utilities."),
        mod("nullprotect", "NullProtect", "Server protection suit"),
        mod("simpleclaims", "SimpleClaims", null),
        mod("nogrief", null, ""),
        mod("visitor_protection", "Visitor Protection", "Lets anyone join while only configured builders can edit the world."));

    private static Decisions harmless(String... entries) { return new Decisions(Set.of(), Set.of(entries), Set.of(), Set.of()); }
    private static Decisions providers(String... entries) { return new Decisions(Set.of(), Set.of(), Set.of(), Set.of(entries)); }
    private static final Mod BUNDLE = mod("bundle", "Bundle", ""), LIBRARY = mod("org_example_trees", "trees", "");

    /** Saying nothing about protection is no evidence. Only the verified mods are trusted without the owner. */
    @Test void aModThatSaysNothingStaysUnknown() {
        var verified = Set.of("sodium", "lithium", "ferritecore", "fabric-api", "fabric-events-interaction-v0", "common-protection-api");
        for (var mod : SILENT) {
            assertEquals(verified.contains(mod.id()) ? Kind.NON_PROTECTION : Kind.UNKNOWN, kind(mod, Decisions.NONE), mod.id());
            assertEquals(Kind.NON_PROTECTION, kind(mod, harmless(mod.at())), mod.id());
            // A declaration concerns one mod, not its neighbours.
            assertEquals(kind(mod, Decisions.NONE), kind(mod, harmless("another_mod@" + mod.version())), mod.id());
        }
    }
    /** An update can change what a mod does, so trust never moves on to another version by itself. */
    @Test void trustEndsWithTheVersion() {
        for (var entry : TRUSTED) {
            var known = trusted(entry); var version = known.version();
            assertEquals(Kind.NON_PROTECTION, kind(known, Decisions.NONE), entry);
            for (var other : List.of(version + ".1", version + "-beta", "0" + version, version.split("\\+")[0] + "+other", "99.0.0")) {
                var mod = in(other, known);
                assertEquals(new Verdict(Kind.UNKNOWN, "classified only for version " + version, "non-protection"), judge(mod, Decisions.NONE), mod.at());
                assertEquals(Kind.NON_PROTECTION, kind(mod, harmless(mod.at())), mod.at());
            }
        }
        var trinkets = mod("trinkets", "Trinkets", "");
        assertEquals(Kind.NON_PROTECTION, kind(in("3.10.0", trinkets), harmless("trinkets@3.9.0", "trinkets@3.10.0")));
        assertEquals(new Verdict(Kind.UNKNOWN, "classified only for version 3.10.0, 3.9.0", "non-protection"), judge(in("3.11.0", trinkets), harmless("trinkets@3.9.0", "trinkets@3.10.0")));
        assertEquals(Kind.HIDDEN_ORES, kind(in("1.4.8", mod("antixray", "AntiXray", "")), Decisions.NONE));
        assertEquals(Kind.UNKNOWN, kind(in("1.4.9", mod("antixray", "AntiXray", "")), Decisions.NONE));
        // The version of NDO is the one that is running.
        assertEquals(Kind.NON_PROTECTION, kind(in("9.9", mod("nihil", "NDO", "")), Decisions.NONE));
    }
    @Test void aVersionThatCannotBeReadIsNeverTrusted() {
        for (var version : Arrays.asList(null, "", " ", "${version}", "@VERSION@", "unspecified", "1.0 beta", "1.0,2.0", "1.*", "[1.0,2.0)", ">=1.0", "1".repeat(200))) {
            for (var id : List.of("sodium", "trinkets")) {
                var mod = in(version, mod(id, "", ""));
                var decisions = new Decisions(Set.of(), Set.of(id + "@" + version), Set.of(id + "@" + version), Set.of(id + "@" + version));
                assertEquals(new Verdict(Kind.UNKNOWN, "its version cannot be read", ""), judge(mod, decisions), mod.at());
                assertFalse(ModSurvey.mayAsk(mod, decisions), mod.at());
            }
        }
    }
    /** Nobody can stop a provider, so only a checked version of it may be called. */
    @Test void aProviderIsAskedOnlyInACheckedVersion() {
        var flan = mod("flan", "Flan", "A claiming mod for fabric"); var goml = mod("goml", "Get Off My Lawn ReServed", "");
        assertTrue(ModSurvey.mayAsk(in("1.21.1-1.11.0", flan), Decisions.NONE));
        assertFalse(ModSurvey.mayAsk(in("1.21.1-1.11.1", flan), Decisions.NONE));
        assertFalse(ModSurvey.mayAsk(goml, Decisions.NONE));
        var accepted = providers("goml@1.2.3", "flan@1.21.1-1.12.9");
        assertTrue(ModSurvey.mayAsk(goml, accepted));
        assertFalse(ModSurvey.mayAsk(in("1.2.4", goml), accepted));
        assertTrue(ModSurvey.mayAsk(in("1.21.1-1.12.9", flan), accepted));
        // Neither list stands for the other.
        assertFalse(ModSurvey.mayAsk(mod("trinkets", "", ""), harmless("trinkets@1.2.3")));
        assertEquals(new Verdict(Kind.PROTECTION, "declared under providers for this version", ""), judge(mod("trinkets", "", ""), providers("trinkets@1.2.3")));
        assertEquals(new Verdict(Kind.UNKNOWN, "classified only for version 1.2.2", "non-protection"), judge(mod("trinkets", "", ""), providers("trinkets@1.2.2")));
        assertEquals(Kind.PROTECTION, kind(goml, accepted));
    }
    @Test void protectionModsAreFound() {
        for (var mod : PROTECTION) assertEquals(Kind.PROTECTION, kind(mod, Decisions.NONE), mod.id());
        assertEquals(Kind.HIDDEN_ORES, kind(in("1.4.8", mod("antixray", "AntiXray", "This mod implements Papers 0367-Anti-Xray.patch!")), Decisions.NONE));
    }
    @Test void noProtectionIsVerifiedAsHarmless() {
        for (var entry : TRUSTED) {
            assertTrue(entry.matches("[a-z0-9_-]+@\\S+"), entry);
            assertFalse(ModSurvey.KNOWN.contains(ModSurvey.id(entry)), entry);
            if (!ModSurvey.id(entry).equals(ModSurvey.COMMON_API)) assertFalse(ModSurvey.describesProtection(trusted(entry)), entry);
        }
        for (var id : ModSurvey.KNOWN) {
            var claims = new Mod(id, "1", null, null, Set.of(), null, "");
            var everything = new Decisions(Set.of(), Set.of(id + "@1"), Set.of(id + "@1"), Set.of(id + "@1"));
            assertEquals(Kind.PROTECTION, kind(claims, everything), id);
            assertEquals(Kind.PROTECTION, kind(inside(SODIUM, claims), Decisions.NONE), id);
            // A copy under another name says itself what it replaces.
            var copy = standingFor(id, LIBRARY);
            assertEquals(new Verdict(Kind.PROTECTION, "stands in for the claim mod " + id, ""), judge(copy, new Decisions(Set.of(), Set.of(copy.at()), Set.of(copy.at()), Set.of())), id);
        }
    }
    /** A list pasted from the log must not silence a mod that says it protects the world. That takes a line of its own. */
    @Test void aDescribedProtectionIsNotDeclaredHarmlessByAccident() {
        for (var mod : PROTECTION) assertEquals(Kind.PROTECTION, kind(mod, harmless(mod.at())), mod.id());
        var visitors = PROTECTION.getLast();
        assertEquals("describes itself as a protection, which non-protection cannot overrule", judge(visitors, harmless(visitors.at())).reason());
        var overruled = new Decisions(Set.of(), Set.of(), Set.of(visitors.at()), Set.of());
        assertEquals(Kind.NON_PROTECTION, kind(visitors, overruled));
        // A verified mod can become a protection with an update.
        var grown = in("99", mod("lithium", "Lithium", "Now protects your land too"));
        assertEquals(Kind.PROTECTION, kind(grown, harmless(grown.at())));
        assertEquals(new Verdict(Kind.PROTECTION, "describes itself as a protection, and non-protection-despite-description names only version 1.2.3", "non-protection-despite-description"),
            judge(in("1.2.4", visitors), overruled));
    }
    /** Trust in a mod says nothing about what is packed inside it, however deep. */
    @Test void aTrustedContainerDoesNotVouchForWhatItHolds() {
        for (var container : List.of(BUNDLE, SODIUM, FABRIC_API, trusted("flan@1.21.1-1.11.0"))) {
            var library = inside(container, LIBRARY); var deeper = inside(library, mod("org_example_leaves", "leaves", ""));
            var known = container == BUNDLE ? harmless(BUNDLE.at()) : Decisions.NONE;
            assertEquals(new Verdict(Kind.UNKNOWN, "nobody has classified it", "non-protection"), verdict(known, library, container, deeper), container.id());
            assertEquals(new Verdict(Kind.UNKNOWN, "nobody has classified it", "non-protection"), verdict(harmless(BUNDLE.at(), LIBRARY.at()), deeper, library, container), container.id());
        }
        // Nor does the library vouch for the mod around it.
        assertEquals(Kind.UNKNOWN, verdict(harmless(LIBRARY.at()), BUNDLE, inside(BUNDLE, LIBRARY)).kind());
        assertEquals(Kind.PROTECTION, verdict(harmless(BUNDLE.at()), inside(BUNDLE, mod("claim-api", "Claim API", "")), BUNDLE).kind());
    }
    @Test void aNestedLibraryIsTrustedByItsOwnLine() {
        var library = inside(BUNDLE, LIBRARY); var both = harmless(BUNDLE.at(), LIBRARY.at());
        assertEquals(new Verdict(Kind.NON_PROTECTION, "declared under non-protection for this version", ""), verdict(both, library, BUNDLE));
        assertEquals(Kind.NON_PROTECTION, verdict(both, BUNDLE, library).kind());
        // The line names one version, whatever the mod around it is.
        assertEquals(new Verdict(Kind.UNKNOWN, "classified only for version 1.2.3", "non-protection"), verdict(both, in("1.2.4", library), BUNDLE));
        assertEquals(Kind.UNKNOWN, verdict(both, in("99", library), BUNDLE).kind());
        assertEquals(new Verdict(Kind.PROTECTION, "declared under protection", ""), verdict(new Decisions(Set.of(LIBRARY.id()), Set.of(BUNDLE.at()), Set.of(), Set.of()), library, BUNDLE));
    }
    /** A box can hold another version of a mod that NDO knows. This was accepted as a part of the box. */
    @Test void aKnownNameInsideATrustedContainerNeedsItsVersion() {
        var box = harmless(BUNDLE.at());
        for (var entry : TRUSTED) {
            var known = inside(BUNDLE, trusted(entry)); var other = in("99", known);
            assertEquals(new Verdict(Kind.UNKNOWN, "classified only for version " + known.version(), "non-protection"), verdict(box, other, BUNDLE), entry);
            assertEquals(Kind.NON_PROTECTION, verdict(harmless(BUNDLE.at(), other.at()), other, BUNDLE).kind(), entry);
            // A verified name in the right version needs no line, wherever it is packed. A module of Fabric API does:
            // held by another mod it is not the module of the verified file, even with its content.
            if (!known.id().equals(FABRIC_API.id()))
                assertEquals(FabricApi.FILES.containsKey(known.at()) ? Kind.UNKNOWN : Kind.NON_PROTECTION,
                    verdict(box, known, BUNDLE, FABRIC_API).kind(), entry);
        }
        assertEquals("lithium@99", inside(BUNDLE, in("99", mod("lithium", "Lithium", ""))).at());
    }
    /** The loader starts only one of them, but NDO does not depend on that. */
    @Test void twoModsWithOneIdAreBothRefused() {
        var everything = harmless(LIBRARY.at(), "org_example_trees@2.0.0", BUNDLE.at(), "lithium@99", "other@1.2.3");
        var refused = new Verdict(Kind.UNKNOWN, "more than one mod claims the id org_example_trees", "");
        var first = inside(BUNDLE, LIBRARY);
        for (var second : List.of(LIBRARY, in("2.0.0", inside(SODIUM, LIBRARY)), standingFor(LIBRARY.id(), mod("other", "", "")))) {
            assertEquals(refused, verdict(everything, first, second, BUNDLE)); assertEquals(refused, verdict(everything, second, first, BUNDLE));
            assertEquals(Kind.NON_PROTECTION, verdict(everything, BUNDLE, first, second).kind());
        }
        // Neither a verified mod nor a claim mod with a checked provider is an exception.
        for (var known : List.of(trusted("lithium@0.15.4+mc1.21.1"), FABRIC_API, trusted(FabricApi.FILES.keySet().iterator().next()), mod("nihil", "NDO", ""), in("1.21.1-1.11.0", mod("flan", "Flan", ""))))
            for (var second : List.of(inside(BUNDLE, in("99", known)), standingFor(known.id(), LIBRARY)))
                assertEquals(new Verdict(Kind.UNKNOWN, "more than one mod claims the id " + known.id(), ""), verdict(everything, known, second, BUNDLE), known.id());
        // Two mods that stand for a third one, which is not there.
        assertEquals(Kind.UNKNOWN, verdict(everything, standingFor("third", LIBRARY), standingFor("third", mod("other", "", ""))).kind());
        // A mod that names its own id twice claims it once. A refusal of the owner also holds for the other name.
        assertEquals(Kind.NON_PROTECTION, verdict(everything, standingFor(LIBRARY.id(), LIBRARY)).kind());
        assertEquals(Kind.NON_PROTECTION, kind(standingFor("indium", SODIUM), Decisions.NONE));
        assertEquals(Kind.PROTECTION, kind(standingFor("indium", SODIUM), new Decisions(Set.of("indium"), Set.of(), Set.of(), Set.of())));
        // The other name earns no trust.
        assertEquals("nobody has classified it", judge(standingFor("lithium", LIBRARY), harmless("lithium@1.2.3")).reason());
    }
    /** The modules of Fabric API need no line, but only as the verified files and next to the file that holds them. */
    @Test void onlyTheVerifiedFilesOfFabricApiNeedNoLine() {
        assertEquals(50, FabricApi.FILES.size());
        for (var entry : FabricApi.FILES.keySet()) {
            var file = trusted(entry);
            assertTrue(file.content().matches("[0-9a-f]{64}"), entry);
            assertEquals(new Verdict(Kind.NON_PROTECTION, "verified in this version, file unchanged", ""), judge(file, Decisions.NONE), entry);
            assertEquals(new Verdict(Kind.UNKNOWN, "its file is not the verified one of Fabric API", "non-protection"), judge(changed(file), Decisions.NONE), entry);
            assertEquals(Kind.NON_PROTECTION, kind(changed(file), harmless(entry)), entry);
            if (file.id().equals(FABRIC_API.id())) continue;
            var missing = new Verdict(Kind.UNKNOWN, "the verified Fabric API that holds it is not installed", "non-protection");
            var provenance = new Verdict(Kind.UNKNOWN, "it does not come from the verified Fabric API", "non-protection");
            assertEquals(provenance, verdict(Decisions.NONE, inside(BUNDLE, file), BUNDLE), entry);
            // A Fabric API that only calls itself so holds no verified module, even when the owner accepts it.
            assertEquals(missing, verdict(harmless(FABRIC_API.at()), inside(FABRIC_API, file), changed(FABRIC_API)), entry);
            var newer = in("0.116.20+1.21.1", FABRIC_API);
            assertEquals(provenance, verdict(harmless(newer.at()), inside(newer, file), newer), entry);
            // The same verified file held by another mod, or installed by itself, is not the module of that file.
            // The verified Fabric API is installed here, and no second copy of the module is loaded.
            var stray = inside(BUNDLE, file);
            assertEquals(provenance, verdict(Decisions.NONE, stray, BUNDLE, FABRIC_API), entry);
            var standalone = new Mod(file.id(), file.version(), file.name(), file.description(), file.provides(), null, file.content());
            assertEquals(provenance, verdict(Decisions.NONE, standalone, FABRIC_API), entry);
            // A line of the owner for this version still decides it.
            assertEquals(new Verdict(Kind.NON_PROTECTION, "declared under non-protection for this version"),
                verdict(harmless(entry), stray, BUNDLE, FABRIC_API), entry);
        }
        // Nor is the file itself trusted when another mod holds it.
        assertEquals(new Verdict(Kind.UNKNOWN, "it does not come from the verified Fabric API", "non-protection"),
            verdict(Decisions.NONE, inside(BUNDLE, FABRIC_API), BUNDLE), FABRIC_API.at());
        // The name and the place alone earn nothing.
        assertEquals("nobody has classified it", judge(inside(FABRIC_API, mod("fabric-new-api-v1", "Fabric New API", "")), Decisions.NONE).reason());
        assertEquals("nobody has classified it", judge(inside(FABRIC_API, LIBRARY), Decisions.NONE).reason());
        // This module is not in the distributed file. Only the runs of the build install it.
        assertEquals("nobody has classified it", judge(mod("fabric-gametest-api-v1", "", ""), Decisions.NONE).reason());
    }
    @Test void theOwnerDecidesExceptForKnownProtection() throws Exception {
        var file = temp.resolve("nihil-protection.properties");
        assertEquals(Decisions.NONE, ModSurvey.read(file));
        Files.writeString(file, "# notes\nprotection = lithium , \nnon-protection=trinkets@3.10.0,trinkets@3.9.0,antixray@1.4.9+1.21.1\n" +
            "non-protection-despite-description = visitor_protection@1.2.3\nproviders=goml@1.12.0+1.21,flan@1.21.1-1.12.9\n");
        var decisions = ModSurvey.read(file);
        assertEquals(new Decisions(Set.of("lithium"), Set.of("trinkets@3.10.0", "trinkets@3.9.0", "antixray@1.4.9+1.21.1"),
            Set.of("visitor_protection@1.2.3"), Set.of("goml@1.12.0+1.21", "flan@1.21.1-1.12.9")), decisions);
        assertEquals(decisions, ModSurvey.read(file));
        // A refusal holds for every version, even a verified one.
        assertEquals(Kind.PROTECTION, kind(SILENT.get(1), decisions));
        assertEquals(Kind.PROTECTION, kind(in("99", SILENT.get(1)), decisions));
        assertEquals(Kind.NON_PROTECTION, kind(PROTECTION.getLast(), decisions));
        assertEquals(Kind.NON_PROTECTION, kind(in("1.4.9+1.21.1", mod("antixray", "AntiXray", "")), decisions));
        assertEquals(Kind.PROTECTION, kind(PROTECTION.getFirst(), decisions));
        // An empty file decides nothing.
        Files.writeString(file, "");
        assertEquals(Decisions.NONE, ModSurvey.read(file));
    }
    /** A mistake in the file must neither trust a mod nor silently drop one that the owner wanted to protect. */
    @Test void aFileWithAMistakeIsRefused() throws Exception {
        var file = temp.resolve("nihil-protection.properties");
        for (var content : List.of("protections=flan", "generic=create@1", "non-protection=a@1\nprotection\\u00zz=b", "non-protection=*", "non-protection=create*@1",
            "non-protection=create@1 trinkets@1", "non-protection=Create@1", "non-protection=create@1;trinkets@1", "protection=estate\nprotection=orbis",
            "protection=estate\nnon-protection=create@1,estate@1", "protection=estate\nnon-protection-despite-description=estate@1", "\uFEFFnon-protection=create@1",
            // A version is needed, exactly one, and nothing that stands for several.
            "non-protection=create", "providers=goml", "non-protection-despite-description=create", "non-protection=create@", "non-protection=@1.0", "non-protection=create@*",
            "non-protection=create@1.*", "non-protection=create@>=1.0", "non-protection=create@[1.0,2.0)", "non-protection=create@1.0@2.0", "non-protection=create@latest",
            "non-protection=create@${version}", "non-protection=create @1.0", "non-protection=create@ 1.0", "protection=estate@1.0",
            // The same decision twice, two different ones about one mod, or one that nobody can make.
            "non-protection=create@1.0,trinkets@1.0,create@1.0", "protection=estate,estate", "providers=goml@1.0, goml@1.0", "non-protection=create@1.0\nnon-protection-despite-description=create@1.0",
            "providers=trinkets@1.0\nnon-protection=create@1.0,trinkets@1.0", "providers=trinkets@1.0\nnon-protection=trinkets@2.0", "providers=trinkets@1.0\nnon-protection-despite-description=trinkets@1.0",
            "non-protection=flan@1.21.1-1.11.0", "non-protection-despite-description=goml@1.0", "non-protection=trinkets@1.0,openpartiesandclaims@0.25.2")) {
            Files.writeString(file, content);
            assertThrows(IOException.class, () -> ModSurvey.read(file), content);
        }
        Files.write(file, new byte[] {'p', 'r', 'o', 't', 'e', 'c', 't', 'i', 'o', 'n', '=', (byte) 0xff});
        assertThrows(IOException.class, () -> ModSurvey.read(file));
        Files.delete(file); Files.createDirectory(file);
        assertThrows(IOException.class, () -> ModSurvey.read(file));
    }
}
