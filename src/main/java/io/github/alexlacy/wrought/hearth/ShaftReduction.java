package io.github.alexlacy.wrought.hearth;

import io.github.alexlacy.wrought.chem.Bloomery;
import io.github.alexlacy.wrought.chem.BloomeryConfig;
import io.github.alexlacy.wrought.chem.Formula;
import io.github.alexlacy.wrought.chem.Mineral;
import io.github.alexlacy.wrought.chem.RoastReaction;
import io.github.alexlacy.wrought.chem.Roasting;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Shaft reduction for any piece (shaft.py). Heat-only reactions come from the roasting model ({@link Bloomery#shaftStep}
 * with no gas). Reduction is one rule for every oxide: what can reduce comes from the piece's equilibrium with its
 * layer's gas (oxygen content O_eq); how fast from the shrinking-core kinetics applied to its oxygen. What is metal at
 * any moment is the piece's own closed equilibrium, so the order oxides give up their metal falls out of the data.
 */
public final class ShaftReduction {
    private ShaftReduction() {}

    public static final double REDUCE_MIN_C = Thermo.CONSTANTS.getAsJsonObject("shaft").get("REDUCE_MIN_C").getAsDouble();
    static final Set<String> NON_METAL = Set.of("C", "P", "S");

    static String up(String el) {
        return el.toUpperCase(Locale.ROOT);
    }

    /** The piece's elements for the hearth (upper case), without H and C; carbonate and hydrate oxygen left as gas. */
    public static Map<String, Double> elementsOf(Bloomery.ShaftState st) {
        Map<String, Double> raw = Bloomery.elements(st.mol);
        Map<String, Double> e = new LinkedHashMap<>();
        raw.forEach((k, v) -> {
            if (!k.equals("H") && !k.equals("C")) e.merge(up(k), v, Double::sum);
        });
        e.put("O", e.getOrDefault("O", 0.0) - 2 * raw.getOrDefault("C", 0.0) - 0.5 * raw.getOrDefault("H", 0.0) - st.oRemoved);
        st.fumed.forEach((k, v) -> e.put(k, e.getOrDefault(k, 0.0) - v));
        st.dripped.forEach((k, v) -> e.put(k, e.getOrDefault(k, 0.0) - v));
        return e;
    }

    static Map<String, Double> closedNoO(Map<String, Double> e, Map<String, Double> removed) {
        Map<String, Double> out = new LinkedHashMap<>();
        e.forEach((k, v) -> {
            if (k.equals("O")) return;
            double x = v - (removed == null ? 0.0 : removed.getOrDefault(k, 0.0));
            if (x > 1e-12) out.put(k, x);
        });
        return out;
    }

    /** Volatile elements leave the piece with the shaft gas at their vapour pressure; r is its equilibrium with the gas. */
    public static Map<String, Double> fume(Bloomery.ShaftState st, Equilibrium.Result r, double tK, double gasMol, double co2co) {
        Map<String, Double> base = elementsOf(st);
        Map<String, Double> avail = new LinkedHashMap<>();
        base.forEach((k, v) -> {
            if (!k.equals("O") && v > 0) avail.put(k, v);
        });
        Map<String, Double> outAll = new LinkedHashMap<>();
        for (var ch : Vapour.integrate(r, tK, gasMol, removed -> {
            try {
                return Equilibrium.solve(closedNoO(base, removed), tK, co2co, null, true, 2, null);
            } catch (RuntimeException ex) {
                return null;
            }
        }, avail)) {
            ch.out().forEach((e, v) -> {
                if (!e.equals("O")) outAll.merge(e, v, Double::sum);
            });
        }
        outAll.forEach((e, v) -> st.fumed.merge(e, v, Double::sum));
        return outAll;
    }

    /** Measured reducibility, weighted by each mineral's oxygen (1 for minerals without a measurement). */
    public static double mineralFactor(Bloomery.ShaftState st, BloomeryConfig.Reduction red) {
        double num = 0, den = 0;
        for (var m : st.mol.entrySet()) {
            double n = m.getValue();
            if (n <= 0) continue;
            Map<String, Integer> f = Formula.atoms(Mineral.get(m.getKey()).formula());
            double o = f.getOrDefault("O", 0) * n;
            if (o <= 0) continue;
            boolean metal = false;
            for (String el : f.keySet()) metal |= Thermo.METAL_ELEMENTS.contains(up(el)) && !NON_METAL.contains(up(el));
            if (!metal) continue;
            num += red.mineralFactor().getOrDefault(m.getKey(), 1.0) * o;
            den += o;
        }
        return den > 0 ? num / den : 1.0;
    }

    /**
     * One step of dt hours in a layer at tempC with gas ratio co2co and gas strength 0..1. gasMol: shaft gas passing
     * this piece this step. Mutates st.
     */
    public static void step(Bloomery.ShaftState st, double tempC, double dt, double co2co, double gasStrength, double gasMol,
                            List<RoastReaction> reactions, BloomeryConfig.Smelt k) {
        Bloomery.shaftStep(st, tempC, dt, 0.0, reactions, k);
        if (tempC < 500) return;
        Map<String, Double> e = elementsOf(st);
        String key = Math.round(tempC) + "|" + String.format(Locale.ROOT, "%.3f", co2co);
        if (!key.equals(st.eqKey) || gasMol > 0) {
            try {
                double tK = tempC + 273.15;
                var r = Equilibrium.solve(closedNoO(e, null), tK, co2co, null, true, 3, null);
                double o = 0;
                for (var p : r.phases) if (!p.kind().equals("gas")) o += p.elements().getOrDefault("O", 0.0);
                st.oEq = o;
                if (!fume(st, r, tK, gasMol, co2co).isEmpty()) e = elementsOf(st);
            } catch (RuntimeException ex) {
                st.oEq = e.getOrDefault("O", 0.0);
            }
            st.eqKey = key;
        }
        var red = k.reduction();
        if (tempC < REDUCE_MIN_C || gasStrength <= 0) return;
        double oNow = e.getOrDefault("O", 0.0), oEq = st.oEq;
        if (oNow <= oEq + 1e-9) return;
        if (Double.isNaN(st.oRef) || st.oRef < oNow) st.oRef = oNow;
        double span = st.oRef - oEq;
        double x = span > 0 ? Math.max(0.0, Math.min(1.0, 1 - (oNow - oEq) / span)) : 1.0;
        double rate = mineralFactor(st, red) * gasStrength * (st.phi + red.porosityBase()) / red.porosityRef()
                * Math.exp(-red.tauEaKj() * 1000 / 8.314 * (1 / (tempC + 273.15) - 1 / (red.tauRefC() + 273.15))) / red.tauFullHours();
        double y = Roasting.f(x) + dt * rate;
        double xn = y >= 1 ? 1.0 : Roasting.fInverse(y);
        double oNew = oEq + span * (1 - xn);
        st.oRemoved += oNow - oNew;
    }

    /** Below this nothing in a piece is solved for (°C): the shaft chemistry's gate. Lead melts at 327 °C, antimony at 631 °C. */
    static final double DRIP_MIN_C = 500;

    /**
     * Whatever is liquid in the piece at its layer's temperature (its own closed equilibrium: metal, slag or matte)
     * leaves it and trickles down to the hearth. Returns those elements (mol), already taken off the piece.
     */
    public static Map<String, Double> drip(Bloomery.ShaftState st, double tempC) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (tempC < DRIP_MIN_C) return out;
        Map<String, Double> e = elementsOf(st);
        e.values().removeIf(v -> v <= 1e-12);
        if (e.isEmpty()) return out;
        try {
            var r = Equilibrium.solve(e, tempC + 273.15, null, null, false, 2, null);
            for (var p : r.phases)
                if (p.kind().endsWith("liquid") && p.massG() > 1e-3)
                    p.elements().forEach((k, v) -> out.merge(k, Math.min(v, e.getOrDefault(k, 0.0)), Double::sum));
        } catch (RuntimeException ex) {
            return out;
        }
        out.forEach((k, v) -> st.dripped.merge(k, v, Double::sum));
        return out;
    }

    /** The piece's own metal at its current oxygen (closed equilibrium), and its elements. */
    public record MetalNow(Map<String, Double> metal, Map<String, Double> elements) {}

    public static MetalNow metalNow(Bloomery.ShaftState st, double tempC) {
        return metalNow(elementsOf(st), tempC);
    }

    /** The same from the piece's elements ({@link #elementsOf}). */
    public static MetalNow metalNow(Map<String, Double> e, double tempC) {
        Map<String, Double> metal = new LinkedHashMap<>();
        try {
            var r = Equilibrium.solve(e, tempC + 273.15, null, null, true, 3, null);
            for (var p : r.phases) if (Props.metallic(p.kind())) p.elements().forEach((k, v) -> metal.merge(k, v, Double::sum));
        } catch (RuntimeException ignored) {
        }
        return new MetalNow(metal, e);
    }
}
