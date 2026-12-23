package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.Divinity;
import dev.nihil.divineorder.domain.Religion.Village;
import dev.nihil.divineorder.persistence.ReligionStore;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.*;
import java.util.UUID;
import org.slf4j.LoggerFactory;

public class ReligionGameTest implements FabricGameTest {
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void worshipAndSave(GameTestHelper helper) throws Exception {
        var world = helper.getLevel();
        var server = world.getServer();
        var player = helper.makeMockServerPlayerInLevel();
        if (!ReligionText.name(Divinity.ELOAH).getString().equals("Eloah"))
            throw new AssertionError("Text fallback failed");
        var commands = server.getCommands();
        commands.performPrefixedCommand(player.createCommandSourceStack(), "nihil follow eloah");
        var service = ReligionSessions.state(server);
        if (service.player(player.getUUID()).affiliation() != Divinity.ELOAH) throw new AssertionError("Command failed");
        commands.performPrefixedCommand(player.createCommandSourceStack(), "nihil status");
        commands.performPrefixedCommand(player.createCommandSourceStack(), "nihil leave");
        if (service.player(player.getUUID()).affiliation() != null) throw new AssertionError("Leave failed");
        commands.performPrefixedCommand(player.createCommandSourceStack(), "nihil follow eloah");
        commands.performPrefixedCommand(player.createCommandSourceStack(), "nihil");
        helper.setBlock(1, 1, 1, Blocks.LODESTONE);
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.AMETHYST_SHARD));
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        UseBlockCallback.EVENT.invoker().interact(player, world, InteractionHand.MAIN_HAND, hit);
        if (service.player(player.getUUID()).faith() != 10) throw new AssertionError("Prayer failed");
        long now = server.overworld().getGameTime();
        if (!service.pray(player.getUUID(), now + 1200) || !service.pray(player.getUUID(), now + 2400))
            throw new AssertionError("Prayer transition failed");
        player.setShiftKeyDown(true);
        UseBlockCallback.EVENT.invoker().interact(player, world, InteractionHand.MAIN_HAND, hit);
        player.setShiftKeyDown(false);
        if (service.player(player.getUUID()).faith() != 5 || service.player(player.getUUID()).affinities().get(Divinity.ELOAH) != 11)
            throw new AssertionError("Attunement failed");
        var founder = UUID.randomUUID();
        var village = new Village("minecraft:overworld", founder.getMostSignificantBits());
        service.affiliate(founder, Divinity.PTAH);
        for (int i = 0; i < 10; i++) service.pray(founder, i * 1200L);
        if (!service.consecrate(village, founder) || !service.contribute(village, founder, 0))
            throw new AssertionError("Village transitions failed");
        // This marker is restored by SERVER_STARTING on a subsequent run in the same test world.
        var marker = UUID.fromString("6d3517c0-05a4-4c87-981d-87437aaab001");
        var prior = service.player(marker);
        if (prior.affiliation() == null) {
            service.affiliate(marker, Divinity.TYCHE);
            if (!service.pray(marker, 0)) throw new AssertionError("Marker prayer failed");
            LoggerFactory.getLogger("NDO GameTest").info("Created restart marker");
        } else {
            if (prior.affiliation() != Divinity.TYCHE || prior.faith() != 10)
                throw new AssertionError("Restart marker not restored");
            LoggerFactory.getLogger("NDO GameTest").info("Verified restored restart marker");
        }
        server.saveEverything(true, true, true);
        if (service.dirty()) throw new AssertionError("Save did not clear dirty state");
        var saved = new ReligionStore(server.getWorldPath(LevelResource.ROOT).resolve("data/nihil-religion.dat")).load();
        if (saved.players().get(player.getUUID()).faith() != 5 ||
            saved.villages().get(village).support().get(Divinity.PTAH) != 60)
            throw new AssertionError("Save failed");
        helper.succeed();
    }
}
