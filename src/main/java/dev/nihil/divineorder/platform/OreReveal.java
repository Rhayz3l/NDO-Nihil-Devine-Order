package dev.nihil.divineorder.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.BlockState;
import java.util.*;

/**
 * Private indication of one ore. The glowing outline is sent only to the player who prayed. It never joins the world,
 * is not saved, and the coordinates are neither broadcast nor logged.
 */
final class OreReveal {
    private OreReveal() {}
    static final long DURATION = 300;
    record Reveal(BlockPos pos, String dimension, long expires, int entity) {}
    private static final Map<UUID, Reveal> active = new HashMap<>();

    static void reset() { active.clear(); }
    static Reveal of(UUID player) { return active.get(player); }
    static void show(ServerPlayer player, ServerLevel world, BlockPos pos, BlockState ore, long tick) {
        hide(player);
        var tag = new CompoundTag();
        tag.put("block_state", NbtUtils.writeBlockState(ore));
        tag.putBoolean("Glowing", true);
        // The outline stands inside the ore, where there is no light, and would cover it with a black cube.
        var light = new CompoundTag(); light.putInt("block", 15); light.putInt("sky", 15);
        tag.put("brightness", light);
        var outline = new Display.BlockDisplay(EntityType.BLOCK_DISPLAY, world);
        outline.load(tag);
        outline.setPos(pos.getX(), pos.getY(), pos.getZ());
        active.put(player.getUUID(), new Reveal(pos.immutable(), world.dimension().location().toString(), Math.addExact(tick, DURATION), outline.getId()));
        player.connection.send(new ClientboundAddEntityPacket(outline, 0, pos));
        var data = outline.getEntityData().getNonDefaultValues();
        if (data != null) player.connection.send(new ClientboundSetEntityDataPacket(outline.getId(), data));
    }
    static void hide(ServerPlayer player) {
        var reveal = active.remove(player.getUUID());
        if (reveal != null) player.connection.send(new ClientboundRemoveEntitiesPacket(reveal.entity()));
    }
    static void forget(UUID player) { active.remove(player); }
    static void expire(MinecraftServer server, UUID id, long tick) {
        var reveal = active.get(id);
        if (reveal == null || tick < reveal.expires()) return;
        var player = server.getPlayerList().getPlayer(id);
        if (player == null) active.remove(id); else hide(player);
    }
    static void mined(ServerPlayer player, ServerLevel world, BlockPos pos) {
        var reveal = active.get(player.getUUID());
        if (reveal != null && reveal.pos().equals(pos) && reveal.dimension().equals(world.dimension().location().toString())) hide(player);
    }
}
