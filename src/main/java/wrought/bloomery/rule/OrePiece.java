package wrought.bloomery.rule;

import wrought.chem.Bloomery;
import wrought.chem.BloomeryConfig;
import wrought.chem.Formula;
import wrought.chem.Mineral;
import wrought.chem.Porosity;
import wrought.chem.RoastConfig;
import wrought.chem.RoastReaction;
import wrought.chem.Roasting;
import wrought.hearth.Thermo;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * One piece of ore for the furnace: an ore type at a roast count. Everything else follows from those two facts and is
 * worked out once, when data loads ({@link #table}): its minerals as moles in {@link Numbers#oreG} grams of raw ore,
 * its porosity, its elements, its traits and how many campfire steps would finish it. Immutable and Minecraft-free, so
 * a smelt's snapshot can hold it. The reference is {@code bloomery_rule.py} (raw_piece, roast, ore_traits).
 *
 * @param elements       element moles (upper-case symbols) once water and carbonate have left, without hydrogen and carbon
 * @param sulfurPct      sulfur as a percent of those elements' mass
 * @param roastsToFinish campfire steps before the piece drops off; 0 means it is roasted through and refused
 * @param ironUnits      its iron in anvil units, for the tooltip
 */
public record OrePiece(String ore, int roasts, Map<String, Double> mol, double phi, Map<String, Double> elements, double sulfurPct,
                       List<OreTrait> traits, int roastsToFinish, int ironUnits) {
    /** What an ore is like, as its tooltip says it. In the tooltip's order. */
    public enum OreTrait {
        SULFUROUS, FLINTY, FLUXING, TIGHT, DENSE, MANGANESE, PHOSPHORIC;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Whether it still fumes on a fire and spoils a charge. */
    public boolean sulfurous(Numbers k) {
        return sulfurPct >= k.traitSulfur;
    }

    /**
     * The pieces of one ore type at roast counts 0 to {@link Numbers#roastMax}, from its raw minerals (mass fractions).
     * Each roast count is run in the roasting model from the raw ore for the summed hours, as the reference does.
     */
    public static List<OrePiece> table(String ore, Map<String, Double> minerals, List<RoastReaction> reactions, RoastConfig roast, Numbers k) {
        double sum = 0;
        for (double w : minerals.values()) sum += w;
        Map<String, Double> comp = new LinkedHashMap<>();
        for (var e : minerals.entrySet()) comp.put(e.getKey(), e.getValue() / sum);
        BloomeryConfig.Porosity pores = new BloomeryConfig.Porosity(k.porosityInitial, k.porosityOther, k.porosityMax);
        // More than the game hands out: a trait asks what one more roast would do, and the campfire how many more it takes.
        int n = Math.max(2 * k.roastMax + 1, 2);
        List<Map<String, Double>> mols = new ArrayList<>();
        double[] phi = new double[n], sulfur = new double[n], share = new double[n];
        List<Map<String, Double>> els = new ArrayList<>();
        for (int r = 0; r < n; r++) {
            Roasting.Result res = Roasting.roast(comp, Map.of(), 0, k.roastC, roast.steps(k.roastHours * r), reactions, roast);
            Map<String, Double> mol = new LinkedHashMap<>();
            for (var e : res.minerals().entrySet()) mol.put(e.getKey(), e.getValue() * res.massFactor() * k.oreG / Mineral.get(e.getKey()).molarMass());
            mols.add(Collections.unmodifiableMap(mol));
            phi[r] = r == 0 ? Porosity.initial(mol, pores) : Porosity.after(mols.get(0), mol, Double.NaN, pores);
            els.add(Collections.unmodifiableMap(elements(mol)));
            sulfur[r] = sulfurPct(els.get(r));
            share[r] = reactedShare(mol, phi[r], 2.0, k);
        }
        List<OrePiece> out = new ArrayList<>();
        for (int r = 0; r <= k.roastMax; r++) {
            int finish = 0;
            if (!(r >= 1 && sulfur[r] < k.traitSulfur)) {
                while (finish < k.roastMax) {
                    finish++;
                    if (sulfur[r + finish] < k.traitSulfur) break;
                }
            }
            Map<String, Double> e = els.get(r);
            int iron = (int) (e.getOrDefault("FE", 0.0) * Thermo.am("FE") / k.unitG);
            out.add(new OrePiece(ore, r, mols.get(r), phi[r], e, sulfur[r], traits(e, sulfur[r], share[r], share[r + 1], k), finish, iron));
        }
        return Collections.unmodifiableList(out);
    }

    /** Element moles of a mineral mix as the hearth sees it: carbonate and hydrate oxygen leave as CO2 and H2O on the way down. */
    public static Map<String, Double> elements(Map<String, Double> mol) {
        Map<String, Double> raw = Bloomery.elements(mol);
        Map<String, Double> e = new LinkedHashMap<>();
        raw.forEach((el, v) -> {
            if (!el.equals("H") && !el.equals("C")) e.put(el.toUpperCase(Locale.ROOT), v);
        });
        e.put("O", e.getOrDefault("O", 0.0) - 2 * raw.getOrDefault("C", 0.0) - 0.5 * raw.getOrDefault("H", 0.0));
        e.values().removeIf(v -> !(v > 1e-12));
        return e;
    }

    public static double grams(Map<String, Double> elements) {
        double g = 0;
        for (var e : elements.entrySet()) g += e.getValue() * Thermo.am(e.getKey());
        return g;
    }

    static double sulfurPct(Map<String, Double> elements) {
        double g = grams(elements);
        return 100 * elements.getOrDefault("S", 0.0) * Thermo.am("S") / (g != 0 ? g : 1e-9);
    }

    /** Step 2: the share of a piece that reduces at {@code c} charcoal per ore, each oxide mineral weighted by its oxygen. */
    public double reactedShare(double c, Numbers k) {
        return reactedShare(mol, phi, c, k);
    }

    static double reactedShare(Map<String, Double> mol, double phi, double c, Numbers k) {
        BloomeryConfig.Reduction red = new BloomeryConfig.Reduction(0, 0, k.tauFullHours, k.tauRefC, k.tauEaKj, k.porosityRef, k.porosityBase, k.mineralFactor);
        double gas = k.gasStrength(c), num = 0, den = 0;
        for (var e : mol.entrySet()) {
            double n = e.getValue();
            Map<String, Integer> f = Formula.atoms(Mineral.get(e.getKey()).formula());
            double o = f.getOrDefault("O", 0) * n;
            if (n <= 0 || o <= 0 || k.rock.contains(e.getKey()) || !reducible(f)) continue;
            num += Bloomery.reducedShare(e.getKey(), phi, k.zoneC, k.zoneHours, gas, red) * o;
            den += o;
        }
        return den != 0 ? num / den : 1.0;
    }

    /** Whether a mineral holds a metal the fire can win: any metal element but carbon, phosphorus and sulfur. */
    private static boolean reducible(Map<String, Integer> formula) {
        for (String el : formula.keySet()) {
            String up = el.toUpperCase(Locale.ROOT);
            if (!up.equals("C") && !up.equals("P") && !up.equals("S") && Thermo.METAL_ELEMENTS.contains(up)) return true;
        }
        return false;
    }

    private static List<OreTrait> traits(Map<String, Double> e, double sulfur, double shareNow, double shareRoasted, Numbers k) {
        double fe = g(e, "FE");
        if (fe == 0) fe = 1e-9;
        List<OreTrait> out = new ArrayList<>();
        if (sulfur >= k.traitSulfur) out.add(OreTrait.SULFUROUS);
        double acid = g(e, "SI") * 60.08 / 28.086 + g(e, "AL") * 101.96 / 53.96 + g(e, "TI") * 79.87 / 47.87;
        double basic = g(e, "CA") * 56.08 / 40.08 + g(e, "MG") * 40.30 / 24.305 + g(e, "MN") * 70.94 / 54.94;
        if ((acid - basic) / fe >= k.traitFlinty) out.add(OreTrait.FLINTY);
        if (acid > 0 && basic / acid >= k.traitFluxing) out.add(OreTrait.FLUXING);
        if (shareRoasted - shareNow >= k.traitTight) out.add(OreTrait.TIGHT);
        else if (shareRoasted < k.traitDense) out.add(OreTrait.DENSE);
        if (100 * g(e, "MN") / fe >= k.traitManganese) out.add(OreTrait.MANGANESE);
        if (100 * g(e, "P") / fe >= k.traitPhosphorus) out.add(OreTrait.PHOSPHORIC);
        return List.copyOf(out);
    }

    private static double g(Map<String, Double> e, String el) {
        return e.getOrDefault(el, 0.0) * Thermo.am(el);
    }
}
