package io.github.alexlacy.wrought.smith.rule;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The blow rule: a port of the reference {@code wrought/anvil/forge_rule.py} (version 2), which it must match exactly.
 * {@code src/test/resources/forge_rule_fixtures.json} holds the reference's outputs. Integers only, nothing random.
 * <p>
 * {@code fwd} is the player's facing snapped to a grid axis: (1,0), (-1,0), (0,1) or (0,-1). A blow names its aimed
 * cell; there is no sub-cell position. The aimed cell may lie in the one-cell margin around the grid (the bare anvil
 * face beside the piece), where a blow can only be an edge blow or a miss.
 */
public final class ForgeRule {
    private ForgeRule() {}

    /** How far displaced metal may travel in one blow, in cells. */
    public static final int REACH = 4;
    /** An edge blow cannot pile a cell higher than this. */
    public static final int UPSET_MAX = 5;
    /** A cell this low or lower gives up no metal to the face or the peen. */
    public static final int THIN = 2;

    public enum Kind { FACE, PEEN }

    private static final int W = Grid.W, H = Grid.H;

    /** A direction on the grid. */
    public record Dir(int x, int y) {
        public static final Dir PX = new Dir(1, 0), NX = new Dir(-1, 0), PY = new Dir(0, 1), NY = new Dir(0, -1);

        public Dir right() {
            return new Dir(-y, x);
        }

        public Dir back() {
            return new Dir(-x, -y);
        }

        /** Forward, right, back, left. */
        public Dir[] four() {
            Dir r = right();
            return new Dir[] {this, r, back(), r.back()};
        }

        /** 0 to 3 for +x, -x, +y, -y. */
        public int index() {
            return x == 1 ? 0 : x == -1 ? 1 : y == 1 ? 2 : 3;
        }

        public static Dir byIndex(int i) {
            return switch (i & 3) {
                case 0 -> PX;
                case 1 -> NX;
                case 2 -> PY;
                default -> NY;
            };
        }
    }

    private record Room(int dist, int x, int y) {}

    /** From (x, y) along d, at most REACH cells: the first cell at least 2 lower than the source. The grid edge and eyes stop the walk. */
    private static Room walk(Grid g, int x, int y, Dir d) {
        int src = g.h[y * W + x];
        for (int k = 1; k <= REACH; k++) {
            x += d.x;
            y += d.y;
            if (!Grid.inside(x, y) || g.eye[y * W + x]) return null;
            if (g.h[y * W + x] <= src - 2) return new Room(k, x, y);
        }
        return null;
    }

    /** Among dirs (in order), the destination that is nearest, then lowest. Earlier directions win ties. */
    private static Room nearestRoom(Grid g, int x, int y, List<Dir> dirs) {
        Room best = null;
        int bestH = 0;
        for (Dir d : dirs) {
            Room n = walk(g, x, y, d);
            if (n == null) continue;
            int nh = g.h[n.y * W + n.x];
            if (best == null || n.dist < best.dist || (n.dist == best.dist && nh < bestH)) {
                best = n;
                bestH = nh;
            }
        }
        return best;
    }

    /** Tallest first, then nearest the aimed cell, then by y, then by x. */
    private static List<int[]> order(Grid g, List<int[]> cells, int cx, int cy) {
        List<int[]> out = new ArrayList<>(cells);
        out.sort(Comparator.<int[]>comparingInt(c -> -g.h[c[1] * W + c[0]])
                .thenComparingInt(c -> (c[0] - cx) * (c[0] - cx) + (c[1] - cy) * (c[1] - cy))
                .thenComparingInt(c -> c[1])
                .thenComparingInt(c -> c[0]));
        return out;
    }

    /** The cells under a face blow: the 3 by 3 around the aimed cell that are in the grid and not eyes. */
    public static List<int[]> brushFace(Grid g, int cx, int cy) {
        List<int[]> out = new ArrayList<>(9);
        for (int y = cy - 1; y <= cy + 1; y++)
            for (int x = cx - 1; x <= cx + 1; x++)
                if (Grid.inside(x, y) && !g.eye[y * W + x]) out.add(new int[] {x, y});
        return out;
    }

    /** The cells under a peen blow: a line of 3 across the facing. */
    public static List<int[]> brushPeen(Grid g, int cx, int cy, Dir fwd) {
        Dir r = fwd.right();
        List<int[]> out = new ArrayList<>(3);
        for (int k = -1; k <= 1; k++) {
            int x = cx + k * r.x, y = cy + k * r.y;
            if (Grid.inside(x, y) && !g.eye[y * W + x]) out.add(new int[] {x, y});
        }
        return out;
    }

    /**
     * Hammer face on metal. Each cell taller than THIN gives up at most 1 unit, to the nearest room in a direction that
     * does not point back at the aimed cell.
     */
    static int face(Grid g, int cx, int cy, int budget, Dir fwd) {
        int moved = 0;
        for (int[] c : order(g, brushFace(g, cx, cy), cx, cy)) {
            if (moved >= budget) break;
            int x = c[0], y = c[1];
            if (g.h[y * W + x] <= THIN) continue;
            int ox = x - cx, oy = y - cy;
            List<Dir> dirs = new ArrayList<>(4);
            for (Dir d : fwd.four()) if (d.x * ox + d.y * oy >= 0) dirs.add(d);
            Room n = nearestRoom(g, x, y, dirs);
            if (n != null) {
                g.h[y * W + x]--;
                g.h[n.y * W + n.x]++;
                moved++;
            }
        }
        return moved;
    }

    /**
     * Peen on metal. Metal moves only forward or back. Two passes. When forward and back are equally good they take
     * turns, forward first; the turn is kept across the whole blow and moves on only at a tie.
     */
    static int peen(Grid g, int cx, int cy, int budget, Dir fwd) {
        Dir back = fwd.back();
        List<int[]> cells = order(g, brushPeen(g, cx, cy, fwd), cx, cy);
        int moved = 0, turn = 0;
        for (int pass = 0; pass < 2; pass++) {
            for (int[] c : cells) {
                if (moved >= budget) return moved;
                int x = c[0], y = c[1];
                if (g.h[y * W + x] <= THIN) continue;
                Room a = walk(g, x, y, fwd), b = walk(g, x, y, back);
                if (a == null && b == null) continue;
                Room n;
                if (a != null && b != null) {
                    int ha = g.h[a.y * W + a.x], hb = g.h[b.y * W + b.x];
                    if (a.dist == b.dist && ha == hb) {
                        n = turn % 2 == 0 ? a : b;
                        turn++;
                    } else {
                        n = a.dist < b.dist || (a.dist == b.dist && ha < hb) ? a : b;
                    }
                } else {
                    n = a != null ? a : b;
                }
                g.h[y * W + x]--;
                g.h[n.y * W + n.x]++;
                moved++;
            }
        }
        return moved;
    }

    /**
     * The side an edge blow drives in: of the four sides of the (empty) aimed cell whose neighbour holds metal, the one
     * with the most metal across its 3 cells. Earlier directions win ties. Null is a miss.
     */
    public static Dir upsetDir(Grid g, int cx, int cy, Dir fwd) {
        Dir best = null;
        int bestW = 0;
        for (Dir d : fwd.four()) {
            int x = cx + d.x, y = cy + d.y;
            if (!Grid.inside(x, y) || g.eye[y * W + x] || g.h[y * W + x] < 1) continue;
            Dir p = d.right();
            int w = 0;
            for (int k = -1; k <= 1; k++) {
                int sx = x + k * p.x, sy = y + k * p.y;
                if (Grid.inside(sx, sy) && !g.eye[sy * W + sx]) w += g.h[sy * W + sx];
            }
            if (best == null || w > bestW) {
                best = d;
                bestW = w;
            }
        }
        return best;
    }

    /** The 3 edge cells an edge blow on side d of the aimed cell strikes: the middle, the one left of the push, the one right of it. */
    public static int[][] upsetCells(int cx, int cy, Dir d) {
        int x0 = cx + d.x, y0 = cy + d.y;
        Dir p = d.right();
        return new int[][] {{x0, y0}, {x0 - p.x, y0 - p.y}, {x0 + p.x, y0 + p.y}};
    }

    /** Edge blow: the 3 edge cells each push 1 unit one cell further in, twice over. Any height moves, even 1. */
    static int upset(Grid g, int cx, int cy, int budget, Dir d) {
        int[][] cells = upsetCells(cx, cy, d);
        int moved = 0;
        for (int pass = 0; pass < 2; pass++) {
            for (int[] c : cells) {
                if (moved >= budget) return moved;
                int x = c[0], y = c[1];
                if (!Grid.inside(x, y) || g.eye[y * W + x] || g.h[y * W + x] < 1) continue;
                int nx = x + d.x, ny = y + d.y;
                if (!Grid.inside(nx, ny) || g.eye[ny * W + nx] || g.h[ny * W + nx] >= UPSET_MAX) continue;
                int i = y * W + x, ni = ny * W + nx;
                g.h[i]--;
                g.h[ni]++;
                if (g.h[i] == 0 && g.slag[i] != 0) {
                    g.slag[ni] = Math.min(3, g.slag[ni] + g.slag[i]);
                    g.slag[i] = 0;
                }
                moved++;
            }
        }
        return moved;
    }

    /**
     * Punch one cell through. 1 unit is lost as the slug; the rest goes to the four neighbours in turn (forward, right,
     * back, left). A unit with nowhere to go is lost. Returns the units lost.
     */
    static int punch(Grid g, int x, int y, Dir fwd) {
        Dir[] dirs = fwd.four();
        int i0 = y * W + x;
        int units = g.h[i0];
        int lost = units > 0 ? 1 : 0;
        units -= lost;
        g.h[i0] = 0;
        g.slag[i0] = 0;
        g.eye[i0] = true;
        int i = 0, idle = 0;
        while (units > 0 && idle < 4) {
            Dir d = dirs[i % 4];
            int nx = x + d.x, ny = y + d.y;
            i++;
            if (Grid.inside(nx, ny) && !g.eye[ny * W + nx] && g.h[ny * W + nx] < Grid.HMAX) {
                g.h[ny * W + nx]++;
                units--;
                idle = 0;
            } else {
                idle++;
            }
        }
        return lost + units;
    }

    private static int expelSlag(Grid g, List<int[]> cells) {
        int out = 0;
        for (int[] c : cells) {
            int i = c[1] * W + c[0];
            if (g.slag[i] > 0) {
                g.slag[i]--;
                out++;
            }
        }
        return out;
    }

    /**
     * Scale, crumbling and burning: take units one at a time from the tallest of the cells (ties: y, then x). Only cells
     * taller than {@code floor} can lose. A cell that reaches 0 loses its slag. Null cells means the whole grid.
     */
    static int loseFromTallest(Grid g, List<int[]> cells, int units, int floor) {
        int lost = 0;
        for (int u = 0; u < units; u++) {
            int best = -1, bestH = floor;
            if (cells == null) {
                for (int i = 0; i < Grid.CELLS; i++)
                    if (g.h[i] > bestH) {
                        bestH = g.h[i];
                        best = i;
                    }
            } else {
                for (int[] c : cells) {
                    int i = c[1] * W + c[0];
                    if (g.h[i] > bestH || (g.h[i] == bestH && best >= 0 && i < best)) {
                        bestH = g.h[i];
                        best = i;
                    }
                }
            }
            if (best < 0) break;
            g.h[best]--;
            if (g.h[best] == 0) g.slag[best] = 0;
            lost++;
        }
        return lost;
    }

    /** Scale as the first blow of a heat knocks it off, for the aim marker: the units lost, or 0 if none is owed. */
    public static int shedScale(Piece p, WorkingTable metal) {
        if (!p.scaleDue) return 0;
        p.scaleDue = false;
        return loseFromTallest(p.g, null, metal.scale(), THIN);
    }

    /** Call when the piece is taken out of a fire. A heat is counted, and scale is owed, at Red or hotter. */
    public static void leaveFire(Piece p, HeatState state) {
        if (state.atLeast(HeatState.RED)) {
            p.heats++;
            p.scaleDue = true;
        }
    }

    private static List<BlowEvent> regrade(Piece p, List<BlowEvent> ev) {
        // A bloom has no grade, however well it fills the pattern: a head must be sound iron.
        Grade now = p.gradeNow();
        if (now != p.grade) {
            p.grade = now;
            ev.add(BlowEvent.grade(now));
        }
        return ev;
    }

    /** Each full second a piece spends above its burn point in the fire: 1 unit off the tallest cell. */
    public static List<BlowEvent> burn(Piece p) {
        List<BlowEvent> ev = new ArrayList<>();
        ev.add(BlowEvent.of(BlowEvent.Kind.BURN, loseFromTallest(p.g, null, 1, 0)));
        return regrade(p, ev);
    }

    public static List<BlowEvent> setPattern(Piece p, Pattern pattern) {
        p.pattern = pattern;
        return regrade(p, new ArrayList<>());
    }

    /** Whether the events are a miss, a gap or a punch refused on a bloom: nothing changed and no blow was counted. */
    public static boolean uncounted(List<BlowEvent> ev) {
        if (ev.size() != 1) return false;
        BlowEvent.Kind k = ev.get(0).kind();
        return k == BlowEvent.Kind.MISS || k == BlowEvent.Kind.GAP || k == BlowEvent.Kind.RAW;
    }

    /**
     * One hammer blow. Returns the events, for sounds, sparks and messages. The order of the steps is part of the rule.
     * A miss, a gap or a punch aimed at a bloom changes nothing and is not counted as a blow.
     */
    public static List<BlowEvent> blow(Piece p, Kind kind, int cx, int cy, Dir fwd, HeatState state, boolean punchHeld, WorkingTable metal) {
        boolean wasBloom = p.isBloom();
        List<BlowEvent> ev = strike(p, kind, cx, cy, fwd, state, punchHeld, metal);
        if (uncounted(ev)) return ev;
        if (wasBloom && !p.isBloom()) ev.add(BlowEvent.of(BlowEvent.Kind.BILLET));
        return regrade(p, ev);
    }

    private static List<BlowEvent> one(BlowEvent.Kind kind) {
        List<BlowEvent> ev = new ArrayList<>(1);
        ev.add(BlowEvent.of(kind));
        return ev;
    }

    /** What kind of blow an aim would be, without striking: for the aim marker and the server's sounds. */
    public enum Aim { MISS, GAP, PUNCH, EDGE, METAL }

    public static Aim aim(Piece p, int cx, int cy, Dir fwd, boolean punchHeld) {
        Grid g = p.g;
        boolean onGrid = Grid.inside(cx, cy);
        char mark = p.pattern != null && onGrid ? p.pattern.mark(cx, cy) : '.';
        if (punchHeld && mark == 'E' && !g.eye[cy * W + cx]) return Aim.PUNCH;
        if (!onGrid || g.h[cy * W + cx] == 0) {
            if (onGrid && g.eye[cy * W + cx]) return Aim.MISS;
            if (mark != '.') return Aim.GAP;
            return upsetDir(g, cx, cy, fwd) == null ? Aim.MISS : Aim.EDGE;
        }
        return Aim.METAL;
    }

    private static List<BlowEvent> strike(Piece p, Kind kind, int cx, int cy, Dir fwd, HeatState state, boolean punchHeld, WorkingTable metal) {
        Grid g = p.g;
        List<BlowEvent> ev = new ArrayList<>();
        Aim aim = aim(p, cx, cy, fwd, punchHeld);
        // 0. A bloom cannot be punched. Nothing happens and the blow is not counted.
        if (aim == Aim.PUNCH && p.isBloom()) return one(BlowEvent.Kind.RAW);
        // 1. Miss and gap. An empty aimed cell gives an edge blow only if it is not a punched eye, not a cell of the
        //    pattern, and has metal on one of its four sides.
        if (aim == Aim.MISS) return one(BlowEvent.Kind.MISS);
        if (aim == Aim.GAP) return one(BlowEvent.Kind.GAP);
        boolean isPunch = aim == Aim.PUNCH;
        Dir edge = aim == Aim.EDGE ? upsetDir(g, cx, cy, fwd) : null;
        p.blows++;

        // 2. A bloom struck below its slag heat crumbles. Nothing else happens.
        if (p.isBloom() && !metal.slagRuns(state)) {
            ev.add(BlowEvent.of(BlowEvent.Kind.CRUMBLE));
            ev.add(BlowEvent.of(BlowEvent.Kind.LOST, loseFromTallest(g, brushFace(g, cx, cy), metal.crumble(state), 0)));
            return ev;
        }

        // 3. A dark billet does not move. The second dark blow in a row cracks it.
        if (state == HeatState.DARK) {
            p.cold = Math.min(p.cold + 1, metal.coldBlowsToCrack());
            ev.add(BlowEvent.of(BlowEvent.Kind.COLD));
            if (p.cold >= metal.coldBlowsToCrack() && !p.crack) {
                p.crack = true;
                ev.add(BlowEvent.of(BlowEvent.Kind.CRACK));
            }
            return ev;
        }
        p.cold = 0;

        // 4. Scale: the first blow of a heat knocks scale off the tallest cells of the whole piece, never off a cell of
        //    height THIN or less.
        if (p.scaleDue) {
            p.scaleDue = false;
            ev.add(BlowEvent.of(BlowEvent.Kind.SCALE, loseFromTallest(g, null, metal.scale(), THIN)));
        }

        // 5. Punch.
        if (isPunch) {
            if (!state.atLeast(metal.punchFrom())) ev.add(BlowEvent.of(BlowEvent.Kind.PUNCH_TOO_COLD));
            else ev.add(BlowEvent.of(BlowEvent.Kind.PUNCH, punch(g, cx, cy, fwd)));
            return ev;
        }

        // 6. Slag leaves from under the hammer at slag heat: the 3 by 3 for a face blow or an edge blow, the line of 3
        //    for a peen blow.
        boolean bloomNow = p.isBloom();
        if (metal.slagRuns(state)) {
            List<int[]> cells = kind == Kind.PEEN && edge == null ? brushPeen(g, cx, cy, fwd) : brushFace(g, cx, cy);
            int out = expelSlag(g, cells);
            if (out > 0) ev.add(BlowEvent.of(BlowEvent.Kind.SLAG, out));
        }

        // 7. Metal moves. The bloom cap applies if the piece was a bloom when the blow began.
        int budget = metal.budget(state);
        if (bloomNow) budget = Math.min(budget, metal.bloomBudget());
        if (edge != null) ev.add(BlowEvent.of(BlowEvent.Kind.UPSET, upset(g, cx, cy, budget, edge)));
        else if (kind == Kind.FACE) ev.add(BlowEvent.of(BlowEvent.Kind.FACE, face(g, cx, cy, budget, fwd)));
        else ev.add(BlowEvent.of(BlowEvent.Kind.PEEN, peen(g, cx, cy, budget, fwd)));

        // 8. A blow at welding heat closes a crack.
        if (p.crack && metal.healAt(state)) {
            p.crack = false;
            ev.add(BlowEvent.of(BlowEvent.Kind.HEAL));
        }
        return ev;
    }
}
