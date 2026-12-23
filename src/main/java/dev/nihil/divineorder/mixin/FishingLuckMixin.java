package dev.nihil.divineorder.mixin;

import dev.nihil.divineorder.platform.FishingLuck;
import net.minecraft.world.entity.projectile.FishingHook;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

/** Lives in a separate, optional mixin config. If the target is missing the game starts and Tyche's fishing entry stays unavailable. */
@Mixin(FishingHook.class)
public abstract class FishingLuckMixin {
    @ModifyArg(method = "retrieve", index = 0, require = 0, expect = 1, allow = 1, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/storage/loot/LootParams$Builder;withLuck(F)Lnet/minecraft/world/level/storage/loot/LootParams$Builder;"))
    private float nihil$luck(float luck) { return FishingLuck.adjust((FishingHook) (Object) this, luck); }
}
