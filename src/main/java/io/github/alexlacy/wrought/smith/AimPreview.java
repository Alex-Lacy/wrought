package io.github.alexlacy.wrought.smith;

import io.github.alexlacy.wrought.smith.rule.BlowEvent;
import io.github.alexlacy.wrought.smith.rule.ForgeRule;
import io.github.alexlacy.wrought.smith.rule.Grid;
import io.github.alexlacy.wrought.smith.rule.HeatState;
import io.github.alexlacy.wrought.smith.rule.Piece;
import io.github.alexlacy.wrought.smith.rule.WorkingTable;
import java.util.ArrayList;
import java.util.List;

/**
 * What the hammer's aim marker shows: the blow's footprint, and inside it only the cells the blow would change. Worked
 * out by running the blow rule on a copy of the piece, so it always agrees with the rule. The server never uses it.
 * <ul>
 * <li>{@code cx, cy} is the aimed cell, which may lie in the margin of bare anvil round the grid.</li>
 * <li>The footprint is the rectangle of cells {@code x0..x1, y0..y1}: the face's 3 by 3 on metal, the 3 edge cells of an
 * edge blow, and the aimed cell alone for a punch, a gap or a miss.</li>
 * <li>Aimed at metal, it shows both blows at once, since either button may follow: {@link #face} for the face and
 * {@link #peen} for the peen's line of 3.</li>
 * <li>A cell that would give up metal is {@link Change#METAL}; one that would only lose slag is {@link Change#SLAG}. A
 * blow that would do nothing leaves every cell at {@link Change#NONE}.</li>
 * </ul>
 * Scale that is owed comes off first, as it does in the real blow, and is not counted as the blow's doing.
 */
public record AimPreview(ForgeRule.Aim aim, int cx, int cy, int x0, int y0, int x1, int y1, List<Cell> face, List<Cell> peen, ForgeRule.Dir forward) {
    public enum Change { NONE, SLAG, METAL }

    /** One covered cell and what the blow would do to it. */
    public record Cell(int x, int y, Change change) {}

    /** The marker for an aim at cell {@code cx, cy}. Null if the cell is beyond the margin round the grid. */
    public static AimPreview of(Piece p, int cx, int cy, ForgeRule.Dir fwd, HeatState state, boolean punchHeld, WorkingTable table) {
        if (cx < -1 || cx > Grid.W || cy < -1 || cy > Grid.H) return null;
        ForgeRule.Aim aim = ForgeRule.aim(p, cx, cy, fwd, punchHeld);
        List<Cell> face = new ArrayList<>(), peen = new ArrayList<>();
        int x0 = cx, y0 = cy, x1 = cx, y1 = cy;
        switch (aim) {
            case MISS, GAP -> {}
            case PUNCH -> face.add(new Cell(cx, cy, changes(p, ForgeRule.Kind.FACE, cx, cy, fwd, state, punchHeld, table)[cy * Grid.W + cx]));
            case EDGE -> {
                Change[] by = changes(p, ForgeRule.Kind.FACE, cx, cy, fwd, state, punchHeld, table);
                x0 = y0 = Integer.MAX_VALUE;
                x1 = y1 = Integer.MIN_VALUE;
                for (int[] c : ForgeRule.upsetCells(cx, cy, ForgeRule.upsetDir(p.g, cx, cy, fwd))) {
                    if (!Grid.inside(c[0], c[1])) continue;
                    face.add(new Cell(c[0], c[1], by[c[1] * Grid.W + c[0]]));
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
                Change[] byFace = changes(p, ForgeRule.Kind.FACE, cx, cy, fwd, state, punchHeld, table);
                for (int[] c : ForgeRule.brushFace(p.g, cx, cy)) face.add(new Cell(c[0], c[1], byFace[c[1] * Grid.W + c[0]]));
                Change[] byPeen = changes(p, ForgeRule.Kind.PEEN, cx, cy, fwd, state, punchHeld, table);
                for (int[] c : ForgeRule.brushPeen(p.g, cx, cy, fwd)) peen.add(new Cell(c[0], c[1], byPeen[c[1] * Grid.W + c[0]]));
            }
        }
        return new AimPreview(aim, cx, cy, x0, y0, x1, y1, face, peen, fwd);
    }

    /** Whether the blow of that button would change anything at all. */
    public boolean doesNothing() {
        for (Cell c : face) if (c.change != Change.NONE) return false;
        for (Cell c : peen) if (c.change != Change.NONE) return false;
        return true;
    }

    /**
     * What this blow would do to each cell. Owed scale comes off first and is not the blow's doing. A cell that loses
     * height, or is punched through, gives metal; a cell that only loses slag is marked apart. A blow that would
     * crumble a bloom, strike dark metal, or not count at all changes nothing worth aiming for.
     */
    static Change[] changes(Piece p, ForgeRule.Kind kind, int cx, int cy, ForgeRule.Dir fwd, HeatState state, boolean punchHeld, WorkingTable table) {
        Change[] out = new Change[Grid.W * Grid.H];
        java.util.Arrays.fill(out, Change.NONE);
        Piece copy = p.copy();
        List<BlowEvent> events = ForgeRule.blow(copy, kind, cx, cy, fwd, state, punchHeld, table);
        if (ForgeRule.uncounted(events)) return out;
        for (BlowEvent e : events) if (e.kind() == BlowEvent.Kind.CRUMBLE || e.kind() == BlowEvent.Kind.COLD) return out;
        // The piece as it stands once the owed scale is off: the blow is measured against that.
        Piece base = p.copy();
        ForgeRule.shedScale(base, table);
        for (int y = 0; y < Grid.H; y++) {
            for (int x = 0; x < Grid.W; x++) {
                int i = y * Grid.W + x;
                if (copy.g.h(x, y) < base.g.h(x, y) || copy.g.eye(x, y) != base.g.eye(x, y)) out[i] = Change.METAL;
                else if (copy.g.slag(x, y) < base.g.slag(x, y)) out[i] = Change.SLAG;
            }
        }
        return out;
    }
}
