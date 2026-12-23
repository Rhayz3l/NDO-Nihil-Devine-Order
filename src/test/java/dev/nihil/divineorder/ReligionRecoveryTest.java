package dev.nihil.divineorder;

import dev.nihil.divineorder.application.ReligionService;
import dev.nihil.divineorder.domain.Divinity;
import dev.nihil.divineorder.domain.Religion.Village;
import dev.nihil.divineorder.persistence.ReligionStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.*;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class ReligionRecoveryTest {
    @TempDir Path temp;
    final UUID player = UUID.randomUUID();
    final Village village = new Village("minecraft:overworld", 123);
    private ReligionService populated() {
        var s = new ReligionService();
        s.affiliate(player, Divinity.ELOAH);
        for (int i = 0; i < 10; i++) assertTrue(s.pray(player, 1200L * i));
        assertTrue(s.consecrate(village, player));
        assertTrue(s.contribute(village, player, 0));
        return s;
    }
    @Test void corruptMainRecoversAndNextSavePreservesBackup() throws Exception {
        Path main = temp.resolve("data.dat"), bak = temp.resolve("data.dat.bak");
        var store = new ReligionStore(main);
        var s = populated();
        store.save(s.snapshot());
        assertFalse(Files.exists(bak));
        var good = s.snapshot();
        s.affiliate(player, Divinity.TET);
        store.save(s.snapshot());
        assertEquals(good, new ReligionStore(bak).load());
        byte[] backup = Files.readAllBytes(bak);
        byte[] bad = Files.readAllBytes(main); bad[15] ^= 1; Files.write(main, bad);
        assertEquals(good, store.load());
        assertTrue(store.recoveryPending());
        assertArrayEquals(backup, Files.readAllBytes(bak));
        var recovered = ReligionService.restore(store.load());
        recovered.affiliate(player, Divinity.TYCHE);
        store.save(recovered.snapshot());
        assertFalse(store.recoveryPending());
        assertEquals(recovered.snapshot(), store.load());
        assertEquals(good.villages(), store.load().villages());
        assertArrayEquals(backup, Files.readAllBytes(bak));
        try (var files = Files.list(temp)) {
            var rejected = files.filter(p -> p.getFileName().toString().startsWith("data.dat.rejected-")).toList();
            assertEquals(1, rejected.size());
            assertArrayEquals(bad, Files.readAllBytes(rejected.getFirst()));
        }
    }
    @Test void missingMainRecoversWithoutRotatingBackup() throws Exception {
        Path main = temp.resolve("data.dat"), bak = temp.resolve("data.dat.bak");
        var store = new ReligionStore(main); var s = populated();
        store.save(s.snapshot()); store.save(s.snapshot());
        byte[] backup = Files.readAllBytes(bak); Files.delete(main);
        assertEquals(s.snapshot(), store.load());
        assertTrue(store.recoveryPending());
        store.save(store.load());
        assertFalse(store.recoveryPending());
        assertEquals(s.snapshot(), store.load());
        assertArrayEquals(backup, Files.readAllBytes(bak));
    }
    @Test void invalidPairAndIncompatibleVersionNeverGetOverwritten() throws Exception {
        Path main = temp.resolve("data.dat"), bak = temp.resolve("data.dat.bak");
        var store = new ReligionStore(main); var s = populated();
        store.save(s.snapshot()); store.save(s.snapshot());
        byte[] invalid = Files.readAllBytes(main); invalid[7] = 99;
        Files.write(main, invalid);
        assertEquals(s.snapshot(), store.load());
        Files.write(bak, new byte[] {1, 2, 3});
        byte[] badBackup = Files.readAllBytes(bak);
        assertThrows(IOException.class, store::load);
        assertThrows(IOException.class, () -> store.save(s.snapshot()));
        assertArrayEquals(invalid, Files.readAllBytes(main));
        assertArrayEquals(badBackup, Files.readAllBytes(bak));
        Files.delete(main);
        assertThrows(IOException.class, store::load);
        assertThrows(IOException.class, () -> store.save(s.snapshot()));
        assertFalse(Files.exists(main));
    }
    @Test void rejectsFutureVersionEvenWithValidChecksum() throws Exception {
        Path main = temp.resolve("future.dat");
        var store = new ReligionStore(main);
        store.save(populated().snapshot());
        byte[] bytes = Files.readAllBytes(main);
        bytes[7] = 99;
        var crc = new java.util.zip.CRC32C();
        crc.update(bytes, 0, bytes.length - 8);
        java.nio.ByteBuffer.wrap(bytes, bytes.length - 8, 8).putLong(crc.getValue());
        Files.write(main, bytes);
        assertThrows(IOException.class, store::load);
        assertThrows(IOException.class, () -> store.save(populated().snapshot()));
        assertArrayEquals(bytes, Files.readAllBytes(main));
    }
}
