package io.github.alexlacy.wrought.hearth;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * One vapour rule for every element (vapour.py): p = p_sat(T)·aⁿ, gas-reference elements read p from their potential.
 * The passing gas leaves saturated. Anything at 1 bar or more is already in the solver's gas phase and leaves first.
 */
public final class Vapour {
    private Vapour() {}

    public static final double FRAC = Thermo.CONSTANTS.getAsJsonObject("vapour").get("FRAC").getAsDouble();
    public static final int MAX_SOLVES = Thermo.CONSTANTS.getAsJsonObject("vapour").get("MAX_SOLVES").getAsInt();
    static final Map<String, Double> GAS_N = Thermo.numbers(Thermo.D.getAsJsonObject("gas_n"));
    static final List<String> VAPOUR_ELEMENTS = new ArrayList<>(Thermo.D.getAsJsonObject("vapour").keySet());

    /** Moles of each volatile element carried per mole of gas, at the equilibrium r. */
    public static Map<String, Double> rates(Equilibrium.Result r, double t) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (r.lam == null) return out;
        double rt = Thermo.R * t;
        for (String e : VAPOUR_ELEMENTS) {
            Double lam = r.lam.get(e);
            if (lam == null) continue;
            double[] d = Thermo.VAPOUR.get(e);
            double n, p;
            if (d == null) {
                n = GAS_N.get(e);
                p = Math.exp(Math.min(n * lam / rt, 0.0));
            } else {
                n = d[0];
                double a = Math.exp(Math.min((lam - Thermo.gMetalStable(e, t)) / rt, 0.0));
                p = Math.exp(d[1] - d[2] / t) * Math.pow(a, n);
            }
            if (p > 0) out.put(e, n * p);
        }
        return out;
    }

    public static Map<String, Double> totals(Equilibrium.Result r) {
        Map<String, Double> tot = new HashMap<>();
        for (var p : r.phases) p.elements().forEach((k, v) -> tot.merge(k, v, Double::sum));
        return tot;
    }

    /** Elements in the solver's 1-bar gas phase (what boils or burns off). */
    public static Map<String, Double> gasOf(Equilibrium.Result r) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (var p : r.phases) if (p.kind().equals("gas")) p.elements().forEach((k, v) -> out.merge(k, v, Double::sum));
        return out;
    }

    /** One removal: the equilibrium it was read from, what left, and whether it left as the solver's gas phase. */
    public record Chunk(Equilibrium.Result r, Map<String, Double> out, boolean gas) {}

    /**
     * Pass gasMol of gas over the charge. resolve(removed) gives the new equilibrium with removed taken out (or null).
     * avail: what is actually there to lose (null: what r holds).
     */
    public static List<Chunk> integrate(Equilibrium.Result r, double t, double gasMol, Function<Map<String, Double>, Equilibrium.Result> resolve,
                                        Map<String, Double> avail) {
        List<Chunk> chunks = new ArrayList<>();
        Map<String, Double> removed = new HashMap<>();
        double gasLeft = gasMol;
        if (r == null) return chunks;
        Map<String, Double> av = avail != null ? new HashMap<>(avail) : totals(r);
        for (int i = 0; i < 3; i++) {
            Map<String, Double> g = new LinkedHashMap<>();
            double sum = 0;
            for (var e : gasOf(r).entrySet()) {
                double v = Math.min(e.getValue(), Math.max(0.0, av.getOrDefault(e.getKey(), e.getValue()) - removed.getOrDefault(e.getKey(), 0.0)));
                g.put(e.getKey(), v);
                sum += v;
            }
            if (sum <= 1e-12) break;
            chunks.add(new Chunk(r, g, true));
            g.forEach((k, v) -> removed.merge(k, v, Double::sum));
            r = resolve.apply(new HashMap<>(removed));
            if (r == null) return chunks;
        }
        for (int i = 0; i < MAX_SOLVES; i++) {
            if (r == null || gasLeft <= 1e-12) break;
            Map<String, Double> rt = rates(r, t), tot = totals(r);
            Map<String, Double> flow = new LinkedHashMap<>();
            for (var e : rt.entrySet()) {
                String k = e.getKey();
                if (tot.getOrDefault(k, 0.0) > 1e-12 && av.getOrDefault(k, 0.0) - removed.getOrDefault(k, 0.0) > 1e-12) flow.put(k, e.getValue());
            }
            if (flow.isEmpty()) break;
            double g = gasLeft;
            for (var e : flow.entrySet()) {
                String k = e.getKey();
                g = Math.min(g, FRAC * Math.min(tot.get(k), av.get(k) - removed.getOrDefault(k, 0.0)) / e.getValue());
            }
            Map<String, Double> out = new LinkedHashMap<>();
            for (var e : flow.entrySet()) out.put(e.getKey(), e.getValue() * g);
            gasLeft -= g;
            chunks.add(new Chunk(r, out, false));
            out.forEach((k, v) -> removed.merge(k, v, Double::sum));
            if (gasLeft <= 1e-9 || i >= MAX_SOLVES - 1) break;
            r = resolve.apply(new HashMap<>(removed));
        }
        return chunks;
    }
}
