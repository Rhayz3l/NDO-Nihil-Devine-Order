package dev.nihil.divineorder.client;

import dev.nihil.divineorder.domain.*;
import dev.nihil.divineorder.platform.ClientWorldCheck;
import dev.nihil.divineorder.platform.ClientWorldCheck.Outline;
import dev.nihil.divineorder.platform.InfluenceNetworking.*;
import dev.nihil.divineorder.platform.ReligionNetworking.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Display;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * Opens the religion screen, then a new world where Tyche reveals an ore, takes screenshots and closes the client.
 * Active only with -Dnihil.client-smoke.
 */
public final class ClientSmokeTest implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("NDO GameTest");
    private enum Phase { SCREENS, LOADING, PRAYER, OUTLINE, MINING, DONE }
    private Phase phase = Phase.SCREENS;
    private int step;
    private ReligionScreen screen;
    private CompletableFuture<Outline> prayer;
    private CompletableFuture<Boolean> mining;

    @Override public void onInitializeClient() {
        if (!Boolean.getBoolean("nihil.client-smoke")) return;
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.getOverlay() != null) return;
            try {
                if (phase != Phase.SCREENS) world(client, step++);
                else if (client.screen != null) advance(client, step++);
            } catch (ReflectiveOperationException failure) { throw new IllegalStateException(failure); }
        });
    }
    private void enter(Phase next) { phase = next; step = 0; }
    private void advance(Minecraft client, int now) throws ReflectiveOperationException {
        if (now == 0) {
            var influence = NihilClient.class.getDeclaredField("influence"); influence.setAccessible(true);
            influence.set(null, new InfluenceView(List.of(new MarkInfo(MarkType.BLESSING_PTAH, 180), new MarkInfo(MarkType.CURSE_ERIS, 295)),
                List.of(new RelationInfo(new DivineRelations.Pair(Divinity.PTAH, Divinity.ERIS), -34)),
                List.of(new EventInfo(new DivineEvent.Key(DivineEvent.Type.DISCORD, Divinity.PTAH, Divinity.ERIS), 110)), OptionalInt.of(35)));
            screen = new ReligionScreen(new View(240, "PTAH", "DEVOTEE", List.of(5, 42, 0, -3, 12, 0), new VillageInfo("PTAH", List.of(0, 80, 0, 0, 40, 0))));
            client.setScreen(screen);
        }
        if (client.screen != screen) throw new IllegalStateException("The religion screen closed");
        if (now == 10) shoot(client, "religion");
        if (now == 20) {
            var label = Component.translatable("screen.nihil.rites").getString();
            screen.children().stream().filter(c -> c instanceof Button b && b.getMessage().getString().equals(label)).map(Button.class::cast)
                .findFirst().orElseThrow().onPress();
        }
        if (now == 30) shoot(client, "rites");
        if (now == 40) for (int i = 0; i < 100; i++) screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, -1);
        if (now == 50) shoot(client, "rites-end");
        if (now == 80) {
            enter(Phase.LOADING);
            // The virtual display never gives focus to the window, and a paused server answers nothing.
            client.options.pauseOnLostFocus = false;
            // Loading a world runs client ticks inside itself, so it must not start from one.
            client.tell(() -> client.createWorldOpenFlows().createFreshLevel("ndo-smoke",
                new LevelSettings("NDO smoke test", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                new WorldOptions(1, false, false),
                registries -> registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), null));
        }
    }
    private void world(Minecraft client, int now) {
        if (now > 2400) throw new IllegalStateException("The client stopped at " + phase);
        var server = client.getSingleplayerServer();
        boolean playing = client.level != null && client.player != null && server != null && !server.getPlayerList().getPlayers().isEmpty();
        switch (phase) {
            case LOADING -> {
                if (playing && client.screen == null) enter(Phase.PRAYER);
            }
            case PRAYER -> {
                if (now < 40) return;
                var player = server.getPlayerList().getPlayers().getFirst();
                prayer = server.submit(() -> ClientWorldCheck.pray(player));
                enter(Phase.OUTLINE);
            }
            case OUTLINE -> {
                if (!prayer.isDone()) return;
                var outline = prayer.join();
                // The prayer opens the religion screen, which would cover the ore.
                if (client.screen != null) client.setScreen(null);
                if (now < 60) return;
                if (!(client.level.getEntity(outline.entity()) instanceof Display.BlockDisplay display) || !display.isCurrentlyGlowing() ||
                    !display.blockPosition().equals(outline.pos()) || display.blockRenderState() == null ||
                    !display.blockRenderState().blockState().is(Blocks.DEEPSLATE_DIAMOND_ORE)) throw new IllegalStateException("The client does not show the outline");
                shoot(client, "ore");
                var player = server.getPlayerList().getPlayers().getFirst();
                mining = server.submit(() -> ClientWorldCheck.mine(player, outline.pos()));
                enter(Phase.MINING);
            }
            case MINING -> {
                if (now < 20 || !mining.isDone()) return;
                if (!mining.join()) throw new IllegalStateException("Mining the ore did not end the reveal");
                if (client.level.getEntity(prayer.join().entity()) != null) throw new IllegalStateException("The client still shows the outline");
                LOGGER.info("Client smoke test passed with {}", System.getProperty("nihil.expect-mod", "no other mod"));
                enter(Phase.DONE); client.stop();
            }
            default -> {}
        }
    }
    private static void shoot(Minecraft client, String name) {
        Screenshot.grab(client.gameDirectory, name + ".png", client.getMainRenderTarget(), message -> {});
    }
}
