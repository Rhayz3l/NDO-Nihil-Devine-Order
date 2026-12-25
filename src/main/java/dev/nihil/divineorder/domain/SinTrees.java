package dev.nihil.divineorder.domain;

import java.util.*;

/**
 * The current canonical progression tree of every sin. These are technical definitions only: three tiers in a
 * straight chain per sin, asking for affinity 20, 50 and 80 respectively. {@link #CURRENT_REVISION} identifies
 * this exact set of definitions; bumping it is how a later revision of the trees is told apart from this one.
 */
public final class SinTrees {
    public static final int CURRENT_REVISION = 1;
    private static final int[] TIER_AFFINITIES = {20, 50, 80};
    private static final Map<Sin, SinTree> TREES = build();

    private SinTrees() {}

    public static SinTree treeFor(Sin sin) { return TREES.get(Objects.requireNonNull(sin)); }
    public static List<SinTree> all() { return List.copyOf(TREES.values()); }

    private static Map<Sin, SinTree> build() {
        var trees = new EnumMap<Sin, SinTree>(Sin.class);
        for (var sin : Sin.values()) {
            var abilities = new ArrayList<ProgressionAbility>();
            for (int tier = 1; tier <= TIER_AFFINITIES.length; tier++) {
                String prerequisite = tier == 1 ? null : sin.id + ".tier" + (tier - 1);
                abilities.add(new ProgressionAbility(sin.id + ".tier" + tier, tier, TIER_AFFINITIES[tier - 1], prerequisite));
            }
            trees.put(sin, new SinTree(sin, CURRENT_REVISION, abilities));
        }
        return Collections.unmodifiableMap(trees);
    }
}
