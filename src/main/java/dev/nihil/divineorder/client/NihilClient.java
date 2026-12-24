package dev.nihil.divineorder.client;

import dev.nihil.divineorder.platform.InfluenceNetworking.InfluenceView;
import dev.nihil.divineorder.platform.ReligionNetworking;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public final class NihilClient implements ClientModInitializer {
    private static KeyMapping key;
    private static InfluenceView influence;
    /** Null on servers that do not send it, such as 0.1.0. */
    static InfluenceView influence() { return influence; }
    public static Component keyName() { return key.getTranslatedKeyMessage(); }
    @Override public void onInitializeClient() {
        key = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.nihil.religion", GLFW.GLFW_KEY_K, "category.nihil"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (key.consumeClick()) {
                if (client.player != null && client.screen == null && ClientPlayNetworking.canSend(ReligionNetworking.Request.TYPE))
                    ClientPlayNetworking.send(new ReligionNetworking.Request("open", ""));
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> influence = null);
        ClientPlayNetworking.registerGlobalReceiver(InfluenceView.TYPE, (view, context) -> influence = view);
        ClientPlayNetworking.registerGlobalReceiver(ReligionNetworking.View.TYPE, (view, context) -> {
            var client = context.client();
            if (client.screen instanceof ReligionScreen screen) screen.update(view);
            else client.setScreen(new ReligionScreen(view));
        });
    }
}
