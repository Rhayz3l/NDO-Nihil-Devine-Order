package dev.nihil.divineorder.platform;

import net.minecraft.world.level.storage.loot.LootParams;

/** Target of the call that {@link FishingHookCutter} puts in the hook class. */
public final class ReplacedLuck {
    private ReplacedLuck() {}
    public static LootParams.Builder with(LootParams.Builder builder, float luck) { return builder.withLuck(luck); }
}
