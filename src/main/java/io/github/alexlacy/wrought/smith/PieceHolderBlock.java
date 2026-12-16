package io.github.alexlacy.wrought.smith;

import io.github.alexlacy.wrought.smith.rule.Heat;
import io.github.alexlacy.wrought.smith.rule.HeatState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.pathfinder.PathComputationType;
import org.jspecify.annotations.Nullable;

/**
 * What the stone anvil and the resting piece share: an {@link #AXIS} (the way the grid's long side runs), a
 * {@link #GLOW} of 0 to 4 for the piece's heat state, which sets the block's light, and whether a piece lies here.
 * The glow is not ticked: a scheduled tick at each coming state change works it out again from the piece's heat.
 */
public abstract class PieceHolderBlock extends BaseEntityBlock {
    /** X or Z: the world axis the grid's x runs along. */
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    /** The piece's heat state: 0 Dark (or no piece) to 4 White. */
    public static final IntegerProperty GLOW = IntegerProperty.create("glow", 0, 4);
    /** Whether a piece lies here: the outline then takes in the piece. */
    public static final BooleanProperty OCCUPIED = BlockStateProperties.OCCUPIED;

    protected PieceHolderBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.X).setValue(GLOW, 0).setValue(OCCUPIED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS, GLOW, OCCUPIED);
    }

    /** Block light from the piece: Dark 0, Red 4, Orange 8, Yellow 12, White 15. */
    public static int light(BlockState state) {
        return HeatState.byIndex(state.getValue(GLOW)).light;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PieceBlockEntity(pos, state);
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    /** Pick-block gives the block's own item (none for a resting piece), never the piece. */
    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData, Player player) {
        return new ItemStack(asItem());
    }

    /** Ticks until the glow must be worked out again, or -1 if the piece will not change state. */
    private static int ticksToNextChange(PieceBlockEntity be, long now) {
        double ticks = Heat.ticksToDropState(be.pieceTemp(now));
        return Double.isInfinite(ticks) ? -1 : (int) Math.ceil(ticks) + 1;
    }

    static void scheduleIfNone(ServerLevel level, BlockPos pos, PieceBlockEntity be) {
        Block block = level.getBlockState(pos).getBlock();
        if (level.getBlockTicks().hasScheduledTick(pos, block)) return;
        int ticks = ticksToNextChange(be, level.getGameTime());
        if (ticks > 0) level.scheduleTick(pos, block, ticks);
    }

    /**
     * Works the glow and the occupied flag out again from the piece, and schedules the tick for its next state change.
     * {@code cooled} is true when this is that tick: a piece on an anvil then plays a soft tick as it drops a state.
     */
    static void refresh(ServerLevel level, BlockPos pos, boolean cooled) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof PieceHolderBlock) || !(level.getBlockEntity(pos) instanceof PieceBlockEntity be)) return;
        long now = level.getGameTime();
        boolean occupied = be.hasPiece();
        int glow = occupied ? HeatState.of(be.pieceTemp(now)).ordinal() : 0;
        int was = state.getValue(GLOW);
        if (glow != was || occupied != state.getValue(OCCUPIED)) {
            level.setBlock(pos, state.setValue(GLOW, glow).setValue(OCCUPIED, occupied), Block.UPDATE_ALL);
            if (cooled && glow < was && state.getBlock() instanceof StoneAnvilBlock)
                level.playSound(null, pos, SoundEvents.WOODEN_BUTTON_CLICK_OFF, SoundSource.BLOCKS, 0.4f, 1.8f);
        }
        // A tick left waiting by an earlier piece would come at the wrong time for this one.
        if (!cooled) level.getBlockTicks().clearArea(new BoundingBox(pos));
        if (occupied) {
            int ticks = ticksToNextChange(be, now);
            if (ticks > 0) level.scheduleTick(pos, state.getBlock(), ticks);
        }
    }

    /** Smoke wisps from a piece that has gone dark but is still too hot to touch. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!(level.getBlockEntity(pos) instanceof PieceBlockEntity be) || !be.hasPiece()) return;
        double temp = be.pieceTemp(level.getGameTime());
        if (temp < Heat.TOO_HOT_C || temp >= Heat.GLOW_C) return;
        double y = pos.getY() + (this instanceof StoneAnvilBlock ? Geometry.ANVIL_TOP : 0) + 0.15;
        level.addParticle(ParticleTypes.SMOKE, pos.getX() + 0.35 + random.nextDouble() * 0.3, y, pos.getZ() + 0.35 + random.nextDouble() * 0.3, 0, 0.02, 0);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        refresh(level, pos, true);
    }
}
