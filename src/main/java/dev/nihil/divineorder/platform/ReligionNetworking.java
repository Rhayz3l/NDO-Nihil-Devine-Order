package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.Divinity;
import dev.nihil.divineorder.domain.Religion;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import java.util.*;

public final class ReligionNetworking {
    private ReligionNetworking() {}
    public record Request(String action, String deity) implements CustomPacketPayload {
        public Request {
            if (action == null || deity == null || action.length() > 16 || deity.length() > 16)
                throw new IllegalArgumentException("Invalid request strings");
            switch (action) {
                case "open", "leave" -> {
                    if (!deity.isEmpty()) throw new IllegalArgumentException("Unexpected deity");
                }
                case "follow" -> Divinity.valueOf(deity);
                default -> throw new IllegalArgumentException("Unknown action");
            }
        }
        public static final Type<Request> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("nihil", "request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.of(
            (b, p) -> { b.writeUtf(p.action, 16); b.writeUtf(p.deity, 16); },
            b -> new Request(b.readUtf(16), b.readUtf(16)));
        @Override public Type<Request> type() { return TYPE; }
    }
    public record VillageInfo(String patron, List<Integer> support) {
        public VillageInfo {
            if (patron == null || patron.length() > 16) throw new IllegalArgumentException("Invalid village patron");
            if (!patron.isEmpty()) Divinity.valueOf(patron);
            if (support == null || support.size() != Divinity.values().length) throw new IllegalArgumentException("Invalid village support count");
            for (Integer n : support) if (n == null || n < 0 || n > 1000) throw new IllegalArgumentException("Invalid village support");
            support = List.copyOf(support);
        }
    }
    public record View(int faith, String patron, String rank, List<Integer> affinities, VillageInfo village) implements CustomPacketPayload {
        public View {
            if (faith < 0 || faith > Religion.MAX_FAITH || patron == null || patron.length() > 16
                || rank == null || rank.length() > 16)
                throw new IllegalArgumentException("Invalid religion view");
            if (!patron.isEmpty()) Divinity.valueOf(patron);
            Religion.Rank.valueOf(rank);
            if (affinities == null || affinities.size() != Divinity.values().length)
                throw new IllegalArgumentException("Invalid affinity count");
            for (Integer n : affinities)
                if (n == null || n < Religion.MIN_AFFINITY || n > Religion.MAX_AFFINITY)
                    throw new IllegalArgumentException("Invalid affinity");
            affinities = List.copyOf(affinities);
        }
        public static final Type<View> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("nihil", "view"));
        public static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC = StreamCodec.of((b, p) -> {
            b.writeVarInt(p.faith); b.writeUtf(p.patron, 16); b.writeUtf(p.rank, 16);
            for (int n : p.affinities) b.writeVarInt(n);
            b.writeBoolean(p.village != null);
            if (p.village != null) {
                b.writeUtf(p.village.patron, 16);
                for (int n : p.village.support) b.writeVarInt(n);
            }
        }, b -> {
            int faith = b.readVarInt(); String patron = b.readUtf(16), rank = b.readUtf(16);
            var values = new ArrayList<Integer>();
            for (var ignored : Divinity.values()) values.add(b.readVarInt());
            VillageInfo village = null;
            if (b.readBoolean()) {
                String villagePatron = b.readUtf(16);
                var support = new ArrayList<Integer>();
                for (var ignored : Divinity.values()) support.add(b.readVarInt());
                village = new VillageInfo(villagePatron, support);
            }
            return new View(faith, patron, rank, values, village);
        });
        @Override public Type<View> type() { return TYPE; }
    }
    private static final RequestGate gate = new RequestGate();
    public static void register() {
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> gate.remove(handler.player.getUUID()));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> gate.clear());
        PayloadTypeRegistry.playC2S().register(Request.TYPE, Request.CODEC);
        PayloadTypeRegistry.playS2C().register(View.TYPE, View.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Request.TYPE, (request, context) -> {
            var p = context.player();
            if (!gate.allow(p.getUUID(), p.server.overworld().getGameTime())) return;
            switch (request.action) {
                case "open" -> {}
                case "leave" -> DivineRites.affiliate(p, null);
                case "follow" -> {
                    DivineRites.affiliate(p, Divinity.valueOf(request.deity));
                }
                default -> { return; }
            }
            open(p, null);
        });
    }
    public static boolean open(ServerPlayer p, VillageInfo village) { return open(p, village, null); }
    static boolean open(ServerPlayer p, VillageInfo village, Religion.Village key) {
        if (!ServerPlayNetworking.canSend(p, View.TYPE)) return false;
        InfluenceNetworking.send(p, key);
        var state = ReligionSessions.state(p.server).player(p.getUUID());
        var values = new ArrayList<Integer>();
        for (var d : Divinity.values()) values.add(state.affinities().get(d));
        ServerPlayNetworking.send(p, new View(state.faith(), state.affiliation() == null ? "" : state.affiliation().name(),
            state.rank().name(), values, village));
        return true;
    }
}
