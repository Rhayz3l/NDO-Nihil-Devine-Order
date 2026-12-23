package dev.nihil.divineorder.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import java.util.Set;

/**
 * Optional Fabric entrypoint "nihil:protection". Providers must authorize the specific operation: DENY, UNKNOWN and a
 * failure all refuse it. A provider answers for the mod that declares it and for the mods named by {@link #covers}.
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
