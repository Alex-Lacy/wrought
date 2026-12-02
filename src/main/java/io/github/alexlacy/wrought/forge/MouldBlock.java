package io.github.alexlacy.wrought.forge;

import com.mojang.serialization.MapCodec;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * A sandstone mould, carved on the stonecutter: a low block with the shape's cavity on top. The crucible pours into
 * it; an empty hand reads it, or lifts the casting out once it has set.
 *
 * <p>The biggest shapes are carved as a left and a right half. Set side by side, facing the same way, they are one
 * mould: one cavity, one pool of metal, whichever half is poured into. A half on its own still takes metal, but only
 * ever gives a cake.
 */
public class MouldBlock extends BaseEntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<Content> CONTENT = EnumProperty.create("content", Content.class);
    public static final IntegerProperty HEAT = IntegerProperty.create("heat", 0, 7);
    private static final VoxelShape SHAPE = Block.column(16, 0, 6);

    public enum Content implements StringRepresentable {
        EMPTY, MOLTEN, SET;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** A whole mould, or which half of a two-block one. */
    public enum Side { WHOLE, LEFT, RIGHT }

    private final MouldShape shape;
    private final Side side;

    public MouldBlock(MouldShape shape, Side side, Properties properties) {
        super(properties);
        this.shape = shape;
        this.side = side;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(CONTENT, Content.EMPTY).setValue(HEAT, 0));
    }

    public MouldShape shape() {
        return shape;
    }

    public Side side() {
        return side;
    }

    /** Where this half's other half belongs: the right half sits to the right of the left, seen along their facing. */
    static BlockPos partnerPos(BlockPos pos, Direction facing, Side side) {
        return pos.relative(side == Side.LEFT ? facing.getClockWise() : facing.getCounterClockWise());
    }


    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, CONTENT, HEAT);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        if (side != Side.WHOLE) // set next to its other half, a half turns to match it
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockState there = ctx.getLevel().getBlockState(ctx.getClickedPos().relative(d));
                if (there.getBlock() instanceof MouldBlock other && other.shape == shape && other.side != side && other.side != Side.WHOLE
                        && partnerPos(ctx.getClickedPos(), there.getValue(FACING), side).equals(ctx.getClickedPos().relative(d)))
                    return defaultBlockState().setValue(FACING, there.getValue(FACING));
            }
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MouldBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, Forge.MOULD_BE.get(), MouldBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof MouldBlockEntity clicked)) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        MouldBlockEntity be = clicked.master();
        if (be.nuggets == 0 || be.molten()) {
            Forge.say(player, be.status(), false);
            return InteractionResult.SUCCESS;
        }
        MouldBlockEntity other = be.partner();
        ItemStack casting = be.takeCasting();
        Forge.give(player, casting);
        level.playSound(null, pos, SoundEvents.STONE_BREAK, SoundSource.BLOCKS, 0.6f, 1.3f);
        for (MouldBlockEntity worn : other == null ? java.util.List.of(be) : java.util.List.of(be, other)) {
            if (worn.pours < MouldBlockEntity.LIFE) continue;
            BlockPos at = worn.getBlockPos();
            level.destroyBlock(at, false);
            ((ServerLevel) level).sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SANDSTONE.defaultBlockState()),
                    at.getX() + 0.5, at.getY() + 0.2, at.getZ() + 0.5, 20, 0.3, 0.1, 0.3, 0.1);
            Forge.say(player, Component.literal("The mould cracks: it has given all its pours"), true);
        }
        return InteractionResult.SUCCESS;
    }
}
