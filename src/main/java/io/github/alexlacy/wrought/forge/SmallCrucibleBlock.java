package io.github.alexlacy.wrought.forge;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The small crucible: three ingots (the smallest tool head), for precise mixes. It works like the block crucible (set it on a heat source, toss
 * metal in, sneak-use to pour), heats faster, and breaks at a touch, keeping whatever is in it on the item, so it can
 * be filled anywhere, carried to the fire, and carried hot to the mould. What it holds goes on cooling while carried.
 */
public class SmallCrucibleBlock extends CrucibleBlock {
    public static final int CAPACITY = 27;
    private static final VoxelShape SHAPE = Shapes.join(Block.column(8, 0, 8), Block.column(6, 1, 8), BooleanOp.ONLY_FIRST);

    public SmallCrucibleBlock(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }
}
