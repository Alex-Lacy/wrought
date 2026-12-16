package io.github.alexlacy.wrought.smith.rule;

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
 */
public record WorkingTable(String name, int[] budget, int bloomBudget, boolean[] slagRuns, int[] crumble, HeatState punchFrom, int scale,
                           boolean[] healAt, int coldBlowsToCrack, double sparksC, double burnC) {
    /** Bloomery iron: Fe 99.8, C 0.05, P 0.1, S 0.02 by weight. */
    public static final WorkingTable BLOOMERY_IRON = new WorkingTable("bloomery_iron",
            new int[] {0, 2, 4, 6, 8}, 2,
            new boolean[] {false, false, false, true, true},
            new int[] {2, 2, 1, 0, 0},
            HeatState.ORANGE, 2,
            new boolean[] {false, false, false, false, true},
            2, 1400, 1450);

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
