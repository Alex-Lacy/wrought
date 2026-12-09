package io.github.alexlacy.wrought.hearth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The solver against fixtures.json (export_fixtures.py): total G to 1 J per mole of elements, the same phases (base
 * name and kind) above 0.1 g, each phase's mass to 1% or 0.1 g, and a passed stability test. Also times every case
 * after a warm-up pass (in game the JIT is warm) against the budget: at most 50 ms each, median under 20 ms.
 */
class EquilibriumTest {
    /**
     * Fixtures whose reference result is not the minimum of the reference model itself. There the solver must find a
     * G at or below the reference, and the phases are compared by kind (all metal, all slag...) instead of by name.
     * bog iron open: the reference splits the metal into fcc 80.10 g + bcc 12.13 g, but Fe's potential differs by
     * 13 J/mol between them; one fcc phase is 2.14 J lower under equilibrium.py's own G functions.
     */
    static final java.util.Set<String> REFERENCE_NOT_MINIMAL = java.util.Set.of("bog iron open");

    static JsonArray fixtures() throws Exception {
        try (var in = EquilibriumTest.class.getResourceAsStream("/hearth_fixtures.json")) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonArray();
        }
    }

    @Test
    void fixturesMatchTheReference() throws Exception {
        List<String> fails = new ArrayList<>();
        StringBuilder report = new StringBuilder();
        List<Double> allMs = new ArrayList<>();
        for (int warmup = 0; warmup < 3; warmup++)
            for (JsonElement je : fixtures()) {
                JsonObject c = je.getAsJsonObject();
                Map<String, Double> moles = new LinkedHashMap<>();
                c.getAsJsonObject("moles").entrySet().forEach(e -> moles.put(e.getKey(), e.getValue().getAsDouble()));
                try {
                    Equilibrium.solve(moles, c.get("T").getAsDouble(), c.get("co2_co").isJsonNull() ? null : c.get("co2_co").getAsDouble(),
                            c.get("mu_C").isJsonNull() ? null : c.get("mu_C").getAsDouble(), true, 2, null);
                } catch (RuntimeException ignored) {
                }
            }
        for (JsonElement je : fixtures()) {
            JsonObject c = je.getAsJsonObject();
            String name = c.get("name").getAsString();
            Map<String, Double> moles = new LinkedHashMap<>();
            c.getAsJsonObject("moles").entrySet().forEach(e -> moles.put(e.getKey(), e.getValue().getAsDouble()));
            double t = c.get("T").getAsDouble();
            Double co2co = c.get("co2_co").isJsonNull() ? null : c.get("co2_co").getAsDouble();
            Double muC = c.get("mu_C").isJsonNull() ? null : c.get("mu_C").getAsDouble();
            Equilibrium.Result r = null;
            double ms = 0;
            try {
                for (int rep = 0; rep < 5; rep++) {
                    long t0 = System.nanoTime();
                    r = Equilibrium.solve(moles, t, co2co, muC, true, 2, null);
                    double one = (System.nanoTime() - t0) / 1e6;
                    allMs.add(one);
                    ms = Math.max(ms, one);
                }
            } catch (RuntimeException e) {
                fails.add(name + ": threw " + e);
                continue;
            }
            double nel = 0;
            for (double v : moles.values()) nel += v;
            double dG = r.g - c.get("G").getAsDouble();
            StringBuilder got = new StringBuilder();
            for (var p : r.phases) got.append(String.format(" %s/%s %.2f g;", p.base(), p.kind(), p.massG()));
            report.append(String.format("%-22s %7.1f ms  dG %+.2f J  stable %s tpd %.5f |%s%n", name, ms, dG, r.stable, r.tpd, got));
            if (ms > 50) fails.add(String.format("%s: %.1f ms, over the 50 ms budget", name, ms));
            if (!r.stable) fails.add(name + ": not stable, tpd " + r.tpd);
            if (REFERENCE_NOT_MINIMAL.contains(name)) {
                if (dG > 1e-6) fails.add(String.format("%s: G %.2f J above a reference known not to be minimal", name, dG));
                Map<String, Double> wantKind = new LinkedHashMap<>(), gotKind = new LinkedHashMap<>();
                for (JsonElement pe : c.getAsJsonArray("phases")) {
                    JsonObject p = pe.getAsJsonObject();
                    wantKind.merge(p.get("kind").getAsString(), p.get("mass_g").getAsDouble(), Double::sum);
                }
                for (var q : r.phases) gotKind.merge(q.kind(), q.massG(), Double::sum);
                for (String k : wantKind.keySet()) {
                    double want = wantKind.get(k), mine = gotKind.getOrDefault(k, 0.0);
                    if (Math.abs(mine - want) > Math.max(0.01 * want, 0.1)) fails.add(String.format("%s: %s %.2f g, want %.2f", name, k, mine, want));
                }
                continue;
            }
            if (Math.abs(dG) > Math.max(1.0, 1.0 * nel)) fails.add(String.format("%s: G off by %.2f J", name, dG));
            for (JsonElement pe : c.getAsJsonArray("phases")) {
                JsonObject p = pe.getAsJsonObject();
                double m = p.get("mass_g").getAsDouble();
                if (m < 0.1) continue;
                String base = p.get("base").getAsString(), kind = p.get("kind").getAsString();
                double mine = 0;
                for (var q : r.phases) if (q.base().equals(base) && q.kind().equals(kind)) mine += q.massG();
                double want = 0;
                for (JsonElement pe2 : c.getAsJsonArray("phases")) {
                    JsonObject p2 = pe2.getAsJsonObject();
                    if (p2.get("base").getAsString().equals(base) && p2.get("kind").getAsString().equals(kind)) want += p2.get("mass_g").getAsDouble();
                }
                if (Math.abs(mine - want) > Math.max(0.01 * want, 0.1)) fails.add(String.format("%s: %s/%s %.2f g, want %.2f", name, base, kind, mine, want));
            }
            for (var q : r.phases) {
                if (q.massG() < 0.1) continue;
                boolean found = false;
                for (JsonElement pe : c.getAsJsonArray("phases")) {
                    JsonObject p = pe.getAsJsonObject();
                    found |= p.get("base").getAsString().equals(q.base()) && p.get("kind").getAsString().equals(q.kind());
                }
                if (!found) fails.add(String.format("%s: extra %s/%s %.2f g", name, q.base(), q.kind(), q.massG()));
            }
        }
        allMs.sort(null);
        double median = allMs.get(allMs.size() / 2);
        report.append(String.format("timing over %d warm solves: median %.1f ms, max %.1f ms%n", allMs.size(), median, allMs.get(allMs.size() - 1)));
        if (median >= 20) fails.add(String.format("median %.1f ms, over the 20 ms budget", median));
        System.out.println(report);
        assertTrue(fails.isEmpty(), String.join("\n", fails) + "\n" + report);
    }
}
