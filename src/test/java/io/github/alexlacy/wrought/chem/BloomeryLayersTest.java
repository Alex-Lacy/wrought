package io.github.alexlacy.wrought.chem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The layer-by-layer shaft: {@code shaft_step()} and {@code hearth()} of bloomery.py, and its layered run. */
class BloomeryLayersTest {
    static final BloomeryConfig.Smelt K = BloomeryConfig.Smelt.DEFAULT;

    static JsonObject fixtures() throws IOException {
        return JsonParser.parseString(Files.readString(Path.of("src/test/resources/bloomery_layer_fixtures.json"))).getAsJsonObject();
    }

    @Test
    void shaftStepsMatchTheReference() throws IOException {
        List<RoastReaction> rx = RoastingTest.reactions();
        for (JsonElement e : fixtures().getAsJsonArray("steps")) {
            JsonObject f = e.getAsJsonObject();
            String at = f.get("ore").getAsString() + (f.get("roast").getAsBoolean() ? " roasted" : " raw");
            var st = new Bloomery.ShaftState(BloomeryTest.map(f.getAsJsonObject("mol")), Double.NaN, K);
            for (JsonElement se : f.getAsJsonArray("seq")) {
                JsonObject s = se.getAsJsonObject();
                double t = s.get("T").getAsDouble();
                Bloomery.shaftStep(st, t, 0.25, s.get("gas").getAsDouble(), rx, K);
                st.charcoalKg += 0.5;
                String where = at + " at " + t;
                assertEquals(s.get("phi").getAsDouble(), st.phi, 1e-4, where + ": porosity");
                assertEquals(s.get("heat").getAsDouble(), st.heatMj, 1e-3 * Math.max(1, s.get("heat").getAsDouble()), where + ": heat");
                assertEquals(s.get("mass").getAsDouble(), st.massKg() * 1000, 1e-3 * s.get("mass").getAsDouble(), where + ": mass");
                for (var r : s.getAsJsonObject("red").entrySet())
                    assertEquals(r.getValue().getAsDouble(), st.red.get(r.getKey()), 1e-4, where + ": " + r.getKey() + " reduced");
            }
            JsonObject want = f.getAsJsonObject("hearth");
            var r = Bloomery.hearth(st, Map.of(), 1260, 8, K);
            assertEquals(want.get("iron_yield").getAsDouble(), r.ironYield(), 1e-3, at + ": iron kept");
            assertEquals(want.get("ratio_eff").getAsDouble(), r.ratioEff(), 1e-3, at + ": effective ratio");
            assertTrue(r.balanceError() < 1e-9, at + ": balance");
        }
    }

    /** layer_run.py: 6 layers preloaded with charcoal, burned from the bottom, the top kept charged, 200 quarter-hours. */
    static Bloomery.Result run(Map<String, Double> mol, double kgPerPiece, int charcoal, double t, double burn) {
        List<RoastReaction> rx;
        try {
            rx = RoastingTest.reactions();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        int n = 6;
        double dt = 0.25;
        List<Bloomery.ShaftState> st = new ArrayList<>();
        List<Double> ch = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            st.add(null);
            ch.add((double) charcoal);
        }
        Bloomery.Result last = null;
        for (int step = 0; step < 200; step++) {
            if (st.get(n - 1) == null) {
                st.set(n - 1, new Bloomery.ShaftState(mol, Double.NaN, K));
                ch.set(n - 1, (double) charcoal);
            }
            List<Bloomery.ShaftState> zone = new ArrayList<>();
            for (int l = 0; l < 3; l++) if (st.get(l) != null) zone.add(st.get(l));
            for (int l = 0; l < n; l++) {
                var s = st.get(l);
                if (s == null) continue;
                Bloomery.shaftStep(s, t - K.layerDropC() * l, dt, 1.0, rx, K);
                if (l < 3) s.zoneHours += dt;
            }
            double b = burn * dt;
            for (var s : zone) s.charcoalKg += b / zone.size();
            while (b > 1e-9) {
                if (ch.getFirst() > 0) {
                    double x = Math.min(b, ch.getFirst());
                    ch.set(0, ch.getFirst() - x);
                    b -= x;
                }
                if (ch.getFirst() <= 1e-9) {
                    if (st.getFirst() != null) last = Bloomery.hearth(st.getFirst(), Map.of(), t, burn, K);
                    st.removeFirst();
                    ch.removeFirst();
                    st.add(null);
                    ch.add(0.0);
                }
            }
            for (int l = 0; l < n; l++)
                if (st.get(l) == null && ch.get(l) == 0) {
                    st.set(l, new Bloomery.ShaftState(mol, Double.NaN, K));
                    ch.set(l, (double) charcoal);
                }
        }
        return last;
    }

    /** The reference check: four ores raw and roasted at 1,260 °C; layered matches layer_run.py, and the steady model within 2 points. */
    @Test
    void layeredRunMatches() throws IOException {
        for (JsonElement e : fixtures().getAsJsonArray("runs")) {
            JsonObject f = e.getAsJsonObject();
            String ore = f.get("ore").getAsString();
            boolean roast = f.get("roast").getAsBoolean();
            JsonObject piece = null;
            for (JsonElement s : fixtures().getAsJsonArray("steps"))
                if (s.getAsJsonObject().get("ore").getAsString().equals(ore) && s.getAsJsonObject().get("roast").getAsBoolean() == roast) piece = s.getAsJsonObject();
            var r = run(BloomeryTest.map(piece.getAsJsonObject("mol")), f.get("kg").getAsDouble(), f.get("char").getAsInt(), 1260, 8);
            String at = ore + (roast ? " roasted" : " raw");
            assertEquals(f.get("layered").getAsDouble(), r.ironYield(), 0.005, at + ": layered");
            assertEquals(f.get("steady").getAsDouble(), r.ironYield(), 0.02, at + ": steady");
            assertEquals(f.get("ratio_eff").getAsDouble(), r.ratioEff(), 0.005, at + ": effective ratio");
        }
    }
}
