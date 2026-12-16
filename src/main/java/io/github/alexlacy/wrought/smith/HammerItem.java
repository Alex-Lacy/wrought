package io.github.alexlacy.wrought.smith;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The stone hammer. On a stone anvil both mouse buttons are blows (right the flat face, left the peen), taken over on
 * the client and sent as a {@link Striking.StrikePayload}. While a player holds one, left-click never breaks an anvil,
 * in any game mode.
 */
public class HammerItem extends Item {
    public HammerItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean canDestroyBlock(ItemStack stack, BlockState state, Level level, BlockPos pos, LivingEntity user) {
        return !(state.getBlock() instanceof StoneAnvilBlock);
    }
}
