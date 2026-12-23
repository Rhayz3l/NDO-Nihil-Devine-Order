package dev.nihil.divineorder.platform;

import dev.nihil.divineorder.domain.MarkType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Gameplay effect of blessings and curses. Attribute modifiers are transient and carry the namespaced mark id, so they
 * never touch effects of other sources, are never written to the player file and vanish if the mod is removed.
 * Tyche acts on mined ores and never on the Luck attribute.
 */
final class DivineMarkEffects {
    private DivineMarkEffects() {}
    record Modifier(Holder<Attribute> attribute, double amount, Operation operation) {}

    /** Null for Tyche, whose marks act in {@link #mined}. */
    static Modifier modifier(MarkType type) {
        return switch (type) {
            case BLESSING_ELOAH -> new Modifier(Attributes.MAX_HEALTH, 4, Operation.ADD_VALUE);
            case CURSE_ELOAH -> new Modifier(Attributes.MAX_HEALTH, -4, Operation.ADD_VALUE);
            case BLESSING_PTAH -> new Modifier(Attributes.BLOCK_BREAK_SPEED, 0.15, Operation.ADD_MULTIPLIED_BASE);
            case CURSE_PTAH -> new Modifier(Attributes.BLOCK_BREAK_SPEED, -0.15, Operation.ADD_MULTIPLIED_BASE);
            case BLESSING_TET -> new Modifier(Attributes.FALL_DAMAGE_MULTIPLIER, -0.25, Operation.ADD_MULTIPLIED_BASE);
            case CURSE_TET -> new Modifier(Attributes.FALL_DAMAGE_MULTIPLIER, 0.25, Operation.ADD_MULTIPLIED_BASE);
            case BLESSING_ERIS -> new Modifier(Attributes.ATTACK_DAMAGE, 0.10, Operation.ADD_MULTIPLIED_BASE);
            case CURSE_ERIS -> new Modifier(Attributes.ATTACK_DAMAGE, -0.10, Operation.ADD_MULTIPLIED_BASE);
            case BLESSING_AETHON -> new Modifier(Attributes.BURNING_TIME, -0.5, Operation.ADD_MULTIPLIED_BASE);
            case CURSE_AETHON -> new Modifier(Attributes.BURNING_TIME, 0.5, Operation.ADD_MULTIPLIED_BASE);
            case BLESSING_TYCHE, CURSE_TYCHE -> null;
        };
    }
    static ResourceLocation id(MarkType type) { return ResourceLocation.fromNamespaceAndPath("nihil", type.path()); }

    /** Idempotent. Makes the modifiers of the player equal to its active marks. */
    static void sync(ServerPlayer player) {
        var marks = ReligionSessions.consequences(player.server).marks(player.getUUID(), player.server.overworld().getGameTime());
        for (var type : MarkType.values()) {
            var modifier = modifier(type);
            var attribute = modifier == null ? null : player.getAttribute(modifier.attribute());
            if (attribute == null) continue;
            var mark = marks.get(type.divinity());
            if (mark != null && mark.type() == type) {
                if (!attribute.hasModifier(id(type)))
                    attribute.addTransientModifier(new AttributeModifier(id(type), modifier.amount(), modifier.operation()));
            } else attribute.removeModifier(id(type));
        }
    }
    /** Two extra experience points for a harvested ore, or one extra point of tool wear that never breaks the tool. */
    static void mined(ServerPlayer player, ServerLevel world, BlockPos pos, BlockState state) {
        if (player.hasInfiniteMaterials() || !ManifestationPlanner.ore(state) || state.is(Blocks.ANCIENT_DEBRIS)) return;
        var service = ReligionSessions.consequences(player.server);
        long tick = player.server.overworld().getGameTime();
        var tool = player.getMainHandItem();
        if (service.has(player.getUUID(), MarkType.CURSE_TYCHE, tick)) {
            // This runs before the drops are decided, so the extra wear never breaks the tool.
            if (tool.isDamageableItem() && tool.getDamageValue() < tool.getMaxDamage() - 1) tool.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
        } else if (service.has(player.getUUID(), MarkType.BLESSING_TYCHE, tick) && player.hasCorrectToolForDrops(state)) {
            // An ore recovered whole could be placed and mined again without limit.
            var silkTouch = world.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SILK_TOUCH);
            if (EnchantmentHelper.getItemEnchantmentLevel(silkTouch, tool) == 0) player.giveExperiencePoints(2);
        }
    }
}
