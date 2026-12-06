package io.github.alexlacy.wrought.chem;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Turns an assay (mineral and trace element mass fractions) into element mass fractions, and checks that an assay is
 * well formed. Every number is a mass fraction of the whole piece, from 0 to 1. Minecraft-free.
 */
public final class Assay {
    private Assay() {}

    /** Mass fractions must sum to 1 within this. */
    public static final double SUM_TOLERANCE = 0.001;

    /** Element mass fractions: each mineral expanded by its formula, plus the traces. Largest first. */
    public static Map<String, Double> elements(Map<String, Double> minerals, Map<String, Double> traces) {
        Map<String, Double> out = new LinkedHashMap<>();
        minerals.forEach((id, share) -> Mineral.get(id).elements().forEach((el, f) -> out.merge(el, share * f, Double::sum)));
        traces.forEach((el, share) -> out.merge(el, share, Double::sum));
        Map<String, Double> sorted = new LinkedHashMap<>();
        out.entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed()).forEach(e -> sorted.put(e.getKey(), e.getValue()));
        return Collections.unmodifiableMap(sorted);
    }

    /** Why this assay is not valid, or null if it is: unknown minerals or elements, negative shares, or a sum off 1. */
    public static String problem(Map<String, Double> minerals, Map<String, Double> elements, double extra) {
        double sum = extra;
        for (var e : minerals.entrySet()) {
            if (!Mineral.known(e.getKey())) return "unknown mineral '" + e.getKey() + "'";
            if (!(e.getValue() >= 0)) return "negative share for " + e.getKey();
            sum += e.getValue();
        }
        for (var e : elements.entrySet()) {
            if (!Element.known(e.getKey())) return "unknown element '" + e.getKey() + "'";
            if (!(e.getValue() >= 0)) return "negative share for " + e.getKey();
            sum += e.getValue();
        }
        if (Math.abs(sum - 1) > SUM_TOLERANCE) return String.format(java.util.Locale.ROOT, "fractions sum to %.4f, not 1", sum);
        return null;
    }
}
