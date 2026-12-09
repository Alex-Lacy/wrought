package io.github.alexlacy.wrought.chem;

import java.util.Map;

/**
 * Chemical elements Wrought's ore and metal maths knows: symbol and standard atomic weight (IUPAC, g/mol). Minecraft-free.
 * Ores, minerals and metal grades name elements by symbol ("Fe"); a file naming an element missing here is rejected.
 */
public final class Element {
    private Element() {}

    private static final Map<String, Double> WEIGHTS = Map.ofEntries(
            Map.entry("H", 1.008), Map.entry("C", 12.011), Map.entry("N", 14.007), Map.entry("O", 15.999),
            Map.entry("Na", 22.990), Map.entry("Mg", 24.305), Map.entry("Al", 26.982), Map.entry("Si", 28.085),
            Map.entry("P", 30.974), Map.entry("S", 32.06), Map.entry("K", 39.098), Map.entry("Ca", 40.078),
            Map.entry("Ti", 47.867), Map.entry("V", 50.942), Map.entry("Cr", 51.996), Map.entry("Mn", 54.938),
            Map.entry("Fe", 55.845), Map.entry("Co", 58.933), Map.entry("Ni", 58.693), Map.entry("Cu", 63.546),
            Map.entry("Zn", 65.38), Map.entry("As", 74.922), Map.entry("Mo", 95.95), Map.entry("Ag", 107.868),
            Map.entry("Sn", 118.71), Map.entry("Sb", 121.76), Map.entry("Te", 127.6), Map.entry("W", 183.84),
            Map.entry("Au", 196.967), Map.entry("Pb", 207.2));

    public static boolean known(String symbol) {
        return WEIGHTS.containsKey(symbol);
    }

    /** Atomic weight in g/mol. Throws for an unknown symbol. */
    public static double weight(String symbol) {
        Double w = WEIGHTS.get(symbol);
        if (w == null) throw new IllegalArgumentException("Unknown element " + symbol);
        return w;
    }
}
