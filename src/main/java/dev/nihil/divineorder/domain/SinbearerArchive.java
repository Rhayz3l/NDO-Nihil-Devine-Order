package dev.nihil.divineorder.domain;

import dev.nihil.divineorder.domain.Succession.Reason;
import java.util.*;

/**
 * Checkpoint of characters, sin-bearers, their succession history, per-character sin affinities, progressions and conversions. The compact constructor is the coherence rule
 * for restored state: a checkpoint that breaks it is refused as a whole, never repaired by dropping records.
 */
public record SinbearerArchive(List<Character> characters, List<Sinbearer> bearers, List<Succession> history,
                               Map<UUID, SinAffinities> affinities, Map<UUID, SinProgression> progressions,
                               Map<UUID, SinConversion> conversions) {
    public SinbearerArchive {
        characters = List.copyOf(characters);
        bearers = List.copyOf(bearers);
        history = List.copyOf(history);
        affinities = Map.copyOf(affinities);
        progressions = Map.copyOf(progressions);
        conversions = Map.copyOf(conversions);
        var characterIds = new HashSet<UUID>();
        for (var character : characters) if (!characterIds.add(character.id()))
            throw new IllegalArgumentException("Duplicate character");
        for (var characterId : affinities.keySet()) if (!characterIds.contains(characterId))
            throw new IllegalArgumentException("Sin affinity without character");
        for (var characterId : conversions.keySet()) if (!characterIds.contains(characterId))
            throw new IllegalArgumentException("Sin conversion without character");
        for (var entry : progressions.entrySet()) {
            if (!characterIds.contains(entry.getKey())) throw new IllegalArgumentException("Sin progression without character");
            for (var sin : Sin.values()) {
                var tree = SinTrees.treeFor(sin);
                if (entry.getValue().revision(sin) > tree.revision())
                    throw new IllegalArgumentException("Progression from an unknown tree revision");
                for (var abilityId : entry.getValue().unlocked(sin)) if (tree.ability(abilityId).isEmpty())
                    throw new IllegalArgumentException("Progression with unknown ability");
            }
        }
        var bearerIds = new HashMap<UUID, Sinbearer>();
        var bearerByCharacter = new HashSet<UUID>();
        var aliveSins = new HashSet<Sin>();
        for (var bearer : bearers) {
            if (bearerIds.put(bearer.id(), bearer) != null) throw new IllegalArgumentException("Duplicate sin-bearer");
            if (!characterIds.contains(bearer.character())) throw new IllegalArgumentException("Sin-bearer without character");
            if (!bearerByCharacter.add(bearer.character())) throw new IllegalArgumentException("Character bears twice");
            if (bearer.active() && !aliveSins.add(bearer.sin())) throw new IllegalArgumentException("Two living bearers of one sin");
        }
        var lastBySin = new EnumMap<Sin, Succession>(Sin.class);
        long lastTick = -1;
        for (var step : history) {
            if (step.tick() < lastTick) throw new IllegalArgumentException("Succession history out of order");
            lastTick = step.tick();
            var next = bearerIds.get(step.next());
            if (next == null || next.sin() != step.sin()) throw new IllegalArgumentException("Succession without its bearer");
            var last = lastBySin.get(step.sin());
            if (last == null) {
                if (step.reason() != Reason.FIRST || step.previous() != null)
                    throw new IllegalArgumentException("First succession of a sin");
            } else if (step.reason() != Reason.SUCCESSION || !last.next().equals(step.previous())) {
                throw new IllegalArgumentException("Broken succession chain");
            }
            if (step.previous() != null) {
                var previous = bearerIds.get(step.previous());
                if (previous == null || previous.sin() != step.sin()) throw new IllegalArgumentException("Succession without its predecessor");
            }
            lastBySin.put(step.sin(), step);
        }
        for (var entry : conversions.entrySet()) {
            var last = lastBySin.get(entry.getValue().sin());
            if (last == null || !last.next().equals(entry.getValue().deceasedBearer()))
                throw new IllegalArgumentException("Conversion without its deceased bearer");
        }
    }
    public SinbearerArchive(List<Character> characters, List<Sinbearer> bearers) {
        this(characters, bearers, List.of());
    }
    public SinbearerArchive(List<Character> characters, List<Sinbearer> bearers, List<Succession> history) {
        this(characters, bearers, history, Map.of());
    }
    public SinbearerArchive(List<Character> characters, List<Sinbearer> bearers, List<Succession> history,
                            Map<UUID, SinAffinities> affinities) {
        this(characters, bearers, history, affinities, Map.of());
    }
    public SinbearerArchive(List<Character> characters, List<Sinbearer> bearers, List<Succession> history,
                            Map<UUID, SinAffinities> affinities, Map<UUID, SinProgression> progressions) {
        this(characters, bearers, history, affinities, progressions, Map.of());
    }
    public static SinbearerArchive empty() { return new SinbearerArchive(List.of(), List.of(), List.of()); }
}
