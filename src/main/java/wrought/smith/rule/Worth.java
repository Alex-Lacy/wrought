package wrought.smith.rule;

/**
 * What a finished head is worth: the data tables, and the two sums that read them. Nothing here or in the rule is
 * fixed to iron or to the pick. A new tool brings its {@link Pattern} and a new metal its {@link WorkingTable}, which
 * holds what a Fine tool of each pattern lasts in that metal. All first values, for Balance, as in the reference.
 */
public final class Worth {
    private Worth() {}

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
     * step: the metal's Fine figure for the tool, then the grade and a bright finish, then each of the metal's traits.
     * A cracked piece is Rough times the crack share, with no bright bonus. 0 if the piece has no grade or pattern, or
     * the metal has no line for its tool.
     */
    public static int durability(Piece p, WorkingTable metal) {
        if (p == null || p.pattern == null || p.grade == null || metal == null) return 0;
        Integer fine = metal.fine().get(p.pattern.name());
        if (fine == null) return 0;
        int d;
        if (p.crack) d = fine * GRADE_SIXTEENTHS[Grade.ROUGH.ordinal()] / 16 * CRACK_FOURTHS / 4;
        else {
            d = fine * GRADE_SIXTEENTHS[p.grade.ordinal()] / 16;
            if (Finish.of(p) == Finish.BRIGHT) d = d * BRIGHT_EIGHTHS / 8;
        }
        for (int eighths : metal.worthEighths()) d = d * eighths / 8;
        return d;
    }

    /** Whether a pattern is on and little spare metal is left: time for the one warning. */
    public static boolean lowIron(Piece p) {
        return p.pattern != null && p.g.metal() <= p.pattern.fineMetal(p.g) + LOW_IRON_SPARE;
    }
}
