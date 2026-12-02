package io.github.alexlacy.wrought.forge;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The forge's shelf: a low brick ledge set against a hearth, with two places for a piece. The inner place (nearest
 * the hearth) sits in the fire at forging heat; the outer place is only warm, about 200 to 350 C depending on how hard
 * the fire is blown, which is where hardened steel is tempered. Use a piece on a place to lay it there; an empty hand
 * takes it back.
 */
public class ShelfBlock extends BaseEntityBlock {
    /** Points at the hearth. */
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Block.column(16, 0, 8);

    public ShelfBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    /** Faces a hearth beside it if there is one, otherwise the way the player faces. */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        for (Direction d : Direction.Plane.HORIZONTAL)
            if (ctx.getLevel().getBlockState(ctx.getClickedPos().relative(d)).getBlock() instanceof HearthBlock) return defaultBlockState().setValue(FACING, d);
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
        return new ShelfBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, Forge.SHELF_BE.get(), ShelfBlockEntity::serverTick);
    }

    /** 0 for the inner place (the half nearest the hearth), 1 for the outer. */
    static int slotAt(BlockState state, BlockPos pos, BlockHitResult hit) {
        Direction f = state.getValue(FACING);
        double along = (hit.getLocation().x - pos.getX() - 0.5) * f.getStepX() + (hit.getLocation().z - pos.getZ() - 0.5) * f.getStepZ();
        return along >= 0 ? 0 : 1;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof ShelfBlockEntity be) || !ShelfBlockEntity.heatable(stack)) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        int slot = slotAt(state, pos, hit);
        if (!be.items[slot].isEmpty()) slot = 1 - slot;
        if (!be.items[slot].isEmpty()) {
            Forge.say(player, Component.literal("Both places on the shelf are taken"), true);
            return InteractionResult.SUCCESS;
        }
        be.put(slot, stack.split(1));
        level.playSound(null, pos, SoundEvents.STONE_PLACE, SoundSource.BLOCKS, 0.5f, 1.5f);
        Forge.say(player, Component.literal(slot == 0 ? "In the fire" : "On the warm ledge"), true);
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof ShelfBlockEntity be)) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        int slot = slotAt(state, pos, hit);
        if (be.items[slot].isEmpty()) slot = 1 - slot;
        if (be.items[slot].isEmpty()) Forge.say(player, be.status(), false);
        else Forge.give(player, be.take(slot));
        return InteractionResult.SUCCESS;
    }
}
