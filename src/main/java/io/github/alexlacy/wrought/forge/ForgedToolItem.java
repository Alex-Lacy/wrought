package io.github.alexlacy.wrought.forge;

import net.minecraft.world.item.Item;

/** A forged tool or weapon: head plus handle. Its stats live on the stack, worked out from the head's metal at assembly. */
public class ForgedToolItem extends Item {
    private final ToolType type;

    public ForgedToolItem(ToolType type, Item.Properties properties) {
        super(properties);
        this.type = type;
    }

    /** A tool hafted hot keeps cooling; once cold the heat goes. */
    @Override
    public void inventoryTick(net.minecraft.world.item.ItemStack stack, net.minecraft.server.level.ServerLevel level, net.minecraft.world.entity.Entity owner,
                              net.minecraft.world.entity.@org.jspecify.annotations.Nullable EquipmentSlot slot) {
        PartItem.dropHeatWhenCold(stack, level.getGameTime());
    }

    /** Every forged blade sweeps, whatever tags it carries. */
    @Override
    public boolean canPerformAction(net.minecraft.world.item.ItemInstance stack, net.neoforged.neoforge.common.ItemAbility ability) {
        if (ability == net.neoforged.neoforge.common.ItemAbilities.SWORD_SWEEP) return type.blade();
        return super.canPerformAction(stack, ability);
    }

    /** The ultra greatsword's right-click: a guard, or sneaking, the wind-up of a heavy blow (see {@link Abilities}). */
    @Override
    public net.minecraft.world.InteractionResult use(net.minecraft.world.level.Level level, net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand) {
        if (type == ToolType.ULTRA_GREATSWORD && hand == net.minecraft.world.InteractionHand.MAIN_HAND) Abilities.startUse(player);
        return super.use(level, player, hand);
    }

    @Override
    public void onUseTick(net.minecraft.world.level.Level level, net.minecraft.world.entity.LivingEntity user, net.minecraft.world.item.ItemStack stack, int ticksRemaining) {
        if (type == ToolType.ULTRA_GREATSWORD) Abilities.useTick(user, getUseDuration(stack, user) - ticksRemaining);
    }

    @Override
    public boolean releaseUsing(net.minecraft.world.item.ItemStack stack, net.minecraft.world.level.Level level, net.minecraft.world.entity.LivingEntity user, int remainingTime) {
        if (type == ToolType.ULTRA_GREATSWORD) Abilities.release(stack, user, getUseDuration(stack, user) - remainingTime);
        return super.releaseUsing(stack, level, user, remainingTime);
    }

    public ToolType type() {
        return type;
    }
}
