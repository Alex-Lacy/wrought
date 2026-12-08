package io.github.alexlacy.wrought.roast;

import io.github.alexlacy.wrought.chem.RoastConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * Finishes a campfire roast: a campfire drops its cooked item inside its own block space, so when a marked piece
 * appears, the block it is in says which fire cooked it. A soul campfire roasts at its own temperature, any other
 * campfire at the campfire temperature, for one cook's worth of heat steps (5 hours in quarter-hour steps).
 */
public final class CampfireRoasting {
    private CampfireRoasting() {}

    static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof ItemEntity item)) return;
        ItemStack stack = item.getItem();
        if (!stack.has(RoastComponents.CAMPFIRE_ROAST.get())) return;
        ItemStack roasted = stack.copy();
        finish(roasted, event.getLevel(), item.blockPosition());
        item.setItem(roasted);
    }

    /** Removes the mark and roasts the piece for the fire at {@code pos}. */
    public static void finish(ItemStack stack, Level level, BlockPos pos) {
        stack.remove(RoastComponents.CAMPFIRE_ROAST.get());
        RoastConfig config = RoastingSettings.get();
        BlockState fire = level.getBlockState(pos);
        double temp = fire.is(Blocks.SOUL_CAMPFIRE) ? config.soulCampfireTempC() : config.campfireTempC();
        Roaster.roast(stack, temp, config.campfireSteps(), level.registryAccess());
    }
}
