package dev.nihil.divineorder.application;

import dev.nihil.divineorder.domain.Divinity;
import dev.nihil.divineorder.domain.InfluenceArchive;
import dev.nihil.divineorder.domain.Religion;
import dev.nihil.divineorder.domain.DivineOpportunity;
import dev.nihil.divineorder.domain.DivineOpportunity.*;
import dev.nihil.divineorder.domain.ManifestationType;
import dev.nihil.divineorder.domain.ManifestationType.Category;
import java.util.*;

/** Server-thread, session-only coordinator. Candidates must be prevalidated by the platform. */
public final class DivineInfluenceService {
    public static final int MAX_PENDING = 128, AREA_ADMISSIONS = 4, ATTEMPTS_PER_TICK = 8, EXPIRIES_PER_TICK = 32,
        MAX_INCIDENTS = 1024;
    public static final long AREA_WINDOW = 1200;
    private record Pair(UUID player, Divinity divinity) {}
    private record Expiry(long tick, UUID id, Area area) {}
    public record ClaimContext(UUID player, Divinity affiliation, String dimension, Target target) {}
    public enum Rejection { AREA_LIMIT, INVALID_CONTEXT }
    /** A null rejection means the opportunity state describes the result, including NO_CANDIDATE. */
    public record SelectionResult(DivineOpportunity opportunity, Rejection rejection) {}

    private final Map<UUID, DivineOpportunity> active = new HashMap<>();
    private final Map<Pair, UUID> byPair = new HashMap<>();
    private final Map<Pair, Category> history = new HashMap<>();
    private final Map<UUID, Long> seenPrayer = new HashMap<>();
    private final Map<Area, ArrayDeque<Long>> admissions = new HashMap<>();
    private final Set<Area> enabledAreas = new HashSet<>();
    private final Map<UUID, InfluenceArchive.Incident> incidents = new HashMap<>();
    private boolean dirty;
    public boolean dirty() { return dirty; }
    public void saved() { dirty = false; }
    public boolean areaEnabled(Area area) { return enabledAreas.contains(area); }
    public void enableArea(Area area, boolean enabled) {
        Objects.requireNonNull(area);
        if (enabled ? enabledAreas.add(area) : enabledAreas.remove(area)) dirty = true;
    }
    public InfluenceArchive snapshot(long tick) {
        observe(tick);
        var windows = new HashMap<Area, List<Long>>();
        admissions.forEach((area, times) -> {
            var live = times.stream().filter(t -> tick - t < AREA_WINDOW).toList();
            if (!live.isEmpty()) windows.put(area, live);
        });
        var categories = new HashMap<InfluenceArchive.Relationship, Category>();
        history.forEach((key, category) -> categories.put(new InfluenceArchive.Relationship(key.player(), key.divinity()), category));
        return new InfluenceArchive(tick, categories, windows, enabledAreas, incidents);
    }
    public static DivineInfluenceService restore(InfluenceArchive archive, long now) {
        if (now < 0) throw new IllegalArgumentException("Invalid game time");
        var service = new DivineInfluenceService();
        service.lastTick = now;
        archive.history().forEach((key, category) -> service.history.put(new Pair(key.player(), key.divinity()), category));
        service.enabledAreas.addAll(archive.enabledAreas());
        service.incidents.putAll(archive.incidents());
        archive.admissions().forEach((area, times) -> {
            var restored = new ArrayDeque<Long>();
            for (long time : times) {
                long age = archive.gameTime() - time;
                if (now >= archive.gameTime()) {
                    long elapsed = now - archive.gameTime();
                    if (elapsed >= AREA_WINDOW || age >= AREA_WINDOW - elapsed) continue;
                    restored.addLast(time);
                } else if (age < AREA_WINDOW) restored.addLast(now - age);
            }
            if (!restored.isEmpty()) {
                service.admissions.put(area, restored);
                // One expiry per admission, with a unique server-only key.
                for (long time : restored) {
                    if (time > Long.MAX_VALUE - AREA_WINDOW) throw new IllegalArgumentException("Admission overflow");
                    service.expiries.add(new Expiry(time + AREA_WINDOW, newId(), area));
                }
            }
        });
        service.dirty = now < archive.gameTime();
        return service;
    }
    private final NavigableSet<Expiry> expiries = new TreeSet<>(Comparator.comparingLong(Expiry::tick).thenComparing(Expiry::id));
    private long lastTick = -1, attemptTick = -1, expiryTick = -1;
    private int attempts, expiriesProcessed;

    /** Rewound or invalid clocks suspend the session until the previous time is reached. */
    public boolean acceptsTick(long tick) { return tick >= 0 && tick >= lastTick; }
    private void observe(long tick) {
        if (tick < 0 || tick < lastTick) throw new IllegalArgumentException("Invalid or rewound game time");
        lastTick = tick;
    }
    private static UUID newId() { return UUID.randomUUID(); }
    private static Pair pair(PrayerContext prayer) { return new Pair(prayer.player(), prayer.divinity()); }
    private void remove(DivineOpportunity opportunity) {
        active.remove(opportunity.id());
        byPair.remove(pair(opportunity.prayer()), opportunity.id());
        expiries.remove(new Expiry(opportunity.expiresAt(), opportunity.id(), null));
    }
    private DivineOpportunity update(DivineOpportunity opportunity) {
        if (opportunity.terminal()) remove(opportunity);
        else active.put(opportunity.id(), opportunity);
        // Also covers a running attempt interrupted by expiry, logout or a change of patron or world.
        if (opportunity.state() == State.PARTIAL || opportunity.state() == State.UNCERTAIN) record(opportunity);
        return opportunity;
    }
    private void record(DivineOpportunity o) {
        if (incidents.size() >= MAX_INCIDENTS)
            incidents.values().stream().min(Comparator.comparingLong(InfluenceArchive.Incident::tick)
                .thenComparing(InfluenceArchive.Incident::attempt)).ifPresent(oldest -> incidents.remove(oldest.attempt()));
        incidents.put(o.attemptId(), new InfluenceArchive.Incident(o.id(), o.selection().manifestationId(), o.attemptId(),
            Outcome.valueOf(o.state().name()), Math.max(0, lastTick)));
        dirty = true;
    }
    /** Most recent first, for administrative review. Incidents are never retried or compensated. */
    public List<InfluenceArchive.Incident> incidents() {
        return incidents.values().stream().sorted(Comparator.comparingLong(InfluenceArchive.Incident::tick).reversed()
            .thenComparing(InfluenceArchive.Incident::attempt)).toList();
    }
    /** Explicit administrative acknowledgement. */
    public int acknowledgeIncidents() {
        int count = incidents.size();
        if (count > 0) { incidents.clear(); dirty = true; }
        return count;
    }
    /** The opportunity while it can still progress at this tick. */
    public Optional<DivineOpportunity> find(UUID id, long tick) {
        var o = active.get(Objects.requireNonNull(id));
        return o == null || !o.liveAt(tick) ? Optional.empty() : Optional.of(o);
    }
    /** Closes an opportunity that has not started. A running attempt can only be finished. */
    public boolean cancel(UUID id) {
        var o = active.get(Objects.requireNonNull(id));
        if (o == null || o.state() == State.RUNNING) return false;
        update(o.cancel());
        return true;
    }
    private DivineOpportunity live(UUID id, long tick) {
        var o = active.get(Objects.requireNonNull(id));
        if (o != null && !o.liveAt(tick)) {
            update(o.expire(tick));
            return null;
        }
        return o;
    }
    /** Empty means duplicate, occupied pair or capacity reached. Existing opportunities are preserved. */
    public Optional<DivineOpportunity> open(PrayerContext prayer, Religion.Player religiousState) {
        Objects.requireNonNull(prayer); Objects.requireNonNull(religiousState);
        long tick = prayer.tick();
        observe(tick);
        if (religiousState.affiliation() != prayer.divinity() || religiousState.lastPrayer() != tick)
            return Optional.empty();
        Long seen = seenPrayer.get(prayer.player());
        if (seen != null && seen >= tick) return Optional.empty();
        seenPrayer.put(prayer.player(), tick);
        var key = pair(prayer);
        UUID previous = byPair.get(key);
        if (previous != null && live(previous, tick) != null || active.size() >= MAX_PENDING)
            return Optional.empty();
        if (tick > Long.MAX_VALUE - DivineOpportunity.WINDOW) return Optional.empty();
        var o = DivineOpportunity.open(newId(), prayer);
        active.put(o.id(), o); byPair.put(key, o.id());
        expiries.add(new Expiry(o.expiresAt(), o.id(), null));
        return Optional.of(o);
    }
    private void pruneArea(Area area, long tick) {
        var times = admissions.get(area);
        if (times == null) return;
        while (!times.isEmpty() && tick - times.peekFirst() >= AREA_WINDOW) times.removeFirst();
        if (times.isEmpty()) admissions.remove(area);
    }
    private static int compareTarget(Target a, Target b) {
        if (a instanceof BlockTarget x && b instanceof BlockTarget y) {
            int c = Integer.compare(x.x(), y.x());
            if (c == 0) c = Integer.compare(x.y(), y.y());
            return c == 0 ? Integer.compare(x.z(), y.z()) : c;
        }
        if (a instanceof EntityTarget x && b instanceof EntityTarget y) return x.id().compareTo(y.id());
        throw new IllegalArgumentException("Different target categories");
    }
    private static int compareCandidates(Candidate a, Candidate b) {
        int c = Long.compare(a.distanceSquared(), b.distanceSquared());
        return c == 0 ? compareTarget(a.target(), b.target()) : c;
    }
    public Optional<SelectionResult> select(UUID id, List<Candidate> candidates, long tick) {
        observe(tick);
        var o = live(id, tick);
        if (o == null || o.state() != State.OPEN) return Optional.empty();
        if (candidates == null) return Optional.of(new SelectionResult(update(o.cancel()), Rejection.INVALID_CONTEXT));
        Candidate environment = null, entity = null;
        for (var c : candidates) {
            if (c == null || c.type().divinity() != o.prayer().divinity())
                return Optional.of(new SelectionResult(update(o.cancel()), Rejection.INVALID_CONTEXT));
            if (c.type() == ManifestationType.PTAH_TOOL_REPAIR &&
                (o.prayer().hand() == Hand.UNKNOWN || !(c.target() instanceof EntityTarget target) ||
                 !target.id().equals(o.prayer().player()))) continue;
            if (c.type().category() == Category.ENVIRONMENT) {
                if (environment == null || compareCandidates(c, environment) < 0) environment = c;
            } else if (entity == null || compareCandidates(c, entity) < 0) entity = c;
        }
        if (environment == null && entity == null)
            return Optional.of(new SelectionResult(update(o.noCandidate(tick)), null));
        var key = pair(o.prayer());
        Category last = history.get(key);
        Candidate chosen = environment == null ? entity : entity == null ? environment
            : last == Category.ENVIRONMENT ? entity : environment;
        Area area = o.prayer().area();
        pruneArea(area, tick);
        var times = admissions.get(area);
        if (times != null && times.size() >= AREA_ADMISSIONS)
            return Optional.of(new SelectionResult(update(o.cancel()), Rejection.AREA_LIMIT));
        if (tick > Long.MAX_VALUE - AREA_WINDOW)
            return Optional.of(new SelectionResult(update(o.cancel()), Rejection.INVALID_CONTEXT));
        long until = Math.addExact(tick, AREA_WINDOW);
        UUID manifestation = newId();
        var selected = o.select(new Selection(manifestation, chosen), tick);
        admissions.computeIfAbsent(area, ignored -> new ArrayDeque<>()).addLast(tick);
        expiries.add(new Expiry(until, manifestation, area));
        history.put(key, chosen.type().category());
        dirty = true;
        return Optional.of(new SelectionResult(update(selected), null));
    }
    public Optional<DivineOpportunity> claim(UUID id, ClaimContext context, long tick) {
        observe(tick);
        var o = live(id, tick);
        if (o == null || o.state() != State.SELECTED || context == null ||
            !o.prayer().player().equals(context.player()) || o.prayer().divinity() != context.affiliation() ||
            !o.prayer().area().dimension().equals(context.dimension()) ||
            !o.selection().candidate().target().equals(context.target())) return Optional.empty();
        if (attemptTick != tick) { attemptTick = tick; attempts = 0; }
        if (attempts >= ATTEMPTS_PER_TICK) return Optional.empty();
        var claimed = o.claim(newId(), tick);
        attempts++;
        return Optional.of(update(claimed));
    }
    public Optional<DivineOpportunity> start(UUID id, UUID attempt, long tick) {
        observe(tick);
        var o = live(id, tick);
        if (o == null || o.state() != State.CLAIMED || !Objects.equals(o.attemptId(), attempt)) return Optional.empty();
        return Optional.of(update(o.start(tick)));
    }
    public Optional<DivineOpportunity> finish(UUID id, UUID attempt, Outcome outcome, long tick) {
        observe(tick);
        var o = live(id, tick);
        if (o == null || o.state() != State.RUNNING || outcome == null ||
            !Objects.equals(o.attemptId(), attempt)) return Optional.empty();
        return Optional.of(update(o.finish(outcome, tick)));
    }
    /** Bounded expiry work, including area admission cleanup. */
    public void tick(long tick) {
        if (!acceptsTick(tick)) return;
        observe(tick);
        if (expiryTick != tick) { expiryTick = tick; expiriesProcessed = 0; }
        while (expiriesProcessed < EXPIRIES_PER_TICK && !expiries.isEmpty() && expiries.first().tick() <= tick) {
            expiriesProcessed++;
            var expiry = expiries.pollFirst();
            if (expiry.area() != null) pruneArea(expiry.area(), tick);
            else {
                var o = active.get(expiry.id());
                if (o != null) update(o.expire(tick));
            }
        }
    }
    /** Called centrally after a real affiliation change, and on world change or disconnect. */
    public void invalidatePlayer(UUID player) {
        Objects.requireNonNull(player);
        for (var divinity : Divinity.values()) {
            UUID id = byPair.get(new Pair(player, divinity));
            if (id != null) update(active.get(id).cancel());
        }
    }
    public void disconnect(UUID player) {
        // Preserve selection history and prayer deduplication for the server session.
        invalidatePlayer(player);
    }
    public void clear() {
        active.clear(); byPair.clear(); history.clear(); seenPrayer.clear();
        admissions.clear(); expiries.clear(); lastTick = -1; attemptTick = -1; expiryTick = -1;
        attempts = 0; expiriesProcessed = 0; enabledAreas.clear(); incidents.clear(); dirty = false;
    }
}
