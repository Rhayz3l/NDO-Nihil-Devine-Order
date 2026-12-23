package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.Religion.Village;
import dev.nihil.divineorder.domain.DivineOpportunity;
import net.minecraft.world.InteractionHand;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.server.level.*;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import java.util.ArrayList;
import dev.nihil.divineorder.domain.Divinity;
import static dev.nihil.divineorder.platform.ReligionCommands.tell;

public final class ReligionInteractions {
    private ReligionInteractions() {}
    public static void register() {
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            var block = level.getBlockState(hit.getBlockPos());
            boolean altar = block.is(Blocks.LODESTONE) && player.getItemInHand(hand).is(Items.AMETHYST_SHARD);
            boolean bell = block.is(Blocks.BELL);
            if (!altar && !bell) return InteractionResult.PASS;
            if (level.isClientSide) return InteractionResult.SUCCESS;
            if (!(player instanceof ServerPlayer p) || !(level instanceof ServerLevel world)) return InteractionResult.PASS;
            var service = ReligionSessions.state(p.server);
            long tick = p.server.overworld().getGameTime();
            if (altar) {
                if (p.isShiftKeyDown()) {
                    if (service.attune(p.getUUID())) tell(p, "message.nihil.attuned");
                    else tell(p, "message.nihil.attune_failed");
                } else {
                    if (service.pray(p.getUUID(), tick)) {
                        var influence = ReligionSessions.influence(p.server);
                        var religiousState = service.player(p.getUUID());
                        if (influence.acceptsTick(tick)) {
                            var pos = hit.getBlockPos();
                            var area = new DivineOpportunity.Area(world.dimension().location().toString(), pos.getX() >> 4, pos.getZ() >> 4);
                            var prayerHand = hand == InteractionHand.MAIN_HAND ? DivineOpportunity.Hand.MAIN
                                : hand == InteractionHand.OFF_HAND ? DivineOpportunity.Hand.OFF : DivineOpportunity.Hand.UNKNOWN;
                            influence.open(new DivineOpportunity.PrayerContext(p.getUUID(), religiousState.affiliation(), area, prayerHand, tick), religiousState);
                        }
                        tell(p, "message.nihil.prayed");
                    } else tell(p, "message.nihil.prayer_failed");
                }
                ReligionNetworking.open(p, null);
                return InteractionResult.CONSUME;
            }
            var start = world.structureManager().getStructureWithPieceAt(hit.getBlockPos(), StructureTags.VILLAGE);
            if (!start.isValid()) return InteractionResult.PASS;
            var key = new Village(world.dimension().location().toString(), start.getChunkPos().toLong());
            if (p.isShiftKeyDown()) {
                boolean founded = service.village(key).isEmpty();
                boolean success = founded ? service.consecrate(key, p.getUUID()) : service.contribute(key, p.getUUID(), tick);
                tell(p, success ? (founded ? "message.nihil.founded" : "message.nihil.offered")
                    : founded ? "message.nihil.found_failed" : "message.nihil.offer_failed");
            }
            var info = service.village(key).map(v -> {
                var values = new ArrayList<Integer>();
                for (var d : Divinity.values()) values.add(v.support().get(d));
                return new ReligionNetworking.VillageInfo(v.divinity().name(), values);
            }).orElseGet(() -> new ReligionNetworking.VillageInfo("", java.util.Collections.nCopies(Divinity.values().length, 0)));
            if (!ReligionNetworking.open(p, info)) p.sendSystemMessage(ReligionText.village(info));
            return InteractionResult.CONSUME;
        });
    }
}
