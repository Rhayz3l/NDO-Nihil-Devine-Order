package dev.nihil.divineorder.domain;

import java.util.*;

/**
 * One character's sin progression: the unlocked ability ids of every sin and the revision of that sin's tree under
 * which they were unlocked. A sin with nothing unlocked has revision 0, meaning no tree revision stamped yet;
 * unlocking stamps the current tree revision, so restored state keeps its exact revision identity.
 */
public record SinProgression(Map<Sin, Set<String>> unlockedAbilities, Map<Sin, Integer> treeRevisions) {
    public SinProgression {
        Objects.requireNonNull(unlockedAbilities);
        Objects.requireNonNull(treeRevisions);
        var unlockedCopy = new EnumMap<Sin, Set<String>>(Sin.class);
        var revisionCopy = new EnumMap<Sin, Integer>(Sin.class);
        for (var sin : Sin.values()) {
            var ids = unlockedAbilities.getOrDefault(sin, Set.of());
            int revision = treeRevisions.getOrDefault(sin, 0);
            if (revision < 0) throw new IllegalArgumentException("Invalid tree revision");
            if (ids.isEmpty() != (revision == 0)) throw new IllegalArgumentException("Progression revision without unlocked abilities");
            var copy = new LinkedHashSet<String>(ids);
            for (var id : copy) Objects.requireNonNull(id);
            unlockedCopy.put(sin, Collections.unmodifiableSet(copy));
            revisionCopy.put(sin, revision);
        }
        unlockedAbilities = Collections.unmodifiableMap(unlockedCopy);
        treeRevisions = Collections.unmodifiableMap(revisionCopy);
    }
    public static SinProgression empty() { return new SinProgression(Map.of(), Map.of()); }
    public Set<String> unlocked(Sin sin) { return unlockedAbilities.get(Objects.requireNonNull(sin)); }
    public int revision(Sin sin) { return treeRevisions.get(Objects.requireNonNull(sin)); }
    public boolean isUnlocked(Sin sin, String abilityId) {
        return unlocked(sin).contains(Objects.requireNonNull(abilityId));
    }
    /** Returns this progression with one sin emptied and its revision back to 0; every other sin is untouched. */
    public SinProgression cleared(Sin sin) {
        Objects.requireNonNull(sin);
        var unlockedCopy = new EnumMap<Sin, Set<String>>(unlockedAbilities);
        unlockedCopy.put(sin, Set.of());
        var revisionCopy = new EnumMap<Sin, Integer>(treeRevisions);
        revisionCopy.put(sin, 0);
        return new SinProgression(unlockedCopy, revisionCopy);
    }
    /** Returns this progression with one ability unlocked and the sin's tree revision stamped on it. */
    public SinProgression withUnlocked(Sin sin, String abilityId, int revision) {
        Objects.requireNonNull(sin);
        Objects.requireNonNull(abilityId);
        if (revision < 1) throw new IllegalArgumentException("Invalid tree revision");
        var unlockedCopy = new EnumMap<Sin, Set<String>>(unlockedAbilities);
        var ids = new LinkedHashSet<String>(unlocked(sin));
        ids.add(abilityId);
        unlockedCopy.put(sin, ids);
        var revisionCopy = new EnumMap<Sin, Integer>(treeRevisions);
        revisionCopy.put(sin, revision);
        return new SinProgression(unlockedCopy, revisionCopy);
    }
}
