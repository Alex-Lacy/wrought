package io.github.alexlacy.wrought.smelt;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Kept so bellows from older saves still load; the speed now comes from the redstone signal ({@link BellowsBlock#speed}). */
public class BellowsBlockEntity extends BlockEntity {
    public BellowsBlockEntity(BlockPos pos, BlockState state) {
        super(BloomeryContent.BELLOWS_BE.get(), pos, state);
    }
}
