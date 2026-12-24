package dev.nihil.divineorder.domain;

import dev.nihil.divineorder.domain.DivineRelations.Pair;
import java.util.*;

/** Checkpoint of marks, relations, reputation and events. Every tick is measured against gameTime. */
public record ConsequenceArchive(long gameTime, Map<UUID, Map<Divinity, DivineMark>> marks, Map<Pair, Standing> relations,
                                 Map<Reputation.Key, Standing> reputation, List<DivineEvent> events, Map<DivineEvent.Key, Long> cooldowns) {
    public static final int MAX_EVENTS = 16;
    public ConsequenceArchive {
        if (gameTime < 0) throw new IllegalArgumentException("Invalid checkpoint time");
        var copy = new HashMap<UUID, Map<Divinity, DivineMark>>();
        marks.forEach((player, values) -> {
            values.forEach((divinity, mark) -> {
                if (mark.type().divinity() != divinity || mark.since() > gameTime) throw new IllegalArgumentException("Invalid mark");
            });
            if (!values.isEmpty()) copy.put(Objects.requireNonNull(player), Map.copyOf(values));
        });
        marks = Map.copyOf(copy);
        relations = Map.copyOf(relations); reputation = Map.copyOf(reputation);
        events = List.copyOf(events); cooldowns = Map.copyOf(cooldowns);
        for (var standing : relations.values()) if (standing.updated() > gameTime) throw new IllegalArgumentException("Invalid relation time");
        for (var standing : reputation.values()) if (standing.updated() > gameTime) throw new IllegalArgumentException("Invalid reputation time");
        if (events.size() > MAX_EVENTS || events.stream().map(DivineEvent::id).distinct().count() != events.size()
            || events.stream().map(DivineEvent::key).distinct().count() != events.size()) throw new IllegalArgumentException("Invalid events");
        for (var event : events) if (event.start() > gameTime) throw new IllegalArgumentException("Invalid event time");
        for (var entry : cooldowns.entrySet())
            if (entry.getValue() < 0 || entry.getValue() - entry.getKey().type().cooldown > gameTime) throw new IllegalArgumentException("Invalid event cooldown");
    }
    public static ConsequenceArchive empty() { return new ConsequenceArchive(0, Map.of(), Map.of(), Map.of(), List.of(), Map.of()); }
}
