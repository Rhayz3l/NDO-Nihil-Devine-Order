package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.Divinity;
import dev.nihil.divineorder.domain.Religion.Rank;
import net.minecraft.network.chat.Component;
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
}
