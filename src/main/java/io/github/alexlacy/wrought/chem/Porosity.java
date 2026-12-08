package io.github.alexlacy.wrought.chem;

import java.util.Map;

/**
 * A piece's porosity: the pore share of its volume. Each mineral starts with its natural pores as mined; a lump keeps
 * its outside size, so solid volume that a reaction removes (water, CO2, SO2 leaving, or a denser product) becomes
 * pores. Porous pieces reduce faster in the bloomery. Minecraft-free; a port of {@code smelting/bloomery.py}.
 */
public final class Porosity {
    private Porosity() {}

    /** Solid volume (cm³) of a mineral mix in moles, or in any amounts proportional to moles. Free water is not solid. */
    public static double solidVolume(Map<String, Double> mol) {
        double v = 0;
        for (var e : mol.entrySet()) {
            if (e.getValue() <= 0 || e.getKey().equals("water")) continue;
            Mineral m = Mineral.get(e.getKey());
            v += e.getValue() * m.molarMass() / m.density();
        }
        return v;
    }

    /** Porosity of a freshly mined piece: each mineral's natural pore share, weighted by its solid volume. */
    public static double initial(Map<String, Double> mol, BloomeryConfig.Porosity c) {
        double total = 0, pores = 0;
        for (var e : mol.entrySet()) {
            if (e.getValue() <= 0 || e.getKey().equals("water")) continue;
            Mineral m = Mineral.get(e.getKey());
            double v = e.getValue() * m.molarMass() / m.density();
            total += v;
            pores += c.initial().getOrDefault(e.getKey(), c.otherInitial()) * v;
        }
        return total > 0 ? pores / total : 0;
    }

    /** Porosity after a change from {@code before} to {@code after} (same piece, same basis), from {@code phi}. */
    public static double update(double phi, Map<String, Double> before, Map<String, Double> after, BloomeryConfig.Porosity c) {
        double vb = solidVolume(before), va = solidVolume(after);
        return vb > 0 ? Math.max(0.0, Math.min(c.max(), 1 - (1 - phi) * va / vb)) : phi;
    }

    /** Porosity of {@code now}, a piece that was {@code original} with porosity {@code phiStart} (NaN: freshly mined). */
    public static double after(Map<String, Double> original, Map<String, Double> now, double phiStart, BloomeryConfig.Porosity c) {
        double phi = Double.isNaN(phiStart) ? initial(original, c) : phiStart;
        double v0 = solidVolume(original) / (1 - phi), v = solidVolume(now);
        return v0 > 0 ? Math.max(0.0, Math.min(c.max(), 1 - v / v0)) : phi;
    }

    /** Moles per gram of a piece, from its minerals' mass fractions. */
    public static Map<String, Double> moles(Map<String, Double> massFractions) {
        Map<String, Double> mol = new java.util.LinkedHashMap<>();
        massFractions.forEach((m, w) -> mol.put(m, w / Mineral.get(m).molarMass()));
        return mol;
    }

    /** Moles per gram of metal: unchanged by roasting, so a fair before/after basis for {@link #update}. */
    public static Map<String, Double> molesPerMetal(Map<String, Double> massFractions, double metalShare) {
        Map<String, Double> mol = moles(massFractions);
        mol.replaceAll((k, v) -> v / metalShare);
        return mol;
    }
}
