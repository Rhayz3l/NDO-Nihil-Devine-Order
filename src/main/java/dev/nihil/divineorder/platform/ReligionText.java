package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.*;
import dev.nihil.divineorder.domain.Religion.Rank;
import dev.nihil.divineorder.domain.Reputation.Regard;
import net.minecraft.network.chat.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.io.*;
import java.nio.charset.StandardCharsets;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

public final class ReligionText {
    private ReligionText() {}
    private static final JsonObject ENGLISH = loadEnglish();
    private static JsonObject loadEnglish() {
        try (var stream = ReligionText.class.getResourceAsStream("/assets/nihil/lang/en_us.json")) {
            if (stream == null) throw new IllegalStateException("Missing NDO language resource");
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    /** The fallback also renders on clients without the NDO resource pack. */
    public static net.minecraft.network.chat.MutableComponent text(String key, Object... args) {
        if (!ENGLISH.has(key)) throw new IllegalArgumentException("Missing translation: " + key);
        return Component.translatableWithFallback(key, ENGLISH.get(key).getAsString(), args);
    }
    public static String key(Divinity d) { return "divinity.nihil." + d.name().toLowerCase(Locale.ROOT); }
    public static Component name(Divinity d) { return text(key(d) + ".name"); }
    public static Component rank(String rank) { return text("rank.nihil." + Rank.valueOf(rank).name().toLowerCase(Locale.ROOT)); }
    public static Component detail(Divinity d) {
        var key = key(d);
        var identity = text(key + ".identity");
        var pronouns = text(key + ".pronouns");
        if (d.symbol == null) return text("screen.nihil.detail_plain", name(d), identity, pronouns);
        return text("screen.nihil.detail", name(d), identity, pronouns, text(key + ".symbol"));
    }
    public static Component village(ReligionNetworking.VillageInfo info) {
        if (info == null || info.patron().isEmpty()) return text("screen.nihil.village.unclaimed");
        var text = text("screen.nihil.village.patron", name(Divinity.valueOf(info.patron()))).copy();
        for (var d : Divinity.values()) text.append(text("screen.nihil.village.support", name(d), info.support().get(d.ordinal())));
        return text;
    }
    public static Component effect(MarkType type) { return text("mark.nihil." + type.path() + ".effect"); }
    public static Component regard(Regard regard) { return text("regard.nihil." + regard.name().toLowerCase(Locale.ROOT)); }
    public static Component event(DivineEvent.Key event) {
        var key = "event.nihil." + event.type().path();
        return event.other() == null ? text(key, name(event.divinity())) : text(key, name(event.divinity()), name(event.other()));
    }
    private static String time(int seconds) { return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60); }
    /** One line for each mark, event, relation and the local reputation. Used by the screen and by the chat fallback. */
    public static List<Component> influence(InfluenceNetworking.InfluenceView view) {
        var lines = new ArrayList<Component>();
        for (var mark : view.marks())
            lines.add(text(mark.type().kind() == MarkType.Kind.BLESSING ? "screen.nihil.blessing" : "screen.nihil.curse",
                name(mark.type().divinity()), effect(mark.type()), time(mark.seconds())));
        for (var event : view.events()) lines.add(text("screen.nihil.event", event(event.event()), time(event.seconds())));
        for (var relation : view.relations())
            lines.add(text("screen.nihil.relation", name(relation.pair().first()), name(relation.pair().second()),
                text("stance.nihil." + DivineRelations.Stance.of(relation.value()).name().toLowerCase(Locale.ROOT)), relation.value()));
        if (view.reputation().isPresent())
            lines.add(text("screen.nihil.reputation", regard(Regard.of(view.reputation().getAsInt())), view.reputation().getAsInt()));
        return lines;
    }
}
