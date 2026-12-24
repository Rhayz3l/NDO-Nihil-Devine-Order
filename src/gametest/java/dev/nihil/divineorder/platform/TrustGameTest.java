package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.Divinity;
import dev.nihil.divineorder.platform.InfluenceGameTest.Scene;
import dev.nihil.divineorder.platform.InfluenceProtection.Setup;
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
import static dev.nihil.divineorder.platform.InfluenceGameTest.*;
import static dev.nihil.divineorder.platform.ProtectionGameTest.*;

/** What the configuration file does to the mods that are really installed, and what a slow provider costs. */
public class TrustGameTest implements FabricGameTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("NDO GameTest");
    /** The mods of the tests in their real version. */
    static final String PROVIDER = "providers=nihil_test@0.2.0\n", ACCEPTED = PROVIDER + "non-protection=nihil_stranger@1.0.0\n";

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
    private static String reason(Setup installed, String mod) {
        return installed.mods().stream().filter(found -> found.mod().id().equals(mod)).findFirst().orElseThrow().verdict().reason();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "declarations")
    public void trustNeedsTheInstalledVersion(GameTestHelper helper) {
        var server = helper.getLevel().getServer(); boolean stranger = FabricLoader.getInstance().isModLoaded(Stranger.MOD);
        var steps = new ArrayList<Runnable>(); var asked = new int[1];
        steps.add(() -> asked[0] = TestProtection.asked);
        steps.add(clears(helper, "A provider that the owner checked", true, survey(ACCEPTED)));
        steps.add(() -> check(TestProtection.asked > asked[0], "The provider was not asked"));
        steps.add(() -> asked[0] = TestProtection.asked);
        var refused = new LinkedHashMap<String, String>();
        refused.put("A provider that nobody checked", "non-protection=nihil_stranger@1.0.0");
        refused.put("A provider checked in an older version", "providers=nihil_test@0.1.9\nnon-protection=nihil_stranger@1.0.0");
        refused.put("A provider whose mod is called harmless", "non-protection=nihil_test@0.2.0,nihil_stranger@1.0.0");
        refused.put("A version that stands for all", ACCEPTED + "non-protection-despite-description=create@*");
        refused.put("A key written twice", ACCEPTED + PROVIDER);
        refused.put("A provider without version", "providers=nihil_test\nnon-protection=nihil_stranger@1.0.0");
        refused.put("A trusted mod that the owner calls a protection", ACCEPTED + "protection=fabric-api");
        if (stranger) refused.put("A mod declared in an older version", PROVIDER + "non-protection=nihil_stranger@0.9.0");
        refused.forEach((name, content) -> steps.add(clears(helper, name, false, survey(content))));
        steps.add(() -> {
            check(TestProtection.asked == asked[0], "A provider that nobody checked was asked " + (TestProtection.asked - asked[0]) + " times");
            var old = survey("providers=nihil_test@0.1.9\nnon-protection=nihil_stranger@0.9.0");
            check(old.providers().stream().noneMatch(TestProtection.class::isInstance), "A provider was accepted in the wrong version");
            check(reason(old, "nihil_test").equals("brings a provider for NDO, which nobody has checked in this version"), "Wrong reason: " + reason(old, "nihil_test"));
            within(old, () -> shows(server, "nihil_test 0.2.0 (protection: brings a provider for NDO, which nobody has checked in this version, no checked provider answers for it)", "cannot ask nihil_test@0.2.0"));
            if (stranger) within(old, () -> shows(server, "nihil_stranger 1.0.0 (unknown: classified only for version 0.9.0, no checked provider answers for it)", "non-protection=nihil_stranger@1.0.0"));
            within(survey("non-protection=*"), () -> shows(server, InfluenceProtection.CONFIG + " cannot be used, so every manifestation is denied", "takes id@version, not *"));
            LOGGER.info("Verified trust in one version only");
        });
        inTurn(helper, steps);
    }
    /**
     * Reproduces two defects: a trusted mod vouches for what it holds. This library has code and a Java service, and there
     * is a Lithium 99 that nobody has checked.
     */
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "nested")
    public void aTrustedModDoesNotVouchForWhatItHolds(GameTestHelper helper) {
        if (!Stranger.EXPECTED) { helper.succeed(); return; }
        for (var service : ServiceLoader.load(java.util.function.Supplier.class, Stranger.class.getClassLoader())) LOGGER.info("REPRODUCTION service {}: {}", service.getClass().getName(), service.get());
        var installed = survey(PROVIDER + "non-protection=nihil_stranger@1.0.0");
        for (var found : installed.mods()) if (!found.mod().id().startsWith("fabric") || found.mod().id().equals("fabric-sound-api-v1"))
            LOGGER.info("REPRODUCTION loaded {}, inside {}", InfluenceProtection.explain(found), found.mod().container() == null ? "nothing" : found.mod().container().at());
        LOGGER.info("REPRODUCTION systems {}", installed.systems());
        inTurn(helper, List.of(clears(helper, "REPRODUCTION with only the container declared", false, installed)));
    }
    /** The command answers the console too, with every version and every reason. */
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "status")
    public void theStatusNamesVersionsAndReasons(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        shows(server, "fabric-api 0.116.19+1.21.1 (verified in this version)", "nihil 0.2.0 (NDO itself)",
            "nihil_test 0.2.0 (protection: brings a provider for NDO, a checked provider answers for it)");
        if (FabricLoader.getInstance().isModLoaded("flan")) shows(server, "flan 1.21.1-1.11.0 (protection: a known claim mod, a checked provider answers for it)",
            "lithium 0.15.4+mc1.21.1 (verified in this version)", "nihil_stranger 1.0.0 (declared under non-protection for this version)");
        // The distributed file of Fabric API holds its modules, so the owner reads one entry instead of fifty.
        if (!FabricLoader.getInstance().isDevelopmentEnvironment()) check(status(server).stream().noneMatch(line -> line.contains("fabric-api-base")), "The status lists what is packed inside another mod");
        LOGGER.info("Verified the status: {}", status(server));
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
