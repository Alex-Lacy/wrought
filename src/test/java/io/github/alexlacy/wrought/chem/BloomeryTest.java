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
}
