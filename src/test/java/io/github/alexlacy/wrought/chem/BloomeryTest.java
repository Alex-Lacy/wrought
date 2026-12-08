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

    /** physics.py's bloomery.py for every ore type, raw and roasted, at 4 temperatures and 3 ratios (and a hard blast). */
    @Test
    void matchesTheReferenceModel() throws IOException {
        List<RoastReaction> rx = RoastingTest.reactions();
        int n = 0;
        for (JsonElement el : fixtures()) {
            JsonObject f = el.getAsJsonObject(), want = f.getAsJsonObject("r");
            String at = f.get("ore").getAsString() + " " + f.get("label").getAsString() + " " + f.get("T") + " °C ratio " + f.get("ratio") + " burn " + f.get("burn");
            var r = Bloomery.smelt(map(f.getAsJsonObject("mol")), f.get("T").getAsDouble(), f.get("ratio").getAsDouble(), f.get("burn").getAsDouble(), rx);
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
        assertTrue(n > 900);
    }

    @Test
    void everyElementLandsSomewhere() throws IOException {
        List<RoastReaction> rx = RoastingTest.reactions();
        for (JsonElement el : fixtures()) {
            JsonObject f = el.getAsJsonObject();
            var r = Bloomery.smelt(map(f.getAsJsonObject("mol")), f.get("T").getAsDouble(), f.get("ratio").getAsDouble(), f.get("burn").getAsDouble(), rx);
            assertTrue(r.balanceError() < 1e-9, f.get("ore") + " " + f.get("label") + ": " + r.balanceError());
        }
    }

    @Test
    void roastedBogIronAndUnroastedPyrite() throws IOException {
        List<RoastReaction> rx = RoastingTest.reactions();
        JsonObject bog = find("bog_iron", "roasted", 1250, 1.0);
        var r = Bloomery.smelt(map(bog.getAsJsonObject("mol")), 1250, 1.0, 8, rx);
        assertEquals(0.72, r.ironYield(), 0.01);
        assertEquals(0.28, r.metalPct().get("P"), 0.01);
        assertEquals(Bloomery.Form.BLOOM, r.form());
        JsonObject pyrite = find("pyrite_iron", "raw", 1250, 1.0);
        var p = Bloomery.smelt(map(pyrite.getAsJsonObject("mol")), 1250, 1.0, 8, rx);
        assertEquals(0, p.ironYield(), 1e-12);
        assertTrue(p.matteSGrams() > 0);
    }
}
