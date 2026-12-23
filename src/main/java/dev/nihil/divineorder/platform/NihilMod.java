package dev.nihil.divineorder.platform;

import net.fabricmc.api.ModInitializer;

public final class NihilMod implements ModInitializer {
    @Override public void onInitialize() {
        InfluenceProtection.register();
        ReligionSessions.register();
        ReligionNetworking.register();
        ReligionCommands.register();
        ReligionInteractions.register();
    }
}
