package dev.nihil.divineorder;

import dev.nihil.divineorder.application.SinbearerRegistry;
import dev.nihil.divineorder.domain.Character;
import dev.nihil.divineorder.domain.Sin;
import dev.nihil.divineorder.domain.Sinbearer;
import dev.nihil.divineorder.domain.SinbearerArchive;
import dev.nihil.divineorder.domain.Succession;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class SinbearerSystemTest {
    private final UUID player = UUID.randomUUID(), otherPlayer = UUID.randomUUID();

    @Test void sevenSinsAreDefinedOnce() {
        assertEquals(7, Sin.values().length);
        assertEquals(7, Arrays.stream(Sin.values()).map(s -> s.id).distinct().count());
        for (var sin : Sin.values()) assertSame(sin, Sin.byId(sin.id));
        assertThrows(IllegalArgumentException.class, () -> Sin.byId("unknown-sin"));
    }

    @Test void firstAppointmentBecomesActiveAndLinksTheCharacterPlayer() {
        var registry = new SinbearerRegistry();
        UUID characterId = UUID.randomUUID(), bearerId = UUID.randomUUID();
        assertTrue(registry.createCharacter(characterId, player, "Mara"));
        assertFalse(registry.createCharacter(characterId, player, "Again"));
        assertFalse(registry.createCharacter(UUID.randomUUID(), player, "   "));
        assertTrue(registry.appoint(bearerId, Sin.PRIDE, characterId, 100));
        var active = registry.activeFor(Sin.PRIDE).orElseThrow();
        assertEquals(bearerId, active.id());
        assertTrue(active.active());
        assertEquals(Optional.of(player), registry.playerOf(bearerId));
        assertEquals(List.of(characterId), registry.charactersOf(player).stream().map(Character::id).toList());
        var step = registry.historyFor(Sin.PRIDE).getFirst();
        assertEquals(Succession.Reason.FIRST, step.reason());
        assertNull(step.previous());
        assertEquals(bearerId, step.next());
        assertEquals(100, step.tick());
    }

    @Test void appointmentNeedsAnExistingCharacterAndAVacantSin() {
        var registry = new SinbearerRegistry();
        UUID first = UUID.randomUUID(), second = UUID.randomUUID(), spare = UUID.randomUUID();
        assertFalse(registry.appoint(first, Sin.WRATH, UUID.randomUUID(), 10));
        assertTrue(registry.activeFor(Sin.WRATH).isEmpty());
        assertTrue(registry.createCharacter(first, player, "One"));
        assertTrue(registry.createCharacter(second, otherPlayer, "Two"));
        assertTrue(registry.createCharacter(spare, player, "Spare"));
        assertTrue(registry.appoint(UUID.randomUUID(), Sin.WRATH, first, 10));
        // The sin is taken, and a character that already bears a sin cannot bear another.
        assertFalse(registry.appoint(UUID.randomUUID(), Sin.WRATH, second, 20));
        assertFalse(registry.appoint(UUID.randomUUID(), Sin.ENVY, first, 20));
        assertTrue(registry.activeFor(Sin.ENVY).isEmpty());
        // The same bearer id cannot be appointed twice.
        assertFalse(registry.appoint(registry.activeFor(Sin.WRATH).orElseThrow().id(), Sin.SLOTH, spare, 20));
    }

    @Test void deathVacatesTheSinAndTheSuccessorIsAppendedToTheHistory() {
        var registry = new SinbearerRegistry();
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        UUID bearerA = UUID.randomUUID(), bearerB = UUID.randomUUID();
        registry.createCharacter(first, player, "First");
        registry.createCharacter(second, otherPlayer, "Second");
        assertTrue(registry.appoint(bearerA, Sin.GREED, first, 10));
        assertFalse(registry.appoint(bearerB, Sin.GREED, second, 9));
        assertTrue(registry.markDead(bearerA, 20));
        assertTrue(registry.activeFor(Sin.GREED).isEmpty());
        assertEquals(Sinbearer.Vital.DEAD, registry.bearer(bearerA).orElseThrow().vital());
        assertFalse(registry.bearer(bearerA).orElseThrow().active());
        assertFalse(registry.markDead(bearerA, 21));
        // The dead bearer's character cannot be appointed again.
        assertFalse(registry.appoint(UUID.randomUUID(), Sin.GREED, first, 22));
        assertTrue(registry.appoint(bearerB, Sin.GREED, second, 30));
        assertEquals(bearerB, registry.activeFor(Sin.GREED).orElseThrow().id());
        var history = registry.historyFor(Sin.GREED);
        assertEquals(2, history.size());
        assertEquals(Succession.Reason.FIRST, history.get(0).reason());
        assertEquals(bearerA, history.get(1).previous());
        assertEquals(bearerB, history.get(1).next());
        assertEquals(Succession.Reason.SUCCESSION, history.get(1).reason());
        assertEquals(30, history.get(1).tick());
    }

    @Test void aCharacterWithABearerCannotLeaveTheRegister() {
        var registry = new SinbearerRegistry();
        UUID characterId = UUID.randomUUID(), freeId = UUID.randomUUID();
        registry.createCharacter(characterId, player, "Bound");
        registry.createCharacter(freeId, player, "Free");
        registry.appoint(UUID.randomUUID(), Sin.LUST, characterId, 5);
        assertFalse(registry.removeCharacter(characterId));
        assertTrue(registry.removeCharacter(freeId));
        assertTrue(registry.character(freeId).isEmpty());
        assertFalse(registry.removeCharacter(freeId));
    }

    @Test void snapshotRestoresCharactersBearersAndHistory() {
        var registry = new SinbearerRegistry();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        UUID bearerA = UUID.randomUUID(), bearerB = UUID.randomUUID();
        registry.createCharacter(a, player, "A");
        registry.createCharacter(b, otherPlayer, "B");
        registry.appoint(bearerA, Sin.SLOTH, a, 10);
        registry.markDead(bearerA, 20);
        registry.appoint(bearerB, Sin.SLOTH, b, 30);
        var restored = SinbearerRegistry.restore(registry.snapshot());
        assertEquals(registry.snapshot(), restored.snapshot());
        assertEquals(registry.history(), restored.history());
        assertEquals(bearerB, restored.activeFor(Sin.SLOTH).orElseThrow().id());
        assertFalse(restored.dirty());
        assertEquals(Sinbearer.Vital.DEAD, restored.bearer(bearerA).orElseThrow().vital());
    }

    @Test void archiveRejectsIncoherentRegisters() {
        UUID characterId = UUID.randomUUID();
        var character = new Character(characterId, player, "Keeper");
        var first = new Sinbearer(UUID.randomUUID(), Sin.GLUTTONY, characterId, Sinbearer.Vital.ALIVE);
        var second = new Sinbearer(UUID.randomUUID(), Sin.GLUTTONY, UUID.randomUUID(), Sinbearer.Vital.ALIVE);
        // Two living bearers of one sin, and a bearer without its character.
        assertThrows(IllegalArgumentException.class,
            () -> new SinbearerArchive(List.of(character), List.of(first, second)));
        assertThrows(IllegalArgumentException.class,
            () -> new SinbearerArchive(List.of(), List.of(first)));
        // A succession whose predecessor is not the bearer appointed before it.
        var dead = first.markDead();
        var successor = new Sinbearer(UUID.randomUUID(), Sin.GLUTTONY, UUID.randomUUID(), Sinbearer.Vital.ALIVE);
        var otherCharacter = new Character(successor.character(), player, "Next");
        assertThrows(IllegalArgumentException.class, () -> new SinbearerArchive(List.of(character, otherCharacter),
            List.of(dead, successor), List.of(new Succession(Sin.GLUTTONY, successor.id(), successor.id(),
                Succession.Reason.SUCCESSION, 1))));
    }
}
