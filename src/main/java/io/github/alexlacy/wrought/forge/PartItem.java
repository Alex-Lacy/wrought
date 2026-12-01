package io.github.alexlacy.wrought.forge;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * A piece of worked metal: a tool head or blade (with its tool type), an alloy ingot, a metal cake or slag. It carries
 * {@code wrought:metal} and, while hot, {@code wrought:heat}, which it sheds once cold so cold pieces stack again.
 */
public class PartItem extends Item {
    private final @Nullable ToolType type;

    public PartItem(@Nullable ToolType type, Item.Properties properties) {
        super(properties);
        this.type = type;
    }

    /** The tool this is the head of, or null for ingots, cakes and slag. */
    public @Nullable ToolType type() {
        return type;
    }

    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, @Nullable EquipmentSlot slot) {
        dropHeatWhenCold(stack, level.getGameTime());
        if (type != null && level.getGameTime() % 20 == 0) Frost.carried(stack, owner);
    }

    public static void dropHeatWhenCold(ItemStack stack, long now) {
        Heat h = stack.get(Forge.HEAT.get());
        if (h != null && (now & 15) == 0 && h.at(now) < Heat.COLD) stack.remove(Forge.HEAT.get());
    }
}
