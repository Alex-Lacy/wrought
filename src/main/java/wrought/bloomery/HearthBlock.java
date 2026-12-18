package wrought.bloomery;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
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
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;
import wrought.ore.OrePieces;
import wrought.smith.Handling;
import wrought.smith.SmithContent;
import wrought.smith.TongsItem;
import wrought.smith.rule.Heat;
import wrought.smith.rule.HeatState;

/**
 * The bloomery's hearth: a clay arch with a clay door at ground level, set over the pit, with the shaft on top (spec
 * section 5). It holds everything the furnace knows ({@link HearthBlockEntity}).
 * <ul>
 * <li>sticks or wheat pack the pit under it;</li>
 * <li>a torch, flint and steel or a fire charge light it;</li>
 * <li>tongs open the door of a burnt-out furnace and lift the blooms out, largest first; a bare hand does both once
 * everything inside is cool.</li>
 * </ul>
 * Its states are its facing, lit, the door, packed (which follows the block below) and the glow of the hottest bloom
 * inside, which gives its light.
 */
public class HearthBlock extends BaseEntityBlock {
    public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    public static final BooleanProperty PACKED = BooleanProperty.create("packed");
    /** The heat state of the hottest bloom inside, 0 (dark, or none) to 4. */
    public static final IntegerProperty GLOW = IntegerProperty.create("glow", 0, 4);
    /** The glow is checked this often while a bloom waits inside (ticks). */
    public static final int GLOW_CHECK_TICKS = 400;

    public HearthBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LIT, false).setValue(OPEN, true).setValue(PACKED, false).setValue(GLOW, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT, OPEN, PACKED, GLOW);
    }

    /** Behind the closed door a glowing bloom gives light 7 while it is orange or hotter; in the open arch it gives its own, as a resting piece does. */
    public static int light(BlockState state) {
        HeatState glow = HeatState.byIndex(state.getValue(GLOW));
        if (state.getValue(OPEN)) return glow.light;
        return glow.atLeast(HeatState.ORANGE) ? 7 : 0;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    /** Placed like a furnace: the arch faces the player. It may stand anywhere, pit or no pit. */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite())
                .setValue(PACKED, ctx.getLevel().getBlockState(ctx.getClickedPos().below()).is(BloomeryContent.PACKING.get()));
    }

    /** Packed follows the block below. */
    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction toNeighbour, BlockPos neighbourPos,
                                     BlockState neighbour, RandomSource random) {
        if (toNeighbour == Direction.DOWN) return state.setValue(PACKED, neighbour.is(BloomeryContent.PACKING.get()));
        return super.updateShape(state, level, ticks, pos, toNeighbour, neighbourPos, neighbour, random);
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

    /** The glow of a waiting bloom follows its heat. */
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof HearthBlockEntity be) be.refreshLook();
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData, Player player) {
        return new ItemStack(asItem());
    }

    /** Whether this item lights a furnace: a torch, a soul torch, flint and steel or a fire charge. */
    static boolean lights(ItemStack stack) {
        return stack.is(Items.TORCH) || stack.is(Items.SOUL_TORCH) || stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE);
    }

    private static InteractionResult refuse(Player player, HearthBlockEntity be, @Nullable String key) {
        if (key == null) return InteractionResult.SUCCESS;
        if (key.isEmpty()) Handling.sayLine(player, be.reading(player.level().getGameTime()));
        else Handling.say(player, key);
        player.level().playSound(null, be.getBlockPos(), SoundEvents.STONE_BUTTON_CLICK_OFF, SoundSource.BLOCKS, 0.3f, 0.6f);
        return InteractionResult.CONSUME;
    }

    /** Packs the pit: a packing block appears under the hearth if that space is air. */
    private static InteractionResult pack(ItemStack stack, Level level, BlockPos pos, Player player, HearthBlockEntity be) {
        var k = OrePieces.numbers();
        BlockPos pit = pos.below();
        BlockState under = level.getBlockState(pit);
        String no = null;
        if (level.isOutsideBuildHeight(pit)) no = "bloomery.pit.dig";
        else if (under.is(BloomeryContent.SLAG.get())) no = "bloomery.pit.slag";
        else if (under.is(BloomeryContent.PACKING.get())) no = "bloomery.pit.packed";
        else if (!under.getFluidState().isEmpty()) no = "bloomery.pit.flooded";
        else if (!under.isAir()) no = "bloomery.pit.dig";
        if (no != null) return refuse(player, be, no);
        int cost = stack.is(Items.WHEAT) ? k.packingWheat : k.packingSticks;
        if (!player.hasInfiniteMaterials() && stack.getCount() < cost) {
            Handling.say(player, "bloomery.pit.needs", k.packingSticks, k.packingWheat);
            return InteractionResult.CONSUME;
        }
        level.setBlock(pit, BloomeryContent.PACKING.get().defaultBlockState(), Block.UPDATE_ALL);
        stack.consume(cost, player);
        level.playSound(null, pos, SoundEvents.GRASS_PLACE, SoundSource.BLOCKS, 0.9f, 0.8f);
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !(level.getBlockEntity(pos) instanceof HearthBlockEntity be)) return InteractionResult.PASS;
        boolean sticks = stack.is(Items.STICK) || stack.is(Items.WHEAT);
        boolean fire = lights(stack);
        boolean tongs = stack.is(SmithContent.TONGS.get());
        if (!sticks && !fire && !tongs && !stack.isEmpty()) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (sticks) return pack(stack, level, pos, player, be);
        if (fire) {
            String no = be.light(player);
            if (no != null) return refuse(player, be, no);
            level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1f, 0.9f + level.getRandom().nextFloat() * 0.2f);
            level.playSound(null, pos, SoundEvents.FIRE_AMBIENT, SoundSource.BLOCKS, 0.8f, 1f);
            // A torch or a fire charge is used up; flint and steel wears.
            if (stack.is(Items.FLINT_AND_STEEL)) stack.hurtAndBreak(1, player, hand.asEquipmentSlot());
            else stack.consume(1, player);
            return InteractionResult.SUCCESS;
        }
        long now = level.getGameTime();
        switch (be.state()) {
            case BURNT_OUT:
                return refuse(player, be, be.open(tongs));
            case OPEN:
                if (tongs && !TongsItem.held(stack).isEmpty()) return refuse(player, be, "bloomery.tongs_full");
                if (!tongs && be.insideTemp(now) >= Heat.TOO_HOT_C) {
                    Handling.say(player, "too_hot");
                    level.playSound(null, pos, SoundEvents.GENERIC_BURN, SoundSource.PLAYERS, 0.35f, 1.6f);
                    return InteractionResult.CONSUME;
                }
                ItemStack bloom = be.takeBloom();
                if (bloom.isEmpty()) return refuse(player, be, "");
                if (tongs) TongsItem.setHeld(stack, bloom);
                else player.setItemInHand(hand, bloom);
                level.playSound(null, pos, SoundEvents.LANTERN_PLACE, SoundSource.BLOCKS, 0.5f, 1.3f);
                return InteractionResult.SUCCESS;
            default:
                Handling.sayLine(player, be.reading(now));
                return InteractionResult.SUCCESS;
        }
    }
}
