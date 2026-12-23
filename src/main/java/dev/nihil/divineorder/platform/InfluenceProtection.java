package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.DivineOpportunity.Area;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import java.util.List;

public final class InfluenceProtection {
    private static List<WorldProtection> providers = List.of();
    private static List<String> unrecognizedMods = List.of();
    private InfluenceProtection() {}
    public static void register() {
        var loader = FabricLoader.getInstance();
        providers = List.copyOf(loader.getEntrypoints("nihil:protection", WorldProtection.class));
        unrecognizedMods = loader.getAllMods().stream().map(m -> m.getMetadata().getId()).filter(id ->
            !id.equals("minecraft") && !id.equals("java") && !id.equals("fabricloader") &&
            !id.equals("fabric-api") && !id.startsWith("fabric-") && !id.equals("mixinextras") &&
            !id.equals("nihil") && !(loader.isDevelopmentEnvironment() && id.equals("nihil_test"))).sorted().toList();
    }
    /** Mods that may protect the world without telling NDO. While this is not empty every operation is denied. */
    static List<String> uncovered() { return providers.isEmpty() ? unrecognizedMods : List.of(); }
    static int providerCount() { return providers.size(); }
    public static Area area(ServerLevel level, BlockPos pos) {
        return new Area(level.dimension().location().toString(), pos.getX() >> 4, pos.getZ() >> 4);
    }
    public static boolean allowed(ServerPlayer player, ServerLevel level, BlockPos pos, WorldProtection.Operation operation,
                                  boolean requireArea) {
        if (player == null || player.level() != level || !level.isInWorldBounds(pos) || !level.hasChunkAt(pos) ||
            !level.getWorldBorder().isWithinBounds(pos) || !level.mayInteract(player, pos)) return false;
        if (requireArea && !ReligionSessions.influence(player.server).areaEnabled(area(level, pos))) return false;
        if (!uncovered().isEmpty()) return false;
        for (var provider : providers) {
            try {
                if (provider.check(player, level, pos, operation) != WorldProtection.Decision.ALLOW) return false;
            } catch (RuntimeException failure) { return false; }
        }
        return true;
    }
}
