package dev.nihil.divineorder;

import dev.nihil.divineorder.domain.*;
import dev.nihil.divineorder.platform.InfluenceNetworking.*;
import dev.nihil.divineorder.platform.ReligionNetworking.*;
import dev.nihil.divineorder.platform.RequestGate;
import dev.nihil.divineorder.client.ScreenLayout;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.core.RegistryAccess;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class NetworkingTest {
    private static List<Integer> values() { return List.of(-100, 0, 1, 25, 99, 100); }
    @Test void rejectsInvalidRequestsBeforeAnyMutation() {
        assertDoesNotThrow(() -> new Request("follow", "ELOAH"));
        assertDoesNotThrow(() -> new Request("open", ""));
        assertThrows(IllegalArgumentException.class, () -> new Request("set_faith", "1000"));
        assertThrows(IllegalArgumentException.class, () -> new Request("follow", "UNKNOWN"));
        assertThrows(IllegalArgumentException.class, () -> new Request("leave", "ELOAH"));
        assertThrows(IllegalArgumentException.class, () -> new Request("open", "ELOAH"));
        assertThrows(IllegalArgumentException.class, () -> new Request(null, ""));
        assertThrows(IllegalArgumentException.class, () -> new Request("follow", "A".repeat(17)));
    }
    @Test void viewValidationAndWireRoundTrip() {
        var info = new VillageInfo("TET", List.of(1, 2, 3, 4, 5, 6));
        var view = new View(1000, "ELOAH", "EXEMPLAR", values(), info);
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            View.CODEC.encode(buf, view);
            assertEquals(view, View.CODEC.decode(buf));
            // Exercise the decoder with an invalid faith and otherwise valid fields.
            buf.writeVarInt(1001); buf.writeUtf("ELOAH", 16); buf.writeUtf("INITIATE", 16);
            values().forEach(buf::writeVarInt); buf.writeBoolean(false);
            assertThrows(IllegalArgumentException.class, () -> View.CODEC.decode(buf));
        } finally { buf.release(); }
        assertThrows(IllegalArgumentException.class, () -> new View(-1, "", "INITIATE", values(), null));
        assertThrows(IllegalArgumentException.class, () -> new View(0, "OTHER", "INITIATE", values(), null));
        assertThrows(IllegalArgumentException.class, () -> new View(0, "", "OTHER", values(), null));
        assertThrows(IllegalArgumentException.class, () -> new View(0, "", "INITIATE", List.of(1), null));
        assertThrows(IllegalArgumentException.class, () -> new View(0, "", "INITIATE", List.of(0,0,0,0,0,101), null));
        assertThrows(IllegalArgumentException.class, () -> new VillageInfo("ELOAH", List.of(-1,0,0,0,0,0)));
    }
    @Test void influenceViewValidationAndWireRoundTrip() {
        var relation = new RelationInfo(new DivineRelations.Pair(Divinity.PTAH, Divinity.ERIS), -31);
        var view = new InfluenceView(List.of(new MarkInfo(MarkType.CURSE_ERIS, 300), new MarkInfo(MarkType.BLESSING_PTAH, 60)), List.of(relation),
            List.of(new EventInfo(new DivineEvent.Key(DivineEvent.Type.DISCORD, Divinity.PTAH, Divinity.ERIS), 120),
                new EventInfo(new DivineEvent.Key(DivineEvent.Type.ASCENDANCY, Divinity.TET, null), 5)), OptionalInt.of(-42));
        for (var sent : List.of(view, new InfluenceView(List.of(), List.of(), List.of(), OptionalInt.empty()))) {
            var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
            try {
                InfluenceView.CODEC.encode(buf, sent);
                assertEquals(sent, InfluenceView.CODEC.decode(buf)); assertEquals(0, buf.readableBytes());
                buf.writeVarInt(1000);
                assertThrows(IllegalArgumentException.class, () -> InfluenceView.CODEC.decode(buf));
            } finally { buf.release(); }
        }
        assertThrows(IllegalArgumentException.class, () -> new MarkInfo(MarkType.CURSE_ERIS, -1));
        assertThrows(IllegalArgumentException.class, () -> new RelationInfo(relation.pair(), 101));
        assertThrows(IllegalArgumentException.class, () -> new InfluenceView(List.of(), List.of(relation, relation), List.of(), OptionalInt.empty()));
        assertThrows(IllegalArgumentException.class, () -> new InfluenceView(List.of(), List.of(), List.of(), OptionalInt.of(101)));
    }
    @Test void repeatedRequestsAreLimitedPerPlayerAndResetOnDisconnect() {
        var gate = new RequestGate(); var a = UUID.randomUUID(); var b = UUID.randomUUID();
        assertTrue(gate.allow(a, 10)); assertFalse(gate.allow(a, 10));
        assertTrue(gate.allow(b, 10)); assertFalse(gate.allow(a, 14)); assertTrue(gate.allow(a, 15));
        gate.remove(a); assertTrue(gate.allow(a, 15));
        gate.clear(); assertTrue(gate.allow(b, 10)); assertFalse(gate.allow(a, -1));
    }
    @Test void layoutsReserveSeparateRowsNavigationAndFooter() {
        for (int[] size : List.of(new int[]{240, 160}, new int[]{320, 180}, new int[]{854, 480}, new int[]{1920, 1080})) {
            var l = ScreenLayout.fit(size[0], size[1]);
            assertTrue(l.left() >= 0 && l.top() >= 0);
            assertTrue(l.left() + l.width() <= size[0] && l.top() + l.height() <= size[1]);
            assertTrue(l.rowY(l.rows() - 1) + 18 <= (l.paged() ? l.navigationY() : l.footerY()));
            if (l.paged()) assertTrue(l.navigationY() + 18 <= l.footerY());
            assertTrue(l.pages() * l.rows() >= 6);
        }
    }
}
