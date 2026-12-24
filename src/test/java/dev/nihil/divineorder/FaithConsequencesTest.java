package dev.nihil.divineorder;

import dev.nihil.divineorder.domain.*;
import dev.nihil.divineorder.domain.DivineRelations.*;
import dev.nihil.divineorder.domain.FaithConsequences.*;
import dev.nihil.divineorder.domain.Religion.Player;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class FaithConsequencesTest {
    private static Player player(int faith, Divinity god, Map<Divinity, Integer> affinity) { return new Player(faith, god, affinity, -1); }
    private final Player initiate = player(10, Divinity.ELOAH, Map.of(Divinity.ELOAH, 2));
    private final Player devotee = player(100, Divinity.ELOAH, Map.of(Divinity.ELOAH, 20));
    private final Player exemplar = player(300, Divinity.ELOAH, Map.of(Divinity.ELOAH, 60));

    @Test void catalogsAreCompleteAndStable() {
        var ids = new HashSet<String>();
        for (var type : ManifestationType.values()) { assertTrue(type.id().startsWith("nihil:")); assertTrue(ids.add(type.id())); }
        for (var god : Divinity.values()) for (var kind : MarkType.Kind.values()) {
            var type = MarkType.of(kind, god);
            assertEquals("nihil:" + kind.name().toLowerCase(Locale.ROOT) + "_" + god.name().toLowerCase(Locale.ROOT), type.id());
            assertEquals(type, MarkType.byId(type.id())); assertTrue(ids.add(type.id()));
        }
        for (var type : DivineEvent.Type.values()) { assertEquals(type, DivineEvent.Type.byId(type.id())); assertTrue(ids.add(type.id())); }
        for (var god : Divinity.values()) for (var category : ManifestationType.Category.values())
            assertEquals(1, Arrays.stream(ManifestationType.values()).filter(t -> t.divinity() == god && t.category() == category).count());
        assertEquals(12 + 12 + 3, ids.size());
        assertThrows(IllegalArgumentException.class, () -> MarkType.byId("nihil:unknown"));
    }
    @Test void prayerBlessesByRankAndEasesACurse() {
        assertEquals(List.of(), FaithConsequences.prayer(initiate, false));
        assertEquals(List.of(new Bless(Divinity.ELOAH, 2400)), FaithConsequences.prayer(devotee, false));
        assertEquals(List.of(new Bless(Divinity.ELOAH, 3600)), FaithConsequences.prayer(exemplar, false));
        assertEquals(List.of(new Ease(Divinity.ELOAH)), FaithConsequences.prayer(exemplar, true));
        var shared = player(10, Divinity.ELOAH, Map.of(Divinity.ELOAH, 2, Divinity.TET, 40, Divinity.ERIS, 50));
        assertEquals(List.of(new Relate(new Pair(Divinity.ELOAH, Divinity.ERIS), 1)), FaithConsequences.prayer(shared, false));
    }
    @Test void departureDependsOnRankStanceAndPreviousCurse() {
        assertEquals(List.of(new Withdraw(Divinity.ELOAH)), FaithConsequences.departure(initiate, Divinity.PTAH, Stance.NEUTRAL, false));
        assertEquals(List.of(new Curse(Divinity.ELOAH, 6000)), FaithConsequences.departure(devotee, null, Stance.NEUTRAL, false));
        var relate = new Relate(new Pair(Divinity.ELOAH, Divinity.PTAH), -2);
        assertEquals(List.of(new Curse(Divinity.ELOAH, 12_000), relate), FaithConsequences.departure(exemplar, Divinity.PTAH, Stance.NEUTRAL, false));
        assertEquals(List.of(new Curse(Divinity.ELOAH, 24_000), relate), FaithConsequences.departure(exemplar, Divinity.PTAH, Stance.HOSTILE, false));
        assertEquals(List.of(), FaithConsequences.departure(exemplar, Divinity.PTAH, Stance.ALLIED, false));
        assertEquals(List.of(), FaithConsequences.departure(exemplar, Divinity.PTAH, Stance.NEUTRAL, true));
        assertEquals(List.of(), FaithConsequences.departure(exemplar, Divinity.ELOAH, Stance.ALLIED, false));
        assertEquals(List.of(), FaithConsequences.departure(Player.fresh(), Divinity.ELOAH, Stance.NEUTRAL, false));
    }
    @Test void attunementAbsolvesThePatronAndItsAllies() {
        var curses = Set.of(Divinity.ELOAH, Divinity.TET, Divinity.ERIS);
        assertEquals(List.of(new Absolve(Divinity.ELOAH), new Absolve(Divinity.TET)),
            FaithConsequences.attunement(Divinity.ELOAH, curses, d -> d == Divinity.TET ? Stance.ALLIED : Stance.HOSTILE));
    }
    @Test void villageActsAndStanceChanges() {
        assertEquals(List.of(new Esteem(5)), FaithConsequences.offering(Divinity.PTAH, Divinity.PTAH, Divinity.PTAH));
        assertEquals(List.of(new Esteem(-3), new Relate(new Pair(Divinity.PTAH, Divinity.ERIS), -1)),
            FaithConsequences.offering(Divinity.ERIS, Divinity.PTAH, Divinity.PTAH));
        var takeover = FaithConsequences.offering(Divinity.ERIS, Divinity.PTAH, Divinity.ERIS);
        assertTrue(takeover.contains(new Proclaim(new DivineEvent.Key(DivineEvent.Type.ASCENDANCY, Divinity.ERIS, null))));
        var pair = new Pair(Divinity.TYCHE, Divinity.PTAH);
        assertEquals(new Pair(Divinity.PTAH, Divinity.TYCHE), pair);
        assertEquals(List.of(), FaithConsequences.stanceChanged(pair, Stance.HOSTILE, Stance.NEUTRAL));
        assertEquals(List.of(new Proclaim(new DivineEvent.Key(DivineEvent.Type.CONCORD, Divinity.PTAH, Divinity.TYCHE))),
            FaithConsequences.stanceChanged(pair, Stance.NEUTRAL, Stance.ALLIED));
        assertThrows(IllegalArgumentException.class, () -> new Pair(Divinity.TET, Divinity.TET));
    }
    @Test void pulsesOnlyReachTheFaithfulInvolved() {
        var site = new DivineEvent.Site("minecraft:overworld", 0, 64, 0);
        var discord = DivineEvent.begin(UUID.randomUUID(), new DivineEvent.Key(DivineEvent.Type.DISCORD, Divinity.ERIS, Divinity.ELOAH), site, 0);
        assertEquals(List.of(new Curse(Divinity.ERIS, 300)), FaithConsequences.pulse(discord, devotee));
        assertEquals(List.of(), FaithConsequences.pulse(discord, exemplar));
        assertEquals(List.of(), FaithConsequences.pulse(discord, Player.fresh()));
        assertEquals(List.of(), FaithConsequences.pulse(discord, Player.fresh().affiliate(Divinity.TET)));
        assertEquals(0, discord.pulseAt(99)); assertEquals(1, discord.pulseAt(100)); assertEquals(23, discord.pulseAt(2399));
        assertEquals(-1, discord.pulseAt(2400)); assertFalse(discord.activeAt(2400));
        assertThrows(IllegalArgumentException.class, () -> new DivineEvent.Key(DivineEvent.Type.CONCORD, Divinity.ELOAH, null));
        assertThrows(IllegalArgumentException.class, () -> new DivineEvent.Key(DivineEvent.Type.ASCENDANCY, Divinity.ELOAH, Divinity.TET));
    }
    @Test void standingDriftsAndStaysBounded() {
        var s = Standing.NEUTRAL.adjust(-30, 1000);
        assertEquals(-30, s.at(24_999).value()); assertEquals(-29, s.at(25_000).value());
        assertEquals(0, s.at(1000 + 30 * Standing.DRIFT).value()); assertEquals(0, s.at(Long.MAX_VALUE).value());
        assertEquals(-100, s.adjust(-500, 1000).value());
        // Adjusting on the same side does not restart the drift clock.
        assertEquals(-31, s.adjust(-2, 24_000).at(25_000).value());
        assertEquals(new Standing(5, 24_000), s.adjust(35, 24_000));
        // A rewind of 15000 ticks keeps the 2000 ticks already elapsed.
        assertEquals(new Standing(-30, 3000), new Standing(-30, 18_000).rebase(20_000, 5000));
        assertThrows(IllegalArgumentException.class, () -> new Standing(101, 0));
    }
}
