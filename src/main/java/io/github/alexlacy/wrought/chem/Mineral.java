package io.github.alexlacy.wrought.chem;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A mineral: an id and its chemical formula, with element mass fractions worked out from the formula. Minecraft-free.
 * Ore types list their minerals by these ids. "water" stands for moisture and bound water not in a mineral's formula.
 */
public record Mineral(String id, String formula, Map<String, Double> elements) {
    /** Plain rock: mostly sorted out of raw ore by hand. Accessory minerals (everything else but water) carry most impurities. */
    private static final java.util.Set<String> PLAIN_ROCK = java.util.Set.of("quartz", "kaolinite", "calcite", "dolomite", "anorthite");

    /** Moisture and bound water not in another mineral's formula. */
    public static final String WATER = "water";

    private static final Map<String, Mineral> ALL;

    static {
        String[][] table = {
                // Iron
                {"hematite", "Fe2O3"}, {"magnetite", "Fe3O4"}, {"goethite", "FeO(OH)"}, {"siderite", "FeCO3"},
                {"pyrite", "FeS2"}, {"ilmenite", "FeTiO3"},
                // Copper
                {"native_copper", "Cu"}, {"chalcopyrite", "CuFeS2"}, {"bornite", "Cu5FeS4"}, {"chalcocite", "Cu2S"},
                {"malachite", "Cu2CO3(OH)2"}, {"azurite", "Cu3(CO3)2(OH)2"}, {"chrysocolla", "Cu2H2Si2O5(OH)4"},
                {"tetrahedrite", "Cu12Sb4S13"}, {"tennantite", "Cu12As4S13"}, {"sphalerite", "ZnS"}, {"molybdenite", "MoS2"},
                // Gold
                {"native_gold", "Au"}, {"arsenopyrite", "FeAsS"},
                // Gangue
                {"quartz", "SiO2"}, {"kaolinite", "Al2Si2O5(OH)4"}, {"calcite", "CaCO3"}, {"dolomite", "CaMg(CO3)2"},
                {"apatite", "Ca5(PO4)3(OH)"}, {"pyrolusite", "MnO2"}, {"anorthite", "CaAl2Si2O8"}, {"water", "H2O"},
        };
        Map<String, Mineral> all = new LinkedHashMap<>();
        for (String[] row : table) all.put(row[0], new Mineral(row[0], row[1], Formula.massFractions(row[1])));
        ALL = Collections.unmodifiableMap(all);
    }

    public boolean plainRock() {
        return PLAIN_ROCK.contains(id);
    }

    /** Whether this mineral contains the element, such as Fe: a metal mineral for that metal's ore. */
    public boolean contains(String element) {
        return elements.containsKey(element);
    }

    public static Mineral get(String id) {
        return ALL.get(id);
    }

    public static boolean known(String id) {
        return ALL.containsKey(id);
    }

    public static Map<String, Mineral> all() {
        return ALL;
    }
}
