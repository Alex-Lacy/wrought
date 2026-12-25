package wrought.smith;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * A bellows: set it with its nozzle against a forge or a bloomery hearth. It works while it has a redstone signal,
 * stroking on its own at its one pace: powered means on. It serves the one block its nozzle faces, which only asks
 * whether it is working ({@link #blowing}).
 */
public class BellowsBlock extends Block {
    public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty PRESSED = BooleanProperty.create("pressed");
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    private static final VoxelShape OPEN = Block.column(14, 0, 12), SHUT = Block.column(14, 0, 8);
    /** Ticks between a press and a release. Only the look and the sound. */
    static final int HALF_STROKE = 10;

    /** A block entity a bellows can blow: it is told when a bellows facing it starts, stops, arrives or goes. */
    public interface Blown {
        void bellowsChanged();

        /** Whether it works the bellows itself, a stroke at a time ({@link #stroke}). A bellows facing it then does not stroke on its own. */
        default boolean strokes() {
            return false;
        }

        /** Ticks from one stroke to the next while a bellows facing it strokes on its own. */
        default int breathTicks() {
            return 2 * HALF_STROKE;
        }
    }

    public BellowsBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PRESSED, false).setValue(POWERED, false));
    }

    /** Whether a bellows stands on a horizontal side of {@code pos} other than {@code except} (which may be null) with its nozzle toward it. */
    public static boolean touches(BlockGetter level, BlockPos pos, @Nullable Direction except) {
        return find(level, pos, except, false);
    }

    /** Whether such a bellows is working. */
    public static boolean blowing(BlockGetter level, BlockPos pos, @Nullable Direction except) {
        return find(level, pos, except, true);
    }

    private static boolean find(BlockGetter level, BlockPos pos, @Nullable Direction except, boolean working) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (d == except) continue;
            BlockState s = level.getBlockState(pos.relative(d));
            if (s.getBlock() instanceof BellowsBlock && s.getValue(FACING) == d.getOpposite() && (!working || s.getValue(POWERED))) return true;
        }
        return false;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, PRESSED, POWERED);
    }

    /** The nozzle points at a forge or hearth it was placed against or beside, otherwise the way the player faces. */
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
        return s.getBlock() instanceof ForgeBlock || s.getBlock() instanceof wrought.bloomery.HearthBlock;
    }

    /** Its sides hold a lever or a button, although the model stands a pixel in from the block's edge. */
    @Override
    protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        return net.minecraft.world.phys.shapes.Shapes.block();
    }

    /** The forge or hearth the nozzle points at works its fire out again. */
    private static void tell(Level level, BlockPos pos, BlockState state) {
        if (level.getBlockEntity(pos.relative(state.getValue(FACING))) instanceof Blown blown) blown.bellowsChanged();
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(PRESSED) ? SHUT : OPEN;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level.isClientSide() || old.is(this)) return;
        if (state.getValue(POWERED)) level.scheduleTick(pos, this, 1);
        tell(level, pos, state);
    }

    /** A signal starts it stroking; losing it lets the stroke finish and stop. */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation, boolean movedByPiston) {
        if (level.isClientSide()) return;
        boolean powered = level.hasNeighborSignal(pos);
        if (powered == state.getValue(POWERED)) return;
        level.setBlock(pos, state.setValue(POWERED, powered), Block.UPDATE_CLIENTS);
        tell(level, pos, state);
        // Each switch answers (spec 18.4). A signal has no player behind it, so everyone near is told.
        Handling.sayNear(level, pos, powered ? "bellows.on" : "bellows.off");
        if (powered && !level.getBlockTicks().hasScheduledTick(pos, this)) level.scheduleTick(pos, this, 1);
    }

    /** Something to set against the bellows, a lever above all, is set there and not answered. */
    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.getItem() instanceof net.minecraft.world.item.BlockItem ? InteractionResult.PASS : InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    /**
     * A click on the bellows themselves switches nothing, and says what does (spec 18.4): it is the first thing a new
     * smith tries, and it must not be silent.
     */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide()) Handling.say(player, hasLever(level, pos) ? "bellows.lever" : "bellows.no_lever");
        return InteractionResult.SUCCESS;
    }

    static boolean hasLever(BlockGetter level, BlockPos pos) {
        for (Direction d : Direction.values()) if (level.getBlockState(pos.relative(d)).is(net.minecraft.world.level.block.Blocks.LEVER)) return true;
        return false;
    }

    /** A bellows taken away stops blowing. */
    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        tell(level, pos, state);
    }

    /** One press: the look, the breath and the puff at the nozzle. The next tick of the block lets it up again. */
    private void press(BlockState state, ServerLevel level, BlockPos pos) {
        level.setBlock(pos, state.setValue(PRESSED, true), Block.UPDATE_ALL);
        Direction f = state.getValue(FACING);
        level.playSound(null, pos, wrought.bloomery.BloomeryContent.BELLOWS_BREATHE.get(), SoundSource.BLOCKS, 0.6f, 0.55f + level.getRandom().nextFloat() * 0.1f);
        level.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5 + 0.55 * f.getStepX(), pos.getY() + 0.25, pos.getZ() + 0.5 + 0.55 * f.getStepZ(),
                1, 0.03, 0.03, 0.03, 0.02);
    }

    /** Every working bellows whose nozzle is on a horizontal side of {@code pos} other than {@code except} takes one stroke now. */
    public static void stroke(ServerLevel level, BlockPos pos, @Nullable Direction except) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (d == except) continue;
            BlockPos at = pos.relative(d);
            BlockState s = level.getBlockState(at);
            if (!(s.getBlock() instanceof BellowsBlock bellows) || s.getValue(FACING) != d.getOpposite() || !s.getValue(POWERED)) continue;
            if (!s.getValue(PRESSED)) bellows.press(s, level, at);
            // It comes up again half a stroke from now, whatever it was waiting for before.
            level.getBlockTicks().clearArea(new net.minecraft.world.level.levelgen.structure.BoundingBox(at));
            level.scheduleTick(at, bellows, HALF_STROKE);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        boolean pressed = state.getValue(PRESSED);
        // A furnace that is alight works the bellows itself, a stroke at each breath: here they only come up again, and wait.
        Blown blown = level.getBlockEntity(pos.relative(state.getValue(FACING))) instanceof Blown b ? b : null;
        boolean led = blown != null && blown.strokes();
        // On its own a bellows strokes at the pace of what it blows: a furnace with no burn keeps its slow breath.
        int breath = Math.max(2 * HALF_STROKE, blown != null ? blown.breathTicks() : 2 * HALF_STROKE);
        if (pressed) {
            level.setBlock(pos, state.setValue(PRESSED, false), Block.UPDATE_ALL);
            if (!state.getValue(POWERED)) return;
            // Led, it only watches for the furnace to let go of it. On its own, it waits out the rest of the breath.
            level.scheduleTick(pos, this, led ? HALF_STROKE : breath - HALF_STROKE);
        } else if (state.getValue(POWERED)) {
            if (!led) press(state, level, pos);
            level.scheduleTick(pos, this, HALF_STROKE);
        }
    }
}
