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

class SinConversionPersistenceTest {
    @TempDir Path temp;
    private final UUID player = UUID.randomUUID();
    private final UUID otherPlayer = UUID.randomUUID();

    private static byte[] signed(byte[] content) {
        var crc = new CRC32C(); crc.update(content);
        return ByteBuffer.allocate(content.length + 8).put(content).putLong(crc.getValue()).array();
    }
    private static byte[] contentOf(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        return Arrays.copyOf(bytes, bytes.length - 8);
    }
    private SinbearerRegistry registryWithConversion() {
        var registry = new SinbearerRegistry();
        UUID bearerCharacter = UUID.randomUUID();
        UUID bearerId = UUID.randomUUID();
        UUID candidate = UUID.randomUUID();
        registry.createCharacter(bearerCharacter, player, "Former");
        registry.createCharacter(candidate, otherPlayer, "Candidate");
        registry.appoint(bearerId, Sin.WRATH, bearerCharacter, 10);
        registry.markDead(bearerId, 20);
        registry.setAffinity(candidate, Sin.WRATH, 75);
        registry.unlock(candidate, Sin.WRATH, "wrath.tier1");
        registry.setAffinity(candidate, Sin.ENVY, 20);
        registry.unlock(candidate, Sin.ENVY, "envy.tier1");
        registry.convert(candidate, Sin.WRATH, 25);
        return registry;
    }
    private ReligionService.Snapshot snapshotOf(SinbearerRegistry registry) {
        return new ReligionService.Snapshot(Map.of(), Map.of(),
            dev.nihil.divineorder.domain.InfluenceArchive.empty(),
            dev.nihil.divineorder.domain.ConsequenceArchive.empty(), registry.snapshot());
    }

    @Test void conversionRoundTripsWithItsConsequences() throws Exception {
        var registry = registryWithConversion();
        var snapshot = snapshotOf(registry);
        var store = new ReligionStore(temp.resolve("data.dat"));
        store.save(snapshot);
        var loaded = store.load();
        assertEquals(snapshot, loaded);
        var restored = SinbearerRegistry.restore(loaded.sinbearers());
        UUID candidate = restored.charactersOf(otherPlayer).getFirst().id();
        var conversion = restored.conversionOf(candidate).orElseThrow();
        assertEquals(Sin.WRATH, conversion.sin());
        assertEquals(25, conversion.tick());
        var progression = restored.progressionOf(candidate).orElseThrow();
        assertEquals(Set.of("wrath.tier1"), progression.unlocked(Sin.WRATH));
        assertTrue(progression.unlocked(Sin.ENVY).isEmpty());
        assertFalse(restored.canUnlock(candidate, Sin.ENVY, "envy.tier1"));
        assertFalse(restored.convert(candidate, Sin.ENVY, 40));
        assertFalse(restored.dirty());
    }

    @Test void version7LoadsWithEmptyConversions() throws Exception {
        var file = temp.resolve("v7.dat");
        var store = new ReligionStore(file);
        var empty = new ReligionService.Snapshot(Map.of(), Map.of());
        store.save(empty);
        // An empty version 8 section is one count, before the checksum.
        byte[] v7 = Arrays.copyOf(contentOf(file), contentOf(file).length - 4);
        v7[7] = 7;
        Files.write(file, signed(v7));
        assertEquals(empty, store.load());
        assertTrue(store.load().sinbearers().conversions().isEmpty());
    }

    @Test void migrationKeepsTheVersion7File() throws Exception {
        var file = temp.resolve("migrate.dat");
        var store = new ReligionStore(file);
        store.save(new ReligionService.Snapshot(Map.of(), Map.of()));
        byte[] v7 = Arrays.copyOf(contentOf(file), contentOf(file).length - 4);
        v7[7] = 7;
        byte[] crafted = signed(v7);
        Files.write(file, crafted);
        var loaded = store.load();
        store.save(loaded);
        assertArrayEquals(crafted, Files.readAllBytes(temp.resolve("migrate.dat.v7")));
        assertEquals(loaded, store.load());
    }

    @Test void truncatedConversionSectionFailsClosed() throws Exception {
        var file = temp.resolve("bad.dat");
        var store = new ReligionStore(file);
        store.save(snapshotOf(registryWithConversion()));
        byte[] content = contentOf(file);
        byte[] broken = signed(Arrays.copyOf(content, content.length - 3));
        Files.write(file, broken);
        assertThrows(IOException.class, store::load);
        assertArrayEquals(broken, Files.readAllBytes(file));
    }
}
