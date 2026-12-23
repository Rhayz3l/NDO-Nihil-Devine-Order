package dev.nihil.divineorder;

import dev.nihil.divineorder.application.DivineInfluenceService;
import dev.nihil.divineorder.application.DivineInfluenceService.*;
import dev.nihil.divineorder.application.ReligionService;
import dev.nihil.divineorder.domain.Divinity;
import dev.nihil.divineorder.domain.DivineOpportunity;
import dev.nihil.divineorder.domain.DivineOpportunity.*;
import dev.nihil.divineorder.domain.ManifestationType;
import dev.nihil.divineorder.domain.Religion;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class DivineInfluenceServiceTest {
    private final DivineInfluenceService service = new DivineInfluenceService();
    private final UUID player = UUID.randomUUID(), animal = UUID.randomUUID();
    private final Area area = new Area("minecraft:overworld", 0, 0);
    private final Candidate crop = new Candidate(ManifestationType.ELOAH_CROP_GROWTH, new BlockTarget(0, 64, 0), 0);
    private final Candidate heal = new Candidate(ManifestationType.ELOAH_ANIMAL_RESTORATION, new EntityTarget(animal), 1);
    private PrayerContext context(UUID who, Divinity god, Area where, long tick, Hand hand) {
        return new PrayerContext(who, god, where, hand, tick);
    }
    private Religion.Player prayed(Divinity god, long tick) { return Religion.Player.fresh().affiliate(god).pray(tick); }
    private DivineOpportunity open(UUID who, Divinity god, Area where, long tick) {
        return service.open(context(who, god, where, tick, Hand.MAIN), prayed(god, tick)).orElseThrow();
    }
    private DivineOpportunity select(DivineOpportunity o, Candidate... candidates) {
        return service.select(o.id(), List.of(candidates), o.prayer().tick()).orElseThrow().opportunity();
    }
    private ClaimContext claim(DivineOpportunity o) {
        return new ClaimContext(o.prayer().player(), o.prayer().divinity(), o.prayer().area().dimension(), o.selection().candidate().target());
    }
    @Test void cardinalityAndDuplicatePrayerDoNotOverwrite() {
        var first = open(player, Divinity.ELOAH, area, 0);
        assertTrue(service.open(context(player, Divinity.ELOAH, area, 0, Hand.MAIN), prayed(Divinity.ELOAH, 0)).isEmpty());
        assertTrue(service.open(context(player, Divinity.ELOAH, area, 1, Hand.MAIN), prayed(Divinity.ELOAH, 1)).isEmpty());
        var selected = service.select(first.id(), List.of(crop), 1).orElseThrow().opportunity();
        assertEquals(first.id(), selected.id());
        assertTrue(service.claim(first.id(), claim(selected), 1).isPresent());
        var otherGod = open(player, Divinity.PTAH, area, 2);
        assertNotEquals(first.id(), otherGod.id());
    }
    @Test void singleClaimAndOrderedExecution() {
        var o = select(open(player, Divinity.ELOAH, area, 0), crop);
        assertTrue(service.claim(o.id(), new ClaimContext(UUID.randomUUID(), Divinity.ELOAH, area.dimension(), crop.target()), 0).isEmpty());
        var claimed = service.claim(o.id(), claim(o), 0).orElseThrow();
        assertNotEquals(o.id(), claimed.attemptId());
        assertNotEquals(o.selection().manifestationId(), claimed.attemptId());
        assertTrue(service.claim(o.id(), claim(o), 0).isEmpty());
        assertTrue(service.finish(o.id(), claimed.attemptId(), Outcome.APPLIED, 0).isEmpty());
        assertTrue(service.start(o.id(), UUID.randomUUID(), 0).isEmpty());
        assertEquals(State.RUNNING, service.start(o.id(), claimed.attemptId(), 0).orElseThrow().state());
        assertEquals(State.APPLIED, service.finish(o.id(), claimed.attemptId(), Outcome.APPLIED, 0).orElseThrow().state());
        assertTrue(service.finish(o.id(), claimed.attemptId(), Outcome.APPLIED, 0).isEmpty());
    }
    @Test void alternatesPerPlayerAndGodWithSingleCategoryFallback() {
        var first = select(open(player, Divinity.ELOAH, area, 0), heal, crop);
        assertEquals(crop, first.selection().candidate());
        service.disconnect(player);
        var second = select(open(player, Divinity.ELOAH, area, 1200), crop, heal);
        assertEquals(heal, second.selection().candidate());
        var only = select(open(player, Divinity.ELOAH, area, 2400), heal);
        assertEquals(heal, only.selection().candidate());
        var other = select(open(UUID.randomUUID(), Divinity.ELOAH, area, 2400), heal, crop);
        assertEquals(crop, other.selection().candidate());
    }
    private static final int AREA_ADMISSIONS = DivineInfluenceService.AREA_ADMISSIONS;
    @Test void areaAdmissionExpiresAtBoundary() {
        for (int i = 0; i < AREA_ADMISSIONS; i++) {
            var o = open(UUID.randomUUID(), Divinity.ELOAH, area, 0);
            assertEquals(State.SELECTED, service.select(o.id(), List.of(crop), 0).orElseThrow().opportunity().state());
        }
        var blocked = open(player, Divinity.ELOAH, area, 0);
        assertEquals(Rejection.AREA_LIMIT, service.select(blocked.id(), List.of(crop), 0).orElseThrow().rejection());
        for (var other : List.of(new Area("minecraft:the_nether", 0, 0), new Area(area.dimension(), 1, 0))) {
            var o = open(UUID.randomUUID(), Divinity.ELOAH, other, 0);
            assertEquals(State.SELECTED, service.select(o.id(), List.of(crop), 0).orElseThrow().opportunity().state());
        }
        var later = open(player, Divinity.ELOAH, area, 1200);
        assertEquals(State.SELECTED, service.select(later.id(), List.of(crop), 1200).orElseThrow().opportunity().state());
    }
    @Test void missingDataAndInvalidTimeFailClosed() {
        var o = open(player, Divinity.ELOAH, area, 0);
        var invalid = service.select(o.id(), null, 0).orElseThrow();
        assertEquals(Rejection.INVALID_CONTEXT, invalid.rejection());
        assertTrue(invalid.opportunity().terminal());
        var next = open(player, Divinity.ELOAH, area, 1200);
        assertEquals(State.NO_CANDIDATE, service.select(next.id(), List.of(), 1200).orElseThrow().opportunity().state());
        assertFalse(service.acceptsTick(-1));
        assertFalse(service.acceptsTick(0));
        assertThrows(IllegalArgumentException.class, () -> service.select(next.id(), List.of(crop), 0));
    }
    @Test void affiliationInvalidationCoversAllChangesAndRestoredService() {
        var religion = ReligionService.restore(new ReligionService().snapshot(), service::invalidatePlayer);
        religion.affiliate(player, Divinity.ELOAH);
        assertTrue(religion.pray(player, 0));
        var o = service.open(context(player, Divinity.ELOAH, area, 0, Hand.MAIN), religion.player(player)).orElseThrow();
        var selected = select(o, crop);
        religion.affiliate(player, Divinity.PTAH);
        religion.affiliate(player, Divinity.ELOAH);
        assertTrue(service.claim(o.id(), claim(selected), 0).isEmpty());
        assertTrue(religion.pray(player, 1200));
        var next = service.open(context(player, Divinity.ELOAH, area, 1200, Hand.OFF), religion.player(player)).orElseThrow();
        religion.affiliate(player, null);
        assertTrue(service.select(next.id(), List.of(crop), 1200).isEmpty());
    }
    @Test void ptahUnknownHandAndSessionCleanup() {
        var o = service.open(context(player, Divinity.PTAH, area, 0, Hand.UNKNOWN), prayed(Divinity.PTAH, 0)).orElseThrow();
        var repair = new Candidate(ManifestationType.PTAH_TOOL_REPAIR, new EntityTarget(player), 0);
        assertEquals(State.NO_CANDIDATE, service.select(o.id(), List.of(repair), 0).orElseThrow().opportunity().state());
        var next = open(player, Divinity.PTAH, area, 1200);
        service.disconnect(player);
        assertTrue(service.select(next.id(), List.of(repair), 1200).isEmpty());
        service.clear();
        assertTrue(service.acceptsTick(0));
    }
    @Test void pendingAndAttemptBudgetsAreBounded() {
        var selected = new ArrayList<DivineOpportunity>();
        for (int i = 0; i < DivineInfluenceService.ATTEMPTS_PER_TICK + 1; i++) {
            var where = new Area(area.dimension(), i, 0);
            selected.add(select(open(UUID.randomUUID(), Divinity.ELOAH, where, 0), crop));
        }
        for (int i = 0; i < DivineInfluenceService.ATTEMPTS_PER_TICK; i++) {
            var o = selected.get(i);
            assertTrue(service.claim(o.id(), claim(o), 0).isPresent());
        }
        var last = selected.getLast();
        assertTrue(service.claim(last.id(), claim(last), 0).isEmpty());
        assertTrue(service.claim(last.id(), claim(last), 1).isPresent());

        service.clear();
        for (int i = 0; i < DivineInfluenceService.MAX_PENDING; i++)
            open(UUID.randomUUID(), Divinity.ELOAH, area, 0);
        UUID extra = UUID.randomUUID();
        assertTrue(service.open(context(extra, Divinity.ELOAH, area, 0, Hand.MAIN), prayed(Divinity.ELOAH, 0)).isEmpty());
        long now = DivineOpportunity.WINDOW;
        while (now < DivineOpportunity.WINDOW + DivineInfluenceService.MAX_PENDING / DivineInfluenceService.EXPIRIES_PER_TICK) {
            service.tick(now);
            now++;
        }
        assertTrue(service.open(context(extra, Divinity.ELOAH, area, now, Hand.MAIN),
            prayed(Divinity.ELOAH, now)).isPresent());
    }
    @Test void expiredAndWrongContextCannotBeClaimed() {
        var o = select(open(player, Divinity.ELOAH, area, 0), crop);
        assertTrue(service.claim(o.id(), new ClaimContext(player, Divinity.PTAH, area.dimension(), crop.target()), 0).isEmpty());
        assertTrue(service.claim(o.id(), new ClaimContext(player, Divinity.ELOAH, "minecraft:the_nether", crop.target()), 0).isEmpty());
        assertTrue(service.claim(o.id(), claim(o), DivineOpportunity.WINDOW).isEmpty());
        assertTrue(service.claim(o.id(), claim(o), DivineOpportunity.WINDOW).isEmpty());
    }
    @Test void interruptedAttemptBecomesOneIncident() {
        var o = select(open(player, Divinity.ELOAH, area, 0), crop);
        assertEquals(State.SELECTED, service.find(o.id(), 0).orElseThrow().state());
        var attempt = service.claim(o.id(), claim(o), 0).orElseThrow().attemptId();
        service.start(o.id(), attempt, 0);
        assertFalse(service.cancel(o.id()));
        service.invalidatePlayer(player);
        assertTrue(service.finish(o.id(), attempt, Outcome.APPLIED, 0).isEmpty());
        assertEquals(List.of(attempt), service.incidents().stream().map(i -> i.attempt()).toList());
        assertEquals(Outcome.UNCERTAIN, service.incidents().getFirst().outcome());
    }
    @Test void cancelledSelectionIsNeverReopened() {
        var o = select(open(player, Divinity.ELOAH, area, 0), crop);
        assertTrue(service.cancel(o.id())); assertFalse(service.cancel(o.id()));
        assertTrue(service.find(o.id(), 0).isEmpty());
        assertTrue(service.claim(o.id(), claim(o), 0).isEmpty());
        assertTrue(service.incidents().isEmpty());
    }
}
