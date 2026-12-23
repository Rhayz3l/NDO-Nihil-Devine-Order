package dev.nihil.divineorder.platform;

import net.fabricmc.api.ModInitializer;

public final class NihilMod implements ModInitializer {
    @Override public void onInitialize() {
        ManifestationPlanner.prepare();
        InfluenceProtection.register();
        ReligionSessions.register();
        ReligionNetworking.register();
        InfluenceNetworking.register();
        ReligionCommands.register();
        ReligionInteractions.register();
    }
}
