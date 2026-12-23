package dev.nihil.divineorder.mixin;

import dev.nihil.divineorder.platform.ReligionSessions;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecraftServer.class)
public abstract class ServerSaveMixin {
    @Inject(method = "saveAllChunks", at = @At("HEAD"))
    private void nihil$save(boolean suppressLog, boolean flush, boolean force, CallbackInfoReturnable<Boolean> cir) {
        ReligionSessions.save((MinecraftServer)(Object)this);
    }
}
