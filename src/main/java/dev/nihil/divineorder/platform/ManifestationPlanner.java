package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.DivineOpportunity.*;
import dev.nihil.divineorder.domain.Divinity;
import dev.nihil.divineorder.domain.ManifestationType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import static dev.nihil.divineorder.platform.WorldProtection.Operation.*;

/** Bounded, read-only search for candidates around an altar. Runs on the server thread and never loads chunks. */
final class ManifestationPlanner {
    private ManifestationPlanner() {}
    /** Immutable expectation, checked again right before the effect. */
    record Plan(Candidate candidate, BlockPos origin, BlockState block, ItemStack tool) {}
    static final int READS_PER_TICK = 512, QUERIES_PER_TICK = 4, QUERY_RESULTS = 32;
    private static final Set<EntityType<?>> RESTORABLE = Set.of(EntityType.COW, EntityType.MOOSHROOM, EntityType.SHEEP, EntityType.PIG,
        EntityType.CHICKEN, EntityType.RABBIT, EntityType.HORSE, EntityType.DONKEY, EntityType.MULE, EntityType.LLAMA, EntityType.GOAT,
        EntityType.CAMEL, EntityType.CAT, EntityType.OCELOT, EntityType.WOLF, EntityType.FOX, EntityType.PARROT, EntityType.PANDA,
        EntityType.TURTLE, EntityType.BEE, EntityType.FROG, EntityType.AXOLOTL, EntityType.ARMADILLO, EntityType.SNIFFER, EntityType.STRIDER);
    /** Land mobs that drown. Undead mobs breathe under water, so more air would not change anything for them. */
    private static final Set<EntityType<?>> BREATHING = Set.of(EntityType.COW, EntityType.MOOSHROOM, EntityType.SHEEP, EntityType.PIG,
        EntityType.CHICKEN, EntityType.RABBIT, EntityType.HORSE, EntityType.DONKEY, EntityType.MULE, EntityType.LLAMA, EntityType.GOAT,
        EntityType.CAMEL, EntityType.CAT, EntityType.WOLF, EntityType.FOX, EntityType.VILLAGER, EntityType.SPIDER, EntityType.CREEPER);
    private static final Set<EntityType<?>> BURNING = Set.of(EntityType.COW, EntityType.MOOSHROOM, EntityType.SHEEP, EntityType.PIG,
        EntityType.CHICKEN, EntityType.RABBIT, EntityType.HORSE, EntityType.DONKEY, EntityType.MULE, EntityType.LLAMA, EntityType.GOAT,
        EntityType.CAMEL, EntityType.CAT, EntityType.WOLF, EntityType.FOX, EntityType.VILLAGER, EntityType.ZOMBIE, EntityType.HUSK,
        EntityType.SKELETON, EntityType.SPIDER, EntityType.CREEPER);
    private static long budgetTick = -1;
    private static int reads, queries;
    private static final List<BlockPos> LOCAL = offsets(4);
    private static final List<BlockPos> ORE = oreOffsets();

    /** Called at initialization, so that the maximin table is never computed during a tick. */
    static void prepare() { if (ORE.size() != 255 || LOCAL.isEmpty()) throw new IllegalStateException("Invalid offset table"); }
    private static List<BlockPos> offsets(int radius) {
        var list = new ArrayList<BlockPos>();
        for (int x = -radius; x <= radius; x++) for (int y = -radius; y <= radius; y++) for (int z = -radius; z <= radius; z++)
            if (x*x + y*y + z*z <= radius*radius) list.add(new BlockPos(x,y,z));
        list.sort(Comparator.comparingInt((BlockPos p) -> p.getX()*p.getX()+p.getY()*p.getY()+p.getZ()*p.getZ())
            .thenComparingInt(BlockPos::getX).thenComparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ));
        return List.copyOf(list);
    }
    private static List<BlockPos> oreOffsets() {
        var all = new ArrayList<>(offsets(5)); all.remove(BlockPos.ZERO);
        int[] minimum = new int[all.size()]; Arrays.fill(minimum, Integer.MAX_VALUE);
        var chosen = new ArrayList<BlockPos>();
        int next = 0;
        while (chosen.size() < 255) {
            BlockPos p = all.get(next); chosen.add(p); minimum[next] = -1;
            for (int i = 0; i < all.size(); i++) if (minimum[i] >= 0)
                minimum[i] = Math.min(minimum[i], (int) all.get(i).distSqr(p));
            next = -1;
            for (int i = 0; i < all.size(); i++) {
                if (minimum[i] < 0) continue;
                if (next < 0 || minimum[i] > minimum[next] ||
                    minimum[i] == minimum[next] && lex(all.get(i), all.get(next)) < 0) next = i;
            }
        }
        return List.copyOf(chosen);
    }
    private static int lex(BlockPos a, BlockPos b) {
        int c = Integer.compare(a.getX(), b.getX());
        if (c == 0) c = Integer.compare(a.getY(), b.getY());
        return c == 0 ? Integer.compare(a.getZ(), b.getZ()) : c;
    }
    static List<BlockPos> oreTable() { return ORE; }
    static void reset() { budgetTick = -1; reads = 0; queries = 0; }
    private static void begin(long tick) {
        if (tick != budgetTick) { budgetTick = tick; reads = 0; queries = 0; }
    }
    /** Explicit block reads, limited per search and shared by all searches of the same tick. */
    static final class Reads {
        int remaining;
        Reads(int max) { remaining = max; }
        /** Reserves the reads of an effect before it starts, so that a check can never fail halfway. */
        static Reads reserve(int count, long tick) {
            begin(tick);
            if (reads + count > READS_PER_TICK) throw new BudgetExceeded();
            return new Reads(count);
        }
        BlockState get(ServerLevel world, BlockPos pos) {
            if (remaining <= 0 || reads >= READS_PER_TICK) throw new BudgetExceeded();
            remaining--; reads++;
            return world.getBlockState(pos);
        }
    }
    static final class BudgetExceeded extends RuntimeException {
        BudgetExceeded() { super("Influence budget exceeded", null, false, false); }
    }
    static boolean loaded(ServerLevel world, BlockPos pos) {
        return world.isInWorldBounds(pos) && world.hasChunkAt(pos);
    }
    /** A block update may read the neighbours, which must not load their chunks. */
    static boolean neighborsLoaded(ServerLevel world, BlockPos pos) {
        return loaded(world, pos.offset(-1, 0, -1)) && loaded(world, pos.offset(1, 0, -1)) &&
            loaded(world, pos.offset(-1, 0, 1)) && loaded(world, pos.offset(1, 0, 1));
    }
    private static long distance(BlockPos a, BlockPos b) { return (long) a.distSqr(b); }
    static boolean compostable(ItemStack s) {
        return !s.isEmpty() && ComposterBlock.COMPOSTABLES.containsKey(s.getItem());
    }
    private static boolean hotbarCompost(ServerPlayer p) {
        for (int i = 0; i < 9; i++) if (compostable(p.getInventory().getItem(i))) return true;
        return false;
    }
    static ItemStack repairTool(ServerPlayer p, Hand hand) {
        if (hand == Hand.UNKNOWN) return ItemStack.EMPTY;
        var stack = p.getItemInHand(hand == Hand.MAIN ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (!stack.is(Items.IRON_PICKAXE) || !stack.isDamaged() || stack.isEnchanted() || stack.getCount() != 1)
            return ItemStack.EMPTY;
        var normalized = stack.copy(); normalized.setDamageValue(0);
        if (!ItemStack.isSameItemSameComponents(normalized, new ItemStack(Items.IRON_PICKAXE))) return ItemStack.EMPTY;
        return stack;
    }
    static boolean ore(BlockState s) {
        return s.is(Blocks.COAL_ORE) || s.is(Blocks.DEEPSLATE_COAL_ORE) ||
            s.is(Blocks.IRON_ORE) || s.is(Blocks.DEEPSLATE_IRON_ORE) ||
            s.is(Blocks.COPPER_ORE) || s.is(Blocks.DEEPSLATE_COPPER_ORE) ||
            s.is(Blocks.GOLD_ORE) || s.is(Blocks.DEEPSLATE_GOLD_ORE) ||
            s.is(Blocks.REDSTONE_ORE) || s.is(Blocks.DEEPSLATE_REDSTONE_ORE) ||
            s.is(Blocks.LAPIS_ORE) || s.is(Blocks.DEEPSLATE_LAPIS_ORE) ||
            s.is(Blocks.DIAMOND_ORE) || s.is(Blocks.DEEPSLATE_DIAMOND_ORE) ||
            s.is(Blocks.EMERALD_ORE) || s.is(Blocks.DEEPSLATE_EMERALD_ORE) ||
            s.is(Blocks.NETHER_QUARTZ_ORE) || s.is(Blocks.NETHER_GOLD_ORE) || s.is(Blocks.ANCIENT_DEBRIS);
    }
    private static boolean crop(BlockState s) {
        return s.is(Blocks.WHEAT) || s.is(Blocks.CARROTS) || s.is(Blocks.POTATOES) || s.is(Blocks.BEETROOTS);
    }
    /** Returns the proposed successor only when all preconditions hold. */
    static BlockState successor(ManifestationType type, ServerLevel world, BlockPos pos, BlockState s, Reads budget) {
        return switch (type) {
            case ELOAH_CROP_GROWTH -> {
                if (!crop(s) || !(s.getBlock() instanceof CropBlock c) || c.getAge(s) >= c.getMaxAge() ||
                    world.getRawBrightness(pos, 0) < 9) yield null;
                var next = c.getStateForAge(c.getAge(s) + 1);
                yield next.canSurvive(world, pos) ? next : null;
            }
            case PTAH_ASSISTED_COMPOST -> s.is(Blocks.COMPOSTER) && s.getValue(ComposterBlock.LEVEL) < 7
                ? s.setValue(ComposterBlock.LEVEL, s.getValue(ComposterBlock.LEVEL) + 1) : null;
            case TET_COPPER_TRANSITION -> {
                // A door ages from its lower half, and the upper half follows it.
                if (!(s.getBlock() instanceof WeatheringCopper c) || s.hasProperty(DoorBlock.HALF) && s.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER ||
                    !BuiltInRegistries.BLOCK.getKey(s.getBlock()).getNamespace().equals("minecraft")) yield null;
                yield c.getNext(s).orElse(null);
            }
            case ERIS_WEB_CLEARING -> s.is(Blocks.COBWEB) ? Blocks.AIR.defaultBlockState() : null;
            case AETHON_CRYSTAL_TRANSITION -> {
                if (!s.is(Blocks.SMALL_AMETHYST_BUD) || s.getValue(AmethystClusterBlock.WATERLOGGED)) yield null;
                var facing = s.getValue(AmethystClusterBlock.FACING);
                var support = pos.relative(facing.getOpposite());
                if (!loaded(world, support) || !budget.get(world, support).is(Blocks.BUDDING_AMETHYST)) yield null;
                yield Blocks.MEDIUM_AMETHYST_BUD.defaultBlockState().setValue(AmethystClusterBlock.FACING, facing)
                    .setValue(AmethystClusterBlock.WATERLOGGED, false);
            }
            default -> null;
        };
    }
    /** A door ages as a whole, so the right over its upper half is needed too. Every other target is a single block. */
    static boolean restAllowed(ServerPlayer player, ServerLevel world, BlockPos pos, BlockState s) {
        return !s.hasProperty(DoorBlock.HALF) || InfluenceProtection.allowed(player, world, pos.above(), BLOCK, true);
    }
    /** Showing an ore tells the player what a block is and where it is. */
    static boolean mayReveal(ServerPlayer player, ServerLevel world, BlockPos pos) {
        return InfluenceProtection.allowed(player, world, pos, READ, true) && InfluenceProtection.allowed(player, world, pos, REVEAL, true);
    }
    private static ManifestationType blockType(Divinity d) {
        return switch (d) {
            case ELOAH -> ManifestationType.ELOAH_CROP_GROWTH;
            case PTAH -> ManifestationType.PTAH_ASSISTED_COMPOST;
            case TET -> ManifestationType.TET_COPPER_TRANSITION;
            case TYCHE -> ManifestationType.TYCHE_ORE_OPPORTUNITY;
            case ERIS -> ManifestationType.ERIS_WEB_CLEARING;
            case AETHON -> ManifestationType.AETHON_CRYSTAL_TRANSITION;
        };
    }
    private static ManifestationType entityType(Divinity d) {
        return switch (d) {
            case ELOAH -> ManifestationType.ELOAH_ANIMAL_RESTORATION;
            case PTAH -> ManifestationType.PTAH_TOOL_REPAIR;
            case TET -> ManifestationType.TET_LAST_BREATH;
            case TYCHE -> ManifestationType.TYCHE_FISHING_LUCK;
            case ERIS -> ManifestationType.ERIS_HOSTILE_WEAKNESS;
            case AETHON -> ManifestationType.AETHON_FIRE_RELEASE;
        };
    }
    /** Animals owned or led by somebody else are never touched. */
    private static boolean belongsToOther(Mob m, ServerPlayer p) {
        return m instanceof OwnableEntity owned && owned.getOwnerUUID() != null && !owned.getOwnerUUID().equals(p.getUUID()) ||
            m.getLeashHolder() instanceof Player holder && holder != p;
    }
    private static boolean touchesFireOrLava(ServerLevel world, Mob m, Reads budget) {
        for (var pos : BlockPos.betweenClosed(BlockPos.containing(m.getBoundingBox().getMinPosition()), BlockPos.containing(m.getBoundingBox().getMaxPosition()))) {
            if (!loaded(world, pos)) return true;
            var state = budget.get(world, pos);
            if (state.is(BlockTags.FIRE) || state.getFluidState().is(FluidTags.LAVA)) return true;
        }
        return false;
    }
    static boolean eligibleMob(ManifestationType type, Mob m, ServerPlayer p) {
        if (!m.isAlive() || m.isInvulnerable() || belongsToOther(m, p)) return false;
        return switch (type) {
            case ELOAH_ANIMAL_RESTORATION -> RESTORABLE.contains(m.getType()) && m.getHealth() < m.getMaxHealth();
            case TET_LAST_BREATH -> BREATHING.contains(m.getType()) && !m.canBreatheUnderwater() && m.isEyeInFluid(FluidTags.WATER) &&
                m.getAirSupply() > 0 && m.getAirSupply() <= m.getMaxAirSupply() / 2;
            case ERIS_HOSTILE_WEAKNESS -> (m.getType() == EntityType.ZOMBIE || m.getType() == EntityType.HUSK) &&
                m.getTarget() == p && !m.hasEffect(MobEffects.WEAKNESS) && !m.hasEffect(MobEffects.DAMAGE_BOOST) &&
                m.canBeAffected(new MobEffectInstance(MobEffects.WEAKNESS, 60));
            case AETHON_FIRE_RELEASE -> BURNING.contains(m.getType()) && m.isOnFire() && !m.fireImmune() && !m.isInLava();
            default -> false;
        };
    }
    /** Contact with a source would light the mob again at once, so such a mob is not a candidate. */
    static boolean released(ManifestationType type, ServerLevel world, Mob m, Reads budget) {
        return type != ManifestationType.AETHON_FIRE_RELEASE || !touchesFireOrLava(world, m, budget);
    }
    private static Plan blockPlan(ServerPlayer player, ServerLevel world, BlockPos origin, Divinity deity) {
        var type = blockType(deity);
        if (type == ManifestationType.PTAH_ASSISTED_COMPOST && !hotbarCompost(player)) return null;
        boolean ore = type == ManifestationType.TYCHE_ORE_OPPORTUNITY;
        var budget = new Reads(ore ? 256 : 64);
        BlockPos best = null; BlockState expected = null;
        for (var offset : ore ? ORE : LOCAL) {
            // Reserve the final verification and any support read for the chosen target.
            if (budget.remaining <= (type == ManifestationType.AETHON_CRYSTAL_TRANSITION ? 2 : 1)) break;
            var pos = origin.offset(offset);
            if (!loaded(world, pos) || !ore && !neighborsLoaded(world, pos) ||
                !(ore ? mayReveal(player, world, pos) : InfluenceProtection.allowed(player, world, pos, BLOCK, true))) continue;
            var state = budget.get(world, pos);
            if (ore ? ore(state) : successor(type, world, pos, state, budget) != null && restAllowed(player, world, pos, state)) {
                if (best == null || distance(origin, pos) < distance(origin, best) ||
                    distance(origin, pos) == distance(origin, best) && lex(pos, best) < 0) {
                    best = pos; expected = state;
                }
                if (!ore) break;
            }
        }
        if (best == null) return null;
        return new Plan(new Candidate(type, new BlockTarget(best.getX(), best.getY(), best.getZ()), distance(origin, best)), origin, expected, null);
    }
    private static List<Plan> entityPlans(ServerPlayer player, ServerLevel world, BlockPos origin, PrayerContext prayer) {
        var type = entityType(prayer.divinity());
        var result = new ArrayList<Plan>();
        if (type == ManifestationType.PTAH_TOOL_REPAIR) {
            var tool = repairTool(player, prayer.hand());
            if (!tool.isEmpty() && InfluenceProtection.allowed(player, world, player.blockPosition(), INVENTORY, false))
                result.add(new Plan(new Candidate(type, new EntityTarget(player.getUUID()), 0), origin, null, tool.copy()));
            return result;
        }
        if (type == ManifestationType.TYCHE_FISHING_LUCK) {
            var hook = player.fishing;
            if (FishingLuck.available(player, hook) &&
                InfluenceProtection.allowed(player, world, hook, ENTITY, false))
                result.add(new Plan(new Candidate(type, new EntityTarget(hook.getUUID()), 0), origin, null, null));
            return result;
        }
        if (queries >= QUERIES_PER_TICK) throw new BudgetExceeded();
        queries++;
        var mobs = new ArrayList<Mob>();
        var center = Vec3.atCenterOf(origin);
        world.getEntities(EntityTypeTest.forClass(Mob.class), new AABB(origin).inflate(6),
            m -> m.distanceToSqr(center) <= 36 && eligibleMob(type, m, player), mobs, QUERY_RESULTS + 1);
        // An overflow closes the search instead of choosing from an arbitrary subset.
        if (mobs.size() > QUERY_RESULTS) throw new BudgetExceeded();
        var budget = new Reads(64);
        for (var mob : mobs) if (InfluenceProtection.allowed(player, world, mob, ENTITY, true) && released(type, world, mob, budget))
            result.add(new Plan(new Candidate(type, new EntityTarget(mob.getUUID()), distance(origin, mob.blockPosition())), origin, null, null));
        return result;
    }
    /** Evaluates both categories. A failure of either search closes the prayer without an effect. */
    static List<Plan> plan(ServerPlayer player, ServerLevel world, BlockPos origin, PrayerContext prayer) {
        begin(prayer.tick());
        var plans = new ArrayList<Plan>();
        var block = blockPlan(player, world, origin, prayer.divinity());
        if (block != null) plans.add(block);
        plans.addAll(entityPlans(player, world, origin, prayer));
        return plans;
    }
}
