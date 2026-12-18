package io.github.alexlacy.wrought.smith.rule;

/**
 * Which line the action bar gives when a blow changes the head's grade: picked by the grade and by how many squares of
 * the outline are still empty. Kept apart from the game so that a test can hold the written lines against what each
 * pattern can reach.
 */
public final class HeadLines {
    private HeadLines() {}

    /** The ending of a line's key for a number of empty squares. */
    public static String count(int empty) {
        return empty == 0 ? "none" : empty == 1 ? "one" : "many";
    }

    /** The line when a blow raises the piece to {@code grade} with {@code empty} squares still to fill. */
    public static String rise(Grade grade, int empty) {
        return "blow.head." + grade.id() + "." + count(empty);
    }

    /** The line when a blow lowers the piece to a grade with {@code empty} squares to fill. */
    public static String fall(int empty) {
        return "blow.head_fell." + count(empty);
    }

    /** The line when a blow takes the piece below its pattern, with {@code empty} squares to fill. */
    public static String gone(int empty) {
        return "blow.head_gone." + count(empty);
    }

    /** The look-at line for where a head stands with {@code empty} squares to fill. */
    public static String standing(int empty) {
        return "standing." + count(empty);
    }
}
