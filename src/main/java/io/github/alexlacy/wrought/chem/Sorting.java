package io.github.alexlacy.wrought.chem;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Sorting raw ore by hand into pieces: the same rule for every ore, using only its own assay. Minecraft-free.
 * <ol>
 *   <li>Metal minerals (those containing the ore's metal) are kept whole.</li>
 *   <li>Plain rock is sorted out at a share rolled once per piece: the base share plus or minus the spread.</li>
 *   <li>Accessory minerals are sorted out at the same share, then what remains of each is multiplied by its own impurity factor (log-uniform), as is
 *       each trace element.</li>
 *   <li>Free water is kept.</li>
 *   <li>Everything is normalised to sum to 1 again. A piece holds exactly 1 ingot of metal, so a leaner piece is
 *       simply heavier ({@link #massPerIngot}).</li>
 * </ol>
 */
public final class Sorting {
    private Sorting() {}

    /** One sorted piece's assay: mineral and trace element mass fractions summing to 1. */
    public record Piece(Map<String, Double> minerals, Map<String, Double> traces) {}

    /** What one sort leaves behind. */
    public enum Waste { COBBLESTONE, SAND, CLAY_BALL }

    public static Piece roll(String metal, Map<String, Double> minerals, Map<String, Double> traces, RandomGenerator random, SortingConfig config) {
        double removed = clamp(config.rockRemoved() + (random.nextDouble() * 2 - 1) * config.rockRemovedSpread());
        Map<String, Double> m = new LinkedHashMap<>();
        double total = 0;
        for (var e : minerals.entrySet()) {
            Mineral mineral = Mineral.get(e.getKey());
            double share = e.getValue();
            if (e.getKey().equals(Mineral.WATER) || mineral.contains(metal)) {
                // kept whole
            } else if (mineral.plainRock()) {
                share *= 1 - removed;
            } else {
                share *= (1 - removed) * impurity(random, config);
            }
            m.put(e.getKey(), share);
            total += share;
        }
        Map<String, Double> t = new LinkedHashMap<>();
        for (var e : traces.entrySet()) {
            double share = e.getValue() * impurity(random, config);
            t.put(e.getKey(), share);
            total += share;
        }
        final double sum = total;
        m.replaceAll((k, v) -> v / sum);
        t.replaceAll((k, v) -> v / sum);
        return new Piece(Collections.unmodifiableMap(m), Collections.unmodifiableMap(t));
    }

    /**
     * A factor from impurityMin to impurityMax, uniform on a log scale: at the start values 2^u with u uniform in
     * [-1, 1], so x0.5 to x2 with a median of x1, and halving is as likely as doubling.
     */
    static double impurity(RandomGenerator random, SortingConfig config) {
        double a = Math.log(config.impurityMin()), b = Math.log(config.impurityMax());
        if (!(b > a)) return config.impurityMin();
        return Math.exp(a + random.nextDouble() * (b - a));
    }

    /** How many pieces this sort gives. */
    public static int pieceCount(RandomGenerator random, SortingConfig config) {
        return config.pieces() + (random.nextDouble() < config.extraPieceChance() ? 1 : 0);
    }

    /** The piece's mass for its 1 ingot of metal, in ingots of metal: 1 over the metal's share. */
    public static double massPerIngot(String metal, Map<String, Double> elements) {
        return 1 / elements.getOrDefault(metal, Double.NaN);
    }

    /** Sand from sand ores, a clay ball where kaolinite is most of the plain rock, else cobblestone. */
    public static Waste waste(boolean sand, Map<String, Double> minerals) {
        if (sand) return Waste.SAND;
        String most = null;
        double best = 0;
        for (var e : minerals.entrySet()) {
            Mineral mineral = Mineral.get(e.getKey());
            if (mineral != null && mineral.plainRock() && e.getValue() > best) {
                best = e.getValue();
                most = e.getKey();
            }
        }
        return "kaolinite".equals(most) ? Waste.CLAY_BALL : Waste.COBBLESTONE;
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
