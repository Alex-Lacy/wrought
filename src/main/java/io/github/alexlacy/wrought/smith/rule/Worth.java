package io.github.alexlacy.wrought.smith.rule;

import java.util.Map;

/**
 * What a finished head is worth: the data tables, and the two sums that read them. Nothing here or in the rule is
 * fixed to iron or to the pick. A new tool brings its {@link Pattern} and a new metal its {@link WorkingTable}; each
 * pair of the two gets one line in {@link #FINE_DURABILITY}. All first values, for Balance, as in the reference.
 */
public final class Worth {
    private Worth() {}

    /** A pair of tool and metal, by the names of the pattern and of the metal's working table. */
    public record Pair(String pattern, String metal) {}

    /** The durability of a Fine tool with a plain finish, for each pair of tool and metal. The grade and the finish scale it. */
    public static final Map<Pair, Integer> FINE_DURABILITY = Map.of(
            new Pair(Pattern.PICK_HEAD.name(), WorkingTable.BLOOMERY_IRON.name()), 400);
    /** Each grade's share of the Fine durability, in sixteenths, by {@link Grade#ordinal()}: 250, 325 and 400 for the bloomery-iron pick. */
    public static final int[] GRADE_SIXTEENTHS = {10, 13, 16};
    /** A bright finish multiplies durability by this many eighths. */
    public static final int BRIGHT_EIGHTHS = 9;
    /** A cracked head is Rough at best, and its durability is multiplied by this many fourths. */
    public static final int CRACK_FOURTHS = 3;
    /** With a pattern on, the smith is warned once when the metal left is within this of what a Fine head needs. */
    public static final int LOW_IRON_SPARE = 6;

    /**
     * The durability of the tool made from this piece, by its stored grade, in whole numbers, rounded down at each
     * step. A cracked piece is Rough times the crack share, with no bright bonus. 0 if the piece has no grade or
     * pattern, or the table has no line for its tool in this metal.
     */
    public static int durability(Piece p, WorkingTable metal) {
        if (p == null || p.pattern == null || p.grade == null || metal == null) return 0;
        Integer fine = FINE_DURABILITY.get(new Pair(p.pattern.name(), metal.name()));
        if (fine == null) return 0;
        if (p.crack) return fine * GRADE_SIXTEENTHS[Grade.ROUGH.ordinal()] / 16 * CRACK_FOURTHS / 4;
        int d = fine * GRADE_SIXTEENTHS[p.grade.ordinal()] / 16;
        return Finish.of(p) == Finish.BRIGHT ? d * BRIGHT_EIGHTHS / 8 : d;
    }

    /** Whether a pattern is on and little spare metal is left: time for the one warning. */
    public static boolean lowIron(Piece p) {
        return p.pattern != null && p.g.metal() <= p.pattern.fineMetal(p.g) + LOW_IRON_SPARE;
    }
}
