package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.*;
import dev.nihil.divineorder.domain.Religion.Village;
import dev.nihil.divineorder.persistence.ReligionStore;
import dev.nihil.divineorder.platform.InfluenceGameTest.Scene;
import dev.nihil.divineorder.platform.InfluenceProtection.Setup;
import dev.nihil.divineorder.platform.ModSurvey.Kind;
import dev.nihil.divineorder.platform.WorldProtection.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import static dev.nihil.divineorder.platform.InfluenceGameTest.*;

/** Manifestations next to other mods: harmless ones, claim mods that answer or do not, and mods that nobody has classified. */
public class ProtectionGameTest implements FabricGameTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("NDO GameTest");
    private static final BlockPos OTHER = new BlockPos(6, 1, 4);
    private static final WorldProtection OPEN = (player, level, pos, operation) -> Decision.ALLOW;
    private static boolean loaded(String mod) { return FabricLoader.getInstance().isModLoaded(mod); }
    static Setup installation(Map<String, Kind> systems, List<WorldProtection> providers, Set<String> answered) {
        return new Setup(new TreeMap<>(systems), providers, answered, false, Set.of(), List.of());
    }
    /** What this server really has, without the provider that belongs to the tests. */
    static Setup withoutTestProvider() {
        var real = InfluenceProtection.setup();
        var systems = new TreeMap<>(real.systems()); systems.remove("nihil_test");
        var answered = new HashSet<>(real.answered()); answered.remove("nihil_test");
        return new Setup(systems, real.providers().stream().filter(p -> !(p instanceof TestProtection)).toList(), answered, real.commonApi(), real.askable(),
            real.mods().stream().filter(found -> !found.mod().id().equals("nihil_test")).toList());
    }
    static void within(Setup installed, Runnable test) {
        var real = InfluenceProtection.setup();
        InfluenceProtection.setup(installed);
        try { test.run(); } finally { InfluenceProtection.setup(real); }
    }
    /** One step every two ticks, because the prayers of one tick share a budget that must not decide the result. */
    static void inTurn(GameTestHelper helper, List<Runnable> steps) {
        for (int i = 0; i < steps.size(); i++) helper.runAfterDelay(1 + 2L * i, steps.get(i));
        helper.runAfterDelay(1 + 2L * steps.size(), helper::succeed);
    }
    /** Eris clears one cobweb exactly when the installation allows it. */
    static Runnable clears(GameTestHelper helper, String name, boolean expected, Setup installed) {
        return () -> within(installed, () -> {
            helper.setBlock(NEAR, Blocks.COBWEB);
            var scene = Scene.of(helper, Divinity.ERIS);
            scene.pray();
            check(scene.block(NEAR).isAir() == expected, name + ": the cobweb " + (expected ? "was not cleared" : "was cleared"));
            check(scene.has(MarkType.BLESSING_ERIS) == expected, name + ": wrong blessing");
            scene.leave();
        });
    }
    private static Runnable heals(GameTestHelper helper, String name, boolean first, boolean second, Setup installed) {
        return () -> within(installed, () -> {
            var near = helper.spawnWithNoFreeWill(EntityType.COW, NEAR); near.setHealth(5);
            var other = helper.spawnWithNoFreeWill(EntityType.COW, OTHER); other.setHealth(5);
            var scene = Scene.of(helper, Divinity.ELOAH);
            scene.pray();
            check(near.getHealth() == (first ? 7 : 5) && other.getHealth() == (second ? 7 : 5),
                name + ": the cows have " + near.getHealth() + " and " + other.getHealth() + " health");
            near.discard(); other.discard(); scene.leave();
        });
    }

    private static Runnable repairs(GameTestHelper helper, String reason, Setup installed) {
        return () -> within(installed, () -> {
            var scene = Scene.of(helper, Divinity.PTAH);
            var tool = new ItemStack(Items.IRON_PICKAXE); tool.setDamageValue(10);
            scene.player().setItemInHand(InteractionHand.OFF_HAND, tool);
            scene.pray();
            check(scene.player().getOffhandItem().getDamageValue() == 10, "The tool was repaired although " + reason);
            scene.leave();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "installations")
    public void aModStopsManifestationsUntilItIsTrustedOrAnswers(GameTestHelper helper) {
        var claims = Map.of("flan", Kind.PROTECTION); var both = Map.of("flan", Kind.PROTECTION, "guard", Kind.PROTECTION);
        var antiXray = installation(Map.of("antixray", Kind.HIDDEN_ORES), List.of(), Set.of());
        var silent = installation(claims, List.of(), Set.of());
        WorldProtection unlinked = (player, level, pos, operation) -> { throw new NoSuchMethodError("Expected failure of a test"); };
        WorldProtection undecided = (player, level, pos, operation) -> Decision.UNKNOWN;
        var unknown = installation(Map.of("stranger", Kind.UNKNOWN), List.of(), Set.of());
        // Refuses one of two animals that stand on open ground.
        var owner = new WorldProtection() {
            @Override public Decision check(ServerPlayer player, ServerLevel level, BlockPos pos, Operation operation) { return Decision.ALLOW; }
            @Override public Decision check(ServerPlayer player, ServerLevel level, Entity entity, Operation operation) {
                return entity.blockPosition().equals(helper.absolutePos(NEAR)) ? Decision.DENY : Decision.ALLOW;
            }
        };
        inTurn(helper, List.of(
            clears(helper, "Harmless mods only", true, installation(Map.of(), List.of(), Set.of())),
            clears(helper, "A mod that nobody has classified", false, unknown),
            heals(helper, "A mod that nobody has classified", false, false, unknown),
            clears(helper, "An unknown mod next to a claim mod that answers", false, installation(Map.of("flan", Kind.PROTECTION, "stranger", Kind.UNKNOWN), List.of(OPEN), Set.of("flan"))),
            // A provider can speak for a protection, but cannot vouch for a mod that nobody has classified.
            clears(helper, "An unknown mod that a provider speaks for", false, installation(Map.of("stranger", Kind.UNKNOWN), List.of(OPEN), Set.of("stranger"))),
            clears(helper, "A claim mod without provider", false, silent),
            clears(helper, "A provider that speaks for another mod", false, installation(both, List.of(OPEN), Set.of("guard"))),
            clears(helper, "A provider that speaks for both", true, installation(both, List.of(OPEN), Set.of("guard", "flan"))),
            clears(helper, "A provider that does not know", false, installation(claims, List.of(OPEN, undecided), Set.of("flan"))),
            clears(helper, "A provider built for another version", false, installation(claims, List.of(OPEN, unlinked), Set.of("flan"))),
            clears(helper, "A mod that hides ores", true, antiXray),
            heals(helper, "A claim mod without provider", false, false, silent),
            heals(helper, "A provider that knows the entity", false, true, installation(claims, List.of(owner), Set.of("flan"))),
            repairs(helper, "a claim mod does not answer", silent), repairs(helper, "nobody has classified a mod", unknown),
            () -> within(unknown, () -> {
                // The catch needs no open area, but it does need every mod to be known.
                var scene = Scene.of(helper, Divinity.TYCHE); var player = scene.player();
                player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.FISHING_ROD));
                var hook = cast(scene);
                scene.pray();
                check(!FishingLuck.permitted(player.getUUID()), "A catch was favored although nobody has classified a mod");
                hook.discard(); scene.leave();
            }),
            () -> {
                var offset = ManifestationPlanner.oreTable().stream().filter(p -> Math.abs(p.getX()) <= 3 && Math.abs(p.getZ()) <= 3 && p.getY() >= 2).findFirst().orElseThrow();
                helper.setBlock(ALTAR.offset(offset), Blocks.DEEPSLATE_DIAMOND_ORE);
                for (boolean hidden : new boolean[] {true, false}) within(hidden ? antiXray : installation(Map.of(), List.of(), Set.of()), () -> {
                    var scene = Scene.of(helper, Divinity.TYCHE);
                    scene.pray();
                    check((OreReveal.of(scene.player().getUUID()) == null) == hidden, "A mod that hides ores must stop the reveal, and only that");
                    scene.leave();
                });
            }));
    }
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "common_protection")
    public void claimModsAnswerThroughTheCommonApi(GameTestHelper helper) {
        if (!loaded(ModSurvey.COMMON_API)) {
            check(!InfluenceProtection.setup().commonApi(), "A missing API was found");
            LOGGER.info("Verified a start without the Common Protection API");
            helper.succeed(); return;
        }
        var near = helper.absolutePos(NEAR);
        var installed = new Setup(new TreeMap<>(Map.of(ClaimModStandIn.MOD, Kind.PROTECTION)), List.of(ClaimModStandIn.bridge()), Set.of(), true, InfluenceProtection.setup().askable(), List.of());
        // The same claim mod in a version that nobody checked. NDO must not call it even once, because it would hold the server.
        var unchecked = new Setup(installed.systems(), installed.providers(), Set.of(), true, Set.of(), List.of());
        var harmless = new Setup(new TreeMap<>(), installed.providers(), Set.of(), true, Set.of(), List.of());
        // The provider of one mod can carry the name of another one, as in FTB XMod Compat. Its own mod must answer too.
        var holder = new TreeMap<>(installed.systems()); holder.put("nihil_test", Kind.PROTECTION);
        var two = new Setup(holder, installed.providers(), Set.of(), true, installed.askable(), List.of());
        var calls = new int[1];
        inTurn(helper, List.of(
            clears(helper, "A claim mod that did not register", false, installed),
            clears(helper, "Two mods and no provider", false, two),
            () -> ClaimModStandIn.install(pos -> false),
            clears(helper, "Unclaimed land", true, installed),
            heals(helper, "Unclaimed land", true, false, installed),
            clears(helper, "Unclaimed land next to the mod that holds the provider", true, two),
            () -> ClaimModStandIn.install(near::equals),
            clears(helper, "Claimed land", false, installed),
            clears(helper, "Claimed land next to the mod that holds the provider", false, two),
            heals(helper, "One claimed animal", false, true, installed),
            // It lets go after 20 seconds, so that a mistake fails this test instead of the whole build.
            () -> ClaimModStandIn.install(pos -> {
                calls[0]++;
                try { new CountDownLatch(1).await(20, TimeUnit.SECONDS); } catch (InterruptedException stop) { Thread.currentThread().interrupt(); }
                return false;
            }),
            clears(helper, "A provider that never answers", false, unchecked),
            heals(helper, "A provider that never answers", false, false, unchecked),
            clears(helper, "A provider that never answers, from a mod that was called harmless", false, harmless),
            () -> { check(calls[0] == 0, "A provider that nobody checked was called " + calls[0] + " times"); LOGGER.info("Verified that a blocking provider is never called"); },
            () -> ClaimModStandIn.install(pos -> { throw new IllegalStateException("Expected failure of a test"); }),
            clears(helper, "A claim mod that fails", false, installed),
            ClaimModStandIn::uninstall,
            clears(helper, "A claim mod that withdrew", false, installed),
            () -> LOGGER.info("Verified the Common Protection API")));
    }
    /** Runs with the mods that are really installed. The compatibility run of the build brings Lithium, FerriteCore and Flan. */
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "real_mods")
    public void theInstalledModsDoNotStopManifestations(GameTestHelper helper) {
        var installed = withoutTestProvider();
        for (var mod : List.of("minecraft", "java", "fabric-api", "fabric-api-base", "fabricloader", "mixinextras", "nihil", "lithium", "ferritecore", "lingua_bib", "rtree-3i-lite-fabric", ModSurvey.COMMON_API))
            check(!installed.systems().containsKey(mod), mod + " is not trusted: " + explained(installed));
        within(installed, () -> {
            for (var operation : Operation.values())
                check(InfluenceProtection.uncovered(operation).isEmpty(), "Nobody answers for " + InfluenceProtection.uncovered(operation) + ": " + explained(installed));
        });
        var steps = new ArrayList<Runnable>(List.of(clears(helper, "The installed mods", true, installed), heals(helper, "The installed mods", true, false, installed)));
        if (loaded("lithium") && loaded("ferritecore")) steps.add(() -> {
            for (var mod : List.of("lithium", "ferritecore", "lingua_bib", "rtree-3i-lite-fabric")) check(trusts(installed, mod), mod + " is not trusted: " + explained(installed));
            LOGGER.info("Verified trusted mods {}", explained(installed));
        });
        // Trusted here only because the configuration of this server names it.
        if (loaded(Stranger.MOD) && !Stranger.EXPECTED) steps.add(() -> {
            check(trusts(installed, Stranger.MOD), "The declaration of the owner was not read");
            LOGGER.info("Verified a mod declared by the owner");
        });
        if (loaded("flan")) flan(helper, installed, steps);
        inTurn(helper, steps);
    }
    private static boolean trusts(Setup installed, String mod) { return installed.trusted().stream().anyMatch(found -> found.mod().id().equals(mod)); }
    private static List<String> explained(Setup installed) { return installed.mods().stream().map(InfluenceProtection::explain).toList(); }
    /**
     * A real mod that nobody has classified, on a server without configuration. The other tests of that server run
     * with a declaration, so this one brings back what NDO really found. There the provider of the tests is unchecked too.
     */
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "stranger")
    public void anInstalledStrangerStopsEveryManifestation(GameTestHelper helper) {
        check(loaded(Stranger.MOD) || !Stranger.EXPECTED, "The unclassified mod is not installed");
        if (!Stranger.EXPECTED) { helper.succeed(); return; }
        var found = Stranger.found;
        check(found.systems().get(Stranger.MOD) == Kind.UNKNOWN && !trusts(found, Stranger.MOD), "The unclassified mod was judged " + found.systems());
        var unknown = new ArrayList<>(Stranger.PARTS.stream().map(ModSurvey::id).toList()); unknown.add("fabric-gametest-api-v1");
        for (var mod : unknown) check(found.systems().get(mod) == Kind.UNKNOWN, mod + " was judged " + found.systems());
        check(Stranger.providersCreated == 0, "A provider that nobody checked was created");
        var refused = new ArrayList<>(unknown); refused.add("nihil_test"); Collections.sort(refused);
        within(found, () -> {
            for (var operation : Operation.values()) check(InfluenceProtection.uncovered(operation).equals(refused), "Wrong refusal: " + InfluenceProtection.uncovered(operation));
        });
        inTurn(helper, List.of(clears(helper, "An unclassified mod", false, found), heals(helper, "An unclassified mod", false, false, found),
            repairs(helper, "a mod is unclassified", found), () -> LOGGER.info("Verified that an unclassified mod stops every manifestation")));
    }
    /** Claims one column with the real command of Flan. The altar and the other targets stay outside. */
    private static void flan(GameTestHelper helper, Setup installed, List<Runnable> steps) {
        var server = helper.getLevel().getServer(); var at = helper.absolutePos(NEAR);
        var source = server.createCommandSourceStack().withPermission(4);
        var corner = at.getX() + " " + at.getY() + " " + at.getZ();
        check(installed.systems().equals(Map.of("flan", Kind.PROTECTION)), "Flan was not recognized: " + installed.systems());
        steps.add(clears(helper, "Flan without the Common Protection API", false, installation(installed.systems(), List.of(), Set.of())));
        steps.add(clears(helper, "Flan in a version that nobody checked", false, new Setup(installed.systems(), installed.providers(), installed.answered(), installed.commonApi(), Set.of(), List.of())));
        steps.add(() -> server.getCommands().performPrefixedCommand(source, "flan add " + corner + " " + corner + " " + helper.getLevel().dimension().location() + " +Admin"));
        steps.add(() -> within(installed, () -> {
            helper.setBlock(NEAR, Blocks.COBWEB); helper.setBlock(OTHER, Blocks.COBWEB);
            var scene = Scene.of(helper, Divinity.ERIS);
            scene.pray();
            check(scene.block(NEAR).is(Blocks.COBWEB), "A manifestation changed a block claimed with Flan");
            check(scene.block(OTHER).isAir(), "The claim stopped a manifestation outside of it");
            scene.leave();
        }));
        steps.add(heals(helper, "One animal in a Flan claim", false, true, installed));
        steps.add(() -> {
            var scene = Scene.of(helper, null);
            scene.player().moveTo(Vec3.atBottomCenterOf(at));
            server.getCommands().performPrefixedCommand(scene.player().createCommandSourceStack().withPermission(4), "flan adminDelete");
            scene.leave();
        });
        steps.add(clears(helper, "After the Flan claim", true, installed));
        steps.add(() -> LOGGER.info("Verified a real claim of Flan"));
    }
    /** Waits for the timer of the server. The marks that the restart run checks would expire meanwhile, so it is left to the production runs. */
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "autosave", timeoutTicks = 6500)
    public void theOrdinaryAutosaveWritesTheReligion(GameTestHelper helper) {
        if (FabricLoader.getInstance().isDevelopmentEnvironment()) { helper.succeed(); return; }
        var server = helper.getLevel().getServer(); var service = ReligionSessions.consequences(server);
        var player = UUID.randomUUID(); var village = new Village("minecraft:overworld", 11);
        long start = server.overworld().getGameTime();
        service.offered(player, village, Divinity.TET, Divinity.TET, Divinity.TET, new DivineEvent.Site("minecraft:overworld", 0, 0, 0), start);
        check(service.dirty(), "Nothing to save");
        helper.succeedWhen(() -> {
            check(!service.dirty(), "Not saved yet");
            var file = server.getWorldPath(LevelResource.ROOT).resolve("data/nihil-religion.dat");
            try { check(new ReligionStore(file).load().consequences().reputation().toString().contains(player.toString()), "The autosave missed the change"); }
            catch (java.io.IOException failure) { throw new GameTestAssertException("The saved file cannot be read: " + failure); }
            LOGGER.info("Verified an ordinary autosave after {} ticks", server.overworld().getGameTime() - start);
        });
    }
}
