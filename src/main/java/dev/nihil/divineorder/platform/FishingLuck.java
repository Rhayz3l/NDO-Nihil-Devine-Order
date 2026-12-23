package dev.nihil.divineorder.platform;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.FishingHook;
import java.util.*;

/**
 * Single-use, in-memory permits for one fishing hook. The manifestation stays unavailable until the mixin has been
 * seen on a real catch in this server session, so a missing injection point leaves vanilla fishing unchanged.
 */
public final class FishingLuck {
    private FishingLuck() {}
    static final long DURATION = 200;
    private record Permit(UUID hook, String dimension, long expires) {}
    private static final Map<UUID, Permit> permits = new HashMap<>();
    private static boolean observed;

    static void reset() { permits.clear(); observed = false; }
    static void revoke(UUID player) { permits.remove(player); }
    static boolean observed() { return observed; }
    static boolean permitted(UUID player) { return permits.containsKey(player); }
    private static String dimension(ServerLevel world) { return world.dimension().location().toString(); }
    static boolean available(ServerPlayer player, FishingHook hook) {
        return observed && hook != null && hook.isAlive() && hook.level() == player.level() &&
            hook.getPlayerOwner() == player && !permits.containsKey(player.getUUID());
    }
    static void grant(ServerPlayer player, FishingHook hook, long tick) {
        permits.put(player.getUUID(), new Permit(hook.getUUID(), dimension(player.serverLevel()), Math.addExact(tick, DURATION)));
    }
    static void expire(UUID player, long tick) {
        var permit = permits.get(player);
        if (permit != null && tick >= permit.expires()) permits.remove(player);
    }
    /** Called by the mixin with the luck of one fishing loot roll. The permit is consumed before the bonus is returned. */
    public static float adjust(FishingHook hook, float original) {
        if (!(hook.level() instanceof ServerLevel world) || !world.getServer().isSameThread() ||
            !(hook.getPlayerOwner() instanceof ServerPlayer player) || player.level() != world || player.fishing != hook) return original;
        observed = true;
        var permit = permits.get(player.getUUID());
        if (permit == null || !permit.hook().equals(hook.getUUID()) || !permit.dimension().equals(dimension(world))) return original;
        permits.remove(player.getUUID());
        return world.getServer().overworld().getGameTime() < permit.expires() ? original + 1 : original;
    }
}
