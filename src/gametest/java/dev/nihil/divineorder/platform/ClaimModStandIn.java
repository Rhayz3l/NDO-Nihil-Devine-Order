package dev.nihil.divineorder.platform;

import eu.pb4.common.protection.api.CommonProtection;
import eu.pb4.common.protection.api.ProtectionProvider;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import java.util.function.Predicate;

/** A claim mod that uses only the Common Protection API. Loaded only when that API is installed. */
final class ClaimModStandIn implements ProtectionProvider {
    static final String MOD = "nihil_claims";
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(MOD, "rules");
    private final Predicate<BlockPos> claimed;
    private ClaimModStandIn(Predicate<BlockPos> claimed) { this.claimed = claimed; }
    static WorldProtection bridge() { return new CommonProtectionBridge(); }
    static void install(Predicate<BlockPos> claimed) { CommonProtection.remove(ID); CommonProtection.register(ID, new ClaimModStandIn(claimed)); }
    static void uninstall() { CommonProtection.remove(ID); }
    @Override public boolean isProtected(Level level, BlockPos pos) { return claimed.test(pos); }
    @Override public boolean isAreaProtected(Level level, AABB area) { return true; }
    /** Guests may touch animals but not hurt them. NDO needs both rights. */
    @Override public boolean canInteractEntity(Level level, Entity entity, GameProfile profile, Player player) { return true; }
}
