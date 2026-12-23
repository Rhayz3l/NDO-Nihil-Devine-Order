package dev.nihil.divineorder.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Optional Fabric entrypoint "nihil:protection". Providers must authorize the specific operation. */
public interface WorldProtection {
    enum Decision { ALLOW, DENY, UNKNOWN }
    enum Operation { READ, REVEAL, BLOCK, ENTITY, INVENTORY }
    Decision check(ServerPlayer player, ServerLevel level, BlockPos position, Operation operation);
}
