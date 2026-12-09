package io.github.alexlacy.wrought.chem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class ChemTest {
    private static final Path DATA = Path.of("src/main/resources/data/wrought/wrought");

    @Test
    void parsesFormulas() {
        assertEquals(0.6994, Formula.massFractions("Fe2O3").get("Fe"), 0.0001);
        assertEquals(0.5748, Formula.massFractions("Cu2CO3(OH)2").get("Cu"), 0.0001);
        // Kaolinite's (OH)4 counts four O and four H: Al2Si2O9H4.
        Map<String, Integer> kaolinite = Formula.atoms("Al2Si2O5(OH)4");
        assertEquals(9, kaolinite.get("O"));
        assertEquals(4, kaolinite.get("H"));
        assertEquals(Map.of("Cu", 3, "C", 2, "O", 8, "H", 2), Formula.atoms("Cu3(CO3)2(OH)2"));
        assertThrows(IllegalArgumentException.class, () -> Formula.atoms("Xy2O3"));
        assertThrows(IllegalArgumentException.class, () -> Formula.atoms("Fe(OH"));
    }

    @Test
    void everyMineralSumsToOne() {
        assertEquals(37, Mineral.all().size()); // 35 plus vivianite and iron phosphate (the hearth reference's bog iron)
        for (Mineral m : Mineral.all().values()) {
            double sum = m.elements().values().stream().mapToDouble(Double::doubleValue).sum();
            assertEquals(1, sum, 1e-9, m.id());
        }
    }

    private static Map<String, Double> fractions(JsonObject o, String key) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (o.has(key)) for (var e : o.getAsJsonObject(key).entrySet()) out.put(e.getKey(), e.getValue().getAsDouble());
        return out;
    }

    private static Map<String, JsonObject> files(String dir) throws IOException {
        Map<String, JsonObject> out = new LinkedHashMap<>();
        try (Stream<Path> s = Files.list(DATA.resolve(dir))) {
            for (Path p : s.sorted().toList())
                out.put(p.getFileName().toString().replace(".json", ""), JsonParser.parseString(Files.readString(p)).getAsJsonObject());
        }
        return out;
    }

    @Test
    void everyOreTypeAndGradeIsValid() throws IOException {
        var ores = files("ore_type");
        assertEquals(39, ores.size());
        for (var e : ores.entrySet()) assertNull(Assay.problem(fractions(e.getValue(), "minerals"), fractions(e.getValue(), "traces"), 0), e.getKey());
        var grades = files("metal_grade");
        assertEquals(3, grades.size());
        for (var e : grades.entrySet())
            {
                assertNull(Assay.problem(Map.of(), fractions(e.getValue(), "composition"), 0), e.getKey());
                double slag = e.getValue().get("slag").getAsDouble();
                assertTrue(slag >= 0 && slag <= 1, e.getKey());
            }
    }

    @Test
    void rejectsBadAssays() {
        assertNotNull(Assay.problem(Map.of("hematite", 0.9), Map.of(), 0));
        assertNotNull(Assay.problem(Map.of("unobtainium", 1.0), Map.of(), 0));
        assertNotNull(Assay.problem(Map.of("hematite", 0.9), Map.of("Xx", 0.1), 0));
        assertNull(Assay.problem(Map.of("hematite", 0.9995), Map.of(), 0));
    }

    /** Metal share of the lump for each ore type, from the spec's table (bog iron 41.6% since its phosphorus is vivianite, whose iron counts). */
    private static final Map<String, Double> SPEC_METAL = Map.ofEntries(
            Map.entry("clay_ironstone", 33.7), Map.entry("clean_hematite", 59.5), Map.entry("bog_iron", 41.6),
            Map.entry("shield_magnetite", 62.2), Map.entry("noric_siderite", 36.2), Map.entry("granite_magnetite", 57.9),
            Map.entry("red_bed_hematite", 38.5), Map.entry("banded_hematite", 56.0), Map.entry("banded_magnetite", 47.0),
            Map.entry("laterite_iron", 37.7), Map.entry("ironsand", 58.0), Map.entry("basalt_titanomagnetite", 38.1),
            Map.entry("manganese_nodule", 22.0), Map.entry("limonite", 44.0), Map.entry("pyrite_iron", 37.2),
            Map.entry("red_bed_copper", 25.7), Map.entry("vein_chalcopyrite", 19.0), Map.entry("bog_copper", 5.2),
            Map.entry("nickel_copper", 15.6), Map.entry("fahlore", 22.1), Map.entry("porphyry_copper", 20.2),
            Map.entry("oxide_copper", 35.2), Map.entry("cobalt_copper", 23.9), Map.entry("laterite_copper", 12.6),
            Map.entry("native_copper", 70.0), Map.entry("seafloor_sulfide", 12.1), Map.entry("sulfide_copper", 26.2),
            Map.entry("river_gold", 45.0), Map.entry("quartz_vein_gold", 27.0), Map.entry("arsenical_gold", 24.0),
            Map.entry("flour_gold", 18.0), Map.entry("alpine_gold", 38.0), Map.entry("nubian_gold", 34.0),
            Map.entry("electrum", 21.0), Map.entry("pyritic_gold", 22.0), Map.entry("alluvial_gold", 48.0),
            Map.entry("placer_gold", 58.0), Map.entry("sulfide_gold", 12.0), Map.entry("telluride_gold", 20.0));

    @Test
    void metalSharesMatchTheSpec() throws IOException {
        var ores = files("ore_type");
        assertEquals(SPEC_METAL.keySet(), ores.keySet());
        for (var e : ores.entrySet()) {
            String symbol = switch (e.getValue().get("metal").getAsString()) {
                case "iron" -> "Fe";
                case "copper" -> "Cu";
                default -> "Au";
            };
            var el = Assay.elements(fractions(e.getValue(), "minerals"), fractions(e.getValue(), "traces"));
            assertEquals(SPEC_METAL.get(e.getKey()), 100 * el.get(symbol), 0.1, e.getKey());
            assertTrue(el.values().stream().mapToDouble(Double::doubleValue).sum() > 0.999, e.getKey());
        }
    }
}
