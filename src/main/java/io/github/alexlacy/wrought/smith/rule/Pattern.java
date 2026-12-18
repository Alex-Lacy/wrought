package io.github.alexlacy.wrought.smith.rule;

import java.util.Map;

/**
 * A shape to forge to: {@code rows} of 'X' for metal, 'E' for a punched eye and '.' for nothing. A workpiece meets it
 * when every eye is punched and enough 'X' cells have height 2 or more; {@code need} is how many for each
 * {@link Grade}. A head forged in {@code brightHeats} heats or fewer has a bright finish, and one forged in
 * {@code scaledHeats} or more is fire-scaled ({@link Finish}). What the finished tool is worth is in {@link Worth}.
 */
public record Pattern(String name, String[] rows, int[] need, int brightHeats, int scaledHeats) {
    /** A filled pattern cell is at least this tall. */
    public static final int FULL = 2;

    public static final Pattern PICK_HEAD = new Pattern("pick_head", new String[] {
            "............",
            "............",
            "....XXXX....",
            ".XXXXXXXXXX.",
            "XXXXXEEXXXXX",
            "..XXXXXXXX..",
            "............",
            "............"},
            new int[] {28, 30, 32}, 3, 9);

    private static final Map<String, Pattern> BY_NAME = Map.of(PICK_HEAD.name, PICK_HEAD);

    /** The pattern of that name, or null. */
    public static Pattern byName(String name) {
        return name == null ? null : BY_NAME.get(name);
    }

    /** 'X', 'E' or '.'; '.' off the grid. */
    public char mark(int x, int y) {
        return Grid.inside(x, y) ? rows[y].charAt(x) : '.';
    }

    /** How many 'X' cells there are. */
    public int cells() {
        int n = 0;
        for (String r : rows) for (int x = 0; x < r.length(); x++) if (r.charAt(x) == 'X') n++;
        return n;
    }

    public int filled(Grid g) {
        int n = 0;
        for (int y = 0; y < Grid.H; y++)
            for (int x = 0; x < Grid.W; x++)
                if (rows[y].charAt(x) == 'X' && g.h(x, y) >= FULL) n++;
        return n;
    }

    public boolean eyesDone(Grid g) {
        for (int y = 0; y < Grid.H; y++)
            for (int x = 0; x < Grid.W; x++)
                if (rows[y].charAt(x) == 'E' && !g.eye(x, y)) return false;
        return true;
    }

    /** The grade of this grid, or null if the pattern is not met. */
    public Grade grade(Grid g) {
        if (!eyesDone(g)) return null;
        int n = filled(g);
        Grade best = null;
        for (Grade x : Grade.values()) if (n >= need[x.ordinal()]) best = x;
        return best;
    }

    /**
     * Grinding takes off thin flash only: every cell outside the outline that is 1 unit high is ground away.
     * Full-thickness metal outside the outline stays, and so does everything inside it: it is the smith's own shape.
     */
    public void trim(Grid g) {
        for (int y = 0; y < Grid.H; y++)
            for (int x = 0; x < Grid.W; x++)
                if (rows[y].charAt(x) == '.' && g.h(x, y) == 1) {
                    g.h[y * Grid.W + x] = 0;
                    g.slag[y * Grid.W + x] = 0;
                }
    }

    /** A piece with less metal than this cannot meet the pattern. */
    public int minMetal() {
        return need[0] * FULL;
    }

    /** The metal a Fine head of this pattern needs from this grid: every 'X' cell full, and 1 unit for each eye still to punch. */
    public int fineMetal(Grid g) {
        int n = cells() * FULL;
        for (int y = 0; y < Grid.H; y++)
            for (int x = 0; x < Grid.W; x++)
                if (rows[y].charAt(x) == 'E' && !g.eye(x, y)) n++;
        return n;
    }
}
