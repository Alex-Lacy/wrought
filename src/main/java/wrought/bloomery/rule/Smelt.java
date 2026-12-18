package wrought.bloomery.rule;

import static wrought.bloomery.rule.OrePiece.grams;

import wrought.hearth.Equilibrium;
import wrought.hearth.Props;
import wrought.hearth.Thermo;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One smelt, worked out from what was charged: the chemistry of spec section 9. A pure function of its arguments, so
 * it runs off the server thread on a snapshot. Nothing here names an ore: a piece is a bag of minerals with a
 * porosity, and the general solver ({@link Equilibrium}) answers. The reference is {@code bloomery_rule.py} (smelt).
 * <p>
 * Three things here are iron's own, and are where the crucible work of Milestone 3 has to generalise: the carbon
 * step (carbon taken up by iron, and the closed iron-carbon solve that says what stays solid); the iron oxide
 * figures ({@code feoPct} of the melt and {@code feoBulk} of the block, and iron oxide as the measure of a slag);
 * and the reading of solid metal as the bloom and liquid metal as cast iron that runs, with yield and the share that
 * ran counted in iron. The fire, the reduction and the open solve name no metal.
 * <ol>
 * <li>Fire: charcoal per piece sets the CO2/CO the solve is open to. Scrap counts in it by weight.</li>
 * <li>Reduction: each piece reacts only as far as the gas got into it.</li>
 * <li>Solve: the reacted share of the whole charge, open to that gas, gives metal, melt, grit, matte and fume.</li>
 * <li>Carbon: the metal takes up carbon from the fire and the melt, and a closed solve says what stays solid.</li>
 * <li>Slag: the melt with the unreacted ore in it, and how runny it is.</li>
 * </ol>
 */
public final class Smelt {
    private Smelt() {}

    private static final Map<String, String> OXIDE = Map.of("FE", "FEO", "SI", "SIO2", "AL", "ALO1.5", "MN", "MNO", "CA", "CAO", "MG", "MGO",
            "P", "PO2.5", "TI", "TIO2");
    private static final Map<String, String> SLAG_NAME = Map.of("FEO", "iron_oxide", "FEO1.5", "iron_oxide", "SIO2", "silica", "ALO1.5", "alumina",
            "MNO", "manganese_oxide", "CAO", "lime", "MGO", "magnesia", "PO2.5", "phosphate", "TIO2", "titania");
    private static final Map<String, Double> OXIDE_G = Map.of("FEO", 71.85, "FEO1.5", 79.85, "SIO2", 60.08, "ALO1.5", 50.98, "MNO", 70.94,
            "CAO", 56.08, "MGO", 40.30, "PO2.5", 70.97, "TIO2", 79.87);
    private static final double OTHER_OXIDE_G = 80.0;

    /**
     * What is smelted, in a fixed order. Immutable.
     *
     * @param scrap element moles of metal charged with the ore, or empty
     */
    public record Charge(List<OrePiece> pieces, int charcoal, Map<String, Double> scrap) {
        public Charge {
            List<OrePiece> sorted = new ArrayList<>(pieces);
            sorted.sort(Comparator.comparing(OrePiece::ore).thenComparingInt(OrePiece::roasts));
            pieces = List.copyOf(sorted);
            scrap = Collections.unmodifiableMap(new java.util.TreeMap<>(scrap));
        }

        /**
         * Charcoal per piece: the one ratio that drives the flame, the drips, the reduction, the carbon step and the
         * log. Scrap counts in it by weight, {@link Numbers#scrapPieceG} grams of scrap metal as one ore piece, so
         * a rich fire over a little ore cannot turn any amount of scrap into steel for no more charcoal.
         */
        public double charcoalPerOre(Numbers k) {
            return charcoal / Math.max(pieces.size() + (scrap.isEmpty() ? 0.0 : grams(scrap) / k.scrapPieceG), 1.0);
        }
    }

    /**
     * The chemistry of one smelt. Maps are element moles (upper-case symbols) unless said otherwise.
     *
     * @param shares    the share of each piece that reduced, in the charge's order
     * @param weights   each piece's iron (moles), to weigh the shares
     * @param charged   everything charged, scrap included
     * @param tries     how many steps of the ladder the open solve took
     * @param failed    every step failed: the charge sintered
     * @param bloom     the solid metal
     * @param cast      the liquid metal, which runs and is lost
     * @param solids    the grit: oxides that would not melt
     * @param slagEl    the slag's elements without oxygen: the melt, the unreacted ore and what the data cannot place
     * @param slagG     grams of melt with the unreacted ore in it
     * @param feoPct    iron oxide, in percent, of the melt the metal formed beside (melt and grit, no unreacted ore).
     *                  It drives the carbon step and nothing else.
     * @param feoBulk   iron oxide, in percent and unrounded, of the whole slag block as the log lists it: what makes a slag pale
     * @param visc      the slag's viscosity in Pa s, infinite when there is no liquid slag
     * @param carbonIn  weight percent carbon the metal took up
     * @param yield     the share of the charged iron in the bloom
     * @param castShare the share of the charged iron that ran
     * @param slagPct   what the slag block is made of: its largest oxides in percent, largest first
     */
    public record Chem(double c, double co2co, double[] shares, double[] weights, Map<String, Double> charged, int tries, boolean failed,
                       boolean whiteFume, Map<String, Double> bloom, Map<String, Double> cast, Map<String, Double> matte,
                       Map<String, Double> fume, Map<String, Double> solids, Map<String, Double> slagEl, double slagG, double feoPct, double feoBulk, double visc, double carbonIn,
                       double yield, double castShare, Map<String, Integer> slagPct) {}

    public static Chem solve(Charge charge, Numbers k) {
        return solve(charge, k, null);
    }

    /** @param ladder another ladder for the open solve, whose first step's starting points the carbon solve then uses too; null for the numbers' own */
    public static Chem solve(Charge charge, Numbers k, List<double[]> ladder) {
        double c = charge.charcoalPerOre(k), q = k.fireRatio(c), t = k.hearthC + 273.15;
        int n = charge.pieces().size();
        Map<String, Double> reacted = new LinkedHashMap<>(), unreacted = new LinkedHashMap<>(), charged = new LinkedHashMap<>();
        double[] shares = new double[n], weights = new double[n];
        boolean whiteFume = false;
        for (int i = 0; i < n; i++) {
            OrePiece p = charge.pieces().get(i);
            Map<String, Double> e = p.elements();
            add(charged, e, 1);
            double x = p.reactedShare(c, k);
            shares[i] = x;
            weights[i] = e.getOrDefault("FE", 0.0);
            add(reacted, e, x);
            add(unreacted, e, 1 - x);
            whiteFume |= p.sulfurous(k);
        }
        add(reacted, charge.scrap(), 1);
        add(charged, charge.scrap(), 1);

        Map<String, Double> in = new LinkedHashMap<>();
        reacted.forEach((e, v) -> {
            if (!e.equals("O") && v > 1e-12) in.put(e, v);
        });
        List<double[]> steps = ladder != null ? ladder : k.ladder;
        Equilibrium.Result r = null;
        int tries = 0;
        if (!in.isEmpty()) {
            for (double[] step : steps) {
                tries++;
                try {
                    r = scaled(in, t, q * step[1], true, (int) step[0], k);
                    break;
                } catch (RuntimeException e) {
                    // this step of the ladder found no answer: the next one starts from more points or a nudged gas
                }
            }
        }
        if (r == null) {
            // A failed solve: the charge comes back unreacted as a sintered mass. Nothing is destroyed or invented.
            Map<String, Double> slagEl = new LinkedHashMap<>(charged);
            slagEl.remove("O");
            return new Chem(c, q, shares, weights, frozen(charged), tries, true, whiteFume, Map.of(), Map.of(), Map.of(), Map.of(), Map.of(),
                    frozen(slagEl), grams(charged), 0.0, 100.0, Double.POSITIVE_INFINITY, 0.0, 0.0, 0.0, Map.of());
        }

        Map<String, Double> metal = new LinkedHashMap<>(), slagSp = new LinkedHashMap<>(), solids = new LinkedHashMap<>();
        Map<String, Double> matte = new LinkedHashMap<>(), fume = new LinkedHashMap<>(), slagEl = new LinkedHashMap<>();
        for (Equilibrium.PhaseOut p : r.phases) {
            switch (p.kind()) {
                case "metal", "metal liquid" -> add(metal, p.elements(), 1);
                case "oxide liquid" -> {
                    add(slagSp, p.species(), 1);
                    add(slagEl, p.elements(), 1);
                }
                case "sulfide liquid" -> add(matte, p.elements(), 1);
                case "gas" -> p.elements().forEach((e, v) -> {
                    if (!e.equals("O") && !e.equals("C")) fume.merge(e, v, Double::sum);
                });
                default -> add(solids, p.elements(), 1);
            }
        }
        // The melt: the liquid slag the metal formed beside. Its iron oxide is what burns carbon back out of the metal
        // and what makes a slag pale. Ore that never reacted is not in it, and no melt at all counts as no iron oxide.
        // Grit that would not melt counts with it, so a melt that has all but vanished reads as what it is.
        double solidG = grams(solids);
        double meltG = oxideGrams(slagSp) + solidG;
        double feoPct = meltG > 1e-9 ? 100 * (slagSp.getOrDefault("FEO", 0.0) + slagSp.getOrDefault("FEO1.5", 0.0)) * OXIDE_G.get("FEO") / meltG : 0.0;
        slagEl.remove("O");
        add(slagEl, r.unmodelled, 1);                          // elements the data cannot place yet ride out with the slag
        unreacted.forEach((e, v) -> {
            if (e.equals("O") || !(v > 1e-12)) return;
            if (OXIDE.containsKey(e)) slagSp.merge(OXIDE.get(e), v, Double::sum);
            slagEl.merge(e, v, Double::sum);
        });
        double slagG = oxideGrams(slagSp);

        // What the slag block is made of, for the log: melt, grit and unreduced ore together, as oxides.
        Map<String, Double> bulk = new LinkedHashMap<>();
        slagSp.forEach((sp, m) -> bulk.merge(SLAG_NAME.getOrDefault(sp, "other"), m * OXIDE_G.getOrDefault(sp, OTHER_OXIDE_G), Double::sum));
        solids.forEach((e, m) -> {
            if (OXIDE.containsKey(e)) bulk.merge(SLAG_NAME.get(OXIDE.get(e)), m * OXIDE_G.get(OXIDE.get(e)), Double::sum);
        });
        double total = 0;
        for (double v : bulk.values()) total += v;
        double feoBulk = total > 1e-9 ? 100 * bulk.getOrDefault("iron_oxide", 0.0) / total : 0.0;
        List<Map.Entry<String, Double>> largest = new ArrayList<>(bulk.entrySet());
        largest.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        Map<String, Integer> slagPct = new LinkedHashMap<>();
        for (var e : largest.subList(0, Math.min(4, largest.size())))
            if (total > 1e-9 && 100 * e.getValue() / total >= 1 && !e.getKey().equals("other")) slagPct.put(e.getKey(), (int) Math.rint(100 * e.getValue() / total));

        double visc = Double.POSITIVE_INFINITY;
        if (slagG > 1e-9) {
            visc = Props.viscosity(new Equilibrium.PhaseOut("slag", "oxide liquid", "oxide liquid", slagSp, Map.of(), slagG), t);
            double grit = solidG / (slagG + solidG);       // unmelted grit stiffens the slag (Einstein-Roscoe)
            visc *= Math.pow(1 - Math.min(grit, k.gritCap) / 0.6, -2.5);
        }

        Map<String, Double> solid = new LinkedHashMap<>(), liquid = new LinkedHashMap<>();
        double carbon = 0, metalG = grams(metal);
        if (metalG > 1e-6) {
            carbon = k.carbonUptake(c, feoPct);
            Map<String, Double> m2 = new LinkedHashMap<>(metal);
            m2.put("C", metalG * carbon / (100 - carbon) / Thermo.am("C"));
            try {
                Equilibrium.Result r2 = scaled(m2, t, null, false, ladder != null ? (int) ladder.get(0)[0] : k.carbonStarts, k);
                for (Equilibrium.PhaseOut p : r2.phases) add(p.kind().equals("metal liquid") ? liquid : solid, p.elements(), 1);
            } catch (RuntimeException e) {
                solid.putAll(m2);                              // the carbon solve failed: the metal stays a bloom as charged
            }
            if (solid.getOrDefault("FE", 0.0) * Thermo.am("FE") < 0.5 * grams(solid)) {
                add(liquid, solid, 1);                         // what is left solid is only graphite: it goes with the cast iron
                solid.clear();
            }
        }
        double feIn = charged.getOrDefault("FE", 0.0);
        return new Chem(c, q, shares, weights, frozen(charged), tries, false, whiteFume, frozen(solid), frozen(liquid), frozen(matte), frozen(fume),
                frozen(solids), frozen(slagEl), slagG, feoPct, feoBulk, visc, carbon, feIn != 0 ? solid.getOrDefault("FE", 0.0) / feIn : 0.0,
                feIn != 0 ? liquid.getOrDefault("FE", 0.0) / feIn : 0.0, Collections.unmodifiableMap(slagPct));
    }

    /**
     * One solve, scaled to {@link Numbers#solveMol} moles first: the solver's tolerances are absolute, and small
     * charges did not converge without it. The phases come back at the charge's own size.
     */
    private static Equilibrium.Result scaled(Map<String, Double> moles, double t, Double co2co, boolean gas, int starts, Numbers k) {
        double sum = 0;
        for (double v : moles.values()) sum += v;
        double f = k.solveMol / sum;
        Map<String, Double> in = new LinkedHashMap<>();
        moles.forEach((e, v) -> in.put(e, v * f));
        Equilibrium.Result r = Equilibrium.solve(in, t, co2co, null, gas, starts, null);
        List<Equilibrium.PhaseOut> phases = new ArrayList<>();
        for (Equilibrium.PhaseOut p : r.phases) phases.add(new Equilibrium.PhaseOut(p.name(), p.base(), p.kind(), over(p.species(), f), over(p.elements(), f), p.massG() / f));
        r.phases = phases;
        r.unmodelled = over(r.unmodelled, f);
        return r;
    }

    private static Map<String, Double> over(Map<String, Double> m, double f) {
        Map<String, Double> out = new LinkedHashMap<>();
        m.forEach((e, v) -> out.put(e, v / f));
        return out;
    }

    private static void add(Map<String, Double> a, Map<String, Double> b, double times) {
        b.forEach((e, v) -> a.merge(e, times * v, Double::sum));
    }

    private static double oxideGrams(Map<String, Double> species) {
        double g = 0;
        for (var e : species.entrySet()) g += e.getValue() * OXIDE_G.getOrDefault(e.getKey(), OTHER_OXIDE_G);
        return g;
    }

    private static Map<String, Double> frozen(Map<String, Double> m) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(m));
    }
}
