package io.github.alexlacy.wrought.forge;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;

/**
 * Coal burns with a sulfurous, yellowish smoke that charcoal doesn't give, so a fire shows which it is burning. A
 * hearth, smelter or crucible with mostly coal in it puts these yellow puffs into its smoke.
 */
final class CoalSmoke {
    /** A dirty sulfur yellow. */
    static final int COLOUR = 0xC8B040;
    /** How much of the fuel must be coal before the smoke shows it. */
    static final double SHOWS = 0.25;
    private static final DustParticleOptions PUFF = new DustParticleOptions(COLOUR, 1.6f);

    private CoalSmoke() {
    }

    /** Share of the fuel's carbon that is coal, from the sulfur it carries. */
    static double share(double carbon, double carbonSulfur) {
        return carbon <= 0 ? 0 : Math.min(1, carbonSulfur / carbon / MetalSources.COAL_SULFUR);
    }

    /** Puffs of yellow smoke rising from {@code (x, y, z)}. */
    static void puff(ServerLevel level, double x, double y, double z, int count, double spread) {
        RandomSource rnd = level.getRandom();
        for (int i = 0; i < count; i++)
            level.sendParticles(PUFF, x + (rnd.nextDouble() - 0.5) * 2 * spread, y + rnd.nextDouble() * 0.4, z + (rnd.nextDouble() - 0.5) * 2 * spread, 1, 0, 0.05, 0, 0.01);
    }
}
