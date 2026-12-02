package io.github.alexlacy.wrought.forge;

import com.mojang.serialization.MapCodec;
import io.github.alexlacy.wrought.Wrought;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;

/**
 * Where antarcticite is found: clusters of crystals standing on ice or snow at the surface of the biomes in
 * {@code wrought:has_antarcticite} (ice spikes, frozen oceans and snowy slopes by default). Each chunk gets a few
 * tries at random columns; a try takes only on ice, packed ice, blue ice or a snow block, so it is common on an ice
 * spike field or a frozen sea and thin where the ground is mostly stone.
 */
public record AntarcticiteFeature() implements Feature {
    public static final MapCodec<AntarcticiteFeature> CODEC = MapCodec.unit(AntarcticiteFeature::new);
    public static final TagKey<Biome> BIOMES = TagKey.create(Registries.BIOME, Wrought.id("has_antarcticite"));
    /** Tries per chunk, and the chance each one that lands on ice or snow leaves a cluster: about one cluster in two chunks of solid ice. */
    public static final int TRIES = 2;
    public static final float CHANCE = 0.25f;

    @Override
    public MapCodec<AntarcticiteFeature> codec() {
        return CODEC;
    }

    static boolean bed(BlockState below) {
        return below.is(Blocks.ICE) || below.is(Blocks.PACKED_ICE) || below.is(Blocks.BLUE_ICE) || below.is(Blocks.SNOW_BLOCK);
    }

    /** Stands a cluster at the surface position {@code at} (the first block above the ground) if it is ice or snow there. */
    static boolean plant(WorldGenLevel level, BlockPos.MutableBlockPos at) {
        if (level.getBlockState(at.below()).is(Blocks.SNOW)) at.move(0, -1, 0); // a snow layer over the ground: the cluster stands in it
        BlockState here = level.getBlockState(at);
        if (!here.isAir() && !here.is(Blocks.SNOW)) return false;
        if (!bed(level.getBlockState(at.below()))) return false;
        level.setBlock(at, Forge.ANTARCTICITE_CRYSTAL.get().defaultBlockState(), 2);
        return true;
    }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
        int baseX = origin.getX() & ~15, baseZ = origin.getZ() & ~15;
        boolean placed = false;
        for (int i = 0; i < TRIES; i++) {
            int x = baseX + random.nextInt(16), z = baseZ + random.nextInt(16);
            boolean lucky = random.nextFloat() < CHANCE;
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (lucky && level.getBiome(at).is(BIOMES) && plant(level, at)) placed = true;
        }
        return placed;
    }
}
