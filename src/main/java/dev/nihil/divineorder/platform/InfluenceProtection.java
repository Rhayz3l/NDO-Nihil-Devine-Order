package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.DivineOpportunity.Area;
import dev.nihil.divineorder.platform.ModSurvey.*;
import dev.nihil.divineorder.platform.WorldProtection.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.ModEnvironment;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.io.IOException;
import java.util.*;

/**
 * Decides whether a manifestation may touch a place. Vanilla, the area opened by an operator and every provider must
 * agree. A protection system that nobody can ask makes the answer unknown, and unknown is a refusal.
 */
public final class InfluenceProtection {
    private InfluenceProtection() {}
    private static final Logger LOGGER = LoggerFactory.getLogger("NDO");
    static final String CONFIG = "nihil-protection.properties";
    /**
     * What stands between a manifestation and the world.
     * @param systems protection systems by mod id
     * @param answered the systems that one of the providers speaks for
     * @param commonApi whether claim mods can also answer through the Common Protection API
     * @param generic the installed mods that protect nothing, without the libraries packed inside another mod
     */
    record Setup(Map<String, Kind> systems, List<WorldProtection> providers, Set<String> answered, boolean commonApi, List<String> generic) {}
    private static Setup setup = new Setup(Map.of(), List.of(), Set.of(), false, List.of());

    public static void register() {
        setup = survey(FabricLoader.getInstance());
        // Claim mods register while the game loads, so the result is reported when all of them had the chance.
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            LOGGER.info("NDO: protection systems {}, generic mods {}", setup.systems().keySet(), setup.generic());
            var silent = uncovered(Operation.BLOCK);
            if (!silent.isEmpty()) LOGGER.warn("NDO: every manifestation is denied, because these protection systems do not answer: {}", silent);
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
        for (var id : decisions.generic()) if (ModSurvey.KNOWN.contains(id)) LOGGER.warn("NDO: {} protects the world and cannot be declared generic", id);
        for (var id : decisions.protection()) if (!loader.isModLoaded(id)) LOGGER.warn("NDO: {} names {}, which is not installed", CONFIG, id);
        var generic = new ArrayList<String>();
        for (var container : loader.getAllMods()) {
            var mod = container.getMetadata();
            if (mod.getType().equals("builtin")) continue;
            var kind = ModSurvey.kind(new Mod(mod.getId(), mod.getName(), mod.getDescription(), mod.getEnvironment() == ModEnvironment.CLIENT), decisions);
            if (kind != Kind.GENERIC) systems.put(mod.getId(), kind);
            else if (container.getContainingMod().isEmpty()) generic.add(mod.getId());
        }
        var providers = new ArrayList<WorldProtection>(); var answered = new HashSet<String>();
        for (var entry : loader.getEntrypointContainers("nihil:protection", WorldProtection.class)) {
            var id = entry.getProvider().getMetadata().getId();
            systems.put(id, Kind.PROTECTION);
            try {
                var provider = entry.getEntrypoint();
                answered.addAll(provider.covers()); answered.add(id); providers.add(provider);
            } catch (RuntimeException | LinkageError failure) {
                LOGGER.error("NDO: the protection provider of {} did not start, so every manifestation is denied", id, failure);
                systems.put("provider of " + id, Kind.PROTECTION);
            }
        }
        boolean commonApi = loader.isModLoaded(ModSurvey.COMMON_API);
        if (commonApi) providers.add(new CommonProtectionBridge());
        return new Setup(Collections.unmodifiableMap(systems), List.copyOf(providers), Set.copyOf(answered), commonApi, generic.stream().sorted().toList());
    }
    static Setup setup() { return setup; }
    /** For tests, which describe other installations than their own. */
    static void setup(Setup next) { setup = next; }

    /** Protection systems that concern this operation and that nobody can ask. While there is one, the answer is no. */
    static List<String> uncovered(Operation operation) {
        if (setup.systems().isEmpty()) return List.of();
        var registered = registered();
        return setup.systems().entrySet().stream()
            .filter(system -> system.getValue() == Kind.PROTECTION || operation == Operation.REVEAL)
            .map(Map.Entry::getKey).filter(id -> !setup.answered().contains(id) && !registered.contains(id)).toList();
    }
    /** Read again each time, because a claim mod can register late or withdraw. */
    private static Set<String> registered() {
        if (!setup.commonApi()) return Set.of();
        try { return CommonProtectionBridge.namespaces(); }
        catch (RuntimeException | LinkageError failure) { return Set.of(); }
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
        if (requireArea && !ReligionSessions.influence(player.server).areaEnabled(area(level, pos))) return false;
        if (!uncovered(operation).isEmpty()) return false;
        for (var provider : setup.providers()) {
            try {
                var decision = entity == null ? provider.check(player, level, pos, operation) : provider.check(player, level, entity, operation);
                if (decision != Decision.ALLOW) return false;
            } catch (RuntimeException | LinkageError failure) { return false; }
        }
        return true;
    }
}
