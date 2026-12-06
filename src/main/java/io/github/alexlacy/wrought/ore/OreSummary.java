package io.github.alexlacy.wrought.ore;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The brief breakdown on a raw ore tooltip: the metal's share and the notable traces. */
public final class OreSummary {
    private OreSummary() {}

    /** Share of the whole lump at or above which a trace is worth showing. Copper counts only in iron and gold ores. */
    static final Map<String, Double> NOTABLE = Map.ofEntries(
            Map.entry("P", 0.0005), Map.entry("S", 0.01), Map.entry("Mn", 0.005),
            Map.entry("Ni", 0.001), Map.entry("Co", 0.001), Map.entry("Ti", 0.001), Map.entry("V", 0.001),
            Map.entry("Cr", 0.001), Map.entry("As", 0.001), Map.entry("Sb", 0.001), Map.entry("Zn", 0.001),
            Map.entry("Mo", 0.001), Map.entry("Te", 0.001), Map.entry("Ag", 0.001), Map.entry("Cu", 0.005));

    /** Up to three notable trace elements, largest first. */
    public static List<Map.Entry<String, Double>> notableTraces(OreType ore) {
        List<Map.Entry<String, Double>> out = new ArrayList<>();
        for (var e : ore.elements().entrySet()) {
            Double min = NOTABLE.get(e.getKey());
            if (min == null || e.getKey().equals(ore.metal().symbol()) || e.getValue() < min - 1e-9) continue;
            out.add(e);
        }
        out.sort(Map.Entry.<String, Double>comparingByValue().reversed());
        return out.size() > 3 ? out.subList(0, 3) : out;
    }

    /** The minerals of an ore that contain its metal, largest first. */
    public static List<Map.Entry<String, Double>> metalMinerals(OreType ore) {
        return group(ore, true);
    }

    /** Every other mineral except free water: what becomes slag or is sorted out. Largest first. */
    public static List<Map.Entry<String, Double>> wasteRock(OreType ore) {
        return group(ore, false);
    }

    /** Free water's share of the lump, 0 if none. */
    public static double water(OreType ore) {
        return ore.minerals().getOrDefault("water", 0.0);
    }

    public static double total(List<Map.Entry<String, Double>> group) {
        return group.stream().mapToDouble(Map.Entry::getValue).sum();
    }

    private static List<Map.Entry<String, Double>> group(OreType ore, boolean withMetal) {
        List<Map.Entry<String, Double>> out = new ArrayList<>();
        for (var e : ore.minerals().entrySet()) {
            if (e.getKey().equals("water")) continue;
            boolean metal = io.github.alexlacy.wrought.chem.Mineral.get(e.getKey()).elements().containsKey(ore.metal().symbol());
            if (metal == withMetal) out.add(e);
        }
        out.sort(Map.Entry.<String, Double>comparingByValue().reversed());
        return out;
    }

    /** Lang key for an element's name, such as {@code element.wrought.fe} for "Iron". */
    public static String elementKey(String symbol) {
        return "element.wrought." + symbol.toLowerCase(Locale.ROOT);
    }

    /** The tooltip's second line with symbols, for logs: "Fe 59.5% · Mn 0.30%". The tooltip shows element names. */
    public static String line(OreType ore) {
        StringBuilder sb = new StringBuilder(ore.metal().symbol()).append(' ').append(percent(ore.metalShare()));
        for (var e : notableTraces(ore)) sb.append(" · ").append(e.getKey()).append(' ').append(percent(e.getValue()));
        return sb.toString();
    }

    /** 10% and up as whole numbers, 1% to 10% to one decimal, under 1% to two decimals. */
    public static String percent(double fraction) {
        double p = fraction * 100;
        String f = p >= 9.95 ? "%.0f%%" : p >= 0.995 ? "%.1f%%" : "%.2f%%";
        return String.format(Locale.ROOT, f, p);
    }
}
