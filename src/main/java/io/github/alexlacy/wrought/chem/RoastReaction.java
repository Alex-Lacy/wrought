package io.github.alexlacy.wrought.chem;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One roasting reaction: a balanced equation between exactly one mineral of the piece, oxygen from the air, and products
 * (minerals that stay, gases that leave), with its rate. Minecraft-free; the game loads these from
 * {@code data/<ns>/wrought/roast_reaction/}.
 *
 * @param halfLifeHours half-life of the mineral at {@code referenceTempC}
 * @param co2Equilibrium carbonates only: log10 of the equilibrium CO2 pressure in atm is {@code a - b / T[K]}
 */
public record RoastReaction(String id, Kind kind, Map<String, Integer> reactants, Map<String, Integer> products,
                            double halfLifeHours, double referenceTempC, double activationEnergyKj, Co2Equilibrium co2Equilibrium) {
    /** Gas constant, J/(mol K). */
    public static final double R = 8.314;

    public enum Kind {
        /** Needs only heat: the whole piece reacts at the mineral's own rate. */
        THERMAL,
        /** As thermal, slowed by CO2 in the fire gas. */
        CARBONATE,
        /** Needs air: reacts as the roast front sweeps in through the roasted shell. */
        FRONT,
        /** A slow dense skin over the whole piece at the mineral's own rate. */
        SURFACE
    }

    public record Co2Equilibrium(double a, double b) {
        /** Equilibrium CO2 pressure in atm. */
        public double pressure(double tempC) {
            return Math.pow(10, a - b / (tempC + 273.15));
        }
    }

    public RoastReaction {
        reactants = Collections.unmodifiableMap(new LinkedHashMap<>(reactants));
        products = Collections.unmodifiableMap(new LinkedHashMap<>(products));
    }

    /** The one mineral of the piece this reaction uses up. */
    public String mineral() {
        for (String s : reactants.keySet()) if (!Gas.known(s)) return s;
        throw new IllegalStateException("Reaction " + id + " has no mineral");
    }

    /** Rate constant per hour at this temperature (Arrhenius), before any CO2 slowdown. */
    public double rate(double tempC) {
        double k = Math.log(2) / halfLifeHours
                * Math.exp(-activationEnergyKj * 1000 / R * (1 / (tempC + 273.15) - 1 / (referenceTempC + 273.15)));
        return k;
    }

    /** Share of the mineral that would react in {@code hours} on its own, at this temperature and CO2 share of the fire gas. */
    public double share(double tempC, double hours, double co2Fraction) {
        double k = rate(tempC);
        if (kind == Kind.CARBONATE) k *= Math.max(0, 1 - co2Fraction / co2Equilibrium.pressure(tempC));
        return 1 - Math.exp(-k * hours);
    }

    /** Why this reaction is not valid, or null: unknown species, not exactly one mineral reactant, bad numbers, or unbalanced. */
    public String problem() {
        int minerals = 0;
        for (var side : java.util.List.of(reactants, products)) {
            for (var e : side.entrySet()) {
                if (!Mineral.known(e.getKey()) && !Gas.known(e.getKey())) return "unknown species '" + e.getKey() + "'";
                if (e.getValue() <= 0) return "coefficient for " + e.getKey() + " must be positive";
            }
        }
        for (String s : reactants.keySet()) if (!Gas.known(s)) minerals++;
        if (minerals != 1) return "needs exactly one mineral reactant, has " + minerals;
        if (!(halfLifeHours > 0)) return "half_life_hours must be positive";
        if (!(activationEnergyKj >= 0)) return "activation_energy_kj must not be negative";
        if ((kind == Kind.CARBONATE) != (co2Equilibrium != null)) return "co2_equilibrium is for carbonate reactions, and only them";
        Map<String, Integer> left = tally(reactants), right = tally(products);
        if (!left.equals(right)) return "does not balance: " + left + " vs " + right;
        return null;
    }

    private static Map<String, Integer> tally(Map<String, Integer> side) {
        Map<String, Integer> out = new java.util.TreeMap<>();
        side.forEach((sp, n) -> Formula.atoms(formula(sp)).forEach((el, c) -> out.merge(el, c * n, Integer::sum)));
        return out;
    }

    static String formula(String species) {
        return Gas.known(species) ? Gas.formula(species) : Mineral.get(species).formula();
    }
}
