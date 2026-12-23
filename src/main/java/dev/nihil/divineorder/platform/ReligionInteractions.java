package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.Religion.Village;
import dev.nihil.divineorder.domain.Religion.VillageFaith;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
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
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
            if (!(player instanceof ServerPlayer p) || !(level instanceof ServerLevel world)) return;
            OreReveal.mined(p, world, pos);
            DivineMarkEffects.mined(p, world, pos, state);
        });
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            var block = level.getBlockState(hit.getBlockPos());
            // An offering to a composter reserved by Ptah. Every other click stays with vanilla.
            if (block.is(Blocks.COMPOSTER)) return player instanceof ServerPlayer p && level instanceof ServerLevel world
                ? DivineManifestations.offer(p, world, hand, hit.getBlockPos()) : InteractionResult.PASS;
            boolean altar = block.is(Blocks.LODESTONE) && player.getItemInHand(hand).is(Items.AMETHYST_SHARD);
            boolean bell = block.is(Blocks.BELL);
            if (!altar && !bell) return InteractionResult.PASS;
            if (level.isClientSide) return InteractionResult.SUCCESS;
            if (!(player instanceof ServerPlayer p) || !(level instanceof ServerLevel world)) return InteractionResult.PASS;
            var service = ReligionSessions.state(p.server);
            long tick = p.server.overworld().getGameTime();
            if (altar) {
                if (p.isShiftKeyDown()) {
                    if (service.attune(p.getUUID())) { tell(p, "message.nihil.attuned"); DivineRites.attuned(p, world, hit.getBlockPos()); }
                    else tell(p, "message.nihil.attune_failed");
                } else {
                    if (service.pray(p.getUUID(), tick)) {
                        tell(p, "message.nihil.prayed");
                        DivineRites.prayed(p, world, hit.getBlockPos(), hand, tick);
                    } else tell(p, "message.nihil.prayer_failed");
                }
                ReligionNetworking.open(p, null);
                return InteractionResult.CONSUME;
            }
            var start = world.structureManager().getStructureWithPieceAt(hit.getBlockPos(), StructureTags.VILLAGE);
            if (!start.isValid()) return InteractionResult.PASS;
            var key = new Village(world.dimension().location().toString(), start.getChunkPos().toLong());
            if (p.isShiftKeyDown()) {
                Divinity before = service.village(key).map(VillageFaith::divinity).orElse(null);
                boolean founded = before == null;
                boolean success = founded ? service.consecrate(key, p.getUUID()) : service.contribute(key, p.getUUID(), tick);
                tell(p, success ? (founded ? "message.nihil.founded" : "message.nihil.offered")
                    : founded ? "message.nihil.found_failed" : "message.nihil.offer_failed");
                if (success) DivineRites.village(p, world, hit.getBlockPos(), key, before);
            }
            var info = service.village(key).map(v -> {
                var values = new ArrayList<Integer>();
                for (var d : Divinity.values()) values.add(v.support().get(d));
                return new ReligionNetworking.VillageInfo(v.divinity().name(), values);
            }).orElseGet(() -> new ReligionNetworking.VillageInfo("", java.util.Collections.nCopies(Divinity.values().length, 0)));
            if (!ReligionNetworking.open(p, info, key)) {
                p.sendSystemMessage(ReligionText.village(info));
                ReligionText.influence(InfluenceNetworking.view(p, key)).forEach(p::sendSystemMessage);
            }
            return InteractionResult.CONSUME;
        });
    }
}
