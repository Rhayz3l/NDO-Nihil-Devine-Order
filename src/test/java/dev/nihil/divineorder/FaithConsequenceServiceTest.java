package dev.nihil.divineorder;

import dev.nihil.divineorder.application.FaithConsequenceService;
import dev.nihil.divineorder.domain.*;
import dev.nihil.divineorder.domain.DivineRelations.Stance;
import dev.nihil.divineorder.domain.FaithConsequences.*;
import dev.nihil.divineorder.domain.Religion.Player;
import dev.nihil.divineorder.domain.Religion.Village;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class FaithConsequenceServiceTest {
    private final FaithConsequenceService service = new FaithConsequenceService();
    private final UUID id = UUID.randomUUID();
    private final DivineEvent.Site site = new DivineEvent.Site("minecraft:overworld", 8, 64, 8);
    private final Village village = new Village("minecraft:overworld", 42);
    private static Player follower(Divinity god, int faith, int bond) { return new Player(faith, god, Map.of(god, bond), -1); }
    private void offerings(Divinity giver, Divinity patron, int count, long tick) {
        for (int i = 0; i < count; i++) service.offered(id, village, giver, patron, patron, site, tick);
    }

    @Test void blessingLifecycleRenewsWithoutStacking() {
        var devotee = follower(Divinity.ELOAH, 100, 20);
        assertEquals(List.of(new Bless(Divinity.ELOAH, 2400)), service.prayed(id, devotee, site, 0));
        assertEquals(Set.of(id), service.drainChanged()); assertEquals(Set.of(), service.drainChanged());
        assertTrue(service.has(id, MarkType.BLESSING_ELOAH, 2399)); assertFalse(service.has(id, MarkType.BLESSING_ELOAH, 2400));
        assertEquals(List.of(), service.prayed(id, devotee, site, 1200));
        assertEquals(3600, service.marks(id, 1200).get(Divinity.ELOAH).until());
        service.manifested(id, devotee, site, 1200);
        assertEquals(4800, service.marks(id, 1200).get(Divinity.ELOAH).until());
        service.drainChanged();
        service.tick(4799); assertEquals(Set.of(), service.drainChanged());
        service.tick(4800); assertEquals(Set.of(id), service.drainChanged());
        assertTrue(service.marks(id, 4800).isEmpty());
    }
    @Test void apostasyCurseIsNotRepeatedAndAtonementLiftsIt() {
        var devotee = follower(Divinity.ELOAH, 100, 20);
        service.prayed(id, devotee, site, 0);
        assertEquals(List.of(new Curse(Divinity.ELOAH, 6000)), service.affiliated(id, devotee, Divinity.PTAH, site, 10));
        assertTrue(service.has(id, MarkType.CURSE_ELOAH, 10));
        assertEquals(-2, service.relation(Divinity.PTAH, Divinity.ELOAH, 10));
        // Toggling the patron repeatedly neither extends the curse nor moves the relation.
        for (int i = 0; i < 50; i++) assertEquals(List.of(), service.affiliated(id, devotee, Divinity.PTAH, site, 20));
        assertEquals(-2, service.relation(Divinity.PTAH, Divinity.ELOAH, 20));
        assertEquals(6010, service.marks(id, 20).get(Divinity.ELOAH).until());
        // A blessing never overwrites the curse, prayer halves it, attunement lifts it.
        assertEquals(List.of(), service.manifested(id, devotee, site, 20));
        assertEquals(List.of(new Ease(Divinity.ELOAH)), service.prayed(id, devotee, site, 1210));
        assertEquals(1210 + 2400, service.marks(id, 1210).get(Divinity.ELOAH).until());
        assertEquals(List.of(new Absolve(Divinity.ELOAH)), service.attuned(id, devotee, site, 1211));
        assertTrue(service.marks(id, 1211).isEmpty());
        assertEquals(List.of(new Bless(Divinity.ELOAH, 2400)), service.prayed(id, devotee, site, 1212));
    }
    @Test void relationsStartNeutralAndTriggerOneDeduplicatedEvent() {
        for (var a : Divinity.values()) for (var b : Divinity.values()) if (a != b) assertEquals(Stance.NEUTRAL, service.stance(a, b, 0));
        offerings(Divinity.ERIS, Divinity.PTAH, 29, 0);
        assertTrue(service.events(0).isEmpty());
        offerings(Divinity.ERIS, Divinity.PTAH, 1, 0);
        assertEquals(Stance.HOSTILE, service.stance(Divinity.PTAH, Divinity.ERIS, 0));
        assertEquals(List.of(DivineEvent.Type.DISCORD), service.events(0).stream().map(DivineEvent::type).toList());
        // One point of drift makes the pair neutral again. Crossing back stays silent during the cooldown.
        assertEquals(Stance.NEUTRAL, service.stance(Divinity.PTAH, Divinity.ERIS, 23_999 + 1));
        service.tick(23_999); assertTrue(service.events(23_999).isEmpty());
        var event = service.offered(id, village, Divinity.ERIS, Divinity.PTAH, Divinity.PTAH, site, 23_999);
        assertFalse(event.stream().anyMatch(c -> c instanceof Proclaim));
        assertEquals(Stance.HOSTILE, service.stance(Divinity.PTAH, Divinity.ERIS, 23_999));
    }
    @Test void hostileAndAlliedStancesChangeTheConsequences() {
        offerings(Divinity.ERIS, Divinity.PTAH, 30, 0);
        service.affiliated(id, follower(Divinity.PTAH, 100, 20), Divinity.ERIS, site, 0);
        assertEquals(12_000, service.marks(id, 0).get(Divinity.PTAH).until());
        var shared = new Player(100, Divinity.TET, Map.of(Divinity.TET, 20, Divinity.PTAH, 40), -1);
        for (int i = 0; i < 30; i++) service.prayed(id, shared, site, i);
        assertEquals(Stance.ALLIED, service.stance(Divinity.TET, Divinity.PTAH, 30));
        assertTrue(service.events(30).stream().anyMatch(e -> e.type() == DivineEvent.Type.CONCORD));
        // Tet intercedes with its ally Ptah.
        assertEquals(List.of(new Absolve(Divinity.PTAH)), service.attuned(id, shared, site, 30));
        service.affiliated(id, shared, Divinity.PTAH, site, 31);
        assertTrue(service.has(id, MarkType.BLESSING_TET, 31));
        assertFalse(service.has(id, MarkType.CURSE_TET, 31));
    }
    @Test void reputationIsPerVillageAndPlayer() {
        assertTrue(service.consecrated(id, village, Divinity.PTAH, site, 0).contains(new Esteem(30)));
        assertEquals(Reputation.Regard.WELCOMED, Reputation.Regard.of(service.reputation(id, village, 0)));
        assertEquals(0, service.reputation(UUID.randomUUID(), village, 0));
        assertEquals(0, service.reputation(id, new Village("minecraft:overworld", 43), 0));
        offerings(Divinity.PTAH, Divinity.PTAH, 8, 0);
        assertEquals(Reputation.Regard.REVERED, Reputation.Regard.of(service.reputation(id, village, 0)));
        assertEquals(69, service.reputation(id, village, Standing.DRIFT));
        offerings(Divinity.ERIS, Divinity.PTAH, 34, Standing.DRIFT);
        assertEquals(Reputation.Regard.SHUNNED, Reputation.Regard.of(service.reputation(id, village, Standing.DRIFT)));
    }
    @Test void eventPulsesAreBoundedAndDeliveredOnce() {
        service.consecrated(id, village, Divinity.PTAH, site, 5);
        service.consecrated(id, village, Divinity.PTAH, site, 6);
        assertEquals(1, service.events(6).size());
        var event = service.duePulses(7).getFirst();
        assertEquals(List.of(), service.duePulses(7));
        assertEquals(List.of(), service.duePulses(104));
        assertEquals(1, service.duePulses(105).size());
        assertEquals(1, service.duePulses(1905).size());
        assertEquals(List.of(), service.duePulses(1906));
        var initiate = follower(Divinity.PTAH, 0, 0);
        assertEquals(List.of(new Bless(Divinity.PTAH, 300)), service.pulse(event, id, initiate, 105));
        assertEquals(List.of(), service.pulse(event, id, initiate, 205));
        assertEquals(505, service.marks(id, 205).get(Divinity.PTAH).until());
        assertEquals(List.of(), service.pulse(event, id, initiate, 6005));
        service.tick(6005); assertTrue(service.events(6005).isEmpty());
    }
    @Test void expiryWorkIsBoundedPerTick() {
        int count = FaithConsequenceService.EXPIRIES_PER_TICK + 1;
        for (int i = 0; i < count; i++) service.prayed(UUID.randomUUID(), follower(Divinity.TET, 100, 20), site, 0);
        service.drainChanged();
        service.tick(2400); assertEquals(count - 1, service.drainChanged().size());
        service.tick(2401); assertEquals(1, service.drainChanged().size());
    }
    @Test void restoreKeepsResidualDurationsAcrossRestartAndRewind() {
        var devotee = follower(Divinity.TYCHE, 100, 20);
        service.prayed(id, devotee, site, 1000);
        service.consecrated(id, village, Divinity.TYCHE, site, 1000);
        offerings(Divinity.ERIS, Divinity.PTAH, 2, 1000);
        var archive = service.snapshot(2000);
        assertEquals(archive, FaithConsequenceService.restore(archive, 2000).snapshot(2000));
        var rewound = FaithConsequenceService.restore(archive, 500);
        assertTrue(rewound.dirty());
        assertEquals(500 + 1400, rewound.marks(id, 500).get(Divinity.TYCHE).until());
        assertEquals(500 + 5000, rewound.events(500).getFirst().end());
        assertEquals(List.of(), rewound.consecrated(id, village, Divinity.TYCHE, site, 500).stream().filter(c -> c instanceof Proclaim).toList());
        assertEquals(-2, rewound.relation(Divinity.PTAH, Divinity.ERIS, 500));
        var later = FaithConsequenceService.restore(archive, 100_000);
        assertTrue(later.marks(id, 100_000).isEmpty()); assertTrue(later.events(100_000).isEmpty());
        assertFalse(later.dirty());
        assertThrows(IllegalArgumentException.class, () -> FaithConsequenceService.restore(archive, -1));
    }
}
