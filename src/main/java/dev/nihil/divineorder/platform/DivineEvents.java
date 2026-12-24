package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.DivineEvent;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import static dev.nihil.divineorder.platform.ReligionCommands.tell;

/** Delivers the pulses of active events to the players nearby. Uses the player list of one world, never its chunks. */
final class DivineEvents {
    private DivineEvents() {}
    static final int PLAYERS_PER_PULSE = 32;
    private static final Map<UUID, ServerBossEvent> bars = new HashMap<>();

    static void clear() { bars.values().forEach(ServerBossEvent::removeAllPlayers); bars.clear(); }
    static void leave(ServerPlayer player) { bars.values().forEach(bar -> bar.removePlayer(player)); }
    static ServerBossEvent bar(UUID event) { return bars.get(event); }

    static void tick(MinecraftServer server, long tick) {
        var service = ReligionSessions.consequences(server);
        if (!bars.isEmpty()) {
            var live = new HashSet<UUID>();
            service.events(tick).forEach(e -> live.add(e.id()));
            bars.entrySet().removeIf(entry -> {
                if (live.contains(entry.getKey())) return false;
                entry.getValue().removeAllPlayers(); return true;
            });
        }
        for (var event : service.duePulses(tick)) pulse(server, event, tick);
    }
    private static void pulse(MinecraftServer server, DivineEvent event, long tick) {
        var dimension = ResourceLocation.tryParse(event.site().dimension());
        var world = dimension == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        if (world == null) return;
        var center = new Vec3(event.site().x() + 0.5, event.site().y() + 0.5, event.site().z() + 0.5);
        var present = new ArrayList<ServerPlayer>();
        for (var player : world.players()) {
            if (present.size() == PLAYERS_PER_PULSE) break;
            if (player.isAlive() && !player.isSpectator() && player.distanceToSqr(center) <= DivineEvent.RADIUS * DivineEvent.RADIUS) present.add(player);
        }
        var bar = bars.computeIfAbsent(event.id(), id -> new ServerBossEvent(ReligionText.event(event.key()),
            BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.PROGRESS));
        bar.setProgress(Math.clamp((float) (event.end() - tick) / (event.end() - event.start()), 0, 1));
        for (var player : List.copyOf(bar.getPlayers())) if (!present.contains(player)) bar.removePlayer(player);
        var service = ReligionSessions.consequences(server);
        var religion = ReligionSessions.state(server);
        for (var player : present) {
            if (!bar.getPlayers().contains(player)) {
                bar.addPlayer(player);
                tell(player, "message.nihil." + event.type().path(), ReligionText.name(event.divinity()),
                    event.other() == null ? ReligionText.name(event.divinity()) : ReligionText.name(event.other()));
            }
            DivineRites.report(player, null, service.pulse(event, player.getUUID(), religion.player(player.getUUID()), tick));
        }
    }
}
