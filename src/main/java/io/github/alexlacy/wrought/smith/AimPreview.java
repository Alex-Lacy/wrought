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
 * What the hammer's aim marker shows: the cells a blow would cover, and which of them would give up metal. Worked out
 * by running the blow rule on a copy of the piece, so it always agrees with the rule. The server never uses it.
 * <ul>
 * <li>Aimed at metal, it shows both blows at once: the face's 3 by 3 and the peen's line of 3.</li>
 * <li>Aimed at an empty cell beside metal, the 3 edge cells. Aimed at a red ring with the punch held, that one cell.</li>
 * <li>A gap or a miss: the aimed cell alone, dim.</li>
 * </ul>
 */
public record AimPreview(ForgeRule.Aim aim, List<Cell> face, List<Cell> peen, ForgeRule.Dir forward) {
    /** One covered cell. {@code gives} is whether the blow would take metal from it. */
    public record Cell(int x, int y, boolean gives) {}

    /** The marker for an aim at cell {@code cx, cy}. Null if the cell is beyond the margin round the grid. */
    public static AimPreview of(Piece p, int cx, int cy, ForgeRule.Dir fwd, HeatState state, boolean punchHeld, WorkingTable table) {
        if (cx < -1 || cx > Grid.W || cy < -1 || cy > Grid.H) return null;
        ForgeRule.Aim aim = ForgeRule.aim(p, cx, cy, fwd, punchHeld);
        List<Cell> face = new ArrayList<>(), peen = new ArrayList<>();
        switch (aim) {
            case MISS, GAP -> face.add(new Cell(cx, cy, false));
            case PUNCH -> {
                boolean[] gives = gives(p, ForgeRule.Kind.FACE, cx, cy, fwd, state, punchHeld, table);
                face.add(new Cell(cx, cy, gives[cy * Grid.W + cx]));
            }
            case EDGE -> {
                boolean[] gives = gives(p, ForgeRule.Kind.FACE, cx, cy, fwd, state, punchHeld, table);
                for (int[] c : ForgeRule.upsetCells(cx, cy, ForgeRule.upsetDir(p.g, cx, cy, fwd)))
                    if (Grid.inside(c[0], c[1])) face.add(new Cell(c[0], c[1], gives[c[1] * Grid.W + c[0]]));
            }
            case METAL -> {
                boolean[] byFace = gives(p, ForgeRule.Kind.FACE, cx, cy, fwd, state, punchHeld, table);
                for (int[] c : ForgeRule.brushFace(p.g, cx, cy)) face.add(new Cell(c[0], c[1], byFace[c[1] * Grid.W + c[0]]));
                boolean[] byPeen = gives(p, ForgeRule.Kind.PEEN, cx, cy, fwd, state, punchHeld, table);
                for (int[] c : ForgeRule.brushPeen(p.g, cx, cy, fwd)) peen.add(new Cell(c[0], c[1], byPeen[c[1] * Grid.W + c[0]]));
            }
        }
        return new AimPreview(aim, face, peen, fwd);
    }

    /**
     * The cells that would lose height to this blow. Scale is left out (it is not the blow's doing), and a blow that
     * would crumble a bloom or strike dark metal shapes nothing, so it gives nothing.
     */
    static boolean[] gives(Piece p, ForgeRule.Kind kind, int cx, int cy, ForgeRule.Dir fwd, HeatState state, boolean punchHeld, WorkingTable table) {
        boolean[] out = new boolean[Grid.W * Grid.H];
        Piece copy = p.copy();
        copy.scaleDue = false;
        List<BlowEvent> events = ForgeRule.blow(copy, kind, cx, cy, fwd, state, punchHeld, table);
        for (BlowEvent e : events)
            if (e.kind() == BlowEvent.Kind.CRUMBLE || e.kind() == BlowEvent.Kind.COLD || e.kind() == BlowEvent.Kind.MISS || e.kind() == BlowEvent.Kind.GAP) return out;
        for (int y = 0; y < Grid.H; y++)
            for (int x = 0; x < Grid.W; x++) out[y * Grid.W + x] = copy.g.h(x, y) < p.g.h(x, y);
        return out;
    }
}
