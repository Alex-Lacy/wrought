package wrought.smith;

import wrought.smith.rule.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The stone anvil: 10 pixels tall, so a standing smith looks down onto the work, with a flat top of 14 by 10 pixels and
 * one slot. A workpiece lying here can be struck with the hammer ({@link Striking}). Its long side runs left to right
 * as the placer sees it. Breaking it drops the anvil and the piece.
 */
public class StoneAnvilBlock extends PieceHolderBlock {
    // Foot, waist and top, for an anvil whose long side runs along X; and the room a piece takes up on the top.
    private static final VoxelShape BODY_X = Shapes.or(Block.box(2, 0, 4, 14, 3, 12), Block.box(4, 3, 5, 12, 7, 11), Block.box(1, 7, 3, 15, 10, 13));
    private static final VoxelShape BODY_Z = Shapes.or(Block.box(4, 0, 2, 12, 3, 14), Block.box(5, 3, 4, 11, 7, 12), Block.box(3, 7, 1, 13, 10, 15));
    /** The piece's space is as tall as a piece is ever drawn, so a shallow look through a tall, slag-swollen bloom is still a look at the anvil. */
    private static final double PIECE_TOP = 10 + Geometry.MAX_DRAWN_PIXELS;
    private static final VoxelShape WITH_PIECE_X = Shapes.or(BODY_X, Block.box(2, 10, 4, 14, PIECE_TOP, 12));
    private static final VoxelShape WITH_PIECE_Z = Shapes.or(BODY_Z, Block.box(4, 10, 2, 12, PIECE_TOP, 14));

    public StoneAnvilBlock(Properties properties) {
        super(properties);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(AXIS, Geometry.axisFor(ctx.getHorizontalDirection()));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        boolean x = state.getValue(AXIS) == Direction.Axis.X;
        if (state.getValue(OCCUPIED)) return x ? WITH_PIECE_X : WITH_PIECE_Z;
        return x ? BODY_X : BODY_Z;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(AXIS) == Direction.Axis.X ? BODY_X : BODY_Z;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof PieceBlockEntity be)) return InteractionResult.PASS;
        if (hand == InteractionHand.MAIN_HAND && stack.getItem() instanceof HammerItem) return InteractionResult.CONSUME;
        if (hand == InteractionHand.MAIN_HAND && (stack.is(SmithContent.PICK_HEAD_PATTERN.get()) || stack.is(SmithContent.BAR_PATTERN.get()))) {
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            Pattern pattern = stack.is(SmithContent.BAR_PATTERN.get()) ? Pattern.BARS : Pattern.PICK_HEAD;
            return Striking.layPattern(level, pos, be, player, pattern) ? InteractionResult.SUCCESS : InteractionResult.CONSUME;
        }
        // Cold bars and offcuts are stacked on the anvil, and an empty hand takes the top one back.
        if (hand == InteractionHand.MAIN_HAND && Stocks.isStock(stack)) return Piling.put(be, stack, level, pos, player, hand);
        if (hand == InteractionHand.MAIN_HAND && stack.isEmpty() && Piling.holdsStock(be)) return Piling.takeTop(be, level, pos, player, hand);
        return Handling.useHolder(be, stack, level, pos, player, hand);
    }
}
