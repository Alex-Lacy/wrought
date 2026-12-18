package io.github.alexlacy.wrought.smith;

import io.github.alexlacy.wrought.smith.rule.Finish;
import io.github.alexlacy.wrought.smith.rule.Grid;
import io.github.alexlacy.wrought.smith.rule.Piece;

/**
 * What a forged head shows on its item: one of four looks for each square of its kept grid, its finish, and the
 * pattern it was forged to (null if none), which says where the eyes and so the handle are. Two heads with the same
 * shape are drawn the same, so this is the key their picture is kept under. The looks are packed 2 bits a square, 32
 * squares to a word.
 */
public record ForgedShape(long a, long b, long c, Finish finish, String pattern) {
    /** Nothing there: a notch, a hole, or bare anvil. */
    public static final int NOTCH = 0;
    /** 1 unit high: thin metal. */
    public static final int THIN = 1;
    /** 2 or 3 units high: full metal. */
    public static final int FULL = 2;
    /** 4 units or more: a lump left on. */
    public static final int HEAVY = 3;

    public static int look(int height) {
        return height <= 0 ? NOTCH : height == 1 ? THIN : height <= 3 ? FULL : HEAVY;
    }

    public static ForgedShape of(Piece p) {
        long[] words = new long[3];
        for (int i = 0; i < Grid.CELLS; i++) words[i / 32] |= (long) look(p.g.h(i % Grid.W, i / Grid.W)) << 2 * (i % 32);
        return new ForgedShape(words[0], words[1], words[2], Finish.of(p), p.pattern == null ? null : p.pattern.name());
    }

    /** Whether no square holds any metal: there is nothing to draw. */
    public boolean empty() {
        return a == 0 && b == 0 && c == 0;
    }

    /** The look of one square. */
    public int look(int x, int y) {
        int i = y * Grid.W + x;
        long word = i < 32 ? a : i < 64 ? b : c;
        return (int) (word >>> 2 * (i % 32) & 3);
    }
}
