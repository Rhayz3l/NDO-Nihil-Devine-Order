package dev.nihil.divineorder.application;

import dev.nihil.divineorder.domain.ConsequenceArchive;
import dev.nihil.divineorder.domain.Divinity;
import dev.nihil.divineorder.domain.InfluenceArchive;
import dev.nihil.divineorder.domain.SinbearerArchive;
import dev.nihil.divineorder.domain.Religion.*;
import java.util.*;
import java.util.function.Consumer;

public final class ReligionService {
    private final Map<UUID, Player> players = new HashMap<>();
    private final Map<Village, VillageFaith> villages = new HashMap<>();
    private boolean dirty;
    private final Consumer<UUID> affiliationChanged;
    public ReligionService() { this(id -> {}); }
    private ReligionService(Consumer<UUID> affiliationChanged) {
        this.affiliationChanged = Objects.requireNonNull(affiliationChanged);
    }
    public Player player(UUID id) {
        Objects.requireNonNull(id);
        var p = players.get(id);
        return p == null ? Player.fresh() : p;
    }
    public Optional<VillageFaith> village(Village key) { return Optional.ofNullable(villages.get(Objects.requireNonNull(key))); }
    private void update(UUID id, Player p) { players.put(id, p); dirty = true; }
    public void affiliate(UUID id, Divinity d) {
        var current = player(id);
        update(id, current.affiliate(d));
        if (current.affiliation() != d) affiliationChanged.accept(id);
    }
    public boolean pray(UUID id, long tick) {
        var p = player(id);
        if (!p.canPray(tick)) return false;
        update(id, p.pray(tick)); return true;
    }
    public boolean attune(UUID id) {
        var p = player(id);
        if (!p.canAttune()) return false;
        update(id, p.attune()); return true;
    }
    public boolean consecrate(Village key, UUID id) {
        Objects.requireNonNull(key);
        var p = player(id);
        if (!p.canConsecrate() || villages.containsKey(key)) return false;
        var founded = VillageFaith.founded(p.affiliation(), id);
        update(id, p.consecrate()); villages.put(key, founded); return true;
    }
    public boolean contribute(Village key, UUID id, long tick) {
        Objects.requireNonNull(key);
        var p = player(id); var v = villages.get(key);
        if (v == null || !p.canContribute(tick) || !v.canSupport(p.affiliation())) return false;
        var next = v.support(p.affiliation());
        update(id, p.contribute(tick)); villages.put(key, next); return true;
    }
    public record Snapshot(Map<UUID, Player> players, Map<Village, VillageFaith> villages, InfluenceArchive influence,
                           ConsequenceArchive consequences, SinbearerArchive sinbearers) {
        public Snapshot(Map<UUID, Player> players, Map<Village, VillageFaith> villages) {
            this(players, villages, InfluenceArchive.empty());
        }
        public Snapshot(Map<UUID, Player> players, Map<Village, VillageFaith> villages, InfluenceArchive influence) {
            this(players, villages, influence, ConsequenceArchive.empty());
        }
        public Snapshot(Map<UUID, Player> players, Map<Village, VillageFaith> villages, InfluenceArchive influence,
                        ConsequenceArchive consequences) {
            this(players, villages, influence, consequences, SinbearerArchive.empty());
        }
        public Snapshot {
            players = Map.copyOf(players); villages = Map.copyOf(villages);
            Objects.requireNonNull(influence); Objects.requireNonNull(consequences); Objects.requireNonNull(sinbearers);
        }
    }
    public Snapshot snapshot() { return new Snapshot(players, villages); }
    public static ReligionService restore(Snapshot s) {
        return restore(s, id -> {});
    }
    public static ReligionService restore(Snapshot s, Consumer<UUID> affiliationChanged) {
        var service = new ReligionService(affiliationChanged);
        service.players.putAll(s.players()); service.villages.putAll(s.villages()); return service;
    }
    public boolean dirty() { return dirty; }
    public void saved() { dirty = false; }
}
