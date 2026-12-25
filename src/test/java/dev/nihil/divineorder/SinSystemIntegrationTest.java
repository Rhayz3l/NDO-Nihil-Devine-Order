package dev.nihil.divineorder;

import dev.nihil.divineorder.application.ReligionService;
import dev.nihil.divineorder.application.SinbearerRegistry;
import dev.nihil.divineorder.domain.Sin;
import dev.nihil.divineorder.persistence.ReligionStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Whole-system check: every sin register of Blocks 1-4 populated in one world state, saved through the real store,
 * loaded back and restored into a registry, then saved again with the same result.
 */
class SinSystemIntegrationTest {
    @TempDir Path temp;
    private final UUID firstPlayer = UUID.randomUUID();
    private final UUID secondPlayer = UUID.randomUUID();

    private ReligionService.Snapshot snapshotOf(SinbearerRegistry registry) {
        return new ReligionService.Snapshot(Map.of(), Map.of(),
            dev.nihil.divineorder.domain.InfluenceArchive.empty(),
            dev.nihil.divineorder.domain.ConsequenceArchive.empty(), registry.snapshot());
    }

    @Test void allSinRegistersSurviveOneSaveLoadRestoreCycle() throws Exception {
        var registry = new SinbearerRegistry();
        UUID formerWrath = UUID.randomUUID();
        UUID wrathSuccessor = UUID.randomUUID();
        UUID formerEnvy = UUID.randomUUID();
        UUID prideBearerCharacter = UUID.randomUUID();
        UUID candidate = UUID.randomUUID();
        UUID firstWrathBearer = UUID.randomUUID();
        UUID secondWrathBearer = UUID.randomUUID();
        UUID envyBearer = UUID.randomUUID();
        UUID prideBearer = UUID.randomUUID();
        registry.createCharacter(formerWrath, firstPlayer, "Former Wrath");
        registry.createCharacter(wrathSuccessor, firstPlayer, "Wrath Successor");
        registry.createCharacter(formerEnvy, firstPlayer, "Former Envy");
        registry.createCharacter(prideBearerCharacter, firstPlayer, "Pride Bearer");
        registry.createCharacter(candidate, secondPlayer, "Candidate");
        assertTrue(registry.appoint(firstWrathBearer, Sin.WRATH, formerWrath, 1));
        assertTrue(registry.markDead(firstWrathBearer, 2));
        assertTrue(registry.appoint(secondWrathBearer, Sin.WRATH, wrathSuccessor, 3));
        assertTrue(registry.appoint(envyBearer, Sin.ENVY, formerEnvy, 4));
        assertTrue(registry.markDead(envyBearer, 5));
        assertTrue(registry.setAffinity(wrathSuccessor, Sin.WRATH, 33));
        assertTrue(registry.setAffinity(candidate, Sin.ENVY, 80));
        assertTrue(registry.unlock(candidate, Sin.ENVY, "envy.tier1"));
        assertTrue(registry.setAffinity(candidate, Sin.WRATH, 75));
        assertTrue(registry.unlock(candidate, Sin.WRATH, "wrath.tier1"));
        assertTrue(registry.convert(candidate, Sin.ENVY, 6));
        assertTrue(registry.unlock(candidate, Sin.ENVY, "envy.tier2"));
        assertTrue(registry.appoint(prideBearer, Sin.PRIDE, prideBearerCharacter, 7));

        var snapshot = snapshotOf(registry);
        var firstStore = new ReligionStore(temp.resolve("world.dat"));
        firstStore.save(snapshot);
        var loaded = firstStore.load();
        assertEquals(snapshot, loaded);
        var restored = SinbearerRegistry.restore(loaded.sinbearers());
        assertEquals(registry.snapshot(), restored.snapshot());
        assertFalse(restored.dirty());
        assertEquals(4, restored.charactersOf(firstPlayer).size());
        assertEquals(1, restored.charactersOf(secondPlayer).size());
        assertEquals(secondWrathBearer, restored.activeFor(Sin.WRATH).orElseThrow().id());
        assertEquals(prideBearer, restored.activeFor(Sin.PRIDE).orElseThrow().id());
        assertTrue(restored.activeFor(Sin.ENVY).isEmpty());
        assertEquals(4, restored.history().size());
        assertEquals(2, restored.historyFor(Sin.WRATH).size());
        assertEquals(firstWrathBearer, restored.historyFor(Sin.WRATH).get(1).previous());
        assertEquals(Optional.of(33), restored.bearerAffinity(secondWrathBearer));
        var progression = restored.progressionOf(candidate).orElseThrow();
        assertEquals(Set.of("envy.tier1", "envy.tier2"), progression.unlocked(Sin.ENVY));
        assertTrue(progression.unlocked(Sin.WRATH).isEmpty());
        assertEquals(1, progression.revision(Sin.ENVY));
        assertEquals(0, progression.revision(Sin.WRATH));
        var conversion = restored.conversionOf(candidate).orElseThrow();
        assertEquals(Sin.ENVY, conversion.sin());
        assertEquals(envyBearer, conversion.deceasedBearer());
        assertEquals(6, conversion.tick());
        assertEquals(Optional.of(Sin.ENVY), restored.strongestSin(candidate));
        assertFalse(restored.canUnlock(candidate, Sin.WRATH, "wrath.tier1"));

        var secondStore = new ReligionStore(temp.resolve("world2.dat"));
        secondStore.save(snapshotOf(restored));
        assertEquals(snapshot, secondStore.load());
    }
}
