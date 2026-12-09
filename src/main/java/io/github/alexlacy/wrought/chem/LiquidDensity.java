package io.github.alexlacy.wrought.chem;

import java.util.Map;

/**
 * Densities of liquids near their melting points (g/cm³), and a mix's density from its composition alone:
 * Σ mass ÷ Σ (mass ÷ density). Metals by element; slag by oxide, each element counted as its usual oxide; matte as
 * Cu₂S and FeS. Approximate handbook values: the molten bar only needs them to order and size its bands.
 */
public final class LiquidDensity {
    private LiquidDensity() {}

    /** Liquid metals. Carbon is its apparent density dissolved in iron (cast iron melts at about 6.9). */
    static final Map<String, Double> METAL = Map.ofEntries(Map.entry("Fe", 7.0), Map.entry("Cu", 8.0), Map.entry("Au", 17.3),
            Map.entry("Ag", 9.3), Map.entry("Ni", 7.8), Map.entry("Mn", 5.95), Map.entry("Si", 2.57), Map.entry("Cr", 6.3),
            Map.entry("V", 5.5), Map.entry("Ti", 4.1), Map.entry("As", 5.2), Map.entry("C", 5.0), Map.entry("P", 4.0),
            Map.entry("S", 4.0), Map.entry("Co", 7.75), Map.entry("Mo", 9.3), Map.entry("Sb", 6.5), Map.entry("Zn", 6.6),
            Map.entry("Pb", 10.7), Map.entry("Sn", 7.0), Map.entry("W", 17.6));

    /** Slag oxides: the oxide formula an element takes and its liquid density. */
    static final Map<String, Object[]> OXIDE = Map.ofEntries(Map.entry("Fe", new Object[] {"FeO", 4.6}), Map.entry("Si", new Object[] {"SiO2", 2.2}),
            Map.entry("Al", new Object[] {"Al2O3", 2.95}), Map.entry("Mn", new Object[] {"MnO", 4.3}), Map.entry("Ca", new Object[] {"CaO", 2.6}),
            Map.entry("Mg", new Object[] {"MgO", 2.6}), Map.entry("Ti", new Object[] {"TiO2", 3.6}), Map.entry("P", new Object[] {"P2O5", 2.3}),
            Map.entry("K", new Object[] {"K2O", 2.3}), Map.entry("Na", new Object[] {"Na2O", 2.3}), Map.entry("Zn", new Object[] {"ZnO", 4.8}),
            Map.entry("Cu", new Object[] {"Cu2O", 5.5}), Map.entry("Cr", new Object[] {"Cr2O3", 4.0}), Map.entry("V", new Object[] {"V2O5", 2.5}));

    /** Density of a liquid metal from its element grams. */
    public static double metal(Map<String, Double> grams) {
        double m = 0, v = 0;
        for (var e : grams.entrySet()) {
            if (e.getValue() <= 0) continue;
            m += e.getValue();
            v += e.getValue() / METAL.getOrDefault(e.getKey(), 7.0);
        }
        return v > 0 ? m / v : 7.0;
    }

    /** Oxide grams of a slag given as element grams (oxygen not counted there). */
    public static Map<String, Double> oxides(Map<String, Double> elementGrams) {
        Map<String, Double> out = new java.util.LinkedHashMap<>();
        elementGrams.forEach((el, g) -> {
            if (g <= 0) return;
            Object[] ox = OXIDE.get(el);
            String formula = ox == null ? el : (String) ox[0];
            double per = ox == null ? 1 : Formula.molarMass(formula) / (Formula.atoms(formula).getOrDefault(el, 1) * Element.weight(el));
            out.merge(formula, g * per, Double::sum);
        });
        return out;
    }

    /** Density of a slag from its oxide grams. */
    public static double slag(Map<String, Double> oxideGrams) {
        double m = 0, v = 0;
        for (var e : oxideGrams.entrySet()) {
            if (e.getValue() <= 0) continue;
            double rho = 3.0;
            for (Object[] o : OXIDE.values()) if (o[0].equals(e.getKey())) rho = (double) o[1];
            m += e.getValue();
            v += e.getValue() / rho;
        }
        return v > 0 ? m / v : 3.0;
    }

    /** Matte (element grams of Cu, Fe and S) as Cu₂S (liquid about 5.2) and FeS (about 3.9). */
    public static double matte(Map<String, Double> grams) {
        double cu = grams.getOrDefault("Cu", 0.0), fe = grams.getOrDefault("Fe", 0.0);
        double cu2s = cu * Formula.molarMass("Cu2S") / (2 * Element.weight("Cu")), fes = fe * Formula.molarMass("FeS") / Element.weight("Fe");
        double m = cu2s + fes;
        return m > 0 ? m / (cu2s / 5.2 + fes / 3.9) : 4.5;
    }
}
