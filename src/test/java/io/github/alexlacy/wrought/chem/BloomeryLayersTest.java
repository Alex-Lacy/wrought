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

/** The layer-by-layer shaft: {@code shaft_step()} of bloomery.py. */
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
        }
    }
}
