package io.github.alexlacy.wrought.spike;

import io.github.alexlacy.wrought.Wrought;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

/**
 * Antarcticite's climate (real: calcium chloride hexahydrate, melts at about 30 C): it stays solid only in the cold.
 * Once a second, wherever a piece is (see the forge package's Frost, which calls this), it warms up outside cold
 * biomes and cools down in them. Warm long enough and it goes slushy and useless until it has been back in the
 * cold a few seconds. In the Nether it boils away for good.
 *
 * <p>"Cold" is a biome tag, wrought:antarcticite_stays_frozen (snowy and icy biomes by default, so packs and
 * Dominion presets can change it), or anywhere above y 160 (mountain air).
 */
public final class Antarcticite {
    private Antarcticite() {}

    public static final TagKey<Biome> COLD = TagKey.create(Registries.BIOME, Wrought.id("antarcticite_stays_frozen"));
    /** Seconds outside the cold before it goes slushy, and how much faster it refreezes than it melts. */
    public static final int MELT_SECONDS = 10, REFREEZE_RATE = 3;
    public static final int COLD_ABOVE_Y = 160;

    public enum Climate { COLD, WARM, BOILING }

    public static Climate climate(ServerLevel level, BlockPos pos) {
        if (level.dimension() == Level.NETHER) return Climate.BOILING;
        if (pos.getY() > COLD_ABOVE_Y || level.getBiome(pos).is(COLD)) return Climate.COLD;
        return Climate.WARM;
    }

    /**
     * One second of weather for a piece. Returns false if the piece boiled away (the caller removes it).
     * Components change only when the state does, so a piece sitting still sends no item updates.
     */
    public static boolean step(ItemStack stack, Climate climate) {
        if (climate == Climate.BOILING) return false;
        int warmth = stack.getOrDefault(Spikes.WARMTH.get(), 0);
        int next = climate == Climate.WARM ? Math.min(MELT_SECONDS, warmth + 1) : Math.max(0, warmth - REFREEZE_RATE);
        if (next != warmth) {
            if (next == 0) stack.remove(Spikes.WARMTH.get());
            else stack.set(Spikes.WARMTH.get(), next);
        }
        boolean slushy = stack.has(Spikes.SLUSHY.get());
        if (!slushy && next >= MELT_SECONDS) stack.set(Spikes.SLUSHY.get(), true);
        else if (slushy && next == 0) stack.remove(Spikes.SLUSHY.get());
        return true;
    }

    public static boolean slushy(ItemStack stack) {
        return stack.has(Spikes.SLUSHY.get());
    }
}
