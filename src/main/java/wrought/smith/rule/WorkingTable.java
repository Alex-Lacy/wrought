package wrought.smith.rule;

import java.util.Map;

/**
 * What each heat state allows for one metal. Every rule that depends on the metal reads this table, and the table is
 * worked out from the metal's makeup ({@link WorthRule}); nothing asks what the metal is called. Arrays are indexed by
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
 * @param cold              states at which a blow is a cold blow: dark only, for every metal
 * @param hotShortAt        states at which a billet of this metal crumbles under the hammer and nothing moves (free sulfur)
 * @param hotShortLoss      not read: what such a blow loses is {@link AnvilRule#crumbleUnits}
 * @param fine              what a Fine pick with a plain skin lasts, by the pattern's name
 * @param worthEighths      not read since the worth rule: empty
 */
public record WorkingTable(int[] budget, int bloomBudget, boolean[] slagRuns, int[] crumble, HeatState punchFrom, int scale,
                           boolean[] healAt, int coldBlowsToCrack, double sparksC, double burnC, boolean[] cold, boolean[] hotShortAt,
                           int hotShortLoss, Map<String, Integer> fine, int[] worthEighths) {
    /** Soft iron at 0.05% carbon. What a piece with no metal record is. */
    public static final WorkingTable SOFT_IRON = of(Makeup.SOFT_IRON);

    /**
     * The table of a metal of this makeup (spec 5 and 5.1; the reference's {@code metal_from}). The budget comes from
     * how near each heat is to the metal's melting and how hard it is cold. Only dark is cold. The states at which a
     * billet with free sulfur crumbles are in {@code hotShortAt}; what it loses there is {@link AnvilRule#crumbleUnits}.
     */
    public static WorkingTable of(Makeup m) {
        boolean[] crumbles = new boolean[HeatState.values().length];
        for (HeatState s : WorthRule.crumbleStates(m)) crumbles[s.ordinal()] = true;
        return new WorkingTable(WorthRule.budget(m), 2,
                new boolean[] {false, false, false, true, true},
                new int[] {2, 2, 1, 0, 0},
                HeatState.ORANGE, 2,
                new boolean[] {false, false, false, false, true},
                2, WorthRule.sparksC(m), WorthRule.burnC(m), new boolean[] {true, false, false, false, false}, crumbles, 1,
                Map.of(Pattern.PICK_HEAD.name(), WorthRule.uses(m)), new int[0]);
    }

    /** The same table with every budget held to the bloom's cap. */
    WorkingTable capped() {
        int[] b = budget.clone();
        for (int i = 0; i < b.length; i++) b[i] = Math.min(b[i], bloomBudget);
        return new WorkingTable(b, bloomBudget, slagRuns, crumble, punchFrom, scale, healAt, coldBlowsToCrack, sparksC, burnC, cold, hotShortAt,
                hotShortLoss, fine, worthEighths);
    }

    /** Whether a blow at this state moves nothing though the piece glows: the metal is too stiff there. */
    public boolean stiff(HeatState s) {
        return s != HeatState.DARK && budget[s.ordinal()] == 0;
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
