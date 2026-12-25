package dev.nihil.divineorder;

import dev.nihil.divineorder.application.ReligionService;
import dev.nihil.divineorder.application.SinbearerRegistry;
import dev.nihil.divineorder.domain.Sin;
import dev.nihil.divineorder.persistence.ReligionStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32C;
import static org.junit.jupiter.api.Assertions.*;

class SinbearerPersistenceTest {
    @TempDir Path temp;
    private final UUID player = UUID.randomUUID(), other = UUID.randomUUID();

    private static byte[] signed(byte[] content) {
        var crc = new CRC32C(); crc.update(content);
        return ByteBuffer.allocate(content.length + 8).put(content).putLong(crc.getValue()).array();
    }
    private static byte[] contentOf(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        return Arrays.copyOf(bytes, bytes.length - 8);
    }
    private SinbearerRegistry registryWithHistory() {
        var registry = new SinbearerRegistry();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        UUID bearerA = UUID.randomUUID(), bearerB = UUID.randomUUID();
        registry.createCharacter(a, player, "First");
        registry.createCharacter(b, other, "Second");
        registry.appoint(bearerA, Sin.WRATH, a, 10);
        registry.markDead(bearerA, 20);
        registry.appoint(bearerB, Sin.WRATH, b, 30);
        return registry;
    }

    @Test void charactersBearersAndHistoryRoundTrip() throws Exception {
        var registry = registryWithHistory();
        var snapshot = new ReligionService.Snapshot(Map.of(), Map.of(),
            dev.nihil.divineorder.domain.InfluenceArchive.empty(),
            dev.nihil.divineorder.domain.ConsequenceArchive.empty(), registry.snapshot());
        var store = new ReligionStore(temp.resolve("data.dat"));
        store.save(snapshot);
        var loaded = store.load();
        assertEquals(snapshot, loaded);
        var restored = SinbearerRegistry.restore(loaded.sinbearers());
        assertEquals(registry.snapshot(), restored.snapshot());
        assertEquals(2, restored.historyFor(Sin.WRATH).size());
        assertTrue(restored.activeFor(Sin.WRATH).isPresent());
        assertFalse(restored.dirty());
    }

    @Test void version4LoadsWithEmptySinbearers() throws Exception {
        var file = temp.resolve("v4.dat");
        var store = new ReligionStore(file);
        var snapshot = new ReligionService.Snapshot(Map.of(), Map.of());
        store.save(snapshot);
        // The empty version 5, 6, 7 and 8 sections are three counts, then one count, then one count, then one count, before the checksum.
        byte[] v4 = Arrays.copyOf(contentOf(file), contentOf(file).length - 24);
        v4[7] = 4;
        Files.write(file, signed(v4));
        assertEquals(snapshot, store.load());
    }

    @Test void version3LoadsWithEmptyConsequencesAndSinbearers() throws Exception {
        var file = temp.resolve("v3.dat");
        var store = new ReligionStore(file);
        var snapshot = new ReligionService.Snapshot(Map.of(), Map.of());
        store.save(snapshot);
        // The empty version 4, 5, 6, 7 and 8 sections together are 28 + 12 + 4 + 4 + 4 bytes, before the checksum.
        byte[] v3 = Arrays.copyOf(contentOf(file), contentOf(file).length - 52);
        v3[7] = 3;
        Files.write(file, signed(v3));
        assertEquals(snapshot, store.load());
    }

    @Test void migrationKeepsTheVersion4File() throws Exception {
        var file = temp.resolve("migrate.dat");
        var store = new ReligionStore(file);
        store.save(new ReligionService.Snapshot(Map.of(), Map.of()));
        byte[] v4 = Arrays.copyOf(contentOf(file), contentOf(file).length - 24);
        v4[7] = 4;
        byte[] crafted = signed(v4);
        Files.write(file, crafted);
        var loaded = store.load();
        store.save(loaded);
        assertArrayEquals(crafted, Files.readAllBytes(temp.resolve("migrate.dat.v4")));
        assertEquals(loaded, store.load());
    }

    @Test void unknownSinFailsClosed() throws Exception {
        var file = temp.resolve("bad.dat");
        var store = new ReligionStore(file);
        var snapshot = new ReligionService.Snapshot(Map.of(), Map.of(),
            dev.nihil.divineorder.domain.InfluenceArchive.empty(),
            dev.nihil.divineorder.domain.ConsequenceArchive.empty(), registryWithHistory().snapshot());
        store.save(snapshot);
        byte[] content = contentOf(file);
        int at = new String(content, StandardCharsets.ISO_8859_1).indexOf("wrath");
        assertTrue(at > 0);
        content[at] = 'x';
        byte[] broken = signed(content);
        Files.write(file, broken);
        assertThrows(IOException.class, store::load);
        assertArrayEquals(broken, Files.readAllBytes(file));
    }
}
