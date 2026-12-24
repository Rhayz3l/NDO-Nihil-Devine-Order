package dev.nihil.divineorder.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import java.util.Set;

/**
 * Optional Fabric entrypoint "nihil:protection". Providers must authorize the specific operation: DENY, UNKNOWN and a
 * failure all refuse it, and so does a late answer. A provider answers for the mod that declares it and for the mods
 * named by {@link #covers}. It can only refuse: an ALLOW never overrules the refusal of another provider.
 *
 * <p>All calls come from the server thread, right before the act as well as during the search. <b>An answer must come
 * from memory.</b> It must not wait for a file, the network, a lock, another thread or a task of the server, because
 * NDO cannot stop a call that does not return. A provider is created and called only when NDO or the server owner lists
 * its mod in the installed version as one that keeps this rule.
 */
public interface WorldProtection {
    enum Decision { ALLOW, DENY, UNKNOWN }
    enum Operation { READ, REVEAL, BLOCK, ENTITY, INVENTORY }
    Decision check(ServerPlayer player, ServerLevel level, BlockPos position, Operation operation);
    /** Rights over one entity. The position alone decides unless the provider knows more. */
    default Decision check(ServerPlayer player, ServerLevel level, Entity entity, Operation operation) {
        return check(player, level, entity.blockPosition(), operation);
    }
    /** Ids of other protection mods whose rules this provider applies. */
    default Set<String> covers() { return Set.of(); }
}
