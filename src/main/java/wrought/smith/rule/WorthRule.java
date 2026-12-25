package wrought.smith.rule;

import java.util.ArrayList;
import java.util.List;

/**
 * A metal's worth from its whole makeup, and the blow budget from the makeup: a port of the reference
 * {@code first-iron-whole/reference/worth_rule.py} (version 3), which it must match exactly.
 * {@code src/test/resources/anvil_m1_fixtures.json} holds the reference's outputs for 15 metals. With carbon alone,
 * hardness, toughness, level, uses, speed, label and the burn and spark heats are the burn build's
 * ({@link MetalWorth}). The numbers belong to Balance.
 */
public final class WorthRule {
    private WorthRule() {}

    static final double FERRITE_HV0 = 100.0, PEARLITE_HV = 260.0, CEMENTITE_HV = 800.0;
    static final double FERRITE_C = 0.02, CEMENTITE_C = 6.67;
    /** Ferrite hardening per weight percent. */
    static final double ADD_SI = 25.0, ADD_MN = 10.0, ADD_P = 200.0;
    static final double TOUGH_FROM_HV = 200.0, TOUGH_PER_HV = 1000.0, TOUGH_NETWORK = 2.0;
    /** Toughness lost per percent of phosphorus over the free amount, and per percent of free sulfur. */
    static final double TOUGH_P = 0.70, P_FREE = 0.10, TOUGH_S = 2.0, S_FREE = 0.01;
    static final double LEVEL_STONE_HV = 90.0, LEVEL_IRON_HV = 170.0, LEVEL_DIAMOND_HV = 700.0;
    static final double USES_BASE = 30.0, USES_K = 1800.0, USES_HV = 600.0, USES_POW = 1.2;
    static final double SPEED_BASE = 2.0, SPEED_K = 4.0, SPEED_HV = 181.0, SPEED_POW = 0.26;
    static final double DENS = Math.pow(8.9 / 7.85, 0.3);
    static final double ATTACK_TOUGH_POW = 0.25;
    static final double LABEL_MILD_C = 0.12, LABEL_STEEL_C = 0.35, LABEL_HARD_C = 0.70, LABEL_BRITTLE = 0.05;
    /** "Phosphoric" goes in front of the name from this much phosphorus (%). */
    public static final double LABEL_P = 0.30;
    /** Struck under 550 + this times its free sulfur (°C), a billet crumbles. */
    static final double CRUMBLE_PER_S = 6000.0;
    /** The middle of each glowing state, red to white (°C). */
    static final double[] STATE_MID = {675.0, 975.0, 1225.0, 1350.0};
    /** Where the reference soft iron starts to melt (°C), and what one blow moves in it, red to white. */
    static final double SOFT_REF_TS = 1529.0;
    static final double[] BUDGET_REF = {2.0, 4.0, 6.0, 8.0};
    static final double BUDGET_HV_REF = 110.0, BUDGET_PER_HV = 70.0;
    public static final int BUDGET_MAX = 8;
    /** A piece burns this far under where it starts to melt, sparks this far under that, and welds from this far under its burn heat. */
    public static final int BURN_UNDER = 50, SPARKS_UNDER = 50, WELD_UNDER = 180;

    public static int halfUp(double x) {
        return (int) Math.floor(x + 0.5);
    }

    static double eutectoid(Makeup m) {
        return Math.max(0.25, 0.77 - 0.06 * m.mnPct() - 0.10 * m.siPct());
    }

    static double ferriteHv(Makeup m) {
        double add = ADD_SI * m.siPct();
        add += ADD_MN * m.mnPct();
        add += ADD_P * m.pPct();
        return FERRITE_HV0 + add;
    }

    /** The shares of ferrite, pearlite and cementite. */
    static double[] phases(Makeup m) {
        double c = m.cPct(), ce = eutectoid(m);
        if (c <= ce) {
            double fp = Math.max(0.0, (c - FERRITE_C) / (ce - FERRITE_C));
            return new double[] {1.0 - fp, fp, 0.0};
        }
        double fc = (c - ce) / (CEMENTITE_C - ce);
        return new double[] {0.0, 1.0 - fc, fc};
    }

    /** Pearlite is mostly ferrite, so what hardens the ferrite hardens the pearlite by the ferrite's share of it. */
    static double pearliteHv(Makeup m) {
        double share = (CEMENTITE_C - eutectoid(m)) / (CEMENTITE_C - FERRITE_C);
        return PEARLITE_HV + share * (ferriteHv(m) - FERRITE_HV0);
    }

    /** Hardness in HV, as forged. */
    public static double hardness(Makeup m) {
        double[] f = phases(m);
        return f[0] * ferriteHv(m) + f[1] * pearliteHv(m) + f[2] * CEMENTITE_HV;
    }

    /** Sulfur that manganese has not tied up, in percent. */
    public static double freeSulfur(Makeup m) {
        return Math.max(0.0, m.sPct() - m.mnPct() / 8.0 - S_FREE);
    }

    public static double toughness(Makeup m) {
        double hv = hardness(m), fc = phases(m)[2];
        double t = 1.0 - Math.max(hv - TOUGH_FROM_HV, 0.0) / TOUGH_PER_HV - TOUGH_NETWORK * fc;
        t -= TOUGH_P * Math.max(0.0, m.pPct() - P_FREE) + TOUGH_S * freeSulfur(m);
        return Math.max(0.05, t);
    }

    public static MetalWorth.Level level(Makeup m) {
        double hv = hardness(m);
        return hv >= LEVEL_DIAMOND_HV ? MetalWorth.Level.DIAMOND : hv >= LEVEL_IRON_HV ? MetalWorth.Level.IRON
                : hv >= LEVEL_STONE_HV ? MetalWorth.Level.STONE : MetalWorth.Level.WOOD;
    }

    /** The hardness the level above this one starts at, or 0 for the top level. */
    public static double hardnessFor(MetalWorth.Level level) {
        return switch (level) {
            case WOOD -> 0;
            case STONE -> LEVEL_STONE_HV;
            case IRON -> LEVEL_IRON_HV;
            case DIAMOND -> LEVEL_DIAMOND_HV;
        };
    }

    /** Uses of a Fine pick with a plain skin. */
    public static int uses(Makeup m) {
        double t = toughness(m);
        return halfUp(USES_BASE + USES_K * Math.pow(t, 2) * Math.pow(hardness(m) / USES_HV, USES_POW));
    }

    /** Mining speed (vanilla iron is 6, diamond 8). */
    public static double speed(Makeup m) {
        return (SPEED_BASE + SPEED_K * Math.pow(hardness(m) / SPEED_HV, SPEED_POW)) * DENS;
    }

    /** Mining speed in tenths, as a whole number. */
    public static int speedTenths(Makeup m) {
        return halfUp(10.0 * speed(m));
    }

    /** The damage a tool of this metal adds: vanilla's 1, 2 and 3 at stone, iron and diamond speed, less for a brittle edge. */
    public static double attackBonus(Makeup m) {
        return (speed(m) - 2.0) / 2.0 * Math.pow(toughness(m), ATTACK_TOUGH_POW);
    }

    /** Where the metal starts to melt (°C). */
    public static double solidus(Makeup m) {
        double c = m.cPct(), cmax = 2.11 - 0.1 * m.siPct(), teut = 1148 + 4 * m.siPct() - 3 * m.mnPct();
        if (c >= cmax) return teut;
        return 1538 - (1538 - teut) * c / cmax - 2 * (7.6 * m.siPct() + 4.9 * m.mnPct() + 34.4 * m.pPct() + 38 * m.sPct());
    }

    /** The heat at which a piece burns in the fire. */
    public static int burnC(Makeup m) {
        return halfUp(solidus(m) - BURN_UNDER);
    }

    /** The heat from which it throws warning sparks. */
    public static int sparksC(Makeup m) {
        return burnC(m) - SPARKS_UNDER;
    }

    /** The heat from which it glistens and welds. */
    public static int weldC(Makeup m) {
        return burnC(m) - WELD_UNDER;
    }

    /** A billet struck in a glowing state that starts under this heat crumbles; 0 for metal with no free sulfur. */
    public static double crumbleC(Makeup m) {
        double fs = freeSulfur(m);
        return fs > 0 ? 550.0 + CRUMBLE_PER_S * fs : 0.0;
    }

    private static double base(double theta) {
        double[] ref = new double[4];
        for (int i = 0; i < 4; i++) ref[i] = (STATE_MID[i] + 273.0) / (SOFT_REF_TS + 273.0);
        if (theta <= ref[0]) return Math.max(0.0, BUDGET_REF[0] - (ref[0] - theta) / (ref[1] - ref[0]) * (BUDGET_REF[1] - BUDGET_REF[0]));
        for (int i = 0; i < 3; i++)
            if (theta <= ref[i + 1]) return BUDGET_REF[i] + (theta - ref[i]) / (ref[i + 1] - ref[i]) * (BUDGET_REF[i + 1] - BUDGET_REF[i]);
        return BUDGET_REF[3];
    }

    /** Units one blow may move at each heat state, dark to white. Dark is always 0. */
    public static int[] budget(Makeup m) {
        double ts = solidus(m), hv = hardness(m);
        int[] out = new int[HeatState.values().length];
        for (int i = 0; i < 4; i++) {
            double theta = (STATE_MID[i] + 273.0) / (ts + 273.0);
            int b = halfUp(base(theta) - (hv - BUDGET_HV_REF) / BUDGET_PER_HV);
            out[i + 1] = Math.max(0, Math.min(BUDGET_MAX, b));
        }
        return out;
    }

    /** Heat states at which a blow moves nothing in this metal. Dark is always one. A stiff state is a dead blow, not a cold one. */
    public static List<HeatState> stiffStates(Makeup m) {
        int[] b = budget(m);
        List<HeatState> out = new ArrayList<>();
        for (HeatState s : HeatState.values()) if (b[s.ordinal()] == 0) out.add(s);
        return out;
    }

    /** Glowing states at which a blow crumbles a billet of this metal: those that start under its crumble heat. Never dark, never white. */
    public static List<HeatState> crumbleStates(Makeup m) {
        double tc = crumbleC(m);
        List<HeatState> out = new ArrayList<>();
        for (HeatState s : new HeatState[] {HeatState.RED, HeatState.ORANGE, HeatState.YELLOW}) if (tc > s.fromC) out.add(s);
        return out;
    }

    public static MetalWorth.Label carbonLabel(Makeup m) {
        double c = m.cPct();
        if (TOUGH_NETWORK * phases(m)[2] >= LABEL_BRITTLE) return MetalWorth.Label.BRITTLE_STEEL;
        return c < LABEL_MILD_C ? MetalWorth.Label.SOFT_IRON : c < LABEL_STEEL_C ? MetalWorth.Label.MILD_STEEL
                : c < LABEL_HARD_C ? MetalWorth.Label.STEEL : MetalWorth.Label.HARD_STEEL;
    }

    /** Whether the name carries "sulfurous": the metal has free sulfur, which is exactly when it crumbles at red heat. */
    public static boolean sulfurous(Makeup m) {
        return freeSulfur(m) > 0;
    }

    public static boolean phosphoric(Makeup m) {
        return m.pPct() >= LABEL_P;
    }

    /** The metal's name in the reference's words: "phosphoric iron", "sulfurous steel". A label only. */
    public static String label(Makeup m) {
        String base = carbonLabel(m).key().replace('_', ' ');
        StringBuilder pre = new StringBuilder();
        if (sulfurous(m)) pre.append("sulfurous ");
        if (phosphoric(m)) pre.append("phosphoric ");
        if (pre.length() > 0 && base.equals("soft iron")) base = "iron";
        return pre + base;
    }
}
