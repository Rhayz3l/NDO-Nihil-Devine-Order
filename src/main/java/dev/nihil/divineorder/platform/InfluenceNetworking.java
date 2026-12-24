package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.*;
import dev.nihil.divineorder.domain.DivineRelations.Pair;
import dev.nihil.divineorder.domain.Religion.Village;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import java.util.*;

/**
 * Read-only view of marks, relations, reputation and events. It uses its own versioned channel, so the 0.1.0 payloads
 * keep their layout and mixed 0.1.0 and 0.2.0 installations still understand each other.
 */
public final class InfluenceNetworking {
    private InfluenceNetworking() {}
    public record MarkInfo(MarkType type, int seconds) {
        public MarkInfo { Objects.requireNonNull(type); if (seconds < 0 || seconds > DivineMark.MAX_DURATION) throw new IllegalArgumentException("Invalid mark duration"); }
    }
    public record RelationInfo(Pair pair, int value) {
        public RelationInfo { Objects.requireNonNull(pair); if (value < Standing.MIN || value > Standing.MAX) throw new IllegalArgumentException("Invalid relation"); }
    }
    public record EventInfo(DivineEvent.Key event, int seconds) {
        public EventInfo { Objects.requireNonNull(event); if (seconds < 0 || seconds > event.type().duration) throw new IllegalArgumentException("Invalid event duration"); }
    }
    /** Reputation is empty outside a consecrated village. Relations list only the pairs that are not neutral zero. */
    public record InfluenceView(List<MarkInfo> marks, List<RelationInfo> relations, List<EventInfo> events, OptionalInt reputation) implements CustomPacketPayload {
        public InfluenceView {
            marks = List.copyOf(marks); relations = List.copyOf(relations); events = List.copyOf(events);
            if (marks.size() > Divinity.values().length || marks.stream().map(m -> m.type().divinity()).distinct().count() != marks.size() ||
                relations.size() > 15 || relations.stream().map(RelationInfo::pair).distinct().count() != relations.size() ||
                events.size() > ConsequenceArchive.MAX_EVENTS) throw new IllegalArgumentException("Invalid influence view");
            if (reputation.isPresent() && (reputation.getAsInt() < Standing.MIN || reputation.getAsInt() > Standing.MAX))
                throw new IllegalArgumentException("Invalid reputation");
        }
        public static final Type<InfluenceView> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("nihil", "influence_v1"));
        public static final StreamCodec<RegistryFriendlyByteBuf, InfluenceView> CODEC = StreamCodec.of(InfluenceView::write, InfluenceView::read);
        private static void write(RegistryFriendlyByteBuf b, InfluenceView v) {
            b.writeVarInt(v.marks.size());
            for (var mark : v.marks) { b.writeUtf(mark.type.id(), 64); b.writeVarInt(mark.seconds); }
            b.writeVarInt(v.relations.size());
            for (var relation : v.relations) { b.writeUtf(relation.pair.first().name(), 16); b.writeUtf(relation.pair.second().name(), 16); b.writeVarInt(relation.value); }
            b.writeVarInt(v.events.size());
            for (var info : v.events) {
                b.writeUtf(info.event.type().id(), 64); b.writeUtf(info.event.divinity().name(), 16);
                b.writeUtf(info.event.other() == null ? "" : info.event.other().name(), 16); b.writeVarInt(info.seconds);
            }
            b.writeBoolean(v.reputation.isPresent());
            if (v.reputation.isPresent()) b.writeVarInt(v.reputation.getAsInt());
        }
        private static int size(RegistryFriendlyByteBuf b, int max) {
            int n = b.readVarInt();
            if (n < 0 || n > max) throw new IllegalArgumentException("Invalid influence view size");
            return n;
        }
        private static InfluenceView read(RegistryFriendlyByteBuf b) {
            var marks = new ArrayList<MarkInfo>();
            for (int n = size(b, Divinity.values().length); n > 0; n--) marks.add(new MarkInfo(MarkType.byId(b.readUtf(64)), b.readVarInt()));
            var relations = new ArrayList<RelationInfo>();
            for (int n = size(b, 15); n > 0; n--)
                relations.add(new RelationInfo(new Pair(Divinity.valueOf(b.readUtf(16)), Divinity.valueOf(b.readUtf(16))), b.readVarInt()));
            var events = new ArrayList<EventInfo>();
            for (int n = size(b, ConsequenceArchive.MAX_EVENTS); n > 0; n--) {
                var type = DivineEvent.Type.byId(b.readUtf(64)); var divinity = Divinity.valueOf(b.readUtf(16)); String other = b.readUtf(16);
                events.add(new EventInfo(new DivineEvent.Key(type, divinity, other.isEmpty() ? null : Divinity.valueOf(other)), b.readVarInt()));
            }
            return new InfluenceView(marks, relations, events, b.readBoolean() ? OptionalInt.of(b.readVarInt()) : OptionalInt.empty());
        }
        @Override public Type<InfluenceView> type() { return TYPE; }
    }
    public static void register() { PayloadTypeRegistry.playS2C().register(InfluenceView.TYPE, InfluenceView.CODEC); }

    static InfluenceView view(ServerPlayer p, Village village) {
        var service = ReligionSessions.consequences(p.server);
        long tick = p.server.overworld().getGameTime();
        var marks = service.marks(p.getUUID(), tick).values().stream().map(m -> new MarkInfo(m.type(), (int) ((m.until() - tick + 19) / 20))).toList();
        var relations = new ArrayList<RelationInfo>();
        for (var a : Divinity.values()) for (var b : Divinity.values()) {
            if (a.ordinal() >= b.ordinal()) continue;
            int value = service.relation(a, b, tick);
            if (value != 0) relations.add(new RelationInfo(new Pair(a, b), value));
        }
        var events = service.events(tick).stream().map(e -> new EventInfo(e.key(), (int) ((e.end() - tick + 19) / 20))).toList();
        return new InfluenceView(marks, relations, events,
            village == null || ReligionSessions.state(p.server).village(village).isEmpty() ? OptionalInt.empty() : OptionalInt.of(service.reputation(p.getUUID(), village, tick)));
    }
    /** Sent before the religion view, which opens or refreshes the screen. */
    static void send(ServerPlayer p, Village village) {
        if (ServerPlayNetworking.canSend(p, InfluenceView.TYPE)) ServerPlayNetworking.send(p, view(p, village));
    }
}
