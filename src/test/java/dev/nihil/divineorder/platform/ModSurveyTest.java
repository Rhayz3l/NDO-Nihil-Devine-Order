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
    private static final Mod SODIUM = new Mod("sodium", "Sodium", "Sodium is a powerful rendering engine for Minecraft which greatly improves frame rates and micro-stutter, while fixing many graphical issues", false);
    /** None of them speaks of protecting land. Only some were verified. */
    private static final List<Mod> SILENT = List.of(SODIUM,
        new Mod("lithium", "Lithium", "Lithium is a free and open-source optimization mod for Minecraft which makes a wide range of performance improvements to the game.", false),
        new Mod("ferritecore", "FerriteCore", "Reduces memory usage", false),
        new Mod("indium", "Indium", "Sodium addon providing support for the Fabric Rendering API, based on Indigo", false),
        new Mod("modmenu", "Mod Menu", "Adds a mod menu to view the list of mods you have installed.", false),
        new Mod("fabric-api", "Fabric API", "Core API module providing key hooks and intercompatibility features.", false),
        new Mod("fabric-events-interaction-v0", "Fabric Events Interaction (v0)", "Events for player interaction with blocks and entities.", false),
        new Mod("carpet", "Carpet Mod", "Carpet made out of fabric", false),
        new Mod("create", "Create", "Technology that empowers the player.", false),
        new Mod("trinkets", "Trinkets", "Adds a data-driven accessory system to Minecraft", false),
        new Mod("voicechat", "Simple Voice Chat", "A working voice chat in Minecraft!", false),
        new Mod("worldedit", "WorldEdit", "WorldEdit is an easy-to-use in-game world editor for Minecraft, supporting both single- and multi-player.", false),
        new Mod("bluemap", "BlueMap", "A 3d-map of your Minecraft worlds view-able in your browser using three.js (WebGL)", false),
        new Mod("universal-graves", "Universal Graves", "Fully customisable grave mod that works server side!", false),
        // These speak of protection or claims, but not of the world.
        new Mod("armor-nerf", "Armor Nerf", "Nerfs armor and protection by a configurable amount to make PvP less of a slap fight.", false),
        new Mod("thornsrework", "Thorns Rework", "Reworks Thorns retaliation and adds projectile protection.", false),
        new Mod("dailyrewards", "DailyRewards", "DailyRewards allow you to claim your Hypixel daily rewards in game.", false),
        new Mod("clickvillagers", "ClickVillagers", "Pick villagers up, change their biomes, claim them and much more!", false),
        // Locks on containers, which no manifestation touches.
        new Mod("htm", "Hey That's Mine", "Serverside container locking mod for fabric", false),
        new Mod("common-protection-api", "Common Protection API", "General API for mods to check area protection", false),
        new Mod("silent", null, null, false));
    private static final List<Mod> PROTECTION = List.of(
        new Mod("flan", "Flan", "A claiming mod for fabric", false),
        new Mod("goml", "Get Off My Lawn ReServed", "Keep people off your lawn with claims!", false),
        new Mod("ftbchunks", "FTB Chunks", "Claim chunks to protect your base from griefers!", false),
        new Mod("cadmus", "Cadmus", "A land claiming mod that allows users to claim land to protect your home from thieves, bandits and monsters, and admins to claim land with region flags and advanced protection.", false),
        new Mod("itsours", "ItsOurs", "Claim your land!", false),
        new Mod("yawp", "Yet Another World Protector", "Yet Another World Protector (YAWP) is a server-side mod to protect your creations.", false),
        new Mod("leukocyte", "Leukocyte", "World protection", false),
        new Mod("factions", "Factions Mod", "Highly customizable, lightweight and elegant Factions mod for the Fabric loader", false),
        new Mod("openpartiesandclaims", "Open Parties and Claims", "Adds a party system and chunk claims.", false),
        // Small mods that no list knows.
        new Mod("estate", "Estate", "Land claims for survival servers: a flat claim budget for everyone", false),
        new Mod("safe-zone", "Safe Zone", "Server-side land-claim protection for Fabric with Golden Hoe claiming", false),
        new Mod("bigbangregions", "BigBang Regions", "Territorial protection system for BigBang Craft", false),
        new Mod("orbis", "Orbis", "A modern, multi-platform region protection plugin for Minecraft: Java Edition.", false),
        new Mod("libreria_claims", "Libreria Claims", "Protects against others building", false),
        new Mod("sewing-machine", "Sewing Machine", "A mod for sewing your worlds chunks together. Provides chunk claiming and other server utilities.", false),
        new Mod("nullprotect", "NullProtect", "Server protection suit", false),
        new Mod("simpleclaims", "SimpleClaims", null, false),
        new Mod("nogrief", null, "", false),
        new Mod("visitor_protection", "Visitor Protection", "Lets anyone join while only configured builders can edit the world.", false));

    private static Decisions harmless(String... ids) { return new Decisions(Set.of(), Set.of(ids)); }

    /** Saying nothing about protection is no evidence. Only the verified mods are trusted without the owner. */
    @Test void aModThatSaysNothingStaysUnknown() {
        var verified = Set.of("sodium", "lithium", "ferritecore", "fabric-api", "fabric-events-interaction-v0", "common-protection-api");
        for (var mod : SILENT) {
            assertEquals(verified.contains(mod.id()) ? Kind.NON_PROTECTION : Kind.UNKNOWN, ModSurvey.kind(mod, Decisions.NONE), mod.id());
            assertEquals(Kind.NON_PROTECTION, ModSurvey.kind(mod, harmless(mod.id())), mod.id());
            // A declaration concerns one mod, not its neighbours.
            assertEquals(ModSurvey.kind(mod, Decisions.NONE), ModSurvey.kind(mod, harmless("another_mod")), mod.id());
        }
    }
    @Test void protectionModsAreFound() {
        for (var mod : PROTECTION) assertEquals(Kind.PROTECTION, ModSurvey.kind(mod, Decisions.NONE), mod.id());
        assertEquals(Kind.HIDDEN_ORES, ModSurvey.kind(new Mod("antixray", "AntiXray", "This mod implements Papers 0367-Anti-Xray.patch!", false), Decisions.NONE));
    }
    @Test void noProtectionIsVerifiedAsHarmless() {
        assertTrue(Collections.disjoint(ModSurvey.VERIFIED, ModSurvey.KNOWN));
        for (var id : ModSurvey.VERIFIED) assertFalse(ModSurvey.describesProtection(new Mod(id, "", "", false)), id);
        for (var id : ModSurvey.KNOWN) {
            assertEquals(Kind.PROTECTION, ModSurvey.kind(new Mod(id, null, null, false), harmless(id)), id);
            assertEquals(Kind.PROTECTION, ModSurvey.kind(new Mod(id, null, null, true), Decisions.NONE), id);
        }
    }
    /** A mod can be packed inside another one. Only a library that starts no code follows the mod around it. */
    @Test void onlyAPassiveLibraryNeedsNoDecision() throws Exception {
        assertEquals(Kind.NON_PROTECTION, ModSurvey.kind(new Mod("org_example_trees", "trees", "", true), Decisions.NONE));
        assertEquals(Kind.PROTECTION, ModSurvey.kind(new Mod("claim-api", "Claim API", "", true), Decisions.NONE));
        assertEquals(Kind.PROTECTION, ModSurvey.kind(new Mod("org_example_trees", "trees", "", true), new Decisions(Set.of("org_example_trees"), Set.of())));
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
    @Test void theOwnerDecidesExceptForKnownProtection() throws Exception {
        var file = temp.resolve("nihil-protection.properties");
        assertEquals(Decisions.NONE, ModSurvey.read(file));
        Files.writeString(file, "# notes\nprotection = lithium , \nnon-protection=visitor_protection,flan,antixray\n");
        var decisions = ModSurvey.read(file);
        assertEquals(new Decisions(Set.of("lithium"), Set.of("visitor_protection", "flan", "antixray")), decisions);
        assertEquals(decisions, ModSurvey.read(file));
        assertEquals(Kind.PROTECTION, ModSurvey.kind(SILENT.get(1), decisions));
        assertEquals(Kind.NON_PROTECTION, ModSurvey.kind(PROTECTION.get(PROTECTION.size() - 1), decisions));
        assertEquals(Kind.NON_PROTECTION, ModSurvey.kind(new Mod("antixray", "AntiXray", "", false), decisions));
        assertEquals(Kind.PROTECTION, ModSurvey.kind(PROTECTION.get(0), decisions));
        // An empty file decides nothing.
        Files.writeString(file, "");
        assertEquals(Decisions.NONE, ModSurvey.read(file));
    }
    /** A mistake in the file must neither trust a mod nor silently drop one that the owner wanted to protect. */
    @Test void aFileWithAMistakeIsRefused() throws Exception {
        var file = temp.resolve("nihil-protection.properties");
        for (var content : List.of("protections=flan", "generic=create", "non-protection=a\nprotection\\u00zz=b", "non-protection=*", "non-protection=create*",
            "non-protection=create trinkets", "non-protection=Create", "non-protection=create;trinkets", "protection=estate\nprotection=orbis",
            "protection=estate\nnon-protection=create,estate", "\uFEFFnon-protection=create")) {
            Files.writeString(file, content);
            assertThrows(IOException.class, () -> ModSurvey.read(file), content);
        }
        Files.write(file, new byte[] {'p', 'r', 'o', 't', 'e', 'c', 't', 'i', 'o', 'n', '=', (byte) 0xff});
        assertThrows(IOException.class, () -> ModSurvey.read(file));
        Files.delete(file); Files.createDirectory(file);
        assertThrows(IOException.class, () -> ModSurvey.read(file));
    }
}
