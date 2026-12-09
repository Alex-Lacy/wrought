package io.github.alexlacy.wrought.chem;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A mineral: an id, its chemical formula and density (g/cm³), with element mass fractions worked out from the formula. Minecraft-free.
 * Ore types list their minerals by these ids. "water" stands for moisture and bound water not in a mineral's formula.
 */
public record Mineral(String id, String formula, double density, Map<String, Double> elements) {
    /** Plain rock: mostly sorted out of raw ore by hand. Accessory minerals (everything else but water) carry most impurities. */
    private static final java.util.Set<String> PLAIN_ROCK = java.util.Set.of("quartz", "kaolinite", "calcite", "dolomite", "anorthite",
            "metakaolin", "lime", "periclase", "bixbyite");

    /** Moisture and bound water not in another mineral's formula. */
    public static final String WATER = "water";

    private static final Map<String, Mineral> ALL;

    static {
        String[][] table = {
                // Iron
                {"hematite", "Fe2O3", "5.26"}, {"magnetite", "Fe3O4", "5.18"}, {"goethite", "FeO(OH)", "4.27"}, {"siderite", "FeCO3", "3.96"},
                {"pyrite", "FeS2", "5.01"}, {"ilmenite", "FeTiO3", "4.72"},
                // Copper
                {"native_copper", "Cu", "8.96"}, {"chalcopyrite", "CuFeS2", "4.19"}, {"bornite", "Cu5FeS4", "5.08"}, {"chalcocite", "Cu2S", "5.65"},
                {"malachite", "Cu2CO3(OH)2", "4.0"}, {"azurite", "Cu3(CO3)2(OH)2", "3.77"}, {"chrysocolla", "Cu2H2Si2O5(OH)4", "2.2"},
                {"tetrahedrite", "Cu12Sb4S13", "4.97"}, {"tennantite", "Cu12As4S13", "4.65"}, {"sphalerite", "ZnS", "4.05"}, {"molybdenite", "MoS2", "5.06"},
                // Gold
                {"native_gold", "Au", "17.0"}, {"arsenopyrite", "FeAsS", "6.07"},
                // Gangue
                {"quartz", "SiO2", "2.65"}, {"kaolinite", "Al2Si2O5(OH)4", "2.6"}, {"calcite", "CaCO3", "2.71"}, {"dolomite", "CaMg(CO3)2", "2.84"},
                {"apatite", "Ca5(PO4)3(OH)", "3.19"}, {"pyrolusite", "MnO2", "5.03"}, {"anorthite", "CaAl2Si2O8", "2.73"}, {"water", "H2O", "1.0"},
                {"vivianite", "Fe3(PO4)2(H2O)8", "2.68"},
                // Made by roasting
                {"tenorite", "CuO", "6.31"}, {"metakaolin", "Al2Si2O7", "2.2"}, {"lime", "CaO", "3.34"}, {"periclase", "MgO", "3.58"},
                {"zincite", "ZnO", "5.61"}, {"molybdite", "MoO3", "4.69"}, {"pyrrhotite", "Fe7S8", "4.61"}, {"bixbyite", "Mn2O3", "4.95"},
                {"iron_phosphate", "Fe3(PO4)2", "3.75"},
        };
        Map<String, Mineral> all = new LinkedHashMap<>();
        for (String[] row : table) all.put(row[0], new Mineral(row[0], row[1], Double.parseDouble(row[2]), Formula.massFractions(row[1])));
        ALL = Collections.unmodifiableMap(all);
    }

    /** Molar mass in g/mol. */
    public double molarMass() {
        return Formula.molarMass(formula);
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
