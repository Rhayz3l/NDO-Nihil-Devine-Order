package dev.nihil.divineorder.client;

import dev.nihil.divineorder.domain.*;
import dev.nihil.divineorder.platform.InfluenceNetworking.*;
import dev.nihil.divineorder.platform.ReligionNetworking.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import org.slf4j.LoggerFactory;
import java.util.*;

/** Opens the religion screen without a world, takes screenshots and closes the client. Active only with -Dnihil.client-smoke. */
public final class ClientSmokeTest implements ClientModInitializer {
    private int step;
    private ReligionScreen screen;
    @Override public void onInitializeClient() {
        if (!Boolean.getBoolean("nihil.client-smoke")) return;
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.getOverlay() != null || client.screen == null) return;
            try { advance(client, step++); }
            catch (ReflectiveOperationException failure) { throw new IllegalStateException(failure); }
        });
    }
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
        if (now == 80) { LoggerFactory.getLogger("NDO GameTest").info("Client smoke test passed"); client.stop(); }
    }
    private static void shoot(Minecraft client, String name) {
        Screenshot.grab(client.gameDirectory, name + ".png", client.getMainRenderTarget(), message -> {});
    }
}
