package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.Divinity;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import java.util.Set;

/** Server side of the client smoke test. Every method runs on the thread of the integrated server. */
public final class ClientWorldCheck {
    private ClientWorldCheck() {}
    public record Outline(int entity, BlockPos pos) {}

    /** Prays to Tyche next to a hidden ore, with the mods of this client and no provider of the tests. */
    public static Outline pray(ServerPlayer player) {
        InfluenceProtection.setup(ProtectionGameTest.withoutTestProvider());
        var expected = System.getProperty("nihil.expect-mod");
        var systems = InfluenceProtection.setup().systems();
        if (expected != null && (!FabricLoader.getInstance().isModLoaded(expected) || systems.containsKey(expected)))
            throw new IllegalStateException(expected + " is missing or was taken for a protection system");
        // On a client the whole Fabric API is loaded, and all of it must be the verified files.
        var files = InfluenceProtection.setup().mods().stream().filter(found -> found.verdict().reason().equals("verified in this version, file unchanged")).map(found -> found.mod().at()).toList();
        if (!Set.copyOf(files).equals(FabricApi.FILES.keySet())) throw new IllegalStateException("Verified only these files of Fabric API: " + files);
        if (!systems.isEmpty()) throw new IllegalStateException("Unexpected protection systems " + systems);
        player.setGameMode(GameType.SURVIVAL);
        var world = player.serverLevel(); var altar = player.blockPosition().offset(3, 0, 0);
        var offset = ManifestationPlanner.oreTable().stream().filter(p -> Math.abs(p.getX()) <= 3 && Math.abs(p.getZ()) <= 3 && p.getY() >= 2).findFirst().orElseThrow();
        var ore = altar.offset(offset);
        world.setBlockAndUpdate(altar, Blocks.LODESTONE.defaultBlockState());
        world.setBlockAndUpdate(ore, Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState());
        ReligionSessions.state(player.server).affiliate(player.getUUID(), Divinity.TYCHE);
        ReligionSessions.influence(player.server).enableArea(InfluenceProtection.area(world, altar), true);
        ReligionSessions.influence(player.server).enableArea(InfluenceProtection.area(world, ore), true);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(ore));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.AMETHYST_SHARD));
        player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND,
            new BlockHitResult(Vec3.atCenterOf(altar), Direction.UP, altar, false));
        var reveal = OreReveal.of(player.getUUID());
        if (reveal == null || !reveal.pos().equals(ore)) throw new IllegalStateException("The ore was not revealed");
        return new Outline(reveal.entity(), ore);
    }
    public static boolean mine(ServerPlayer player, BlockPos ore) {
        return player.gameMode.destroyBlock(ore) && OreReveal.of(player.getUUID()) == null;
    }
}
