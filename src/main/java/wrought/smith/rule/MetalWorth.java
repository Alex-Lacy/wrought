package wrought.smith.rule;

import wrought.bloomery.rule.BurnNumbers;

/**
 * What a metal is worth, worked out from its makeup (spec section 5): hardness and toughness by the shares of its
 * phases, and the tool's mining level, uses and speed from those two. No name changes any number here. This is iron
 * with carbon, as forged; the reference is the {@code worth} block of {@code burn_rule.py}.
 */
public final class MetalWorth {
    private MetalWorth() {}

    /** The game's mining levels a forged tool can reach, lowest first. */
    public enum Level {
        WOOD, STONE, IRON, DIAMOND;

        public String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** The label of a carbon range. A label only: no stat reads it. */
    public enum Label {
        SOFT_IRON, MILD_STEEL, STEEL, HARD_STEEL, BRITTLE_STEEL;

        public String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** HV of iron with this much carbon (%), as forged: its phases' hardness by their shares. */
    public static double hardness(double carbon, BurnNumbers k) {
        if (carbon <= k.eutectoidC) {
            double fp = Math.max(0.0, (carbon - k.ferriteC) / (k.eutectoidC - k.ferriteC));
            return (1.0 - fp) * k.ferriteHv + fp * k.pearliteHv;
        }
        double fc = (carbon - k.eutectoidC) / (k.cementiteC - k.eutectoidC);
        return (1.0 - fc) * k.pearliteHv + fc * k.cementiteHv;
    }

    public static double toughness(double carbon, BurnNumbers k) {
        double hv = hardness(carbon, k);
        double fc = Math.max(0.0, (carbon - k.eutectoidC) / (k.cementiteC - k.eutectoidC));
        return Math.max(0.05, 1.0 - Math.max(hv - k.toughFromHv, 0.0) / k.toughPerHv - k.toughNetwork * fc);
    }

    public static Level miningLevel(double carbon, BurnNumbers k) {
        return levelAt(hardness(carbon, k), k);
    }

    public static Level levelAt(double hv, BurnNumbers k) {
        return hv >= k.levelDiamondHv ? Level.DIAMOND : hv >= k.levelIronHv ? Level.IRON : hv >= k.levelStoneHv ? Level.STONE : Level.WOOD;
    }

    /** The hardness the level above this one starts at, or 0 for the top level. */
    public static double hardnessFor(Level level, BurnNumbers k) {
        return switch (level) {
            case WOOD -> 0;
            case STONE -> k.levelStoneHv;
            case IRON -> k.levelIronHv;
            case DIAMOND -> k.levelDiamondHv;
        };
    }

    /** Uses of a Fine pick with a plain finish. */
    public static int usesFine(double carbon, BurnNumbers k) {
        double t = toughness(carbon, k);
        return BurnNumbers.halfUp(k.usesBase + k.usesK * Math.pow(t, 2) * Math.pow(hardness(carbon, k) / k.usesHv, k.usesPow));
    }

    /** Mining speed in tenths, as a whole number (vanilla iron is 60, diamond 80). */
    public static int miningSpeedTenths(double carbon, BurnNumbers k) {
        return BurnNumbers.halfUp(10.0 * (k.speedBase + k.speedK * Math.pow(hardness(carbon, k) / k.speedHv, k.speedPow))
                * Math.pow(k.densityRef / k.densityIron, k.densityPow));
    }

    /**
     * The metal's name. Brittle steel is named from the toughness rule, not from a carbon edge: it starts where the
     * cementite network has cost {@code label_brittle} of toughness.
     */
    public static Label label(double carbon, BurnNumbers k) {
        if (k.toughNetwork * Math.max(0.0, (carbon - k.eutectoidC) / (k.cementiteC - k.eutectoidC)) >= k.labelBrittle) return Label.BRITTLE_STEEL;
        return carbon < k.labelMildC ? Label.SOFT_IRON : carbon < k.labelSteelC ? Label.MILD_STEEL : carbon < k.labelHardC ? Label.STEEL : Label.HARD_STEEL;
    }

    /** Where iron with this much carbon starts to melt (deg C). */
    public static double solidusC(double carbon, BurnNumbers k) {
        return k.solidusPureC - (k.solidusPureC - k.solidusEutecticC) * Math.min(carbon, k.solidusCmax) / k.solidusCmax;
    }

    /** The heat at which a piece burns in the fire: a little under where it starts to melt. */
    public static int burnC(double carbon, BurnNumbers k) {
        return BurnNumbers.halfUp(solidusC(carbon, k) - k.burnUnderSolidus);
    }

    /** The heat from which it throws warning sparks in the fire. */
    public static int sparksC(double carbon, BurnNumbers k) {
        return BurnNumbers.halfUp(burnC(carbon, k) - k.sparksUnderBurn);
    }

    /**
     * Units one blow may move at each heat state, dark to white: whole numbers, rounded half up from the line through
     * the hardness anchors, flat outside them. A harder metal moves less under each blow.
     */
    public static int[] budget(double carbon, BurnNumbers k) {
        double hv = hardness(carbon, k);
        int[] out = new int[HeatState.values().length];
        for (int s = 0; s < k.anvilBudget.length; s++) out[s + 1] = BurnNumbers.halfUp(anchor(hv, k.anvilBudget[s], k.anvilAnchorsHv));
        return out;
    }

    private static double anchor(double hv, int[] ys, double[] a) {
        if (hv <= a[0]) return ys[0];
        if (hv >= a[2]) return ys[2];
        int i = hv < a[1] ? 0 : 1;
        return ys[i] + (hv - a[i]) / (a[i + 1] - a[i]) * (ys[i + 1] - ys[i]);
    }
}
