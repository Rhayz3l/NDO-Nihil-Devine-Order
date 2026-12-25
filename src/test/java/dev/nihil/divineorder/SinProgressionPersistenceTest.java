package dev.nihil.divineorder;

import dev.nihil.divineorder.application.ReligionService;
import dev.nihil.divineorder.application.SinbearerRegistry;
import dev.nihil.divineorder.domain.Sin;
import dev.nihil.divineorder.persistence.ReligionStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32C;
import static org.junit.jupiter.api.Assertions.*;

class SinProgressionPersistenceTest {
    @TempDir Path temp;
    private final UUID player = UUID.randomUUID();

    private static byte[] signed(byte[] content) {
        var crc = new CRC32C(); crc.update(content);
        return ByteBuffer.allocate(content.length + 8).put(content).putLong(crc.getValue()).array();
    }
    private static byte[] contentOf(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        return Arrays.copyOf(bytes, bytes.length - 8);
    }
    private SinbearerRegistry registryWithProgression() {
        var registry = new SinbearerRegistry();
        UUID characterId = UUID.randomUUID();
        registry.createCharacter(characterId, player, "Bearer");
        registry.setAffinity(characterId, Sin.WRATH, 80);
        registry.unlock(characterId, Sin.WRATH, "wrath.tier1");
        registry.unlock(characterId, Sin.WRATH, "wrath.tier2");
        registry.setAffinity(characterId, Sin.ENVY, 20);
        registry.unlock(characterId, Sin.ENVY, "envy.tier1");
        return registry;
    }
    private ReligionService.Snapshot snapshotOf(SinbearerRegistry registry) {
        return new ReligionService.Snapshot(Map.of(), Map.of(),
            dev.nihil.divineorder.domain.InfluenceArchive.empty(),
            dev.nihil.divineorder.domain.ConsequenceArchive.empty(), registry.snapshot());
    }

    @Test void progressionRoundTripsWithItsRevision() throws Exception {
        var registry = registryWithProgression();
        var snapshot = snapshotOf(registry);
        var store = new ReligionStore(temp.resolve("data.dat"));
        store.save(snapshot);
        var loaded = store.load();
        assertEquals(snapshot, loaded);
        var restored = SinbearerRegistry.restore(loaded.sinbearers());
        UUID characterId = restored.charactersOf(player).getFirst().id();
        assertEquals(registry.progressionOf(characterId), restored.progressionOf(characterId));
        var progression = restored.progressionOf(characterId).orElseThrow();
        assertEquals(Set.of("wrath.tier1", "wrath.tier2"), progression.unlocked(Sin.WRATH));
        assertEquals(Set.of("envy.tier1"), progression.unlocked(Sin.ENVY));
        assertEquals(1, progression.revision(Sin.WRATH));
        assertEquals(1, progression.revision(Sin.ENVY));
        assertEquals(0, progression.revision(Sin.PRIDE));
        assertEquals(Optional.of(1), restored.progressionRevision(characterId, Sin.WRATH));
        assertFalse(restored.dirty());
    }

    @Test void version6LoadsWithEmptyProgressions() throws Exception {
        var file = temp.resolve("v6.dat");
        var store = new ReligionStore(file);
        var empty = new ReligionService.Snapshot(Map.of(), Map.of());
        store.save(empty);
        // The empty version 7 and 8 sections are one count, then one count, before the checksum.
        byte[] v6 = Arrays.copyOf(contentOf(file), contentOf(file).length - 8);
        v6[7] = 6;
        Files.write(file, signed(v6));
        assertEquals(empty, store.load());
        assertTrue(store.load().sinbearers().progressions().isEmpty());
    }

    @Test void migrationKeepsTheVersion6File() throws Exception {
        var file = temp.resolve("migrate.dat");
        var store = new ReligionStore(file);
        store.save(new ReligionService.Snapshot(Map.of(), Map.of()));
        byte[] v6 = Arrays.copyOf(contentOf(file), contentOf(file).length - 8);
        v6[7] = 6;
        byte[] crafted = signed(v6);
        Files.write(file, crafted);
        var loaded = store.load();
        store.save(loaded);
        assertArrayEquals(crafted, Files.readAllBytes(temp.resolve("migrate.dat.v6")));
        assertEquals(loaded, store.load());
    }

    @Test void truncatedProgressionSectionFailsClosed() throws Exception {
        var file = temp.resolve("bad.dat");
        var store = new ReligionStore(file);
        store.save(snapshotOf(registryWithProgression()));
        byte[] content = contentOf(file);
        byte[] broken = signed(Arrays.copyOf(content, content.length - 3));
        Files.write(file, broken);
        assertThrows(IOException.class, store::load);
        assertArrayEquals(broken, Files.readAllBytes(file));
    }
}
