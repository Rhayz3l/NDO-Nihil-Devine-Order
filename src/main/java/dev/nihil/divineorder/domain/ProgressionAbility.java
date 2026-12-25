package dev.nihil.divineorder.domain;

import java.util.*;

/**
 * One ability node of a sin tree, identified by a stable technical id. The unlock requirements are technical too:
 * a tier, the affinity toward that sin it asks for, and at most one prerequisite ability from the same tree.
 */
public record ProgressionAbility(String id, int tier, int requiredAffinity, String prerequisite) {
    public ProgressionAbility {
        if (!isTechnicalId(id)) throw new IllegalArgumentException("Invalid ability id");
        if (tier < 1) throw new IllegalArgumentException("Invalid ability tier");
        if (requiredAffinity < Religion.MIN_AFFINITY || requiredAffinity > Religion.MAX_AFFINITY)
            throw new IllegalArgumentException("Invalid ability affinity requirement");
        if (prerequisite != null && (!isTechnicalId(prerequisite) || prerequisite.equals(id)))
            throw new IllegalArgumentException("Invalid ability prerequisite");
    }
    static boolean isTechnicalId(String id) {
        return id != null && id.matches("[a-z0-9][a-z0-9.:_-]{0,63}");
    }
}
