package io.github.alexlacy.wrought.metal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
 * The Java port must agree with the Python prototype (tools/alloysim) on every mix in
 * src/test/resources/alloy_reference.json, which export_java.py writes from the prototype.
 */
class AlloyTest {
    record Ref(String name, Map<String, Double> wt, String quench, double temperC, JsonObject r) {}

    static List<Ref> refs() throws Exception {
        try (var in = AlloyTest.class.getResourceAsStream("/alloy_reference.json")) {
            List<Ref> out = new ArrayList<>();
            for (JsonElement e : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonArray()) {
                JsonObject o = e.getAsJsonObject();
                Map<String, Double> wt = new LinkedHashMap<>();
                o.getAsJsonObject("wt").entrySet().forEach(x -> wt.put(x.getKey(), x.getValue().getAsDouble()));
                String q = o.get("quench").isJsonNull() ? null : o.get("quench").getAsString();
                double t = o.get("temper_c").isJsonNull() ? Double.NaN : o.get("temper_c").getAsDouble();
                out.add(new Ref(wt.toString(), wt, q, t, o));
            }
            return out;
        }
    }

    @Test
    void propertiesMatchPrototype() throws Exception {
        StringBuilder bad = new StringBuilder();
        for (Ref ref : refs()) {
            long t0 = System.nanoTime();
            var p = Alloy.properties(ref.wt(), new Alloy.Treatment(ref.quench(), ref.temperC(), 0.15, 0));
            long ms = (System.nanoTime() - t0) / 1_000_000;
            double hv = ref.r().get("hv_annealed").getAsDouble(), hvw = ref.r().get("hv_worked").getAsDouble();
            double tough = ref.r().get("toughness").getAsDouble(), dens = ref.r().get("density").getAsDouble();
            String line = String.format("%s: HV %.0f/%.0f (py %.0f/%.0f) tough %.2f (py %.2f) dens %.2f (py %.2f) %d ms%n",
                    ref.name(), p.hvAnnealed(), p.hvWorked(), hv, hvw, p.toughness(), tough, p.density(), dens, ms);
            System.out.print(line);
            if (Math.abs(p.hvAnnealed() - hv) > Math.max(3, 0.04 * hv) || Math.abs(p.hvWorked() - hvw) > Math.max(3, 0.04 * hvw)
                    || Math.abs(p.toughness() - tough) > 0.03 || Math.abs(p.density() - dens) > 0.02) bad.append(line);
        }
        assertEquals("", bad.toString(), "differs from the prototype");
    }

    @Test
    void meltingMatchesPrototype() throws Exception {
        StringBuilder bad = new StringBuilder();
        for (Ref ref : refs()) {
            long t0 = System.nanoTime();
            double[] m = Alloy.meltingRange(ref.wt());
            long ms = (System.nanoTime() - t0) / 1_000_000;
            double s = ref.r().get("solidus_c").getAsDouble(), l = ref.r().get("liquidus_c").getAsDouble();
            String line = String.format("%s: melts %.0f..%.0f C (py %.0f..%.0f) %d ms%n", ref.name(), m[0], m[1], s, l, ms);
            System.out.print(line);
            if (Math.abs(m[0] - s) > 8 || Math.abs(m[1] - l) > 8) bad.append(line);
        }
        assertEquals("", bad.toString(), "differs from the prototype");
    }

    @Test
    void cachedAnswersAreFast() {
        Map<String, Double> tumbaga = Map.of("cu", 0.7, "au", 0.3);
        Alloy.properties(tumbaga);
        long t0 = System.nanoTime();
        for (int i = 0; i < 1000; i++) Alloy.properties(tumbaga);
        assertTrue((System.nanoTime() - t0) / 1e6 < 200);
    }
}
