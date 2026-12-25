package dev.nihil.divineorder;

import dev.nihil.divineorder.application.SinbearerRegistry;
import dev.nihil.divineorder.domain.Character;
import dev.nihil.divineorder.domain.ProgressionAbility;
import dev.nihil.divineorder.domain.Sin;
import dev.nihil.divineorder.domain.SinProgression;
import dev.nihil.divineorder.domain.SinTree;
import dev.nihil.divineorder.domain.SinTrees;
import dev.nihil.divineorder.domain.SinbearerArchive;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class SinProgressionTest {
    private final UUID player = UUID.randomUUID();

    @Test void currentTreesCoverEverySinAtOneExactRevision() {
        assertEquals(7, SinTrees.all().size());
        assertEquals(1, SinTrees.CURRENT_REVISION);
        var registry = new SinbearerRegistry();
        for (var sin : Sin.values()) {
            var tree = SinTrees.treeFor(sin);
            assertEquals(sin, tree.sin());
            assertEquals(SinTrees.CURRENT_REVISION, tree.revision());
            assertEquals(tree.revision(), registry.currentTreeRevision(sin));
        }
    }

    @Test void eachTreeIsATechnicalTierChain() {
        int[] affinities = {20, 50, 80};
        for (var sin : Sin.values()) {
            var tree = SinTrees.treeFor(sin);
            assertEquals(3, tree.abilities().size());
            for (int tier = 1; tier <= 3; tier++) {
                var ability = tree.abilities().get(tier - 1);
                assertEquals(sin.id + ".tier" + tier, ability.id());
                assertEquals(tier, ability.tier());
                assertEquals(affinities[tier - 1], ability.requiredAffinity());
                assertEquals(tier == 1 ? null : sin.id + ".tier" + (tier - 1), ability.prerequisite());
                assertTrue(tree.ability(ability.id()).isPresent());
            }
            assertTrue(tree.ability("unknown.tier1").isEmpty());
        }
    }

    @Test void abilityAndTreeDefinitionsAreValidated() {
        assertThrows(IllegalArgumentException.class, () -> new ProgressionAbility("Wrath Tier", 1, 20, null));
        assertThrows(IllegalArgumentException.class, () -> new ProgressionAbility("wrath.tier1", 0, 20, null));
        assertThrows(IllegalArgumentException.class, () -> new ProgressionAbility("wrath.tier1", 1, 101, null));
        assertThrows(IllegalArgumentException.class, () -> new ProgressionAbility("wrath.tier1", 1, 20, "wrath.tier1"));
        var first = new ProgressionAbility("test.tier1", 1, 20, null);
        assertThrows(IllegalArgumentException.class, () -> new SinTree(Sin.WRATH, SinTrees.CURRENT_REVISION, List.of(first, first)));
        assertThrows(IllegalArgumentException.class, () -> new SinTree(Sin.WRATH, SinTrees.CURRENT_REVISION,
            List.of(new ProgressionAbility("test.tier2", 2, 50, "test.tier9"))));
        assertThrows(IllegalArgumentException.class, () -> new SinTree(Sin.WRATH, 0, List.of(first)));
    }

    @Test void neutralProgressionIsRevisionZeroEverywhere() {
        var progression = SinProgression.empty();
        for (var sin : Sin.values()) {
            assertEquals(0, progression.revision(sin));
            assertTrue(progression.unlocked(sin).isEmpty());
            assertFalse(progression.isUnlocked(sin, sin.id + ".tier1"));
        }
        var stamped = progression.withUnlocked(Sin.WRATH, "wrath.tier1", 1);
        assertEquals(1, stamped.revision(Sin.WRATH));
        assertTrue(stamped.isUnlocked(Sin.WRATH, "wrath.tier1"));
        assertThrows(IllegalArgumentException.class,
            () -> new SinProgression(Map.of(Sin.WRATH, Set.of("wrath.tier1")), Map.of()));
    }

    @Test void unlockValidatesAffinityPrerequisiteAndRevisionStamping() {
        var registry = new SinbearerRegistry();
        UUID characterId = UUID.randomUUID();
        assertFalse(registry.canUnlock(characterId, Sin.WRATH, "wrath.tier1"));
        assertFalse(registry.unlock(characterId, Sin.WRATH, "wrath.tier1"));
        assertTrue(registry.progressionOf(characterId).isEmpty());
        assertTrue(registry.createCharacter(characterId, player, "Mara"));
        assertEquals(Optional.of(0), registry.progressionRevision(characterId, Sin.WRATH));
        assertFalse(registry.canUnlock(characterId, Sin.WRATH, "wrath.tier1"));
        assertFalse(registry.canUnlock(characterId, Sin.WRATH, "wrath.tier9"));
        assertTrue(registry.setAffinity(characterId, Sin.WRATH, 20));
        assertTrue(registry.canUnlock(characterId, Sin.WRATH, "wrath.tier1"));
        assertFalse(registry.canUnlock(characterId, Sin.WRATH, "wrath.tier2"));
        assertTrue(registry.unlock(characterId, Sin.WRATH, "wrath.tier1"));
        assertEquals(Optional.of(1), registry.progressionRevision(characterId, Sin.WRATH));
        assertFalse(registry.unlock(characterId, Sin.WRATH, "wrath.tier1"));
        assertFalse(registry.unlock(characterId, Sin.WRATH, "wrath.tier9"));
        assertFalse(registry.unlock(characterId, Sin.WRATH, "wrath.tier2"));
        assertTrue(registry.adjustAffinity(characterId, Sin.WRATH, 30));
        assertTrue(registry.unlock(characterId, Sin.WRATH, "wrath.tier2"));
        assertFalse(registry.unlock(characterId, Sin.WRATH, "wrath.tier3"));
        assertTrue(registry.adjustAffinity(characterId, Sin.WRATH, 30));
        assertTrue(registry.unlock(characterId, Sin.WRATH, "wrath.tier3"));
        var progression = registry.progressionOf(characterId).orElseThrow();
        assertEquals(Set.of("wrath.tier1", "wrath.tier2", "wrath.tier3"), progression.unlocked(Sin.WRATH));
        assertEquals(1, progression.revision(Sin.WRATH));
        assertEquals(0, progression.revision(Sin.PRIDE));
    }

    @Test void availableAbilitiesFollowAffinityAndPrerequisite() {
        var registry = new SinbearerRegistry();
        UUID characterId = UUID.randomUUID();
        assertTrue(registry.availableAbilities(characterId, Sin.ENVY).isEmpty());
        registry.createCharacter(characterId, player, "Watcher");
        assertTrue(registry.availableAbilities(characterId, Sin.ENVY).isEmpty());
        registry.setAffinity(characterId, Sin.ENVY, 80);
        assertEquals(List.of("envy.tier1"),
            registry.availableAbilities(characterId, Sin.ENVY).stream().map(ProgressionAbility::id).toList());
        registry.unlock(characterId, Sin.ENVY, "envy.tier1");
        assertEquals(List.of("envy.tier2"),
            registry.availableAbilities(characterId, Sin.ENVY).stream().map(ProgressionAbility::id).toList());
        registry.unlock(characterId, Sin.ENVY, "envy.tier2");
        assertEquals(List.of("envy.tier3"),
            registry.availableAbilities(characterId, Sin.ENVY).stream().map(ProgressionAbility::id).toList());
    }

    @Test void removingAFreeCharacterRemovesItsProgression() {
        var registry = new SinbearerRegistry();
        UUID freeId = UUID.randomUUID();
        UUID boundId = UUID.randomUUID();
        registry.createCharacter(freeId, player, "Free");
        registry.createCharacter(boundId, player, "Bound");
        registry.appoint(UUID.randomUUID(), Sin.SLOTH, boundId, 1);
        for (var id : List.of(freeId, boundId)) {
            registry.setAffinity(id, Sin.SLOTH, 20);
            assertTrue(registry.unlock(id, Sin.SLOTH, "sloth.tier1"));
        }
        assertFalse(registry.removeCharacter(boundId));
        assertTrue(registry.progressionOf(boundId).orElseThrow().isUnlocked(Sin.SLOTH, "sloth.tier1"));
        assertTrue(registry.removeCharacter(freeId));
        assertTrue(registry.progressionOf(freeId).isEmpty());
        assertFalse(registry.snapshot().progressions().containsKey(freeId));
        assertTrue(registry.snapshot().progressions().containsKey(boundId));
    }

    @Test void snapshotRestoresProgressionClean() {
        var registry = new SinbearerRegistry();
        UUID characterId = UUID.randomUUID();
        registry.createCharacter(characterId, player, "Keeper");
        registry.setAffinity(characterId, Sin.GLUTTONY, 50);
        registry.unlock(characterId, Sin.GLUTTONY, "gluttony.tier1");
        var restored = SinbearerRegistry.restore(registry.snapshot());
        assertEquals(registry.snapshot(), restored.snapshot());
        assertEquals(registry.progressionOf(characterId), restored.progressionOf(characterId));
        assertFalse(restored.dirty());
        assertTrue(restored.unlock(characterId, Sin.GLUTTONY, "gluttony.tier2"));
        assertTrue(restored.dirty());
    }

    @Test void archiveRejectsIncoherentProgressions() {
        UUID characterId = UUID.randomUUID();
        var character = new Character(characterId, player, "Keeper");
        var unlocked = SinProgression.empty().withUnlocked(Sin.WRATH, "wrath.tier1", 1);
        assertThrows(IllegalArgumentException.class, () -> new SinbearerArchive(List.of(character), List.of(), List.of(),
            Map.of(), Map.of(UUID.randomUUID(), unlocked)));
        var futureRevision = new SinProgression(Map.of(Sin.WRATH, Set.of("wrath.tier1")), Map.of(Sin.WRATH, 99));
        assertThrows(IllegalArgumentException.class, () -> new SinbearerArchive(List.of(character), List.of(), List.of(),
            Map.of(), Map.of(characterId, futureRevision)));
        var unknownAbility = SinProgression.empty().withUnlocked(Sin.WRATH, "wrath.tier9", 1);
        assertThrows(IllegalArgumentException.class, () -> new SinbearerArchive(List.of(character), List.of(), List.of(),
            Map.of(), Map.of(characterId, unknownAbility)));
    }
}
