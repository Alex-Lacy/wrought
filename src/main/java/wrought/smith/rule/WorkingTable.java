package wrought.smith.rule;

import wrought.bloomery.rule.BurnNumbers;
import wrought.bloomery.rule.Numbers;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * What each heat state allows for one metal. Every rule that depends on the metal reads this table, and the table is
 * worked out from the metal's makeup ({@link MetalWorth}); nothing asks what the metal is called. Arrays are indexed by
 * {@link HeatState#ordinal()}.
 *
 * @param budget            units of metal one blow may move
 * @param bloomBudget       the budget's cap while the piece is still a bloom
 * @param slagRuns          states at which slag leaves under the hammer
 * @param crumble           units a bloom loses when struck below its slag heat
 * @param punchFrom         the coolest state at which it can be punched
 * @param scale             units lost at the first blow of each heat
 * @param healAt            states at which a blow closes a crack
 * @param coldBlowsToCrack  dark blows in a row that crack it
 * @param sparksC           from this temperature it throws warning sparks in the fire
 * @param burnC             from this temperature it burns in the fire
 * @param cold              states at which a piece that is no longer a bloom is struck as if dark
 * @param hotShortAt        states at which a piece that is no longer a bloom crumbles under the hammer and nothing moves
 * @param hotShortLoss      units one such blow loses
 * @param fine              what a Fine tool with a plain finish lasts, by the pattern's name. The rule gives the pick's.
 * @param worthEighths      what the metal's traits do to that: each multiplies it by so many eighths, in this order
 */
public record WorkingTable(int[] budget, int bloomBudget, boolean[] slagRuns, int[] crumble, HeatState punchFrom, int scale,
                           boolean[] healAt, int coldBlowsToCrack, double sparksC, double burnC, boolean[] cold, boolean[] hotShortAt,
                           int hotShortLoss, Map<String, Integer> fine, int[] worthEighths) {
    /** Soft iron with no traits at 0.05% carbon. What a piece with no metal record is. */
    public static final WorkingTable SOFT_IRON = of(0.05, List.of(), Numbers.SHIPPED, BurnNumbers.SHIPPED);

    /**
     * The table of a metal with this much carbon (%) and these traits. How far a blow moves it, where it burns and what
     * a tool of it lasts come from its hardness and its melting line. A heat at which nothing moves counts as cold.
     * Phosphoric and cold-short metal cracks at the first cold blow. Sulfurous metal is hot short.
     */
    public static WorkingTable of(double carbon, Collection<MetalTrait> traits, Numbers k, BurnNumbers b) {
        int[] budget = MetalWorth.budget(carbon, b);
        boolean[] cold = new boolean[HeatState.values().length], hotShortAt = new boolean[cold.length];
        for (HeatState s : HeatState.values()) {
            cold[s.ordinal()] = s == HeatState.DARK || budget[s.ordinal()] == 0;
            hotShortAt[s.ordinal()] = traits.contains(MetalTrait.SULFUROUS) && k.hotShortStates.contains(s.id());
        }
        boolean brittle = traits.contains(MetalTrait.PHOSPHORIC) || traits.contains(MetalTrait.COLD_SHORT);
        List<Integer> eighths = new ArrayList<>();
        for (MetalTrait t : MetalTrait.values()) if (traits.contains(t) && k.traitEighths.containsKey(t.key())) eighths.add(k.traitEighths.get(t.key()));
        return new WorkingTable(budget, 2,
                new boolean[] {false, false, false, true, true},
                new int[] {2, 2, 1, 0, 0},
                HeatState.ORANGE, 2,
                new boolean[] {false, false, false, false, true},
                brittle ? 1 : 2, MetalWorth.sparksC(carbon, b), MetalWorth.burnC(carbon, b), cold, hotShortAt, k.hotShortLoss,
                Map.of(Pattern.PICK_HEAD.name(), MetalWorth.usesFine(carbon, b)), eighths.stream().mapToInt(Integer::intValue).toArray());
    }

    public boolean cold(HeatState s) {
        return cold[s.ordinal()];
    }

    public boolean hotShortAt(HeatState s) {
        return hotShortAt[s.ordinal()];
    }

    public int budget(HeatState s) {
        return budget[s.ordinal()];
    }

    public boolean slagRuns(HeatState s) {
        return slagRuns[s.ordinal()];
    }

    public int crumble(HeatState s) {
        return crumble[s.ordinal()];
    }

    public boolean healAt(HeatState s) {
        return healAt[s.ordinal()];
    }
}
