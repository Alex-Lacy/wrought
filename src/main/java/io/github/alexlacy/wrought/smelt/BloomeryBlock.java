package io.github.alexlacy.wrought.smelt;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.TriState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import org.jspecify.annotations.Nullable;

/**
 * The bloomery: a clay shaft 2 blocks tall, placed as one item like the kiln, its front (the arch) toward the player.
 * The lower half (the hearth) holds the block entity; a bellows blows into it from beside. Worked in the world:
 * <ul>
 * <li>charcoal or a piece used on the upper half drops onto the top of the charge, like a composter;</li>
 * <li>flint and steel or a fire charge lights it, once the front wall is whole;</li>
 * <li>a tapping rod or pickaxe used on the front opens the tap hole nearest where it is used (low, middle or high),
 * and what runs out lands in front;</li>
 * <li>mining the front breaks the front wall open instead of the block (some clay drops) and the bloom pops out, too
 * hot to pick up without tongs; clay balls patch the wall again, {@link #WALL_WHOLE} of them;</li>
 * <li>a shovel used on the open front digs a cold hearth out.</li>
 * </ul>
 * It glows from dull red to white with the hearth's heat, and smokes yellow while sulfur burns off.
 */
public class BloomeryBlock extends BaseEntityBlock {
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    /** Whether the fire is burning, on the lower half. */
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    /** The side the arch and tap hole face. */
    public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
    /** How it glows: 0 dark, 1 dull red, 2 orange, 3 yellow, 4 white ({@link #heatOf}). */
    public static final IntegerProperty HEAT = IntegerProperty.create("heat", 0, 4);
    /** The front wall: {@link #WALL_WHOLE} is whole, 0 broken open, between patched that many clay balls. */
    public static final IntegerProperty WALL = IntegerProperty.create("wall", 0, 4);
    /** Yellow sulfur smoke from the mouth. */
    public static final BooleanProperty SULFUR = BooleanProperty.create("sulfur");
    public static final int WALL_WHOLE = 4;
    /** Clay balls the broken front drops. */
    static final int WALL_DROPS = 2;
    /** Hearth °C for each glow step: dull red, orange, yellow, white. */
    static final double[] GLOW_C = {550, 850, 1100, 1300};
    private static final int[] GLOW_LIGHT = {0, 7, 10, 13, 15};
    private static final DustParticleOptions SULFUR_SMOKE = new DustParticleOptions(0xD8CC52, 1.6f);

    public BloomeryBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(HALF, DoubleBlockHalf.LOWER).setValue(LIT, false).setValue(FACING, Direction.NORTH)
                .setValue(HEAT, 0).setValue(WALL, WALL_WHOLE).setValue(SULFUR, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HALF, LIT, FACING, HEAT, WALL, SULFUR);
    }

    /** The glow step for a hearth at {@code c} °C. */
    public static int heatOf(double c) {
        int h = 0;
        while (h < GLOW_C.length && c >= GLOW_C[h]) h++;
        return h;
    }

    /** Light it gives: by its glow, and a little from a fresh fire not yet glowing. */
    public static int light(BlockState s) {
        return Math.max(GLOW_LIGHT[s.getValue(HEAT)], s.getValue(LIT) ? 5 : 0);
    }

    public static BlockPos lower(BlockState state, BlockPos pos) {
        return state.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        if (pos.getY() >= level.getMaxY() || !level.getBlockState(pos.above()).canBeReplaced(context)) return null;
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
        level.setBlockAndUpdate(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER).setValue(LIT, false));
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction toNeighbour,
                                     BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
        DoubleBlockHalf half = state.getValue(HALF);
        boolean towardOther = toNeighbour == (half == DoubleBlockHalf.LOWER ? Direction.UP : Direction.DOWN);
        if (towardOther && !(neighbour.is(this) && neighbour.getValue(HALF) != half)) return Blocks.AIR.defaultBlockState();
        return super.updateShape(state, level, ticks, pos, toNeighbour, neighbourPos, neighbour, random);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && player.preventsBlockDrops() && state.getValue(HALF) == DoubleBlockHalf.UPPER && !opensFront(state, level, pos, player)) {
            BlockPos below = pos.below();
            BlockState bottom = level.getBlockState(below);
            if (bottom.is(this) && bottom.getValue(HALF) == DoubleBlockHalf.LOWER) {
                level.setBlock(below, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                level.levelEvent(player, 2001, below, Block.getId(bottom));
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    /** Mining the whole front wall of the hearth breaks the wall open, not the block. */
    static boolean opensFront(BlockState state, Level level, BlockPos pos, Player player) {
        if (state.getValue(HALF) != DoubleBlockHalf.LOWER || state.getValue(WALL) != WALL_WHOLE) return false;
        return player.pick(player.blockInteractionRange(), 1f, false) instanceof BlockHitResult hit && hit.getBlockPos().equals(pos)
                && hit.getDirection() == state.getValue(FACING);
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player, ItemStack tool, boolean willHarvest, FluidState fluid) {
        if (!opensFront(state, level, pos, player)) return super.onDestroyedByPlayer(state, level, pos, player, tool, willHarvest, fluid);
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof BloomeryBlockEntity be) be.breakFront((ServerLevel) level);
        return false;
    }

    /** A lit bloomery flames and smokes from its mouth; yellow while sulfur burns off. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(HALF) != DoubleBlockHalf.UPPER) return;
        BlockState below = level.getBlockState(pos.below());
        if (!below.is(this) || !below.getValue(LIT)) return;
        double x = pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.3, z = pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.3;
        if (random.nextInt(2) == 0) level.addParticle(ParticleTypes.SMOKE, x, pos.getY() + 1.0, z, 0, 0.05, 0);
        if (random.nextInt(4) == 0) level.addParticle(ParticleTypes.FLAME, x, pos.getY() + 0.95, z, 0, 0.02, 0);
        if (random.nextInt(5) == 0) level.addParticle(ParticleTypes.LARGE_SMOKE, x, pos.getY() + 1.0, z, 0, 0.04, 0);
        if (state.getValue(SULFUR))
            for (int i = 0; i < 2; i++)
                level.addParticle(SULFUR_SMOKE, x, pos.getY() + 1.05 + random.nextDouble() * 0.4, z, 0, 0.06, 0);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER ? new BloomeryBlockEntity(pos, state) : null;
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide() || state.getValue(HALF) != DoubleBlockHalf.LOWER) return null;
        return createTickerHelper(type, BloomeryContent.BLOOMERY_BE.get(), (l, p, s, be) -> {
            be.serverTick((ServerLevel) l);
            be.syncState((ServerLevel) l);
        });
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(lower(state, pos)) instanceof BloomeryBlockEntity be)) return InteractionResult.TRY_WITH_EMPTY_HAND;
        BlockState base = level.getBlockState(be.getBlockPos());
        boolean front = state.getValue(HALF) == DoubleBlockHalf.LOWER && hit.getDirection() == state.getValue(FACING);
        int wall = base.hasProperty(WALL) ? base.getValue(WALL) : WALL_WHOLE;
        // lighting it
        boolean flint = stack.is(Items.FLINT_AND_STEEL), charge = stack.is(Items.FIRE_CHARGE);
        if (flint || charge) {
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            if (wall < WALL_WHOLE) {
                player.sendOverlayMessage(Component.translatable("block.wrought.bloomery.patch_first", wall, WALL_WHOLE));
                return InteractionResult.FAIL;
            }
            if (!be.light()) return InteractionResult.TRY_WITH_EMPTY_HAND;
            if (flint) {
                level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1f, 0.9f + level.getRandom().nextFloat() * 0.2f);
                stack.hurtAndBreak(1, player, hand.asEquipmentSlot());
            } else {
                level.playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1f, 1f);
                stack.consume(1, player);
            }
            return InteractionResult.SUCCESS;
        }
        // charging the shaft mouth
        if (state.getValue(HALF) == DoubleBlockHalf.UPPER && (stack.is(Items.CHARCOAL) || BloomeryMenu.isPiece(stack))) {
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            if (!be.charge(stack)) {
                player.sendOverlayMessage(Component.translatable("block.wrought.bloomery.full"));
                return InteractionResult.FAIL;
            }
            stack.consume(1, player);
            level.playSound(null, pos, stack.is(Items.CHARCOAL) ? SoundEvents.COMPOSTER_FILL : SoundEvents.GRAVEL_PLACE, SoundSource.BLOCKS, 0.8f, 0.9f);
            return InteractionResult.SUCCESS;
        }
        if (!front) return InteractionResult.TRY_WITH_EMPTY_HAND;
        // patching the front wall
        if (stack.is(Items.CLAY_BALL) && wall < WALL_WHOLE) {
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            level.setBlock(be.getBlockPos(), base.setValue(WALL, wall + 1), Block.UPDATE_ALL);
            stack.consume(1, player);
            level.playSound(null, pos, SoundEvents.MUD_PLACE, SoundSource.BLOCKS, 0.8f, 1.1f);
            return InteractionResult.SUCCESS;
        }
        // digging a cold hearth out through the open front
        if (stack.is(ItemTags.SHOVELS) && wall < WALL_WHOLE) {
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            if (be.temperature() >= BloomeryBlockEntity.COLD_C) {
                player.sendOverlayMessage(Component.translatable("block.wrought.bloomery.too_hot_to_dig", Math.round(be.temperature())));
                return InteractionResult.FAIL;
            }
            if (!be.digOut()) {
                player.sendOverlayMessage(Component.translatable("block.wrought.bloomery.nothing_to_dig"));
                return InteractionResult.FAIL;
            }
            stack.hurtAndBreak(1, player, hand.asEquipmentSlot());
            level.playSound(null, pos, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 1f, 0.8f);
            return InteractionResult.SUCCESS;
        }
        // tapping: the hole nearest where the front was struck
        if (stack.is(BloomeryContent.TAPPING_ROD.get()) || stack.is(ItemTags.PICKAXES)) {
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            if (wall < WALL_WHOLE) {
                player.sendOverlayMessage(Component.translatable("block.wrought.bloomery.front_open"));
                return InteractionResult.FAIL;
            }
            int hole = holeAt(hit.getLocation().y - pos.getY());
            be.tap(hole);
            stack.hurtAndBreak(1, player, hand.asEquipmentSlot());
            level.playSound(null, pos, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.3f, 1.8f);
            player.sendOverlayMessage(Component.translatable("block.wrought.bloomery.tapped",
                    String.format(java.util.Locale.ROOT, "%.0f", BloomeryBlockEntity.FURNACE.holesCm().get(hole))));
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    /** The tap hole for a strike {@code y} (0 to 1) up the hearth's front: thirds, lowest hole at the bottom. */
    static int holeAt(double y) {
        int n = BloomeryBlockEntity.FURNACE.holesCm().size();
        return Math.max(0, Math.min(n - 1, (int) Math.floor(y * n)));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide() && level.getBlockEntity(lower(state, pos)) instanceof BloomeryBlockEntity be) player.openMenu(be, be.getBlockPos());
        return InteractionResult.SUCCESS;
    }

    /** A hot bloom can't be picked up bare-handed: it burns. With tongs in either hand it can, and the tongs wear. */
    static void onPickup(ItemEntityPickupEvent.Pre event) {
        Player player = event.getPlayer();
        ItemStack stack = event.getItemEntity().getItem();
        Level level = player.level();
        if (level.isClientSide() || !Hot.burns(stack, level)) return;
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack held = player.getItemInHand(hand);
            if (held.is(BloomeryContent.TONGS.get())) {
                held.hurtAndBreak(1, player, hand.asEquipmentSlot());
                return;
            }
        }
        event.setCanPickup(TriState.FALSE);
        if (player.tickCount % 10 == 0 && level instanceof ServerLevel sl) {
            player.hurtServer(sl, sl.damageSources().hotFloor(), 1f);
            player.sendOverlayMessage(Component.translatable("item.wrought.bloom.too_hot", Math.round(Hot.of(stack, level))));
        }
    }
}
