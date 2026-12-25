package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.Divinity;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.*;
import java.util.Locale;
import java.util.Set;

public final class ReligionCommands {
    private ReligionCommands() {}
    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
            var root = Commands.literal("nihil").executes(ctx -> { open(ctx.getSource().getPlayerOrException()); return 1; });
            root.then(Commands.literal("status").executes(ctx -> { fallback(ctx.getSource().getPlayerOrException()); return 1; }));
            var policy = Commands.literal("influence").requires(source -> source.hasPermission(2));
            for (boolean enabled : new boolean[] { true, false }) {
                policy.then(Commands.literal(enabled ? "allow" : "deny").executes(ctx -> {
                    var p = ctx.getSource().getPlayerOrException();
                    var area = InfluenceProtection.area(p.serverLevel(), p.blockPosition());
                    ReligionSessions.influence(p.server).enableArea(area, enabled);
                    ctx.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(
                        "NDO: " + (enabled ? "enabled " : "disabled ") + area), true);
                    return 1;
                }));
            }
            policy.then(Commands.literal("status").executes(ctx -> {
                // The console stands nowhere, but its owner needs the mods all the same.
                var p = ctx.getSource().getPlayer();
                boolean enabled = p == null || ReligionSessions.influence(p.server).areaEnabled(InfluenceProtection.area(p.serverLevel(), p.blockPosition()));
                if (p != null) ctx.getSource().sendSuccess(() -> ReligionText.text("message.nihil.influence.area",
                    ReligionText.text(enabled ? "message.nihil.influence.enabled" : "message.nihil.influence.disabled")), false);
                var setup = InfluenceProtection.setup();
                ctx.getSource().sendSuccess(() -> ReligionText.text("message.nihil.influence.mods", setup.mods().size()), false);
                for (var found : setup.mods()) ctx.getSource().sendSuccess(() -> ReligionText.text("message.nihil.influence.mod", InfluenceProtection.explain(found)), false);
                var silent = InfluenceProtection.silent(); var unknown = InfluenceProtection.unclassified(); var undecidable = InfluenceProtection.undecidable();
                var silentOres = InfluenceProtection.uncovered(WorldProtection.Operation.REVEAL);
                boolean denied = !InfluenceProtection.uncovered(WorldProtection.Operation.BLOCK).isEmpty();
                if (!silent.isEmpty()) ctx.getSource().sendSuccess(() -> ReligionText.text("message.nihil.influence.uncovered", InfluenceProtection.entries(silent), InfluenceProtection.CONFIG), false);
                if (!unknown.isEmpty()) ctx.getSource().sendSuccess(() -> ReligionText.text("message.nihil.influence.unclassified", InfluenceProtection.CONFIG, String.join(",", unknown)), false);
                if (!undecidable.isEmpty()) ctx.getSource().sendSuccess(() -> ReligionText.text("message.nihil.influence.undecidable", InfluenceProtection.CONFIG, String.join("; ", undecidable)), false);
                if (!denied && !silentOres.isEmpty()) ctx.getSource().sendSuccess(() -> ReligionText.text("message.nihil.influence.hidden_ores", String.join(", ", silentOres)), false);
                boolean paused = InfluenceProtection.paused(ctx.getSource().getServer());
                if (paused) ctx.getSource().sendSuccess(() -> ReligionText.text("message.nihil.influence.paused"), false);
                return enabled && !paused && !denied ? 1 : 0;
            }));
            policy.then(Commands.literal("incidents").executes(ctx -> {
                var incidents = ReligionSessions.influence(ctx.getSource().getServer()).incidents();
                ctx.getSource().sendSuccess(() -> ReligionText.text("message.nihil.incidents", incidents.size()), false);
                for (var incident : incidents.subList(0, Math.min(incidents.size(), 10)))
                    ctx.getSource().sendSuccess(() -> ReligionText.text("message.nihil.incident", incident.outcome().name(), incident.tick(), incident.attempt().toString()), false);
                return incidents.size();
            }).then(Commands.literal("acknowledge").executes(ctx -> {
                int count = ReligionSessions.influence(ctx.getSource().getServer()).acknowledgeIncidents();
                ctx.getSource().sendSuccess(() -> ReligionText.text("message.nihil.incidents.acknowledged", count), true);
                return count;
            })));
            var sin = Commands.literal("sin").requires(source -> source.hasPermission(2));
            sin.then(Commands.literal("status").executes(ctx -> {
                var p = ctx.getSource().getPlayerOrException();
                var registry = ReligionSessions.sinbearers(p.server);
                var characters = registry.charactersOf(p.getUUID());
                ctx.getSource().sendSuccess(() -> Component.literal("NDO sins: " + characters.size() + " character(s)"), false);
                for (var character : characters) {
                    int unlocked = registry.progressionOf(character.id())
                        .map(pr -> pr.unlockedAbilities().values().stream().mapToInt(Set::size).sum()).orElse(0);
                    String path = registry.conversionOf(character.id()).map(c -> c.sin().id).orElse("none");
                    String strongest = registry.strongestSin(character.id()).map(v -> v.id).orElse("-");
                    String line = character.name() + ": path=" + path + ", strongest=" + strongest + ", unlocked=" + unlocked;
                    ctx.getSource().sendSuccess(() -> Component.literal(line), false);
                }
                return characters.size();
            }));
            root.then(policy);
            root.then(sin);
            var follow = Commands.literal("follow");
            for (var d : Divinity.values()) {
                follow.then(Commands.literal(d.name().toLowerCase(Locale.ROOT)).executes(ctx -> {
                    var p = ctx.getSource().getPlayerOrException();
                    tell(p, "message.nihil.followed", ReligionText.name(d));
                    DivineRites.affiliate(p, d);
                    open(p); return 1;
                }));
            }
            dispatcher.register(root.then(follow).then(Commands.literal("leave").executes(ctx -> {
                var p = ctx.getSource().getPlayerOrException();
                tell(p, "message.nihil.left"); DivineRites.affiliate(p, null); open(p); return 1;
            })));
        });
    }
    public static void tell(ServerPlayer p, String key, Object... args) {
        p.sendSystemMessage(ReligionText.text("message.nihil.prefix", ReligionText.text(key, args)));
    }
    public static void open(ServerPlayer p) { if (!ReligionNetworking.open(p, null)) fallback(p); }
    public static void fallback(ServerPlayer p) {
        var player = ReligionSessions.state(p.server).player(p.getUUID());
        p.sendSystemMessage(ReligionText.text("screen.nihil.status", player.faith(), ReligionText.rank(player.rank().name()),
            player.affiliation() == null ? ReligionText.text("screen.nihil.no_patron") : ReligionText.name(player.affiliation())));
        for (var d : Divinity.values()) {
            var line = ReligionText.text("screen.nihil.fallback_row", ReligionText.name(d), player.affinities().get(d))
                .withStyle(s -> s.withColor(d.color).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/nihil follow " + d.name().toLowerCase(Locale.ROOT))));
            p.sendSystemMessage(line);
        }
        ReligionText.influence(InfluenceNetworking.view(p, null)).forEach(p::sendSystemMessage);
        p.sendSystemMessage(ReligionText.text("screen.nihil.leave_link").withStyle(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/nihil leave"))));
    }
}
