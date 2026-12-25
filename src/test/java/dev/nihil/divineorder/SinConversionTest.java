package dev.nihil.divineorder;

import dev.nihil.divineorder.application.SinbearerRegistry;
import dev.nihil.divineorder.domain.Character;
import dev.nihil.divineorder.domain.Sin;
import dev.nihil.divineorder.domain.SinConversion;
import dev.nihil.divineorder.domain.Sinbearer;
import dev.nihil.divineorder.domain.SinbearerArchive;
import dev.nihil.divineorder.domain.Succession;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class SinConversionTest {
    private final UUID player = UUID.randomUUID();
    private final UUID otherPlayer = UUID.randomUUID();

    @Test void conversionNeeds75AffinityAndADeadBearer() {
        var registry = new SinbearerRegistry();
        UUID bearerCharacter = UUID.randomUUID();
        UUID bearerId = UUID.randomUUID();
        UUID candidate = UUID.randomUUID();
        assertFalse(registry.canConvert(candidate, Sin.WRATH, 20));
        assertFalse(registry.convert(candidate, Sin.WRATH, 20));
        registry.createCharacter(bearerCharacter, player, "Former");
        registry.createCharacter(candidate, otherPlayer, "Candidate");
        registry.setAffinity(candidate, Sin.WRATH, 100);
        // No bearer ever carried wrath: there is no deceased bearer to follow.
        assertFalse(registry.canConvert(candidate, Sin.WRATH, 20));
        assertTrue(registry.appoint(bearerId, Sin.WRATH, bearerCharacter, 10));
        // A living bearer blocks the conversion.
        assertFalse(registry.canConvert(candidate, Sin.WRATH, 15));
        assertTrue(registry.markDead(bearerId, 20));
        registry.setAffinity(candidate, Sin.WRATH, 74);
        assertFalse(registry.canConvert(candidate, Sin.WRATH, 20));
        registry.setAffinity(candidate, Sin.WRATH, SinbearerRegistry.MIN_CONVERSION_AFFINITY);
        // A tick before the last appointment goes backwards in the history.
        assertFalse(registry.canConvert(candidate, Sin.WRATH, 9));
        assertTrue(registry.canConvert(candidate, Sin.WRATH, 20));
        assertTrue(registry.convert(candidate, Sin.WRATH, 20));
        var conversion = registry.conversionOf(candidate).orElseThrow();
        assertEquals(Sin.WRATH, conversion.sin());
        assertEquals(bearerId, conversion.deceasedBearer());
        assertEquals(20, conversion.tick());
    }

    @Test void conversionIsIrreversibleAndSinglePath() {
        var registry = new SinbearerRegistry();
        UUID wrathBearerCharacter = UUID.randomUUID();
        UUID envyBearerCharacter = UUID.randomUUID();
        UUID candidate = UUID.randomUUID();
        registry.createCharacter(wrathBearerCharacter, player, "Wrathful");
        registry.createCharacter(envyBearerCharacter, player, "Envious");
        registry.createCharacter(candidate, otherPlayer, "Candidate");
        registry.appoint(UUID.randomUUID(), Sin.WRATH, wrathBearerCharacter, 1);
        registry.appoint(UUID.randomUUID(), Sin.ENVY, envyBearerCharacter, 2);
        registry.markDead(registry.activeFor(Sin.WRATH).orElseThrow().id(), 3);
        registry.markDead(registry.activeFor(Sin.ENVY).orElseThrow().id(), 4);
        registry.setAffinity(candidate, Sin.WRATH, 75);
        registry.setAffinity(candidate, Sin.ENVY, 75);
        assertTrue(registry.convert(candidate, Sin.WRATH, 5));
        assertFalse(registry.canConvert(candidate, Sin.ENVY, 6));
        assertFalse(registry.convert(candidate, Sin.ENVY, 6));
        assertFalse(registry.convert(candidate, Sin.WRATH, 6));
        assertEquals(Sin.WRATH, registry.conversionOf(candidate).orElseThrow().sin());
    }

    @Test void conversionLocksTheChosenTreeAndLosesTheOtherUnlocks() {
        var registry = new SinbearerRegistry();
        UUID wrathBearerCharacter = UUID.randomUUID();
        UUID envyBearerCharacter = UUID.randomUUID();
        UUID candidate = UUID.randomUUID();
        registry.createCharacter(wrathBearerCharacter, player, "Wrathful");
        registry.createCharacter(envyBearerCharacter, player, "Envious");
        registry.createCharacter(candidate, otherPlayer, "Candidate");
        registry.appoint(UUID.randomUUID(), Sin.ENVY, envyBearerCharacter, 1);
        registry.markDead(registry.activeFor(Sin.ENVY).orElseThrow().id(), 2);
        registry.appoint(UUID.randomUUID(), Sin.WRATH, wrathBearerCharacter, 3);
        registry.markDead(registry.activeFor(Sin.WRATH).orElseThrow().id(), 4);
        registry.setAffinity(candidate, Sin.ENVY, 80);
        assertTrue(registry.unlock(candidate, Sin.ENVY, "envy.tier1"));
        registry.setAffinity(candidate, Sin.WRATH, 80);
        assertTrue(registry.unlock(candidate, Sin.WRATH, "wrath.tier1"));
        assertTrue(registry.convert(candidate, Sin.WRATH, 5));
        var progression = registry.progressionOf(candidate).orElseThrow();
        assertTrue(progression.unlocked(Sin.ENVY).isEmpty());
        assertEquals(0, progression.revision(Sin.ENVY));
        assertEquals(Set.of("wrath.tier1"), progression.unlocked(Sin.WRATH));
        assertFalse(registry.canUnlock(candidate, Sin.ENVY, "envy.tier2"));
        assertTrue(registry.availableAbilities(candidate, Sin.ENVY).isEmpty());
        assertFalse(registry.unlock(candidate, Sin.ENVY, "envy.tier2"));
        assertTrue(registry.unlock(candidate, Sin.WRATH, "wrath.tier2"));
    }

    @Test void aLivingSuccessorBlocksConversionUntilHeDies() {
        var registry = new SinbearerRegistry();
        UUID firstCharacter = UUID.randomUUID();
        UUID secondCharacter = UUID.randomUUID();
        UUID candidate = UUID.randomUUID();
        UUID firstBearer = UUID.randomUUID();
        UUID secondBearer = UUID.randomUUID();
        registry.createCharacter(firstCharacter, player, "First");
        registry.createCharacter(secondCharacter, player, "Second");
        registry.createCharacter(candidate, otherPlayer, "Candidate");
        registry.appoint(firstBearer, Sin.GLUTTONY, firstCharacter, 1);
        registry.markDead(firstBearer, 2);
        registry.setAffinity(candidate, Sin.GLUTTONY, 90);
        assertTrue(registry.canConvert(candidate, Sin.GLUTTONY, 3));
        registry.appoint(secondBearer, Sin.GLUTTONY, secondCharacter, 3);
        assertFalse(registry.canConvert(candidate, Sin.GLUTTONY, 4));
        registry.markDead(secondBearer, 5);
        assertTrue(registry.canConvert(candidate, Sin.GLUTTONY, 6));
        assertTrue(registry.convert(candidate, Sin.GLUTTONY, 6));
        assertEquals(secondBearer, registry.conversionOf(candidate).orElseThrow().deceasedBearer());
    }

    @Test void snapshotRestoresConversionAndItsRestriction() {
        var registry = new SinbearerRegistry();
        UUID bearerCharacter = UUID.randomUUID();
        UUID candidate = UUID.randomUUID();
        UUID bearerId = UUID.randomUUID();
        registry.createCharacter(bearerCharacter, player, "Former");
        registry.createCharacter(candidate, otherPlayer, "Candidate");
        registry.appoint(bearerId, Sin.PRIDE, bearerCharacter, 1);
        registry.markDead(bearerId, 2);
        registry.setAffinity(candidate, Sin.PRIDE, 75);
        assertTrue(registry.convert(candidate, Sin.PRIDE, 3));
        var restored = SinbearerRegistry.restore(registry.snapshot());
        assertEquals(registry.snapshot(), restored.snapshot());
        assertEquals(registry.conversionOf(candidate), restored.conversionOf(candidate));
        assertFalse(restored.dirty());
        assertFalse(restored.canUnlock(candidate, Sin.LUST, "lust.tier1"));
        assertFalse(restored.convert(candidate, Sin.LUST, 4));
    }

    @Test void archiveRejectsIncoherentConversions() {
        UUID keeperId = UUID.randomUUID();
        UUID formerId = UUID.randomUUID();
        UUID bearerId = UUID.randomUUID();
        var keeper = new Character(keeperId, player, "Keeper");
        var former = new Character(formerId, player, "Former");
        var deadBearer = new Sinbearer(bearerId, Sin.WRATH, formerId, Sinbearer.Vital.DEAD);
        var history = List.of(new Succession(Sin.WRATH, null, bearerId, Succession.Reason.FIRST, 1));
        assertThrows(IllegalArgumentException.class, () -> new SinbearerArchive(List.of(keeper, former),
            List.of(deadBearer), history, Map.of(), Map.of(), Map.of(UUID.randomUUID(), new SinConversion(Sin.WRATH, bearerId, 5))));
        assertThrows(IllegalArgumentException.class, () -> new SinbearerArchive(List.of(keeper, former),
            List.of(deadBearer), history, Map.of(), Map.of(), Map.of(keeperId, new SinConversion(Sin.WRATH, UUID.randomUUID(), 5))));
        assertThrows(IllegalArgumentException.class, () -> new SinbearerArchive(List.of(keeper, former),
            List.of(deadBearer), history, Map.of(), Map.of(), Map.of(keeperId, new SinConversion(Sin.ENVY, bearerId, 5))));
    }
}
