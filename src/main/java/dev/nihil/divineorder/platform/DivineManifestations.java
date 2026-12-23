package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.application.DivineInfluenceService;
import dev.nihil.divineorder.domain.DivineOpportunity;
import dev.nihil.divineorder.domain.DivineOpportunity.*;
import dev.nihil.divineorder.domain.Divinity;
import dev.nihil.divineorder.domain.ManifestationType;
import dev.nihil.divineorder.domain.ManifestationType.Category;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import static dev.nihil.divineorder.platform.WorldProtection.Operation.*;

/** Bounded, server-thread world adapter. Each plan is used only in its originating callback. */
public final class DivineManifestations {
    private DivineManifestations() {}
    private record Plan(Candidate candidate, BlockState block, ItemStack tool) {}
    private record FishingPermit(UUID hook, String dimension, long expires) {}
    private record Reveal(BlockPos pos, String dimension, long expires) {}
    private record Expiry(long tick, UUID player, boolean fishing) {}
    private static final Map<UUID, FishingPermit> fishing = new HashMap<>();
    private static final Map<UUID, Reveal> reveals = new HashMap<>();
    private static final NavigableSet<Expiry> expiry = new TreeSet<>(Comparator.comparingLong(Expiry::tick)
        .thenComparing(Expiry::player).thenComparing(Expiry::fishing));
    private static boolean fishingHookObserved;
    private static long budgetTick = -1;
    private static int reads, queries;
    private static final List<BlockPos> LOCAL = offsets(4);
    private static final List<BlockPos> ORE = oreOffsets();

    // Called at initialization, before gameplay, to keep maximin work off the tick path.
    public static void prepare() { if (ORE.size() != 255 || LOCAL.isEmpty()) throw new IllegalStateException("Invalid offset table"); }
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
    private static boolean budget(long tick) {
        if (tick < 0 || tick < budgetTick) return false;
        if (tick != budgetTick) { budgetTick = tick; reads = 0; queries = 0; }
        return true;
    }
    private static final class Reads {
        int remaining;
        Reads(int max) { remaining = max; }
        BlockState get(ServerLevel world, BlockPos pos) {
            if (remaining <= 0 || reads >= 512) throw new BudgetExceeded();
            remaining--; reads++;
            return world.getBlockState(pos);
        }
    }
    private static final class BudgetExceeded extends RuntimeException {}
    private static boolean loaded(ServerLevel world, BlockPos pos) {
        return world.isInWorldBounds(pos) && world.hasChunkAt(pos);
    }
    private static boolean neighborsLoaded(ServerLevel world, BlockPos pos) {
        return loaded(world, pos.offset(-1, 0, -1)) && loaded(world, pos.offset(1, 0, -1)) &&
            loaded(world, pos.offset(-1, 0, 1)) && loaded(world, pos.offset(1, 0, 1));
    }
    private static long distance(BlockPos a, BlockPos b) { return (long) a.distSqr(b); }
    private static boolean compostable(ItemStack s) {
        return !s.isEmpty() && ComposterBlock.COMPOSTABLES.containsKey(s.getItem());
    }
    private static boolean hotbarCompost(ServerPlayer p) {
        for (int i = 0; i < 9; i++) if (compostable(p.getInventory().getItem(i))) return true;
        return false;
    }
    private static ItemStack repairTool(ServerPlayer p, Hand hand) {
        if (hand == Hand.UNKNOWN) return ItemStack.EMPTY;
        var stack = p.getItemInHand(hand == Hand.MAIN ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (!stack.is(Items.IRON_PICKAXE) || !stack.isDamaged() || stack.isEnchanted() || stack.getCount() != 1)
            return ItemStack.EMPTY;
        var normalized = stack.copy(); normalized.setDamageValue(0);
        if (!ItemStack.isSameItemSameComponents(normalized, new ItemStack(Items.IRON_PICKAXE))) return ItemStack.EMPTY;
        return stack;
    }
    private static boolean ore(BlockState s) {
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
    private static BlockState successor(ManifestationType type, ServerLevel world, BlockPos pos, BlockState s, Reads budget) {
        return switch (type) {
            case ELOAH_CROP_GROWTH -> {
                if (!crop(s) || !(s.getBlock() instanceof CropBlock c) || c.getAge(s) >= c.getMaxAge() ||
                    !neighborsLoaded(world, pos) || world.getMaxLocalRawBrightness(pos) < 9) yield null;
                var next = c.getStateForAge(c.getAge(s) + 1);
                yield next.canSurvive(world, pos) ? next : null;
            }
            case PTAH_ASSISTED_COMPOST -> s.is(Blocks.COMPOSTER) && s.getValue(ComposterBlock.LEVEL) < 7
                ? s.setValue(ComposterBlock.LEVEL, s.getValue(ComposterBlock.LEVEL) + 1) : null;
            case TET_COPPER_TRANSITION -> s.getBlock() instanceof WeatheringCopper c ? c.getNext(s).orElse(null) : null;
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
    private static boolean eligibleMob(ManifestationType type, Mob m, ServerPlayer p) {
        if (!m.isAlive() || m.isInvulnerable() || m instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon ||
            m instanceof TamableAnimal t && t.isTame() && !p.getUUID().equals(t.getOwnerUUID())) return false;
        return switch (type) {
            case ELOAH_ANIMAL_RESTORATION -> m instanceof Animal && m.getHealth() < m.getMaxHealth();
            case TET_LAST_BREATH -> Set.of(EntityType.COW, EntityType.SHEEP, EntityType.PIG, EntityType.CHICKEN,
                EntityType.ZOMBIE, EntityType.HUSK, EntityType.SKELETON, EntityType.SPIDER, EntityType.CREEPER).contains(m.getType()) &&
                m.isEyeInFluid(FluidTags.WATER) && m.getAirSupply() > 0 && m.getAirSupply() <= m.getMaxAirSupply()/2;
            case ERIS_HOSTILE_WEAKNESS -> (m.getType() == EntityType.ZOMBIE || m.getType() == EntityType.HUSK) &&
                m.getTarget() == p && !m.hasEffect(MobEffects.WEAKNESS) && !m.hasEffect(MobEffects.DAMAGE_BOOST) &&
                m.canBeAffected(new MobEffectInstance(MobEffects.WEAKNESS, 60));
            case AETHON_FIRE_RELEASE -> m.isOnFire() && !m.fireImmune() && !m.isInLava() &&
                !m.getInBlockState().is(BlockTags.FIRE);
            default -> false;
        };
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
            if (!loaded(world, pos) || !InfluenceProtection.allowed(player, world, pos, ore ? REVEAL : BLOCK, true)) continue;
            var state = budget.get(world, pos);
            if (ore ? ore(state) : successor(type, world, pos, state, budget) != null) {
                if (best == null || distance(origin, pos) < distance(origin, best) ||
                    distance(origin, pos) == distance(origin, best) && lex(pos, best) < 0) {
                    best = pos; expected = state;
                }
                if (!ore) break;
            }
        }
        if (best == null) return null;
        return new Plan(new Candidate(type, new BlockTarget(best.getX(), best.getY(), best.getZ()), distance(origin, best)), expected, null);
    }
    private static List<Plan> entityPlans(ServerPlayer player, ServerLevel world, BlockPos origin, PrayerContext prayer) {
        var type = entityType(prayer.divinity());
        var result = new ArrayList<Plan>();
        if (type == ManifestationType.PTAH_TOOL_REPAIR) {
            var tool = repairTool(player, prayer.hand());
            if (!tool.isEmpty() && InfluenceProtection.allowed(player, world, player.blockPosition(), INVENTORY, false))
                result.add(new Plan(new Candidate(type, new EntityTarget(player.getUUID()), 0), null, tool.copy()));
            return result;
        }
        if (type == ManifestationType.TYCHE_FISHING_LUCK) {
            var hook = player.fishing;
            if (fishingHookObserved && hook != null && hook.isAlive() && hook.level() == world &&
                hook.getPlayerOwner() == player && !fishing.containsKey(player.getUUID()) &&
                InfluenceProtection.allowed(player, world, player.blockPosition(), ENTITY, false))
                result.add(new Plan(new Candidate(type, new EntityTarget(hook.getUUID()), 0), null, null));
            return result;
        }
        if (queries >= 4) throw new BudgetExceeded();
        queries++;
        var mobs = new ArrayList<Mob>();
        var center = Vec3.atCenterOf(origin);
        world.getEntities(EntityTypeTest.forClass(Mob.class), new AABB(origin).inflate(6),
            m -> m.distanceToSqr(center) <= 36 && eligibleMob(type, m, player), mobs, 33);
        if (mobs.size() > 32) throw new BudgetExceeded();
        for (var mob : mobs) if (InfluenceProtection.allowed(player, world, mob.blockPosition(), ENTITY, true))
            result.add(new Plan(new Candidate(type, new EntityTarget(mob.getUUID()), distance(origin, mob.blockPosition())), null, null));
        return result;
    }
