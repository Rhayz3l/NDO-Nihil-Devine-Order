package dev.nihil.divineorder;

import dev.nihil.divineorder.application.SinbearerRegistry;
import dev.nihil.divineorder.domain.Character;
import dev.nihil.divineorder.domain.Religion;
import dev.nihil.divineorder.domain.Sin;
import dev.nihil.divineorder.domain.SinAffinities;
import dev.nihil.divineorder.domain.SinbearerArchive;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class SinAffinityTest {
    private final UUID player = UUID.randomUUID();

    @Test void neutralAffinitiesAreZeroForEverySin() {
        var affinities = SinAffinities.neutral();
        for (var sin : Sin.values()) assertEquals(0, affinities.get(sin));
        assertEquals(Sin.PRIDE, affinities.strongest());
        assertEquals(7, affinities.values().size());
    }

    @Test void valuesOutsideTheAffinityBoundsAreInvalid() {
        var affinities = SinAffinities.neutral();
        assertEquals(Religion.MAX_AFFINITY, affinities.with(Sin.WRATH, Religion.MAX_AFFINITY).get(Sin.WRATH));
        assertEquals(Religion.MIN_AFFINITY, affinities.with(Sin.WRATH, Religion.MIN_AFFINITY).get(Sin.WRATH));
        assertThrows(IllegalArgumentException.class, () -> affinities.with(Sin.WRATH, Religion.MAX_AFFINITY + 1));
        assertThrows(IllegalArgumentException.class, () -> affinities.with(Sin.WRATH, Religion.MIN_AFFINITY - 1));
        assertThrows(IllegalArgumentException.class, () -> new SinAffinities(Map.of(Sin.WRATH, 101)));
    }

    @Test void adjustClampsAtBothBounds() {
        var affinities = SinAffinities.neutral().with(Sin.ENVY, 90);
        assertEquals(100, affinities.adjust(Sin.ENVY, 25).get(Sin.ENVY));
        assertEquals(-100, affinities.adjust(Sin.ENVY, -500).get(Sin.ENVY));
        assertEquals(90, affinities.adjust(Sin.ENVY, 0).get(Sin.ENVY));
        assertEquals(90, affinities.get(Sin.ENVY));
    }

    @Test void strongestSinFollowsTheHighestValue() {
        var affinities = SinAffinities.neutral().adjust(Sin.SLOTH, 40).adjust(Sin.GREED, 41);
        assertEquals(Sin.GREED, affinities.strongest());
        assertEquals(Sin.SLOTH, affinities.adjust(Sin.SLOTH, 2).strongest());
    }

    @Test void registryServesAffinitiesOfKnownCharactersOnly() {
        var registry = new SinbearerRegistry();
        UUID characterId = UUID.randomUUID();
        assertTrue(registry.affinitiesOf(characterId).isEmpty());
        assertFalse(registry.setAffinity(characterId, Sin.PRIDE, 10));
        assertFalse(registry.adjustAffinity(characterId, Sin.PRIDE, 10));
        assertTrue(registry.strongestSin(characterId).isEmpty());
        assertTrue(registry.createCharacter(characterId, player, "Mara"));
        assertEquals(SinAffinities.neutral(), registry.affinitiesOf(characterId).orElseThrow());
        assertTrue(registry.setAffinity(characterId, Sin.PRIDE, 30));
        assertFalse(registry.setAffinity(characterId, Sin.PRIDE, 30));
        assertFalse(registry.setAffinity(characterId, Sin.PRIDE, 101));
        assertEquals(30, registry.affinitiesOf(characterId).orElseThrow().get(Sin.PRIDE));
        assertTrue(registry.adjustAffinity(characterId, Sin.PRIDE, 5));
        assertEquals(35, registry.affinitiesOf(characterId).orElseThrow().get(Sin.PRIDE));
        assertFalse(registry.adjustAffinity(characterId, Sin.PRIDE, 0));
        assertTrue(registry.adjustAffinity(characterId, Sin.PRIDE, 1000));
        assertEquals(Religion.MAX_AFFINITY, registry.affinitiesOf(characterId).orElseThrow().get(Sin.PRIDE));
        assertEquals(Optional.of(Sin.PRIDE), registry.strongestSin(characterId));
    }

    @Test void bearerAffinityReadsTheBearersCharacterTowardHisSin() {
        var registry = new SinbearerRegistry();
        UUID characterId = UUID.randomUUID();
        UUID bearerId = UUID.randomUUID();
        assertTrue(registry.bearerAffinity(bearerId).isEmpty());
        registry.createCharacter(characterId, player, "Bearer");
        registry.appoint(bearerId, Sin.LUST, characterId, 10);
        assertEquals(Optional.of(0), registry.bearerAffinity(bearerId));
        registry.adjustAffinity(characterId, Sin.LUST, 12);
        registry.adjustAffinity(characterId, Sin.PRIDE, 50);
        assertEquals(Optional.of(12), registry.bearerAffinity(bearerId));
    }

    @Test void removingAFreeCharacterRemovesItsAffinities() {
        var registry = new SinbearerRegistry();
        UUID freeId = UUID.randomUUID();
        UUID boundId = UUID.randomUUID();
        registry.createCharacter(freeId, player, "Free");
        registry.createCharacter(boundId, player, "Bound");
        registry.appoint(UUID.randomUUID(), Sin.GLUTTONY, boundId, 1);
        registry.adjustAffinity(freeId, Sin.SLOTH, 33);
        registry.adjustAffinity(boundId, Sin.GLUTTONY, 44);
        assertFalse(registry.removeCharacter(boundId));
        assertEquals(44, registry.affinitiesOf(boundId).orElseThrow().get(Sin.GLUTTONY));
        assertTrue(registry.removeCharacter(freeId));
        assertTrue(registry.affinitiesOf(freeId).isEmpty());
        assertFalse(registry.snapshot().affinities().containsKey(freeId));
        assertTrue(registry.snapshot().affinities().containsKey(boundId));
    }

    @Test void snapshotRestoresAffinitiesClean() {
        var registry = new SinbearerRegistry();
        UUID characterId = UUID.randomUUID();
        registry.createCharacter(characterId, player, "Keeper");
        registry.adjustAffinity(characterId, Sin.WRATH, -20);
        registry.adjustAffinity(characterId, Sin.ENVY, 15);
        var restored = SinbearerRegistry.restore(registry.snapshot());
        assertEquals(registry.snapshot(), restored.snapshot());
        assertEquals(registry.affinitiesOf(characterId), restored.affinitiesOf(characterId));
        assertFalse(restored.dirty());
        assertTrue(restored.adjustAffinity(characterId, Sin.ENVY, 1));
        assertTrue(restored.dirty());
    }

    @Test void archiveRejectsAffinitiesWithoutACharacter() {
        var character = new Character(UUID.randomUUID(), player, "Keeper");
        assertThrows(IllegalArgumentException.class, () -> new SinbearerArchive(List.of(character), List.of(), List.of(),
            Map.of(UUID.randomUUID(), SinAffinities.neutral().adjust(Sin.PRIDE, 1))));
    }
}
