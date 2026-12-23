package dev.nihil.divineorder;

import dev.nihil.divineorder.domain.*;
import org.junit.jupiter.api.Test;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import static org.junit.jupiter.api.Assertions.*;

/** A missing key would throw in the middle of a rite, so every literal and every computed key is checked. */
class LanguageTest {
    @Test void everyKeyUsedByTheCodeExists() throws Exception {
        var keys = new HashSet<String>();
        var json = Files.readString(Path.of("src/main/resources/assets/nihil/lang/en_us.json"));
        var entry = Pattern.compile("(?m)^  \"([^\"]+)\": \"").matcher(json);
        while (entry.find()) assertTrue(keys.add(entry.group(1)));
        // Any other percent sign makes Minecraft show the raw text.
        assertFalse(Pattern.compile("%(?!s)").matcher(json.replace("%%", "")).find());
        var used = new TreeSet<String>();
        var literal = Pattern.compile("\"((?:message|screen|mark|event|stance|regard|rank|divinity|key|category)\\.nihil[a-z0-9_.]*[a-z0-9_])\"");
        try (var files = Files.walk(Path.of("src/main/java"))) {
            for (var file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                var match = literal.matcher(Files.readString(file));
                while (match.find()) used.add(match.group(1));
            }
        }
        for (var type : ManifestationType.values()) used.add("message.nihil.manifestation." + type.id().substring("nihil:".length()));
        for (var type : MarkType.values()) used.add("mark.nihil." + type.path() + ".effect");
        for (var type : DivineEvent.Type.values()) { used.add("event.nihil." + type.path()); used.add("message.nihil." + type.path()); }
        for (var stance : DivineRelations.Stance.values()) used.add("stance.nihil." + stance.name().toLowerCase(Locale.ROOT));
        for (var regard : Reputation.Regard.values()) used.add("regard.nihil." + regard.name().toLowerCase(Locale.ROOT));
        assertTrue(used.size() > 60);
        used.removeAll(keys);
        assertEquals(Set.of(), used);
    }
}
