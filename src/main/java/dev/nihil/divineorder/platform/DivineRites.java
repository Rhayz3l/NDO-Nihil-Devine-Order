package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.*;
import dev.nihil.divineorder.domain.DivineOpportunity.*;
import dev.nihil.divineorder.domain.FaithConsequences.*;
import dev.nihil.divineorder.domain.Religion.Village;
import dev.nihil.divineorder.domain.Reputation.Regard;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import java.util.ArrayList;
import java.util.List;
import static dev.nihil.divineorder.platform.ReligionCommands.tell;

/** Connects the religious acts of 0.1.0 to their divine consequences. The act itself is decided by ReligionService. */
final class DivineRites {
    private DivineRites() {}
    static final int WITNESS_RADIUS = 16, WITNESSES = 32;

    private static DivineEvent.Site site(ServerLevel world, BlockPos pos) {
        return new DivineEvent.Site(world.dimension().location().toString(), pos.getX(), pos.getY(), pos.getZ());
    }
    private static long now(ServerPlayer p) { return p.server.overworld().getGameTime(); }

    static void affiliate(ServerPlayer p, Divinity next) {
        var religion = ReligionSessions.state(p.server);
        var before = religion.player(p.getUUID());
        religion.affiliate(p.getUUID(), next);
        // The gift of a patron does not outlast the bond, like the reservation and the fishing permit.
        if (before.affiliation() != next) OreReveal.hide(p);
        report(p, null, ReligionSessions.consequences(p.server).affiliated(p.getUUID(), before, next, site(p.serverLevel(), p.blockPosition()), now(p)));
    }
    /** Called once after a successful prayer. Nothing here can undo it. */
    static void prayed(ServerPlayer p, ServerLevel world, BlockPos altar, InteractionHand hand, long tick) {
        var state = ReligionSessions.state(p.server).player(p.getUUID());
        report(p, null, ReligionSessions.consequences(p.server).prayed(p.getUUID(), state, site(world, altar), tick));
        var influence = ReligionSessions.influence(p.server);
        if (!influence.acceptsTick(tick)) return;
        var prayer = new PrayerContext(p.getUUID(), state.affiliation(), InfluenceProtection.area(world, altar),
            hand == InteractionHand.MAIN_HAND ? Hand.MAIN : Hand.OFF, tick);
        influence.open(prayer, state).ifPresent(o -> DivineManifestations.answer(p, world, altar, o));
    }
    static void manifested(ServerPlayer p, ManifestationType type, long tick) {
        var state = ReligionSessions.state(p.server).player(p.getUUID());
        if (state.affiliation() != type.divinity()) return;
        report(p, null, ReligionSessions.consequences(p.server).manifested(p.getUUID(), state, site(p.serverLevel(), p.blockPosition()), tick));
    }
    static void attuned(ServerPlayer p, ServerLevel world, BlockPos altar) {
        var state = ReligionSessions.state(p.server).player(p.getUUID());
        report(p, null, ReligionSessions.consequences(p.server).attuned(p.getUUID(), state, site(world, altar), now(p)));
    }
    /** Called after a successful consecration, with no previous patron, or after a successful offering. */
    static void village(ServerPlayer p, ServerLevel world, BlockPos bell, Village village, Divinity before) {
        var religion = ReligionSessions.state(p.server);
        var service = ReligionSessions.consequences(p.server);
        var giver = religion.player(p.getUUID()).affiliation();
        var after = religion.village(village).orElseThrow().divinity();
        long tick = now(p);
        report(p, village, before == null ? service.consecrated(p.getUUID(), village, giver, site(world, bell), tick)
            : service.offered(p.getUUID(), village, giver, before, after, site(world, bell), tick));
        spreadWord(p, world, bell, Regard.of(service.reputation(p.getUUID(), village, tick)));
    }
    /**
     * Villagers who witness the offering talk about it. This uses the vanilla gossip that sets trade prices: it is
     * additive, capped and decays by itself. Negative gossip stops far from the level that makes golems hostile.
     * It is saved with the villager, so it needs an open area like every other lasting change.
     */
    private static void spreadWord(ServerPlayer p, ServerLevel world, BlockPos bell, Regard regard) {
        if (regard == Regard.STRANGER) return;
        var witnesses = new ArrayList<Villager>();
        world.getEntities(EntityTypeTest.forClass(Villager.class), new AABB(bell).inflate(WITNESS_RADIUS), Villager::isAlive, witnesses, WITNESSES + 1);
        if (witnesses.size() > WITNESSES) return;
        for (var villager : witnesses) {
            if (!InfluenceProtection.allowed(p, world, villager, WorldProtection.Operation.ENTITY, true)) continue;
            if (regard == Regard.SHUNNED) {
                if (villager.getPlayerReputation(p) > -25) villager.getGossips().add(p.getUUID(), GossipType.MINOR_NEGATIVE, 10);
            } else villager.getGossips().add(p.getUUID(), GossipType.MINOR_POSITIVE, regard == Regard.REVERED ? 10 : 5);
        }
    }
    static void report(ServerPlayer p, Village village, List<Consequence> consequences) {
        long tick = now(p);
        for (var consequence : consequences) {
            switch (consequence) {
                case Bless c -> tell(p, "message.nihil.blessed", ReligionText.name(c.divinity()), ReligionText.effect(MarkType.of(MarkType.Kind.BLESSING, c.divinity())));
                case Curse c -> tell(p, "message.nihil.cursed", ReligionText.name(c.divinity()), ReligionText.effect(MarkType.of(MarkType.Kind.CURSE, c.divinity())));
                case Withdraw c -> tell(p, "message.nihil.withdrawn", ReligionText.name(c.divinity()));
                case Absolve c -> tell(p, "message.nihil.absolved", ReligionText.name(c.divinity()));
                case Ease c -> tell(p, "message.nihil.eased", ReligionText.name(c.divinity()));
                case Esteem c -> {
                    int value = ReligionSessions.consequences(p.server).reputation(p.getUUID(), village, tick);
                    tell(p, "message.nihil.reputation", value, ReligionText.regard(Regard.of(value)));
                }
                // The event announces itself to everyone nearby at its first pulse.
                case Proclaim c -> {}
                case Relate c -> {}
            }
        }
    }
}
