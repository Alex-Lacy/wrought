package wrought.bloomery.rule;

import static wrought.bloomery.rule.OrePiece.grams;

import wrought.hearth.Thermo;
import wrought.smith.rule.MetalKind;
import wrought.smith.rule.MetalTrait;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/**
 * What the player gets from a smelt: the blooms, the metal's kind and traits, the slag block and its marks, and the
 * log's figures and why lines. Worked out from the chemistry alone ({@link #of}). The reference is
 * {@code bloomery_rule.py} (game, why, split_blooms).
 *
 * @param blooms   each bloom's metal and slag in anvil units, the largest first
 * @param kind     the metal's kind, or null when there is no bloom
 * @param fume     the elements that left as fume, half a gram or more of each
 * @param ironIn   iron charged, in anvil units, scrap included
 * @param ironOut  iron in the blooms
 * @param ironRan  iron that melted and ran
 * @param ironSlag iron left in the slag
 * @param slagPct  the slag block's largest oxides in percent
 * @param metalPct the bloom's elements in percent, to two places, those of 0.01 or more
 * @param why      one or two why lines
 */
public record Outcome(List<Bloom> blooms, MetalKind kind, List<MetalTrait> traits, SlagKind slag, boolean beads, boolean lumps,
                      List<String> fume, boolean whiteFume, Flame flame, int ironIn, int ironOut, int ironRan, int ironSlag,
                      Map<String, Integer> slagPct, Map<String, Double> metalPct, List<Why> why) {
    public record Bloom(int metal, int slag) {}

    /** What stands at the shaft top while it burns. It tells the fire, not the result. */
    public enum Flame {
        STARVED, REDUCING, RICH;

        public static Flame of(double charcoalPerOre, Numbers k) {
            return charcoalPerOre < k.flameStarved ? STARVED : charcoalPerOre > k.flameRich ? RICH : REDUCING;
        }

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** The slag block's kind. Sinter is the accident and is not taught. */
    public enum SlagKind {
        SULFIDE, PALE, BLACK, STONY, BLISTERED, SINTER;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** The log's why lines, in the order they are tried. */
    public enum Why {
        SINTERED, SULFUR, NO_PIT, ALL_TO_SLAG, RAN, PART_RAN, SOME_SULFUR, LEAN, LEAN_FLUX, UNREDUCED, STIFF_SLAG, COLD_SHORT, STEELY, SOUND;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Whether this much of the charged iron melting is worth the drips: the warning before the door is opened. */
    public static boolean drips(Smelt.Chem o, Numbers k) {
        return o.castShare() >= k.dripsShare;
    }

    /** Cells of the anvil grid a bloom of this much metal covers. The full bloom covers 26. */
    public static int bloomCells(int metal, Numbers k) {
        return Math.min(26, Math.max(4, (int) Math.rint(metal * 26.0 / k.bloomFull)));
    }

    /** Full blooms first; a last piece under the smallest bloom stays on the one before. */
    public static List<Integer> splitBlooms(int units, Numbers k) {
        List<Integer> out = new ArrayList<>();
        while (units > 0) {
            int take = Math.min(units, k.bloomFull);
            if (units - take > 0 && units - take < k.bloomMerge) take = units;
            out.add(take);
            units -= take;
        }
        return out;
    }

    /** @param pitBlocked the slag had nowhere to run: every bloom holds the most slag it can, and the log says so */
    public static Outcome of(Smelt.Chem o, Numbers k, boolean pitBlocked) {
        double bloomG = grams(o.bloom());
        Map<String, Double> wt = new LinkedHashMap<>();
        if (bloomG != 0) o.bloom().forEach((e, v) -> wt.put(e, 100 * v * Thermo.am(e) / bloomG));
        int units = (int) (bloomG / k.unitG);                 // rounded down: the dust stays in the slag
        if (units < k.bloomMerge) units = 0;                  // a few specks of iron are no bloom
        double share = k.slagShare(o.visc());
        double carbon = wt.getOrDefault("C", 0.0), phosphorus = wt.getOrDefault("P", 0.0);
        MetalKind kind = carbon < k.softMaxC ? MetalKind.BLOOMERY_IRON : carbon < k.steelyMaxC ? MetalKind.STEELY_IRON : MetalKind.HARD_STEEL;
        double matteG = grams(o.matte());
        List<MetalTrait> traits = new ArrayList<>();
        if (phosphorus > k.coldShortP) traits.add(MetalTrait.COLD_SHORT);
        else if (phosphorus >= k.phosphoricP) traits.add(MetalTrait.PHOSPHORIC);
        if (units != 0 && matteG >= k.sulfurousMatte * bloomG) traits.add(MetalTrait.SULFUROUS);
        if (units == 0) traits.clear();
        SlagKind slag;
        if (o.failed()) slag = SlagKind.SINTER;
        else if (matteG >= k.sulfideShare * (matteG + o.slagG()) && matteG > 0) slag = SlagKind.SULFIDE;
        else if (o.feoBulk() < k.paleFeo) slag = SlagKind.PALE;
        else if (o.visc() < k.runnyVisc) slag = SlagKind.BLACK;
        else if (o.visc() < k.stiffVisc) slag = SlagKind.STONY;
        else slag = SlagKind.BLISTERED;
        double den = 0, num = 0, least = 1.0;
        for (int i = 0; i < o.shares().length; i++) {
            den += o.weights()[i];
            num += o.shares()[i] * o.weights()[i];
            least = Math.min(least, o.shares()[i]);
        }
        double reduced = o.shares().length != 0 ? num / (den != 0 ? den : 1e-9) : 1.0;
        int ironIn = (int) (o.charged().getOrDefault("FE", 0.0) * Thermo.am("FE") / k.unitG);
        int ironRan = (int) (o.cast().getOrDefault("FE", 0.0) * Thermo.am("FE") / k.unitG);
        TreeSet<String> fumes = new TreeSet<>();
        o.fume().forEach((e, v) -> {
            if (v * Thermo.am(e) >= 0.5) fumes.add(e.toLowerCase(Locale.ROOT));
        });
        List<Bloom> blooms = new ArrayList<>();
        for (int m : splitBlooms(units, k)) {
            int most = 3 * bloomCells(m, k);
            blooms.add(new Bloom(m, pitBlocked ? most : Math.min(most, (int) Math.rint(m * share))));
        }
        boolean beads = o.castShare() >= k.beadsShare, lumps = !o.failed() && reduced < k.lumpsShare;
        Map<String, Double> metalPct = new LinkedHashMap<>();
        wt.forEach((e, v) -> {
            if (v >= 0.01) metalPct.put(e.toLowerCase(Locale.ROOT), Math.rint(v * 100) / 100);
        });

        List<Why> why = new ArrayList<>();
        if (o.failed()) why.add(Why.SINTERED);
        else {
            boolean any = !blooms.isEmpty();
            if (slag == SlagKind.SULFIDE) why.add(Why.SULFUR);
            if (pitBlocked) why.add(Why.NO_PIT);
            if (!any && !beads) why.add(Why.ALL_TO_SLAG);
            if (o.castShare() >= k.whyRan || (beads && !any)) why.add(Why.RAN);          // no bloom left: it all ran
            else if (beads) why.add(Why.PART_RAN);
            if (traits.contains(MetalTrait.SULFUROUS) && slag != SlagKind.SULFIDE) why.add(Why.SOME_SULFUR);
            boolean stiff = any && o.visc() >= k.stiffVisc, lean = any && o.yield() < k.whyLean && !beads;
            // "Lean" advises a richer fire and "stiff slag" a leaner one. Where both apply, or the metal is already
            // steel (a richer fire would run it), one line advises the fluxing ore alone.
            boolean leanFlux = lean && (stiff || kind != MetalKind.BLOOMERY_IRON);
            if (lean) why.add(leanFlux ? Why.LEAN_FLUX : Why.LEAN);
            if (lumps || least < k.whyUnreduced) why.add(Why.UNREDUCED);
            if (stiff && !leanFlux) why.add(Why.STIFF_SLAG);
            if (traits.contains(MetalTrait.COLD_SHORT)) why.add(Why.COLD_SHORT);
            if (any && kind != MetalKind.BLOOMERY_IRON) why.add(Why.STEELY);
            if (why.size() > 2) why = new ArrayList<>(why.subList(0, 2));
            if (why.isEmpty()) why.add(Why.SOUND);
        }
        return new Outcome(List.copyOf(blooms), units != 0 ? kind : null, List.copyOf(traits), slag, beads, lumps, List.copyOf(fumes), o.whiteFume(),
                Flame.of(o.c(), k), ironIn, units, ironRan, Math.max(0, ironIn - units - ironRan), o.slagPct(), Collections.unmodifiableMap(metalPct),
                List.copyOf(why));
    }
}
