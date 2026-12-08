package io.github.alexlacy.wrought.smelt;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * A bellows: set it with its nozzle against the bloomery's base. It works while it has a redstone signal, stroking on
 * its own at the speed picked in its interface (click it). The plain bellows goes to speed 5, the reinforced one to 8.
 * Ported from v0.1.0-beta.9, where each use was one stroke.
 */
public class BellowsBlock extends BaseEntityBlock {
    public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty PRESSED = BooleanProperty.create("pressed");
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    private static final VoxelShape OPEN = Block.column(14, 0, 12), SHUT = Block.column(14, 0, 8);
    /** Ticks per half stroke at each speed: faster air, faster strokes. Only the look: the air is the speed itself. */
    static final int[] HALF_STROKE = {20, 17, 14, 12, 10, 8, 6, 4};

    private final boolean reinforced;

    public BellowsBlock(Properties properties, boolean reinforced) {
        super(properties);
        this.reinforced = reinforced;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PRESSED, false).setValue(POWERED, false));
    }

    public boolean reinforced() {
        return reinforced;
    }

    /** The fastest it can be set to, from bloomery.json. */
    public int maxSpeed() {
        var c = BloomerySettings.get();
        return reinforced ? c.reinforcedMaxSpeed() : c.bellowsMaxSpeed();
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, PRESSED, POWERED);
    }

    /** The nozzle points at a bloomery it was placed against or beside, otherwise the way the player faces. */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState base = defaultBlockState().setValue(POWERED, ctx.getLevel().hasNeighborSignal(ctx.getClickedPos()));
        Direction clicked = ctx.getClickedFace().getOpposite();
        if (clicked.getAxis().isHorizontal() && target(ctx.getLevel().getBlockState(ctx.getClickedPos().relative(clicked)))) return base.setValue(FACING, clicked);
        for (Direction d : Direction.Plane.HORIZONTAL)
            if (target(ctx.getLevel().getBlockState(ctx.getClickedPos().relative(d)))) return base.setValue(FACING, d);
        return base.setValue(FACING, ctx.getHorizontalDirection());
    }

    private static boolean target(BlockState s) {
        return s.getBlock() instanceof BloomeryBlock;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(PRESSED) ? SHUT : OPEN;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BellowsBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof BellowsBlockEntity be) player.openMenu(be);
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!level.isClientSide() && state.getValue(POWERED) && !old.is(this)) level.scheduleTick(pos, this, 1);
    }

    /** A signal starts it stroking; losing it lets the stroke finish and stop. */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation, boolean movedByPiston) {
        if (level.isClientSide()) return;
        boolean powered = level.hasNeighborSignal(pos);
        if (powered == state.getValue(POWERED)) return;
        level.setBlock(pos, state.setValue(POWERED, powered), Block.UPDATE_CLIENTS);
        if (powered && !level.getBlockTicks().hasScheduledTick(pos, this)) level.scheduleTick(pos, this, 1);
    }

    /** Ticks between a press and a release at this speed: 20 at speed 1 down to 4 at speed 8. */
    static int halfStroke(int speed) {
        return HALF_STROKE[Math.max(1, Math.min(HALF_STROKE.length, speed)) - 1];
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        boolean pressed = state.getValue(PRESSED);
        if (pressed) {
            level.setBlock(pos, state.setValue(PRESSED, false), Block.UPDATE_ALL);
        } else if (state.getValue(POWERED)) {
            level.setBlock(pos, state.setValue(PRESSED, true), Block.UPDATE_ALL);
            Direction f = state.getValue(FACING);
            level.playSound(null, pos, SoundEvents.HORSE_BREATHE, SoundSource.BLOCKS, 0.6f, 0.55f + random.nextFloat() * 0.1f);
            level.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5 + 0.55 * f.getStepX(), pos.getY() + 0.25, pos.getZ() + 0.5 + 0.55 * f.getStepZ(),
                    1, 0.03, 0.03, 0.03, 0.02);
        } else return;
        if (pressed && !state.getValue(POWERED)) return;
        int speed = level.getBlockEntity(pos) instanceof BellowsBlockEntity be ? Math.min(maxSpeed(), be.speed()) : 1;
        level.scheduleTick(pos, this, halfStroke(speed));
    }
}
