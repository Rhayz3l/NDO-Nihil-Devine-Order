package dev.nihil.divineorder;

import dev.nihil.divineorder.application.*;
import dev.nihil.divineorder.application.DivineInfluenceService.ClaimContext;
import dev.nihil.divineorder.domain.*;
import dev.nihil.divineorder.domain.DivineOpportunity.*;
import dev.nihil.divineorder.domain.Religion.Player;
import dev.nihil.divineorder.domain.Religion.Village;
import dev.nihil.divineorder.persistence.ReligionStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32C;
import static org.junit.jupiter.api.Assertions.*;

class ConsequencePersistenceTest {
    @TempDir Path temp;
    private final UUID id = UUID.randomUUID();
    private final Village village = new Village("minecraft:overworld", 42);
    private final Area area = new Area("minecraft:overworld", 0, 0);
    private static byte[] signed(byte[] content) {
        var crc = new CRC32C(); crc.update(content);
        return ByteBuffer.allocate(content.length + 8).put(content).putLong(crc.getValue()).array();
    }
    /** Exact layout written by NDO 0.1.0. */
    private byte[] version2() throws IOException {
        var buffer = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(buffer)) {
            out.writeInt(0x4E444F31); out.writeInt(2); out.writeInt(1);
            out.writeLong(id.getMostSignificantBits()); out.writeLong(id.getLeastSignificantBits());
            out.writeInt(320); out.writeUTF("AETHON"); out.writeLong(4000); out.writeLong(3000);
            for (var d : Divinity.values()) out.writeInt(d == Divinity.AETHON ? 61 : -5);
            out.writeInt(1); out.writeUTF(village.dimension()); out.writeLong(village.origin()); out.writeUTF("TET");
            out.writeLong(id.getMostSignificantBits()); out.writeLong(id.getLeastSignificantBits());
            for (var d : Divinity.values()) out.writeInt(d == Divinity.TET ? 70 : 10);
        }
        return signed(buffer.toByteArray());
    }
    private DivineInfluenceService influenceWithIncident() {
        var service = new DivineInfluenceService();
        var o = service.open(new PrayerContext(id, Divinity.ELOAH, area, Hand.MAIN, 100), Player.fresh().affiliate(Divinity.ELOAH).pray(100)).orElseThrow();
        var crop = new Candidate(ManifestationType.ELOAH_CROP_GROWTH, new BlockTarget(0, 64, 0), 0);
        service.select(o.id(), List.of(crop), 100);
        var attempt = service.claim(o.id(), new ClaimContext(id, Divinity.ELOAH, area.dimension(), crop.target()), 100).orElseThrow().attemptId();
        service.start(o.id(), attempt, 100);
        service.finish(o.id(), attempt, Outcome.UNCERTAIN, 100);
        service.enableArea(area, true);
        return service;
    }
    private FaithConsequenceService consequences() {
        var service = new FaithConsequenceService();
        var site = new DivineEvent.Site("minecraft:overworld", 1, 70, -3);
        var god = new Player(300, Divinity.ERIS, Map.of(Divinity.ERIS, 60), -1);
        service.prayed(id, god, site, 100);
        service.affiliated(id, god, Divinity.PTAH, site, 100);
        service.consecrated(id, village, Divinity.PTAH, site, 100);
        for (int i = 0; i < 30; i++) service.offered(id, village, Divinity.ERIS, Divinity.PTAH, Divinity.PTAH, site, 100);
        assertEquals(2, service.events(100).size());
        return service;
    }
    @Test void completeSnapshotRoundTripsAndRestores() throws Exception {
        var religion = new ReligionService(); religion.affiliate(id, Divinity.PTAH);
        var snapshot = new ReligionService.Snapshot(religion.snapshot().players(), Map.of(), influenceWithIncident().snapshot(120), consequences().snapshot(120));
        var store = new ReligionStore(temp.resolve("data.dat"));
        store.save(snapshot);
        var loaded = store.load();
        assertEquals(snapshot, loaded);
        var restored = FaithConsequenceService.restore(loaded.consequences(), 120);
        assertTrue(restored.has(id, MarkType.CURSE_ERIS, 120));
        assertEquals(-32, restored.relation(Divinity.ERIS, Divinity.PTAH, 120));
        assertEquals(2, restored.events(120).size());
        var influence = DivineInfluenceService.restore(loaded.influence(), 120);
        assertEquals(1, influence.incidents().size()); assertTrue(influence.areaEnabled(area));
        assertEquals(1, influence.acknowledgeIncidents()); assertTrue(influence.incidents().isEmpty()); assertTrue(influence.dirty());
    }
    @Test void baselineVersion2MigratesWithEmptyRegisters() throws Exception {
        var file = temp.resolve("baseline.dat"); byte[] original = version2();
        Files.write(file, original);
        var store = new ReligionStore(file); var loaded = store.load();
        var player = loaded.players().get(id);
        assertEquals(320, player.faith()); assertEquals(61, player.affinities().get(Divinity.AETHON));
        assertEquals(4000, player.lastPrayer()); assertEquals(3000, player.lastContribution());
        assertEquals(70, loaded.villages().get(village).support().get(Divinity.TET));
        assertEquals(InfluenceArchive.empty(), loaded.influence()); assertEquals(ConsequenceArchive.empty(), loaded.consequences());
        assertArrayEquals(original, Files.readAllBytes(file));
        store.save(loaded);
        assertEquals(loaded, store.load());
        // The untouched 0.1.0 file is the backup of the first migrated save.
        assertArrayEquals(original, Files.readAllBytes(temp.resolve("baseline.dat.bak")));
        // The second save replaces the backup. The copy for a return to 0.1.0 is written once and stays.
        store.save(loaded);
        assertFalse(Arrays.equals(original, Files.readAllBytes(temp.resolve("baseline.dat.bak"))));
        assertArrayEquals(original, Files.readAllBytes(temp.resolve("baseline.dat.v2")));
        assertTrue(Files.notExists(temp.resolve("baseline.dat.v4")));
        // An empty archive restores at the current time instead of being read as a rewind.
        assertFalse(FaithConsequenceService.restore(loaded.consequences(), 5000).dirty());
    }
    /** The main file of 0.1.0 is damaged or missing, and only its backup is left. Two saves must not consume it. */
    @Test void anOlderBackupSurvivesTheRecovery() throws Exception {
        for (boolean damaged : new boolean[] {true, false}) {
            var name = "recovered" + damaged + ".dat"; var file = temp.resolve(name);
            byte[] original = version2(), broken = original.clone(); broken[40]++;
            if (damaged) Files.write(file, broken);
            Files.write(temp.resolve(name + ".bak"), original);
            var store = new ReligionStore(file); var loaded = store.load();
            assertTrue(store.recoveryPending()); assertEquals(320, loaded.players().get(id).faith());
            store.save(loaded); store.save(loaded);
            assertEquals(loaded, new ReligionStore(file).load());
            assertArrayEquals(original, Files.readAllBytes(temp.resolve(name + ".v2")));
            try (var files = Files.list(temp)) {
                var rejected = files.filter(p -> p.getFileName().toString().startsWith(name + ".rejected-")).toList();
                assertEquals(damaged ? 1 : 0, rejected.size());
                if (damaged) assertArrayEquals(broken, Files.readAllBytes(rejected.get(0)));
            }
        }
    }
    /** After a return to 0.1.0 the world migrates again. The copy of the first migration stays as it was. */
    @Test void aSecondMigrationKeepsBothCopies() throws Exception {
        var file = temp.resolve("twice.dat"); var store = new ReligionStore(file);
        byte[] first = version2(); Files.write(file, first);
        store.save(store.load());
        byte[] second = Arrays.copyOf(first, first.length - 8); second[31]++;
        second = signed(second);
        for (int i = 0; i < 2; i++) { Files.write(file, second); store.save(store.load()); }
        assertEquals(321, store.load().players().get(id).faith());
        assertArrayEquals(first, Files.readAllBytes(temp.resolve("twice.dat.v2")));
        assertArrayEquals(second, Files.readAllBytes(temp.resolve("twice.dat.v2-2")));
        // The same content is not kept a third time.
        assertTrue(Files.notExists(temp.resolve("twice.dat.v2-3")));
    }
    @Test void version3KeepsInfluenceAndStartsWithoutConsequences() throws Exception {
        var file = temp.resolve("v3.dat"); var store = new ReligionStore(file);
        var snapshot = new ReligionService.Snapshot(Map.of(id, Player.fresh()), Map.of(), influenceWithIncident().snapshot(120));
        store.save(snapshot);
        byte[] bytes = Files.readAllBytes(file);
        // The empty version 4, 5, 6, 7 and 8 sections are one long with five counts, then three counts, then one count, then one count, then one count, before the checksum.
        byte[] v3 = Arrays.copyOf(bytes, bytes.length - 8 - 52); v3[7] = 3;
        Files.write(file, signed(v3));
        assertEquals(snapshot, store.load());
    }
    @Test void invalidConsequencesFailClosed() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> new DivineMark(MarkType.CURSE_TET, 0, DivineMark.MAX_DURATION + 1));
        assertThrows(IllegalArgumentException.class, () -> new ConsequenceArchive(0, Map.of(id, Map.of(Divinity.TET,
            new DivineMark(MarkType.CURSE_ERIS, 0, 10))), Map.of(), Map.of(), List.of(), Map.of()));
        assertThrows(IllegalArgumentException.class, () -> new ConsequenceArchive(5, Map.of(id, Map.of(Divinity.TET,
            new DivineMark(MarkType.CURSE_TET, 6, 10))), Map.of(), Map.of(), List.of(), Map.of()));
        var file = temp.resolve("bad.dat"); var store = new ReligionStore(file);
        store.save(new ReligionService.Snapshot(Map.of(), Map.of(), InfluenceArchive.empty(), consequences().snapshot(120)));
        byte[] bytes = Files.readAllBytes(file);
        int at = new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1).indexOf("nihil:curse_eris");
        assertTrue(at > 0);
        byte[] unknown = Arrays.copyOf(bytes, bytes.length - 8); unknown[at + 6] = 'x';
        byte[] signed = signed(unknown);
        Files.write(file, signed);
        // A valid checksum with an unknown identifier is still refused and preserved.
        assertThrows(IOException.class, store::load);
        assertThrows(IOException.class, () -> store.save(new ReligionService().snapshot()));
        assertArrayEquals(signed, Files.readAllBytes(file));
    }
    @Test void intactFutureVersionBlocksEvenWithReadableBackup() throws Exception {
        var file = temp.resolve("future.dat"); var backup = temp.resolve("future.dat.bak");
        var store = new ReligionStore(file); var snapshot = new ReligionService().snapshot();
        store.save(snapshot); store.save(snapshot);
        byte[] bytes = Files.readAllBytes(file); byte[] future = Arrays.copyOf(bytes, bytes.length - 8); future[7] = 99;
        byte[] signed = signed(future), good = Files.readAllBytes(backup);
        Files.write(file, signed);
        assertThrows(IOException.class, store::load);
        assertThrows(IOException.class, () -> store.save(snapshot));
        assertArrayEquals(signed, Files.readAllBytes(file)); assertArrayEquals(good, Files.readAllBytes(backup));
    }
}
