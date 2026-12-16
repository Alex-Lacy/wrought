package io.github.alexlacy.wrought.smith;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A piece lying on top of a sturdy block: a thin block whose block entity holds the piece and draws it. No player can
 * break it, in any game mode; it is picked up, with tongs or (once cool) a bare hand. If its support goes or an
 * explosion reaches it, it drops its piece as an item. Fluids flow around it and pistons cannot move it. A piece here
 * cannot be struck: it needs an anvil.
 */
public class RestingPieceBlock extends PieceHolderBlock {
    private static final VoxelShape OUTLINE_X = Block.box(2, 0, 4, 14, 3.5, 12), OUTLINE_Z = Block.box(4, 0, 2, 12, 3.5, 14);
    private static final VoxelShape PLATE_X = Block.box(2, 0, 4, 14, 1, 12), PLATE_Z = Block.box(4, 0, 2, 12, 1, 14);

    public RestingPieceBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(AXIS) == Direction.Axis.X ? OUTLINE_X : OUTLINE_Z;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(AXIS) == Direction.Axis.X ? PLATE_X : PLATE_Z;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction toNeighbour, BlockPos neighbourPos,
                                     BlockState neighbour, RandomSource random) {
        if (toNeighbour == Direction.DOWN && !canSurvive(state, level, pos)) return Blocks.AIR.defaultBlockState();
        return super.updateShape(state, level, ticks, pos, toNeighbour, neighbourPos, neighbour, random);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof PieceBlockEntity be)) return InteractionResult.PASS;
        if (hand == InteractionHand.MAIN_HAND && stack.getItem() instanceof HammerItem) {
            Handling.say(player, "needs_anvil");
            return level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.CONSUME;
        }
        return Handling.useHolder(be, stack, level, pos, player, hand);
    }
}
