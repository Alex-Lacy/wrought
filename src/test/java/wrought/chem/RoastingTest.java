package wrought.chem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

public class RoastingTest {
    private static final Path DATA = Path.of("src/main/resources/data/wrought/wrought");
    private static final RoastConfig C = RoastConfig.DEFAULT;

    static JsonObject json(Path p) throws IOException {
        return JsonParser.parseString(Files.readString(p)).getAsJsonObject();
    }

    static Map<String, Double> fractions(JsonObject o, String key) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (o.has(key)) for (var e : o.getAsJsonObject(key).entrySet()) out.put(e.getKey(), e.getValue().getAsDouble());
        return out;
    }

    static RoastReaction parse(String id, JsonObject o) {
        Map<String, Integer> a = new LinkedHashMap<>(), b = new LinkedHashMap<>();
        o.getAsJsonObject("reactants").entrySet().forEach(e -> a.put(e.getKey(), e.getValue().getAsInt()));
        o.getAsJsonObject("products").entrySet().forEach(e -> b.put(e.getKey(), e.getValue().getAsInt()));
        RoastReaction.Co2Equilibrium eq = null;
        if (o.has("co2_equilibrium")) {
            JsonObject q = o.getAsJsonObject("co2_equilibrium");
            eq = new RoastReaction.Co2Equilibrium(q.get("a").getAsDouble(), q.get("b").getAsDouble());
        }
        return new RoastReaction(id, RoastReaction.Kind.valueOf(o.get("kind").getAsString().toUpperCase(Locale.ROOT)), a, b,
                o.get("half_life_hours").getAsDouble(), o.get("reference_temp_c").getAsDouble(), o.get("activation_energy_kj").getAsDouble(), eq);
    }

    /** The shipped reactions, sorted by id as the game runs them. */
    public static List<RoastReaction> reactions() throws IOException {
        List<RoastReaction> out = new ArrayList<>();
        try (var files = Files.list(DATA.resolve("roast_reaction"))) {
            for (Path p : files.toList()) {
                String name = p.getFileName().toString();
                out.add(parse("wrought:" + name.substring(0, name.length() - 5), json(p)));
            }
        }
        out.sort(Comparator.comparing(RoastReaction::id));
        return out;
    }

    static Map<String, Double> minerals(String ore) throws IOException {
        return fractions(json(DATA.resolve("ore_type/" + ore + ".json")), "minerals");
    }

    static Map<String, Double> traces(String ore) throws IOException {
        return fractions(json(DATA.resolve("ore_type/" + ore + ".json")), "traces");
    }

    static List<String> ores() throws IOException {
        try (var files = Files.list(DATA.resolve("ore_type"))) {
            return files.map(p -> p.getFileName().toString().replace(".json", "")).sorted().toList();
        }
    }

    /** Grams of an element in a piece that weighed 1 before roasting. */
    static double grams(Roasting.Result r, String element) {
        return Assay.elements(r.minerals(), r.traces()).getOrDefault(element, 0.0) * r.massFactor();
    }

    @Test
    void everyReactionBalancesAndAnUnbalancedOneIsRejected() throws IOException {
        List<RoastReaction> all = reactions();
        assertEquals(24, all.size());
        for (RoastReaction rx : all) assertNull(rx.problem(), rx.id());
        RoastReaction good = all.stream().filter(r -> r.id().equals("wrought:pyrite_roasting")).findFirst().orElseThrow();
        var reactants = new LinkedHashMap<>(good.reactants());
        reactants.put("O2", 10); // 4 pyrite + 10 O2 -> 2 hematite + 8 SO2 is one O2 short
        String problem = new RoastReaction("x", good.kind(), reactants, good.products(), 0.1, 550, 70, null).problem();
        assertNotNull(problem);
        assertTrue(problem.contains("balance"), problem);
        assertNotNull(new RoastReaction("x", good.kind(), Map.of("unobtainium", 1), Map.of("O2", 1), 0.1, 550, 70, null).problem());
    }

    @Test
    void settingsFileMatchesDefaults() throws IOException {
        JsonObject o = json(DATA.resolve("roasting.json"));
        assertEquals(C.kilnTicksPerStep(), o.get("kiln_ticks_per_step").getAsInt());
        assertEquals(C.stepHours(), o.get("step_hours").getAsDouble());
        assertEquals(C.campfireCookTicks(), o.get("campfire_cook_ticks").getAsInt());
        assertEquals(C.campfireHoursPerCook(), o.get("campfire_hours_per_cook").getAsInt());
        assertEquals(C.campfireTempC(), o.get("campfire_temp_c").getAsDouble());
        assertEquals(C.soulCampfireTempC(), o.get("soul_campfire_temp_c").getAsDouble());
        assertEquals(C.kilnTempC(), o.get("kiln_temp_c").getAsDouble());
        assertEquals(C.lumpRadiusCm(), o.get("lump_radius_cm").getAsDouble());
        assertEquals(C.o2Fraction(), o.get("o2_fraction").getAsDouble());
        assertEquals(C.co2Fraction(), o.get("co2_fraction").getAsDouble());
        assertEquals(C.o2DiffusivityCm2s(), o.get("o2_diffusivity_cm2_s").getAsDouble());
        assertEquals(C.diffusivityRefC(), o.get("diffusivity_ref_c").getAsDouble());
        assertEquals(C.diffusivityExponent(), o.get("diffusivity_exponent").getAsDouble());
    }

    /** Fixtures from physics.py in quarter-hour steps: every ore type at 550 °C and 750 °C, for 5 to 60 hours. */
    @Test
    void matchesTheReferenceModel() throws IOException {
        List<RoastReaction> rx = reactions();
        JsonArray fixtures = JsonParser.parseString(Files.readString(Path.of("src/test/resources/roasting_fixtures.json"))).getAsJsonArray();
        assertTrue(fixtures.size() > 100);
        for (JsonElement el : fixtures) {
            JsonObject f = el.getAsJsonObject();
            String ore = f.get("ore").getAsString();
            double t = f.get("temp_c").getAsDouble();
            int h = f.get("hours").getAsInt();
            // The reference model reads minerals only.
            var r = Roasting.roast(minerals(ore), Map.of(), 0, t, C.steps(h), rx, C);
            Map<String, Double> want = fractions(f, "minerals");
            String at = ore + " " + h + " h at " + t;
            for (String m : union(want, r.minerals()))
                assertEquals(want.getOrDefault(m, 0.0), r.minerals().getOrDefault(m, 0.0), 1e-4, at + ": " + m);
            if (Roasting.active(r.minerals(), rx)) assertEquals(f.get("front").getAsDouble(), r.front(), 1e-3, at + ": front");
        }
    }

    private static List<String> union(Map<String, Double> a, Map<String, Double> b) {
        List<String> out = new ArrayList<>(a.keySet());
        for (String k : b.keySet()) if (!out.contains(k)) out.add(k);
        return out;
    }

    @Test
    void cooksAddUpToHours() throws IOException {
        List<RoastReaction> rx = reactions();
        for (String ore : ores()) {
            var m = minerals(ore);
            var t = traces(ore);
            // A hundred quarter-hour steps are one campfire cook: a roast step of 25 model hours.
            assertEquals(100, C.campfireSteps());
            var steps = new Roasting.Result(m, t, 0, 1);
            for (int i = 0; i < C.campfireSteps(); i++) steps = Roasting.step(steps.minerals(), steps.traces(), steps.front(), C.campfireTempC(), rx, C);
            var cook = Roasting.roast(m, t, 0, C.campfireTempC(), C.campfireSteps(), rx, C);
            same(steps, cook, ore + " campfire");
            // Two soul campfire cooks, the piece keeping its roast front between them, are 50 kiln hours.
            var cooks = new Roasting.Result(m, t, 0, 1);
            for (int i = 0; i < 2; i++)
                cooks = Roasting.roast(cooks.minerals(), cooks.traces(), cooks.front(), C.soulCampfireTempC(), C.campfireSteps(), rx, C);
            same(cooks, Roasting.roast(m, t, 0, C.kilnTempC(), C.steps(50), rx, C), ore + " soul campfire");
        }
    }

    private static void same(Roasting.Result a, Roasting.Result b, String what) {
        for (String m : union(a.minerals(), b.minerals()))
            assertEquals(a.minerals().getOrDefault(m, 0.0), b.minerals().getOrDefault(m, 0.0), 1e-9, what + ": " + m);
        for (String m : union(a.traces(), b.traces()))
            assertEquals(a.traces().getOrDefault(m, 0.0), b.traces().getOrDefault(m, 0.0), 1e-9, what + ": " + m);
    }

    @Test
    void metalNeverChangesAndTheAssayStaysValid() throws IOException {
        List<RoastReaction> rx = reactions();
        for (String ore : ores()) {
            String metal = switch (json(DATA.resolve("ore_type/" + ore + ".json")).get("metal").getAsString()) {
                case "iron" -> "Fe";
                case "copper" -> "Cu";
                default -> "Au";
            };
            var m = minerals(ore);
            var t = traces(ore);
            double before = Assay.elements(m, t).get(metal);
            for (double temp : new double[] {C.campfireTempC(), C.kilnTempC()}) {
                for (int h : new int[] {1, 5, 60, 400}) {
                    var r = Roasting.roast(m, t, 0, temp, C.steps(h), rx, C);
                    assertEquals(before, grams(r, metal), before * 1e-4, ore + " " + h + " h at " + temp);
                    assertNull(Assay.problem(r.minerals(), r.traces(), 0), ore);
                    assertTrue(r.front() >= 0 && r.front() <= 1);
                }
            }
        }
    }

    @Test
    void limeNeedsTheKilnAndApatiteNeverReacts() throws IOException {
        List<RoastReaction> rx = reactions();
        Map<String, Double> piece = Map.of("hematite", 0.6, "calcite", 0.3, "apatite", 0.1);
        var r = Roasting.roast(piece, Map.of(), 0, 550, C.steps(200), rx, C);
        assertEquals(0.3, r.minerals().get("calcite") * r.massFactor(), 1e-12, "calcite at 550 °C");
        var k = Roasting.roast(piece, Map.of(), 0, C.kilnTempC(), C.steps(200), rx, C);
        assertTrue(k.minerals().getOrDefault("calcite", 0.0) < 0.3 * 0.01, "calcite goes in the kiln");
        assertEquals(0.1, k.minerals().get("apatite") * k.massFactor(), 1e-12, "apatite");
        for (String ore : ores()) {
            var m = minerals(ore);
            if (!m.containsKey("apatite")) continue;
            var a = Roasting.roast(m, traces(ore), 0, C.kilnTempC(), C.steps(60), rx, C);
            assertEquals(m.get("apatite"), a.minerals().get("apatite") * a.massFactor(), 1e-12, ore);
        }
    }

    /** Kiln hours until a share of the ore's sulfur is left, for the spec's table. */
    static double hoursToSulfur(String ore, double left, List<RoastReaction> rx) throws IOException {
        var m = minerals(ore);
        double s0 = Assay.elements(m, Map.of()).getOrDefault("S", 0.0);
        var r = new Roasting.Result(m, Map.of(), 0, 1);
        double mass = 1;
        for (int n = 1; n <= 4000; n++) {
            r = Roasting.step(r.minerals(), r.traces(), r.front(), C.kilnTempC(), rx, C);
            mass *= r.massFactor();
            if (Assay.elements(r.minerals(), Map.of()).getOrDefault("S", 0.0) * mass < left * s0) return n * C.stepHours();
        }
        return Double.MAX_VALUE;
    }

    @Test
    void pyriteIronRoastsInEighteenKilnMinutes() throws IOException {
        double hours = 18 * 60 * 20 / C.kilnTicksPerStep() * C.stepHours(); // 67.5 hours
        assertTrue(hoursToSulfur("pyrite_iron", 0.01, reactions()) <= hours);
    }

    @Test
    void printKilnTimes() throws IOException {
        List<RoastReaction> rx = reactions();
        for (String ore : List.of("pyrite_iron", "sulfide_copper", "vein_chalcopyrite", "fahlore", "pyritic_gold", "red_bed_copper"))
            System.out.printf(Locale.ROOT, "%s: 1%% sulfur left after %.2f kiln hours%n", ore, hoursToSulfur(ore, 0.01, rx));
    }
}
