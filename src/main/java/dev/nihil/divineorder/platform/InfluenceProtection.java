package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.DivineOpportunity.Area;
import dev.nihil.divineorder.platform.ModSurvey.*;
import dev.nihil.divineorder.platform.WorldProtection.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/**
 * Decides whether a manifestation may touch a place. Vanilla, the area opened by an operator and every provider must
 * agree. A protection system that nobody can ask, or a mod that nobody has classified, makes the answer unknown, and
 * unknown is a refusal. This holds for mods packed inside other mods too. The mods and the owner's file are read once,
 * while the game starts.
 *
 * <p>Providers run on the server thread, and nothing can stop a call that does not return. A second thread would not
 * help: reading a block there waits for the server thread, which would be waiting for the answer, and an abandoned
 * call would go on using the world next to it. So NDO calls only providers that were checked, in the version that was
 * checked, to answer from memory. All others are never called, and what they protect stays denied.
 */
public final class InfluenceProtection {
    private InfluenceProtection() {}
    private static final Logger LOGGER = LoggerFactory.getLogger("NDO");
    static final String CONFIG = "nihil-protection.properties";
    /** Time that all providers together may take in one tick. It is measured after each answer, so it is no time limit. */
    static final long NANOS_PER_TICK = 100_000_000;
    /** After a late answer nobody is asked for a minute, so a provider that became slow costs one answer a minute. */
    static final int PAUSE_TICKS = 1200;
    private static int askedTick = -1, resumeTick;
    private static long spent;
    private static final Set<String> reported = new HashSet<>();
    private static final Map<Class<?>, String> authors = new HashMap<>();
    /**
     * What stands between a manifestation and the world.
     * @param systems every mod that is not known to protect nothing, by mod id
     * @param answered the systems that one of the providers speaks for
     * @param commonApi whether claim mods can also answer through the Common Protection API
     * @param askable the mods whose providers may be called, as "id@version"
     * @param mods every loaded mod, also those packed inside another one, with the trusted ones first
     */
    record Setup(Map<String, Kind> systems, List<WorldProtection> providers, Set<String> answered, boolean commonApi, Set<String> askable, List<Found> mods) {
        List<Found> trusted() { return mods.stream().filter(m -> m.verdict().kind() == Kind.NON_PROTECTION).toList(); }
    }
    private static Setup setup = new Setup(Map.of(), List.of(), Set.of(), false, Set.of(), List.of());

    public static void register() {
        var loader = FabricLoader.getInstance();
        setup = survey(loader, loader.getConfigDir().resolve(CONFIG));
        // Claim mods register while the game loads, so the result is reported when all of them had the chance.
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            setup(setup);
            LOGGER.info("NDO: mods that protect nothing: {}", String.join(", ", setup.trusted().stream()
                .map(found -> found.mod().at() + (found.mod().container() == null ? "" : " inside " + found.mod().container())).toList()));
            for (var found : setup.mods()) if (found.verdict().kind() != Kind.NON_PROTECTION) LOGGER.info("NDO: {}", explain(found));
            var silent = silent(); var unknown = unclassified(); var undecidable = undecidable();
            if (!silent.isEmpty()) LOGGER.warn("NDO: every manifestation is denied, because NDO cannot ask {}. Only a provider that was checked to answer " +
                "without waiting is asked. If you have checked one, name its mod under providers in config/{} and restart", entries(silent), CONFIG);
            if (!unknown.isEmpty()) LOGGER.warn("NDO: every manifestation is denied, because nobody has classified these mods in this version. Check each of them, " +
                "name those that protect nothing in config/{} and restart: non-protection={}", CONFIG, String.join(",", unknown));
            if (!undecidable.isEmpty()) LOGGER.warn("NDO: every manifestation is denied, and no line in config/{} can change that: {}", CONFIG, String.join("; ", undecidable));
        });
    }
    /** Reads what is installed and what the owner declared. Nothing changes later: the file is read again only at the next start. */
    static Setup survey(FabricLoader loader, Path file) {
        var mods = new ArrayList<Found>(); var askable = new TreeSet<String>();
        var decisions = Decisions.NONE;
        try { decisions = ModSurvey.read(file); }
        catch (IOException failure) {
            LOGGER.error("NDO: {} cannot be used, so every manifestation is denied", file, failure);
            mods.add(new Found(new Mod(CONFIG, "", CONFIG, "", Set.of(), null, ""), new Verdict(Kind.PROTECTION, "cannot be used, so every manifestation is denied: " + failure.getMessage())));
        }
        // The loader lists what it loaded, packed inside another mod or not. Minecraft and Java themselves are no mods.
        var loaded = loader.getAllMods().stream().filter(mod -> !mod.getMetadata().getType().equals("builtin")).map(InfluenceProtection::describe).toList();
        warn(loaded, decisions);
        var declaring = new ArrayList<>(loader.getEntrypointContainers("nihil:protection", WorldProtection.class));
        for (var found : ModSurvey.judge(loaded, decisions)) {
            var mod = found.mod(); var verdict = found.verdict();
            boolean asked = !verdict.undecidable() && ModSurvey.mayAsk(mod, decisions);
            if (asked) askable.add(mod.at());
            if (!verdict.undecidable() && declaring.stream().anyMatch(entry -> id(entry).equals(mod.id())))
                verdict = new Verdict(Kind.PROTECTION, verdict.kind() == Kind.PROTECTION ? verdict.reason() :
                    "brings a provider for NDO" + (asked ? "" : ", which nobody has checked in this version"), asked ? "" : ModSurvey.PROVIDERS_KEY);
            mods.add(new Found(mod, verdict));
        }
        mods.sort(Comparator.comparing((Found found) -> found.verdict().kind() != Kind.NON_PROTECTION).thenComparing(found -> found.mod().at()));
        var systems = new TreeMap<String, Kind>();
        for (var found : mods) if (found.verdict().kind() != Kind.NON_PROTECTION) systems.put(found.mod().id(), found.verdict().kind());
        var providers = new ArrayList<WorldProtection>(); var answered = new HashSet<String>();
        for (var entry : declaring) {
            // Such a provider is not even created, because its constructor is its code too.
            if (mods.stream().noneMatch(found -> found.mod().id().equals(id(entry)) && askable.contains(found.mod().at()))) continue;
            try {
                var provider = entry.getEntrypoint();
                answered.addAll(Set.copyOf(provider.covers())); answered.add(id(entry)); providers.add(provider);
            } catch (Exception | LinkageError | AssertionError | StackOverflowError failure) {
                LOGGER.error("NDO: the protection provider of {} did not start, so every manifestation is denied", id(entry), failure);
                systems.put("provider of " + id(entry), Kind.PROTECTION);
            }
        }
        // The mod itself, not one that only claims its id.
        boolean commonApi = mods.stream().anyMatch(found -> found.mod().id().equals(ModSurvey.COMMON_API) && found.verdict().kind() == Kind.NON_PROTECTION);
        if (commonApi) providers.add(new CommonProtectionBridge());
        return new Setup(Collections.unmodifiableMap(systems), List.copyOf(providers), Set.copyOf(answered), commonApi, Collections.unmodifiableSet(askable), List.copyOf(mods));
    }
    private static String id(EntrypointContainer<?> entry) { return entry.getProvider().getMetadata().getId(); }
    /** Lines of the file that change nothing, so that the owner does not count on them. */
    private static void warn(List<Mod> loaded, Decisions decisions) {
        for (var list : List.of(decisions.protection(), decisions.nonProtection(), decisions.despiteDescription(), decisions.providers())) for (var entry : list) {
            var id = ModSurvey.id(entry); var installed = loaded.stream().filter(mod -> mod.id().equals(id)).map(Mod::version).toList();
            if (installed.isEmpty() && loaded.stream().noneMatch(mod -> list == decisions.protection() && mod.ids().contains(id))) LOGGER.warn("NDO: {} names {}, which is not installed", CONFIG, entry);
            else if (!entry.equals(id) && installed.stream().noneMatch(version -> entry.equals(id + "@" + version)))
                LOGGER.warn("NDO: {} names {}, but version {} is installed, so the line has no effect", CONFIG, entry, String.join(", ", installed));
        }
    }
    private static String at(ModContainer container) { return container.getMetadata().getId() + "@" + container.getMetadata().getVersion().getFriendlyString(); }
    /** When several mods hold the same file, the loader names one of them. Only a module of Fabric API depends on which, and never gains trust by it. */
    private static Mod describe(ModContainer container) {
        var mod = container.getMetadata();
        return new Mod(mod.getId(), mod.getVersion().getFriendlyString(), mod.getName(), mod.getDescription(), Set.copyOf(mod.getProvides()),
            container.getContainingMod().map(InfluenceProtection::at).orElse(null),
            FabricApi.FILES.containsKey(at(container)) ? FabricApi.content(container.getRootPaths()) : "");
    }
    /**
     * One mod with everything that decides about it: id and version, where it comes from, its group, whether it is
     * trusted, the reason, and the line that would change this if the owner has checked it.
     */
    static String explain(Found found) {
        var kind = found.verdict().kind(); var mod = found.mod();
        if (mod.id().equals(CONFIG)) return CONFIG + " " + found.verdict().reason();
        long parts = setup.mods().stream().filter(other -> mod.at().equals(other.mod().container())).count();
        boolean denied = uncovered(Operation.REVEAL).contains(mod.id());
        // A claim mod registers in the Common Protection API while the game loads, so this is not known before.
        var key = !denied ? "" : !setup.askable().contains(mod.at()) && kind == Kind.PROTECTION && registered(mod) ? ModSurvey.PROVIDERS_KEY : found.verdict().key();
        return String.join(" | ", mod.at(), (mod.container() == null ? "installed by itself" : "inside " + mod.container()) + (parts == 0 ? "" : ", holds " + parts),
            kind.words, kind == Kind.NON_PROTECTION ? "trusted" : !denied ? "a checked provider decides" : kind == Kind.HIDDEN_ORES ? "denies ore reveals" : "denied",
            found.verdict().reason()) + (key.isEmpty() ? "" : " | once checked: " + key + "=" + mod.at());
    }
    /** Whether this very mod registered a provider in the Common Protection API. */
    private static boolean registered(Mod mod) {
        if (setup.commonApi()) try { return CommonProtectionBridge.registered().values().stream().anyMatch(code -> author(code).equals(mod.at())); }
        catch (Exception | LinkageError | AssertionError | StackOverflowError failure) { return false; }
        return false;
    }
    /** The given mods as the owner has to write them. */
    static String entries(List<String> ids) {
        return String.join(",", ids.stream().map(id -> setup.mods().stream().map(Found::mod).filter(mod -> mod.id().equals(id))
            .map(Mod::at).findFirst().orElse(id)).toList());
    }
    static Setup setup() { return setup; }
    /** Starts without a memory of earlier answers. Tests describe other installations than their own. */
    static void setup(Setup next) { setup = next; askedTick = -1; resumeTick = 0; spent = 0; }

    /** What nobody can ask, apart from a file with a mistake, which has a line of its own. */
    static List<String> silent() { return uncovered(Operation.BLOCK, Kind.PROTECTION).stream().filter(id -> !id.equals(CONFIG)).toList(); }
    /** The unknown mods that the owner can classify, the way the file needs them. */
    static List<String> unclassified() { return setup.mods().stream().filter(found -> found.verdict().key().equals(ModSurvey.HARMLESS_KEY)).map(found -> found.mod().at()).toList(); }
    /** The mods that no line can classify, with the reason. */
    static List<String> undecidable() { return setup.mods().stream().filter(found -> found.verdict().undecidable()).map(found -> found.mod().at() + ", " + found.verdict().reason()).toList(); }
    /** Mods that could have a say in this operation and that nobody can ask. While there is one, the answer is no. */
    static List<String> uncovered(Operation operation) { return uncovered(operation, null); }
    /** @param only the kind to look for, or null for all */
    static List<String> uncovered(Operation operation, Kind only) {
        var answered = new HashSet<>(setup.answered()); var refused = new ArrayList<String>();
        // Read again each time, because a claim mod can register late or withdraw.
        if (setup.commonApi()) try {
            CommonProtectionBridge.registered().forEach((provider, code) -> {
                // The API asks all its providers at once, so one that may not be called closes all of them.
                // It answers for the claim mod whose name it carries and for the mod that holds it, which can be another one.
                if (setup.askable().contains(author(code))) { answered.add(provider.getNamespace()); answered.add(ModSurvey.id(author(code))); }
                else if (only == null || only == Kind.PROTECTION) refused.add("provider " + provider + " of " + (author(code).isEmpty() ? "an unknown mod" : author(code)));
            });
        } catch (Exception | LinkageError | AssertionError | StackOverflowError failure) { answered.clear(); refused.add(ModSurvey.COMMON_API); }
        setup.systems().forEach((id, kind) -> {
            // A provider can speak for a known protection. It cannot vouch for a mod that nobody has classified.
            if ((only == null || kind == only) && (kind != Kind.HIDDEN_ORES || operation == Operation.REVEAL) && (kind == Kind.UNKNOWN || !answered.contains(id))) refused.add(id);
        });
        return List.copyOf(refused);
    }
    /** The mod whose file holds a class, as "id@version", or nothing when that is not exactly one. The name of a provider proves nothing. */
    private static String author(Class<?> code) {
        return authors.computeIfAbsent(code, c -> {
            var path = c.getName().replace('.', '/') + ".class";
            var holders = FabricLoader.getInstance().getAllMods().stream().filter(mod -> mod.findPath(path).isPresent()).toList();
            return holders.size() == 1 ? at(holders.getFirst()) : "";
        });
    }
    /** Whether a late answer has closed manifestations for the moment. */
    static boolean paused(MinecraftServer server) { return server.getTickCount() < resumeTick; }
    public static Area area(ServerLevel level, BlockPos pos) {
        return new Area(level.dimension().location().toString(), pos.getX() >> 4, pos.getZ() >> 4);
    }
    public static boolean allowed(ServerPlayer player, ServerLevel level, BlockPos pos, Operation operation, boolean requireArea) {
        return allowed(player, level, pos, null, operation, requireArea);
    }
    /** An entity has an owner and a kind, which can matter more than the ground under it. */
    public static boolean allowed(ServerPlayer player, ServerLevel level, Entity entity, Operation operation, boolean requireArea) {
        return allowed(player, level, entity.blockPosition(), entity, operation, requireArea);
    }
    private static boolean allowed(ServerPlayer player, ServerLevel level, BlockPos pos, Entity entity, Operation operation, boolean requireArea) {
        if (player == null || player.level() != level || !level.isInWorldBounds(pos) || !level.hasChunkAt(pos) ||
            !level.getWorldBorder().isWithinBounds(pos) || !level.mayInteract(player, pos)) return false;
        // The player's own hands could not do it either.
        if (player.gameMode.getGameModeForPlayer() == GameType.SPECTATOR || operation == Operation.BLOCK && !player.mayBuild()) return false;
        if (requireArea && !ReligionSessions.influence(player.server).areaEnabled(area(level, pos))) return false;
        if (paused(player.server) || !uncovered(operation).isEmpty()) return false;
        int tick = player.server.getTickCount();
        if (tick != askedTick) { askedTick = tick; spent = 0; }
        for (var provider : setup.providers()) {
            long start = System.nanoTime();
            Decision decision = null; Throwable problem = null;
            try { decision = entity == null ? provider.check(player, level, pos, operation) : provider.check(player, level, entity, operation); }
            catch (Exception | LinkageError | AssertionError | StackOverflowError failure) { problem = failure; }
            spent += System.nanoTime() - start;
            // The call has already returned: this refuses its answer and avoids the next call, but cannot shorten this one.
            if (spent > NANOS_PER_TICK) { resumeTick = tick + PAUSE_TICKS; report(provider, "answered too late", problem); return false; }
            if (problem != null) { report(provider, "failed", problem); return false; }
            if (decision != Decision.ALLOW) return false;
        }
        return true;
    }
    /** Once for each provider, for the owner. The refusal does not depend on it. */
    private static void report(WorldProtection provider, String problem, Throwable failure) {
        if (reported.add(provider.getClass().getName() + problem))
            LOGGER.warn("NDO: the protection provider {} {}, so manifestations are denied", provider.getClass().getName(), problem, failure);
    }
}
