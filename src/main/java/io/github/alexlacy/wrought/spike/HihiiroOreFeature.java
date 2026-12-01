package io.github.alexlacy.wrought.spike;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;

/**
 * Spike 2: hihiiro ore in clumps of three flush against the bedrock floor, one clump per quarter chunk at a
 * jittered spot, so it is common and evenly scattered. When the world has been lowered (the overworld's
 * dimension type goes 16 blocks deeper than its terrain), the clumps hang from the underside of the bedrock
 * floor, in the open space below it that nothing else generates into. In a normal-depth world they fall back
 * to the deepslate pockets just above the bottom bedrock layer.
 *
 * <p>26.3 note: features are now records implementing the Feature interface, registered by codec under
 * Registries.FEATURE_TYPE, with their JSON in worldgen/feature (configured features are gone).
 */
public record HihiiroOreFeature() implements Feature {
    public static final MapCodec<HihiiroOreFeature> CODEC = MapCodec.unit(HihiiroOreFeature::new);

    @Override
    public MapCodec<HihiiroOreFeature> codec() {
        return CODEC;
    }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
        int baseX = origin.getX() & ~15, baseZ = origin.getZ() & ~15;
        int placed = 0;
        for (int qx = 0; qx < 16; qx += 8) {
            for (int qz = 0; qz < 16; qz += 8) {
                int x = baseX + qx + 1 + random.nextInt(6), z = baseZ + qz + 1 + random.nextInt(6);
                placed += clump(level, x, z, random);
            }
        }
        return placed > 0;
    }

    /** Lowest bedrock in the column at or above the world's floor, or Integer.MIN_VALUE if none within 24 blocks. */
    static int floorBedrock(WorldGenLevel level, int x, int z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, level.getMinY(), z);
        for (int y = level.getMinY(); y < level.getMinY() + 24; y++) {
            if (level.getBlockState(at.setY(y)).is(Blocks.BEDROCK)) return y;
        }
        return Integer.MIN_VALUE;
    }

    /** Places one clump of three in this column's floor; returns how many blocks it set. */
    static int clump(WorldGenLevel level, int x, int z, RandomSource random) {
        int floor = floorBedrock(level, x, z);
        if (floor == Integer.MIN_VALUE) return 0;
        Direction d1 = Direction.Plane.HORIZONTAL.getRandomDirection(random);
        Direction d2 = random.nextBoolean() ? d1 : d1.getClockWise(); // a line or an L
        BlockPos start = new BlockPos(x, floor, z);
        BlockPos[] spots = {start, start.relative(d1), start.relative(d1).relative(d2)};
        int n = 0;
        boolean lowered = floor > level.getMinY();
        for (BlockPos p : spots) {
            BlockPos target = lowered ? hangUnder(level, p) : nestAbove(level, p);
            if (target != null) {
                level.setBlock(target, Spikes.HIHIIRO_ORE.get().defaultBlockState(), 2);
                n++;
            }
        }
        return n;
    }

    /** Lowered world: the block just under the column's lowest bedrock, if that's open space. */
    static BlockPos hangUnder(WorldGenLevel level, BlockPos near) {
        int floor = floorBedrock(level, near.getX(), near.getZ());
        if (floor == Integer.MIN_VALUE || floor <= level.getMinY()) return null;
        BlockPos below = new BlockPos(near.getX(), floor - 1, near.getZ());
        return level.getBlockState(below).isAir() ? below : null;
    }

    /** Normal world: the first non-bedrock block above the bottom layer that touches bedrock below it. */
    static BlockPos nestAbove(WorldGenLevel level, BlockPos near) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(near.getX(), level.getMinY() + 1, near.getZ());
        for (int i = 0; i < 5; i++, at.move(Direction.UP)) {
            BlockState s = level.getBlockState(at);
            if (!s.is(Blocks.BEDROCK) && !s.isAir() && level.getBlockState(at.below()).is(Blocks.BEDROCK)) return at.immutable();
        }
        return null;
    }
}
