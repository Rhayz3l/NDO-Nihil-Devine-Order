package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.*;
import dev.nihil.divineorder.domain.DivineOpportunity.Area;
import dev.nihil.divineorder.domain.Religion.Village;
import dev.nihil.divineorder.platform.InfluenceGameTest.Scene;
import dev.nihil.divineorder.platform.InfluenceProtection.Setup;
import dev.nihil.divineorder.platform.ModSurvey.Kind;
import dev.nihil.divineorder.platform.WorldProtection.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import java.util.*;
import static dev.nihil.divineorder.platform.InfluenceGameTest.*;
import static dev.nihil.divineorder.platform.ProtectionGameTest.*;

/** Where a manifestation may act, on what, for whom, and at which moment the right is checked. */
public class AuthorizationGameTest implements FabricGameTest {
    /** One claim mod, whose rules are the given ones. */
    private static Setup guarded(WorldProtection rules) { return installation(Map.of("guard", Kind.PROTECTION), List.of(rules), Set.of("guard")); }
    private static WorldProtection denying(Operation denied) {
        return (player, level, pos, operation) -> operation == denied ? Decision.DENY : Decision.ALLOW;
    }
    /** Grants every right exactly once: enough to choose a target, not to act on it. */
    private static final class OnlyOnce implements WorldProtection {
        private final Set<Object> asked = new HashSet<>();
        private boolean askedAgain;
        private Decision answer(Object target, Operation operation) {
            if (asked.add(List.of(target, operation))) return Decision.ALLOW;
            askedAgain = true;
            return Decision.DENY;
        }
        @Override public Decision check(ServerPlayer player, ServerLevel level, BlockPos pos, Operation operation) { return answer(pos.immutable(), operation); }
        @Override public Decision check(ServerPlayer player, ServerLevel level, Entity entity, Operation operation) { return answer(entity.getUUID(), operation); }
    }
    private static void once(java.util.function.Consumer<OnlyOnce> test) { var rules = new OnlyOnce(); within(guarded(rules), () -> test.accept(rules)); }
    @SuppressWarnings("unchecked")
    private static <E extends Throwable> void sneak(Throwable failure) throws E { throw (E) failure; }

    /** The right to act is asked at the effect. The one given during the search is not enough. */
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "withdrawn_right")
    public void aRightWithdrawnAfterTheChoiceStopsTheEffect(GameTestHelper helper) {
        var steps = new ArrayList<Runnable>();
        var bud = Blocks.SMALL_AMETHYST_BUD.defaultBlockState().setValue(AmethystClusterBlock.FACING, Direction.EAST);
        var targets = new LinkedHashMap<Divinity, BlockState>();
        targets.put(Divinity.ELOAH, ((CropBlock) Blocks.WHEAT).getStateForAge(3));
        targets.put(Divinity.TET, Blocks.COPPER_BLOCK.defaultBlockState());
        targets.put(Divinity.ERIS, Blocks.COBWEB.defaultBlockState());
        targets.put(Divinity.AETHON, bud);
        targets.forEach((patron, state) -> steps.add(() -> once(rules -> {
            helper.setBlock(NEAR.below(), patron == Divinity.ELOAH ? Blocks.FARMLAND : Blocks.STONE);
            helper.setBlock(NEAR.west(), Blocks.BUDDING_AMETHYST);
            helper.setBlock(NEAR, state);
            var scene = Scene.of(helper, patron);
            scene.pray();
            check(rules.askedAgain, patron + " did not ask again");
            check(scene.block(NEAR) == state, patron + " acted on a block after the right was withdrawn");
            check(!scene.has(MarkType.of(MarkType.Kind.BLESSING, patron)), patron + " blessed a manifestation that did not happen");
            helper.setBlock(NEAR, Blocks.AIR);
            scene.leave();
        })));
        steps.add(() -> once(rules -> {
            var cow = helper.spawnWithNoFreeWill(EntityType.COW, NEAR); cow.setHealth(5);
            var scene = Scene.of(helper, Divinity.ELOAH);
            scene.pray();
            check(rules.askedAgain, "The right over the animal was not asked again");
            check(cow.getHealth() == 5, "An animal was healed after the right was withdrawn");
            cow.discard(); scene.leave();
        }));
        steps.add(() -> once(rules -> {
            var tool = new ItemStack(Items.IRON_PICKAXE); tool.setDamageValue(10);
            var scene = Scene.of(helper, Divinity.PTAH);
            scene.player().setItemInHand(InteractionHand.OFF_HAND, tool);
            scene.pray();
            check(rules.askedAgain, "The right over the tool was not asked again");
            check(scene.player().getOffhandItem().getDamageValue() == 10, "A tool was repaired after the right was withdrawn");
            scene.leave();
        }));
        steps.add(() -> once(rules -> {
            helper.setBlock(ALTAR.above(2), Blocks.DEEPSLATE_DIAMOND_ORE); helper.setBlock(ALTAR.above(), Blocks.DEEPSLATE_DIAMOND_ORE);
            var scene = Scene.of(helper, Divinity.TYCHE);
            scene.pray();
            check(rules.askedAgain, "The right over the ore was not asked again");
            check(OreReveal.of(scene.player().getUUID()) == null, "An ore was revealed after the right was withdrawn");
            helper.setBlock(ALTAR.above(2), Blocks.AIR); helper.setBlock(ALTAR.above(), Blocks.AIR);
            scene.leave();
        }));
        inTurn(helper, steps);
    }
    /** The catch happens up to ten seconds after the prayer, and the hook can drift into a claim. */
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "withdrawn_catch")
    public void theCatchAsksAgain(GameTestHelper helper) {
        var scene = Scene.of(helper, Divinity.TYCHE); var player = scene.player();
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.FISHING_ROD));
        var hook = cast(scene);
        within(guarded(denying(Operation.ENTITY)), () -> {
            FishingLuck.grant(player, hook, scene.tick());
            check(FishingLuck.adjust(hook, 2) == 2, "A catch was favored where the hook may not be touched");
            check(!FishingLuck.permitted(player.getUUID()), "A refused catch kept its permit");
        });
        hook.discard(); scene.leave(); helper.succeed();
    }
    /** Ageing the lower half of a door changes the upper half too. */
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "copper_door")
    public void aDoorNeedsTheRightOverBothHalves(GameTestHelper helper) {
        var upper = helper.absolutePos(NEAR.above());
        var steps = new ArrayList<Runnable>();
        for (boolean allowed : new boolean[] {false, true}) steps.add(() -> within(guarded((player, level, pos, operation) ->
            !allowed && pos.equals(upper) ? Decision.DENY : Decision.ALLOW), () -> {
                var door = Blocks.COPPER_DOOR.defaultBlockState();
                helper.setBlock(NEAR.below(), Blocks.STONE);
                helper.setBlock(NEAR, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
                helper.setBlock(NEAR.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
                var scene = Scene.of(helper, Divinity.TET);
                scene.pray();
                var expected = allowed ? Blocks.EXPOSED_COPPER_DOOR : Blocks.COPPER_DOOR;
                check(scene.block(NEAR).is(expected) && scene.block(NEAR.above()).is(expected),
                    "With the upper half " + (allowed ? "open" : "protected") + " the door became " + scene.block(NEAR) + " and " + scene.block(NEAR.above()));
                scene.leave();
            }));
        inTurn(helper, steps);
    }
    /** Servers use these modes to keep players from changing the world. */
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "game_modes")
    public void aPlayerWhoMayNotBuildChangesNoBlock(GameTestHelper helper) {
        var steps = new ArrayList<Runnable>();
        for (var mode : List.of(GameType.ADVENTURE, GameType.SPECTATOR)) steps.add(() -> {
            helper.setBlock(NEAR, Blocks.COBWEB);
            var scene = Scene.of(helper, Divinity.ERIS);
            scene.player().setGameMode(mode);
            scene.pray();
            check(scene.block(NEAR).is(Blocks.COBWEB), "A player in " + mode.getName() + " mode removed a block");
            helper.setBlock(NEAR, Blocks.AIR); scene.leave();
        });
        steps.add(() -> {
            var cow = helper.spawnWithNoFreeWill(EntityType.COW, NEAR); cow.setHealth(5);
            var scene = Scene.of(helper, Divinity.ELOAH);
            scene.player().setGameMode(GameType.SPECTATOR);
            scene.pray();
            check(cow.getHealth() == 5, "A spectator healed an animal");
            cow.discard(); scene.leave();
        });
        inTurn(helper, steps);
    }
    /** Gossip changes the prices of a villager for days, so it follows the same rule as every lasting change. */
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "gossip")
    public void villagersOfAClosedAreaKeepTheirOpinion(GameTestHelper helper) {
        var server = helper.getLevel().getServer(); var steps = new ArrayList<Runnable>();
        for (boolean open : new boolean[] {false, true}) steps.add(() -> {
            var scene = Scene.of(helper, Divinity.PTAH); var id = scene.player().getUUID(); scene.open(open);
            var village = new Village("minecraft:overworld", UUID.randomUUID().getMostSignificantBits());
            for (int i = 0; i < 10; i++) ReligionSessions.state(server).pray(id, i * 1200L);
            check(ReligionSessions.state(server).consecrate(village, id), "Consecration failed");
            for (int i = 0; i < 6; i++) ReligionSessions.consequences(server).offered(id, village, Divinity.PTAH, Divinity.PTAH, Divinity.PTAH, scene.site(), scene.tick());
            var villager = helper.spawnWithNoFreeWill(EntityType.VILLAGER, NEAR);
            DivineRites.village(scene.player(), helper.getLevel(), helper.absolutePos(ALTAR), village, Divinity.PTAH);
            check(villager.getPlayerReputation(scene.player()) == (open ? 5 : 0), "In an area that is " + (open ? "open" : "closed") +
                " the villager has an opinion of " + villager.getPlayerReputation(scene.player()));
            villager.discard(); scene.leave();
        });
        inTurn(helper, steps);
    }
    /** An answer that is late, missing or not an answer at all is a refusal, and never stops the server. */
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "bad_answers")
    public void onlyATimelyYesIsAYes(GameTestHelper helper) {
        var near = helper.absolutePos(NEAR);
        var providers = new LinkedHashMap<String, WorldProtection>();
        providers.put("no answer", (player, level, pos, operation) -> null);
        providers.put("a late answer", (player, level, pos, operation) -> {
            if (pos.equals(near)) try { Thread.sleep(120); } catch (InterruptedException stop) { Thread.currentThread().interrupt(); }
            return Decision.ALLOW;
        });
        providers.put("a checked exception", (player, level, pos, operation) -> { AuthorizationGameTest.<RuntimeException>sneak(new java.io.IOException("Expected failure of a test")); return Decision.ALLOW; });
        providers.put("a stack overflow", (player, level, pos, operation) -> { throw new StackOverflowError("Expected failure of a test"); });
        providers.put("a failed assertion", (player, level, pos, operation) -> { throw new AssertionError("Expected failure of a test"); });
        var steps = new ArrayList<Runnable>();
        providers.forEach((name, provider) -> steps.add(() -> within(guarded(provider), () -> {
            helper.setBlock(NEAR, Blocks.COBWEB);
            var scene = Scene.of(helper, Divinity.ERIS);
            try { scene.pray(); }
            catch (GameTestAssertException failure) { throw failure; }
            catch (Throwable failure) { throw new GameTestAssertException("With " + name + " the failure reached the server: " + failure); }
            check(scene.block(NEAR).is(Blocks.COBWEB), "With " + name + " the block was changed");
            scene.leave();
        })));
        // A search asks about hundreds of places. A provider that is always slow must not hold the server for each of them.
        var calls = new int[1];
        steps.add(() -> within(guarded((player, level, pos, operation) -> {
            calls[0]++;
            try { Thread.sleep(30); } catch (InterruptedException stop) { Thread.currentThread().interrupt(); }
            return Decision.ALLOW;
        }), () -> {
            var scene = Scene.of(helper, Divinity.TYCHE);
            scene.pray();
            check(calls[0] > 0 && calls[0] <= 4, "A slow provider was asked " + calls[0] + " times in one tick");
            check(OreReveal.of(scene.player().getUUID()) == null, "A slow provider revealed an ore");
            scene.leave();
        }));
        inTurn(helper, steps);
    }
    /** To show an ore, reading the block and revealing it must both be allowed. */
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "reveal_rights")
    public void aRevealNeedsBothRights(GameTestHelper helper) {
        var steps = new ArrayList<Runnable>();
        for (var denied : List.of(Operation.READ, Operation.REVEAL)) steps.add(() -> within(guarded(denying(denied)), () -> {
            helper.setBlock(ALTAR.above(), Blocks.DEEPSLATE_DIAMOND_ORE); helper.setBlock(ALTAR.above(2), Blocks.DEEPSLATE_DIAMOND_ORE);
            var scene = Scene.of(helper, Divinity.TYCHE);
            scene.pray();
            check(OreReveal.of(scene.player().getUUID()) == null, "An ore was revealed without the right " + denied);
            scene.leave();
        }));
        inTurn(helper, steps);
    }

    /** The altar stands on the last block of a chunk. The nearest target is in the next chunk, the second in its own. */
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "borders", timeoutTicks = 200)
    public void aManifestationStopsAtTheBorder(GameTestHelper helper) {
        var level = helper.getLevel(); var influence = ReligionSessions.influence(level.getServer());
        var origin = helper.absolutePos(ALTAR);
        int border = ((origin.getX() >> 4) + 1) << 4, z = ((origin.getZ() >> 4) << 4) + 8;
        var altar = new BlockPos(border - 1, origin.getY() + 12, z); var beyond = altar.east(); var inside = altar.west(2);
        var here = InfluenceProtection.area(level, inside); var next = InfluenceProtection.area(level, beyond);
        check(here.chunkX() + 1 == next.chunkX() && here.chunkZ() == next.chunkZ(), "The altar is not at a border");
        var waiting = Scene.of(helper, Divinity.ERIS);
        var steps = new ArrayList<Runnable>();
        for (int which = 0; which < 4; which++) {
            boolean openHere = (which & 1) != 0, openNext = (which & 2) != 0;
            // Only the nearest allowed target is touched.
            boolean takesNext = openNext, takesHere = openHere && !openNext;
            steps.add(() -> { influence.enableArea(here, openHere); influence.enableArea(next, openNext); });
            steps.add(() -> borderCase(helper, altar, beyond, inside, takesNext, takesHere, "Own area " + openHere + ", next area " + openNext));
        }
        steps.add(() -> {
            // The same chunk of another dimension is another area.
            influence.enableArea(here, false); influence.enableArea(next, false);
            influence.enableArea(new Area("minecraft:the_nether", next.chunkX(), next.chunkZ()), true);
            borderCase(helper, altar, beyond, inside, false, false, "Area open in another dimension");
            influence.enableArea(new Area("minecraft:the_nether", next.chunkX(), next.chunkZ()), false);
        });
        steps.add(() -> {
            influence.enableArea(here, true); influence.enableArea(next, true);
            var world = level.getWorldBorder(); double x = world.getCenterX(), centerZ = world.getCenterZ(), size = world.getSize();
            world.setCenter(border - 100, z); world.setSize(200);
            try { borderCase(helper, altar, beyond, inside, false, true, "Outside the world border"); }
            finally { world.setCenter(x, centerZ); world.setSize(size); }
            influence.enableArea(here, false); influence.enableArea(next, false);
            for (var pos : List.of(altar, beyond, inside)) level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            waiting.leave();
        });
        // The chunk beyond the border is loaded by the player, a few ticks after its arrival.
        helper.runAfterDelay(30, () -> {
            check(level.hasChunkAt(beyond.east()) && level.hasChunkAt(inside), "The chunks around the border are not loaded");
            inTurn(helper, steps);
        });
    }
    private static void borderCase(GameTestHelper helper, BlockPos altar, BlockPos beyond, BlockPos inside, boolean takesNext, boolean takesHere, String name) {
        var level = helper.getLevel(); var web = Blocks.COBWEB.defaultBlockState();
        level.setBlockAndUpdate(altar, Blocks.LODESTONE.defaultBlockState());
        level.setBlockAndUpdate(beyond, web); level.setBlockAndUpdate(inside, web);
        var eris = follower(helper, Divinity.ERIS);
        eris.pray(relative(helper, altar));
        check(level.getBlockState(beyond).isAir() == takesNext && level.getBlockState(inside).isAir() == takesHere,
            name + ": the cobwebs are " + level.getBlockState(beyond) + " beyond the border and " + level.getBlockState(inside) + " inside");
        eris.leave();
        level.setBlockAndUpdate(beyond, Blocks.AIR.defaultBlockState()); level.setBlockAndUpdate(inside, Blocks.AIR.defaultBlockState());
        var far = helper.spawnWithNoFreeWill(EntityType.COW, relative(helper, beyond)); far.setHealth(5);
        var near = helper.spawnWithNoFreeWill(EntityType.COW, relative(helper, inside)); near.setHealth(5);
        var eloah = follower(helper, Divinity.ELOAH);
        eloah.pray(relative(helper, altar));
        check(far.getHealth() == (takesNext ? 7 : 5) && near.getHealth() == (takesHere ? 7 : 5),
            name + ": the cows have " + far.getHealth() + " health beyond the border and " + near.getHealth() + " inside");
        far.discard(); near.discard(); eloah.leave();
    }
    /** The method of Minecraft with a similar name does not undo absolutePos. */
    private static BlockPos relative(GameTestHelper helper, BlockPos pos) { return pos.subtract(helper.absolutePos(BlockPos.ZERO)); }
    /** Like a scene, but without opening the areas of the structure, which can be the ones under test. */
    private static Scene follower(GameTestHelper helper, Divinity patron) {
        var influence = ReligionSessions.influence(helper.getLevel().getServer()); var before = new HashMap<Area, Boolean>();
        for (int x = 0; x < 8; x += 7) for (int z = 0; z < 8; z += 7) {
            var area = InfluenceProtection.area(helper.getLevel(), helper.absolutePos(new BlockPos(x, 1, z)));
            before.put(area, influence.areaEnabled(area));
        }
        var scene = Scene.of(helper, patron);
        before.forEach(influence::enableArea);
        return scene;
    }
}
