package dev.nihil.divineorder.platform;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.resources.ResourceLocation;
import java.util.List;

/** Keeps what NDO found on a server without configuration, then writes the lines that let the tests of everything else run. */
public final class Stranger implements ModInitializer {
    static final String MOD = "nihil_stranger", LIBRARY = "nihil_stranger_library", MODULE = "fabric-sound-api-v1", TWIN = "nihil_twin";
    /** The mod and what the loader takes out of it. Where the real Lithium is installed, the one in here is left out. */
    static final List<String> PARTS = List.of(MOD + "@1.0.0", LIBRARY + "@1.0.0", "lithium@99.0.0", MODULE + "@1.0.23+6573ed8c19", TWIN + "@2.0.0");
    static final boolean EXPECTED = Boolean.getBoolean("nihil.expect-stranger");
    static InfluenceProtection.Setup found;
    static int providersCreated;
    @Override public void onInitialize() {
        // NDO restores its data in the same event, so this comes in a later phase.
        var late = ResourceLocation.fromNamespaceAndPath("nihil_test", "late");
        ServerLifecycleEvents.SERVER_STARTED.addPhaseOrdering(Event.DEFAULT_PHASE, late);
        ServerLifecycleEvents.SERVER_STARTED.register(late, InfluenceGameTest::remember);
        if (EXPECTED) ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            found = InfluenceProtection.setup(); providersCreated = TestProtection.created;
            InfluenceProtection.setup(TrustGameTest.survey(TrustGameTest.accepted()));
        });
    }
}
