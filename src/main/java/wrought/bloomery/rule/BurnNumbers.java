package wrought.bloomery.rule;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Every number of the live burn and of what a metal is worth, read from one file
 * ({@code data/wrought/wrought/burn.json}), so Balance can change one without a code change. Minecraft-free. The names
 * are the reference's ({@code burn_rule.py}) in lower case; the spec's section 10 says what each one moves.
 */
public final class BurnNumbers {
    /** The file as shipped in the mod. A datapack's copy replaces it on the server and is sent to each client. */
    public static final BurnNumbers SHIPPED = parse(shipped());

    /** The text this was read from, sent to clients as it is. */
    public final String json;

    public final int breathSteps, shaftRoom, lightCharcoal, rampSteps, drawSteps, smeltSteps, sparkMinUnits, bloomCap, bloomFull, bloomSlag, pickMark, pickLeast, chokeDeathSteps, gutterSteps, leanUnits, gutterWarnSteps, riseHoldSteps, stallSteps, nuggetUnits, ranToldUnits, stepTicks;
    public final double charcoalSpread, bedS, oreDraw, fireS, flameStarved, flameSteel, flameRich, carbonUpS, slagHalfG, slagWarnG, carbonDownS, solidusC, liquidusC, drainS, dripUnitsS, unitG, slagUnitG, poolFullG, tapMinG, slagTapped, deadBed, slaggy, riseGain, riseSlack, ferriteHv, pearliteHv, cementiteHv, ferriteC, eutectoidC, cementiteC, toughFromHv, toughPerHv, toughNetwork, levelStoneHv, levelIronHv, levelDiamondHv, usesBase, usesK, usesHv, usesPow, speedBase, speedK, speedHv, speedPow, densityRef, densityIron, densityPow, labelMildC, labelSteelC, labelHardC, labelBrittle, solidusPureC, solidusEutecticC, solidusCmax, burnUnderSolidus, sparksUnderBurn;
    /** Seconds one step stands for: the game steps the burn every {@link #stepTicks} ticks. */
    public final double dt;
    /** The fire's richness at an empty bed and at the richest. */
    public final double cMin, cMax;
    /** The bed (pieces of charcoal) against the fire's richness: straight lines between these knots. */
    public final double[][] bedKnots;
    /** Grams of pooled slag at which the slag line shows, stands at its half mark and brims. */
    public final double[] poolLooksG;
    /** Carbon (%) from which a bloom throws a few, steady and bursting sparks. */
    public final double[] sparkC;
    /** The hardness of the three anvil anchors, and what a blow may move at each, by heat state from red to white. */
    public final double[] anvilAnchorsHv;
    public final int[][] anvilBudget;

    private BurnNumbers(String text) {
        json = text;
        JsonObject o = JsonParser.parseString(text).getAsJsonObject();
        JsonObject n = o.getAsJsonObject("numbers");
        breathSteps = i(n, "breath_steps");
        shaftRoom = i(n, "shaft_room");
        lightCharcoal = i(n, "light_charcoal");
        rampSteps = i(n, "ramp_steps");
        drawSteps = i(n, "draw_steps");
        smeltSteps = i(n, "smelt_steps");
        sparkMinUnits = i(n, "spark_min_units");
        bloomCap = i(n, "bloom_cap");
        bloomFull = i(n, "bloom_full");
        bloomSlag = i(n, "bloom_slag");
        pickMark = i(n, "pick_mark");
        pickLeast = i(n, "pick_least");
        chokeDeathSteps = i(n, "choke_death_steps");
        gutterSteps = i(n, "gutter_steps");
        leanUnits = i(n, "lean_units");
        gutterWarnSteps = i(n, "gutter_warn_steps");
        riseHoldSteps = i(n, "rise_hold_steps");
        stallSteps = i(n, "stall_steps");
        nuggetUnits = i(n, "nugget_units");
        ranToldUnits = i(n, "ran_told_units");
        stepTicks = i(n, "step_ticks");
        charcoalSpread = d(n, "charcoal_spread");
        bedS = d(n, "bed_s");
        oreDraw = d(n, "ore_draw");
        fireS = d(n, "fire_s");
        flameStarved = d(n, "flame_starved");
        flameSteel = d(n, "flame_steel");
        flameRich = d(n, "flame_rich");
        carbonUpS = d(n, "carbon_up_s");
        slagHalfG = d(n, "slag_half_g");
        slagWarnG = d(n, "slag_warn_g");
        carbonDownS = d(n, "carbon_down_s");
        solidusC = d(n, "solidus_c");
        liquidusC = d(n, "liquidus_c");
        drainS = d(n, "drain_s");
        dripUnitsS = d(n, "drip_units_s");
        unitG = d(n, "unit_g");
        slagUnitG = d(n, "slag_unit_g");
        poolFullG = d(n, "pool_full_g");
        tapMinG = d(n, "tap_min_g");
        slagTapped = d(n, "slag_tapped");
        deadBed = d(n, "dead_bed");
        slaggy = d(n, "slaggy");
        riseGain = d(n, "rise_gain");
        riseSlack = d(n, "rise_slack");
        ferriteHv = d(n, "ferrite_hv");
        pearliteHv = d(n, "pearlite_hv");
        cementiteHv = d(n, "cementite_hv");
        ferriteC = d(n, "ferrite_c");
        eutectoidC = d(n, "eutectoid_c");
        cementiteC = d(n, "cementite_c");
        toughFromHv = d(n, "tough_from_hv");
        toughPerHv = d(n, "tough_per_hv");
        toughNetwork = d(n, "tough_network");
        levelStoneHv = d(n, "level_stone_hv");
        levelIronHv = d(n, "level_iron_hv");
        levelDiamondHv = d(n, "level_diamond_hv");
        usesBase = d(n, "uses_base");
        usesK = d(n, "uses_k");
        usesHv = d(n, "uses_hv");
        usesPow = d(n, "uses_pow");
        speedBase = d(n, "speed_base");
        speedK = d(n, "speed_k");
        speedHv = d(n, "speed_hv");
        speedPow = d(n, "speed_pow");
        densityRef = d(n, "density_ref");
        densityIron = d(n, "density_iron");
        densityPow = d(n, "density_pow");
        labelMildC = d(n, "label_mild_c");
        labelSteelC = d(n, "label_steel_c");
        labelHardC = d(n, "label_hard_c");
        labelBrittle = d(n, "label_brittle");
        solidusPureC = d(n, "solidus_pure_c");
        solidusEutecticC = d(n, "solidus_eutectic_c");
        solidusCmax = d(n, "solidus_cmax");
        burnUnderSolidus = d(n, "burn_under_solidus");
        sparksUnderBurn = d(n, "sparks_under_burn");
        if (stepTicks < 1) throw new IllegalArgumentException("burn.json: step_ticks must be 1 or more");
        dt = stepTicks / 20.0;
        JsonArray knots = o.getAsJsonArray("bed_knots");
        if (knots == null || knots.size() < 2) throw new IllegalArgumentException("burn.json: bed_knots needs at least two knots");
        bedKnots = new double[knots.size()][];
        for (int k = 0; k < bedKnots.length; k++) bedKnots[k] = array(knots.get(k).getAsJsonArray(), 2, "a bed knot");
        cMin = bedKnots[0][1];
        cMax = bedKnots[bedKnots.length - 1][1];
        poolLooksG = array(o.getAsJsonArray("pool_looks_g"), 3, "pool_looks_g");
        sparkC = array(o.getAsJsonArray("spark_c"), 3, "spark_c");
        anvilAnchorsHv = array(o.getAsJsonArray("anvil_anchors_hv"), 3, "anvil_anchors_hv");
        JsonObject budget = o.getAsJsonObject("anvil_budget");
        String[] states = {"red", "orange", "yellow", "white"};
        anvilBudget = new int[states.length][];
        for (int s = 0; s < states.length; s++) {
            double[] row = array(budget == null ? null : budget.getAsJsonArray(states[s]), 3, "anvil_budget." + states[s]);
            anvilBudget[s] = new int[] {(int) row[0], (int) row[1], (int) row[2]};
        }
    }

    /** Reads the file's text. Throws with the missing or bad key when it cannot. */
    public static BurnNumbers parse(String text) {
        try {
            return new BurnNumbers(text);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("burn.json cannot be read: " + e, e);
        }
    }

    private static String shipped() {
        try (InputStream in = BurnNumbers.class.getResourceAsStream("/data/wrought/wrought/burn.json")) {
            if (in == null) throw new IllegalStateException("data/wrought/wrought/burn.json is missing");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static double d(JsonObject o, String key) {
        if (o == null || !o.has(key)) throw new IllegalArgumentException("burn.json: missing " + key);
        return o.get(key).getAsDouble();
    }

    private static int i(JsonObject o, String key) {
        return (int) Math.round(d(o, key));
    }

    private static double[] array(JsonArray a, int size, String what) {
        if (a == null || a.size() != size) throw new IllegalArgumentException("burn.json: " + what + " needs " + size + " entries");
        double[] out = new double[size];
        for (int n = 0; n < size; n++) out[n] = a.get(n).getAsDouble();
        return out;
    }

    // ---- the small formulas that only read numbers -------------------------------------------------------------

    /** Rounds half up, as the reference does: never half-even, and right for a negative. */
    public static int halfUp(double x) {
        return (int) Math.floor(x + 0.5);
    }

    /** Two decimals, rounded half up. */
    public static double r2(double x) {
        return Math.floor(x * 100.0 + 0.5) / 100.0;
    }

    /** The fire's richness (the whole-charge rule's charcoal per ore) that this much charcoal bed gives. */
    public double bedRichness(double bed) {
        double[][] k = bedKnots;
        if (bed <= k[0][0]) return k[0][1];
        for (int n = 0; n + 1 < k.length; n++)
            if (bed <= k[n + 1][0]) return k[n][1] + (bed - k[n][0]) / (k[n + 1][0] - k[n][0]) * (k[n + 1][1] - k[n][1]);
        return k[k.length - 1][1];
    }

    /** Sparks off a bloom of this carbon (%): 0 none, 1 a few, 2 steady, 3 bursting. */
    public int sparkLevel(double carbon) {
        int n = 0;
        for (double edge : sparkC) if (carbon >= edge) n++;
        return n;
    }
}
