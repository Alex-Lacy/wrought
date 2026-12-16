package io.github.alexlacy.wrought.smelt;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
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
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * A bellows: set it with its nozzle against a forge or the bloomery's base. It works while it has a redstone signal,
 * stroking on its own at one pace whatever the signal. A forge only asks whether it is working. The bloomery still
 * reads the signal's strength for its air ({@link #speed}): the plain bellows goes to speed 5, the reinforced one to 8.
 * It has no screen.
 */
public class BellowsBlock extends BaseEntityBlock {
    public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty PRESSED = BooleanProperty.create("pressed");
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    /** The redstone signal it gets, 0 to 15. */
    public static final IntegerProperty POWER = BlockStateProperties.POWER;
    private static final VoxelShape OPEN = Block.column(14, 0, 12), SHUT = Block.column(14, 0, 8);
    /** Ticks between a press and a release, on any signal. Only the look and the sound. */
    static final int HALF_STROKE = 10;

    private final boolean reinforced;

    public BellowsBlock(Properties properties, boolean reinforced) {
        super(properties);
        this.reinforced = reinforced;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PRESSED, false).setValue(POWERED, false).setValue(POWER, 0));
    }

    public boolean reinforced() {
        return reinforced;
    }

    /** Its speed from a signal of {@code power}: the full 15 is its top speed, a weaker signal proportionally less (at least 1); 0 with no signal. */
    public int speed(int power) {
        if (power <= 0) return 0;
        int max = maxSpeed();
        return Math.max(1, Math.min(max, (int) Math.ceil(power * max / 15.0)));
    }

    /** Its speed now, from the signal it holds. */
    public int speed(BlockState state) {
        return state.getValue(POWERED) ? speed(Math.max(1, state.getValue(POWER))) : 0;
    }

    /** The fastest it goes, from bloomery.json. */
    public int maxSpeed() {
        var c = BloomerySettings.get();
        return reinforced ? c.reinforcedMaxSpeed() : c.bellowsMaxSpeed();
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, PRESSED, POWERED, POWER);
    }

    /** The nozzle points at a bloomery it was placed against or beside, otherwise the way the player faces. */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        int power = ctx.getLevel().getBestNeighborSignal(ctx.getClickedPos());
        BlockState base = defaultBlockState().setValue(POWERED, power > 0).setValue(POWER, power);
        Direction clicked = ctx.getClickedFace().getOpposite();
        if (clicked.getAxis().isHorizontal() && target(ctx.getLevel().getBlockState(ctx.getClickedPos().relative(clicked)))) return base.setValue(FACING, clicked);
        for (Direction d : Direction.Plane.HORIZONTAL)
            if (target(ctx.getLevel().getBlockState(ctx.getClickedPos().relative(d)))) return base.setValue(FACING, d);
        return base.setValue(FACING, ctx.getHorizontalDirection());
    }

    private static boolean target(BlockState s) {
        return s.getBlock() instanceof BloomeryBlock || s.getBlock() instanceof io.github.alexlacy.wrought.smith.ForgeBlock;
    }

    /** Its sides hold a lever or a button, although the model stands a pixel in from the block's edge. */
    @Override
    protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        return net.minecraft.world.phys.shapes.Shapes.block();
    }

    /** A forge the nozzle points at works its fire out again: a working bellows blows it. */
    private static void tellForge(Level level, BlockPos pos, BlockState state) {
        if (level.getBlockEntity(pos.relative(state.getValue(FACING))) instanceof io.github.alexlacy.wrought.smith.ForgeBlockEntity forge) forge.refreshFire();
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
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level.isClientSide() || old.is(this)) return;
        if (state.getValue(POWERED)) level.scheduleTick(pos, this, 1);
        tellForge(level, pos, state);
    }

    /** A signal starts it stroking and its strength sets the speed; losing it lets the stroke finish and stop. */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation, boolean movedByPiston) {
        if (level.isClientSide()) return;
        int power = level.getBestNeighborSignal(pos);
        boolean powered = power > 0;
        if (powered == state.getValue(POWERED) && power == state.getValue(POWER)) return;
        level.setBlock(pos, state.setValue(POWERED, powered).setValue(POWER, power), Block.UPDATE_CLIENTS);
        tellForge(level, pos, state);
        if (powered && !level.getBlockTicks().hasScheduledTick(pos, this)) level.scheduleTick(pos, this, 1);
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
        level.scheduleTick(pos, this, HALF_STROKE);
    }
}
