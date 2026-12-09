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
    void bogIronKeepsItsPhosphorus() throws IOException {
        JsonObject o = ore("bog_iron");
        var minerals = fractions(o, "minerals");
        var traces = fractions(o, "traces");
        var raw = Assay.elements(minerals, traces);
        Random r = new Random(7);
        double fe = 0, worst = 0;
        double rawRatio = raw.get("P") / raw.get("Fe");
        for (int i = 0; i < 1000; i++) {
            var el = Assay.elements(Sorting.roll("Fe", minerals, traces, r, C).minerals(), Map.of());
            worst = Math.max(worst, Math.abs(el.get("P") / el.get("Fe") / rawRatio - 1));
            fe += el.get("Fe");
        }
        System.out.printf("bog iron P:Fe vs raw, worst %.4f; mean Fe %.1f%% vs raw %.1f%%%n", worst, fe / 10, raw.get("Fe") * 100);
        // Its phosphorus is vivianite, an iron mineral, so sorting keeps it whole: every piece has the raw ore's P:Fe.
        assertTrue(worst < 1e-9, "sorting should keep vivianite's phosphorus with its iron");
        assertTrue(fe / 1000 > raw.get("Fe"), "sorting should raise the average grade");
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
