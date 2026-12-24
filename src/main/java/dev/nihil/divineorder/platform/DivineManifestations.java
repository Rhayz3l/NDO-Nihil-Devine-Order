package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.application.DivineInfluenceService;
import dev.nihil.divineorder.application.DivineInfluenceService.ClaimContext;
import dev.nihil.divineorder.application.DivineInfluenceService.Rejection;
import dev.nihil.divineorder.domain.DivineOpportunity;
import dev.nihil.divineorder.domain.DivineOpportunity.*;
import dev.nihil.divineorder.domain.ManifestationType;
import dev.nihil.divineorder.platform.ManifestationPlanner.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.*;
import static dev.nihil.divineorder.platform.ReligionCommands.tell;
import static dev.nihil.divineorder.platform.WorldProtection.Operation.*;

/**
 * Turns an opportunity into at most one real effect, on the server thread. Every effect checks its authorization,
 * chunk and target again right before acting and observes the world right after. Nothing is retried or replaced.
 */
public final class DivineManifestations {
    private DivineManifestations() {}
    private static final Logger LOGGER = LoggerFactory.getLogger("NDO");
    private enum Permit { FISHING, REVEAL, OFFERING }
    private record Expiry(long tick, UUID player, Permit permit) {}
    record Reservation(UUID opportunity, BlockPos pos, String dimension, long expires) {}
    private record Deferred(UUID player, UUID opportunity, Plan plan) {}
    /** Distinguishes a refusal before any change from a failure after a possible change. */
    private static final class Trace { boolean touched; }
    private static final Map<UUID, Reservation> reservations = new HashMap<>();
    private static final Deque<Deferred> deferred = new ArrayDeque<>();
    private static final NavigableSet<Expiry> expiries = new TreeSet<>(Comparator.comparingLong(Expiry::tick)
        .thenComparing(Expiry::player).thenComparing(Expiry::permit));

    static void clear() {
        reservations.clear(); deferred.clear(); expiries.clear();
        FishingLuck.reset(); OreReveal.reset(); ManifestationPlanner.reset();
    }
    /** Drops every volatile permission after a change of patron or world, or a logout. */
    static void invalidate(UUID player) {
        reservations.remove(player); FishingLuck.revoke(player);
        deferred.removeIf(d -> d.player().equals(player));
    }
    static Reservation reservation(UUID player) { return reservations.get(player); }
    private static String dimension(ServerLevel world) { return world.dimension().location().toString(); }

    /** Selects and, except for a compost offering, performs the answer to a prayer that already succeeded. */
    static void answer(ServerPlayer p, ServerLevel world, BlockPos altar, DivineOpportunity o) {
        var influence = ReligionSessions.influence(p.server);
        long tick = o.prayer().tick();
        List<Plan> plans = null;
        try { plans = ManifestationPlanner.plan(p, world, altar, o.prayer()); }
        catch (BudgetExceeded exceeded) { LOGGER.debug("NDO: influence budget exceeded at tick {}", tick); }
        catch (RuntimeException failure) { LOGGER.error("NDO: candidate search failed, no effect was applied", failure); }
        var result = influence.select(o.id(), plans == null ? null : plans.stream().map(Plan::candidate).toList(), tick).orElse(null);
        if (result == null) return;
        var selected = result.opportunity();
        if (selected.state() != State.SELECTED) {
            if (result.rejection() == Rejection.AREA_LIMIT) tell(p, "message.nihil.manifestation.area_limit");
            else if (selected.state() == State.NO_CANDIDATE)
                tell(p, InfluenceProtection.paused(p.server) || !InfluenceProtection.uncovered(BLOCK).isEmpty() ? "message.nihil.manifestation.unprotected"
                    : influence.areaEnabled(o.prayer().area()) ? "message.nihil.manifestation.none" : "message.nihil.manifestation.closed_area");
            else tell(p, "message.nihil.manifestation.failed");
            return;
        }
        var chosen = selected.selection().candidate();
        var plan = plans.stream().filter(c -> c.candidate().equals(chosen)).findFirst().orElseThrow();
        if (chosen.type() == ManifestationType.PTAH_ASSISTED_COMPOST) reserve(p, world, selected, plan);
        else execute(p, world, selected.id(), plan, tick);
    }
    private static void reserve(ServerPlayer p, ServerLevel world, DivineOpportunity o, Plan plan) {
        var pos = position(plan);
        reservations.put(p.getUUID(), new Reservation(o.id(), pos, dimension(world), o.expiresAt()));
        expiries.add(new Expiry(o.expiresAt(), p.getUUID(), Permit.OFFERING));
        tell(p, "message.nihil.manifestation.ptah_offering", pos.getX(), pos.getY(), pos.getZ());
    }
    private static BlockPos position(Plan plan) {
        var target = (BlockTarget) plan.candidate().target();
        return new BlockPos(target.x(), target.y(), target.z());
    }
    private static ClaimContext context(ServerPlayer p, ServerLevel world, Target target) {
        return new ClaimContext(p.getUUID(), ReligionSessions.state(p.server).player(p.getUUID()).affiliation(), dimension(world), target);
    }
    private static void execute(ServerPlayer p, ServerLevel world, UUID id, Plan plan, long tick) {
        var influence = ReligionSessions.influence(p.server);
        var claimed = influence.claim(id, context(p, world, plan.candidate().target()), tick).orElse(null);
        if (claimed == null) {
            // Only a spent attempt budget keeps the selection open. A held tool cannot be verified in a later tick.
            if (plan.tool() == null && influence.find(id, tick).isPresent() && deferred.size() < DivineInfluenceService.MAX_PENDING)
                deferred.addLast(new Deferred(p.getUUID(), id, plan));
            else influence.cancel(id);
            return;
        }
        if (influence.start(id, claimed.attemptId(), tick).isEmpty()) return;
        var trace = new Trace();
        Outcome outcome;
        try { outcome = perform(p, world, claimed.prayer(), plan, trace, tick); }
        catch (RuntimeException failure) { outcome = failed(plan.candidate().type(), trace, failure); }
        finish(p, id, claimed.attemptId(), plan.candidate().type(), outcome, tick);
    }
    private static Outcome failed(ManifestationType type, Trace trace, RuntimeException failure) {
        if (failure instanceof BudgetExceeded && !trace.touched) return Outcome.REJECTED;
        LOGGER.error("NDO: {} failed {}", type.id(), trace.touched ? "after a possible change, it will not be repeated" : "before any change", failure);
        return trace.touched ? Outcome.UNCERTAIN : Outcome.REJECTED;
    }
    private static void finish(ServerPlayer p, UUID id, UUID attempt, ManifestationType type, Outcome outcome, long tick) {
        var finished = ReligionSessions.influence(p.server).finish(id, attempt, outcome, tick).orElse(null);
        if (finished == null) return;
        if (outcome == Outcome.APPLIED) {
            // Tyche's coordinates were already sent privately with the reveal.
            if (type != ManifestationType.TYCHE_ORE_OPPORTUNITY) tell(p, "message.nihil.manifestation." + type.id().substring("nihil:".length()));
            DivineRites.manifested(p, type, tick);
        } else if (outcome == Outcome.REJECTED) tell(p, "message.nihil.manifestation.failed");
        else {
            LOGGER.warn("NDO: {} ended as {} for {} in {}. Attempt {} is kept for review", type.id(), outcome, p.getUUID(), finished.prayer().area(), attempt);
            tell(p, "message.nihil.manifestation.uncertain");
        }
    }
    private static Outcome perform(ServerPlayer p, ServerLevel world, PrayerContext prayer, Plan plan, Trace trace, long tick) {
        return switch (plan.candidate().type()) {
            case ELOAH_CROP_GROWTH, TET_COPPER_TRANSITION, ERIS_WEB_CLEARING, AETHON_CRYSTAL_TRANSITION -> transform(p, world, plan, trace, tick);
            case ELOAH_ANIMAL_RESTORATION, TET_LAST_BREATH, ERIS_HOSTILE_WEAKNESS, AETHON_FIRE_RELEASE -> assist(p, world, plan, trace, tick);
            case PTAH_TOOL_REPAIR -> repair(p, world, prayer.hand(), plan, trace);
            case TYCHE_ORE_OPPORTUNITY -> reveal(p, world, plan, trace, tick);
            case TYCHE_FISHING_LUCK -> favorCatch(p, world, plan, trace, tick);
            case PTAH_ASSISTED_COMPOST -> throw new IllegalStateException("Compost requires an offering");
        };
    }
    private static boolean reachable(ServerPlayer p, ServerLevel world, BlockPos pos) {
        return ManifestationPlanner.loaded(world, pos) && ManifestationPlanner.neighborsLoaded(world, pos) &&
            InfluenceProtection.allowed(p, world, pos, BLOCK, true);
    }
    /** One permanent step of one block. The change is never undone. */
    private static Outcome transform(ServerPlayer p, ServerLevel world, Plan plan, Trace trace, long tick) {
        var type = plan.candidate().type(); var pos = position(plan);
        if (!reachable(p, world, pos)) return Outcome.REJECTED;
        var reads = Reads.reserve(3, tick);
        var current = reads.get(world, pos);
        var next = current == plan.block() ? ManifestationPlanner.successor(type, world, pos, current, reads) : null;
        if (next == null || !ManifestationPlanner.restAllowed(p, world, pos, current)) return Outcome.REJECTED;
        trace.touched = true;
        boolean changed = type == ManifestationType.ERIS_WEB_CLEARING ? world.removeBlock(pos, false)
            : world.setBlock(pos, next, type == ManifestationType.ELOAH_CROP_GROWTH ? Block.UPDATE_CLIENTS : Block.UPDATE_ALL);
        var observed = reads.get(world, pos);
        // A powered copper bulb may update its own light right after ageing.
        if (observed == next || type == ManifestationType.TET_COPPER_TRANSITION && observed.is(next.getBlock())) {
            shine(world, Vec3.atCenterOf(pos)); return Outcome.APPLIED;
        }
        return !changed && observed == current ? Outcome.REJECTED : Outcome.UNCERTAIN;
    }
    /** One immediate effect on one mob. Health, air, fire and effects stay under vanilla rules afterwards. */
    private static Outcome assist(ServerPlayer p, ServerLevel world, Plan plan, Trace trace, long tick) {
        var type = plan.candidate().type();
        if (!(world.getEntity(((EntityTarget) plan.candidate().target()).id()) instanceof Mob m) ||
            m.distanceToSqr(Vec3.atCenterOf(plan.origin())) > 36 || !ManifestationPlanner.loaded(world, m.blockPosition()) ||
            !ManifestationPlanner.eligibleMob(type, m, p) || !InfluenceProtection.allowed(p, world, m, ENTITY, true) ||
            !ManifestationPlanner.released(type, world, m, Reads.reserve(64, tick))) return Outcome.REJECTED;
        trace.touched = true;
        boolean applied = switch (type) {
            case ELOAH_ANIMAL_RESTORATION -> { float before = m.getHealth(); m.heal(2); yield m.getHealth() > before; }
            case TET_LAST_BREATH -> {
                int air = Math.min(m.getMaxAirSupply(), m.getAirSupply() + 40);
                m.setAirSupply(air); yield m.getAirSupply() == air;
            }
            case ERIS_HOSTILE_WEAKNESS -> m.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 0), p) && m.hasEffect(MobEffects.WEAKNESS);
            case AETHON_FIRE_RELEASE -> { m.clearFire(); yield !m.isOnFire(); }
            default -> throw new IllegalStateException("Not an entity effect");
        };
        if (applied) shine(world, m.position().add(0, m.getBbHeight() / 2, 0));
        return applied ? Outcome.APPLIED : Outcome.REJECTED;
    }
    private static Outcome repair(ServerPlayer p, ServerLevel world, Hand hand, Plan plan, Trace trace) {
        var tool = ManifestationPlanner.repairTool(p, hand);
        if (tool.isEmpty() || !ItemStack.matches(tool, plan.tool()) ||
            !InfluenceProtection.allowed(p, world, p.blockPosition(), INVENTORY, false)) return Outcome.REJECTED;
        int damage = Math.max(0, tool.getDamageValue() - 2);
        trace.touched = true;
        tool.setDamageValue(damage);
        p.inventoryMenu.broadcastChanges();
        return tool.getDamageValue() == damage ? Outcome.APPLIED : Outcome.UNCERTAIN;
    }
    private static Outcome reveal(ServerPlayer p, ServerLevel world, Plan plan, Trace trace, long tick) {
        var pos = position(plan);
        if (!ManifestationPlanner.loaded(world, pos) || !ManifestationPlanner.mayReveal(p, world, pos)) return Outcome.REJECTED;
        var ore = Reads.reserve(1, tick).get(world, pos);
        if (ore != plan.block() || !ManifestationPlanner.ore(ore)) return Outcome.REJECTED;
        trace.touched = true;
        OreReveal.show(p, world, pos, ore, tick);
        expiries.add(new Expiry(Math.addExact(tick, OreReveal.DURATION), p.getUUID(), Permit.REVEAL));
        tell(p, "message.nihil.manifestation.tyche_ore_opportunity", ore.getBlock().getName(), pos.getX(), pos.getY(), pos.getZ());
        return Outcome.APPLIED;
    }
    private static Outcome favorCatch(ServerPlayer p, ServerLevel world, Plan plan, Trace trace, long tick) {
        FishingHook hook = p.fishing;
        if (hook == null || !hook.getUUID().equals(((EntityTarget) plan.candidate().target()).id()) || !FishingLuck.available(p, hook) ||
            !InfluenceProtection.allowed(p, world, hook, ENTITY, false)) return Outcome.REJECTED;
        trace.touched = true;
        FishingLuck.grant(p, hook, tick);
        expiries.add(new Expiry(Math.addExact(tick, FishingLuck.DURATION), p.getUUID(), Permit.FISHING));
        return Outcome.APPLIED;
    }
    private static void shine(ServerLevel world, Vec3 at) {
        world.sendParticles(ParticleTypes.HAPPY_VILLAGER, at.x, at.y, at.z, 8, 0.3, 0.3, 0.3, 0);
    }

    /**
     * The explicit offering to a reserved composter. PASS leaves the click to vanilla and means that nothing was
     * changed here. After any possible change the click is consumed, so vanilla cannot take a second item.
     */
    static InteractionResult offer(ServerPlayer p, ServerLevel world, InteractionHand hand, BlockPos pos) {
        var reservation = reservations.get(p.getUUID());
        if (reservation == null || p.isSpectator() || p.isSecondaryUseActive() || !reservation.pos().equals(pos) ||
            !reservation.dimension().equals(dimension(world)) || !ManifestationPlanner.compostable(p.getItemInHand(hand))) return InteractionResult.PASS;
        var influence = ReligionSessions.influence(p.server);
        long tick = p.server.overworld().getGameTime();
        var id = reservation.opportunity();
        if (!influence.acceptsTick(tick)) return InteractionResult.PASS;
        if (influence.find(id, tick).isEmpty()) { reservations.remove(p.getUUID()); return InteractionResult.PASS; }
        var claimed = influence.claim(id, context(p, world, new BlockTarget(pos.getX(), pos.getY(), pos.getZ())), tick).orElse(null);
        if (claimed == null) return InteractionResult.PASS;
        reservations.remove(p.getUUID());
        if (influence.start(id, claimed.attemptId(), tick).isEmpty()) return InteractionResult.PASS;
        var trace = new Trace();
        Outcome outcome;
        try { outcome = compost(p, world, hand, pos, trace, tick); }
        catch (RuntimeException failure) { outcome = failed(ManifestationType.PTAH_ASSISTED_COMPOST, trace, failure); }
        finish(p, id, claimed.attemptId(), ManifestationType.PTAH_ASSISTED_COMPOST, outcome, tick);
        return outcome == Outcome.REJECTED ? InteractionResult.PASS : InteractionResult.CONSUME;
    }
    private static Outcome compost(ServerPlayer p, ServerLevel world, InteractionHand hand, BlockPos pos, Trace trace, long tick) {
        if (!reachable(p, world, pos)) return Outcome.REJECTED;
        var reads = Reads.reserve(2, tick);
        var current = reads.get(world, pos);
        var next = ManifestationPlanner.successor(ManifestationType.PTAH_ASSISTED_COMPOST, world, pos, current, reads);
        if (next == null) return Outcome.REJECTED;
        var stack = p.getItemInHand(hand);
        var item = stack.getItem(); int count = stack.getCount();
        trace.touched = true;
        boolean changed = world.setBlock(pos, next, Block.UPDATE_ALL);
        var observed = reads.get(world, pos);
        if (observed != next) return !changed && observed == current ? Outcome.REJECTED : Outcome.UNCERTAIN;
        // Level 7 matures into level 8 through the vanilla scheduled tick.
        if (next.getValue(ComposterBlock.LEVEL) == 7) world.scheduleTick(pos, next.getBlock(), 20);
        stack.consume(1, p);
        if (stack.getCount() != (p.hasInfiniteMaterials() ? count : count - 1)) return Outcome.PARTIAL;
        p.awardStat(Stats.ITEM_USED.get(item));
        world.levelEvent(1500, pos, 1);
        world.gameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Context.of(p, next));
        return Outcome.APPLIED;
    }

    /** Bounded clean-up, deferred attempts and the reminder of a private reveal. */
    static void tick(MinecraftServer server, long tick) {
        for (int n = 0; n < DivineInfluenceService.EXPIRIES_PER_TICK && !expiries.isEmpty() && expiries.first().tick() <= tick; n++) {
            var expiry = expiries.pollFirst();
            switch (expiry.permit()) {
                case FISHING -> FishingLuck.expire(expiry.player(), tick);
                case REVEAL -> OreReveal.expire(server, expiry.player(), tick);
                case OFFERING -> {
                    var reservation = reservations.get(expiry.player());
                    if (reservation == null || tick < reservation.expires()) continue;
                    reservations.remove(expiry.player());
                    var p = server.getPlayerList().getPlayer(expiry.player());
                    if (p != null) tell(p, "message.nihil.manifestation.offering_expired");
                }
            }
        }
        for (int n = Math.min(deferred.size(), DivineInfluenceService.ATTEMPTS_PER_TICK); n > 0; n--) {
            var next = deferred.pollFirst();
            var o = ReligionSessions.influence(server).find(next.opportunity(), tick).orElse(null);
            if (o == null) continue;
            var p = server.getPlayerList().getPlayer(next.player());
            if (p == null || !dimension(p.serverLevel()).equals(o.prayer().area().dimension())) ReligionSessions.influence(server).cancel(o.id());
            else execute(p, p.serverLevel(), o.id(), next.plan(), tick);
        }
    }
}
