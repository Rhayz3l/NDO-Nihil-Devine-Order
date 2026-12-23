package dev.nihil.divineorder;

import dev.nihil.divineorder.domain.Divinity;
import dev.nihil.divineorder.domain.DivineOpportunity;
import dev.nihil.divineorder.domain.DivineOpportunity.*;
import dev.nihil.divineorder.domain.ManifestationType;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class DivineOpportunityTest {
    private UUID id() { return UUID.randomUUID(); }
    private DivineOpportunity open() {
        return DivineOpportunity.open(id(), new PrayerContext(id(), Divinity.ELOAH, new Area("minecraft:overworld", 0, 0), Hand.MAIN, 0));
    }
    private Selection selection() {
        return new Selection(id(), new Candidate(ManifestationType.ELOAH_CROP_GROWTH, new BlockTarget(0, 0, 0), 0));
    }
    @Test void lifecycleAndDistinctIdentifiers() {
        var open = open(); var selection = selection(); UUID attempt = id();
        var selected = open.select(selection, 0);
        assertEquals(State.SELECTED, selected.state());
        assertNotEquals(open.id(), selection.manifestationId());
        var claimed = selected.claim(attempt, 0);
        assertNotEquals(attempt, open.id()); assertNotEquals(attempt, selection.manifestationId());
        assertThrows(IllegalStateException.class, () -> claimed.claim(id(), 0));
        assertThrows(IllegalStateException.class, () -> selected.finish(Outcome.APPLIED, 0));
        var running = claimed.start(0);
        assertEquals(State.RUNNING, running.state());
        for (var outcome : Outcome.values()) {
            var terminal = running.finish(outcome, 0);
            assertTrue(terminal.terminal());
            assertEquals(outcome.name(), terminal.state().name());
            assertThrows(IllegalStateException.class, () -> terminal.finish(outcome, 0));
        }
    }
    @Test void terminalAndExpirySemantics() {
        var open = open();
        assertEquals(State.NO_CANDIDATE, open.noCandidate(0).state());
        assertTrue(open.noCandidate(0).terminal());
        var selected = open.select(selection(), 0);
        assertEquals(State.CANCELLED, selected.cancel().state());
        assertEquals(State.EXPIRED, selected.expire(DivineOpportunity.WINDOW).state());
        assertThrows(IllegalStateException.class, () -> selected.claim(id(), DivineOpportunity.WINDOW));
        var running = selected.claim(id(), 0).start(0);
        assertEquals(State.UNCERTAIN, running.cancel().state());
        assertEquals(State.UNCERTAIN, running.expire(DivineOpportunity.WINDOW).state());
    }
    @Test void invalidIdentityAndTargets() {
        var open = open();
        assertThrows(IllegalArgumentException.class, () -> open.select(new Selection(open.id(), selection().candidate()), 0));
        var selected = open.select(selection(), 0);
        assertThrows(IllegalArgumentException.class, () -> selected.claim(selected.id(), 0));
        assertThrows(IllegalArgumentException.class, () -> new Candidate(ManifestationType.ELOAH_CROP_GROWTH, new EntityTarget(id()), 0));
        assertThrows(IllegalArgumentException.class, () -> new Candidate(ManifestationType.ELOAH_ANIMAL_RESTORATION, new EntityTarget(id()), -1));
        assertThrows(IllegalArgumentException.class, () -> open.select(new Selection(id(),
            new Candidate(ManifestationType.PTAH_ASSISTED_COMPOST, new BlockTarget(0, 0, 0), 0)), 0));
    }
}
