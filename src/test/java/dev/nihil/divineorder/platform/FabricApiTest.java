package dev.nihil.divineorder.platform;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.nihil.divineorder.platform.ModSurvey.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.*;
import java.net.URI;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;
import java.util.zip.*;
import static org.junit.jupiter.api.Assertions.*;

/** The list of verified files against the real Fabric API, as the Maven of Fabric and Modrinth distribute it. */
class FabricApiTest {
    @TempDir Path temp;
    /** The build names the files. Without them these tests must fail, because they would show nothing. */
    private static List<Path> distributed() {
        var files = Arrays.stream(System.getProperty("nihil.fabric-api", "").split(File.pathSeparator)).filter(name -> !name.isEmpty()).map(Path::of).toList();
        assertEquals(2, files.size(), "The build does not name both downloads of Fabric API");
        return files;
    }
    private static JsonObject metadata(byte[] jar) throws IOException {
        try (var zip = new ZipInputStream(new ByteArrayInputStream(jar))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry())
                if (entry.getName().equals("fabric.mod.json")) return JsonParser.parseString(new String(zip.readAllBytes(), "UTF-8")).getAsJsonObject();
        }
        throw new IOException("No fabric.mod.json");
    }
    /** All files by mod: the outer one first, then those that it declares as nested. */
    private static Map<String, byte[]> files(Path distributed) throws IOException {
        var files = new LinkedHashMap<String, byte[]>(); var outer = metadata(Files.readAllBytes(distributed));
        files.put(at(outer), Files.readAllBytes(distributed));
        try (var zip = new ZipFile(distributed.toFile())) {
            for (var nested : outer.getAsJsonArray("jars")) {
                byte[] jar = zip.getInputStream(zip.getEntry(nested.getAsJsonObject().get("file").getAsString())).readAllBytes();
                assertNull(files.put(at(metadata(jar)), jar), "Two modules with one id");
                // Nothing inside a module goes unseen.
                assertFalse(metadata(jar).has("jars"), at(metadata(jar)));
            }
        }
        return files;
    }
    private static String at(JsonObject mod) { return mod.get("id").getAsString() + "@" + mod.get("version").getAsString(); }

    @Test void theListIsWhatPeopleDownload() throws IOException {
        for (var file : distributed()) {
            var real = new TreeMap<String, String>();
            files(file).forEach((mod, jar) -> real.put(mod, FabricApi.sha256(jar)));
            assertEquals(lines(FabricApi.FILES), lines(real), file.toString());
        }
    }
    private static String lines(Map<String, String> files) { return files.entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).collect(Collectors.joining("\n")); }

    /** From the files on the disk to the verdicts, as in the game. Then one module is replaced by a file that only looks like it. */
    @Test void aReplacedModuleIsRefused() throws Exception {
        var mods = new ArrayList<Mod>();
        for (var file : files(distributed().getFirst()).entrySet()) {
            var jar = Files.write(temp.resolve(file.getKey() + ".jar"), file.getValue());
            var metadata = metadata(file.getValue()); var provides = new TreeSet<String>();
            if (metadata.has("provides")) metadata.getAsJsonArray("provides").forEach(id -> provides.add(id.getAsString()));
            try (var zip = open(jar)) {
                mods.add(new Mod(metadata.get("id").getAsString(), metadata.get("version").getAsString(), metadata.get("name").getAsString(), metadata.get("description").getAsString(),
                    provides, mods.isEmpty() ? null : mods.getFirst().at(), FabricApi.content(roots(zip))));
            }
        }
        for (var found : ModSurvey.judge(mods, Decisions.NONE)) assertEquals("verified in this version, file unchanged", found.verdict().reason(), found.mod().at());
        for (int i = 0; i < mods.size(); i++) {
            var real = mods.get(i); var jar = temp.resolve(real.at() + ".jar");
            // The same mod with one more file, for example a Java service.
            try (var zip = FileSystems.newFileSystem(jar)) { Files.writeString(zip.getPath("added.txt"), "x"); }
            var changed = new ArrayList<>(mods);
            try (var zip = open(jar)) {
                changed.set(i, new Mod(real.id(), real.version(), real.name(), real.description(), real.provides(), real.container(), FabricApi.content(roots(zip))));
            }
            var found = ModSurvey.judge(changed, Decisions.NONE);
            assertEquals("its file is not the verified one of Fabric API", found.get(i).verdict().reason(), real.at());
            // Without the file that holds them, no module is proven.
            assertEquals(real.container() == null ? 0 : mods.size() - 1, found.stream().filter(f -> f.verdict().kind() == Kind.NON_PROTECTION).count(), real.at());
        }
    }
    /** Opened the way Fabric Loader does it. */
    private static FileSystem open(Path jar) throws Exception {
        var file = jar.toUri();
        return FileSystems.newFileSystem(new URI("jar:" + file.getScheme(), file.getHost(), file.getPath(), file.getFragment()), Map.of());
    }
    private static List<Path> roots(FileSystem zip) { return List.of(zip.getRootDirectories().iterator().next()); }

    @Test void theContentIsThatOfTheLoadedFile() throws Exception {
        for (var name : List.of("plain", "with space + plus", "50% of #1", "perch\u00e9 no", "a!b")) {
            var folder = Files.createDirectories(temp.resolve(name)); var jar = folder.resolve("lib-1.0+x.jar");
            try (var zip = new ZipOutputStream(Files.newOutputStream(jar))) { zip.putNextEntry(new ZipEntry("fabric.mod.json")); zip.write('{'); zip.write('}'); zip.closeEntry(); }
            try (var zip = open(jar)) {
                assertEquals(FabricApi.sha256(Files.readAllBytes(jar)), FabricApi.content(roots(zip)), name);
                // Several places are not one file, and a folder is not a distributed file.
                assertEquals("", FabricApi.content(List.of(roots(zip).getFirst(), roots(zip).getFirst())));
                assertEquals("", FabricApi.content(List.of(folder)));
                assertEquals("", FabricApi.content(List.of()));
                var away = Files.move(jar, folder.resolve("away"));
                assertEquals("", FabricApi.content(roots(zip)), "A file that is gone");
                Files.move(away, jar);
            }
        }
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", FabricApi.sha256(new byte[0]));
    }
}
