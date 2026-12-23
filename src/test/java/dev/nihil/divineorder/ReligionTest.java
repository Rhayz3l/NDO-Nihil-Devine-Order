package dev.nihil.divineorder;

import dev.nihil.divineorder.application.ReligionService;
import dev.nihil.divineorder.domain.Divinity;
import dev.nihil.divineorder.domain.Religion.*;
import dev.nihil.divineorder.persistence.ReligionStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32C;
import static org.junit.jupiter.api.Assertions.*;

class ReligionTest {
    @TempDir Path temp;
    final UUID a = UUID.randomUUID(), b = UUID.randomUUID();
    final Village village = new Village("minecraft:overworld", 42);
    private void earn(ReligionService s, UUID id, Divinity d, int prayers) {
        s.affiliate(id, d);
        for (int i = 0; i < prayers; i++) assertTrue(s.pray(id, 1200L * i));
    }
    @Test void faithAffinityAndRanks() {
        var s = new ReligionService();
        assertFalse(s.pray(a, 0));
        s.affiliate(a, Divinity.ELOAH);
        assertEquals(Rank.INITIATE, s.player(a).rank());
        assertTrue(s.pray(a, 0));
        assertFalse(s.pray(a, 1199));
        for (int i = 1; i < 10; i++) assertTrue(s.pray(a, 1200L * i));
        assertEquals(Rank.DEVOTEE, s.player(a).rank());
        assertTrue(s.attune(a));
        assertEquals(75, s.player(a).faith());
        assertEquals(25, s.player(a).affinities().get(Divinity.ELOAH));
        s.affiliate(a, Divinity.TET);
        assertEquals(0, s.player(a).affinities().get(Divinity.TET));
        assertFalse(s.pray(a, 10800));
        s.affiliate(a, null);
        assertEquals(Rank.UNINITIATED, s.player(a).rank());
        assertFalse(s.attune(a));
        s.affiliate(a, Divinity.ELOAH);
        for (int i = 10; i < 200; i++) s.pray(a, 1200L * i);
        assertEquals(1000, s.player(a).faith());
        assertEquals(100, s.player(a).affinities().get(Divinity.ELOAH));
        assertEquals(Rank.EXEMPLAR, s.player(a).rank());
        assertFalse(s.attune(a));
    }
    @Test void affinityChangesPrayerYieldAndValidation() {
        var p = new Player(100, Divinity.PTAH, Map.of(Divinity.PTAH, 40), -1);
        assertEquals(112, p.pray(0).faith());
        assertThrows(IllegalStateException.class, () -> p.pray(0).pray(1));
        assertThrows(IllegalArgumentException.class, () -> new Player(-1, null, Map.of(), -1));
        assertThrows(IllegalArgumentException.class, () -> new Player(0, null, Map.of(Divinity.TYCHE, 101), -1));
        assertThrows(UnsupportedOperationException.class, () -> p.affinities().put(Divinity.PTAH, 0));
    }
    @Test void villageSupportChangesPatronAndIsolatesPlayers() {
        var s = new ReligionService();
        earn(s, a, Divinity.PTAH, 10);
        assertTrue(s.consecrate(village, a));
        assertEquals(50, s.player(a).faith());
        assertFalse(s.consecrate(village, a));
        earn(s, b, Divinity.ERIS, 10);
        assertTrue(s.contribute(village, b, 0));
        assertFalse(s.contribute(village, b, 1199));
        for (int i = 1; i < 8; i++) assertTrue(s.contribute(village, b, i * 1200L));
        var v = s.village(village).orElseThrow();
        assertEquals(Divinity.ERIS, v.divinity());
        assertEquals(a, v.founder());
        assertEquals(80, v.support().get(Divinity.ERIS));
        assertEquals(50, s.player(a).faith());
        assertEquals(20, s.player(b).faith());
        assertFalse(s.contribute(new Village("minecraft:the_nether", 42), a, 0));
    }
    @Test void supportNormalizationKeepsVillageContestable() {
        var v = new VillageFaith(Divinity.ELOAH, a, Map.of(Divinity.ELOAH, 1000, Divinity.TET, 990));
        var next = v.support(Divinity.TET).support(Divinity.TET).support(Divinity.TET).support(Divinity.TET);
        assertEquals(Divinity.TET, next.divinity());
        assertTrue(next.support().get(Divinity.ELOAH) < 1000);
    }
    @Test void roundTripBackupAndCorruption() throws Exception {
        var s = new ReligionService();
        earn(s, a, Divinity.AETHON, 10);
        assertTrue(s.consecrate(village, a));
        assertTrue(s.contribute(village, a, 0));
        var store = new ReligionStore(temp.resolve("data/religion.dat"));
        assertTrue(store.load().players().isEmpty());
        store.save(s.snapshot());
        var previous = store.load();
        s.affiliate(b, Divinity.TYCHE);
        store.save(s.snapshot());
        assertEquals(s.snapshot(), store.load());
        assertEquals(previous, new ReligionStore(temp.resolve("data/religion.dat.bak")).load());
        assertEquals(s.snapshot(), ReligionService.restore(store.load()).snapshot());
        var file = temp.resolve("data/religion.dat");
        byte[] bytes = Files.readAllBytes(file); bytes[15] ^= 1; Files.write(file, bytes);
        assertEquals(previous, store.load());
    }
    @Test void readsVersionOneWithoutLosingState() throws Exception {
        var file = temp.resolve("old.dat");
        var buf = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(buf)) {
            out.writeInt(0x4E444F31); out.writeInt(1); out.writeInt(1);
            out.writeLong(a.getMostSignificantBits()); out.writeLong(a.getLeastSignificantBits());
            out.writeInt(120); out.writeUTF("ELOAH"); out.writeLong(123);
            for (var d : Divinity.values()) out.writeInt(d == Divinity.ELOAH ? 24 : 0);
            out.writeInt(1); out.writeUTF(village.dimension()); out.writeLong(village.origin());
            out.writeUTF("ELOAH"); out.writeLong(a.getMostSignificantBits()); out.writeLong(a.getLeastSignificantBits());
            var crc = new CRC32C(); crc.update(buf.toByteArray()); out.writeLong(crc.getValue());
        }
        Files.write(file, buf.toByteArray());
        var store = new ReligionStore(file); var snapshot = store.load();
        assertEquals(120, snapshot.players().get(a).faith());
        assertEquals(-1, snapshot.players().get(a).lastContribution());
        assertEquals(50, snapshot.villages().get(village).support().get(Divinity.ELOAH));
        store.save(snapshot); assertEquals(snapshot, store.load());
    }
    @Test void incompatibleAndTruncatedFilesFailClosed() throws Exception {
        var file = temp.resolve("bad.dat"); var store = new ReligionStore(file);
        Files.write(file, new byte[3]); assertThrows(IOException.class, store::load);
        assertThrows(IOException.class, () -> store.save(new ReligionService().snapshot()));
        Files.delete(file);
        store.save(new ReligionService().snapshot());
        byte[] bytes = Files.readAllBytes(file); bytes[7] = 99; Files.write(file, bytes);
        assertThrows(IOException.class, store::load);
        assertArrayEquals(bytes, Files.readAllBytes(file));
    }
}
