package wrought.smith;

import wrought.smith.rule.AnvilRule;
import wrought.smith.rule.BlowEvent;
import wrought.smith.rule.ForgeRule;
import wrought.smith.rule.Grid;
import wrought.smith.rule.HeatState;
import wrought.smith.rule.Piece;
import wrought.smith.rule.WorkingTable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the hammer's landing marks show for one aim: the blow's footprint and, for each blow that could follow the
 * click, exactly where every unit of metal would land. It is worked out by running the whole blow rule on a copy of
 * the piece, scale included, so it is what the server will do. The server never uses it.
 * <ul>
 * <li>{@code cx, cy} is the aimed cell, which may lie in the margin of bare anvil round the grid.</li>
 * <li>The footprint is the rectangle of cells {@code x0..x1, y0..y1}: the face's 3 by 3 on metal, the 3 edge cells of a
 * gather, and the aimed cell alone for a punch, a gap or a miss.</li>
 * <li>Aimed at metal, either button may follow, so there are two blows: {@link #first} is the flatten and
 * {@link #second} the draw. Any other aim gives the same blow from both buttons: {@link #first} alone.</li>
 * </ul>
 */
public record AimPreview(ForgeRule.Aim aim, int cx, int cy, int x0, int y0, int x1, int y1, Blow first, Blow second, ForgeRule.Dir forward, boolean hotShort) {
    /** The player's words for a blow. */
    public enum What { FLATTEN, DRAW, GATHER, PUNCH, NONE }

    /**
     * One blow as it would fall. {@code moves} are its unit moves in the order they would happen: a square may both
     * give and receive. {@code slag} is whether it would push any slag, which the marks do not show: the pits
     * already do. {@code punched} is whether a punch would go through. {@code units} is the same moves counted: how
     * many units each distinct move carries, in the order they first happen, worked out once for the marks.
     */
    public record Blow(What what, List<ForgeRule.Move> moves, Map<ForgeRule.Move, Integer> units, boolean slag, boolean punched, boolean hotShort) {
        public Blow(What what, List<ForgeRule.Move> moves, boolean slag, boolean punched) {
            this(what, List.copyOf(moves), units(moves), slag, punched, false);
        }

        private static Map<ForgeRule.Move, Integer> units(List<ForgeRule.Move> moves) {
            Map<ForgeRule.Move, Integer> units = new LinkedHashMap<>();
            for (ForgeRule.Move m : moves) units.merge(m, 1, Integer::sum);
            return Collections.unmodifiableMap(units);
        }

        /** Whether this blow would move no metal and no slag. */
        public boolean nothing() {
            return moves.isEmpty() && !slag && !punched;
        }
    }

    /** The marks for an aim at cell {@code cx, cy}. Null if the cell is beyond the margin round the grid. */
    public static AimPreview of(Piece p, int cx, int cy, ForgeRule.Dir fwd, HeatState state, boolean punchHeld, boolean free, WorkingTable table) {
        if (cx < -1 || cx > Grid.W || cy < -1 || cy > Grid.H) return null;
        ForgeRule.Aim aim = ForgeRule.aim(p, cx, cy, fwd, punchHeld, free);
        int x0 = cx, y0 = cy, x1 = cx, y1 = cy;
        Blow first, second = null;
        switch (aim) {
            case EDGE -> {
                // Both buttons give the same blow beside the piece: it is worked out once.
                first = blow(p, What.GATHER, ForgeRule.Kind.FACE, cx, cy, fwd, state, punchHeld, free, table);
                x0 = y0 = Integer.MAX_VALUE;
                x1 = y1 = Integer.MIN_VALUE;
                for (int[] c : ForgeRule.upsetCells(cx, cy, ForgeRule.upsetDir(p.g, cx, cy, fwd))) {
                    if (!Grid.inside(c[0], c[1])) continue;
                    x0 = Math.min(x0, c[0]);
                    y0 = Math.min(y0, c[1]);
                    x1 = Math.max(x1, c[0]);
                    y1 = Math.max(y1, c[1]);
                }
            }
            case METAL -> {
                x0 = Math.max(0, cx - 1);
                y0 = Math.max(0, cy - 1);
                x1 = Math.min(Grid.W - 1, cx + 1);
                y1 = Math.min(Grid.H - 1, cy + 1);
                first = blow(p, What.FLATTEN, ForgeRule.Kind.FACE, cx, cy, fwd, state, punchHeld, free, table);
                second = blow(p, What.DRAW, ForgeRule.Kind.PEEN, cx, cy, fwd, state, punchHeld, free, table);
            }
            case PUNCH -> first = blow(p, What.PUNCH, ForgeRule.Kind.FACE, cx, cy, fwd, state, punchHeld, free, table);
            default -> first = new Blow(What.NONE, List.of(), false, false);
        }
        // A hot-short blow moves nothing and crumbles the piece: its dashed footprint is drawn in orange.
        return new AimPreview(aim, cx, cy, x0, y0, x1, y1, first, second, fwd, first.hotShort() || (second != null && second.hotShort()));
    }

    /** Whether no blow from this aim would move metal or slag: the footprint is then drawn dashed, in grey, or in orange for a hot-short blow. */
    public boolean nothing() {
        return first.nothing() && (second == null || second.nothing());
    }

    /** Runs the blow on a copy and reads off its moves and whether slag would leave. */
    private static Blow blow(Piece p, What what, ForgeRule.Kind kind, int cx, int cy, ForgeRule.Dir fwd, HeatState state, boolean punchHeld, boolean free,
                             WorkingTable table) {
        Piece copy = p.copy();
        List<ForgeRule.Move> moves = new ArrayList<>();
        boolean wasBloom = p.isBloom();
        List<BlowEvent> events = AnvilRule.blow(copy, kind, cx, cy, fwd, state, punchHeld, free, table, moves);
        boolean punched = false;
        for (BlowEvent e : events) if (e.kind() == BlowEvent.Kind.PUNCH) punched = true;
        // Slag that only slides toward the edge is the blow doing something too.
        boolean slag = !java.util.Arrays.equals(copy.g.slagRows(), p.g.slagRows());
        boolean hotShort = false;
        for (BlowEvent e : events) if (e.kind() == BlowEvent.Kind.CRUMBLE && !wasBloom) hotShort = true;
        return new Blow(what, List.copyOf(moves), Blow.units(moves), slag, punched, hotShort);
    }
}
