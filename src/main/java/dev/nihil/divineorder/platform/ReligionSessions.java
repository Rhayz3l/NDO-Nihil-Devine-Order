package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.application.ReligionService;
import dev.nihil.divineorder.application.DivineInfluenceService;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import dev.nihil.divineorder.persistence.ReligionStore;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import java.io.*;

public final class ReligionSessions {
    private static MinecraftServer owner;
    private static ReligionService religion;
    private static ReligionStore store;
    private static DivineInfluenceService influence;
    private static dev.nihil.divineorder.domain.InfluenceArchive pending;
    private ReligionSessions() {}
    public static void register() {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            if (owner != null) throw new IllegalStateException("Religion already loaded");
            var next = new ReligionStore(server.getWorldPath(LevelResource.ROOT).resolve("data/nihil-religion.dat"));
            try {
                var snapshot = next.load();
                var coordinator = new DivineInfluenceService();
                var loaded = ReligionService.restore(snapshot, id -> influence.invalidatePlayer(id));
                store = next; religion = loaded; influence = coordinator; pending = snapshot.influence(); owner = server;
            } catch (IOException e) { throw new UncheckedIOException("Cannot load NDO world data", e); }
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            influence = DivineInfluenceService.restore(pending, server.overworld().getGameTime());
            pending = null;
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(ReligionSessions::save);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            if (influence != null) influence.clear();
            owner = null; religion = null; store = null; influence = null; pending = null;
            DivineManifestations.clear();
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> influence(server).tick(server.overworld().getGameTime()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> influence(server).disconnect(handler.player.getUUID()));
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) ->
            influence(player.server).invalidatePlayer(player.getUUID()));
    }
    public static ReligionService state(MinecraftServer server) {
        if (server != owner || religion == null || !server.isSameThread()) throw new IllegalStateException("Invalid religion access");
        return religion;
    }
    public static DivineInfluenceService influence(MinecraftServer server) {
        if (server != owner || influence == null || !server.isSameThread())
            throw new IllegalStateException("Invalid influence access");
        return influence;
    }
    public static void save(MinecraftServer server) {
        if (owner != server || religion == null || pending != null ||
            (!religion.dirty() && !influence.dirty() && !store.recoveryPending())) return;
        var current = state(server);
        var base = current.snapshot();
        var snapshot = new ReligionService.Snapshot(base.players(), base.villages(), influence.snapshot(server.overworld().getGameTime()));
        try { store.save(snapshot); current.saved(); influence.saved(); }
        catch (IOException e) { throw new UncheckedIOException("Cannot save NDO world data", e); }
    }
}
