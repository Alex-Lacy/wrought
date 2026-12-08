package io.github.alexlacy.wrought.chem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class SortingTest {
    private static final Path DATA = Path.of("src/main/resources/data/wrought");
    private static final SortingConfig C = SortingConfig.DEFAULT;

    static JsonObject json(Path p) throws IOException {
        return JsonParser.parseString(Files.readString(p)).getAsJsonObject();
    }

    static Map<String, Double> fractions(JsonObject o, String key) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (o.has(key)) for (var e : o.getAsJsonObject(key).entrySet()) out.put(e.getKey(), e.getValue().getAsDouble());
        return out;
    }

    static JsonObject ore(String id) throws IOException {
        return json(DATA.resolve("wrought/ore_type/" + id + ".json"));
    }

    @Test
    void everyPieceSumsToOneAndKeepsMetalMineralsWhole() throws IOException {
        Random r = new Random(1);
        try (var files = Files.list(DATA.resolve("wrought/ore_type"))) {
            for (Path p : files.toList()) {
                JsonObject o = json(p);
                String metal = switch (o.get("metal").getAsString()) { case "iron" -> "Fe"; case "copper" -> "Cu"; default -> "Au"; };
                var minerals = fractions(o, "minerals");
                var traces = fractions(o, "traces");
                double rawMetal = Assay.elements(minerals, traces).get(metal);
                for (int i = 0; i < 50; i++) {
                    var piece = Sorting.roll(metal, minerals, traces, r, C);
                    assertEquals(null, Assay.problem(piece.minerals(), piece.traces(), 0), p.toString());
                    var el = Assay.elements(piece.minerals(), piece.traces());
                    // Every metal mineral grows by the same factor as the whole metal: none of it was sorted out.
                    double factor = el.get(metal) / rawMetal;
                    for (var m : minerals.entrySet())
                        if (Mineral.get(m.getKey()).contains(metal)) assertEquals(factor, piece.minerals().get(m.getKey()) / m.getValue(), 1e-9, m.getKey());
                    assertTrue(factor >= 1 - 1e-9, "sorting never makes a piece leaner: " + p);
                    // Exactly 1 ingot of metal: a piece weighs 1 / metal share ingots.
                    assertEquals(1.0, Sorting.massPerIngot(metal, el) * el.get(metal), 1e-12);
                }
            }
        }
    }

    @Test
    void bogIronPiecesDiffer() throws IOException {
        JsonObject o = ore("bog_iron");
        var minerals = fractions(o, "minerals");
        var traces = fractions(o, "traces");
        var raw = Assay.elements(minerals, traces);
        Random r = new Random(7);
        double[] p = new double[1000];
        double fe = 0;
        for (int i = 0; i < p.length; i++) {
            var el = Assay.elements(Sorting.roll("Fe", minerals, traces, r, C).minerals(), Map.of());
            p[i] = el.get("P") / raw.get("P");
            fe += el.get("Fe");
        }
        Arrays.sort(p);
        double low = p[50], high = p[950], mid = p[500];
        System.out.printf("bog iron P vs raw: 5%% %.2f, median %.2f, 95%% %.2f; mean Fe %.1f%% vs raw %.1f%%%n", low, mid, high, fe / 10, raw.get("Fe") * 100);
        // Pieces differ a lot from each other in phosphorus: the top 5% have about four times the bottom 5%.
        assertTrue(high / low > 3, "phosphorus should vary widely between pieces");
        assertTrue(fe / p.length > raw.get("Fe"), "sorting should raise the average grade");
    }

    @Test
    void impurityFactorRange() {
        Random r = new Random(3);
        double min = 9, max = 0;
        int below = 0, lowHalf = 0;
        for (int i = 0; i < 10000; i++) {
            double f = Sorting.impurity(r, C);
            min = Math.min(min, f);
            max = Math.max(max, f);
            if (f < 1) below++;
            if (f < Math.sqrt(0.5)) lowHalf++;
        }
        assertTrue(min >= 0.5 && max <= 2.0 && min < 0.52 && max > 1.95);
        // Log-uniform: median 1, and a quarter of factors below 1/sqrt(2).
        assertTrue(Math.abs(below - 5000) < 250, "median should be 1, got " + below + " of 10000 below");
        assertTrue(Math.abs(lowHalf - 2500) < 250, "factors should be uniform on a log scale");
    }

    @Test
    void wasteItems() throws IOException {
        assertEquals(Sorting.Waste.SAND, Sorting.waste(ore("ironsand").get("form").getAsString().equals("sand"), fractions(ore("ironsand"), "minerals")));
        assertEquals(Sorting.Waste.CLAY_BALL, Sorting.waste(false, fractions(ore("laterite_copper"), "minerals")));
        assertEquals(Sorting.Waste.COBBLESTONE, Sorting.waste(false, fractions(ore("clean_hematite"), "minerals")));
        for (String sand : new String[]{"ironsand", "placer_gold", "river_gold", "alluvial_gold"}) assertEquals("sand", ore(sand).get("form").getAsString(), sand);
    }

    @Test
    void configFileAndFurnaceRecipesMatch() throws IOException {
        JsonObject c = json(DATA.resolve("wrought/sorting.json"));
        assertEquals(C.pieces(), c.get("pieces").getAsInt());
        assertEquals(C.extraPieceChance(), c.get("extra_piece_chance").getAsDouble());
        assertEquals(C.furnaceNuggets(), c.get("furnace_nuggets").getAsInt());
        assertEquals(C.rockRemoved(), c.get("rock_removed").getAsDouble());
        assertEquals(C.rockRemovedSpread(), c.get("rock_removed_spread").getAsDouble());
        assertEquals(C.impurityMin(), c.get("impurity_min").getAsDouble());
        assertEquals(C.impurityMax(), c.get("impurity_max").getAsDouble());
        assertEquals(C.gaugeBuckets(), c.get("gauge_buckets").getAsInt());
        assertEquals(C.sortsPerBucket(), c.get("sorts_per_bucket").getAsInt());
        int nuggets = c.get("furnace_nuggets").getAsInt();
        for (String m : new String[]{"iron", "copper", "gold"})
            for (String k : new String[]{"smelting", "blasting"}) {
                JsonObject r = json(DATA.resolve("recipe/sorted_" + m + "_ore_" + k + ".json"));
                assertEquals(nuggets, r.getAsJsonObject("result").get("count").getAsInt(), "furnace recipes must match furnace_nuggets in sorting.json");
            }
        // Every sort gives exactly 4 pieces, and one raw ore smelts back to exactly 12 nuggets.
        assertEquals(4, C.pieces());
        assertEquals(4, C.maxPieces());
        assertEquals(12, C.pieces() * nuggets);
    }
}
