package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.*;
import dev.nihil.divineorder.domain.Religion.Player;
import dev.nihil.divineorder.domain.Religion.Village;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.LoggerFactory;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Compares all consequences at the moment the server stops with those that NDO restores at the next start of the same
 * world. A test cannot do this by itself: this server does not wait between ticks, so what lasts 6000 ticks can end
 * during a single run, before or after the restart.
 */
final class RestartCheck {
    private RestartCheck() {}
    /** Receives its curse and its event while the server stops, so the next start always has something that must still end. */
    static final UUID LATE = UUID.fromString("6d3517c0-05a4-4c87-981d-87437aaab003");
    /** What the last run left, or null in a new world. */
    static List<String> left;
    /** What NDO restored, before the first tick. */
    static ConsequenceArchive restored;

    static void register() {
        // NDO restores and saves in the same events, so one of these comes after it and the other one before it.
        var after = ResourceLocation.fromNamespaceAndPath("nihil_test", "after"); var before = ResourceLocation.fromNamespaceAndPath("nihil_test", "before");
        ServerLifecycleEvents.SERVER_STARTED.addPhaseOrdering(Event.DEFAULT_PHASE, after);
        ServerLifecycleEvents.SERVER_STARTED.register(after, server -> {
            try { left = Files.exists(file(server)) ? Files.readAllLines(file(server)) : null; }
            catch (IOException failure) { throw new UncheckedIOException(failure); }
            restored = ReligionSessions.consequences(server).snapshot(server.overworld().getGameTime());
        });
        ServerLifecycleEvents.SERVER_STOPPING.addPhaseOrdering(before, Event.DEFAULT_PHASE);
        ServerLifecycleEvents.SERVER_STOPPING.register(before, server -> {
            var service = ReligionSessions.consequences(server); long now = server.overworld().getGameTime();
            var site = new DivineEvent.Site("minecraft:overworld", 0, 0, 0);
            service.affiliated(LATE, new Player(100, Divinity.PTAH, Map.of(Divinity.PTAH, 20), 0), null, site, now);
            service.consecrated(LATE, new Village("minecraft:overworld", 13), Divinity.PTAH, site, now);
            var lines = lines(service.snapshot(now));
            try { Files.write(file(server), lines); } catch (IOException failure) { throw new UncheckedIOException(failure); }
            LoggerFactory.getLogger("NDO GameTest").info("Stopped at tick {} with {} consequences", now, lines.size());
        });
    }
    private static Path file(MinecraftServer server) { return server.getWorldPath(LevelResource.ROOT).resolve("nihil-test-consequences.txt"); }
    /** Everything with its value or the ticks that it has left. The clock of this server begins at zero again, so no time of day can be compared. */
    static List<String> lines(ConsequenceArchive archive) {
        var lines = new ArrayList<String>(); long now = archive.gameTime();
        archive.marks().forEach((player, marks) -> marks.values().forEach(mark -> lines.add("mark " + player + " " + mark.type() + " " + (mark.until() - now))));
        archive.relations().forEach((pair, standing) -> lines.add("relation " + pair + " " + standing.value()));
        archive.reputation().forEach((key, standing) -> lines.add("reputation " + key + " " + standing.value()));
        archive.events().forEach(event -> lines.add("event " + event.id() + " " + event.key() + " " + event.site() + " " + (event.end() - now)));
        archive.cooldowns().forEach((key, until) -> lines.add("cooldown " + key + " " + (until - now)));
        Collections.sort(lines);
        return lines;
    }
}
