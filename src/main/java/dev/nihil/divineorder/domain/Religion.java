package dev.nihil.divineorder.domain;

import java.util.*;

public final class Religion {
    private Religion() {}
    public static final int MAX_FAITH = 1000, MIN_AFFINITY = -100, MAX_AFFINITY = 100;
    public static final long PRAYER_INTERVAL = 1200;
    public enum Rank { UNINITIATED, INITIATE, DEVOTEE, EXEMPLAR }
    public record Player(int faith, Divinity affiliation, Map<Divinity, Integer> affinities, long lastPrayer, long lastContribution) {
        public Player {
            if (faith < 0 || faith > MAX_FAITH || lastPrayer < -1 || lastContribution < -1) throw new IllegalArgumentException("Invalid player state");
            Objects.requireNonNull(affinities);
            var copy = new EnumMap<Divinity, Integer>(Divinity.class);
            for (var d : Divinity.values()) {
                int n = affinities.getOrDefault(d, 0);
                if (n < MIN_AFFINITY || n > MAX_AFFINITY) throw new IllegalArgumentException("Invalid affinity");
                copy.put(d, n);
            }
            affinities = Collections.unmodifiableMap(copy);
        }
        public Player(int faith, Divinity affiliation, Map<Divinity, Integer> affinities, long lastPrayer) {
            this(faith, affiliation, affinities, lastPrayer, -1);
        }
        public static Player fresh() { return new Player(0, null, Map.of(), -1); }
        public Rank rank() {
            if (affiliation == null) return Rank.UNINITIATED;
            int bond = affinities.get(affiliation);
            if (faith >= 300 && bond >= 60) return Rank.EXEMPLAR;
            if (faith >= 100 && bond >= 20) return Rank.DEVOTEE;
            return Rank.INITIATE;
        }
        public Player affiliate(Divinity d) { return new Player(faith, d, affinities, lastPrayer, lastContribution); }
        public boolean canPray(long tick) {
            return affiliation != null && tick >= 0 && (lastPrayer == -1 || tick >= lastPrayer && tick - lastPrayer >= PRAYER_INTERVAL);
        }
        public Player pray(long tick) {
            if (!canPray(tick)) throw new IllegalStateException("Prayer unavailable");
            var a = new EnumMap<Divinity, Integer>(affinities);
            int bond = a.get(affiliation);
            a.put(affiliation, Math.min(MAX_AFFINITY, bond + 2));
            return new Player(Math.min(MAX_FAITH, faith + (bond >= 40 ? 12 : 10)), affiliation, a, tick, lastContribution);
        }
        public boolean canAttune() { return affiliation != null && faith >= 25 && affinities.get(affiliation) < MAX_AFFINITY; }
        public Player attune() {
            if (!canAttune()) throw new IllegalStateException("Attunement unavailable");
            var a = new EnumMap<Divinity, Integer>(affinities);
            a.put(affiliation, Math.min(MAX_AFFINITY, a.get(affiliation) + 5));
            return new Player(faith - 25, affiliation, a, lastPrayer, lastContribution);
        }
        public boolean canContribute(long tick) {
            return affiliation != null && faith >= 10 && affinities.get(affiliation) >= 10 && tick >= 0
                && (lastContribution == -1 || tick >= lastContribution && tick - lastContribution >= PRAYER_INTERVAL);
        }
        public Player contribute(long tick) {
            if (!canContribute(tick)) throw new IllegalStateException("Contribution unavailable");
            return new Player(faith - 10, affiliation, affinities, lastPrayer, tick);
        }
        public boolean canConsecrate() { return affiliation != null && faith >= 100 && affinities.get(affiliation) >= 20; }
        public Player consecrate() {
            if (!canConsecrate()) throw new IllegalStateException("Consecration unavailable");
            return new Player(faith - 50, affiliation, affinities, lastPrayer, lastContribution);
        }
    }
    public record Village(String dimension, long origin) {
        public Village { if (dimension == null || dimension.isBlank() || dimension.length() > 256) throw new IllegalArgumentException("Invalid dimension"); }
    }
    public record VillageFaith(Divinity divinity, UUID founder, Map<Divinity, Integer> support) {
        public VillageFaith {
            Objects.requireNonNull(divinity); Objects.requireNonNull(founder); Objects.requireNonNull(support);
            var copy = new EnumMap<Divinity, Integer>(Divinity.class);
            for (var d : Divinity.values()) {
                int n = support.getOrDefault(d, 0);
                if (n < 0 || n > 1000) throw new IllegalArgumentException("Invalid village support");
                copy.put(d, n);
            }
            if (copy.get(divinity) == 0) throw new IllegalArgumentException("Patron has no support");
            support = Collections.unmodifiableMap(copy);
        }
        public static VillageFaith founded(Divinity d, UUID id) { return new VillageFaith(d, id, Map.of(d, 50)); }
        public boolean canSupport(Divinity d) { return d != null; }
        public VillageFaith support(Divinity d) {
            if (!canSupport(d)) throw new IllegalStateException("Support capped");
            var a = new EnumMap<Divinity, Integer>(support);
            if (a.get(d) > 990) {
                for (var key : Divinity.values()) a.put(key, Math.max(key == divinity ? 1 : 0, a.get(key) / 2));
            }
            a.put(d, Math.min(1000, a.get(d) + 10));
            Divinity patron = divinity;
            if (a.get(d) >= a.get(patron) + 25) patron = d;
            return new VillageFaith(patron, founder, a);
        }
    }
}
