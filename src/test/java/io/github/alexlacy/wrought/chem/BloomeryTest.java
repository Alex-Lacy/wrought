package io.github.alexlacy.wrought.chem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BloomeryTest {
    static Map<String, Double> map(JsonObject o) {
        Map<String, Double> m = new LinkedHashMap<>();
        o.entrySet().forEach(e -> m.put(e.getKey(), e.getValue().getAsDouble()));
        return m;
    }

    static List<JsonElement> fixtures() throws IOException {
        return JsonParser.parseString(Files.readString(Path.of("src/test/resources/bloomery_fixtures.json"))).getAsJsonArray().asList();
    }

    static JsonObject find(String ore, String label, double t, double ratio) throws IOException {
        for (JsonElement e : fixtures()) {
            JsonObject o = e.getAsJsonObject();
            if (o.get("ore").getAsString().equals(ore) && o.get("label").getAsString().equals(label) && o.get("T").getAsDouble() == t
                    && o.get("ratio").getAsDouble() == ratio && o.get("burn").getAsDouble() == 8) return o;
        }
        throw new AssertionError(ore);
    }

    static double phi(JsonObject f) {
        return f.get("phi") == null || f.get("phi").isJsonNull() ? Double.NaN : f.get("phi").getAsDouble();
    }

    static Bloomery.Result smelt(JsonObject f, List<RoastReaction> rx) {
        return Bloomery.smelt(map(f.getAsJsonObject("mol")), Map.of(), f.get("T").getAsDouble(), f.get("ratio").getAsDouble(),
                f.get("burn").getAsDouble(), f.get("zone_hours").getAsDouble(), phi(f), rx, BloomeryConfig.Smelt.DEFAULT);
    }

    /** physics.py's bloomery.py for every ore type, raw and roasted, at 4 temperatures and 3 ratios (and a hard blast). */
    @Test
    void matchesTheReferenceModel() throws IOException {
        List<RoastReaction> rx = RoastingTest.reactions();
        int n = 0;
        for (JsonElement el : fixtures()) {
            JsonObject f = el.getAsJsonObject(), want = f.getAsJsonObject("r");
            String at = f.get("ore").getAsString() + " " + f.get("label").getAsString() + " " + f.get("T") + " °C ratio " + f.get("ratio") + " burn " + f.get("burn") + " zone " + f.get("zone_hours");
            var r = smelt(f, rx);
            assertEquals(want.get("ratio_eff").getAsDouble(), r.ratioEff(), 1e-4, at + ": effective ratio");
            assertEquals(want.get("porosity").getAsDouble(), r.porosity(), 1e-4, at + ": porosity");
            assertEquals(want.get("shaft_heat_mj_per_kg").getAsDouble(), r.shaftHeatMjPerKg(), 1e-4, at + ": shaft heat");
            assertEquals(want.get("iron_yield").getAsDouble(), r.ironYield(), 1e-4, at + ": iron kept");
            assertEquals(want.get("metal_g").getAsDouble(), r.metalGrams(), 1e-3 * Math.max(1, want.get("metal_g").getAsDouble()), at + ": metal");
            assertEquals(want.get("slag_g").getAsDouble(), r.slagGrams(), 1e-3 * Math.max(1, want.get("slag_g").getAsDouble()), at + ": slag");
            assertEquals(want.get("slag_FeO_pct").getAsDouble(), r.slagFeoPct(), 0.05, at + ": slag FeO");
            assertEquals(want.get("matte_S_g").getAsDouble(), r.matteSGrams(), 1e-3 * Math.max(1, want.get("matte_S_g").getAsDouble()), at + ": matte");
            assertEquals(want.get("melts").getAsBoolean(), r.melts(), at + ": melts");
            assertEquals(want.get("form").getAsString().replace(' ', '_').toUpperCase(), r.form().name(), at + ": form");
            assertEquals(want.get("bloom_slag_pct").getAsDouble(), r.bloomSlagPct(), 1e-6, at + ": bloom slag");
            Map<String, Double> pct = r.metalPct();
            for (var e : want.getAsJsonObject("metal_pct").entrySet())
                assertEquals(e.getValue().getAsDouble(), pct.getOrDefault(e.getKey(), 0.0), 0.01, at + ": metal " + e.getKey());
            n++;
        }
        assertTrue(n > 1100);
    }

    /** A freshly mined piece's porosity, from its minerals' natural pores. */
    @Test
    void initialPorosityMatches() throws IOException {
        for (JsonElement el : fixtures()) {
            JsonObject f = el.getAsJsonObject();
            if (!f.get("label").getAsString().equals("raw")) continue;
            assertEquals(f.get("phi0").getAsDouble(), Porosity.initial(map(f.getAsJsonObject("mol")), BloomeryConfig.Porosity.DEFAULT), 1e-4,
                    f.get("ore").getAsString());
        }
    }

    /** Applying the update step by step equals the whole change at once. */
    @Test
    void porosityUpdateChains() {
        var c = BloomeryConfig.Porosity.DEFAULT;
        Map<String, Double> a = Map.of("goethite", 1.0, "quartz", 0.5), b = Map.of("goethite", 0.5, "hematite", 0.25, "quartz", 0.5),
                d = Map.of("hematite", 0.5, "quartz", 0.5);
        double phi0 = Porosity.initial(a, c);
        double stepwise = Porosity.update(Porosity.update(phi0, a, b, c), b, d, c);
        assertEquals(Porosity.after(a, d, phi0, c), stepwise, 1e-12);
        assertTrue(stepwise > phi0, "water leaving goethite opens pores");
    }

    @Test
    void everyElementLandsSomewhere() throws IOException {
        List<RoastReaction> rx = RoastingTest.reactions();
        for (JsonElement el : fixtures()) {
            JsonObject f = el.getAsJsonObject();
            var r = smelt(f, rx);
            assertTrue(r.balanceError() < 1e-9, f.get("ore") + " " + f.get("label") + ": " + r.balanceError());
        }
    }

    static JsonObject find(String ore, String label, double t, double ratio, double zone) throws IOException {
        for (JsonElement e : fixtures()) {
            JsonObject o = e.getAsJsonObject();
            if (o.get("ore").getAsString().equals(ore) && o.get("label").getAsString().equals(label) && o.get("T").getAsDouble() == t
                    && o.get("ratio").getAsDouble() == ratio && o.get("burn").getAsDouble() == 8 && o.get("zone_hours").getAsDouble() == zone) return o;
        }
        throw new AssertionError(ore);
    }

    @Test
    void roastedBogIronAndPyrite() throws IOException {
        List<RoastReaction> rx = RoastingTest.reactions();
        var r = smelt(find("bog_iron", "roasted", 1250, 1.0, 0.9), rx);
        assertEquals(0.72, r.ironYield(), 0.01);
        assertEquals(Bloomery.Form.BLOOM, r.form());
        var raw = smelt(find("pyrite_iron", "raw", 1250, 1.0, 0.9), rx);
        assertEquals(0, raw.ironYield(), 1e-12);
        assertTrue(raw.matteSGrams() > 0);
        var roasted = smelt(find("pyrite_iron", "roasted", 1250, 1.0, 0.9), rx);
        assertEquals(0.60, roasted.ironYield(), 0.02);
    }

    /** More time in the reduction zone reduces more iron. */
    @Test
    void longerInTheZoneKeepsMoreIron() throws IOException {
        List<RoastReaction> rx = RoastingTest.reactions();
        double short_ = smelt(find("shield_magnetite", "raw", 1250, 1.0, 0.45), rx).ironYield();
        double long_ = smelt(find("shield_magnetite", "raw", 1250, 1.0, 1.8), rx).ironYield();
        assertTrue(long_ > short_ + 0.05, short_ + " vs " + long_);
    }

    /**
     * Shield magnetite at speed 4 (burn 10, 0.9 h in the zone): roasted at 1:1 by its mass keeps about 74% of its iron,
     * raw with the same charcoal per piece about 67%.
     */
    @Test
    void roastingShieldMagnetitePays() throws IOException {
        List<RoastReaction> rx = RoastingTest.reactions();
        var k = BloomeryConfig.Smelt.DEFAULT;
        JsonObject ros = find("shield_magnetite", "roasted", 1250, 1.0, 0.9), raw = find("shield_magnetite", "raw", 1250, 1.0, 0.9);
        Map<String, Double> rosMol = map(ros.getAsJsonObject("mol")), rawMol = map(raw.getAsJsonObject("mol"));
        double rawRatio = Bloomery.mass(rosMol) / Bloomery.mass(rawMol);
        double[] kept = new double[2];
        int i = 0;
        for (var c : List.of(new Object[] {rosMol, 1.0, phi(ros)}, new Object[] {rawMol, rawRatio, Double.NaN})) {
            @SuppressWarnings("unchecked") Map<String, Double> mol = (Map<String, Double>) c[0];
            double ratio = (double) c[1], phi = (double) c[2];
            double eff = Bloomery.smelt(mol, Map.of(), 1270, ratio, 10, 0.9, phi, rx, k).ratioEff();
            double t = BloomeryConfig.DEFAULT.target(4, eff);
            kept[i++] = Bloomery.smelt(mol, Map.of(), t, ratio, 10, 0.9, phi, rx, k).ironYield();
        }
        assertEquals(0.74, kept[0], 0.01);
        assertEquals(0.67, kept[1], 0.01);
    }
}
