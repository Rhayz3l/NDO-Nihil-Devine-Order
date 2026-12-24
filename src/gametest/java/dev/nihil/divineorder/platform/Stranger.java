package dev.nihil.divineorder.platform;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

/** Keeps what NDO found on a server without configuration, then writes the lines that let the tests of everything else run. */
public final class Stranger implements ModInitializer {
    static final String MOD = "nihil_stranger", LIBRARY = "nihil_stranger_library";
    static final boolean EXPECTED = Boolean.getBoolean("nihil.expect-stranger");
    static InfluenceProtection.Setup found;
    static int providersCreated;
    @Override public void onInitialize() {
        if (EXPECTED) ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            found = InfluenceProtection.setup(); providersCreated = TestProtection.created;
            InfluenceProtection.setup(TrustGameTest.survey(TrustGameTest.ACCEPTED));
        });
    }
}
