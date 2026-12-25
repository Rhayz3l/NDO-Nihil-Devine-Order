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

class SinAffinityPersistenceTest {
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
    private SinbearerRegistry registryWithAffinities() {
        var registry = new SinbearerRegistry();
        UUID characterId = UUID.randomUUID();
        UUID bearerId = UUID.randomUUID();
        registry.createCharacter(characterId, player, "Bearer");
        registry.adjustAffinity(characterId, Sin.WRATH, 42);
        registry.adjustAffinity(characterId, Sin.SLOTH, -7);
        registry.appoint(bearerId, Sin.WRATH, characterId, 10);
        return registry;
    }
    private ReligionService.Snapshot snapshotOf(SinbearerRegistry registry) {
        return new ReligionService.Snapshot(Map.of(), Map.of(),
            dev.nihil.divineorder.domain.InfluenceArchive.empty(),
            dev.nihil.divineorder.domain.ConsequenceArchive.empty(), registry.snapshot());
    }

    @Test void affinitiesRoundTrip() throws Exception {
        var registry = registryWithAffinities();
        var snapshot = snapshotOf(registry);
        var store = new ReligionStore(temp.resolve("data.dat"));
        store.save(snapshot);
        var loaded = store.load();
        assertEquals(snapshot, loaded);
        var restored = SinbearerRegistry.restore(loaded.sinbearers());
        assertEquals(registry.snapshot(), restored.snapshot());
        UUID characterId = restored.charactersOf(player).getFirst().id();
        assertEquals(registry.affinitiesOf(characterId), restored.affinitiesOf(characterId));
        assertEquals(Optional.of(42), restored.bearerAffinity(restored.activeFor(Sin.WRATH).orElseThrow().id()));
        assertEquals(Optional.of(Sin.WRATH), restored.strongestSin(characterId));
        assertFalse(restored.dirty());
    }

    @Test void version5LoadsWithEmptyAffinities() throws Exception {
        var file = temp.resolve("v5.dat");
        var store = new ReligionStore(file);
        var empty = new ReligionService.Snapshot(Map.of(), Map.of());
        store.save(empty);
        // The empty version 6, 7 and 8 sections are one count, then one count, then one count, before the checksum.
        byte[] v5 = Arrays.copyOf(contentOf(file), contentOf(file).length - 12);
        v5[7] = 5;
        Files.write(file, signed(v5));
        assertEquals(empty, store.load());
        assertTrue(store.load().sinbearers().affinities().isEmpty());
    }

    @Test void migrationKeepsTheVersion5File() throws Exception {
        var file = temp.resolve("migrate.dat");
        var store = new ReligionStore(file);
        store.save(new ReligionService.Snapshot(Map.of(), Map.of()));
        byte[] v5 = Arrays.copyOf(contentOf(file), contentOf(file).length - 12);
        v5[7] = 5;
        byte[] crafted = signed(v5);
        Files.write(file, crafted);
        var loaded = store.load();
        store.save(loaded);
        assertArrayEquals(crafted, Files.readAllBytes(temp.resolve("migrate.dat.v5")));
        assertEquals(loaded, store.load());
    }

    @Test void brokenAffinitySectionFailsClosed() throws Exception {
        var file = temp.resolve("bad.dat");
        var store = new ReligionStore(file);
        store.save(snapshotOf(registryWithAffinities()));
        byte[] content = contentOf(file);
        // The version 6 section ends the content: its count sits before the single entry (uuid + seven ints).
        int countAt = content.length - 4 - (16 + 7 * 4);
        ByteBuffer.wrap(content).putInt(countAt, 2);
        byte[] broken = signed(content);
        Files.write(file, broken);
        assertThrows(IOException.class, store::load);
        assertArrayEquals(broken, Files.readAllBytes(file));
    }
}
