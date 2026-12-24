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
    /** In the version that NDO verified, if there is one. */
    private static Mod mod(String id, String name, String description) {
        var version = ModSurvey.VERIFIED.stream().filter(entry -> ModSurvey.id(entry).equals(id)).map(entry -> entry.substring(id.length() + 1)).findFirst();
        return new Mod(id, version.orElse("1.2.3"), name, description, false, null);
    }
    private static Mod in(String version, Mod mod) { return new Mod(mod.id(), version, mod.name(), mod.description(), mod.library(), mod.container()); }
    private static Mod inside(Mod container, boolean library, Mod mod) { return new Mod(mod.id(), mod.version(), mod.name(), mod.description(), library, container); }
    private static Kind kind(Mod mod, Decisions decisions) { return ModSurvey.judge(mod, decisions).kind(); }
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
    private static final Mod BUNDLE = mod("bundle", "Bundle", "");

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
        for (var entry : ModSurvey.VERIFIED) {
            var id = ModSurvey.id(entry); var version = entry.substring(id.length() + 1);
            assertEquals(Kind.NON_PROTECTION, kind(new Mod(id, version, "", "", false, null), Decisions.NONE), entry);
            for (var other : List.of(version + ".1", version + "-beta", "0" + version, version.split("\\+")[0] + "+other", "99.0.0")) {
                var mod = new Mod(id, other, "", "", false, null);
                assertEquals(Kind.UNKNOWN, kind(mod, Decisions.NONE), mod.at());
                assertEquals("classified only for version " + version, ModSurvey.judge(mod, Decisions.NONE).reason());
                assertEquals(Kind.NON_PROTECTION, kind(mod, harmless(mod.at())), mod.at());
            }
        }
        var trinkets = mod("trinkets", "Trinkets", "");
        assertEquals(Kind.NON_PROTECTION, kind(in("3.10.0", trinkets), harmless("trinkets@3.9.0", "trinkets@3.10.0")));
        assertEquals(new Verdict(Kind.UNKNOWN, "classified only for version 3.10.0, 3.9.0"), ModSurvey.judge(in("3.11.0", trinkets), harmless("trinkets@3.9.0", "trinkets@3.10.0")));
        assertEquals(Kind.HIDDEN_ORES, kind(in("1.4.8", mod("antixray", "AntiXray", "")), Decisions.NONE));
        assertEquals(Kind.UNKNOWN, kind(in("1.4.9", mod("antixray", "AntiXray", "")), Decisions.NONE));
        // The version of NDO is the one that is running.
        assertEquals(Kind.NON_PROTECTION, kind(in("9.9", mod("nihil", "NDO", "")), Decisions.NONE));
    }
    @Test void aVersionThatCannotBeReadIsNeverTrusted() {
        for (var version : Arrays.asList(null, "", " ", "${version}", "@VERSION@", "unspecified", "1.0 beta", "1.0,2.0", "1.*", "[1.0,2.0)", ">=1.0", "1".repeat(200))) {
            for (var id : List.of("sodium", "trinkets")) {
                var mod = new Mod(id, version, "", "", false, null);
                var decisions = new Decisions(Set.of(), Set.of(id + "@" + version), Set.of(id + "@" + version), Set.of(id + "@" + version));
                assertEquals(new Verdict(Kind.UNKNOWN, "its version cannot be read"), ModSurvey.judge(mod, decisions), mod.at());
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
        var accepted = new Decisions(Set.of(), Set.of(), Set.of(), Set.of("goml@1.2.3", "flan@1.21.1-1.12.9"));
        assertTrue(ModSurvey.mayAsk(goml, accepted));
        assertFalse(ModSurvey.mayAsk(in("1.2.4", goml), accepted));
        assertTrue(ModSurvey.mayAsk(in("1.21.1-1.12.9", flan), accepted));
        // Neither list stands for the other.
        assertFalse(ModSurvey.mayAsk(mod("trinkets", "", ""), harmless("trinkets@1.2.3")));
        assertEquals(Kind.UNKNOWN, kind(mod("trinkets", "", ""), new Decisions(Set.of(), Set.of(), Set.of(), Set.of("trinkets@1.2.3"))));
        assertEquals(Kind.PROTECTION, kind(goml, accepted));
    }
    @Test void protectionModsAreFound() {
        for (var mod : PROTECTION) assertEquals(Kind.PROTECTION, kind(mod, Decisions.NONE), mod.id());
        assertEquals(Kind.HIDDEN_ORES, kind(in("1.4.8", mod("antixray", "AntiXray", "This mod implements Papers 0367-Anti-Xray.patch!")), Decisions.NONE));
    }
    @Test void noProtectionIsVerifiedAsHarmless() {
        for (var entry : ModSurvey.VERIFIED) {
            assertTrue(entry.matches("[a-z0-9_-]+@\\S+"), entry);
            assertFalse(ModSurvey.KNOWN.contains(ModSurvey.id(entry)), entry);
            if (!ModSurvey.id(entry).equals(ModSurvey.COMMON_API)) assertFalse(ModSurvey.describesProtection(new Mod(ModSurvey.id(entry), "1", "", "", false, null)), entry);
        }
        for (var id : ModSurvey.KNOWN) {
            var everything = new Decisions(Set.of(), Set.of(id + "@1"), Set.of(id + "@1"), Set.of(id + "@1"));
            assertEquals(Kind.PROTECTION, kind(new Mod(id, "1", null, null, false, null), everything), id);
            assertEquals(Kind.PROTECTION, kind(new Mod(id, "1", null, null, true, SODIUM), Decisions.NONE), id);
        }
    }
    /** A list pasted from the log must not silence a mod that says it protects the world. That takes a line of its own. */
    @Test void aDescribedProtectionIsNotDeclaredHarmlessByAccident() {
        for (var mod : PROTECTION) assertEquals(Kind.PROTECTION, kind(mod, harmless(mod.at())), mod.id());
        var visitors = PROTECTION.getLast();
        assertEquals("describes itself as a protection, which non-protection cannot overrule", ModSurvey.judge(visitors, harmless(visitors.at())).reason());
        var overruled = new Decisions(Set.of(), Set.of(), Set.of(visitors.at()), Set.of());
        assertEquals(Kind.NON_PROTECTION, kind(visitors, overruled));
        // A verified mod can become a protection with an update.
        var grown = in("99", mod("lithium", "Lithium", "Now protects your land too"));
        assertEquals(Kind.PROTECTION, kind(grown, harmless(grown.at())));
        assertEquals(new Verdict(Kind.PROTECTION, "describes itself as a protection, and non-protection-despite-description names only version 1.2.3"),
            ModSurvey.judge(in("1.2.4", visitors), overruled));
    }
    /** A mod can be packed inside another one. Only a library that starts no code follows the mod around it. */
    @Test void onlyAPassiveLibraryNeedsNoDecision() throws Exception {
        assertEquals(Kind.NON_PROTECTION, kind(inside(BUNDLE, true, mod("org_example_trees", "trees", "")), Decisions.NONE));
        assertEquals(Kind.UNKNOWN, kind(inside(BUNDLE, false, mod("org_example_trees", "trees", "")), harmless(BUNDLE.at())));
        assertEquals(Kind.PROTECTION, kind(inside(BUNDLE, true, mod("claim-api", "Claim API", "")), Decisions.NONE));
        assertEquals(Kind.PROTECTION, kind(inside(BUNDLE, true, mod("org_example_trees", "trees", "")), new Decisions(Set.of("org_example_trees"), Set.of(), Set.of(), Set.of())));
        var file = temp.resolve("fabric.mod.json");
        var passive = "\"schemaVersion\": 1, \"id\": \"trees\", \"version\": \"1\", \"custom\": {\"fabric-loom:generated\": true}";
        Files.writeString(file, "{" + passive + "}");
        assertTrue(ModSurvey.passive(file));
        for (var active : List.of("{" + passive + ", \"entrypoints\": {\"main\": [\"a.B\"]}}", "{" + passive + ", \"mixins\": [\"a.json\"]}",
            "{" + passive + ", \"languageAdapters\": {\"a\": \"a.B\"}}", "{" + passive + ", \"something-new\": 1}",
            "{\"id\": \"trees\", \"initializer\": \"a.B\"}", "{\"id\": \"trees\"}", "{\"schemaVersion\": \"x\"}", "{\"schemaVersion\": []}", "[]", "null", "", "{")) {
            Files.writeString(file, active);
            assertFalse(ModSurvey.passive(file), active);
        }
        assertFalse(ModSurvey.passive(temp.resolve("missing.json")));
    }
    /** Fabric API holds fifty mods. An owner who accepts the file in a new version need not list them. */
    @Test void knownPartsFollowTheFileThatHoldsThem() {
        var api = in("0.116.20+1.21.1", mod("fabric-api", "Fabric API", "")); var part = inside(api, false, in("0.4.43+abc", mod("fabric-api-base", "Fabric API Base", "")));
        assertEquals(Kind.UNKNOWN, kind(part, Decisions.NONE));
        assertEquals(new Verdict(Kind.NON_PROTECTION, "part of fabric-api 0.116.20+1.21.1"), ModSurvey.judge(part, harmless(api.at())));
        assertEquals(Kind.UNKNOWN, kind(part, harmless("fabric-api@0.116.21+1.21.1")));
        assertEquals(Kind.UNKNOWN, kind(in("0.4.43+abc", mod("fabric-api-base", "", "")), harmless(api.at())));
    }
    @Test void theOwnerDecidesExceptForKnownProtection() throws Exception {
        var file = temp.resolve("nihil-protection.properties");
        assertEquals(Decisions.NONE, ModSurvey.read(file));
        Files.writeString(file, "# notes\nprotection = lithium , \nnon-protection=trinkets@3.10.0,trinkets@3.9.0,flan@1.2.3,antixray@1.4.9+1.21.1\n" +
            "non-protection-despite-description = visitor_protection@1.2.3\nproviders=goml@1.12.0+1.21,flan@1.21.1-1.12.9\n");
        var decisions = ModSurvey.read(file);
        assertEquals(new Decisions(Set.of("lithium"), Set.of("trinkets@3.10.0", "trinkets@3.9.0", "flan@1.2.3", "antixray@1.4.9+1.21.1"),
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
            "non-protection=create@${version}", "non-protection=create @1.0", "non-protection=create@ 1.0", "protection=estate@1.0")) {
            Files.writeString(file, content);
            assertThrows(IOException.class, () -> ModSurvey.read(file), content);
        }
        Files.write(file, new byte[] {'p', 'r', 'o', 't', 'e', 'c', 't', 'i', 'o', 'n', '=', (byte) 0xff});
        assertThrows(IOException.class, () -> ModSurvey.read(file));
        Files.delete(file); Files.createDirectory(file);
        assertThrows(IOException.class, () -> ModSurvey.read(file));
    }
}
