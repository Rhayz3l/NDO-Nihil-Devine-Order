package dev.nihil.divineorder.testmixin;

import net.minecraft.world.entity.projectile.FishingHook;
import org.spongepowered.asm.mixin.Mixin;

/** Adds nothing. It lets the test plugin change the hook class before any other mixin reaches it. */
@Mixin(value = FishingHook.class, priority = 1)
public abstract class FishingHookCutMixin {}
