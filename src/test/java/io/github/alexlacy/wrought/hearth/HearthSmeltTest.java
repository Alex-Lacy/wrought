package io.github.alexlacy.wrought.hearth;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.alexlacy.wrought.chem.Bloomery;
import io.github.alexlacy.wrought.chem.BloomeryConfig;
import io.github.alexlacy.wrought.chem.RoastReaction;
import io.github.alexlacy.wrought.chem.RoastingTest;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Whole smelts against run_smelt.py (hearth_smelt_fixtures.json, made by tools/hearth/smelt_fixtures.py): bloom mass
 * and makeup to 2% (0.1 wt% at least, 0.15 with drips), bands of 25 g or more to 3%, bed left to 0.1 kg. Also times every
 * hearth step against the 0.5 s budget. HTRACE=1 prints each step, each drip and each piece that arrives.
 */
class HearthSmeltTest {
    static final BloomeryConfig.Smelt K = BloomeryConfig.Smelt.DEFAULT;
    static final double ORE_BULK = Thermo.CONSTANTS.getAsJsonObject("smelt").get("ORE_BULK").getAsDouble();
    static final double BED_BURN_SHARE = Thermo.CONSTANTS.getAsJsonObject("smelt").get("BED_BURN_SHARE").getAsDouble();

    static final class Layer {
        Bloomery.ShaftState st;
        double charKg, oStep;

        Layer(Bloomery.ShaftState st, double charKg) {
            this.st = st;
            this.charKg = charKg;
        }
    }

    /** Cases with a known divergence from the reference, with the factor their tolerances are widened by (none now). */
    static final Map<String, Double> KNOWN = Map.of();

    static boolean DEBUG = Boolean.parseBoolean(System.getenv().getOrDefault("SMELT_DEBUG", "false"));

    record Run(Hearth hearth, List<Double> stepMs, long solves, double solveMs) {}

    static double layerHeight(Layer l, double area) {
        double h = l.charKg * 1000 / Hearth.CHARCOAL_BULK;
        if (l.st != null) h += Bloomery.mass(l.st.mol) / ORE_BULK;
        return Math.max(h / area, 2.0);
    }

    /** run_smelt.run(), step for step. */
    static Run run(Map<String, Double> mol, int pieces, List<RoastReaction> rx) {
        return run(mol, pieces, rx, false);
    }

    /** drips: whatever melts in a shaft piece drips to the hearth each step (shaft.drip, as run_smelt does since 9 Dec). */
    static Run run(Map<String, Double> mol, int pieces, List<RoastReaction> rx, boolean drips) {
        double tC = 1260, burn = 8, dt = 0.25;
        int n = 6;
        double kg = Bloomery.mass(mol) / 1000;
        double c = Math.max(1, Math.round(kg));
        Hearth hearth = new Hearth(Hearth.Furnace.standard(), tC + 273.15);
        hearth.bedKg = 4.0;
        List<Layer> shaft = new ArrayList<>();
        for (int i = 0; i < n - 2; i++) shaft.add(new Layer(null, 4.0));
        for (int i = 0; i < 2; i++) shaft.add(new Layer(new Bloomery.ShaftState(mol, Double.NaN, K), c));
        int loaded = 2, arrived = 0;
        double t = 0;
        double gasMol = burn * dt * 1000 / 12.011 * 2.88;
        List<Double> stepMs = new ArrayList<>();
        long s0 = Equilibrium.SOLVES.get(), ns0 = Equilibrium.SOLVE_NS.get();
        while (arrived < pieces && t < 40) {
            List<Layer> zone = new ArrayList<>();
            for (int i = 0; i < 3; i++) if (shaft.get(i).st != null) zone.add(shaft.get(i));
            double ratio = 1.0;
            if (!zone.isEmpty()) {
                double s = 0;
                for (Layer l : zone) s += c / l.st.massInKg;
                ratio = s / zone.size();
            }
            double gas = Math.max(0.0, Math.min(1.0, (ratio - 0.3) / 0.7));
            List<GasFlow.Layer> pl = new ArrayList<>();
            for (int k = 0; k < shaft.size(); k++)
                pl.add(new GasFlow.Layer(tC - K.layerDropC() * k + 273.15, layerHeight(shaft.get(k), hearth.f.areaCm2()), shaft.get(k).oStep,
                        burn * dt * 1000 / 12.011));
            List<Double> prof = GasFlow.shaftProfile(pl, GasFlow.R_COMB);
            int withSt = 0;
            for (Layer l : shaft) if (l.st != null) withSt++;
            for (int k = 0; k < shaft.size(); k++) {
                Layer l = shaft.get(k);
                if (l.st == null) continue;
                double o0 = l.st.oRemoved;
                ShaftReduction.step(l.st, tC - K.layerDropC() * k, dt, prof.get(k), gas, gasMol / Math.max(1, withSt), rx, K);
                l.oStep = l.st.oRemoved - o0;
                if (drips) {
                    var e0 = ShaftReduction.elementsOf(l.st);
                    var dr = ShaftReduction.drip(l.st, tC - K.layerDropC() * k);
                    if (TRACE) System.out.printf(Locale.ROOT, "  L T %6.1f oRem %8.4f O %8.4f Fe %8.4f drip %7.1f%n", tC - K.layerDropC() * k, l.st.oRemoved,
                            e0.getOrDefault("O", 0.0), e0.getOrDefault("FE", 0.0), Hearth.massOf(dr));
                    if (!dr.isEmpty()) { if (TRACE) addTrace("drip", dr); hearth.add(dr, null); }
                }
            }
            double b = burn * dt;
            for (Layer l : zone) l.st.charcoalKg += b / zone.size();
            while (b > 1e-9) {
                Layer bottom = shaft.get(0);
                if (bottom.charKg > 0) {
                    double x = Math.min(b, bottom.charKg);
                    bottom.charKg -= x;
                    b -= x;
                }
                if (bottom.charKg <= 1e-9) {
                    if (bottom.st != null) {
                        var mn = ShaftReduction.metalNow(bottom.st, tC);
                        if (DEBUG) System.out.println("arrives: " + mn.elements() + " metal " + mn.metal() + " fumed " + bottom.st.fumed + " oRemoved " + bottom.st.oRemoved);
                        if (TRACE) addTrace(mn.metal().isEmpty() ? "drip" : "piece", mn.elements());
                        hearth.add(mn.elements(), mn.metal().isEmpty() ? null : mn.metal());
                        arrived++;
                    }
                    shaft.remove(0);
                    shaft.add(new Layer(null, 0.0));
                }
            }
            for (int j = 0; j < n; j++)
                if (shaft.get(j).st == null && shaft.get(j).charKg == 0 && loaded < pieces) {
                    shaft.set(j, new Layer(new Bloomery.ShaftState(mol, Double.NaN, K), c));
                    loaded++;
                }
            hearth.useBed(BED_BURN_SHARE * burn * dt * 1000 / 12.011);
            long h0 = System.nanoTime();
            Hearth.trace = DEBUG && arrived == 1 && !hearth.pool.isEmpty() && hearth.fume.isEmpty() && hearth.pool.containsKey("S");
            if (TRACE) System.out.println("STEP " + (traceN + 1));
            hearth.step(dt, tC + 273.15, null, gasMol);
            Hearth.trace = false;
            stepMs.add((System.nanoTime() - h0) / 1e6);
            t += dt;
            if (TRACE) trace(hearth);
            if (DEBUG) System.out.printf(Locale.ROOT, "pool %s fume %s sponge %s stale %s%n", hearth.pool, hearth.fume, hearth.sponge, hearth.stale);
        }
        for (int i = 0; i < 2; i++) {
            hearth.useBed(BED_BURN_SHARE * burn * dt * 1000 / 12.011);
            long h0 = System.nanoTime();
            hearth.step(dt, tC + 273.15, null, gasMol);
            stepMs.add((System.nanoTime() - h0) / 1e6);
            if (TRACE) trace(hearth);
        }
        return new Run(hearth, stepMs, Equilibrium.SOLVES.get() - s0, (Equilibrium.SOLVE_NS.get() - ns0) / 1e6);
    }

    static final boolean TRACE = System.getenv("HTRACE") != null;
    static int traceN;
    static void addTrace(String what, Map<String, Double> e) {
        System.out.printf(Locale.ROOT, "  ADD %s %8.1f g Fe %7.1f O %6.1f%n", what, Hearth.massOf(e), e.getOrDefault("FE", 0.0) * 55.845, e.getOrDefault("O", 0.0) * 15.999);
    }

    static void trace(Hearth h) {
        double g = Hearth.massOf(h.sponge), c = h.sponge.getOrDefault("C", 0.0) * 12.011;
        System.out.printf(Locale.ROOT, "T%3d sp %8.1f C%% %5.2f phi %.3f pore %7.1f bed %.3f sat %.3f pool %8.1f%n", ++traceN, g,
                100 * c / Math.max(g, 1e-9), h.spongePhi, Hearth.massOf(h.pore), h.bedKg, h.lastPore.getOrDefault("sat", 0.0), Hearth.massOf(h.pool));
    }

    static Map<String, Double> map(JsonObject o) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (var e : o.entrySet()) m.put(e.getKey(), e.getValue().getAsDouble());
        return m;
    }

    static boolean close(double got, double want, double rel, double abs) {
        return Math.abs(got - want) <= Math.max(rel * Math.abs(want), abs);
    }

    @Test
    void smeltsMatchTheReference() throws Exception {
        JsonObject fx;
        try (var in = HearthSmeltTest.class.getResourceAsStream("/hearth_smelt_fixtures.json")) {
            fx = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        List<RoastReaction> rx = RoastingTest.reactions();
        List<String> fails = new ArrayList<>();
        StringBuilder report = new StringBuilder();
        for (JsonElement ce : fx.getAsJsonArray("cases")) {
            JsonObject c = ce.getAsJsonObject();
            String name = c.get("ore").getAsString() + (c.get("roast").getAsBoolean() ? " roasted" : " raw");
            long w0 = System.nanoTime();
            // fixtures made since the reference gained shaft drips say so
            boolean drips = fx.has("drips") && fx.get("drips").getAsBoolean();
            Run run = run(map(c.getAsJsonObject("piece")), c.get("pieces").getAsInt(), rx, drips);
            double wall = (System.nanoTime() - w0) / 1e9;
            Hearth h = run.hearth();
            List<Double> ms = new ArrayList<>(run.stepMs());
            ms.sort(null);
            report.append(String.format(Locale.ROOT, "%s: %.1f s (Python %.0f s), %d solves at %.1f ms mean, hearth step median %.0f ms, max %.0f ms%n%s%n  bed left %.2f kg%n",
                    name, wall, c.get("seconds").getAsDouble(), run.solves(), run.solveMs() / run.solves(), ms.get(ms.size() / 2), ms.get(ms.size() - 1),
                    h.report(), h.bedKg));
            if (ms.get(ms.size() - 1) > 500) fails.add(String.format(Locale.ROOT, "%s: a hearth step took %.0f ms, over 0.5 s", name, ms.get(ms.size() - 1)));
            double tol = KNOWN.getOrDefault(name, 1.0);
            // bloom: mass and makeup (wt%)
            Map<String, Double> wantSponge = map(c.getAsJsonObject("sponge"));
            double wm = Hearth.massOf(wantSponge), gm = Hearth.massOf(h.sponge);
            if (!close(gm, wm, 0.02 * tol, 0.1)) fails.add(String.format(Locale.ROOT, "%s: bloom %.1f g, want %.1f", name, gm, wm));
            for (var e : wantSponge.entrySet()) {
                double ww = 100 * e.getValue() * Hearth.am(e.getKey()) / Math.max(wm, 1e-9);
                double gw = 100 * h.sponge.getOrDefault(e.getKey(), 0.0) * Hearth.am(e.getKey()) / Math.max(gm, 1e-9);
                // with drips, a layer near the slag's solidus turns solver-tolerance differences (the same solve agrees
                // to a few hundredths of a mole in the liquid) into drips several percent apart: makeup to 0.15 wt%
                if (ww > 0.1 && !close(gw, ww, 0.02 * tol, drips ? 0.15 : 0.1)) fails.add(String.format(Locale.ROOT, "%s: bloom %s %.2f wt%%, want %.2f", name, e.getKey(), gw, ww));
            }
            // bands of 25 g or more, bottom first (both minimisers leave a few grams of crystals or droplets near a phase
            // boundary as bands of their own: graphite specks, P-rich iron, a drop of cast iron under a matte)
            double minBand = 25;
            List<JsonObject> wantBands = new ArrayList<>();
            for (JsonElement be : c.getAsJsonArray("bands")) if (be.getAsJsonObject().get("mass").getAsDouble() >= minBand) wantBands.add(be.getAsJsonObject());
            List<Hearth.Band> gotBands = new ArrayList<>();
            for (var b : h.bands) if (b.mass >= minBand) gotBands.add(b);
            if (wantBands.size() != gotBands.size()) fails.add(name + ": " + gotBands.size() + " bands, want " + wantBands.size());
            for (int i = 0; i < Math.min(wantBands.size(), gotBands.size()); i++) {
                JsonObject wb = wantBands.get(i);
                var gb = gotBands.get(i);
                // a frozen band with a trace of liquid (under 1%) in it is the reference's "solid" band: which side of a
                // gram of melt the two minimisers land on is noise
                boolean traceMelt = wb.get("kind").getAsString().equals("solid") && gb.frozen && gb.liquidShare < 0.01;
                if (!wb.get("kind").getAsString().equals(gb.kind) && !traceMelt) fails.add(name + ": band " + i + " is " + gb.kind + ", want " + wb.get("kind").getAsString());
                if (!close(gb.mass, wb.get("mass").getAsDouble(), 0.03 * tol, 0.1))
                    fails.add(String.format(Locale.ROOT, "%s: band %d (%s) %.1f g, want %.1f", name, i, gb.kind, gb.mass, wb.get("mass").getAsDouble()));
            }
            if (!close(h.bedKg, c.get("bed_kg").getAsDouble(), 0, 0.1)) fails.add(String.format(Locale.ROOT, "%s: bed %.2f kg, want %.2f", name, h.bedKg, c.get("bed_kg").getAsDouble()));
        }
        System.out.println(report);
        assertTrue(fails.isEmpty(), String.join("\n", fails) + "\n" + report);
    }
}
