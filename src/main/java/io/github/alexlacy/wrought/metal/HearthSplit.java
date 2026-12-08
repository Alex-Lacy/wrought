package io.github.alexlacy.wrought.metal;

import io.github.alexlacy.wrought.chem.Element;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/**
 * Splits the hearth's one body of metal at a temperature into its solid part (the bloom) and its liquid part (the
 * pool), with {@link PhaseSolver}. Minecraft-free. Amounts are grams by element symbol ("Fe").
 * <p>
 * The solver knows Fe, Cu, Au, Ag, Ni, Mn, Si, Cr, V, Ti, As and C (with graphite), so carbon-rich iron melts as
 * cast iron and carbon pushes copper out of liquid iron by the physics alone. Phosphorus and sulfur follow the iron;
 * anything else the solver doesn't know splits by mass. Each liquid phase is kept apart (a copper-rich and an
 * iron-rich melt can sit together); graphite counts as solid.
 */
public final class HearthSplit {
    private HearthSplit() {}

    /** @param liquids each liquid phase on its own (grams by element); {@code liquid} is their sum */
    public record Split(Map<String, Double> solid, Map<String, Double> liquid, List<Map<String, Double>> liquids) {
        public double solidGrams() {
            return total(solid);
        }

        public double liquidGrams() {
            return total(liquid);
        }
    }

    public static double total(Map<String, Double> g) {
        double t = 0;
        for (double v : g.values()) t += v;
        return t;
    }

    private static final Map<String, PhaseSolver> SOLVERS = new HashMap<>();

    private static synchronized PhaseSolver solver(TreeSet<String> els) {
        return SOLVERS.computeIfAbsent(String.join(",", els), k -> new PhaseSolver(List.copyOf(els)));
    }

    public static Split split(Map<String, Double> grams, double tempC) {
        Map<String, Double> solid = new LinkedHashMap<>(), liquid = new LinkedHashMap<>();
        List<Map<String, Double>> liquids = new ArrayList<>();
        List<String> known = AlloyData.INSTANCE.solverElements;
        Map<String, Double> x = new LinkedHashMap<>();
        TreeSet<String> els = new TreeSet<>();
        double moles = 0;
        for (var e : grams.entrySet()) {
            String up = e.getKey().toUpperCase(Locale.ROOT);
            if (e.getValue() > 1e-9 && known.contains(up)) {
                double n = e.getValue() / Element.weight(e.getKey());
                x.put(up, n);
                els.add(up);
                moles += n;
            }
        }
        double solidSolverG = 0, liquidSolverG = 0, feSolid = 0, feLiquid = 0;
        if (moles > 0) {
            List<PhaseSolver.Phase> phases;
            try {
                phases = solver(els).solve(x, tempC + 273.15);
            } catch (RuntimeException ex) {
                phases = List.of();
            }
            if (phases.isEmpty()) {
                for (var e : grams.entrySet()) if (known.contains(e.getKey().toUpperCase(Locale.ROOT))) solid.merge(e.getKey(), e.getValue(), Double::sum);
            }
            for (PhaseSolver.Phase p : phases) {
                boolean liq = p.name().equals("LIQUID");
                Map<String, Double> band = new LinkedHashMap<>();
                for (var c : p.comp().entrySet()) {
                    String sym = symbol(c.getKey());
                    double g = p.frac() * c.getValue() * moles * Element.weight(sym);
                    if (g > 1e-12) {
                        (liq ? liquid : solid).merge(sym, g, Double::sum);
                        band.put(sym, g);
                    }
                }
                if (liq && !band.isEmpty()) liquids.add(band);
            }
            // The solver's rounding: scale each element back to exactly what went in.
            for (String up : els) {
                String sym = symbol(up);
                double want = grams.get(sym), got = solid.getOrDefault(sym, 0.0) + liquid.getOrDefault(sym, 0.0);
                if (got > 0) {
                    solid.computeIfPresent(sym, (k, v) -> v * want / got);
                    liquid.computeIfPresent(sym, (k, v) -> v * want / got);
                    for (var band : liquids) band.computeIfPresent(sym, (k, v) -> v * want / got);
                } else solid.put(sym, want);
            }
            solidSolverG = total(solid);
            liquidSolverG = total(liquid);
            feSolid = solid.getOrDefault("Fe", 0.0);
            feLiquid = liquid.getOrDefault("Fe", 0.0);
        }
        // Elements the solver doesn't know: P and S follow the iron, the rest the solver's metal, by mass.
        double ironTotal = feSolid + feLiquid, solverTotal = solidSolverG + liquidSolverG;
        for (var e : grams.entrySet()) {
            String sym = e.getKey();
            if (known.contains(sym.toUpperCase(Locale.ROOT)) || e.getValue() <= 0) continue;
            boolean followsIron = (sym.equals("P") || sym.equals("S")) && ironTotal > 0;
            double s = followsIron ? feSolid / ironTotal : solverTotal > 0 ? solidSolverG / solverTotal : 1;
            if (s > 0) solid.merge(sym, e.getValue() * s, Double::sum);
            if (s < 1) {
                liquid.merge(sym, e.getValue() * (1 - s), Double::sum);
                // shared among the liquid bands by their iron (or their mass)
                double base = 0;
                for (var band : liquids) base += followsIron ? band.getOrDefault("Fe", 0.0) : total(band);
                for (var band : liquids) {
                    double w = base > 0 ? (followsIron ? band.getOrDefault("Fe", 0.0) : total(band)) / base : 1.0 / liquids.size();
                    if (w > 0) band.merge(sym, e.getValue() * (1 - s) * w, Double::sum);
                }
            }
        }
        return new Split(solid, liquid, liquids);
    }

    private static String symbol(String upper) {
        return upper.length() == 1 ? upper : upper.charAt(0) + upper.substring(1).toLowerCase(Locale.ROOT);
    }
}
