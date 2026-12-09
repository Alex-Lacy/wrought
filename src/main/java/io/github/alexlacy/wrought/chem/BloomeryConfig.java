package io.github.alexlacy.wrought.chem;

import java.util.List;
import java.util.Map;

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

    /**
     * The constants of {@link Bloomery#smelt}: slag, phosphorus, carbon, the shaft's heat (kJ per mol of each mineral
     * that reacts, paid in charcoal at {@code charcoalMj} MJ/kg), the reduction gas (none at {@code gasMinRatio}
     * effective charcoal:ore, full at {@code gasFullRatio}), reduction kinetics and porosity.
     */
    public record Smelt(double slagBaseRatio, double feoFloor, double prillLoss, double phosphorusPartition, double phosphorusTempScale,
                        double carbonBase, double gasMinRatio, double gasFullRatio, double charcoalMj, Map<String, Double> shaftHeatKjPerMol,
                        double layerDropC, double shaftCo2, Reduction reduction, Porosity porosity) {
        public static final Smelt DEFAULT = new Smelt(2.3, 0.35, 0.03, 2.5, 80, 0.5, 0.3, 1.0, 9.0,
                Map.ofEntries(Map.entry("water", 44.0), Map.entry("goethite", 25.0), Map.entry("siderite", 83.0), Map.entry("calcite", 178.0),
                        Map.entry("dolomite", 300.0), Map.entry("malachite", 70.0), Map.entry("azurite", 100.0), Map.entry("kaolinite", 270.0),
                        Map.entry("pyrolusite", 40.0), Map.entry("pyrite", 150.0), Map.entry("chrysocolla", 150.0)),
                150, 0.2, Reduction.DEFAULT, Porosity.DEFAULT);
    }

    /**
     * Shrinking-core reduction of iron oxide lumps by CO in the zone {@code zoneOffsetC} below the hearth: a lump of
     * porosity {@code porosityRef − porosityBase} at {@code tauRefC} in full gas is reduced in {@code tauFullHours};
     * in the layered shaft, only at {@code reduceMinC} and hotter;
     * the rate scales with (porosity + {@code porosityBase}), Arrhenius in {@code tauEaKj}, and each mineral's factor.
     */
    public record Reduction(double zoneOffsetC, double reduceMinC, double tauFullHours, double tauRefC, double tauEaKj, double porosityRef,
                            double porosityBase, Map<String, Double> mineralFactor) {
        public static final Reduction DEFAULT = new Reduction(150, 700, 2.0, 1000, 60, 0.40, 0.15,
                Map.of("hematite", 1.0, "magnetite", 0.7, "ilmenite", 0.05, "tenorite", 20.0));
    }

    /** Natural pore share of each mineral as mined ({@code otherInitial} for the rest), and the most a piece can have. */
    public record Porosity(Map<String, Double> initial, double otherInitial, double max) {
        public static final Porosity DEFAULT = new Porosity(Map.ofEntries(Map.entry("goethite", 0.25), Map.entry("kaolinite", 0.25),
                Map.entry("water", 0.0), Map.entry("hematite", 0.08), Map.entry("magnetite", 0.03), Map.entry("siderite", 0.05),
                Map.entry("ilmenite", 0.03), Map.entry("pyrite", 0.03), Map.entry("quartz", 0.02), Map.entry("calcite", 0.05),
                Map.entry("dolomite", 0.05), Map.entry("pyrolusite", 0.2), Map.entry("apatite", 0.05)), 0.05, 0.7);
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
