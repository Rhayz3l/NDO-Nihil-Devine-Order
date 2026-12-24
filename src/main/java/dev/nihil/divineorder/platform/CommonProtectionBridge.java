package dev.nihil.divineorder.platform;

import eu.pb4.common.protection.api.CommonProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import java.util.HashMap;
import java.util.Map;

/**
 * Asks every claim mod registered in the Common Protection API. This class is loaded only when that mod is installed.
 * The API answers "allowed" when nobody is registered, so {@link #registered} tells which mods really answer.
 */
final class CommonProtectionBridge implements WorldProtection {
    /**
     * Every provider and the class that would answer. Flan, GOML, Cadmus and ItsOurs register under their own mod id. A
     * provider named otherwise covers nobody, but is still asked.
     */
    static Map<ResourceLocation, Class<?>> registered() {
        var registered = new HashMap<ResourceLocation, Class<?>>();
        var ids = CommonProtection.getProviderIds();
        if (ids != null) for (var id : ids) registered.put(id, CommonProtection.getProvider(id).getClass());
        return registered;
    }
    private static Decision decide(boolean allowed) { return allowed ? Decision.ALLOW : Decision.DENY; }
    @Override public Decision check(ServerPlayer player, ServerLevel level, BlockPos pos, Operation operation) {
        var profile = player.getGameProfile();
        return switch (operation) {
            // Whoever may mine a block may also learn what it is.
            case READ, REVEAL -> decide(CommonProtection.canBreakBlock(level, pos, profile, player));
            // The API has no right for changing a block in place, so all the rights that could cover it are needed.
            case BLOCK -> decide(CommonProtection.canBreakBlock(level, pos, profile, player) &&
                CommonProtection.canPlaceBlock(level, pos, profile, player) && CommonProtection.canInteractBlock(level, pos, profile, player));
            // The rights over an entity depend on the entity, not on its position alone.
            case ENTITY -> Decision.UNKNOWN;
            // The tool is in the player's own hand, which no claim covers.
            case INVENTORY -> Decision.ALLOW;
        };
    }
    @Override public Decision check(ServerPlayer player, ServerLevel level, Entity entity, Operation operation) {
        if (operation != Operation.ENTITY) return check(player, level, entity.blockPosition(), operation);
        var profile = player.getGameProfile();
        return decide(CommonProtection.canInteractEntity(level, entity, profile, player) && CommonProtection.canDamageEntity(level, entity, profile, player));
    }
}
