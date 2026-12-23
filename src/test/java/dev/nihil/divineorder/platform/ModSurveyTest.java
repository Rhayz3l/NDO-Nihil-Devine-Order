package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.platform.ModSurvey.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Ids, names and descriptions are copied from the fabric.mod.json files of real mods. */
class ModSurveyTest {
    @TempDir Path temp;
    private static final Mod SODIUM = new Mod("sodium", "Sodium", "Sodium is a powerful rendering engine for Minecraft which greatly improves frame rates and micro-stutter, while fixing many graphical issues", true);
    private static final List<Mod> GENERIC = List.of(SODIUM,
        new Mod("lithium", "Lithium", "Lithium is a free and open-source optimization mod for Minecraft which makes a wide range of performance improvements to the game.", false),
        new Mod("ferritecore", "FerriteCore", "Reduces memory usage", false),
        new Mod("indium", "Indium", "Sodium addon providing support for the Fabric Rendering API, based on Indigo", true),
        new Mod("modmenu", "Mod Menu", "Adds a mod menu to view the list of mods you have installed.", true),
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

    @Test void genericModsAreNotTakenForProtection() {
        for (var mod : GENERIC) assertEquals(Kind.GENERIC, ModSurvey.kind(mod, Decisions.NONE), mod.id());
    }
    @Test void protectionModsAreFound() {
        for (var mod : PROTECTION) assertEquals(Kind.PROTECTION, ModSurvey.kind(mod, Decisions.NONE), mod.id());
        assertEquals(Kind.HIDDEN_ORES, ModSurvey.kind(new Mod("antixray", "AntiXray", "This mod implements Papers 0367-Anti-Xray.patch!", false), Decisions.NONE));
    }
    @Test void theOwnerDecidesExceptForKnownProtection() throws Exception {
        var file = temp.resolve("nihil-protection.properties");
        assertEquals(Decisions.NONE, ModSurvey.read(file));
        Files.writeString(file, "# notes\nprotection = lithium , \ngeneric=visitor_protection,flan,antixray\n");
        var decisions = ModSurvey.read(file);
        assertEquals(new Decisions(Set.of("lithium"), Set.of("visitor_protection", "flan", "antixray")), decisions);
        assertEquals(Kind.PROTECTION, ModSurvey.kind(GENERIC.get(1), decisions));
        assertEquals(Kind.GENERIC, ModSurvey.kind(PROTECTION.get(PROTECTION.size() - 1), decisions));
        assertEquals(Kind.GENERIC, ModSurvey.kind(new Mod("antixray", "AntiXray", "", false), decisions));
        assertEquals(Kind.PROTECTION, ModSurvey.kind(PROTECTION.get(0), decisions));
    }
    /** A mistake in the file must not silently drop a mod that the owner wanted to protect. */
    @Test void aFileWithAMistakeIsRefused() throws Exception {
        var file = temp.resolve("nihil-protection.properties");
        for (var content : List.of("protections=flan", "generic=a\nprotection\\u00zz=b")) {
            Files.writeString(file, content);
            assertThrows(IOException.class, () -> ModSurvey.read(file));
        }
        Files.delete(file); Files.createDirectory(file);
        assertThrows(IOException.class, () -> ModSurvey.read(file));
    }
}
