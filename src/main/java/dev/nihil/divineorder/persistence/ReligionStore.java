package dev.nihil.divineorder.persistence;

import dev.nihil.divineorder.application.ReligionService.Snapshot;
import dev.nihil.divineorder.domain.Character;
import dev.nihil.divineorder.domain.ConsequenceArchive;
import dev.nihil.divineorder.domain.DivineEvent;
import dev.nihil.divineorder.domain.DivineMark;
import dev.nihil.divineorder.domain.DivineRelations.Pair;
import dev.nihil.divineorder.domain.Divinity;
import dev.nihil.divineorder.domain.InfluenceArchive;
import dev.nihil.divineorder.domain.MarkType;
import dev.nihil.divineorder.domain.Reputation;
import dev.nihil.divineorder.domain.Sin;
import dev.nihil.divineorder.domain.Sinbearer;
import dev.nihil.divineorder.domain.SinAffinities;
import dev.nihil.divineorder.domain.SinConversion;
import dev.nihil.divineorder.domain.SinProgression;
import dev.nihil.divineorder.domain.SinbearerArchive;
import dev.nihil.divineorder.domain.Standing;
import dev.nihil.divineorder.domain.Succession;
import dev.nihil.divineorder.domain.DivineOpportunity.Area;
import dev.nihil.divineorder.domain.DivineOpportunity.Outcome;
import dev.nihil.divineorder.domain.ManifestationType.Category;
import dev.nihil.divineorder.domain.Religion.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32C;
import static java.nio.file.StandardCopyOption.*;
import static java.nio.file.StandardOpenOption.*;

/** Versioned, checksummed world file. Invalid existing data is never replaced with an empty state. */
public final class ReligionStore {
    private static final int MAGIC = 0x4E444F31, VERSION = 8, LIMIT = 1_000_000, MAX_BYTES = 64 * 1024 * 1024;
    private static final class UnsupportedVersion extends IOException {
        UnsupportedVersion(int version) { super("Unsupported religion data version: " + version); }
    }
    private final Path file;
    private boolean recoveryPending;
    public ReligionStore(Path file) { this.file = file.toAbsolutePath().normalize(); }
    public boolean recoveryPending() { return recoveryPending; }
    private Path backup() { return file.resolveSibling(file.getFileName() + ".bak"); }

    /** A missing pair is a new world. Any existing unreadable pair fails closed. */
    public Snapshot load() throws IOException {
        recoveryPending = false;
        boolean mainMissing = Files.notExists(file), backupMissing = Files.notExists(backup());
        if (mainMissing && backupMissing) return new Snapshot(Map.of(), Map.of());
        IOException mainError = null;
        if (!mainMissing) {
            try { return read(file); }
            catch (UnsupportedVersion e) { throw e; }
            catch (IOException e) { mainError = e; }
        }
        try {
            var restored = read(backup());
            recoveryPending = true;
            System.getLogger(ReligionStore.class.getName()).log(System.Logger.Level.WARNING,
                "NDO: recovered religion data from " + backup(), mainError);
            return restored;
        } catch (IOException e) {
            var failure = new IOException("No valid religion data at " + file + " or " + backup(), e);
            if (mainError != null) failure.addSuppressed(mainError);
            throw failure;
        }
    }

    private Snapshot read(Path source) throws IOException {
        long size = Files.size(source);
        if (size < 16 || size > MAX_BYTES) throw new IOException("Invalid religion file size: " + size);
        byte[] bytes = Files.readAllBytes(source);
        var crc = new CRC32C(); crc.update(bytes, 0, bytes.length - 8);
        // A damaged file is recoverable from the backup. Only an intact file can claim a future version.
        if (ByteBuffer.wrap(bytes, bytes.length - 8, 8).getLong() != crc.getValue()) throw new IOException("Religion checksum mismatch");
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            if (in.readInt() != MAGIC) throw new IOException("Invalid religion data magic");
            int version = in.readInt();
            if (version > VERSION) throw new UnsupportedVersion(version);
            if (version < 1) throw new IOException("Invalid religion data version: " + version);
            var players = new HashMap<UUID, Player>();
            int count = count(in);
            for (int i = 0; i < count; i++) {
                UUID id = uuid(in);
                int faith = in.readInt();
                String affiliation = in.readUTF();
                Divinity god = affiliation.isEmpty() ? null : Divinity.valueOf(affiliation);
                long tick = in.readLong();
                long contribution = version >= 2 ? in.readLong() : -1;
                var affinities = new EnumMap<Divinity, Integer>(Divinity.class);
                for (var d : Divinity.values()) affinities.put(d, in.readInt());
                if (players.put(id, new Player(faith, god, affinities, tick, contribution)) != null) throw new IOException("Duplicate player");
            }
            var villages = new HashMap<Village, VillageFaith>();
            count = count(in);
            for (int i = 0; i < count; i++) {
                var key = new Village(in.readUTF(), in.readLong());
                var patron = Divinity.valueOf(in.readUTF());
                var founder = uuid(in);
                var support = new EnumMap<Divinity, Integer>(Divinity.class);
                if (version >= 2) for (var d : Divinity.values()) support.put(d, in.readInt());
                else support.put(patron, 50);
                var value = new VillageFaith(patron, founder, support);
                if (villages.put(key, value) != null) throw new IOException("Duplicate village");
            }
            InfluenceArchive influence = version >= 3 ? readInfluence(in) : InfluenceArchive.empty();
            ConsequenceArchive consequences = version >= 4 ? readConsequences(in) : ConsequenceArchive.empty();
            SinbearerArchive sinbearers = version >= 5 ? readSinbearers(in) : SinbearerArchive.empty();
            Map<UUID, SinAffinities> sinAffinities = version >= 6 ? readSinAffinities(in) : Map.of();
            Map<UUID, SinProgression> sinProgressions = version >= 7 ? readProgressions(in) : Map.of();
            Map<UUID, SinConversion> sinConversions = version >= 8 ? readConversions(in) : Map.of();
            if (version >= 6) sinbearers = new SinbearerArchive(sinbearers.characters(), sinbearers.bearers(), sinbearers.history(), sinAffinities, sinProgressions, sinConversions);
            if (in.available() != 8) throw new IOException("Religion data length mismatch");
            return new Snapshot(players, villages, influence, consequences, sinbearers);
        } catch (IllegalArgumentException ex) { throw new IOException("Invalid religion data", ex); }
    }
    private static Area area(DataInputStream in) throws IOException {
        return new Area(in.readUTF(), in.readInt(), in.readInt());
    }
    private static void area(DataOutputStream out, Area a) throws IOException {
        out.writeUTF(a.dimension()); out.writeInt(a.chunkX()); out.writeInt(a.chunkZ());
    }
    private static InfluenceArchive readInfluence(DataInputStream in) throws IOException {
        long time = in.readLong();
        var history = new HashMap<InfluenceArchive.Relationship, Category>();
        for (int n = count(in); n > 0; n--) {
            var key = new InfluenceArchive.Relationship(uuid(in), Divinity.valueOf(in.readUTF()));
            if (history.put(key, Category.valueOf(in.readUTF())) != null) throw new IOException("Duplicate history");
        }
        var admissions = new HashMap<Area, List<Long>>();
        for (int n = count(in); n > 0; n--) {
            var key = area(in); int length = in.readInt();
            if (length < 0 || length > 4) throw new IOException("Invalid admission count");
            var times = new ArrayList<Long>();
            for (int i = 0; i < length; i++) times.add(in.readLong());
            if (admissions.put(key, times) != null) throw new IOException("Duplicate area");
        }
        var enabled = new HashSet<Area>();
        for (int n = count(in); n > 0; n--) if (!enabled.add(area(in))) throw new IOException("Duplicate permission");
        var incidents = new HashMap<UUID, InfluenceArchive.Incident>();
        for (int n = count(in); n > 0; n--) {
            UUID opportunity = uuid(in), manifestation = uuid(in), attempt = uuid(in);
            var incident = new InfluenceArchive.Incident(opportunity, manifestation, attempt, Outcome.valueOf(in.readUTF()), in.readLong());
            if (incidents.put(attempt, incident) != null) throw new IOException("Duplicate incident");
        }
        return new InfluenceArchive(time, history, admissions, enabled, incidents);
    }
    private static void writeInfluence(DataOutputStream out, InfluenceArchive a) throws IOException {
        if (a.history().size() > LIMIT || a.admissions().size() > LIMIT || a.enabledAreas().size() > LIMIT || a.incidents().size() > LIMIT)
            throw new IOException("Too many influence records");
        out.writeLong(a.gameTime());
        out.writeInt(a.history().size());
        for (var entry : a.history().entrySet()) {
            uuid(out, entry.getKey().player()); out.writeUTF(entry.getKey().divinity().name()); out.writeUTF(entry.getValue().name());
        }
        out.writeInt(a.admissions().size());
        for (var entry : a.admissions().entrySet()) {
            area(out, entry.getKey()); out.writeInt(entry.getValue().size());
            for (long time : entry.getValue()) out.writeLong(time);
        }
        out.writeInt(a.enabledAreas().size());
        for (var a2 : a.enabledAreas()) area(out, a2);
        out.writeInt(a.incidents().size());
        for (var incident : a.incidents().values()) {
            uuid(out, incident.opportunity()); uuid(out, incident.manifestation()); uuid(out, incident.attempt());
            out.writeUTF(incident.outcome().name()); out.writeLong(incident.tick());
        }
    }
    /** Version 4. Marks and events use their namespaced identifiers. */
    private static ConsequenceArchive readConsequences(DataInputStream in) throws IOException {
        long time = in.readLong();
        var marks = new HashMap<UUID, Map<Divinity, DivineMark>>();
        for (int n = count(in); n > 0; n--) {
            UUID player = uuid(in);
            var mark = new DivineMark(MarkType.byId(in.readUTF()), in.readLong(), in.readLong());
            if (marks.computeIfAbsent(player, ignored -> new EnumMap<>(Divinity.class)).put(mark.type().divinity(), mark) != null)
                throw new IOException("Duplicate mark");
        }
        var relations = new HashMap<Pair, Standing>();
        for (int n = count(in); n > 0; n--) {
            var pair = new Pair(Divinity.valueOf(in.readUTF()), Divinity.valueOf(in.readUTF()));
            if (relations.put(pair, new Standing(in.readInt(), in.readLong())) != null) throw new IOException("Duplicate relation");
        }
        var reputation = new HashMap<Reputation.Key, Standing>();
        for (int n = count(in); n > 0; n--) {
            var key = new Reputation.Key(uuid(in), new Village(in.readUTF(), in.readLong()));
            if (reputation.put(key, new Standing(in.readInt(), in.readLong())) != null) throw new IOException("Duplicate reputation");
        }
        var events = new ArrayList<DivineEvent>();
        int length = in.readInt();
        if (length < 0 || length > ConsequenceArchive.MAX_EVENTS) throw new IOException("Invalid event count");
        for (int i = 0; i < length; i++) {
            UUID id = uuid(in); var key = eventKey(in);
            var site = new DivineEvent.Site(in.readUTF(), in.readInt(), in.readInt(), in.readInt());
            events.add(new DivineEvent(id, key.type(), key.divinity(), key.other(), site, in.readLong(), in.readLong()));
        }
        var cooldowns = new HashMap<DivineEvent.Key, Long>();
        for (int n = count(in); n > 0; n--) if (cooldowns.put(eventKey(in), in.readLong()) != null) throw new IOException("Duplicate event cooldown");
        return new ConsequenceArchive(time, marks, relations, reputation, events, cooldowns);
    }
    private static DivineEvent.Key eventKey(DataInputStream in) throws IOException {
        var type = DivineEvent.Type.byId(in.readUTF()); var divinity = Divinity.valueOf(in.readUTF()); String other = in.readUTF();
        return new DivineEvent.Key(type, divinity, other.isEmpty() ? null : Divinity.valueOf(other));
    }
    private static void eventKey(DataOutputStream out, DivineEvent.Key key) throws IOException {
        out.writeUTF(key.type().id()); out.writeUTF(key.divinity().name()); out.writeUTF(key.other() == null ? "" : key.other().name());
    }
    private static void writeConsequences(DataOutputStream out, ConsequenceArchive a) throws IOException {
        int marks = 0;
        for (var values : a.marks().values()) marks += values.size();
        if (marks > LIMIT || a.reputation().size() > LIMIT) throw new IOException("Too many consequence records");
        out.writeLong(a.gameTime());
        out.writeInt(marks);
        for (var entry : a.marks().entrySet()) for (var mark : entry.getValue().values()) {
            uuid(out, entry.getKey()); out.writeUTF(mark.type().id()); out.writeLong(mark.since()); out.writeLong(mark.until());
        }
        out.writeInt(a.relations().size());
        for (var entry : a.relations().entrySet()) {
            out.writeUTF(entry.getKey().first().name()); out.writeUTF(entry.getKey().second().name()); standing(out, entry.getValue());
        }
        out.writeInt(a.reputation().size());
        for (var entry : a.reputation().entrySet()) {
            uuid(out, entry.getKey().player());
            out.writeUTF(entry.getKey().village().dimension()); out.writeLong(entry.getKey().village().origin()); standing(out, entry.getValue());
        }
        out.writeInt(a.events().size());
        for (var event : a.events()) {
            uuid(out, event.id()); eventKey(out, event.key());
            out.writeUTF(event.site().dimension()); out.writeInt(event.site().x()); out.writeInt(event.site().y()); out.writeInt(event.site().z());
            out.writeLong(event.start()); out.writeLong(event.end());
        }
        out.writeInt(a.cooldowns().size());
        for (var entry : a.cooldowns().entrySet()) { eventKey(out, entry.getKey()); out.writeLong(entry.getValue()); }
    }
    /** Version 5. Characters, bearers and their appointments, in appointment order. */
    private static SinbearerArchive readSinbearers(DataInputStream in) throws IOException {
        var characters = new ArrayList<Character>();
        for (int n = count(in); n > 0; n--)
            characters.add(new Character(uuid(in), uuid(in), in.readUTF()));
        var bearers = new ArrayList<Sinbearer>();
        for (int n = count(in); n > 0; n--) {
            UUID id = uuid(in); var sin = Sin.byId(in.readUTF()); UUID character = uuid(in);
            bearers.add(new Sinbearer(id, sin, character, Sinbearer.Vital.valueOf(in.readUTF())));
        }
        var history = new ArrayList<Succession>();
        for (int n = count(in); n > 0; n--) {
            var sin = Sin.byId(in.readUTF());
            int hasPrevious = in.readInt();
            if (hasPrevious != 0 && hasPrevious != 1) throw new IOException("Invalid succession predecessor flag");
            UUID previous = hasPrevious == 1 ? uuid(in) : null;
            history.add(new Succession(sin, previous, uuid(in), Succession.Reason.valueOf(in.readUTF()), in.readLong()));
        }
        return new SinbearerArchive(characters, bearers, history);
    }
    private static void writeSinbearers(DataOutputStream out, SinbearerArchive a) throws IOException {
        if (a.characters().size() > LIMIT || a.bearers().size() > LIMIT || a.history().size() > LIMIT)
            throw new IOException("Too many sin-bearer records");
        out.writeInt(a.characters().size());
        for (var character : a.characters()) {
            uuid(out, character.id()); uuid(out, character.player()); out.writeUTF(character.name());
        }
        out.writeInt(a.bearers().size());
        for (var bearer : a.bearers()) {
            uuid(out, bearer.id()); out.writeUTF(bearer.sin().id);
            uuid(out, bearer.character()); out.writeUTF(bearer.vital().name());
        }
        out.writeInt(a.history().size());
        for (var step : a.history()) {
            out.writeUTF(step.sin().id);
            out.writeInt(step.previous() == null ? 0 : 1);
            if (step.previous() != null) uuid(out, step.previous());
            uuid(out, step.next()); out.writeUTF(step.reason().name()); out.writeLong(step.tick());
        }
    }
    /** Version 6. One entry per character that ever moved an affinity: id, then the seven values in Sin order. */
    private static Map<UUID, SinAffinities> readSinAffinities(DataInputStream in) throws IOException {
        var affinities = new LinkedHashMap<UUID, SinAffinities>();
        for (int n = count(in); n > 0; n--) {
            UUID character = uuid(in);
            var values = new EnumMap<Sin, Integer>(Sin.class);
            for (var sin : Sin.values()) values.put(sin, in.readInt());
            if (affinities.put(character, new SinAffinities(values)) != null) throw new IOException("Duplicate sin affinity");
        }
        return affinities;
    }
    private static void writeSinAffinities(DataOutputStream out, Map<UUID, SinAffinities> affinities) throws IOException {
        if (affinities.size() > LIMIT) throw new IOException("Too many sin affinities");
        out.writeInt(affinities.size());
        for (var entry : affinities.entrySet()) {
            uuid(out, entry.getKey());
            for (var sin : Sin.values()) out.writeInt(entry.getValue().get(sin));
        }
    }
    /** Version 7. One entry per progressed character: id, then per sin the tree revision and the unlocked ids. */
    private static Map<UUID, SinProgression> readProgressions(DataInputStream in) throws IOException {
        var progressions = new LinkedHashMap<UUID, SinProgression>();
        for (int n = count(in); n > 0; n--) {
            UUID character = uuid(in);
            var unlocked = new EnumMap<Sin, Set<String>>(Sin.class);
            var revisions = new EnumMap<Sin, Integer>(Sin.class);
            for (var sin : Sin.values()) {
                revisions.put(sin, in.readInt());
                int c = in.readInt();
                if (c < 0 || c > LIMIT) throw new IOException("Invalid unlocked ability count");
                var ids = new LinkedHashSet<String>();
                for (int i = 0; i < c; i++) ids.add(in.readUTF());
                unlocked.put(sin, ids);
            }
            if (progressions.put(character, new SinProgression(unlocked, revisions)) != null) throw new IOException("Duplicate sin progression");
        }
        return progressions;
    }
    private static void writeProgressions(DataOutputStream out, Map<UUID, SinProgression> progressions) throws IOException {
        if (progressions.size() > LIMIT) throw new IOException("Too many sin progressions");
        out.writeInt(progressions.size());
        for (var entry : progressions.entrySet()) {
            uuid(out, entry.getKey());
            for (var sin : Sin.values()) {
                out.writeInt(entry.getValue().revision(sin));
                var ids = entry.getValue().unlocked(sin);
                out.writeInt(ids.size());
                for (var id : ids) out.writeUTF(id);
            }
        }
    }
    /** Version 8. One entry per converted character: character, sin, deceased bearer, conversion tick. */
    private static Map<UUID, SinConversion> readConversions(DataInputStream in) throws IOException {
        var conversions = new LinkedHashMap<UUID, SinConversion>();
        for (int n = count(in); n > 0; n--) {
            UUID character = uuid(in);
            var conversion = new SinConversion(Sin.byId(in.readUTF()), uuid(in), in.readLong());
            if (conversions.put(character, conversion) != null) throw new IOException("Duplicate sin conversion");
        }
        return conversions;
    }
    private static void writeConversions(DataOutputStream out, Map<UUID, SinConversion> conversions) throws IOException {
        if (conversions.size() > LIMIT) throw new IOException("Too many sin conversions");
        out.writeInt(conversions.size());
        for (var entry : conversions.entrySet()) {
            uuid(out, entry.getKey());
            out.writeUTF(entry.getValue().sin().id);
            uuid(out, entry.getValue().deceasedBearer());
            out.writeLong(entry.getValue().tick());
        }
    }
    private static void standing(DataOutputStream out, Standing s) throws IOException { out.writeInt(s.value()); out.writeLong(s.updated()); }
    private static int count(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > LIMIT) throw new IOException("Invalid record count");
        return n;
    }
    private static UUID uuid(DataInputStream in) throws IOException { return new UUID(in.readLong(), in.readLong()); }
    private static void uuid(DataOutputStream out, UUID id) throws IOException { out.writeLong(id.getMostSignificantBits()); out.writeLong(id.getLeastSignificantBits()); }
    public void save(Snapshot snapshot) throws IOException {
        if (snapshot.players().size() > LIMIT || snapshot.villages().size() > LIMIT) throw new IOException("Too many records");
        var buffer = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(buffer)) {
            out.writeInt(MAGIC); out.writeInt(VERSION);
            out.writeInt(snapshot.players().size());
            for (var entry : snapshot.players().entrySet()) {
                uuid(out, entry.getKey()); Player p = entry.getValue();
                out.writeInt(p.faith()); out.writeUTF(p.affiliation() == null ? "" : p.affiliation().name());
                out.writeLong(p.lastPrayer()); out.writeLong(p.lastContribution());
                for (var d : Divinity.values()) out.writeInt(p.affinities().get(d));
            }
            out.writeInt(snapshot.villages().size());
            for (var entry : snapshot.villages().entrySet()) {
                out.writeUTF(entry.getKey().dimension()); out.writeLong(entry.getKey().origin());
                out.writeUTF(entry.getValue().divinity().name()); uuid(out, entry.getValue().founder());
                for (var d : Divinity.values()) out.writeInt(entry.getValue().support().get(d));
            }
            writeInfluence(out, snapshot.influence());
            writeConsequences(out, snapshot.consequences());
            writeSinbearers(out, snapshot.sinbearers());
            writeSinAffinities(out, snapshot.sinbearers().affinities());
            writeProgressions(out, snapshot.sinbearers().progressions());
            writeConversions(out, snapshot.sinbearers().conversions());
            var crc = new CRC32C(); crc.update(buffer.toByteArray());
            out.writeLong(crc.getValue());
        }
        byte[] data = buffer.toByteArray();
        if (data.length > MAX_BYTES) throw new IOException("Religion data exceeds size limit");
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), "nihil-", ".tmp");
        try {
            Files.write(temp, data);
            try (var channel = FileChannel.open(temp, WRITE)) { channel.force(true); }
            boolean mainValid = false;
            // The file whose content this save and the next one replace.
            Path last = null;
            if (!Files.notExists(file)) {
                try { read(file); mainValid = true; last = file; }
                catch (UnsupportedVersion e) { throw e; }
                catch (IOException invalidMain) {
                    // Never rotate an invalid main over the last good backup.
                    try { read(backup()); last = backup(); }
                    catch (IOException invalidBackup) {
                        invalidMain.addSuppressed(invalidBackup);
                        throw new IOException("Refusing to overwrite unrecoverable religion data", invalidMain);
                    }
                    preserveRejectedMain();
                }
            } else if (!Files.notExists(backup())) {
                // A missing main with an invalid backup is also unrecoverable.
                read(backup()); last = backup();
            }
            if (last != null) keepOlderVersion(last);
            if (mainValid) atomicCopy(file, backup(), "nihil-backup-");
            Files.move(temp, file, ATOMIC_MOVE, REPLACE_EXISTING);
            recoveryPending = false;
        } finally { Files.deleteIfExists(temp); }
    }

    /**
     * Keeps the last file that an older release can open, because the second save replaces it also as backup. A copy
     * from an earlier migration is never replaced: the next one gets a number.
     */
    private void keepOlderVersion(Path last) throws IOException {
        int version;
        try (var in = new DataInputStream(Files.newInputStream(last))) { in.readInt(); version = in.readInt(); }
        if (version >= VERSION) return;
        var name = file.getFileName() + ".v" + version;
        var kept = file.resolveSibling(name);
        for (int n = 2; !Files.notExists(kept); n++) {
            if (Files.mismatch(last, kept) < 0) return;
            kept = file.resolveSibling(name + "-" + n);
        }
        atomicCopy(last, kept, "nihil-version-");
    }

    private void preserveRejectedMain() throws IOException {
        Path rejected = file.resolveSibling(file.getFileName() + ".rejected-" + UUID.randomUUID());
        atomicCopy(file, rejected, "nihil-rejected-");
    }

    private void atomicCopy(Path source, Path destination, String prefix) throws IOException {
        Path temp = Files.createTempFile(file.getParent(), prefix, ".tmp");
        try {
            Files.copy(source, temp, REPLACE_EXISTING);
            try (var channel = FileChannel.open(temp, WRITE)) { channel.force(true); }
            Files.move(temp, destination, ATOMIC_MOVE, REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temp); }
    }
}
