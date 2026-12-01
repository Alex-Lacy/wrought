package io.github.alexlacy.wrought.forge;

import io.github.alexlacy.wrought.spike.Antarcticite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Antarcticite as it is found: a cluster of salt crystals growing on ice or snow in the coldest places (see
 * {@link AntarcticiteFeature}). Broken, it gives a crystal. It needs something solid under it, melts away where the
 * air is warm and boils off at once in the Nether.
 */
public class AntarcticiteCrystalBlock extends Block {
    private static final VoxelShape SHAPE = Block.column(10.0, 0.0, 11.0);

    public AntarcticiteCrystalBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighbourPos,
                                     BlockState neighbour, RandomSource random) {
        return direction == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState() : super.updateShape(state, level, ticks, pos, direction, neighbourPos, neighbour, random);
    }

    /** What the air here does to it: nothing in the cold; in the warm it melts (true) and in the Nether it boils (true). */
    static boolean melts(ServerLevel level, BlockPos pos) {
        return Frost.climate(level, pos) != Antarcticite.Climate.COLD;
    }

    private static void melt(ServerLevel level, BlockPos pos) {
        boolean boiling = Frost.climate(level, pos) == Antarcticite.Climate.BOILING;
        level.removeBlock(pos, false);
        level.playSound(null, pos, boiling ? SoundEvents.FIRE_EXTINGUISH : SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, SoundSource.BLOCKS, 0.6f, boiling ? 1.6f : 1f);
        level.sendParticles(boiling ? ParticleTypes.CLOUD : ParticleTypes.DRIPPING_WATER, pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, 8, 0.2, 0.2, 0.2, 0.02);
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (melts(level, pos)) melt(level, pos);
    }

    /** Set down in the Nether it is gone within the second. */
    @Override
    protected void onPlace(BlockState state, net.minecraft.world.level.Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && Frost.climate(server, pos) == Antarcticite.Climate.BOILING) level.scheduleTick(pos, this, 10);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (melts(level, pos)) melt(level, pos);
    }
}
