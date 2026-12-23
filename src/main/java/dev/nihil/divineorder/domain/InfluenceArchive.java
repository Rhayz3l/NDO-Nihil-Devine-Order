package dev.nihil.divineorder.domain;

import dev.nihil.divineorder.domain.DivineOpportunity.Area;
import dev.nihil.divineorder.domain.DivineOpportunity.Outcome;
import dev.nihil.divineorder.domain.ManifestationType.Category;
import java.util.*;

/** Checkpoint data only. Live opportunities and permissions to execute are never restored. */
public record InfluenceArchive(long gameTime, Map<Relationship, Category> history,
                               Map<Area, List<Long>> admissions, Set<Area> enabledAreas,
                               Map<UUID, Incident> incidents) {
    public record Relationship(UUID player, Divinity divinity) {
        public Relationship { Objects.requireNonNull(player); Objects.requireNonNull(divinity); }
    }
    public record Incident(UUID opportunity, UUID manifestation, UUID attempt, Outcome outcome, long tick) {
        public Incident {
            Objects.requireNonNull(opportunity); Objects.requireNonNull(manifestation);
            Objects.requireNonNull(attempt); Objects.requireNonNull(outcome);
            if (tick < 0 || outcome != Outcome.PARTIAL && outcome != Outcome.UNCERTAIN)
                throw new IllegalArgumentException("Invalid incident");
        }
    }
    public InfluenceArchive {
        if (gameTime < 0) throw new IllegalArgumentException("Invalid checkpoint time");
        history = Map.copyOf(history);
        enabledAreas = Set.copyOf(enabledAreas);
        incidents = Map.copyOf(incidents);
        var copy = new HashMap<Area, List<Long>>();
        for (var entry : admissions.entrySet()) {
            var times = List.copyOf(entry.getValue());
            if (times.size() > 4) throw new IllegalArgumentException("Invalid area count");
            long previous = Long.MIN_VALUE;
            for (long time : times) {
                if (time > gameTime || time < gameTime - 1200 || time < previous)
                    throw new IllegalArgumentException("Invalid admission time");
                previous = time;
            }
            copy.put(Objects.requireNonNull(entry.getKey()), times);
        }
        admissions = Map.copyOf(copy);
    }
    public static InfluenceArchive empty() { return new InfluenceArchive(0, Map.of(), Map.of(), Set.of(), Map.of()); }
}
