package dev.nihil.divineorder.domain;

import java.util.Objects;
import java.util.UUID;

/** Immutable, server-created session state. No world operations are performed here. */
public record DivineOpportunity(UUID id, PrayerContext prayer, long expiresAt, State state,
                                Selection selection, UUID attemptId) {
    public static final long WINDOW = 100;
    public enum Hand { MAIN, OFF, UNKNOWN }
    public enum State { OPEN, SELECTED, CLAIMED, RUNNING, APPLIED, REJECTED, PARTIAL, UNCERTAIN,
                        NO_CANDIDATE, EXPIRED, CANCELLED }
    public enum Outcome { APPLIED, REJECTED, PARTIAL, UNCERTAIN }

    public record Area(String dimension, int chunkX, int chunkZ) {
        public Area {
            if (dimension == null || dimension.isBlank() || dimension.length() > 256)
                throw new IllegalArgumentException("Invalid dimension");
        }
    }
    public record PrayerContext(UUID player, Divinity divinity, Area area, Hand hand, long tick) {
        public PrayerContext {
            Objects.requireNonNull(player); Objects.requireNonNull(divinity);
            Objects.requireNonNull(area); Objects.requireNonNull(hand);
            if (tick < 0) throw new IllegalArgumentException("Invalid prayer tick");
        }
    }
    public sealed interface Target permits BlockTarget, EntityTarget {}
    public record BlockTarget(int x, int y, int z) implements Target {}
    public record EntityTarget(UUID id) implements Target {
        public EntityTarget { Objects.requireNonNull(id); }
    }
    /** Supplied by a future server-side prevalidator. */
    public record Candidate(ManifestationType type, Target target, long distanceSquared) {
        public Candidate {
            Objects.requireNonNull(type); Objects.requireNonNull(target);
            if (distanceSquared < 0 ||
                (type.category() == ManifestationType.Category.ENVIRONMENT) != (target instanceof BlockTarget))
                throw new IllegalArgumentException("Invalid candidate");
        }
    }
    /** The instance ID differs from the stable catalog type ID. */
    public record Selection(UUID manifestationId, Candidate candidate) {
        public Selection { Objects.requireNonNull(manifestationId); Objects.requireNonNull(candidate); }
    }
    public DivineOpportunity {
        Objects.requireNonNull(id); Objects.requireNonNull(prayer); Objects.requireNonNull(state);
        if (expiresAt != Math.addExact(prayer.tick(), WINDOW)) throw new IllegalArgumentException("Invalid expiry");
        boolean requiresSelection = switch (state) {
            case SELECTED, CLAIMED, RUNNING, APPLIED, REJECTED, PARTIAL, UNCERTAIN -> true;
            default -> false;
        };
        if (requiresSelection && selection == null ||
            (state == State.OPEN || state == State.NO_CANDIDATE) && selection != null)
            throw new IllegalArgumentException("Invalid selection");
        if (selection != null && id.equals(selection.manifestationId()) ||
            attemptId != null && (id.equals(attemptId) ||
            selection != null && selection.manifestationId().equals(attemptId)))
            throw new IllegalArgumentException("Identifiers must be distinct");
        if (selection != null && selection.candidate().type().divinity() != prayer.divinity())
            throw new IllegalArgumentException("Wrong divinity");
        if ((state == State.CLAIMED || state == State.RUNNING || state == State.APPLIED ||
             state == State.PARTIAL || state == State.UNCERTAIN) && attemptId == null)
            throw new IllegalArgumentException("Missing attempt");
        if ((state == State.OPEN || state == State.SELECTED || state == State.NO_CANDIDATE) && attemptId != null)
            throw new IllegalArgumentException("Unexpected attempt");
    }
    public static DivineOpportunity open(UUID id, PrayerContext prayer) {
        return new DivineOpportunity(id, prayer, Math.addExact(prayer.tick(), WINDOW), State.OPEN, null, null);
    }
    public boolean liveAt(long tick) {
        return tick >= prayer.tick() && tick < expiresAt && !terminal();
    }
    public boolean terminal() {
        return switch (state) {
            case OPEN, SELECTED, CLAIMED, RUNNING -> false;
            default -> true;
        };
    }
    private DivineOpportunity move(State next, Selection selected, UUID attempt) {
        return new DivineOpportunity(id, prayer, expiresAt, next, selected, attempt);
    }
    private void require(State expected, long tick) {
        if (state != expected || !liveAt(tick)) throw new IllegalStateException("Invalid transition from " + state);
    }
    public DivineOpportunity select(Selection selected, long tick) {
        require(State.OPEN, tick);
        return move(State.SELECTED, Objects.requireNonNull(selected), null);
    }
    public DivineOpportunity noCandidate(long tick) {
        require(State.OPEN, tick);
        return move(State.NO_CANDIDATE, null, null);
    }
    public DivineOpportunity claim(UUID attempt, long tick) {
        require(State.SELECTED, tick);
        return move(State.CLAIMED, selection, Objects.requireNonNull(attempt));
    }
    public DivineOpportunity start(long tick) {
        require(State.CLAIMED, tick);
        return move(State.RUNNING, selection, attemptId);
    }
    public DivineOpportunity finish(Outcome outcome, long tick) {
        require(State.RUNNING, tick);
        return move(State.valueOf(Objects.requireNonNull(outcome).name()), selection, attemptId);
    }
    public DivineOpportunity cancel() {
        if (terminal()) throw new IllegalStateException("Already terminal");
        return move(state == State.RUNNING ? State.UNCERTAIN : State.CANCELLED, selection, attemptId);
    }
    public DivineOpportunity expire(long tick) {
        if (terminal() || tick < expiresAt) throw new IllegalStateException("Not expired");
        return move(state == State.RUNNING ? State.UNCERTAIN : State.EXPIRED, selection, attemptId);
    }
}
