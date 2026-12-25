package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.application.ReligionService;
import dev.nihil.divineorder.application.DivineInfluenceService;
import dev.nihil.divineorder.application.FaithConsequenceService;
import dev.nihil.divineorder.application.SinbearerRegistry;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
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
    private static FaithConsequenceService consequences;
    private static SinbearerRegistry sinbearers;
    /** Loaded data that still waits for the world clock. Nothing is saved until it is restored. */
    private static ReligionService.Snapshot pending;
    private ReligionSessions() {}
    public static void register() {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            if (owner != null) throw new IllegalStateException("Religion already loaded");
            var next = new ReligionStore(server.getWorldPath(LevelResource.ROOT).resolve("data/nihil-religion.dat"));
            try {
                var snapshot = next.load();
                var coordinator = new DivineInfluenceService();
                var loaded = ReligionService.restore(snapshot, id -> {
                    influence.invalidatePlayer(id); DivineManifestations.invalidate(id);
                });
                store = next; religion = loaded; influence = coordinator; pending = snapshot; owner = server;
            } catch (IOException e) { throw new UncheckedIOException("Cannot load NDO world data", e); }
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            long now = server.overworld().getGameTime();
            influence = DivineInfluenceService.restore(pending.influence(), now);
            consequences = FaithConsequenceService.restore(pending.consequences(), now);
            sinbearers = SinbearerRegistry.restore(pending.sinbearers());
            pending = null;
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(ReligionSessions::save);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            if (influence != null) influence.clear();
            owner = null; religion = null; store = null; influence = null; consequences = null; sinbearers = null; pending = null;
            DivineManifestations.clear(); DivineEvents.clear();
        });
        ServerTickEvents.END_SERVER_TICK.register(ReligionSessions::tick);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> DivineMarkEffects.sync(handler.player));
        // Transient modifiers belong to the player entity, which is replaced on respawn.
        ServerPlayerEvents.AFTER_RESPAWN.register((before, player, alive) -> DivineMarkEffects.sync(player));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            var id = handler.player.getUUID();
            influence(server).disconnect(id); DivineManifestations.invalidate(id);
            OreReveal.forget(id); DivineEvents.leave(handler.player);
        });
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) -> {
            influence(player.server).invalidatePlayer(player.getUUID()); DivineManifestations.invalidate(player.getUUID());
            OreReveal.forget(player.getUUID());
        });
    }
    private static void tick(MinecraftServer server) {
        long tick = server.overworld().getGameTime();
        var influence = influence(server);
        influence.tick(tick);
        if (influence.acceptsTick(tick)) DivineManifestations.tick(server, tick);
        var consequences = consequences(server);
        consequences.tick(tick);
        DivineEvents.tick(server, tick);
        for (var id : consequences.drainChanged()) {
            var player = server.getPlayerList().getPlayer(id);
            if (player != null) DivineMarkEffects.sync(player);
        }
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
    public static SinbearerRegistry sinbearers(MinecraftServer server) {
        if (server != owner || sinbearers == null || !server.isSameThread())
            throw new IllegalStateException("Invalid sin-bearer access");
        return sinbearers;
    }
    public static FaithConsequenceService consequences(MinecraftServer server) {
        if (server != owner || consequences == null || !server.isSameThread())
            throw new IllegalStateException("Invalid consequence access");
        return consequences;
    }
    public static void save(MinecraftServer server) {
        if (owner != server || religion == null || pending != null ||
            (!religion.dirty() && !influence.dirty() && !consequences.dirty() && !sinbearers.dirty() && !store.recoveryPending())) return;
        var current = state(server);
        var base = current.snapshot();
        long now = server.overworld().getGameTime();
        var snapshot = new ReligionService.Snapshot(base.players(), base.villages(), influence.snapshot(now), consequences.snapshot(now), sinbearers.snapshot());
        try { store.save(snapshot); current.saved(); influence.saved(); consequences.saved(); sinbearers.saved(); }
        catch (IOException e) { throw new UncheckedIOException("Cannot save NDO world data", e); }
    }
}
