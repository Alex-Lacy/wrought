package wrought.smith.rule;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The anvil rule of Milestone 1: a port of the reference {@code first-iron-whole/reference/anvil_m1_rule.py}
 * (version 3), which it must match exactly. {@code src/test/resources/anvil_m1_fixtures.json} holds the reference's
 * outputs. It adds to {@link ForgeRule} and differs from it in four numbered ways:
 * <ul>
 * <li>D1. A loose pile of two or more pieces takes no blow but the weld ({@link #weld}). One piece alone is a billet
 * ({@link #lay}).</li>
 * <li>D2. Quenched bar stock with a full square, which is not a bloom, breaks into bars when struck. A blow in one of
 * the metal's crumble states crumbles a billet. Only a dark blow counts toward a crack.</li>
 * <li>D3. Slag is squeezed outward and leaves only at the edge of the metal ({@link #squeeze}).</li>
 * <li>D4. The budget comes from the makeup ({@link WorkingTable#of(Makeup)}).</li>
 * </ul>
 * Everything else (miss, gap, scale, punch, face, peen, upset, the crack and its mending) is {@link ForgeRule}'s.
 * Integers only, nothing random. The numbers belong to Balance.
 */
public final class AnvilRule {
    private AnvilRule() {}

    private static final int W = Grid.W, H = Grid.H;

    /** Slag units one cell holds; more spurts out. */
    public static final int SLAG_CAP = 3;
    public static final int BAR_UNITS = 32, BAR_SIDE = 4;
    /** The top-left cells of the six squares the bar pattern marks. */
    public static final int[][] BAR_SQUARES = {{0, 0}, {4, 0}, {8, 0}, {0, 4}, {4, 4}, {8, 4}};
    public static final int PILE_MAX = 192, PILE_PIECES_MAX = 12;
    /** One stack of a pile: 16 cells, 6 high. */
    public static final int STACK_MAX = 96;
    /** The top-left cells of the two 4 by 4 stacks a pile is drawn on. */
    public static final int[][] STACKS = {{4, 2}, {8, 2}};
    /** A window narrower than this (°C) reads "Hard to weld", and narrower than the second "Will not weld without burning a piece." */
    public static final int WELD_HARD_C = 60, WELD_BURNS_C = 25;
    /** The skin as a slope: proposed, and it waits for AL ({@link #headUsesSlope}). */
    public static final int SKIN_SLOPE_TOP = 56, SKIN_SLOPE_PER = 48, SKIN_SLOPE_HEATS = 8;
    /** Units the pull's "Enough for N bars" keeps back, and the bars from which that line replaces the pick's uses. */
    public static final int PULL_MARGIN = 22, PULL_SHOWS_FROM = 4;
    /** An offcut holds at most this much. */
    public static final int OFFCUT_MAX = 160;
    public static final int BLOOM_CELLS_MAX = 52, RIM_H = 3, RIM_SLAG = 2;

    /** Slag units a blow pushes out of each cell under the hammer: 1 at yellow, 2 at white. */
    public static int slagPerCell(HeatState state) {
        return state == HeatState.WHITE ? 2 : state == HeatState.YELLOW ? 1 : 0;
    }

    /** Units a billet with free sulfur loses to a blow in a crumble state: 2 at red, 1 at orange or yellow. */
    public static int crumbleUnits(HeatState state) {
        return state == HeatState.RED ? 2 : 1;
    }

    // ---- D3: the slag beat (spec 6.1) ---------------------------------------------------------------------------

    /** For the cell right under the middle of the hammer: the way to the nearer edge of the metal, by the metal's centre. At the exact centre: forward. */
    private static ForgeRule.Dir towardEdge(Grid g, int x, int y, ForgeRule.Dir fwd) {
        int n = 0, sx = 0, sy = 0;
        for (int cy = 0; cy < H; cy++)
            for (int cx = 0; cx < W; cx++)
                if (g.h[cy * W + cx] > 0) {
                    n++;
                    sx += cx;
                    sy += cy;
                }
        int dx = x * n - sx, dy = y * n - sy;
        if (dx == 0 && dy == 0) return fwd;
        return Math.abs(dx) >= Math.abs(dy) ? new ForgeRule.Dir(Integer.signum(dx), 0) : new ForgeRule.Dir(0, Integer.signum(dy));
    }

    /**
     * Pushes up to {@code k} units of slag out of each of {@code cells} (the cells under the hammer) into the next cell
     * outward: away from the aimed cell; the aimed cell pushes toward the nearer edge of the metal; a peen blow pushes
     * all three cells forward. Slag pushed onto a cell with no metal, or off the grid, leaves. A cell holds
     * {@link #SLAG_CAP} units and any more leaves too, straight up. Cells are taken outermost first (then by y, then by
     * x) so no unit moves twice. Each squirt {@code {x, y, dx, dy, units}} is added to {@code squirts}. Returns the
     * units that left.
     */
    static int squeeze(Grid g, List<int[]> cells, int cx, int cy, ForgeRule.Dir fwd, int k, boolean peen, List<int[]> squirts) {
        int out = 0;
        List<int[]> todo = new ArrayList<>();
        for (int[] c : cells) if (g.h[c[1] * W + c[0]] > 0) todo.add(c);
        todo.sort(Comparator.<int[]>comparingInt(c -> -Math.max(Math.abs(c[0] - cx), Math.abs(c[1] - cy)))
                .thenComparingInt(c -> c[1]).thenComparingInt(c -> c[0]));
        for (int[] c : todo) {
            int x = c[0], y = c[1], i = y * W + x;
            int n = Math.min(k, g.slag[i]);
            if (n == 0) continue;
            int dx, dy;
            if (peen) {
                dx = fwd.x();
                dy = fwd.y();
            } else {
                dx = Integer.signum(x - cx);
                dy = Integer.signum(y - cy);
                if (dx == 0 && dy == 0) {
                    ForgeRule.Dir d = towardEdge(g, x, y, fwd);
                    dx = d.x();
                    dy = d.y();
                }
            }
            int tx = x + dx, ty = y + dy, left;
            g.slag[i] -= n;
            if (!Grid.inside(tx, ty) || g.h[ty * W + tx] == 0 || g.eye[ty * W + tx]) left = n;
            else {
                int put = Math.min(SLAG_CAP - g.slag[ty * W + tx], n);
                g.slag[ty * W + tx] += put;
                left = n - put;
                if (left != 0) dx = dy = 0;
            }
            if (left != 0) {
                out += left;
                squirts.add(new int[] {x, y, dx, dy, left});
            }
        }
        return out;
    }

    // ---- bars (spec 6.2) ----------------------------------------------------------------------------------------

    /** The N of "Enough for N bars." */
    public static int barsPromised(int units) {
        return Math.max(0, Math.floorDiv(units - PULL_MARGIN, BAR_UNITS));
    }

    public static boolean squareFull(Grid g, int[] sq) {
        for (int y = sq[1]; y < sq[1] + BAR_SIDE; y++)
            for (int x = sq[0]; x < sq[0] + BAR_SIDE; x++)
                if (g.h[y * W + x] < 2 || g.eye[y * W + x]) return false;
        return true;
    }

    /** Cells of this square that are 2 high or more: the cells that are lit. */
    public static int squareLit(Grid g, int[] sq) {
        int n = 0;
        for (int y = sq[1]; y < sq[1] + BAR_SIDE; y++)
            for (int x = sq[0]; x < sq[0] + BAR_SIDE; x++)
                if (g.h[y * W + x] >= 2) n++;
        return n;
    }

    public static int barsFull(Grid g) {
        int n = 0;
        for (int[] sq : BAR_SQUARES) if (squareFull(g, sq)) n++;
        return n;
    }

    /** Units that would go to the offcut if the stock were broken now. */
    public static int ironOver(Grid g) {
        return g.metal() - BAR_UNITS * barsFull(g);
    }

    /** What the action bar shows after every blow under the bar pattern: full squares, cells lit in the best square not yet full, units over. */
    public static int[] barLine(Grid g) {
        int next = 0;
        for (int[] sq : BAR_SQUARES) if (!squareFull(g, sq)) next = Math.max(next, squareLit(g, sq));
        return new int[] {barsFull(g), next, ironOver(g)};
    }

    /** Whether the next blow that lands on this piece's metal breaks it into bars. */
    public static boolean breaks(Piece p) {
        return p.pattern == Pattern.BARS && p.quenched && !p.isBloom() && barsFull(p.g) > 0;
    }

    // ---- the M1 blow --------------------------------------------------------------------------------------------

    /** The quench: the piece is marked, and owes no scale. Leaving a fire takes the mark off again. */
    public static void quench(Piece p) {
        p.quenched = true;
        p.scaleDue = false;
    }

    /**
     * One hammer blow on a piece of this makeup. Events as {@link ForgeRule#blow}, with a squirt event beside each slag
     * event, a crumble for sulfurous metal, and a break, which ends the piece.
     */
    public static List<BlowEvent> blow(Piece p, ForgeRule.Kind kind, int cx, int cy, ForgeRule.Dir fwd, HeatState state, boolean punchHeld, boolean free,
                                       Makeup makeup, List<ForgeRule.Move> moves) {
        return blow(p, kind, cx, cy, fwd, state, punchHeld, free, WorkingTable.of(makeup), moves);
    }

    /** The same blow with the metal's table already worked out. The table must be one of {@link WorkingTable#of(Makeup)}. */
    public static List<BlowEvent> blow(Piece p, ForgeRule.Kind kind, int cx, int cy, ForgeRule.Dir fwd, HeatState state, boolean punchHeld, boolean free,
                                       WorkingTable metal, List<ForgeRule.Move> moves) {
        if (moves == null) moves = new ArrayList<>();
        Grid g = p.g;
        boolean wasBloom = p.isBloom();
        boolean onGrid = Grid.inside(cx, cy);
        boolean aimedMetal = onGrid && g.h[cy * W + cx] > 0;

        // D2a. Quenched bar stock breaks along the lines. The piece ends: bars and one offcut, no crack carried over.
        if (p.pattern == Pattern.BARS && p.quenched && aimedMetal && !wasBloom) {
            int n = barsFull(g);
            if (n > 0) {
                p.blows++;
                List<BlowEvent> ev = new ArrayList<>(1);
                ev.add(BlowEvent.broke(n, g.metal() - BAR_UNITS * n));
                return ev;
            }
        }

        // D2b. A blow in a crumble state crumbles a billet as a bloom crumbles. (A bloom keeps the forge rule's own.)
        if (aimedMetal && !wasBloom && metal.hotShortAt(state)) {
            p.blows++;
            List<BlowEvent> ev = new ArrayList<>(2);
            ev.add(BlowEvent.of(BlowEvent.Kind.CRUMBLE));
            ev.add(BlowEvent.of(BlowEvent.Kind.LOST, ForgeRule.loseFromTallest(g, ForgeRule.brushFace(g, cx, cy), crumbleUnits(state), 0)));
            return ev;
        }

        // D3. The slag step is taken out of the forge rule's blow and the squeeze is done here: the blow is run with the
        // slag set aside, and the squeeze is applied to the grid as it stood before the metal moved.
        boolean slagHeat = metal.slagRuns(state);
        if (!slagHeat || g.slagTotal() == 0) return ForgeRule.plain(p, kind, cx, cy, fwd, state, punchHeld, free, metal, moves);
        // The forge rule's step 0, which the set-aside slag would hide from it: a bloom cannot be punched, at any heat.
        if (wasBloom && ForgeRule.aim(p, cx, cy, fwd, punchHeld, free) == ForgeRule.Aim.PUNCH) return ForgeRule.one(BlowEvent.Kind.RAW);
        int[] slagBefore = g.slag.clone(), hBefore = g.h.clone();
        boolean edge = !onGrid || g.h[cy * W + cx] == 0;
        boolean peenLine = kind == ForgeRule.Kind.PEEN && !edge;
        List<int[]> cells = peenLine ? ForgeRule.brushPeen(g, cx, cy, fwd) : ForgeRule.brushFace(g, cx, cy);
        java.util.Arrays.fill(g.slag, 0);
        // The bloom cap must still apply though the slag is set aside.
        List<BlowEvent> ev = ForgeRule.strike(p, kind, cx, cy, fwd, state, punchHeld, free, wasBloom ? metal.capped() : metal, moves);
        System.arraycopy(slagBefore, 0, g.slag, 0, Grid.CELLS);
        if (ForgeRule.uncounted(ev)) return ev;
        for (BlowEvent e : ev)
            if (e.kind() == BlowEvent.Kind.PUNCH || e.kind() == BlowEvent.Kind.PUNCH_TOO_COLD) return ForgeRule.regrade(p, ev);
        // The squeeze, on the heights as they stood when the hammer landed.
        int[] hAfter = g.h.clone();
        System.arraycopy(hBefore, 0, g.h, 0, Grid.CELLS);
        List<int[]> squirts = new ArrayList<>();
        int out = squeeze(g, cells, cx, cy, fwd, slagPerCell(state), peenLine, squirts);
        System.arraycopy(hAfter, 0, g.h, 0, Grid.CELLS);
        // Slag cannot sit on a cell the blow has emptied: it leaves.
        for (int i = 0; i < Grid.CELLS; i++)
            if (g.h[i] == 0 && g.slag[i] > 0) {
                out += g.slag[i];
                squirts.add(new int[] {i % W, i / W, 0, 0, g.slag[i]});
                g.slag[i] = 0;
            }
        if (out != 0) {
            int at = ev.size();
            for (int i = 0; i < ev.size(); i++) {
                BlowEvent.Kind k = ev.get(i).kind();
                if (k == BlowEvent.Kind.UPSET || k == BlowEvent.Kind.FACE || k == BlowEvent.Kind.PEEN) {
                    at = i;
                    break;
                }
            }
            ev.add(at, BlowEvent.squirt(squirts));
            ev.add(at, BlowEvent.of(BlowEvent.Kind.SLAG, out));
        }
        if (wasBloom && !p.isBloom()) ev.add(BlowEvent.of(BlowEvent.Kind.BILLET));
        return ForgeRule.regrade(p, ev);
    }

    /** What the blow would do, without doing it: the whole blow on a copy. */
    public static ForgeRule.Preview preview(Piece p, ForgeRule.Kind kind, int cx, int cy, ForgeRule.Dir fwd, HeatState state, boolean punchHeld, boolean free,
                                            WorkingTable metal) {
        List<ForgeRule.Move> moves = new ArrayList<>();
        List<BlowEvent> ev = blow(p.copy(), kind, cx, cy, fwd, state, punchHeld, free, metal, moves);
        return new ForgeRule.Preview(ev, moves);
    }

    // ---- the pile and the weld (spec 6.3) ---------------------------------------------------------------------------

    /** One cold bar or offcut of a pile. */
    public record Stock(int units, Makeup makeup) {}

    public static int pileUnits(List<Stock> pile) {
        int n = 0;
        for (Stock q : pile) n += q.units;
        return n;
    }

    /** Whether one more piece of this size may go on the pile. */
    public static boolean pileTakes(List<Stock> pile, int units) {
        return pileUnits(pile) + units <= PILE_MAX && pile.size() < PILE_PIECES_MAX;
    }

    /** The makeup after the weld: the average by weight in whole thousandths, half up, in whole numbers. The order of the pieces does not matter. */
    public static Makeup pileMakeup(List<Stock> pile) {
        long u = pileUnits(pile);
        long[] sum = new long[5];
        for (Stock q : pile) {
            int[] v = q.makeup.parts();
            for (int i = 0; i < 5; i++) sum[i] += (long) q.units * v[i];
        }
        int[] out = new int[5];
        for (int i = 0; i < 5; i++) out[i] = (int) ((2 * sum[i] + u) / (2 * u));
        return Makeup.ofParts(out);
    }

    /**
     * The shape of a pile of this many units: the first {@link #STACK_MAX} units on the first stack, the rest on the
     * second. Within a stack the units lie level, the odd ones on the first cells in reading order.
     */
    public static Grid pileGrid(int units) {
        Grid g = new Grid();
        for (int[] st : STACKS) {
            int u = Math.min(units, STACK_MAX);
            units -= u;
            int base = u / (BAR_SIDE * BAR_SIDE), extra = u % (BAR_SIDE * BAR_SIDE), k = 0;
            for (int y = st[1]; y < st[1] + BAR_SIDE; y++)
                for (int x = st[0]; x < st[0] + BAR_SIDE; x++) g.h[y * W + x] = base + (k++ < extra ? 1 : 0);
        }
        return g;
    }

    /** What one hot piece shows, by its own makeup. Each piece of a pile shows its own. */
    public enum Surface {
        DRY, GLISTENS, SPARKS, BURNING;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static Surface surface(Makeup m, double tempC) {
        return tempC >= WorthRule.burnC(m) ? Surface.BURNING : tempC >= WorthRule.sparksC(m) ? Surface.SPARKS
                : tempC >= WorthRule.weldC(m) ? Surface.GLISTENS : Surface.DRY;
    }

    /** The heat from which every piece glistens, and the heat at which the first piece burns (°C). */
    public static int[] weldWindow(List<Stock> pile) {
        int lo = Integer.MIN_VALUE, hi = Integer.MAX_VALUE;
        for (Stock q : pile) {
            lo = Math.max(lo, WorthRule.weldC(q.makeup));
            hi = Math.min(hi, WorthRule.burnC(q.makeup));
        }
        return new int[] {lo, hi};
    }

    /**
     * One second in the fire: every piece at or above its own burn heat loses 1 unit, and a piece at 0 is gone. The
     * list is changed in place. Returns the units lost.
     */
    public static int burnSecond(List<Stock> pile, double tempC) {
        int lost = 0;
        for (int i = 0; i < pile.size(); i++) {
            Stock q = pile.get(i);
            if (tempC >= WorthRule.burnC(q.makeup) && q.units > 0) {
                pile.set(i, new Stock(q.units - 1, q.makeup));
                lost++;
            }
        }
        pile.removeIf(q -> q.units <= 0);
        return lost;
    }

    private static Piece billet(int units, int heats, int pieces) {
        Piece p = new Piece(pileGrid(units), 0);
        p.heats = heats;
        p.pieces = pieces;
        return p;
    }

    /** One piece alone on the anvil is a billet in the pile's shape. It needs no weld, and its heats start at 0. */
    public static Piece lay(Stock one) {
        return billet(one.units, 0, 1);
    }

    /** Whether the first blow on this loose pile at this heat welds it: every piece glistens. It is never too hot to weld. */
    public static boolean welds(List<Stock> pile, double tempC) {
        return pile.size() >= 2 && tempC >= weldWindow(pile)[0];
    }

    /** The welded piece: a billet in the pile's shape, its heats at 1 and no scale owed. Its makeup is {@link #pileMakeup}. */
    public static Piece welded(List<Stock> pile) {
        return billet(pileUnits(pile), 1, pile.size());
    }

    /** Which of the three weld lines a pile of two or more pieces reads. */
    public enum WeldLine {
        CAN, HARD, BURNS;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static WeldLine weldLine(List<Stock> pile) {
        int[] w = weldWindow(pile);
        int width = w[1] - w[0];
        return width >= WELD_HARD_C ? WeldLine.CAN : width >= WELD_BURNS_C ? WeldLine.HARD : WeldLine.BURNS;
    }

    // ---- the uses of a finished head (spec 7.1) -------------------------------------------------------------------

    /**
     * Uses of the tool made from this piece, or -1 if it does not meet its pattern. Whole numbers, rounded down at each
     * step. The Fine figure is {@link WorthRule#uses} of the makeup. This is the step: a clean skin, 3 heats or fewer,
     * pays 9/8.
     */
    public static int headUsesStep(Piece p, Makeup makeup) {
        if (p.grade == null) return -1;
        int fine = WorthRule.uses(makeup);
        if (p.crack) return fine * Worth.GRADE_SIXTEENTHS[Grade.ROUGH.ordinal()] / 16 * Worth.CRACK_FOURTHS / 4;
        int d = fine * Worth.GRADE_SIXTEENTHS[p.grade.ordinal()] / 16;
        return Finish.of(p.heats, p.pattern) == Finish.BRIGHT ? d * Worth.BRIGHT_EIGHTHS / 8 : d;
    }

    /** Proposed, not decided: the skin as a slope. One forty-eighth of the uses for each heat under 8, which pays 9/8 at 2 heats. */
    public static int headUsesSlope(Piece p, Makeup makeup) {
        if (p.grade == null) return -1;
        int fine = WorthRule.uses(makeup);
        if (p.crack) return fine * Worth.GRADE_SIXTEENTHS[Grade.ROUGH.ordinal()] / 16 * Worth.CRACK_FOURTHS / 4;
        return fine * Worth.GRADE_SIXTEENTHS[p.grade.ordinal()] / 16 * (SKIN_SLOPE_TOP - Math.min(p.heats, SKIN_SLOPE_HEATS)) / SKIN_SLOPE_PER;
    }

    /**
     * The uses of a finished head. This one function is the open question that is with AL (spec 0 and 7.1): the clean
     * skin as a step, built here until AL answers, or as a slope ({@link #headUsesSlope}). The fixtures carry both.
     */
    public static int headUses(Piece p, Makeup makeup) {
        return headUsesStep(p, makeup);
    }
}
