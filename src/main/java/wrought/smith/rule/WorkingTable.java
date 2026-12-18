package wrought.smith.rule;

import wrought.bloomery.rule.Numbers;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * What each heat state allows for one metal. Every rule that depends on the metal reads this table, so later metals and
 * steels only bring their own; nothing asks what the metal is. Arrays are indexed by {@link HeatState#ordinal()}.
 *
 * @param name              the metal's name key, for tooltips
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
 * @param fine              what a Fine tool with a plain finish lasts, by the pattern's name
 * @param worthEighths      what the metal's traits do to that: each multiplies it by so many eighths, in this order
 */
public record WorkingTable(String name, int[] budget, int bloomBudget, boolean[] slagRuns, int[] crumble, HeatState punchFrom, int scale,
                           boolean[] healAt, int coldBlowsToCrack, double sparksC, double burnC, boolean[] cold, boolean[] hotShortAt,
                           int hotShortLoss, Map<String, Integer> fine, int[] worthEighths) {
    /** Bloomery iron with no traits: Fe 99.8, C 0.05, P 0.1, S 0.02 by weight. What a piece with no metal record is. */
    public static final WorkingTable BLOOMERY_IRON = of(MetalKind.BLOOMERY_IRON, List.of(), Numbers.SHIPPED);

    /**
     * The table of a metal kind with its traits: bloomery iron's, changed by the kind's row of the numbers and by the
     * traits. Phosphoric and cold-short metal cracks at the first cold blow. Sulfurous metal is hot short.
     */
    public static WorkingTable of(MetalKind kind, Collection<MetalTrait> traits, Numbers k) {
        Numbers.Kind row = k.kinds.get(kind.key());
        if (row == null) row = Numbers.SHIPPED.kinds.get(kind.key());
        boolean[] cold = new boolean[HeatState.values().length], hotShortAt = new boolean[cold.length];
        for (HeatState s : HeatState.values()) {
            cold[s.ordinal()] = s == HeatState.DARK || row.coldStates().contains(s.id());
            hotShortAt[s.ordinal()] = traits.contains(MetalTrait.SULFUROUS) && k.hotShortStates.contains(s.id());
        }
        boolean brittle = traits.contains(MetalTrait.PHOSPHORIC) || traits.contains(MetalTrait.COLD_SHORT);
        List<Integer> eighths = new ArrayList<>();
        for (MetalTrait t : MetalTrait.values()) if (traits.contains(t) && k.traitEighths.containsKey(t.key())) eighths.add(k.traitEighths.get(t.key()));
        return new WorkingTable(kind.key(), row.budget().clone(), 2,
                new boolean[] {false, false, false, true, true},
                new int[] {2, 2, 1, 0, 0},
                HeatState.ORANGE, 2,
                new boolean[] {false, false, false, false, true},
                brittle ? 1 : 2, row.sparksC(), row.burnC(), cold, hotShortAt, k.hotShortLoss, row.fine(),
                eighths.stream().mapToInt(Integer::intValue).toArray());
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
