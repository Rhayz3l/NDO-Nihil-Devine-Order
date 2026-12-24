package dev.nihil.divineorder.client;

import dev.nihil.divineorder.domain.Divinity;
import dev.nihil.divineorder.platform.ReligionNetworking;
import dev.nihil.divineorder.platform.ReligionText;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;
import java.util.List;

public final class ReligionScreen extends Screen {
    private ReligionNetworking.View view;
    private ScreenLayout layout;
    private boolean guide;
    private int page, scroll, guideHeight;
    public ReligionScreen(ReligionNetworking.View view) {
        super(Component.translatable("screen.nihil.religion")); this.view = view;
    }
    public void update(ReligionNetworking.View next) { view = next; }
    private void request(String action, String deity) {
        if (ClientPlayNetworking.canSend(ReligionNetworking.Request.TYPE))
            ClientPlayNetworking.send(new ReligionNetworking.Request(action, deity));
    }
    private void rebuild() { clearWidgets(); init(); }
    private void toggleGuide() { guide = !guide; scroll = 0; rebuild(); }
    private void button(String key, Runnable action, int x, int y, int w, int h) {
        addRenderableWidget(Button.builder(Component.translatable(key), b -> action.run()).bounds(x, y, w, h).build());
    }
    @Override protected void init() {
        layout = ScreenLayout.fit(width, height);
        int x = layout.left(), y = layout.top(), w = layout.width();
        page = Math.min(page, layout.pages() - 1);
        if (!guide) {
            for (int i = 0; i < layout.rows(); i++) {
                int index = page * layout.rows() + i;
                if (index >= Divinity.values().length) break;
                var d = Divinity.values()[index];
                button("screen.nihil.follow", () -> request("follow", d.name()), x + w - 64, layout.rowY(i), 58, 18);
            }
            button("screen.nihil.leave", () -> request("leave", ""), x + 6, layout.footerY(), Math.min(80, Math.max(1, w / 3 - 10)), 20);
            if (layout.paged()) {
                button("screen.nihil.previous", () -> { if (page > 0) { page--; rebuild(); } }, x + 6, layout.navigationY(), 58, 18);
                button("screen.nihil.next", () -> { if (page + 1 < layout.pages()) { page++; rebuild(); } }, x + w - 64, layout.navigationY(), 58, 18);
            }
        }
        button(guide ? "screen.nihil.back" : "screen.nihil.rites", this::toggleGuide, x + w / 2 - Math.min(60, w / 3 - 10) / 2, layout.footerY(), Math.min(60, w / 3 - 10), 20);
        button("gui.done", this::onClose, x + w - 6 - Math.min(58, w / 3 - 10), layout.footerY(), Math.min(58, w / 3 - 10), 20);
    }
    private List<Component> guideText() {
        var lines = new ArrayList<Component>();
        if (view.village() != null) {
            lines.add(ReligionText.village(view.village()));
            lines.add(Component.literal(" "));
        }
        var influence = NihilClient.influence();
        if (influence != null) {
            lines.add(Component.translatable("screen.nihil.influence"));
            var active = ReligionText.influence(influence);
            if (active.isEmpty()) lines.add(Component.translatable("screen.nihil.influence.none"));
            lines.addAll(active);
            lines.add(Component.literal(" "));
        }
        for (String key : List.of("screen.nihil.guide.prayer", "screen.nihil.guide.attune", "screen.nihil.guide.rank", "screen.nihil.guide.village",
            "screen.nihil.guide.manifestation", "screen.nihil.guide.marks", "screen.nihil.guide.relations")) {
            lines.add(Component.translatable(key)); lines.add(Component.literal(" "));
        }
        return lines;
    }
    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderBackground(g, mouseX, mouseY, delta);
        int x = layout.left(), y = layout.top(), w = layout.width(), h = layout.height();
        g.fill(x, y, x + w, y + h, 0xF0181722);
        g.fill(x, y, x + w, y + 2, 0xFF8946C4);
        g.drawString(font, title, x + 8, y + 6, 0xFFFFFF);
        Component patron = view.patron().isEmpty() ? Component.translatable("screen.nihil.no_patron") : ReligionText.name(Divinity.valueOf(view.patron()));
        Component status = Component.translatable("screen.nihil.status", view.faith(), ReligionText.rank(view.rank()), patron);
        if (font.width(status) <= w - 16) g.drawString(font, status, x + 8, y + 22, 0xDDCCEE);
        else {
            g.drawString(font, Component.translatable("screen.nihil.faith", view.faith()), x + 8, y + 18, 0xDDCCEE);
            g.drawString(font, Component.translatable("screen.nihil.patron", patron, ReligionText.rank(view.rank())), x + 8, y + 31, 0xDDCCEE);
        }
        Divinity hovered = null;
        if (guide) {
            int start = y + 48, end = layout.footerY() - 4;
            var lines = new ArrayList<net.minecraft.util.FormattedCharSequence>();
            for (var c : guideText()) lines.addAll(font.split(c, Math.max(20, w - 20)));
            guideHeight = Math.max(0, lines.size() * 10 - (end - start));
            scroll = Math.max(0, Math.min(scroll, guideHeight));
            g.enableScissor(x + 6, start, x + w - 6, end);
            for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), x + 8, start + i * 10 - scroll, 0xDDCCEE);
            g.disableScissor();
        } else {
            for (int i = 0; i < layout.rows(); i++) {
                int index = page * layout.rows() + i;
                if (index >= Divinity.values().length) break;
                var d = Divinity.values()[index]; int ry = layout.rowY(i);
                g.fill(x + 7, ry + 2, x + 10, ry + 16, 0xFF000000 | d.color);
                if (d.symbol != null) {
                    var icon = Component.literal(String.valueOf((char)(0xE000 + d.ordinal())))
                        .withStyle(s -> s.withFont(ResourceLocation.fromNamespaceAndPath("nihil", "pantheon")));
                    g.drawString(font, icon, x + 13, ry + 3, 0xFFFFFF);
                }
                var label = Component.translatable("screen.nihil.affinity", ReligionText.name(d), view.affinities().get(index));
                if (d.principle != null) {
                    var expanded = Component.translatable("screen.nihil.affinity_principle", ReligionText.name(d),
                        Component.translatable(ReligionText.key(d) + ".principle"), view.affinities().get(index));
                    if (font.width(expanded) < w - 100) label = expanded;
                }
                g.drawString(font, label, x + 28, ry + 5, 0xFF000000 | d.color);
                if (mouseX >= x + 8 && mouseX < x + w - 66 && mouseY >= ry && mouseY < ry + 18) hovered = d;
            }
            if (layout.paged()) g.drawCenteredString(font, Component.translatable("screen.nihil.page", page + 1, layout.pages()),
                x + w / 2, layout.navigationY() + 5, 0xDDCCEE);
            else if (h >= 250) {
                Component hint = view.village() == null ? Component.translatable("screen.nihil.hint", NihilClient.keyName())
                    : Component.translatable("screen.nihil.village.hint");
                g.drawString(font, hint, x + 8, layout.rowY(6) + 2, 0xC8C0D4);
            }
        }
        super.render(g, mouseX, mouseY, delta);
        if (hovered != null) g.renderTooltip(font, ReligionText.detail(hovered), mouseX, mouseY);
    }
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (guide && layout != null && x >= layout.left() && x < layout.left() + layout.width()
            && y >= layout.top() + 48 && y < layout.footerY()) {
            scroll = Math.max(0, Math.min(guideHeight, scroll - (int)Math.signum(vertical) * 20));
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }
    @Override public void renderBackground(GuiGraphics g, int x, int y, float delta) {}
    @Override public boolean isPauseScreen() { return false; }
}
