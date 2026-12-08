package io.github.alexlacy.wrought.chem;

import java.util.List;

/**
 * Bloomery settings, from {@code data/wrought/wrought/bloomery.json}. Minecraft-free. Temperatures in °C, charcoal and
 * metal in kg (1 charcoal item = {@code charcoalKg}, 1 ingot of metal = {@code ingotKg}).
 *
 * @param speeds bellows speeds 1 to 8: charcoal burned per game hour and the hearth target at a 1:1 charge
 * @param ratioHeat hearth target change per unit of charcoal:ore ratio away from 1:1
 * @param heatMinutes, coolMinutes heat lag time constants, real minutes
 * @param noAirTempC what a lit bloomery with no air settles to, burning {@code noAirBurnKg} per game hour
 * @param shaftHeatCostCPerKg hearth cooling per kg the upper shaft drives off a piece (water, CO2...), 0 by default
 */
public record BloomeryConfig(int layers, int maxCharcoalPerLayer, int ticksPerGameHour, double heatMinutes, double coolMinutes,
                             double noAirTempC, double noAirBurnKg, double ambientC, double heightCapC, double ratioHeat,
                             double tooColdC, double matteFreezeC, double slagFreezeC, double charcoalKg, double ingotKg,
                             double shaftHeatCostCPerKg, int bellowsMaxSpeed, int reinforcedMaxSpeed, List<Speed> speeds,
                             Smelt smelt) {
    public record Speed(double burnKgPerHour, double targetC) {}

    /** The slag, reduction and phosphorus constants of {@link Bloomery#smelt}. */
    public record Smelt(double slagBaseRatio, double feoFloor, double fullReductionRatio, double prillLoss, double phosphorusPartition,
                        double phosphorusTempScale) {
        public static final Smelt DEFAULT = new Smelt(2.3, 0.35, 0.8, 0.03, 2.5, 80);
    }

    public static final BloomeryConfig DEFAULT = new BloomeryConfig(6, 4, 2400, 1.0, 4.0, 700, 2, 20, 1400, 150, 900, 1000, 1150,
            1, 1, 0, 5, 8, List.of(new Speed(4, 1030), new Speed(6, 1110), new Speed(8, 1190), new Speed(10, 1270), new Speed(12, 1350),
            new Speed(14, 1400), new Speed(16, 1440), new Speed(18, 1480)), Smelt.DEFAULT);

    /** Speed 1 to {@code speeds.size()}; 0 or less is no air. */
    public Speed speed(int speed) {
        return speeds.get(Math.max(1, Math.min(speeds.size(), speed)) - 1);
    }

    /** Where the hearth heads: the bellows' heat moved by the charge ratio, capped by the shaft's height. */
    public double target(int speed, double ratio) {
        if (speed <= 0) return noAirTempC;
        return Math.min(heightCapC, speed(speed).targetC() + ratioHeat * (ratio - 1));
    }

    public double burn(int speed) {
        return speed <= 0 ? noAirBurnKg : speed(speed).burnKgPerHour();
    }
}
