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
        if (level.getGameTime() % 20 == 0) {
            Inlays.boilOut(stack, owner);
            Frost.carried(stack, owner);
            if (stack.isEmpty()) return;
            Additives.mend(stack, level);
        }
    }

    /** Every forged blade sweeps, whatever tags it carries. */
    @Override
    public boolean canPerformAction(net.minecraft.world.item.ItemInstance stack, net.neoforged.neoforge.common.ItemAbility ability) {
        if (ability == net.neoforged.neoforge.common.ItemAbilities.SWORD_SWEEP) return type.blade();
        return super.canPerformAction(stack, ability);
    }

    /**
     * Right-click moves of the biggest pieces (see {@link Abilities}): the ultra greatsword guards, or sneaking winds
     * up a heavy blow; the oodachi parries, or sneaking settles into a draw cut; the greatshield blocks, or sneaking is
     * planted. The heavy blow and the draw cut go on the attack button while block and crouch are held.
     */
    @Override
    public net.minecraft.world.InteractionResult use(net.minecraft.world.level.Level level, net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand) {
        boolean main = hand == net.minecraft.world.InteractionHand.MAIN_HAND;
        if (type == ToolType.OODACHI && main) {
            if (player.isShiftKeyDown()) {
                Abilities.startUse(player, Abilities.DRAW_CUT);
                player.startUsingItem(hand);
                return net.minecraft.world.InteractionResult.CONSUME;
            }
            Abilities.parry(player, player.getItemInHand(hand));
            return net.minecraft.world.InteractionResult.CONSUME; // the server swings the arm, and only if the parry isn't locked out
        }
        if (type == ToolType.NAGINATA && main) {
            Abilities.parry(player, player.getItemInHand(hand));
            return net.minecraft.world.InteractionResult.CONSUME;
        }
        if ((type == ToolType.ULTRA_GREATSWORD && main) || type == ToolType.GREATSHIELD) Abilities.startUse(player, type == ToolType.GREATSHIELD ? null : Abilities.HEAVY_BLOW);
        return super.use(level, player, hand);
    }

    @Override
    public int getUseDuration(net.minecraft.world.item.ItemStack stack, net.minecraft.world.entity.LivingEntity user) {
        return type == ToolType.OODACHI ? 72000 : super.getUseDuration(stack, user);
    }

    @Override
    public void onUseTick(net.minecraft.world.level.Level level, net.minecraft.world.entity.LivingEntity user, net.minecraft.world.item.ItemStack stack, int ticksRemaining) {
        if (type.ingots >= 18) Abilities.useTick(user, type, getUseDuration(stack, user) - ticksRemaining);
    }

    @Override
    public boolean releaseUsing(net.minecraft.world.item.ItemStack stack, net.minecraft.world.level.Level level, net.minecraft.world.entity.LivingEntity user, int remainingTime) {
        int used = getUseDuration(stack, user) - remainingTime;
        if (type == ToolType.ULTRA_GREATSWORD || type == ToolType.OODACHI) Abilities.letGo(user); // the blow goes on the attack button, not on letting go
        if (type == ToolType.GREATSHIELD) Abilities.lift(user);
        return super.releaseUsing(stack, level, user, remainingTime);
    }

    public ToolType type() {
        return type;
    }

    @Override
    public <T extends net.minecraft.world.entity.LivingEntity> int damageItem(net.minecraft.world.item.ItemStack stack, int amount, T entity, java.util.function.Consumer<net.minecraft.world.item.ItemStack> onBroken) {
        return Handles.wear(stack, amount, entity);
    }

    /** Two forged tools are two different pieces of metal: they don't merge in the crafting grid or the grindstone. */
    @Override
    public boolean isCombineRepairable(net.minecraft.world.item.ItemStack stack) {
        return false;
    }
}
