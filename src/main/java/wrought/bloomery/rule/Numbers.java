package wrought.bloomery.rule;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Every number of First iron, read from one file ({@code data/wrought/wrought/first_iron.json}), so Balance can change
 * one without a code change. Minecraft-free: the smelt's worker and the unit tests read it as it is. The names follow
 * the file's groups; the spec's section 17 says what each one moves.
 */
public final class Numbers {
    /** The file as shipped in the mod. A datapack's copy replaces it on the server and is sent to each client. */
    public static final Numbers SHIPPED = parse(shipped());

    /**
     * One metal kind's row of the anvil table: units a blow may move by heat state, the states struck as dark, its
     * heats, and what a Fine tool of each pattern lasts.
     */
    public record Kind(int[] budget, Set<String> coldStates, double sparksC, double burnC, Map<String, Integer> fine) {}

    /** The text this was read from, sent to clients as it is. */
    public final String json;

    public final double fireA, fireB, flameStarved, flameRich, dripsShare, charKgPerOre, gasMinRatio, gasFullRatio;
    /** Grams of scrap metal that count as one ore piece in the charcoal ratio. */
    public final double scrapPieceG;
    public final double zoneC, zoneHours, tauFullHours, tauRefC, tauEaKj, porosityRef, porosityBase, porosityOther, porosityMax;
    public final Map<String, Double> mineralFactor, porosityInitial;
    public final Set<String> rock;
    public final double hearthC, solveMol;
    public final int carbonStarts;
    /** The retries of the open solve: starting points, and the factor on the gas ratio. */
    public final List<double[]> ladder;
    public final double carbonAt2, carbonDoubling, feoNeutral, feoHalving, carbonMin, carbonMax;
    public final double roastC, roastHours;
    public final int roastStepTicks, roastMax;
    public final double oreG, unitG;
    public final int bloomFull, bloomMerge;
    public final double[] slagBounds, slagPerMetal;
    public final double gritCap;
    public final double softMaxC, steelyMaxC, phosphoricP, coldShortP, sulfurousMatte;
    public final double sulfideShare, paleFeo, runnyVisc, stiffVisc, beadsShare, lumpsShare;
    public final double traitSulfur, traitFlinty, traitFluxing, traitTight, traitDense, traitManganese, traitPhosphorus;
    public final double whyLean, whyUnreduced, whyRan;
    public final int heatSeconds, measureSeconds, shaftRoom, smeltLimit, settleSeconds;
    public final double bloomC, doorCoolingSeconds;
    public final int slagGlowSeconds, packingSticks, packingWheat, logKept;
    public final Map<String, Kind> kinds;
    public final Map<String, Integer> traitEighths;
    public final Set<String> hotShortStates;
    public final int hotShortLoss;
    /** The ore type of raw iron that carries none. */
    public final String defaultOre;

    private Numbers(String text) {
        json = text;
        JsonObject o = JsonParser.parseString(text).getAsJsonObject();
        JsonObject fire = o.getAsJsonObject("fire"), red = o.getAsJsonObject("reduction"), solve = o.getAsJsonObject("solve");
        JsonObject carbon = o.getAsJsonObject("carbon"), roast = o.getAsJsonObject("roast"), size = o.getAsJsonObject("size");
        JsonObject inBloom = o.getAsJsonObject("slag_in_bloom"), kind = o.getAsJsonObject("kinds"), traits = o.getAsJsonObject("traits");
        JsonObject block = o.getAsJsonObject("slag_block"), ore = o.getAsJsonObject("ore_traits"), why = o.getAsJsonObject("why");
        JsonObject burn = o.getAsJsonObject("burn"), opening = o.getAsJsonObject("opening"), anvil = o.getAsJsonObject("anvil");
        fireA = d(fire, "gas_ratio_zero");
        fireB = d(fire, "gas_ratio_fall");
        flameStarved = d(fire, "flame_starved");
        flameRich = d(fire, "flame_rich");
        dripsShare = d(fire, "drips_share");
        charKgPerOre = d(fire, "charcoal_kg_per_ore");
        gasMinRatio = d(fire, "gas_min_ratio");
        gasFullRatio = d(fire, "gas_full_ratio");
        scrapPieceG = d(fire, "scrap_piece_g");
        zoneC = d(red, "zone_c");
        zoneHours = d(red, "zone_hours");
        tauFullHours = d(red, "tau_full_hours");
        tauRefC = d(red, "tau_ref_c");
        tauEaKj = d(red, "tau_ea_kj");
        porosityRef = d(red, "porosity_ref");
        porosityBase = d(red, "porosity_base");
        mineralFactor = doubles(red.getAsJsonObject("mineral_factor"));
        rock = strings(red.getAsJsonArray("rock"));
        JsonObject pores = red.getAsJsonObject("porosity");
        porosityInitial = doubles(pores.getAsJsonObject("initial"));
        porosityOther = d(pores, "other_initial");
        porosityMax = d(pores, "max");
        hearthC = d(solve, "hearth_c");
        solveMol = d(solve, "solve_mol");
        carbonStarts = i(solve, "carbon_starts");
        List<double[]> steps = new ArrayList<>();
        for (JsonElement e : solve.getAsJsonArray("ladder")) steps.add(new double[] {e.getAsJsonArray().get(0).getAsDouble(), e.getAsJsonArray().get(1).getAsDouble()});
        if (steps.isEmpty()) throw new IllegalArgumentException("first_iron.json: the ladder needs at least one step");
        ladder = Collections.unmodifiableList(steps);
        carbonAt2 = d(carbon, "at_2");
        carbonDoubling = d(carbon, "doubling");
        feoNeutral = d(carbon, "feo_neutral");
        feoHalving = d(carbon, "feo_halving");
        carbonMin = d(carbon, "min");
        carbonMax = d(carbon, "max");
        roastC = d(roast, "temp_c");
        roastHours = d(roast, "hours");
        roastStepTicks = i(roast, "step_ticks");
        roastMax = i(roast, "max_steps");
        oreG = d(size, "ore_g");
        unitG = d(size, "unit_g");
        bloomFull = i(size, "bloom_full");
        bloomMerge = i(size, "bloom_merge");
        slagBounds = array(inBloom.getAsJsonArray("viscosity_bounds"));
        slagPerMetal = array(inBloom.getAsJsonArray("slag_per_metal"));
        if (slagPerMetal.length != slagBounds.length + 1) throw new IllegalArgumentException("first_iron.json: slag_per_metal needs one more entry than viscosity_bounds");
        gritCap = d(inBloom, "grit_cap");
        softMaxC = d(kind, "soft_max_c");
        steelyMaxC = d(kind, "steely_max_c");
        phosphoricP = d(traits, "phosphoric_p");
        coldShortP = d(traits, "cold_short_p");
        sulfurousMatte = d(traits, "sulfurous_matte");
        sulfideShare = d(block, "sulfide_share");
        paleFeo = d(block, "pale_feo");
        runnyVisc = d(block, "runny_visc");
        stiffVisc = d(block, "stiff_visc");
        beadsShare = d(block, "beads_share");
        lumpsShare = d(block, "lumps_share");
        traitSulfur = d(ore, "sulfur");
        traitFlinty = d(ore, "flinty");
        traitFluxing = d(ore, "fluxing");
        traitTight = d(ore, "tight");
        traitDense = d(ore, "dense");
        traitManganese = d(ore, "manganese");
        traitPhosphorus = d(ore, "phosphorus");
        whyLean = d(why, "lean");
        whyUnreduced = d(why, "unreduced");
        whyRan = d(why, "ran");
        heatSeconds = i(burn, "heat_seconds");
        measureSeconds = i(burn, "measure_seconds");
        shaftRoom = i(burn, "shaft_room");
        smeltLimit = i(burn, "smelt_limit");
        settleSeconds = i(burn, "settle_seconds");
        bloomC = d(opening, "bloom_c");
        doorCoolingSeconds = d(opening, "door_cooling_seconds");
        slagGlowSeconds = i(opening, "slag_glow_seconds");
        packingSticks = i(o.getAsJsonObject("packing"), "sticks");
        packingWheat = i(o.getAsJsonObject("packing"), "wheat");
        logKept = i(o.getAsJsonObject("log"), "kept");
        Map<String, Kind> ks = new LinkedHashMap<>();
        for (var e : anvil.getAsJsonObject("kinds").entrySet()) {
            JsonObject k = e.getValue().getAsJsonObject();
            double[] b = array(k.getAsJsonArray("budget"));
            if (b.length != 5) throw new IllegalArgumentException("first_iron.json: a kind's budget has five entries, dark to white");
            int[] budget = new int[5];
            for (int n = 0; n < 5; n++) budget[n] = (int) b[n];
            Map<String, Integer> fine = new LinkedHashMap<>();
            doubles(k.getAsJsonObject("fine")).forEach((pattern, v) -> fine.put(pattern, v.intValue()));
            ks.put(e.getKey(), new Kind(budget, strings(k.getAsJsonArray("cold_states")), d(k, "sparks_c"), d(k, "burn_c"), Collections.unmodifiableMap(fine)));
        }
        kinds = Collections.unmodifiableMap(ks);
        Map<String, Integer> eighths = new LinkedHashMap<>();
        doubles(anvil.getAsJsonObject("trait_eighths")).forEach((k, v) -> eighths.put(k, v.intValue()));
        traitEighths = Collections.unmodifiableMap(eighths);
        hotShortStates = strings(anvil.getAsJsonArray("hot_short_states"));
        hotShortLoss = i(anvil, "hot_short_loss");
        JsonObject oreGroup = o.has("ore") ? o.getAsJsonObject("ore") : null;
        defaultOre = oreGroup != null && oreGroup.has("default_iron") ? oreGroup.get("default_iron").getAsString() : "wrought:clean_hematite";
    }

    /** Reads the file's text. Throws with the missing or bad key when it cannot. */
    public static Numbers parse(String text) {
        try {
            return new Numbers(text);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("first_iron.json cannot be read: " + e, e);
        }
    }

    private static String shipped() {
        try (InputStream in = Numbers.class.getResourceAsStream("/data/wrought/wrought/first_iron.json")) {
            if (in == null) throw new IllegalStateException("data/wrought/wrought/first_iron.json is missing");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static double d(JsonObject o, String key) {
        if (o == null || !o.has(key)) throw new IllegalArgumentException("first_iron.json: missing " + key);
        return o.get(key).getAsDouble();
    }

    private static int i(JsonObject o, String key) {
        return (int) Math.round(d(o, key));
    }

    private static double[] array(JsonArray a) {
        double[] out = new double[a.size()];
        for (int n = 0; n < out.length; n++) out[n] = a.get(n).getAsDouble();
        return out;
    }

    private static Map<String, Double> doubles(JsonObject o) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (var e : o.entrySet()) out.put(e.getKey(), e.getValue().getAsDouble());
        return Collections.unmodifiableMap(out);
    }

    private static Set<String> strings(JsonArray a) {
        Set<String> out = new TreeSet<>();
        for (JsonElement e : a) out.add(e.getAsString());
        return Collections.unmodifiableSet(out);
    }

    // ---- the small formulas that only read numbers -------------------------------------------------------------

    /** Step 1, the fire: the CO2/CO the charge sees at {@code c} charcoal per ore. */
    public double fireRatio(double c) {
        return fireA * Math.exp(-fireB * c);
    }

    /** CO strength of the shaft gas for the reduction step, 0 to 1. */
    public double gasStrength(double c) {
        return Math.max(0.0, Math.min(1.0, (c * charKgPerOre - gasMinRatio) / (gasFullRatio - gasMinRatio)));
    }

    /** Step 4, carbon: weight percent the metal takes up beside a melt of {@code feoPct} iron oxide. */
    public double carbonUptake(double c, double feoPct) {
        double w = carbonAt2 * Math.pow(2.0, carbonDoubling * (c - 2.0)) * Math.pow(2.0, (feoNeutral - feoPct) / feoHalving);
        return Math.max(carbonMin, Math.min(carbonMax, w));
    }

    /** Slag units per metal unit for a slag of this viscosity (Pa s). */
    public double slagShare(double visc) {
        for (int n = 0; n < slagBounds.length; n++) if (visc < slagBounds[n]) return slagPerMetal[n];
        return slagPerMetal[slagPerMetal.length - 1];
    }
}
