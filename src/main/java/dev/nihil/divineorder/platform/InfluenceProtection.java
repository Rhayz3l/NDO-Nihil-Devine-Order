package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.DivineOpportunity.Area;
import dev.nihil.divineorder.platform.ModSurvey.*;
import dev.nihil.divineorder.platform.WorldProtection.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.io.IOException;
import java.util.*;

/**
 * Decides whether a manifestation may touch a place. Vanilla, the area opened by an operator and every provider must
 * agree. A protection system that nobody can ask, or a mod that nobody has classified, makes the answer unknown, and
 * unknown is a refusal. The mods and the owner's file are read once, while the game starts.
 */
public final class InfluenceProtection {
    private InfluenceProtection() {}
    private static final Logger LOGGER = LoggerFactory.getLogger("NDO");
    static final String CONFIG = "nihil-protection.properties";
    /** Time that all providers together may take in one tick. A later answer is refused, and nobody else is asked in that tick. */
    static final long NANOS_PER_TICK = 100_000_000;
    private static int askedTick = -1;
    private static long spent;
    private static final Set<String> reported = new HashSet<>();
    /**
     * What stands between a manifestation and the world.
     * @param systems every mod that is not known to protect nothing, by mod id
     * @param answered the systems that one of the providers speaks for
     * @param commonApi whether claim mods can also answer through the Common Protection API
     * @param trusted the installed mods that protect nothing, without the libraries packed inside another mod
     */
    record Setup(Map<String, Kind> systems, List<WorldProtection> providers, Set<String> answered, boolean commonApi, List<String> trusted) {}
    private static Setup setup = new Setup(Map.of(), List.of(), Set.of(), false, List.of());

    public static void register() {
        setup = survey(FabricLoader.getInstance());
        // Claim mods register while the game loads, so the result is reported when all of them had the chance.
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            var answering = new TreeSet<>(setup.systems().keySet()); answering.removeAll(uncovered(Operation.REVEAL));
            LOGGER.info("NDO: mods with a say in manifestations {}, answering through a provider {}, mods that protect nothing {}", setup.systems(), answering, setup.trusted());
            var silent = uncovered(Operation.BLOCK, Kind.PROTECTION); var unknown = uncovered(Operation.BLOCK, Kind.UNKNOWN);
            if (!silent.isEmpty()) LOGGER.warn("NDO: every manifestation is denied, because these protection systems do not answer: {}", silent);
            if (!unknown.isEmpty()) LOGGER.warn("NDO: every manifestation is denied, because nobody has classified these mods. Check each of them. " +
                "Those that protect nothing belong in config/{} under non-protection: {}", CONFIG, String.join(",", unknown));
        });
    }
    private static Setup survey(FabricLoader loader) {
        var systems = new TreeMap<String, Kind>();
        var file = loader.getConfigDir().resolve(CONFIG);
        var decisions = Decisions.NONE;
        try { decisions = ModSurvey.read(file); }
        catch (IOException failure) {
            LOGGER.error("NDO: {} cannot be used, so every manifestation is denied", file, failure);
            systems.put(CONFIG, Kind.PROTECTION);
        }
        for (var id : decisions.nonProtection()) if (ModSurvey.KNOWN.contains(id)) LOGGER.warn("NDO: {} protects the world and cannot be declared otherwise", id);
        for (var ids : List.of(decisions.protection(), decisions.nonProtection()))
            for (var id : ids) if (!loader.isModLoaded(id)) LOGGER.warn("NDO: {} names {}, which is not installed", CONFIG, id);
        var trusted = new ArrayList<String>();
        for (var container : loader.getAllMods()) {
            // Minecraft and Java themselves.
            if (container.getMetadata().getType().equals("builtin")) continue;
            var mod = describe(container);
            var kind = ModSurvey.kind(mod, decisions);
            if (kind != Kind.NON_PROTECTION) systems.put(mod.id(), kind);
            else if (container.getContainingMod().isEmpty()) trusted.add(mod.id());
            if (kind == Kind.NON_PROTECTION && decisions.nonProtection().contains(mod.id()) && ModSurvey.describesProtection(mod))
                LOGGER.warn("NDO: {} describes itself as a protection, but {} declares that it protects nothing", mod.id(), CONFIG);
        }
        var providers = new ArrayList<WorldProtection>(); var answered = new HashSet<String>();
        for (var entry : loader.getEntrypointContainers("nihil:protection", WorldProtection.class)) {
            var id = entry.getProvider().getMetadata().getId();
            systems.put(id, Kind.PROTECTION);
            try {
                var provider = entry.getEntrypoint();
                answered.addAll(Set.copyOf(provider.covers())); answered.add(id); providers.add(provider);
            } catch (Exception | LinkageError | AssertionError | StackOverflowError failure) {
                LOGGER.error("NDO: the protection provider of {} did not start, so every manifestation is denied", id, failure);
                systems.put("provider of " + id, Kind.PROTECTION);
            }
        }
        boolean commonApi = loader.isModLoaded(ModSurvey.COMMON_API);
        if (commonApi) providers.add(new CommonProtectionBridge());
        return new Setup(Collections.unmodifiableMap(systems), List.copyOf(providers), Set.copyOf(answered), commonApi, trusted.stream().sorted().toList());
    }
    private static Mod describe(ModContainer container) {
        var mod = container.getMetadata();
        boolean library = container.getContainingMod().isPresent() && container.findPath("fabric.mod.json").map(ModSurvey::passive).orElse(false);
        return new Mod(mod.getId(), mod.getName(), mod.getDescription(), library);
    }
    static Setup setup() { return setup; }
    /** For tests, which describe other installations than their own. */
    static void setup(Setup next) { setup = next; }

    /** Mods that could have a say in this operation and that nobody can ask. While there is one, the answer is no. */
    static List<String> uncovered(Operation operation) { return uncovered(operation, null); }
    /** @param only the kind to look for, or null for all */
    static List<String> uncovered(Operation operation, Kind only) {
        if (setup.systems().isEmpty()) return List.of();
        var registered = registered();
        return setup.systems().entrySet().stream()
            .filter(system -> only == null || system.getValue() == only)
            .filter(system -> system.getValue() != Kind.HIDDEN_ORES || operation == Operation.REVEAL)
            .map(Map.Entry::getKey).filter(id -> !setup.answered().contains(id) && !registered.contains(id)).toList();
    }
    /** Read again each time, because a claim mod can register late or withdraw. */
    private static Set<String> registered() {
        if (!setup.commonApi()) return Set.of();
        try { return CommonProtectionBridge.namespaces(); }
        catch (Exception | LinkageError | AssertionError | StackOverflowError failure) { return Set.of(); }
    }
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
        if (!uncovered(operation).isEmpty()) return false;
        int tick = player.server.getTickCount();
        if (tick != askedTick) { askedTick = tick; spent = 0; }
        for (var provider : setup.providers()) {
            // The world belongs to the server thread, so a slow provider cannot be interrupted, only disbelieved.
            if (spent > NANOS_PER_TICK) return false;
            long start = System.nanoTime();
            Decision decision;
            try { decision = entity == null ? provider.check(player, level, pos, operation) : provider.check(player, level, entity, operation); }
            catch (Exception | LinkageError | AssertionError | StackOverflowError failure) { report(provider, "failed", failure); return false; }
            finally { spent += System.nanoTime() - start; }
            if (spent > NANOS_PER_TICK) { report(provider, "answered too late", null); return false; }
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
