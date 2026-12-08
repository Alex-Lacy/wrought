package io.github.alexlacy.wrought.chem;

import java.util.Map;

/**
 * Gases a roast takes in from the air or gives off: they are never part of a piece. Named by formula ("SO2"), which
 * keeps them apart from mineral ids. Minecraft-free.
 */
public final class Gas {
    private Gas() {}

    public static final String OXYGEN = "O2";

    private static final Map<String, String> FORMULAS = Map.of(
            "O2", "O2", "H2O", "H2O", "CO2", "CO2", "SO2", "SO2", "As2O3", "As2O3", "Sb2O3", "Sb2O3");

    public static boolean known(String id) {
        return FORMULAS.containsKey(id);
    }

    public static String formula(String id) {
        String f = FORMULAS.get(id);
        if (f == null) throw new IllegalArgumentException("Unknown gas " + id);
        return f;
    }
}
