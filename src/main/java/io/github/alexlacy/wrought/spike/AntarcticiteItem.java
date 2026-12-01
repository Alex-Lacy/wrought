package io.github.alexlacy.wrought.spike;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** A cast antarcticite blade (spike 3): see {@link Antarcticite}. */
public class AntarcticiteItem extends Item {
    public AntarcticiteItem(Properties properties) {
        super(properties);
    }

    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity entity, @Nullable EquipmentSlot slot) {
        if (level.getGameTime() % 20 != 0) return;
        if (!Antarcticite.step(stack, Antarcticite.climate(level, entity.blockPosition()))) {
            Antarcticite.boilOff(level, entity.getX(), entity.getY(), entity.getZ());
            stack.setCount(0);
        }
    }
}
