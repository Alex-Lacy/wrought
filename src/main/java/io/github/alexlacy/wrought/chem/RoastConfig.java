package io.github.alexlacy.wrought.chem;

/**
 * Roasting settings, from {@code data/wrought/wrought/roasting.json}. Minecraft-free.
 *
 * @param campfireHoursPerCook heat steps one campfire cook applies
 * @param kilnTicksPerStep game ticks per heat step in each roasting kiln slot
 * @param stepHours hours per heat step
 * @param lumpRadiusCm piece radius for the roast front
 * @param o2Fraction oxygen share of the fire gas
 * @param co2Fraction CO2 share of the fire gas, which slows carbonates
 * @param o2DiffusivityCm2s oxygen diffusivity through the roasted layer at {@code diffusivityRefC}
 * @param diffusivityExponent diffusivity scales with T[K] to this power
 */
public record RoastConfig(double campfireTempC, double soulCampfireTempC, int campfireCookTicks, int campfireHoursPerCook,
                          double kilnTempC, int kilnTicksPerStep, double stepHours, double lumpRadiusCm, double o2Fraction,
                          double co2Fraction, double o2DiffusivityCm2s, double diffusivityRefC, double diffusivityExponent) {
    public static final RoastConfig DEFAULT = new RoastConfig(550, 750, 2400, 5, 750, 80, 0.25, 1.0, 0.15, 0.02, 0.02, 550, 1.75);

    /** Heat steps in one campfire cook. */
    public int campfireSteps() {
        return (int) Math.round(campfireHoursPerCook / stepHours);
    }

    /** Heat steps in this many hours. */
    public int steps(double hours) {
        return (int) Math.round(hours / stepHours);
    }
}
