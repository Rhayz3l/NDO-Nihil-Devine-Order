package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.*;
import dev.nihil.divineorder.domain.Religion.Player;
import dev.nihil.divineorder.domain.Religion.Village;
import dev.nihil.divineorder.persistence.ReligionStore;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.*;
import org.slf4j.LoggerFactory;
import java.util.*;

/**
 * Every manifestation runs through the real interaction path of the server. Each test has its own batch, because the
 * budgets of a tick are shared by all players.
 */
public class InfluenceGameTest implements FabricGameTest {
    static final BlockPos ALTAR = new BlockPos(4, 1, 4), NEAR = new BlockPos(3, 2, 3);
    /**
     * What the server had restored when it started. The event and the curse of the restart tests last 6000 ticks, and the
     * test server does not wait between ticks, so on some machines they are over before their test runs again.
     */
    private static ConsequenceArchive restored;
    static void remember(MinecraftServer server) { restored = ReligionSessions.consequences(server).snapshot(server.overworld().getGameTime()); }
    static void check(boolean condition, String message) { if (!condition) throw new GameTestAssertException(message); }

    /** Structures can share a chunk, and with it the limit of four manifestations per minute. Those of this tick are kept. */
    @SuppressWarnings("unchecked")
    private static void forgetEarlierAdmissions(GameTestHelper helper) {
        var server = helper.getLevel().getServer(); long now = server.overworld().getGameTime();
        try {
            var field = dev.nihil.divineorder.application.DivineInfluenceService.class.getDeclaredField("admissions"); field.setAccessible(true);
            ((Map<?, ArrayDeque<Long>>) field.get(ReligionSessions.influence(server))).values().forEach(times -> times.removeIf(time -> time < now));
        } catch (ReflectiveOperationException failure) { throw new IllegalStateException(failure); }
    }
    /** One survival player, one altar and the chunks of one test structure. */
    record Scene(GameTestHelper helper, ServerPlayer player) {
        static Scene of(GameTestHelper helper, Divinity patron) {
            forgetEarlierAdmissions(helper);
            helper.setBlock(ALTAR, Blocks.LODESTONE);
            var scene = new Scene(helper, helper.makeMockServerPlayerInLevel());
            scene.player.setGameMode(GameType.SURVIVAL);
            scene.player.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(4, 1, 6))));
            ReligionSessions.state(scene.player.server).affiliate(scene.player.getUUID(), patron);
            scene.open(true);
            return scene;
        }
        void open(boolean enabled) {
            for (int x = 0; x < 8; x += 7) for (int z = 0; z < 8; z += 7)
                ReligionSessions.influence(player.server).enableArea(InfluenceProtection.area(helper.getLevel(), helper.absolutePos(new BlockPos(x, 1, z))), enabled);
        }
        InteractionResult use(BlockPos pos, InteractionHand hand) {
            var target = helper.absolutePos(pos);
            return player.gameMode.useItemOn(player, helper.getLevel(), player.getItemInHand(hand), hand,
                new BlockHitResult(Vec3.atCenterOf(target), Direction.UP, target, false));
        }
        void pray() { pray(ALTAR); }
        /** The prayer itself must succeed, whatever happens to the manifestation. */
        void pray(BlockPos altar) {
            int faith = faith();
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.AMETHYST_SHARD));
            use(altar, InteractionHand.MAIN_HAND);
            check(faith() == faith + 10, "The prayer itself failed");
            check(player.getMainHandItem().getCount() == 1, "The prayer consumed the shard");
        }
        int faith() { return ReligionSessions.state(player.server).player(player.getUUID()).faith(); }
        long tick() { return player.server.overworld().getGameTime(); }
        BlockState block(BlockPos pos) { return helper.getBlockState(pos); }
        boolean has(MarkType type) { return ReligionSessions.consequences(player.server).has(player.getUUID(), type, tick()); }
        DivineEvent.Site site() {
            var pos = player.blockPosition();
            return new DivineEvent.Site(helper.getLevel().dimension().location().toString(), pos.getX(), pos.getY(), pos.getZ());
        }
        void leave() { player.server.getPlayerList().remove(player); }
    }
    private static Player devotee(Divinity patron) { return new Player(100, patron, Map.of(patron, 20), 0); }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "eloah_crop")
    public void eloahGrowsOneCropByOneAge(GameTestHelper helper) {
        var scene = Scene.of(helper, Divinity.ELOAH);
        var crop = (CropBlock) Blocks.WHEAT;
        for (var pos : List.of(new BlockPos(3, 2, 4), new BlockPos(6, 2, 6))) {
            helper.setBlock(pos.below(), Blocks.FARMLAND); helper.setBlock(pos, crop.getStateForAge(3));
        }
        scene.pray();
        check(scene.block(new BlockPos(3, 2, 4)) == crop.getStateForAge(4), "The nearest crop did not grow by one age");
        check(scene.block(new BlockPos(6, 2, 6)) == crop.getStateForAge(3), "A second crop grew");
        check(scene.has(MarkType.BLESSING_ELOAH), "An applied manifestation must bless");
        // The same tick allows no second prayer, and the finished opportunity cannot be used again.
        scene.use(ALTAR, InteractionHand.MAIN_HAND);
        check(scene.faith() == 10 && scene.block(new BlockPos(3, 2, 4)) == crop.getStateForAge(4), "The manifestation was repeated");
        scene.leave(); helper.succeed();
    }
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "eloah_animal")
    public void eloahRestoresOneAnimal(GameTestHelper helper) {
        var scene = Scene.of(helper, Divinity.ELOAH);
        var cow = helper.spawnWithNoFreeWill(EntityType.COW, NEAR); cow.setHealth(5);
        var healthy = helper.spawnWithNoFreeWill(EntityType.PIG, ALTAR.above());
        scene.pray();
        check(cow.getHealth() == 7, "The cow has " + cow.getHealth() + " health instead of 7");
        check(healthy.getHealth() == healthy.getMaxHealth(), "A healthy animal changed");
        cow.discard(); healthy.discard(); scene.leave(); helper.succeed();
    }
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "ptah_compost")
    public void ptahAdvancesTheComposterForOneItem(GameTestHelper helper) {
        var scene = Scene.of(helper, Divinity.PTAH); var player = scene.player;
        helper.setBlock(NEAR, Blocks.COMPOSTER.defaultBlockState().setValue(ComposterBlock.LEVEL, 6));
        player.getInventory().setItem(5, new ItemStack(Items.WHEAT_SEEDS));
        scene.pray();
        check(DivineManifestations.reservation(player.getUUID()) != null, "The composter was not reserved");
        check(scene.block(NEAR).getValue(ComposterBlock.LEVEL) == 6, "The composter changed before the offering");
        // Not a stick, which Flan uses to inspect claims.
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BRICK));
        check(scene.use(NEAR, InteractionHand.MAIN_HAND) == InteractionResult.PASS, "An unrelated item was accepted");
        check(DivineManifestations.reservation(player.getUUID()) != null, "An unrelated item closed the reservation");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WHEAT_SEEDS, 5));
        check(scene.use(NEAR, InteractionHand.MAIN_HAND) == InteractionResult.CONSUME, "The offering was not handled");
        check(scene.block(NEAR).getValue(ComposterBlock.LEVEL) == 7, "The composter did not advance by one level");
        check(player.getMainHandItem().getCount() == 4, "The offering consumed " + (5 - player.getMainHandItem().getCount()) + " items");
        check(DivineManifestations.reservation(player.getUUID()) == null, "The reservation survived its use");
        check(scene.has(MarkType.BLESSING_PTAH), "The offering must bless");
        helper.runAfterDelay(25, () -> {
            check(scene.block(NEAR).getValue(ComposterBlock.LEVEL) == 8, "The compost did not mature");
            scene.leave(); helper.succeed();
        });
    }
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "ptah_reservation", timeoutTicks = 200)
    public void ptahReservationEndsWithThePatronAndWithTime(GameTestHelper helper) {
        var left = Scene.of(helper, Divinity.PTAH); var late = Scene.of(helper, Divinity.PTAH);
        helper.setBlock(NEAR, Blocks.COMPOSTER);
        for (var scene : List.of(left, late)) {
            scene.player.getInventory().setItem(5, new ItemStack(Items.WHEAT_SEEDS));
            scene.pray();
            check(DivineManifestations.reservation(scene.player.getUUID()) != null, "Missing reservation");
        }
        left.player.server.getCommands().performPrefixedCommand(left.player.createCommandSourceStack(), "nihil leave");
        check(DivineManifestations.reservation(left.player.getUUID()) == null, "The reservation survived a change of patron");
        helper.runAfterDelay(105, () -> {
            check(DivineManifestations.reservation(late.player.getUUID()) == null, "The reservation did not expire");
            check(late.block(NEAR).getValue(ComposterBlock.LEVEL) == 0, "An expired reservation changed the composter");
            left.leave(); late.leave(); helper.succeed();
        });
    }
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "ptah_closed")
    public void ptahLeavesARefusedOfferingToVanilla(GameTestHelper helper) {
        var scene = Scene.of(helper, Divinity.PTAH); var player = scene.player;
        helper.setBlock(NEAR, Blocks.COMPOSTER);
        player.getInventory().setItem(5, new ItemStack(Items.WHEAT_SEEDS));
        scene.pray(); scene.open(false);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WHEAT_SEEDS, 5));
        scene.use(NEAR, InteractionHand.MAIN_HAND);
        check(DivineManifestations.reservation(player.getUUID()) == null, "A refused offering can be tried again");
        check(!scene.has(MarkType.BLESSING_PTAH), "A refused offering must not bless");
        check(player.getMainHandItem().getCount() == 4, "Vanilla must take one item, and NDO none");
        scene.leave(); helper.succeed();
    }
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "uncertain", timeoutTicks = 200)
    public void anInterruptedEffectIsRecordedAndNeverRepeated(GameTestHelper helper) {
        var scene = Scene.of(helper, Divinity.ELOAH); var influence = ReligionSessions.influence(scene.player.server);
        int[] calls = {0};
        var broken = new net.minecraft.world.entity.animal.Cow(EntityType.COW, helper.getLevel()) {
            @Override public void heal(float amount) { calls[0]++; setHealth(getHealth() + 1); throw new IllegalStateException("Expected failure of a test"); }
        };
        broken.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(NEAR))); broken.setHealth(5);
        helper.getLevel().addFreshEntity(broken);
        influence.acknowledgeIncidents();
        scene.pray();
        check(calls[0] == 1, "The effect ran " + calls[0] + " times");
        check(influence.incidents().size() == 1 && influence.incidents().getFirst().outcome() == DivineOpportunity.Outcome.UNCERTAIN, "The uncertain result was not recorded");
        check(!scene.has(MarkType.BLESSING_ELOAH), "An uncertain manifestation must not bless");
        helper.runAfterDelay(110, () -> {
            check(calls[0] == 1 && broken.getHealth() == 6, "The effect was repeated or undone");
            check(influence.snapshot(scene.tick()).incidents().size() == 1, "The checkpoint lost the incident");
            check(influence.acknowledgeIncidents() == 1 && influence.incidents().isEmpty(), "The operator could not close the incident");
            broken.discard(); scene.leave(); helper.succeed();
        });
    }
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "ptah_repair")
    public void ptahRepairsOnlyAPlainIronPickaxe(GameTestHelper helper) {
        var expected = new LinkedHashMap<ItemStack, Integer>();
        var worn = new ItemStack(Items.IRON_PICKAXE); worn.setDamageValue(10); expected.put(worn, 8);
        var almostNew = new ItemStack(Items.IRON_PICKAXE); almostNew.setDamageValue(1); expected.put(almostNew, 0);
        var diamond = new ItemStack(Items.DIAMOND_PICKAXE); diamond.setDamageValue(10); expected.put(diamond, 10);
        var named = new ItemStack(Items.IRON_PICKAXE); named.setDamageValue(10);
        named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Mine")); expected.put(named, 10);
        expected.forEach((tool, damage) -> {
            var scene = Scene.of(helper, Divinity.PTAH);
            scene.player.setItemInHand(InteractionHand.OFF_HAND, tool);
            scene.pray();
            check(scene.player.getOffhandItem().getDamageValue() == damage, tool + " has damage " + scene.player.getOffhandItem().getDamageValue() + " instead of " + damage);
            scene.leave();
        });
        helper.succeed();
    }
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "tet_copper")
    public void tetAgesCopperButNotWaxedCopper(GameTestHelper helper) {
        var scene = Scene.of(helper, Divinity.TET);
        var stairs = Blocks.CUT_COPPER_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST);
        helper.setBlock(ALTAR.above(), Blocks.WAXED_COPPER_BLOCK);
        helper.setBlock(NEAR, stairs);
        scene.pray();
        check(scene.block(NEAR) == Blocks.EXPOSED_CUT_COPPER_STAIRS.withPropertiesOf(stairs), "The copper did not advance or lost its properties");
        check(scene.block(ALTAR.above()).is(Blocks.WAXED_COPPER_BLOCK), "Waxed copper changed");
        scene.leave(); helper.succeed();
    }
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "tet_breath")
    public void tetGivesAirToADrowningAnimal(GameTestHelper helper) {
        var scene = Scene.of(helper, Divinity.TET);
        for (int x = 1; x <= 3; x++) for (int z = 2; z <= 4; z++) for (int y = 1; y <= 4; y++)
            helper.setBlock(new BlockPos(x, y, z), x == 2 && z == 3 && y > 1 ? Blocks.WATER : Blocks.GLASS);
        var cow = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 2, 3));
        helper.runAfterDelay(5, () -> {
            check(cow.isEyeInFluid(FluidTags.WATER), "The cow is not under water");
            cow.setAirSupply(100);
            scene.pray();
            check(cow.getAirSupply() == 140, "The cow has " + cow.getAirSupply() + " air instead of 140");
            cow.discard(); scene.leave(); helper.succeed();
        });
    }
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "tyche_ore")
    public void tycheRevealsOneOrePrivately(GameTestHelper helper) {
        var scene = Scene.of(helper, Divinity.TYCHE); var player = scene.player;
        var offset = ManifestationPlanner.oreTable().stream().filter(p -> Math.abs(p.getX()) <= 3 && Math.abs(p.getZ()) <= 3 && p.getY() >= 2).findFirst().orElseThrow();
        var ore = ALTAR.offset(offset);
        helper.setBlock(ore, Blocks.DEEPSLATE_DIAMOND_ORE);
        scene.pray();
        var reveal = OreReveal.of(player.getUUID());
        check(reveal != null && reveal.pos().equals(helper.absolutePos(ore)), "The ore was not revealed");
        check(scene.block(ore) == Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState(), "The ore changed");
        check(helper.getLevel().getEntity(reveal.entity()) == null, "The outline joined the world");
        check(player.getEffect(MobEffects.LUCK) == null && player.getLuck() == 0, "Tyche changed the Luck of the player");
        OreReveal.expire(player.server, player.getUUID(), reveal.expires() - 1);
        check(OreReveal.of(player.getUUID()) != null, "The reveal ended too early");
        OreReveal.expire(player.server, player.getUUID(), reveal.expires());
        check(OreReveal.of(player.getUUID()) == null, "The reveal did not expire");
        // The indication belongs to the patron who gave it.
        OreReveal.show(player, helper.getLevel(), helper.absolutePos(ore), scene.block(ore), scene.tick());
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), "nihil leave");
        check(OreReveal.of(player.getUUID()) == null, "The reveal survived a change of patron");
        scene.leave(); helper.succeed();
    }
    static FishingHook cast(Scene scene) {
        var hook = new FishingHook(scene.player, scene.helper.getLevel(), 0, 0);
        scene.helper.getLevel().addFreshEntity(hook);
        check(scene.player.fishing == hook, "The hook is not active");
        return hook;
    }
    /** Runs the real loot path, which the mixin changes. */
    private static void reelIn(Scene scene, FishingHook hook) throws ReflectiveOperationException {
        // One of these counters is the bite. Their names differ in the distributed JAR, and no other one affects the catch.
        for (var field : FishingHook.class.getDeclaredFields()) {
            if (field.getType() != int.class || java.lang.reflect.Modifier.isStatic(field.getModifiers()) || java.lang.reflect.Modifier.isFinal(field.getModifiers())) continue;
            field.setAccessible(true); field.setInt(hook, 20);
        }
        hook.retrieve(scene.player.getOffhandItem());
    }
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "tyche_fishing")
    public void tycheFavorsOneCatchOfOneHook(GameTestHelper helper) throws Exception {
        FishingLuck.reset();
        var scene = Scene.of(helper, Divinity.TYCHE); var other = Scene.of(helper, Divinity.TYCHE);
        for (var s : List.of(scene, other)) s.player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.FISHING_ROD));
        var hook = cast(scene); var stranger = cast(other);
        if (FishingHookCutter.enabled()) {
            // This server started with a hook class that no longer has the call NDO needs.
            check(!FishingHookProbe.injected(), "The missing injection point was not noticed");
            scene.pray();
            check(!FishingLuck.permitted(scene.player.getUUID()), "A permit was given although nothing can use it");
            check(!scene.has(MarkType.BLESSING_TYCHE), "A manifestation that did not happen must not bless");
            reelIn(scene, hook);
            check(!helper.getEntities(EntityType.ITEM, new BlockPos(4, 1, 6), 8).isEmpty(), "Vanilla fishing stopped working");
            stranger.discard(); helper.killAllEntitiesOfClass(ItemEntity.class);
            LoggerFactory.getLogger("NDO GameTest").info("Verified a start without the fishing injection point");
            scene.leave(); other.leave(); helper.succeed(); return;
        }
        check(FishingHookProbe.injected(), "The mixin is missing from the hook class");
        scene.pray();
        check(FishingLuck.permitted(scene.player.getUUID()), "The hook was not favored");
        check(FishingLuck.adjust(stranger, 2) == 2 && FishingLuck.permitted(scene.player.getUUID()), "Another hook used the permit");
        reelIn(scene, hook);
        check(!FishingLuck.permitted(scene.player.getUUID()), "The catch did not consume the permit");
        var next = cast(scene);
        FishingLuck.grant(scene.player, next, scene.tick());
        check(FishingLuck.adjust(next, 2) == 3 && FishingLuck.adjust(next, 2) == 2, "The bonus must be 1 and work once");
        FishingLuck.grant(scene.player, next, scene.tick() - FishingLuck.DURATION);
        check(FishingLuck.adjust(next, 2) == 2, "An expired permit worked");
        next.discard(); stranger.discard();
        helper.killAllEntitiesOfClass(ItemEntity.class);
        scene.leave(); other.leave(); helper.succeed();
    }
    /** Rolls the vanilla table with the luck of an ordinary hook and of a favored one. The seeds are fixed. */
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "tyche_statistics")
    public void aFavoredCatchBringsMoreTreasure(GameTestHelper helper) {
        var scene = Scene.of(helper, Divinity.TYCHE); var level = helper.getLevel();
        scene.player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.FISHING_ROD));
        var hook = cast(scene);
        // Rods are left out, because they are also junk.
        var treasure = Set.of(Items.NAME_TAG, Items.SADDLE, Items.BOW, Items.ENCHANTED_BOOK, Items.NAUTILUS_SHELL);
        var table = level.getServer().reloadableRegistries().getLootTable(BuiltInLootTables.FISHING);
        FishingLuck.grant(scene.player, hook, scene.tick());
        int rolls = 20_000; int[] found = new int[2];
        float[] luck = {0, FishingLuck.adjust(hook, 0)};
        for (int i = 0; i < 2; i++) {
            var params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, hook.position())
                .withParameter(LootContextParams.TOOL, scene.player.getOffhandItem()).withParameter(LootContextParams.THIS_ENTITY, hook)
                .withLuck(luck[i]).create(LootContextParamSets.FISHING);
            var seeds = new Random(1); int kind = i;
            for (int n = 0; n < rolls; n++) table.getRandomItems(params, seeds.nextLong(), stack -> { if (treasure.contains(stack.getItem())) found[kind]++; });
        }
        // The weights of the table give 5/100 and 7/99, of which five entries out of six are counted here.
        double plain = found[0] / (double) rolls, favored = found[1] / (double) rolls;
        LoggerFactory.getLogger("NDO GameTest").info("Treasure without favor {}, with favor {}", plain, favored);
        check(Math.abs(plain - 5 / 100.0 * 5 / 6) < 0.006, "An ordinary catch has a treasure share of " + plain);
        check(Math.abs(favored - 7 / 99.0 * 5 / 6) < 0.006, "A favored catch has a treasure share of " + favored);
        hook.discard(); scene.leave(); helper.succeed();
    }
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "eris_web")
    public void erisClearsOneCobwebWithoutDrops(GameTestHelper helper) {
        var scene = Scene.of(helper, Divinity.ERIS); var far = new BlockPos(6, 2, 6);
        helper.setBlock(NEAR, Blocks.COBWEB); helper.setBlock(far, Blocks.COBWEB);
        scene.pray();
        check(scene.block(NEAR).isAir() && scene.block(far).is(Blocks.COBWEB), "Exactly one cobweb must be cleared");
        check(helper.getEntities(EntityType.ITEM, NEAR, 3).isEmpty(), "The cobweb dropped an item");
        scene.leave(); helper.succeed();
    }
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "eris_weakness")
    public void erisWeakensTheZombieAndTheHuskThatHuntThePlayer(GameTestHelper helper) {
        for (EntityType<? extends Zombie> type : List.of(EntityType.ZOMBIE, EntityType.HUSK)) {
            var scene = Scene.of(helper, Divinity.ERIS);
            var idle = helper.spawnWithNoFreeWill(type, ALTAR.above());
            var hunter = helper.spawnWithNoFreeWill(type, NEAR); hunter.setTarget(scene.player);
            double before = hunter.getAttributeValue(Attributes.ATTACK_DAMAGE);
            scene.pray();
            var weakness = hunter.getEffect(MobEffects.WEAKNESS);
            check(weakness != null && weakness.getDuration() == 60 && weakness.getAmplifier() == 0, "The hunter was not weakened");
            check(hunter.getAttributeValue(Attributes.ATTACK_DAMAGE) < before, "Weakness did not reduce melee damage");
            check(hunter.getTarget() == scene.player, "The target changed");
            check(!idle.hasEffect(MobEffects.WEAKNESS), "An idle mob was weakened");
            idle.discard(); hunter.discard(); scene.leave();
        }
        helper.succeed();
    }
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "aethon_crystal")
    public void aethonTransformsASupportedBud(GameTestHelper helper) {
        var scene = Scene.of(helper, Divinity.AETHON);
        var bud = Blocks.SMALL_AMETHYST_BUD.defaultBlockState();
        helper.setBlock(ALTAR.above(), bud);
        helper.setBlock(new BlockPos(2, 2, 3), Blocks.BUDDING_AMETHYST);
        helper.setBlock(NEAR, bud.setValue(AmethystClusterBlock.FACING, Direction.EAST));
        scene.pray();
        check(scene.block(NEAR) == Blocks.MEDIUM_AMETHYST_BUD.defaultBlockState().setValue(AmethystClusterBlock.FACING, Direction.EAST), "The bud did not advance or lost its direction");
        check(scene.block(ALTAR.above()) == bud, "A bud without budding amethyst changed");
        scene.leave(); helper.succeed();
    }
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "aethon_fire")
    public void aethonReleasesABurningAnimal(GameTestHelper helper) {
        var scene = Scene.of(helper, Divinity.AETHON);
        helper.setBlock(new BlockPos(6, 1, 6), Blocks.NETHERRACK); helper.setBlock(new BlockPos(6, 2, 6), Blocks.FIRE);
        var inFire = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(6, 2, 6)); inFire.setRemainingFireTicks(100);
        var cow = helper.spawnWithNoFreeWill(EntityType.COW, NEAR); cow.setRemainingFireTicks(100);
        scene.pray();
        check(!cow.isOnFire(), "The cow still burns");
        check(inFire.isOnFire(), "A mob inside a fire is not a valid target");
        cow.discard(); inFire.discard(); helper.setBlock(new BlockPos(6, 2, 6), Blocks.AIR);
        scene.leave(); helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "permissions")
    public void nothingChangesWithoutPermission(GameTestHelper helper) {
        helper.setBlock(NEAR, Blocks.COBWEB);
        var closed = Scene.of(helper, Divinity.ERIS); closed.open(false);
        closed.pray();
        check(closed.block(NEAR).is(Blocks.COBWEB), "A closed area was changed");
        closed.leave();
        for (var answer : List.of(WorldProtection.Decision.DENY, WorldProtection.Decision.UNKNOWN, WorldProtection.Decision.ALLOW)) {
            var scene = Scene.of(helper, Divinity.ERIS);
            TestProtection.answer = answer; TestProtection.broken = answer == WorldProtection.Decision.ALLOW;
            try { scene.pray(); } finally { TestProtection.answer = WorldProtection.Decision.ALLOW; TestProtection.broken = false; }
            check(scene.block(NEAR).is(Blocks.COBWEB), "A provider that did not allow the change was ignored");
            check(!scene.has(MarkType.BLESSING_ERIS), "A manifestation that did not happen must not bless");
            scene.leave();
        }
        var allowed = Scene.of(helper, Divinity.ERIS); allowed.open(false);
        var server = allowed.player.server;
        var stack = allowed.player.createCommandSourceStack().withPosition(Vec3.atCenterOf(helper.absolutePos(NEAR)));
        var area = InfluenceProtection.area(helper.getLevel(), allowed.player.blockPosition());
        server.getCommands().performPrefixedCommand(stack.withPermission(0), "nihil influence allow");
        check(!ReligionSessions.influence(server).areaEnabled(area), "A player without permission opened an area");
        server.getCommands().performPrefixedCommand(stack.withPermission(2), "nihil influence allow");
        check(ReligionSessions.influence(server).areaEnabled(area), "The operator command failed");
        for (var command : List.of("status", "incidents", "incidents acknowledge"))
            server.getCommands().performPrefixedCommand(stack.withPermission(2), "nihil influence " + command);
        allowed.leave(); helper.succeed();
    }
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "crowd")
    public void aCrowdClosesTheSearchWithoutEffect(GameTestHelper helper) {
        var scene = Scene.of(helper, Divinity.ELOAH);
        var cows = new ArrayList<Mob>();
        for (int i = 0; i <= ManifestationPlanner.QUERY_RESULTS; i++) {
            var cow = helper.spawnWithNoFreeWill(EntityType.COW, NEAR); cow.setHealth(5); cows.add(cow);
        }
        scene.pray();
        check(cows.stream().allMatch(cow -> cow.getHealth() == 5), "An arbitrary animal of the crowd was chosen");
        cows.forEach(Entity::discard); scene.leave(); helper.succeed();
    }
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "area_limit")
    public void anAreaAdmitsFourManifestations(GameTestHelper helper) {
        var webs = List.of(new BlockPos(3, 2, 4), new BlockPos(5, 2, 4), new BlockPos(4, 2, 3), new BlockPos(4, 2, 5), new BlockPos(3, 2, 3));
        webs.forEach(pos -> helper.setBlock(pos, Blocks.COBWEB));
        for (int i = 0; i < 5; i++) { var scene = Scene.of(helper, Divinity.ERIS); scene.pray(); scene.leave(); }
        long left = webs.stream().filter(pos -> helper.getBlockState(pos).is(Blocks.COBWEB)).count();
        check(left == 1, left + " cobwebs left instead of 1");
        helper.succeed();
    }
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "marks")
    public void leavingCursesAndAttunementAbsolves(GameTestHelper helper) {
        var scene = Scene.of(helper, Divinity.ELOAH); var player = scene.player;
        var religion = ReligionSessions.state(player.server);
        for (int i = 0; i < 10; i++) check(religion.pray(player.getUUID(), i * 1200L), "Prayer setup failed");
        var commands = player.server.getCommands();
        commands.performPrefixedCommand(player.createCommandSourceStack(), "nihil leave");
        check(scene.has(MarkType.CURSE_ELOAH), "A Devotee left without consequences");
        helper.runAfterDelay(2, () -> {
            check(player.getMaxHealth() == 16, "The curse left " + player.getMaxHealth() + " health");
            commands.performPrefixedCommand(player.createCommandSourceStack(), "nihil follow eloah");
            commands.performPrefixedCommand(player.createCommandSourceStack(), "nihil status");
            player.setShiftKeyDown(true);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.AMETHYST_SHARD));
            net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.invoker().interact(player, helper.getLevel(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(helper.absolutePos(ALTAR)), Direction.UP, helper.absolutePos(ALTAR), false));
            player.setShiftKeyDown(false);
            check(!scene.has(MarkType.CURSE_ELOAH), "Attunement did not lift the curse");
            helper.runAfterDelay(2, () -> {
                check(player.getMaxHealth() == 20, "The curse kept its modifier");
                scene.leave(); helper.succeed();
            });
        });
    }
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "mark_effects")
    public void everyMarkChangesItsOwnAttribute(GameTestHelper helper) {
        var scene = Scene.of(helper, null); var player = scene.player; var service = ReligionSessions.consequences(player.server);
        for (var type : MarkType.values()) {
            var modifier = DivineMarkEffects.modifier(type);
            if (type.divinity() == Divinity.TYCHE) { check(modifier == null, "Tyche must not use attributes"); continue; }
            double before = player.getAttributeValue(modifier.attribute());
            give(scene, type); DivineMarkEffects.sync(player); DivineMarkEffects.sync(player);
            double after = player.getAttributeValue(modifier.attribute());
            check(modifier.amount() > 0 ? after > before : after < before, type + " changed nothing: " + before + " -> " + after);
            // Attuning lifts a curse, and a curse that is lifted leaves nothing behind.
            if (type.kind() == MarkType.Kind.BLESSING) give(scene, MarkType.of(MarkType.Kind.CURSE, type.divinity()));
            service.attuned(player.getUUID(), devotee(type.divinity()), scene.site(), scene.tick());
            DivineMarkEffects.sync(player);
            check(player.getAttributeValue(modifier.attribute()) == before, type + " left a modifier");
        }
        scene.leave(); helper.succeed();
    }
    private static void give(Scene scene, MarkType type) {
        var service = ReligionSessions.consequences(scene.player.server); var id = scene.player.getUUID();
        if (type.kind() == MarkType.Kind.BLESSING) service.manifested(id, devotee(type.divinity()), scene.site(), scene.tick());
        else service.affiliated(id, devotee(type.divinity()), null, scene.site(), scene.tick());
        check(scene.has(type), "Missing " + type);
    }
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "tyche_marks")
    public void tycheMarksActOnMinedOres(GameTestHelper helper) {
        for (var type : List.of(MarkType.BLESSING_TYCHE, MarkType.CURSE_TYCHE)) {
            var scene = Scene.of(helper, null); var player = scene.player;
            give(scene, type);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
            helper.setBlock(NEAR, Blocks.COAL_ORE);
            check(player.gameMode.destroyBlock(helper.absolutePos(NEAR)), "The ore was not mined");
            boolean blessed = type == MarkType.BLESSING_TYCHE;
            check(player.totalExperience == (blessed ? 2 : 0), type + " gave " + player.totalExperience + " experience");
            check(player.getMainHandItem().getDamageValue() == (blessed ? 1 : 2), type + " wore the tool by " + player.getMainHandItem().getDamageValue());
            scene.leave();
        }
        helper.killAllEntitiesOfClass(ItemEntity.class); helper.killAllEntitiesOfClass(ExperienceOrb.class);
        helper.succeed();
    }
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "event")
    public void consecrationStartsALocalEvent(GameTestHelper helper) {
        var server = helper.getLevel().getServer(); var service = ReligionSessions.consequences(server);
        long now = server.overworld().getGameTime();
        var key = new DivineEvent.Key(DivineEvent.Type.ASCENDANCY, Divinity.TET, null);
        var earlier = restored.events().stream().filter(e -> e.key().equals(key)).findFirst();
        if (earlier.isPresent()) {
            // The clock of this server begins at zero again, so only the rest of the duration tells an old event from a new one.
            long left = earlier.get().end() - restored.gameTime();
            check(left > 0 && left < DivineEvent.Type.ASCENDANCY.duration, "The restored event started again");
            check(service.events(now).contains(earlier.get()) == (now < earlier.get().end()), "The restored event does not end at its time");
            LoggerFactory.getLogger("NDO GameTest").info("Verified restored event, with {} ticks left at the start and {} now", left, earlier.get().end() - now);
            helper.succeed(); return;
        }
        var scene = Scene.of(helper, Divinity.TET); var player = scene.player; var religion = ReligionSessions.state(server);
        for (int i = 0; i < 10; i++) religion.pray(player.getUUID(), i * 1200L);
        var village = new Village("minecraft:overworld", UUID.randomUUID().getMostSignificantBits());
        var villager = helper.spawnWithNoFreeWill(EntityType.VILLAGER, NEAR);
        check(religion.consecrate(village, player.getUUID()), "Consecration failed");
        DivineRites.village(player, helper.getLevel(), helper.absolutePos(ALTAR), village, null);
        check(service.reputation(player.getUUID(), village, now) == 30, "Consecration did not raise the reputation");
        check(villager.getPlayerReputation(player) == 5, "The witness did not remember the player");
        var event = service.events(now).stream().filter(e -> e.key().equals(key)).findFirst().orElseThrow();
        helper.runAfterDelay(3, () -> {
            check(DivineEvents.bar(event.id()) != null && DivineEvents.bar(event.id()).getPlayers().contains(player), "The event did not reach the player");
            check(scene.has(MarkType.BLESSING_TET), "The event did not bless the faithful");
            check(player.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER) == 0.75, "The blessing has no effect");
            villager.discard(); scene.leave(); helper.succeed();
        });
    }
    /** The second run of the same test world proves that marks, relations and reputation survive a real restart. */
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "restart")
    public void consequencesSurviveARestart(GameTestHelper helper) throws Exception {
        var server = helper.getLevel().getServer(); var service = ReligionSessions.consequences(server);
        long now = server.overworld().getGameTime();
        var marker = UUID.fromString("6d3517c0-05a4-4c87-981d-87437aaab002");
        var village = new Village("minecraft:overworld", 7);
        var site = new DivineEvent.Site("minecraft:overworld", 0, 0, 0);
        var log = LoggerFactory.getLogger("NDO GameTest");
        if (service.reputation(marker, village, now) == 0) {
            service.affiliated(marker, devotee(Divinity.ERIS), Divinity.AETHON, site, now);
            service.offered(marker, village, Divinity.PTAH, Divinity.PTAH, Divinity.PTAH, site, now);
            check(service.has(marker, MarkType.CURSE_ERIS, now), "Missing curse");
            log.info("Created consequence marker");
        } else {
            var curse = restored.marks().getOrDefault(marker, Map.of()).get(Divinity.ERIS);
            check(curse != null && curse.type() == MarkType.CURSE_ERIS && curse.until() - restored.gameTime() < 6000, "Missing curse after the restart");
            check(service.has(marker, MarkType.CURSE_ERIS, now) == (now < curse.until()), "The restored curse does not end at its time");
            log.info("Verified restored consequences, with {} ticks left at the start and {} now", curse.until() - restored.gameTime(), curse.until() - now);
        }
        check(service.relation(Divinity.ERIS, Divinity.AETHON, now) == -2, "Missing relation");
        check(service.reputation(marker, village, now) == 5, "Missing reputation");
        server.saveEverything(true, true, true);
        check(!service.dirty(), "The save did not clear the dirty state");
        var saved = new ReligionStore(server.getWorldPath(LevelResource.ROOT).resolve("data/nihil-religion.dat")).load().consequences();
        check(saved.marks().getOrDefault(marker, Map.of()).containsKey(Divinity.ERIS) == service.has(marker, MarkType.CURSE_ERIS, now), "The curse was not saved");
        helper.succeed();
    }
}
