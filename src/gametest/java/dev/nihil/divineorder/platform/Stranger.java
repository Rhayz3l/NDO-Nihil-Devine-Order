package dev.nihil.divineorder.platform;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import java.util.HashSet;
import java.util.TreeMap;

/** Keeps what NDO found on a server with an unclassified mod, then hides that mod from the tests of everything else. */
public final class Stranger implements ModInitializer {
    static final String MOD = "nihil_stranger", LIBRARY = "nihil_stranger_library";
    static final boolean EXPECTED = Boolean.getBoolean("nihil.expect-stranger");
    static InfluenceProtection.Setup found;
    @Override public void onInitialize() {
        if (EXPECTED) ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            found = InfluenceProtection.setup();
            var systems = new TreeMap<>(found.systems()); systems.remove(MOD);
            InfluenceProtection.setup(new InfluenceProtection.Setup(systems, found.providers(), new HashSet<>(found.answered()), found.commonApi(), found.trusted()));
        });
    }
}
