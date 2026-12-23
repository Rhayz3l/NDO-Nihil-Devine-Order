package dev.nihil.divineorder.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Real provider loaded through the "nihil:protection" entrypoint. A test changes the answer and restores it in the same tick. */
public final class TestProtection implements WorldProtection {
    static Decision answer = Decision.ALLOW;
    static boolean broken;
    @Override public Decision check(ServerPlayer player, ServerLevel level, BlockPos position, Operation operation) {
        if (broken) throw new IllegalStateException("Broken provider");
        return answer;
    }
}
