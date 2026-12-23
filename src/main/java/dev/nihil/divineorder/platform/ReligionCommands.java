package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.Divinity;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.*;
import java.util.Locale;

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
            root.then(policy);
            var follow = Commands.literal("follow");
            for (var d : Divinity.values()) {
                follow.then(Commands.literal(d.name().toLowerCase(Locale.ROOT)).executes(ctx -> {
                    var p = ctx.getSource().getPlayerOrException();
                    ReligionSessions.state(p.server).affiliate(p.getUUID(), d);
                    tell(p, "message.nihil.followed", ReligionText.name(d));
                    open(p); return 1;
                }));
            }
            dispatcher.register(root.then(follow).then(Commands.literal("leave").executes(ctx -> {
                var p = ctx.getSource().getPlayerOrException();
                ReligionSessions.state(p.server).affiliate(p.getUUID(), null);
                tell(p, "message.nihil.left"); open(p); return 1;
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
        p.sendSystemMessage(ReligionText.text("screen.nihil.leave_link").withStyle(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/nihil leave"))));
    }
}
