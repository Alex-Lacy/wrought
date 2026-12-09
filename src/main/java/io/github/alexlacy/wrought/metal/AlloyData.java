package io.github.alexlacy.wrought.metal;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The simulator's data, exported from the Python prototype by tools/alloysim/export_java.py into
 * {@code wrought/alloy_model.json}: element data, pure-element energies, every pair's interaction parameters and the
 * property model's constants. Minecraft-free. Element symbols are upper case, as in the prototype.
 */
public final class AlloyData {
    public static final AlloyData INSTANCE = load();

    public final double R;
    public final List<String> solverElements = new ArrayList<>();
    public final List<String> solutionPhases = new ArrayList<>();
    public final Map<String, Integer> phaseCopies = new HashMap<>();
    final double[] unaryT;
    /** unary[element][phase] = either a table over unaryT or a linear A + B*T. */
    private final Map<String, Map<String, double[]>> unaryTable = new HashMap<>();
    private final Map<String, Map<String, double[]>> unaryLinear = new HashMap<>();
    public final Map<String, String> refPhase = new HashMap<>();
    public final Map<String, String> purePhase = new LinkedHashMap<>();
    public final Map<String, Compound> compounds = new LinkedHashMap<>();
    /** pairs["AG-CU"]["LIQUID"] = [[A0,B0],[A1,B1],...], keys alphabetical, L1 multiplies (x_first - x_second). */
    private final Map<String, Map<String, double[][]>> pairs = new HashMap<>();
    public final Map<String, Double> atomicMass = new HashMap<>();
    /** molar volume (cm3/mol), bulk modulus, shear modulus (GPa). */
    public final Map<String, double[]> elastic = new HashMap<>();
    public final Map<String, Double> annealedHv = new HashMap<>();
    public final Map<String, Double> compoundHv = new HashMap<>();
    public final Map<String, int[]> colour = new HashMap<>();
    public final Map<String, Double> soluteVolume = new HashMap<>();
    public final Map<String, Double> quenchH = new HashMap<>();
    public final double kSs, betaMod, inclusionBase;

    public record Compound(String name, Map<String, Double> atoms, double a, double b) {}

    private AlloyData(JsonObject j) {
        R = j.get("R").getAsDouble();
        j.getAsJsonArray("solver_elements").forEach(e -> solverElements.add(e.getAsString()));
        j.getAsJsonArray("solution_phases").forEach(e -> solutionPhases.add(e.getAsString()));
        j.getAsJsonObject("phase_copies").entrySet().forEach(e -> phaseCopies.put(e.getKey(), e.getValue().getAsInt()));
        unaryT = doubles(j.getAsJsonArray("unary_T"));
        for (var el : j.getAsJsonObject("unary").entrySet()) {
            for (var ph : el.getValue().getAsJsonObject().entrySet()) {
                JsonObject o = ph.getValue().getAsJsonObject();
                if (o.has("table")) unaryTable.computeIfAbsent(el.getKey(), k -> new HashMap<>()).put(ph.getKey(), doubles(o.getAsJsonArray("table")));
                else unaryLinear.computeIfAbsent(el.getKey(), k -> new HashMap<>()).put(ph.getKey(), doubles(o.getAsJsonArray("linear")));
            }
        }
        strings(j.getAsJsonObject("ref_phase"), refPhase);
        strings(j.getAsJsonObject("pure_phase"), purePhase);
        for (var c : j.getAsJsonObject("compounds").entrySet()) {
            JsonObject o = c.getValue().getAsJsonObject();
            Map<String, Double> atoms = new LinkedHashMap<>();
            numbers(o.getAsJsonObject("atoms"), atoms);
            compounds.put(c.getKey(), new Compound(c.getKey(), atoms, o.get("A").getAsDouble(), o.get("B").getAsDouble()));
        }
        for (var p : j.getAsJsonObject("pairs").entrySet()) {
            Map<String, double[][]> byPhase = new HashMap<>();
            for (var ph : p.getValue().getAsJsonObject().entrySet()) {
                JsonArray arr = ph.getValue().getAsJsonArray();
                double[][] ls = new double[arr.size()][];
                for (int k = 0; k < ls.length; k++) ls[k] = doubles(arr.get(k).getAsJsonArray());
                byPhase.put(ph.getKey(), ls);
            }
            pairs.put(p.getKey(), byPhase);
        }
        numbers(j.getAsJsonObject("atomic_mass"), atomicMass);
        for (var e : j.getAsJsonObject("elastic").entrySet()) elastic.put(e.getKey(), doubles(e.getValue().getAsJsonArray()));
        numbers(j.getAsJsonObject("annealed_hv"), annealedHv);
        numbers(j.getAsJsonObject("compound_hv"), compoundHv);
        for (var e : j.getAsJsonObject("colour").entrySet()) {
            double[] d = doubles(e.getValue().getAsJsonArray());
            colour.put(e.getKey(), new int[]{(int) d[0], (int) d[1], (int) d[2]});
        }
        numbers(j.getAsJsonObject("solute_volume"), soluteVolume);
        numbers(j.getAsJsonObject("quench_h"), quenchH);
        addCarbon();
        kSs = j.get("k_ss").getAsDouble();
        betaMod = j.get("beta_mod").getAsDouble();
        inclusionBase = j.get("inclusion_base").getAsDouble();
    }

    /**
     * Carbon, added here rather than in the exported file. Liquid: Fe–C from Gustafson's assessment (1985), with
     * liquid carbon 117,369 − 24.63·T J/mol above graphite; Cu–C, Ag–C and Au–C sized to carbon's tiny solubility in
     * those melts (about 0.0003 wt % in copper near 1,200 °C). In fcc and bcc, carbon sits on an interstitial
     * sublattice ({@link #interstitial}), and graphite is a pure phase so carbon can't pass saturation.
     */
    private void addCarbon() {
        solverElements.add("C");
        unaryLinear.put("C", new HashMap<>(Map.of("LIQUID", new double[] {117369, -24.63}, "GRAPHITE", new double[] {0, 0})));
        refPhase.put("C", "GRAPHITE");
        purePhase.put("C", "GRAPHITE");
        atomicMass.putIfAbsent("C", 12.011);
        pairs.put("C-FE", new HashMap<>(Map.of("LIQUID", new double[][] {{-124320, 28.5}, {19300, 0}, {49260, -19}})));
        for (String m : List.of("CU", "AG", "AU")) {
            String key = m.compareTo("C") < 0 ? m + "-C" : "C-" + m;
            pairs.put(key, new HashMap<>(Map.of("LIQUID", new double[][] {{CARBON_INSOLUBLE_LIQUID, 0}})));
        }
    }

    /** Liquid Cu–C, Ag–C, Au–C interaction (J/mol): with liquid carbon's energy, about 1e-5 mole fraction at graphite saturation near 1,200 °C. */
    static final double CARBON_INSOLUBLE_LIQUID = 65000;

    /**
     * Carbon in a solid solution phase: interstitial sites per metal atom, and per metal the energy of filling them
     * with carbon ({@code a + b·T} J per formula unit, relative to the empty metal and graphite) and the C–vacancy
     * interaction. Fe from Gustafson (1985): fcc (Fe)1(C,Va)1, 77,207 − 15.877·T, L = −34,671; bcc (Fe)1(C,Va)3,
     * 322,050 + 75.667·T, L = −190·T. Ni, Mn, Cr, V and Ti take iron's values (they dissolve carbon too); Cu, Ag, Au,
     * Si and As practically none. Null when the phase takes no carbon (hcp).
     */
    public Interstitial interstitial(String phase) {
        return switch (phase) {
            case "FCC_A1" -> new Interstitial(1, 77207, -15.877, -34671, 0);
            case "BCC_A2" -> new Interstitial(3, 322050, 75.667, 0, -190);
            default -> null;
        };
    }

    public record Interstitial(double sites, double a, double b, double lA, double lB) {
        static final double NONE = 300000;

        /** Energy of filling a metal's interstitial sites with carbon at T, J per formula unit. */
        public double fill(String metal, double t) {
            return dissolves(metal) ? a + b * t : NONE;
        }

        public double interaction(String metal, double t) {
            return dissolves(metal) ? lA + lB * t : 0;
        }

        static boolean dissolves(String metal) {
            return switch (metal) {
                case "FE", "NI", "MN", "CR", "V", "TI" -> true;
                default -> false;
            };
        }
    }

    /** Gibbs energy of the pure element in a phase at T (J/mol), or NaN when there is no data for it. */
    public double unary(String el, String phase, double T) {
        var lin = unaryLinear.get(el);
        if (lin != null) {
            double[] ab = lin.get(phase);
            return ab == null ? Double.NaN : ab[0] + ab[1] * T;
        }
        var tab = unaryTable.get(el);
        double[] row = tab == null ? null : tab.get(phase);
        if (row == null) return Double.NaN;
        return interp(T, unaryT, row);
    }

    /** Pair parameters for elements a, b in a phase, as (A, B) per Redlich-Kister order, for the alphabetical key. */
    public double[][] pair(String a, String b, String phase) {
        String key = a.compareTo(b) < 0 ? a + "-" + b : b + "-" + a;
        var byPhase = pairs.get(key);
        return byPhase == null ? new double[0][] : byPhase.getOrDefault(phase, new double[0][]);
    }

    /** Molar volume an element takes in a metal (cm3/mol). */
    public double volume(String el) {
        Double v = soluteVolume.get(el);
        return v != null ? v : elastic.get(el)[0];
    }

    static double interp(double x, double[] xs, double[] ys) {
        if (x <= xs[0]) return ys[0];
        int n = xs.length;
        if (x >= xs[n - 1]) return ys[n - 1];
        int lo = 0, hi = n - 1;
        while (hi - lo > 1) {
            int m = (lo + hi) >>> 1;
            if (xs[m] <= x) lo = m;
            else hi = m;
        }
        double t = (x - xs[lo]) / (xs[hi] - xs[lo]);
        return ys[lo] + t * (ys[hi] - ys[lo]);
    }

    private static double[] doubles(JsonArray a) {
        double[] d = new double[a.size()];
        for (int i = 0; i < d.length; i++) d[i] = a.get(i).getAsDouble();
        return d;
    }

    private static void strings(JsonObject o, Map<String, String> out) {
        for (var e : o.entrySet()) out.put(e.getKey(), e.getValue().getAsString());
    }

    private static void numbers(JsonObject o, Map<String, Double> out) {
        for (Map.Entry<String, JsonElement> e : o.entrySet()) out.put(e.getKey(), e.getValue().getAsDouble());
    }

    private static AlloyData load() {
        try (InputStream in = AlloyData.class.getResourceAsStream("/wrought/alloy_model.json")) {
            if (in == null) throw new IllegalStateException("wrought/alloy_model.json is missing");
            return new AlloyData(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
