package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.Divinity;
import dev.nihil.divineorder.platform.InfluenceGameTest.Scene;
import dev.nihil.divineorder.platform.InfluenceProtection.Setup;
import dev.nihil.divineorder.platform.ModSurvey.Found;
import dev.nihil.divineorder.platform.ModSurvey.Kind;
import dev.nihil.divineorder.platform.WorldProtection.Decision;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSource;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Blocks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import java.util.function.Supplier;
import static dev.nihil.divineorder.platform.InfluenceGameTest.*;
import static dev.nihil.divineorder.platform.ProtectionGameTest.clears;
import static dev.nihil.divineorder.platform.ProtectionGameTest.inTurn;
import static dev.nihil.divineorder.platform.ProtectionGameTest.installation;
import static dev.nihil.divineorder.platform.ProtectionGameTest.within;

/** What the configuration file does to the mods that are really installed, and what a slow provider costs. */
public class TrustGameTest implements FabricGameTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("NDO GameTest");
    /** Fabric API and those of its 49 modules that a dedicated server loads. */
    private static final int SERVER_FILES = 38;
    /** The mod of the tests in its real version, and the module that runs them, which people do not install. */
    static final String PROVIDER = "providers=nihil_test@0.2.0\n", MODULE = "fabric-gametest-api-v1@2.0.6+6fc22b9919";

    /** What an owner of this server has to name, except one mod, together with more entries. */
    static String harmless(String except, String... more) {
        var mods = new ArrayList<>(List.of(MODULE));
        if (loaded(Stranger.MOD)) mods.addAll(Stranger.PARTS);
        // Loom rewrites the modules of Fabric API, so in development they are not the verified files.
        if (FabricLoader.getInstance().isDevelopmentEnvironment()) for (var mod : loadedMods()) if (mod.startsWith("fabric-") && !mod.equals(MODULE)) mods.add(mod);
        mods.removeIf(entry -> ModSurvey.id(entry).equals(except));
        mods.addAll(List.of(more));
        return "non-protection=" + String.join(",", mods) + "\n";
    }
    static String accepted() { return PROVIDER + harmless(""); }
    /** Everything that Fabric Loader started, asked without the help of NDO. */
    private static List<String> loadedMods() {
        return FabricLoader.getInstance().getAllMods().stream().map(mod -> mod.getMetadata().getId() + "@" + mod.getMetadata().getVersion().getFriendlyString())
            .filter(mod -> !mod.startsWith("minecraft@") && !mod.startsWith("java@")).toList();
    }
    private static boolean loaded(String mod) { return FabricLoader.getInstance().isModLoaded(mod); }

    /** What NDO would find at a start with this file. */
    static Setup survey(String content) {
        try {
            var file = Files.createTempFile("nihil-protection", ".properties");
            try { Files.writeString(file, content); return InfluenceProtection.survey(FabricLoader.getInstance(), file); }
            finally { Files.delete(file); }
        } catch (IOException failure) { throw new IllegalStateException(failure); }
    }
    private static List<String> status(MinecraftServer server) {
        var lines = new ArrayList<String>();
        var reader = new CommandSource() {
            @Override public void sendSystemMessage(Component message) { lines.add(message.getString()); }
            @Override public boolean acceptsSuccess() { return true; }
            @Override public boolean acceptsFailure() { return true; }
            @Override public boolean shouldInformAdmins() { return false; }
        };
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSource(reader).withPermission(2), "nihil influence status");
        return lines;
    }
    private static void shows(MinecraftServer server, String... expected) {
        var lines = status(server);
        for (var part : expected) check(lines.stream().anyMatch(line -> line.contains(part)), "The status does not say \"" + part + "\": " + lines);
    }
    private static Found found(Setup installed, String mod) { return installed.mods().stream().filter(found -> found.mod().id().equals(mod)).findFirst().orElseThrow(); }
    private static String reason(Setup installed, String mod) { return found(installed, mod).verdict().reason(); }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "declarations", timeoutTicks = 200)
    public void trustNeedsTheInstalledVersion(GameTestHelper helper) {
        var server = helper.getLevel().getServer(); boolean stranger = loaded(Stranger.MOD);
        var steps = new ArrayList<Runnable>(); var asked = new int[1];
        steps.add(() -> asked[0] = TestProtection.asked);
        steps.add(clears(helper, "A provider that the owner checked", true, survey(accepted())));
        steps.add(() -> check(TestProtection.asked > asked[0], "The provider was not asked"));
        steps.add(() -> asked[0] = TestProtection.asked);
        var refused = new LinkedHashMap<String, String>();
        refused.put("No file", "");
        refused.put("A provider that nobody checked", harmless(""));
        refused.put("A provider checked in an older version", "providers=nihil_test@0.1.9\n" + harmless(""));
        refused.put("A provider whose mod is called harmless", harmless("", "nihil_test@0.2.0"));
        refused.put("A version that stands for all", accepted() + "non-protection-despite-description=create@*");
        refused.put("A key written twice", accepted() + PROVIDER);
        refused.put("A mod written twice", PROVIDER + harmless("", "create@1.0", "create@1.0"));
        refused.put("A claim mod that is called harmless", PROVIDER + harmless("", "flan@1.21.1-1.11.0"));
        refused.put("A checked provider whose mod is called harmless too", PROVIDER + harmless("", "nihil_test@0.2.0"));
        refused.put("A provider without version", "providers=nihil_test\n" + harmless(""));
        refused.put("A trusted mod that the owner calls a protection", accepted() + "protection=fabricloader");
        // One mod without its line is enough, wherever it comes from.
        refused.put("A mod that nobody named", PROVIDER + harmless(ModSurvey.id(MODULE)));
        refused.put("A mod named in an older version", PROVIDER + harmless(ModSurvey.id(MODULE), "fabric-gametest-api-v1@2.0.5"));
        refused.forEach((name, content) -> steps.add(clears(helper, name, false, survey(content))));
        steps.add(() -> {
            check(TestProtection.asked == asked[0], "A provider that nobody checked was asked " + (TestProtection.asked - asked[0]) + " times");
            var old = survey("providers=nihil_test@0.1.9\n" + harmless(Stranger.MOD, "nihil_stranger@0.9.0"));
            check(old.providers().stream().noneMatch(TestProtection.class::isInstance), "A provider was accepted in the wrong version");
            within(old, () -> shows(server, "nihil_test@0.2.0 | installed by itself | protection | denied | brings a provider for NDO, which nobody has checked in this version | once checked: providers=nihil_test@0.2.0",
                "cannot ask nihil_test@0.2.0"));
            if (stranger) within(old, () -> shows(server, " | unknown | denied | classified only for version 0.9.0 | once checked: non-protection=nihil_stranger@1.0.0", "non-protection=nihil_stranger@1.0.0"));
            within(survey("non-protection=*"), () -> shows(server, InfluenceProtection.CONFIG + " cannot be used, so every manifestation is denied", "takes id@version, not *"));
            LOGGER.info("Verified trust in one version only");
        });
        inTurn(helper, steps);
    }
    /**
     * A mod that the owner trusts, with files inside that the real loader took out and started: a library with code and a
     * Java service, Lithium 99, something with the name and the version of a module of Fabric API, and one of two twins.
     */
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "nested", timeoutTicks = 200)
    public void aTrustedModDoesNotVouchForWhatItHolds(GameTestHelper helper) {
        if (!loaded(Stranger.MOD)) { helper.succeed(); return; }
        var server = helper.getLevel().getServer(); var steps = new ArrayList<Runnable>();
        // The file of the library declares no entrypoint and no mixin, and still its code runs.
        var library = ServiceLoader.load(Supplier.class, Stranger.class.getClassLoader()).stream().filter(service -> service.type().getName().equals("dev.nihil.stranger.Regions")).toList();
        check(library.size() == 1 && library.getFirst().get().get().equals("The library of the stranger ran"), "The library did not run, so this test shows nothing");
        var parts = Stranger.PARTS.subList(1, Stranger.PARTS.size()).stream().filter(loadedMods()::contains).toList();
        check(parts.size() == (Stranger.EXPECTED ? 4 : 3), "The loader started only " + parts);
        check(loadedMods().stream().filter(mod -> mod.startsWith(Stranger.TWIN)).toList().equals(List.of("nihil_twin@2.0.0")), "The loader did not choose one twin");

        var reasons = Map.of(Stranger.LIBRARY, "nobody has classified it", Stranger.TWIN, "nobody has classified it", Stranger.MODULE, "its file is not the verified one of Fabric API",
            "lithium", "classified only for version 0.15.4+mc1.21.1");
        var container = survey(PROVIDER + "non-protection=" + MODULE + "," + Stranger.MOD + "@1.0.0");
        steps.add(() -> {
            check(found(container, Stranger.MOD).verdict().kind() == Kind.NON_PROTECTION, "The declaration of the container was not read");
            for (var part : parts) {
                var id = ModSurvey.id(part);
                check(container.systems().get(id) == Kind.UNKNOWN && reason(container, id).equals(reasons.get(id)), part + " was judged " + found(container, id));
                within(container, () -> shows(server, part + " | inside nihil_stranger@1.0.0 | unknown | denied | " + reasons.get(id) + " | once checked: non-protection=" + part));
            }
            within(container, () -> shows(server, "nihil_stranger@1.0.0 | installed by itself, holds " + parts.size() + " | protects nothing | trusted | declared under non-protection for this version"));
        });
        steps.add(clears(helper, "A trusted mod with unknown parts", false, container));
        for (var part : parts) {
            var id = ModSurvey.id(part);
            steps.add(clears(helper, part + " is not named", false, survey(PROVIDER + harmless(id))));
            steps.add(clears(helper, part + " is named in another version", false, survey(PROVIDER + harmless(id, id + "@1.0.0-beta"))));
        }
        // The loader refused this twin. A line about it must not reach the other one.
        steps.add(clears(helper, "The other twin is named", false, survey(PROVIDER + harmless(Stranger.TWIN, "nihil_twin@1.0.0"))));
        steps.add(clears(helper, "Every part is named", true, survey(accepted())));
        steps.add(() -> LOGGER.info("Verified that a trusted mod does not vouch for {}", parts));
        inTurn(helper, steps);
    }
    /** Without any line of the owner. The modules must come from the file that people install. */
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "fabric_api")
    public void onlyTheRealModulesOfFabricApiNeedNoLine(GameTestHelper helper) {
        var installed = survey(""); boolean development = FabricLoader.getInstance().isDevelopmentEnvironment();
        var files = installed.mods().stream().filter(found -> FabricApi.FILES.containsKey(found.mod().at()) && !Stranger.PARTS.contains(found.mod().at())).toList();
        // The others belong to the client.
        check(files.size() == (development ? files.size() : SERVER_FILES) && files.size() > 30, "Found " + files.size() + " files of Fabric API");
        for (var file : files) {
            var expected = development ? "its file is not the verified one of Fabric API" : "verified in this version, file unchanged";
            check(file.verdict().kind() == (development ? Kind.UNKNOWN : Kind.NON_PROTECTION) && file.verdict().reason().equals(expected), "Wrong verdict: " + file);
            if (!development) check(Objects.equals(file.mod().container(), file.mod().id().equals("fabric-api") ? null : "fabric-api@0.116.19+1.21.1"), "Wrong origin: " + file);
        }
        check(found(installed, "fabric-gametest-api-v1").verdict().kind() == Kind.UNKNOWN, "A module that people do not install is trusted");
        LOGGER.info(development ? "Verified that {} rewritten files of Fabric API are refused" : "Verified {} files of Fabric API", files.size());
        helper.succeed();
    }
    /** The command answers the console too. Every mod that the loader started has one line, also inside other mods. */
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "status")
    public void theStatusShowsEveryLoadedMod(GameTestHelper helper) {
        var server = helper.getLevel().getServer(); var loader = FabricLoader.getInstance();
        for (var installed : List.of(InfluenceProtection.setup(), survey(""))) within(installed, () -> {
            var lines = status(server).stream().filter(line -> line.contains("@") && line.contains(" | ")).toList();
            check(lines.size() == loadedMods().size(), lines.size() + " lines for " + loadedMods().size() + " mods: " + lines);
            for (var mod : loadedMods()) {
                var own = lines.stream().filter(line -> line.startsWith(mod + " | ")).toList();
                check(own.size() == 1, own.size() + " lines about " + mod);
                var words = own.getFirst().split(" \\| ");
                var container = loader.getModContainer(ModSurvey.id(mod)).orElseThrow().getContainingMod().map(around -> around.getMetadata().getId() + "@" + around.getMetadata().getVersion().getFriendlyString());
                check(words[1].startsWith(container.map(around -> "inside " + around).orElse("installed by itself")), "Wrong origin: " + own);
                check(List.of("protects nothing", "protection", "unknown").contains(words[2]) && List.of("trusted", "denied", "a checked provider decides").contains(words[3]) && !words[4].isBlank(), "Incomplete: " + own);
                check(!words[2].equals("unknown") || words[3].equals("denied") && words[5].equals("once checked: non-protection=" + mod), "An unknown mod without its line: " + own);
            }
        });
        shows(server, "fabric-api@0.116.19+1.21.1 | installed by itself", "nihil@0.3.0 | installed by itself | protects nothing | trusted | NDO itself",
            "nihil_test@0.2.0 | installed by itself | protection | a checked provider decides | declared under providers for this version");
        if (loaded("flan")) shows(server, "flan@1.21.1-1.11.0 | installed by itself, holds 2 | protection | a checked provider decides | a known claim mod",
            "rtree-3i-lite-fabric@0.3.0 | inside flan@1.21.1-1.11.0 | protects nothing | trusted | verified in this version", "lingua_bib@1.21.1-1.0.0 | inside flan@1.21.1-1.11.0 | protects nothing | trusted",
            "lithium@0.15.4+mc1.21.1 | installed by itself", "nihil_stranger_library@1.0.0 | inside nihil_stranger@1.0.0 | protects nothing | trusted | declared under non-protection for this version");
        if (!loader.isDevelopmentEnvironment()) shows(server, "fabric-api-base@0.4.42+6573ed8c19 | inside fabric-api@0.116.19+1.21.1 | protects nothing | trusted | verified in this version, file unchanged",
            "mixinextras@0.5.5 | inside fabricloader@0.20.1 | protects nothing | trusted | verified in this version");
        LOGGER.info("Verified the status of {} mods: {}", loadedMods().size(), String.join("\n", status(server)));
        helper.succeed();
    }
    /**
     * Nobody can stop a call, so the server waits for this one. What NDO does is to refuse the answer and to ask nobody
     * for a minute. That minute is awaited in the production runs, because the marks that the restart run checks would expire.
     */
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "late_answer", timeoutTicks = InfluenceProtection.PAUSE_TICKS + 100)
    public void aLateAnswerClosesManifestationsForAMinute(GameTestHelper helper) {
        var server = helper.getLevel().getServer(); var real = InfluenceProtection.setup();
        var calls = new int[1]; var delay = new int[] {1500};
        WorldProtection provider = (player, level, pos, operation) -> {
            calls[0]++;
            try { Thread.sleep(delay[0]); } catch (InterruptedException stop) { Thread.currentThread().interrupt(); }
            return Decision.ALLOW;
        };
        InfluenceProtection.setup(installation(Map.of("guard", Kind.PROTECTION), List.of(provider), Set.of("guard")));
        helper.runAfterDelay(1, () -> restoring(real, () -> {
            long start = System.nanoTime();
            check(!cleared(helper), "A late answer allowed a change");
            check(System.nanoTime() - start >= 1_400_000_000L, "The server did not wait, so this test shows nothing");
            check(calls[0] == 1, "After a late answer the provider was asked " + calls[0] + " times");
            check(InfluenceProtection.paused(server), "A late answer changed nothing");
        }));
        helper.runAfterDelay(4, () -> restoring(real, () -> {
            delay[0] = 0;
            check(!cleared(helper) && calls[0] == 1, "The provider was asked again too early");
            shows(server, "because a protection system answered too late");
        }));
        if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
            helper.runAfterDelay(6, () -> { InfluenceProtection.setup(real); helper.succeed(); });
            return;
        }
        helper.runAfterDelay(InfluenceProtection.PAUSE_TICKS + 10, () -> restoring(real, () -> {
            check(!InfluenceProtection.paused(server), "The pause did not end");
            check(cleared(helper) && calls[0] > 1, "The provider was not asked again after the pause");
            InfluenceProtection.setup(real);
            LOGGER.info("Verified the pause after a late answer");
            helper.succeed();
        }));
    }
    private static boolean cleared(GameTestHelper helper) {
        helper.setBlock(NEAR, Blocks.COBWEB);
        var scene = Scene.of(helper, Divinity.ERIS);
        scene.pray(); scene.leave();
        return scene.block(NEAR).isAir();
    }
    private static void restoring(Setup real, Runnable step) {
        try { step.run(); } catch (RuntimeException | Error failure) { InfluenceProtection.setup(real); throw failure; }
    }
}
