package io.github.alexlacy.wrought.forge;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/**
 * The smelter's base block (see {@link SmelterBlockEntity}): the corner of the shaft that has the taps on its front.
 * Use ore, metal or fuel on it (or toss them in at the top) to charge it, flint and steel to light it, an empty hand to
 * look inside (see {@link SmelterMenu}), and sneak-use with an empty hand to open or plug a tap: the slag tap aiming at its upper half, the metal tap
 * at its lower half.
 */
public class SmelterBlock extends BaseEntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    /** The upper (slag) tap; {@link #OPEN} is the lower (metal) tap. */
    public static final BooleanProperty SLAG = BooleanProperty.create("slag");
    public static final IntegerProperty HEAT = IntegerProperty.create("heat", 0, 7);

    public SmelterBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LIT, false).setValue(OPEN, false).setValue(SLAG, false).setValue(HEAT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, LIT, OPEN, SLAG, HEAT);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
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
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SmelterBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, Forge.SMELTER_BE.get(), SmelterBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof SmelterBlockEntity be)) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (stack.is(ItemTags.CREEPER_IGNITERS)) {
            if (!level.isClientSide()) {
                if (be.light()) {
                    level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1f, 1f);
                    if (stack.isDamageableItem()) stack.hurtAndBreak(1, player, hand.asEquipmentSlot());
                    else if (!player.getAbilities().instabuild) stack.shrink(1);
                } else Forge.say(player, Component.literal(be.lit ? "The smelter is already burning" : be.height == 0 ? "There is no shaft to light: build it up with fire bricks"
                        : "Nothing to light: add charcoal or coal"), true);
            }
            return InteractionResult.SUCCESS;
        }
        if (stack.is(net.minecraft.world.item.Items.CLAY_BALL)) {
            if (!level.isClientSide()) {
                if (be.patch()) {
                    if (!player.getAbilities().instabuild) stack.shrink(1);
                } else Forge.say(player, Component.literal("The lining is sound"), true);
            }
            return InteractionResult.SUCCESS;
        }
        var charge = be.chargeOf(stack);
        if (charge.isPresent() && hand == InteractionHand.MAIN_HAND) {
            if (!level.isClientSide()) {
                be.survey();
                if (be.accept(charge.get(), stack)) {
                    if (!player.getAbilities().instabuild) stack.shrink(1);
                    level.playSound(null, pos, SoundEvents.STONE_HIT, SoundSource.BLOCKS, 0.5f, 1.0f);
                } else Forge.say(player, Component.literal(be.height == 0 ? "There is no shaft to charge: build it up with fire bricks"
                        : charge.get().carbon() > 0 ? "The shaft is full of fuel" : be.dross > 0 ? "The shaft is full: tap off the slag or the metal" : "The shaft is full"), true);
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof SmelterBlockEntity be)) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (player.isShiftKeyDown() && hit.getLocation().y - pos.getY() > 0.5) {
            if (!be.slagOpen && be.dross <= 0) Forge.say(player, Component.literal("No slag to tap off"), true);
            else be.setSlagTap(!be.slagOpen);
        } else if (player.isShiftKeyDown()) {
            be.setTap(!be.open);
            if (be.open && be.poolState() != MeltBlockEntity.PoolState.MOLTEN)
                Forge.say(player, Component.literal(be.metalNuggets() == 0 ? "Tap open, but the smelter is empty" : be.notRunning()), true);
        } else {
            be.survey();
            if (be.height == 0) Forge.say(player, be.status(), false); // nothing to look into yet: say how it is built
            else player.openMenu(new net.minecraft.world.SimpleMenuProvider((id, inventory, p) -> new SmelterMenu(id,
                    net.minecraft.world.inventory.ContainerLevelAccess.create(level, pos), SmelterMenu.of(be)), Component.translatable("container.wrought.smelter")));
        }
        return InteractionResult.SUCCESS;
    }
}
