package wrought.bloomery;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.TriState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jspecify.annotations.Nullable;
import wrought.smith.Handling;
import wrought.smith.SmithContent;

/**
 * The bloomery's hearth: a clay arch at ground level with the shaft on top (burn feel-check spec, section 2). It holds
 * everything the furnace knows ({@link HearthBlockEntity}). Everything is a right-click:
 * <ul>
 * <li>charcoal, ore or a cold bloom feeds the fire, here or on the shaft;</li>
 * <li>a torch, flint and steel or a fire charge lights it;</li>
 * <li>sneak and right-click taps the slag, whatever is in the player's hands;</li>
 * <li>tongs end the burn and lift the bloom out.</li>
 * </ul>
 * Its states are its facing and whether the fire is alight, which gives its light. What the fire and the bloom look like
 * is drawn by the renderer, never by a block state.
 */
public class HearthBlock extends BaseEntityBlock {
    public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    public HearthBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
    }

    public static int light(BlockState state) {
        return state.getValue(LIT) ? 13 : 0;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    /** Placed like a furnace: the arch faces the player. */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new HearthBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide()) return createTickerHelper(type, BloomeryContent.HEARTH_BE.get(), (l, p, s, be) -> be.clientTick());
        return createTickerHelper(type, BloomeryContent.HEARTH_BE.get(), (l, p, s, be) -> be.serverTick((ServerLevel) l));
    }

    /** A bellows set down or taken away beside it. */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, net.minecraft.world.level.redstone.@Nullable Orientation orientation, boolean movedByPiston) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof HearthBlockEntity be) be.bellowsChanged();
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData, Player player) {
        return new ItemStack(asItem());
    }

    /** Whether this item lights a furnace: a torch, a soul torch, flint and steel or a fire charge. */
    static boolean lights(ItemStack stack) {
        return stack.is(Items.TORCH) || stack.is(Items.SOUL_TORCH) || stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE);
    }

    /**
     * A sneaking click with a full hand does not normally reach the block. On an arch it must: it taps the slag,
     * whatever the player holds. So the block gets the click, and the held item is neither used nor placed.
     */
    static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().getBlockState(event.getPos()).getBlock() instanceof HearthBlock && event.getEntity().isSecondaryUseActive()) {
            event.setUseBlock(TriState.TRUE);
            event.setUseItem(TriState.FALSE);
        }
    }

    /** Says why not on the action bar, with the dull knock of a refused piece. An empty key refuses in silence. */
    static InteractionResult answer(Player player, HearthBlockEntity be, @Nullable String key) {
        if (key == null) return InteractionResult.SUCCESS;
        if (!key.isEmpty()) {
            Handling.say(player, key);
            be.knock();
        }
        return InteractionResult.CONSUME;
    }

    /** Charcoal, ore, a cold bloom or a lighter, on the hearth or on the shaft. */
    static InteractionResult feedOrLight(ItemStack stack, Level level, BlockPos pos, Player player, InteractionHand hand, HearthBlockEntity be) {
        if (lights(stack)) {
            String no = be.light(player);
            if (no != null) return answer(player, be, no);
            level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1f, 0.9f + level.getRandom().nextFloat() * 0.2f);
            level.playSound(null, pos, SoundEvents.FIRE_AMBIENT, SoundSource.BLOCKS, 0.8f, 1f);
            // A torch or a fire charge is used up; flint and steel wears.
            if (stack.is(Items.FLINT_AND_STEEL)) stack.hurtAndBreak(1, player, hand.asEquipmentSlot());
            else stack.consume(1, player);
            return InteractionResult.SUCCESS;
        }
        return answer(player, be, be.feed(stack, player));
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !(level.getBlockEntity(pos) instanceof HearthBlockEntity be)) return InteractionResult.PASS;
        boolean sneaking = player.isSecondaryUseActive(), tongs = stack.is(SmithContent.TONGS.get());
        boolean ours = sneaking || tongs || lights(stack) || HearthBlockEntity.fed(stack) != null;
        if (level.isClientSide()) return ours || be.seen().out() ? InteractionResult.SUCCESS : InteractionResult.PASS;
        if (sneaking) return answer(player, be, be.tap(player));
        if (tongs) return answer(player, be, be.pull(stack, player));
        // A dead furnace with a bloom in it takes nothing but tongs.
        if (be.out()) return answer(player, be, "bloomery.fire_out");
        if (!ours) return InteractionResult.PASS;
        return feedOrLight(stack, level, pos, player, hand, be);
    }
}
