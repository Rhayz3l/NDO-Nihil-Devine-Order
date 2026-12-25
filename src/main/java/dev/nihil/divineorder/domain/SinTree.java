package dev.nihil.divineorder.domain;

import java.util.*;

/**
 * The progression tree of one sin at one exact revision. Abilities are listed in unlock order; a prerequisite must
 * name an ability listed earlier in the same tree. The revision identifies this definition exactly, so restored
 * progression can tell which revision it was earned under.
 */
public record SinTree(Sin sin, int revision, List<ProgressionAbility> abilities) {
    public SinTree {
        Objects.requireNonNull(sin);
        if (revision < 1) throw new IllegalArgumentException("Invalid tree revision");
        abilities = List.copyOf(abilities);
        if (abilities.isEmpty()) throw new IllegalArgumentException("Tree without abilities");
        var seen = new HashSet<String>();
        for (var ability : abilities) {
            if (!seen.add(ability.id())) throw new IllegalArgumentException("Duplicate ability in tree");
            if (ability.prerequisite() != null && !seen.contains(ability.prerequisite()))
                throw new IllegalArgumentException("Ability prerequisite is not earlier in the tree");
        }
    }
    public Optional<ProgressionAbility> ability(String id) {
        Objects.requireNonNull(id);
        return abilities.stream().filter(a -> a.id().equals(id)).findFirst();
    }
    public Set<String> abilityIds() {
        var ids = new LinkedHashSet<String>();
        for (var ability : abilities) ids.add(ability.id());
        return Collections.unmodifiableSet(ids);
    }
}
