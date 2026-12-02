package io.github.alexlacy.wrought.forge;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * A bellows: set it with its nozzle against a hearth and use it to pump. Each stroke adds to the hearth's blast,
 * which dies down again in a few seconds, so a hot fire needs steady pumping (holding use pumps about twice a second).
 * Against a smelter's tuyere (the outer side of its base corner) it drives the shaft the same way; a smelter takes one bellows. Aimed at a crucible instead, it blows air across the melt, which burns carbon out of molten iron (fining cast iron
 * down to steel).
 */
public class BellowsBlock extends HorizontalDirectionalBlock {
    public static final BooleanProperty PRESSED = BooleanProperty.create("pressed");
    public static final BooleanProperty POWERED = net.minecraft.world.level.block.state.properties.BlockStateProperties.POWERED;
    private static final VoxelShape OPEN = Block.column(14, 0, 12), SHUT = Block.column(14, 0, 8);
    static final int STROKE_TICKS = 8;

    public BellowsBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PRESSED, false).setValue(POWERED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, PRESSED, POWERED);
    }

    /** The nozzle points at the block clicked on when that is a hearth, otherwise the way the player faces. */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        // against the block it was placed on if that is a hearth or crucible, else any beside it, else the way the player faces
        Direction clicked = ctx.getClickedFace().getOpposite();
        if (clicked.getAxis().isHorizontal() && target(ctx.getLevel().getBlockState(ctx.getClickedPos().relative(clicked)))) return defaultBlockState().setValue(FACING, clicked);
        for (Direction d : Direction.Plane.HORIZONTAL)
            if (target(ctx.getLevel().getBlockState(ctx.getClickedPos().relative(d)))) return defaultBlockState().setValue(FACING, d);
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
    }

    private static boolean target(BlockState s) {
        return s.getBlock() instanceof HearthBlock || s.getBlock() instanceof CrucibleBlock || s.getBlock() instanceof SmelterBlock || s.is(Forge.FIRE_BRICKS.get());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(PRESSED) ? SHUT : OPEN;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return pump(state, level, pos, player);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return pump(state, level, pos, player);
    }

    /** Each new redstone pulse is one stroke. */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, net.minecraft.world.level.redstone.@Nullable Orientation orientation, boolean movedByPiston) {
        if (level.isClientSide()) return;
        boolean powered = level.hasNeighborSignal(pos);
        if (powered == state.getValue(POWERED)) return;
        level.setBlock(pos, state.setValue(POWERED, powered), 2);
        if (powered) pump(level.getBlockState(pos), level, pos, null);
    }

    /**
     * Whether a bellows whose nozzle points {@code f} into {@code smelter} is at its tuyere: the outer side of the base
     * corner, away from the shaft. Before the shaft is built either side of the corner will do.
     */
    static boolean atTuyere(SmelterBlockEntity smelter, Direction f) {
        Direction tuyere = smelter.tuyere();
        if (tuyere != null) return f == tuyere.getOpposite();
        return f.getAxis() != smelter.getBlockState().getValue(SmelterBlock.FACING).getAxis();
    }

    /** The smelter a block belongs to when it is one of the bricks of a smelter's base (but not its tuyere). */
    private static @Nullable SmelterBlockEntity smelterAt(Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof SmelterBlockEntity smelter) return smelter;
        if (!level.getBlockState(pos).is(Forge.FIRE_BRICKS.get())) return null;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++)
                if (level.getBlockEntity(pos.offset(dx, 0, dz)) instanceof SmelterBlockEntity smelter && smelter.base(pos)) return smelter;
        return null;
    }

    private static void tell(@Nullable Player player, String text) {
        if (player != null) Forge.say(player, net.minecraft.network.chat.Component.literal(text), true);
    }

    private InteractionResult pump(BlockState state, Level level, BlockPos pos, @Nullable Player player) {
        if (state.getValue(PRESSED)) return InteractionResult.CONSUME;
        if (level instanceof ServerLevel sl) {
            level.setBlock(pos, state.setValue(PRESSED, true), 3);
            level.scheduleTick(pos, this, STROKE_TICKS);
            Direction f = state.getValue(FACING);
            BlockPos front = pos.relative(f);
            level.playSound(null, pos, SoundEvents.HORSE_BREATHE, SoundSource.BLOCKS, 0.9f, 0.55f + level.getRandom().nextFloat() * 0.1f);
            sl.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5 + 0.55 * f.getStepX(), pos.getY() + 0.25, pos.getZ() + 0.5 + 0.55 * f.getStepZ(),
                    2, 0.03, 0.03, 0.03, 0.02);
            if (level.getBlockEntity(front) instanceof CrucibleBlockEntity crucible) {
                crucible.blow();
                if (crucible.poolState() == CrucibleBlockEntity.PoolState.MOLTEN) {
                    sl.sendParticles(ParticleTypes.LAVA, front.getX() + 0.5, front.getY() + 0.85, front.getZ() + 0.5, 3, 0.15, 0, 0.15, 0);
                    sl.sendParticles(ParticleTypes.SMALL_FLAME, front.getX() + 0.5, front.getY() + 0.9, front.getZ() + 0.5, 4, 0.12, 0.05, 0.12, 0.02);
                }
                else tell(player, "Air blows across the pot, but nothing in it is molten");
            } else if (smelterAt(level, front) instanceof SmelterBlockEntity smelter) {
                // one bellows, at the tuyere: anywhere else on the base it only blows on brick
                if (!(level.getBlockEntity(front) instanceof SmelterBlockEntity) || !atTuyere(smelter, f)) {
                    tell(player, "Set it against the smelter's tuyere");
                    return InteractionResult.SUCCESS;
                }
                smelter.pump();
                if (smelter.lit) {
                    level.playSound(null, front, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.5f, 0.5f);
                    sl.sendParticles(ParticleTypes.FLAME, front.getX() + 0.5 - 0.55 * f.getStepX(), front.getY() + 0.3, front.getZ() + 0.5 - 0.55 * f.getStepZ(), 5, 0.08, 0.08, 0.08, 0.02);
                    tell(player, String.format(java.util.Locale.ROOT, "The smelter roars: blast %.0f%%", 100 * smelter.blast));
                } else tell(player, "The smelter isn't lit: the air does nothing yet");
            } else if (level.getBlockEntity(front) instanceof HearthBlockEntity hearth) {
                hearth.pump();
                if (hearth.lit()) {
                    sl.sendParticles(ParticleTypes.FLAME, front.getX() + 0.5, front.getY() + 1.05, front.getZ() + 0.5, 6, 0.2, 0.1, 0.2, 0.03);
                    level.playSound(null, front, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.25f, 0.6f);
                    tell(player, String.format(java.util.Locale.ROOT, "The fire brightens: blast %.0f%%", 100 * hearth.blast()));
                } else tell(player, "The hearth isn't lit: the air does nothing yet");
            } else tell(player, level.getBlockState(front).is(Forge.FIRE_BRICKS.get()) || level.getBlockState(front).is(Forge.SMELTER_SHAFT.get())
                    ? "The nozzle must be against the smelter's base, the bottom layer" : "The nozzle points at nothing: set it against a hearth, a crucible or a smelter's base");
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(PRESSED)) level.setBlock(pos, state.setValue(PRESSED, false), 3);
    }
}
