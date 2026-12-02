package io.github.alexlacy.wrought.metal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * From a composition to phases, hardness, toughness, flaws, colour and melting range: a port of
 * tools/alloysim/alloy.py's analyse(). No fixed alloy recipes and no "majority metal" rule.
 *
 * <ol>
 *   <li>The phase solver splits the substitutional elements (everything but C, P, S) into phases.</li>
 *   <li>Carbon, phosphorus and sulfur go to the iron-rich phases; with no iron, carbon floats off as dross.</li>
 *   <li>Each phase gets properties from its own model: iron phases the steel model, other solid solutions
 *       Labusch-type solid-solution strengthening, compounds are hard and brittle.</li>
 *   <li>Phases combine by weight; a brittle phase over a quarter of the piece makes the whole piece brittle.</li>
 * </ol>
 *
 * Compositions are weight fractions or percents (any total) keyed by element symbol in either case. Results are
 * cached by composition rounded to 0.01 wt%, so repeated questions about the same metal cost nothing.
 */
public final class Alloy {
    private Alloy() {}

    private static final AlloyData D = AlloyData.INSTANCE;
    private static final java.util.Set<String> INTERSTITIAL = java.util.Set.of("C", "P", "S");

    /** One phase's share of the piece and what it contributes. */
    public record Part(String kind, double share, double hv, double hvWork, double tough, String detail) {}

    /**
     * Properties of a piece: hardness as cast or annealed, after heavy cold hammering, the working edge, a
     * toughness index (1 = tough like copper, under 0.3 = too brittle for a tool), density (g/cm3) and colour.
     */
    public record Properties(double hvAnnealed, double hvWorked, double edgeHv, double toughness, double density, int colour,
                             List<PhaseSolver.Phase> phases, List<Part> parts, List<String> flaws) {}

    /** How the piece was treated: quench medium (null = none), temper temperature (NaN = none), edge thickness. */
    public record Treatment(String quench, double temperC, double thicknessIn, double inclusions) {
        public static final Treatment AS_CAST = new Treatment(null, Double.NaN, 0.15, 0);
    }

    private static final Map<String, PhaseSolver> SOLVERS = new HashMap<>();
    private static final Map<String, Properties> PROPS = lru(512);
    private static final Map<String, double[]> MELT = lru(512);

    private static <V> Map<String, V> lru(int size) {
        return Collections.synchronizedMap(new LinkedHashMap<>(64, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, V> e) {
                return size() > size;
            }
        });
    }

    /** Weight percents (sum 100), upper-case symbols, elements the model doesn't know dropped. */
    public static Map<String, Double> normalise(Map<String, Double> comp) {
        Map<String, Double> wt = new TreeMap<>();
        double tot = 0;
        for (var e : comp.entrySet()) {
            String k = e.getKey().toUpperCase(Locale.ROOT);
            if (e.getValue() == null || e.getValue() <= 0 || !D.atomicMass.containsKey(k)) continue;
            if (!INTERSTITIAL.contains(k) && !D.solverElements.contains(k)) continue;
            wt.merge(k, e.getValue(), Double::sum);
            tot += e.getValue();
        }
        if (tot <= 0) return wt;
        for (var e : wt.entrySet()) e.setValue(100 * e.getValue() / tot);
        return wt;
    }

    static String key(Map<String, Double> wt, Treatment t) {
        StringBuilder sb = new StringBuilder();
        for (var e : wt.entrySet()) sb.append(e.getKey()).append(Math.round(e.getValue() * 100)).append(',');
        if (t != null) sb.append(t.quench).append('|').append(t.temperC).append('|').append(t.thicknessIn).append('|').append(Math.round(t.inclusions * 1e4));
        return sb.toString();
    }

    private static synchronized PhaseSolver solver(java.util.Collection<String> els) {
        TreeSet<String> s = new TreeSet<>(els);
        return SOLVERS.computeIfAbsent(String.join(",", s), k -> new PhaseSolver(new ArrayList<>(s)));
    }

    static Map<String, Double> toMole(Map<String, Double> wt) {
        Map<String, Double> m = new TreeMap<>();
        double s = 0;
        for (var e : wt.entrySet()) if (e.getValue() > 0) s += m.compute(e.getKey(), (k, v) -> e.getValue() / D.atomicMass.get(k));
        for (var e : m.entrySet()) e.setValue(e.getValue() / s);
        return m;
    }

    static Map<String, Double> toWt(Map<String, Double> x) {
        Map<String, Double> m = new TreeMap<>();
        double s = 0;
        for (var e : x.entrySet()) s += m.compute(e.getKey(), (k, v) -> e.getValue() * D.atomicMass.get(k));
        for (var e : m.entrySet()) e.setValue(100 * e.getValue() / s);
        return m;
    }

    private static Map<String, Double> substitutional(Map<String, Double> wt) {
        Map<String, Double> sub = new TreeMap<>(wt);
        sub.keySet().removeAll(INTERSTITIAL);
        double tot = sub.values().stream().mapToDouble(Double::doubleValue).sum();
        if (tot > 0) sub.replaceAll((k, v) -> 100 * v / tot);
        return sub;
    }

    public static Properties properties(Map<String, Double> comp) {
        return properties(comp, Treatment.AS_CAST);
    }

    public static Properties properties(Map<String, Double> comp, Treatment t) {
        Map<String, Double> wt = normalise(comp);
        if (wt.isEmpty()) return new Properties(0, 0, 0, 0, 1, 0x808080, List.of(), List.of(), List.of());
        String key = key(wt, t);
        Properties cached = PROPS.get(key);
        if (cached != null) return cached;
        Properties p = compute(wt, t);
        PROPS.put(key, p);
        return p;
    }

    private static Properties compute(Map<String, Double> wtAll, Treatment t) {
        Map<String, Double> inter = new TreeMap<>();
        for (String k : INTERSTITIAL) if (wtAll.containsKey(k)) inter.put(k, wtAll.get(k));
        Map<String, Double> wt = substitutional(wtAll);
        List<String> flaws = new ArrayList<>();
        if (wt.isEmpty()) { // only carbon and the like: no metal at all
            return new Properties(0, 0, 0, 0, 2, 0x303030, List.of(), List.of(), List.of("no metal: it is all dross"));
        }
        Map<String, Double> x = toMole(wt);
        List<PhaseSolver.Phase> phases = solver(x.keySet()).solve(x, 800.0);
        double[] mass = new double[phases.size()];
        double totalMass = 0, feMass = 0;
        boolean[] fe = new boolean[phases.size()];
        for (int i = 0; i < phases.size(); i++) {
            var p = phases.get(i);
            double mm = 0;
            for (var e : p.comp().entrySet()) mm += e.getValue() * D.atomicMass.get(e.getKey());
            mass[i] = p.frac() * mm;
            totalMass += mass[i];
            fe[i] = p.comp().getOrDefault("FE", 0.0) > 0.5;
            if (fe[i]) feMass += mass[i];
        }
        List<Part> parts = new ArrayList<>();
        Map<String, Double> firstFe = null;
        for (int i = 0; i < phases.size(); i++) {
            var p = phases.get(i);
            double share = mass[i] / totalMass;
            if (fe[i]) {
                Map<String, Double> pw = ironPhaseWt(p, inter, totalMass, feMass);
                if (firstFe == null) firstFe = pw;
                double[] ht = Steel.heatTreat(pw, t.quench(), t.temperC(), t.thicknessIn());
                double hv = ht[0];
                List<String> fl = Steel.flaws(pw);
                double tough = Math.max(0.05, 1.0 - Math.max(hv - 200, 0) / 1000
                        - (fl.stream().anyMatch(f -> f.contains("cold short")) ? 0.35 : 0)
                        - (fl.stream().anyMatch(f -> f.contains("high silicon")) ? 0.4 : 0)
                        - (pw.getOrDefault("C", 0.0) > 2.0 ? 0.5 : 0));
                if (Double.isNaN(t.temperC()) && ht[1] > 0.5 && pw.getOrDefault("C", 0.0) > 0.5) {
                    fl.add("untempered high-carbon martensite: glass-hard and chips");
                    tough *= 0.5;
                }
                parts.add(new Part("iron", share, hv, t.quench() == null ? hv * 1.15 + 20 : hv, tough,
                        String.format(Locale.ROOT, "carbon %.2f%%, martensite %.0f%%", pw.getOrDefault("C", 0.0), ht[1] * 100)));
                flaws.addAll(fl);
            } else if (D.compoundHv.containsKey(p.name())) {
                double hv = D.compoundHv.get(p.name());
                parts.add(new Part("compound", share, hv, hv, 0.1, p.name()));
            } else {
                Map<String, Double> y = new TreeMap<>();
                for (var e : p.comp().entrySet()) if (e.getValue() > 1e-6) y.put(e.getKey(), e.getValue());
                double hv = ssHardness(y);
                parts.add(new Part("solid solution", share, hv, 1.4 * hv + 50, 1.0, p.name()));
                if (inter.getOrDefault("C", 0.0) > 0 && feMass == 0) flaws.add("carbon does not dissolve here: it floats off as dross");
            }
        }
        double hv = 0, hvw = 0, tough = 0, brittle = 0;
        boolean anyIron = false;
        for (Part q : parts) {
            hv += q.share() * q.hv();
            hvw += q.share() * q.hvWork();
            tough += q.share() * q.tough();
            if (q.tough() < 0.3) brittle += q.share();
            anyIron |= q.kind().equals("iron");
        }
        if (parts.size() > 1) {
            double f = parts.stream().mapToDouble(Part::share).min().orElse(0);
            hv += 20 * 4 * f * (1 - f);
            hvw += 20 * 4 * f * (1 - f);
        }
        if (brittle > 0.25) tough *= 0.4;
        tough *= inclusionFactor(t.inclusions());
        double edge = !anyIron || t.quench() == null ? hvw : hv;
        return new Properties(hv, hvw, edge, tough, density(wt), colour(x), phases, parts, new ArrayList<>(new TreeSet<>(flaws)));
    }

    private static Map<String, Double> ironPhaseWt(PhaseSolver.Phase p, Map<String, Double> inter, double totalMass, double feMass) {
        return ironPhaseWt(p, inter, totalMass, feMass, true);
    }

    private static Map<String, Double> ironPhaseWt(PhaseSolver.Phase p, Map<String, Double> inter, double totalMass, double feMass, boolean renormalise) {
        Map<String, Double> c = new TreeMap<>();
        for (var e : p.comp().entrySet()) if (e.getValue() > 1e-6) c.put(e.getKey(), e.getValue());
        Map<String, Double> pw = toWt(c);
        for (var e : inter.entrySet()) pw.put(e.getKey(), e.getValue() * totalMass / feMass);
        if (!renormalise) return pw; // the prototype's melting range uses the un-renormalised mix
        double tot = pw.values().stream().mapToDouble(Double::doubleValue).sum();
        pw.replaceAll((k, v) -> 100 * v / tot);
        return pw;
    }

    /** Annealed hardness of a solid solution with mole fractions y. */
    public static double ssHardness(Map<String, Double> y) {
        double hv = 0;
        List<String> els = new ArrayList<>();
        for (var e : y.entrySet()) {
            hv += e.getValue() * D.annealedHv.get(e.getKey());
            if (e.getValue() > 1e-4) els.add(e.getKey());
        }
        for (int i = 0; i < els.size(); i++)
            for (int j = i + 1; j < els.size(); j++) {
                String a = els.get(i), b = els.get(j);
                hv += D.kSs * Math.pow(misfit(a, b), 4.0 / 3) * Math.pow(y.get(a) * y.get(b), 2.0 / 3);
            }
        return hv;
    }

    static double misfit(String a, String b) {
        double va = D.volume(a), vb = D.volume(b);
        double dd = 2 * Math.abs(va - vb) / (va + vb);
        if (D.soluteVolume.containsKey(a) || D.soluteVolume.containsKey(b)) return dd;
        double ga = D.elastic.get(a)[2], gb = D.elastic.get(b)[2];
        double eta = 2 * Math.abs(ga - gb) / (ga + gb);
        eta = eta / (1 + 0.5 * eta);
        return Math.sqrt(dd * dd + Math.pow(D.betaMod * eta, 2));
    }

    /** Inclusions (additives, slag): toughness falls as volume fraction^-1/6 (Hahn and Rosenfield, 1975). */
    public static double inclusionFactor(double fVol) {
        return Math.pow(D.inclusionBase / (D.inclusionBase + Math.max(fVol, 0)), 1.0 / 6);
    }

    /** Approximate density (g/cm3) from molar volumes, from weight percents of the substitutional elements. */
    public static double density(Map<String, Double> wt) {
        Map<String, Double> x = toMole(wt);
        double mass = 0, vol = 0;
        for (var e : x.entrySet()) {
            mass += e.getValue() * D.atomicMass.get(e.getKey());
            vol += e.getValue() * D.volume(e.getKey());
        }
        return mass / vol;
    }

    static int colour(Map<String, Double> x) {
        double r = 0, g = 0, b = 0;
        for (var e : x.entrySet()) {
            int[] c = D.colour.get(e.getKey());
            r += e.getValue() * c[0];
            g += e.getValue() * c[1];
            b += e.getValue() * c[2];
        }
        return (int) r << 16 | (int) g << 8 | (int) b;
    }

    /**
     * The iron in a mix, as the metal that carries its carbon: {@code wt} is the iron phase's own make-up in weight
     * percent with all the piece's carbon, phosphorus and sulfur in it (carbon lives only in the iron, so half as much
     * iron sees twice the carbon), and {@code share} is how much of the piece that phase is, by mass. Null when the mix
     * forms no iron-rich phase at all. Plain iron with carbon gives back its own make-up and a share of 1.
     */
    public record IronPart(Map<String, Double> wt, double share, boolean alone) {}

    private static final Map<String, Optional<IronPart>> IRON = new java.util.concurrent.ConcurrentHashMap<>();

    public static IronPart ironPart(Map<String, Double> comp) {
        Map<String, Double> wtAll = normalise(comp);
        if (!wtAll.containsKey("FE")) return null;
        return IRON.computeIfAbsent(key(wtAll, null), k -> Optional.ofNullable(findIron(wtAll))).orElse(null);
    }

    private static IronPart findIron(Map<String, Double> wtAll) {
        Map<String, Double> wt = substitutional(wtAll);
        if (wt.isEmpty()) return null;
        Map<String, Double> x = toMole(wt);
        List<PhaseSolver.Phase> phases = solver(x.keySet()).solve(x, 800.0);
        double totalMass = 0, feMass = 0;
        PhaseSolver.Phase iron = null;
        for (var p : phases) {
            double mm = 0;
            for (var e : p.comp().entrySet()) mm += e.getValue() * D.atomicMass.get(e.getKey());
            totalMass += p.frac() * mm;
            if (p.comp().getOrDefault("FE", 0.0) > 0.5) {
                feMass += p.frac() * mm;
                if (iron == null) iron = p;
            }
        }
        if (iron == null || feMass <= 0) return null;
        double share = feMass / totalMass;
        Map<String, Double> c = new TreeMap<>();
        for (var e : iron.comp().entrySet()) if (e.getValue() > 1e-6) c.put(e.getKey(), e.getValue());
        Map<String, Double> pw = toWt(c);
        double inter = 0;
        Map<String, Double> seen = new TreeMap<>();
        for (String k : INTERSTITIAL) if (wtAll.containsKey(k)) {
            double v = Math.min(50, wtAll.get(k) / share); // what the iron sees of it
            seen.put(k, v);
            inter += v;
        }
        double room = (100 - inter) / 100;
        pw.replaceAll((k, v) -> v * room);
        pw.putAll(seen);
        return new IronPart(pw, share, phases.size() == 1);
    }

    /**
     * Solidus and liquidus in Celsius: where it starts to melt and where it is fully molten. With iron and carbon
     * together the steel model's range is used, since carbon lowers iron's melting range a lot.
     */
    public static double[] meltingRange(Map<String, Double> comp) {
        Map<String, Double> wtAll = normalise(comp);
        if (wtAll.isEmpty()) return new double[]{Double.NaN, Double.NaN};
        String key = key(wtAll, null);
        double[] cached = MELT.get(key);
        if (cached != null) return cached.clone();
        double[] r;
        Map<String, Double> wt = substitutional(wtAll);
        if (wt.isEmpty()) {
            r = new double[]{Double.NaN, Double.NaN};
        } else {
            Map<String, Double> x = toMole(wt);
            PhaseSolver s = solver(x.keySet());
            r = s.meltingRange(x);
            if (wt.containsKey("FE") && wtAll.getOrDefault("C", 0.0) > 0) {
                Map<String, Double> inter = new TreeMap<>();
                for (String k : INTERSTITIAL) if (wtAll.containsKey(k)) inter.put(k, wtAll.get(k));
                List<PhaseSolver.Phase> phases = s.solve(x, 800.0);
                double totalMass = 0, feMass = 0;
                PhaseSolver.Phase firstFe = null;
                for (var p : phases) {
                    double mm = 0;
                    for (var e : p.comp().entrySet()) mm += e.getValue() * D.atomicMass.get(e.getKey());
                    totalMass += p.frac() * mm;
                    if (p.comp().getOrDefault("FE", 0.0) > 0.5) {
                        feMass += p.frac() * mm;
                        if (firstFe == null) firstFe = p;
                    }
                }
                if (firstFe != null) {
                    Steel.Critical ct = Steel.critical(ironPhaseWt(firstFe, inter, totalMass, feMass, false));
                    // iron alone melts as iron with that carbon; beside another metal, whichever melts lower goes first
                    // and the piece is partly molten until the last of it has gone
                    r = phases.size() == 1 ? new double[]{Math.round(ct.TS()), Math.round(ct.TL())}
                            : new double[]{Math.round(Math.min(r[0], ct.TS())), Math.round(Math.min(r[1], Math.max(ct.TL(), r[0])))};
                }
            }
        }
        MELT.put(key, r);
        return r.clone();
    }
}
