package dev.nihil.divineorder.application;

import dev.nihil.divineorder.domain.*;
import dev.nihil.divineorder.domain.DivineRelations.Pair;
import dev.nihil.divineorder.domain.DivineRelations.Stance;
import dev.nihil.divineorder.domain.FaithConsequences.*;
import dev.nihil.divineorder.domain.MarkType.Kind;
import dev.nihil.divineorder.domain.Religion.Player;
import dev.nihil.divineorder.domain.Religion.Village;
import java.util.*;

/**
 * Server-thread owner of blessings, curses, divine relations, religious reputation and divine events.
 * It applies the typed rules of {@link FaithConsequences} and never touches Minecraft. Every method that
 * records an act returns the consequences that visibly changed something, so the platform can report them.
 */
public final class FaithConsequenceService {
    public static final int EXPIRIES_PER_TICK = 32, MAX_EVENTS = ConsequenceArchive.MAX_EVENTS;
    private record Expiry(long tick, UUID player, Divinity divinity) {}

    private final Map<UUID, EnumMap<Divinity, DivineMark>> marks = new HashMap<>();
    private final Map<Pair, Standing> relations = new HashMap<>();
    private final Map<Reputation.Key, Standing> reputation = new HashMap<>();
    private final Map<UUID, DivineEvent> events = new LinkedHashMap<>();
    private final Map<DivineEvent.Key, Long> cooldowns = new HashMap<>();
    private final NavigableSet<Expiry> expiries = new TreeSet<>(Comparator.comparingLong(Expiry::tick)
        .thenComparing(Expiry::player).thenComparing(Expiry::divinity));
    private final Set<UUID> changed = new LinkedHashSet<>();
    private final Map<UUID, Long> pulses = new HashMap<>();
    private boolean dirty;

    public boolean dirty() { return dirty; }
    public void saved() { dirty = false; }

    public Map<Divinity, DivineMark> marks(UUID player, long tick) {
        var result = new EnumMap<Divinity, DivineMark>(Divinity.class);
        marks.getOrDefault(player, new EnumMap<>(Divinity.class)).forEach((divinity, mark) -> {
            if (mark.activeAt(tick)) result.put(divinity, mark);
        });
        return result;
    }
    public boolean has(UUID player, MarkType type, long tick) {
        var mark = marks(player, tick).get(type.divinity());
        return mark != null && mark.type() == type;
    }
    public int relation(Divinity a, Divinity b, long tick) { return relations.getOrDefault(new Pair(a, b), Standing.NEUTRAL).at(tick).value(); }
    public Stance stance(Divinity a, Divinity b, long tick) { return a == b ? Stance.ALLIED : Stance.of(relation(a, b, tick)); }
    public int reputation(UUID player, Village village, long tick) {
        return reputation.getOrDefault(new Reputation.Key(player, village), Standing.NEUTRAL).at(tick).value();
    }
    public List<DivineEvent> events(long tick) { return events.values().stream().filter(e -> e.activeAt(tick)).toList(); }

    public List<Consequence> prayed(UUID id, Player after, DivineEvent.Site site, long tick) {
        return apply(id, null, site, FaithConsequences.prayer(after, has(id, MarkType.of(Kind.CURSE, after.affiliation()), tick)), tick);
    }
    public List<Consequence> manifested(UUID id, Player player, DivineEvent.Site site, long tick) {
        return apply(id, null, site, FaithConsequences.manifestation(player), tick);
    }
    public List<Consequence> affiliated(UUID id, Player before, Divinity next, DivineEvent.Site site, long tick) {
        var former = before.affiliation();
        if (former == null || former == next) return List.of();
        var stance = next == null ? Stance.NEUTRAL : stance(former, next, tick);
        return apply(id, null, site, FaithConsequences.departure(before, next, stance, has(id, MarkType.of(Kind.CURSE, former), tick)), tick);
    }
    public List<Consequence> attuned(UUID id, Player after, DivineEvent.Site site, long tick) {
        var patron = after.affiliation();
        var curses = EnumSet.noneOf(Divinity.class);
        marks(id, tick).forEach((divinity, mark) -> { if (!mark.blessing()) curses.add(divinity); });
        return apply(id, null, site, FaithConsequences.attunement(patron, curses, other -> stance(patron, other, tick)), tick);
    }
    public List<Consequence> consecrated(UUID id, Village village, Divinity patron, DivineEvent.Site site, long tick) {
        return apply(id, village, site, FaithConsequences.consecration(patron), tick);
    }
    public List<Consequence> offered(UUID id, Village village, Divinity giver, Divinity before, Divinity after, DivineEvent.Site site, long tick) {
        return apply(id, village, site, FaithConsequences.offering(giver, before, after), tick);
    }
    public List<Consequence> pulse(DivineEvent event, UUID id, Player player, long tick) {
        return event.activeAt(tick) ? apply(id, null, event.site(), FaithConsequences.pulse(event, player), tick) : List.of();
    }

    private List<Consequence> apply(UUID id, Village village, DivineEvent.Site site, List<Consequence> consequences, long tick) {
        Objects.requireNonNull(id); Objects.requireNonNull(site);
        if (tick < 0) throw new IllegalArgumentException("Invalid game time");
        var visible = new ArrayList<Consequence>();
        for (var consequence : consequences) {
            switch (consequence) {
                case Bless c -> { if (mark(id, MarkType.of(Kind.BLESSING, c.divinity()), c.duration(), tick)) visible.add(c); }
                case Curse c -> { if (mark(id, MarkType.of(Kind.CURSE, c.divinity()), c.duration(), tick)) visible.add(c); }
                case Withdraw c -> { if (unmark(id, MarkType.of(Kind.BLESSING, c.divinity()), tick)) visible.add(c); }
                case Absolve c -> { if (unmark(id, MarkType.of(Kind.CURSE, c.divinity()), tick)) visible.add(c); }
                case Ease c -> {
                    var mark = marks(id, tick).get(c.divinity());
                    if (mark == null || mark.blessing()) break;
                    long left = (mark.until() - tick) / 2;
                    if (left == 0) unmark(id, mark.type(), tick);
                    else put(id, new DivineMark(mark.type(), tick, tick + left));
                    visible.add(c);
                }
                case Relate c -> {
                    var before = relations.getOrDefault(c.pair(), Standing.NEUTRAL).at(tick);
                    var after = before.adjust(c.delta(), tick);
                    relations.put(c.pair(), after); dirty = true;
                    visible.addAll(apply(id, village, site, FaithConsequences.stanceChanged(c.pair(),
                        Stance.of(before.value()), Stance.of(after.value())), tick));
                }
                case Esteem c -> {
                    if (village == null) break;
                    reputation.compute(new Reputation.Key(id, village), (key, old) -> (old == null ? Standing.NEUTRAL : old).adjust(c.delta(), tick));
                    dirty = true; visible.add(c);
                }
                case Proclaim c -> { if (proclaim(c.event(), site, tick)) visible.add(c); }
            }
        }
        return List.copyOf(visible);
    }
    private void put(UUID id, DivineMark mark) {
        var old = marks.computeIfAbsent(id, ignored -> new EnumMap<>(Divinity.class)).put(mark.type().divinity(), mark);
        if (old != null) expiries.remove(new Expiry(old.until(), id, old.type().divinity()));
        expiries.add(new Expiry(mark.until(), id, mark.type().divinity()));
        changed.add(id); dirty = true;
    }
    /** True when the player did not already carry this mark. */
    private boolean mark(UUID id, MarkType type, long duration, long tick) {
        var current = marks(id, tick).get(type.divinity());
        if (current != null && current.type() == type) {
            var renewed = current.renew(tick, duration);
            if (renewed != current) put(id, renewed);
            return false;
        }
        // A curse is lifted by atonement or time, never overwritten by a blessing of the same divinity.
        if (current != null && type.kind() == Kind.BLESSING) return false;
        put(id, DivineMark.granted(type, tick, duration));
        return true;
    }
    private boolean unmark(UUID id, MarkType type, long tick) {
        if (!has(id, type, tick)) return false;
        remove(id, type.divinity());
        return true;
    }
    private void remove(UUID id, Divinity divinity) {
        var carried = marks.get(id);
        if (carried == null) return;
        var old = carried.remove(divinity);
        if (old == null) return;
        expiries.remove(new Expiry(old.until(), id, divinity));
        if (carried.isEmpty()) marks.remove(id);
        changed.add(id); dirty = true;
    }
    private boolean proclaim(DivineEvent.Key key, DivineEvent.Site site, long tick) {
        prune(tick);
        if (cooldowns.containsKey(key) || events.size() >= MAX_EVENTS || events.values().stream().anyMatch(e -> e.key().equals(key))) return false;
        var event = DivineEvent.begin(UUID.randomUUID(), key, site, tick);
        events.put(event.id(), event);
        cooldowns.put(key, Math.addExact(tick, key.type().cooldown));
        dirty = true;
        return true;
    }
    /** Both collections are bounded: at most 16 events and 36 deduplication keys. */
    private void prune(long tick) {
        if (events.values().removeIf(e -> !e.activeAt(tick)) | cooldowns.values().removeIf(until -> until <= tick)) dirty = true;
    }
    /** Bounded expiry work. A mark past its end is already inactive for every query. */
    public void tick(long tick) {
        for (int n = 0; n < EXPIRIES_PER_TICK && !expiries.isEmpty() && expiries.first().tick() <= tick; n++) {
            var expiry = expiries.first();
            remove(expiry.player(), expiry.divinity());
            expiries.remove(expiry);
        }
        if (!events.isEmpty() || !cooldowns.isEmpty()) prune(tick);
    }
    /** Events whose current pulse was not delivered yet. Skipped pulses are not replayed, a frozen clock delivers once. */
    public List<DivineEvent> duePulses(long tick) {
        if (events.isEmpty()) { pulses.clear(); return List.of(); }
        pulses.keySet().retainAll(events.keySet());
        var due = new ArrayList<DivineEvent>();
        for (var event : events.values()) {
            long pulse = event.pulseAt(tick);
            if (pulse >= 0 && !Objects.equals(pulses.put(event.id(), pulse), pulse)) due.add(event);
        }
        return due;
    }
    /** Players whose marks changed since the last call. */
    public Set<UUID> drainChanged() {
        if (changed.isEmpty()) return Set.of();
        var result = Set.copyOf(changed); changed.clear(); return result;
    }

    public ConsequenceArchive snapshot(long tick) {
        var activeMarks = new HashMap<UUID, Map<Divinity, DivineMark>>();
        marks.keySet().forEach(id -> { var active = marks(id, tick); if (!active.isEmpty()) activeMarks.put(id, active); });
        var activeCooldowns = new HashMap<DivineEvent.Key, Long>();
        cooldowns.forEach((key, until) -> { if (until > tick) activeCooldowns.put(key, until); });
        return new ConsequenceArchive(tick, activeMarks, settled(relations, tick), settled(reputation, tick), events(tick), activeCooldowns);
    }
    private static <K> Map<K, Standing> settled(Map<K, Standing> source, long tick) {
        var result = new HashMap<K, Standing>();
        source.forEach((key, standing) -> { var now = standing.at(tick); if (now.value() != 0) result.put(key, now); });
        return result;
    }
    /** Remaining durations survive a restart and a world clock older than the checkpoint. Missed pulses are not replayed. */
    public static FaithConsequenceService restore(ConsequenceArchive archive, long now) {
        if (now < 0) throw new IllegalArgumentException("Invalid game time");
        var service = new FaithConsequenceService();
        long from = archive.gameTime();
        archive.marks().forEach((player, values) -> values.values().forEach(mark -> {
            var restored = mark.rebase(from, now);
            if (restored.activeAt(now)) service.put(player, restored);
        }));
        archive.relations().forEach((pair, standing) -> service.relations.put(pair, standing.rebase(from, now)));
        archive.reputation().forEach((key, standing) -> service.reputation.put(key, standing.rebase(from, now)));
        for (var event : archive.events()) {
            var restored = event.rebase(from, now);
            if (restored.activeAt(now)) service.events.put(restored.id(), restored);
        }
        archive.cooldowns().forEach((key, until) -> {
            long restored = now >= from ? until : until - (from - now);
            if (restored > now) service.cooldowns.put(key, restored);
        });
        service.changed.clear();
        service.dirty = now < from;
        return service;
    }
}
