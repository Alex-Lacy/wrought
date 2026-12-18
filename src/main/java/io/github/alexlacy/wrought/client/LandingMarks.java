package io.github.alexlacy.wrought.client;

import io.github.alexlacy.wrought.smith.AimPreview;
import io.github.alexlacy.wrought.smith.Geometry;
import io.github.alexlacy.wrought.smith.rule.ForgeRule;
import io.github.alexlacy.wrought.smith.rule.Grid;
import io.github.alexlacy.wrought.smith.rule.Pattern;
import io.github.alexlacy.wrought.smith.rule.Piece;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.util.LightCoordsUtil;

/**
 * The hammer's landing marks: before every click, where each unit of metal would land ({@link AimPreview}). Drawn for
 * the aiming smith only.
 * <p>
 * One rule places every mark: it is drawn at the height of the top of its <em>giving</em> square, and without a depth
 * test, so taller metal never hides it. The piece is a relief seen from the side, and a mark laid on a low landing
 * square behind a lump would seem to sit on the lump.
 * <ul>
 * <li>The thin outline of the blow's footprint, at the height of the aimed cell. Aimed at metal that is the face's 3 by
 * 3 with the peen's line of 3 inside it.</li>
 * <li>Flatten: a cyan chevron for each unit, at the lip of the giving square, just outside the edge the metal crosses,
 * pointing outward. Several units over one edge are chevrons one behind the other.</li>
 * <li>Draw: a magenta line for each pair of giving and landing square, level from the giving square's centre to above
 * the landing square's centre, thicker for 2 units. It ends in a square mark, solid if the landing square is inside
 * the pattern's outline and hollow if it is outside. A thin stalk drops from the end mark to the top of the landing
 * square. The stalk alone is depth tested ({@link #stalks}): where a lump hides part of it, the landing is behind and
 * below.</li>
 * <li>Gather: white chevrons. Punch: a white ring and white chevrons toward the squares that take its metal.</li>
 * <li>A blow that would move no metal and no slag: the footprint dashed and grey, and no marks. A blow that would
 * only drive out slag shows the plain footprint: the pits already show the slag.</li>
 * </ul>
 * Aimed at metal either button may follow, so the flatten and the draw marks show together, the draw's thin lines over
 * the flatten's broad chevrons. Every mark is drawn over a slightly larger dark copy of itself, so it reads on
 * white-hot metal and on dark iron alike. The sizes are set for a cell about 13 pixels wide, which is what a smith
 * standing at the anvil sees on a 720-pixel-high window. Colours and shapes are placeholders.
 */
final class LandingMarks {
    private LandingMarks() {}

    static final int FLATTEN = 0xFF37D7F0, DRAW = 0xFFFF5FB4, WHITE = 0xFFFFFFFF, EDGE = 0xFF101014;
    static final int OUTLINE = 0xFF0E6B78, LINE_OF_3 = 0xFF7A2A58, NOTHING = 0xFF8C8C8C;
    /** How far the dark copy under a mark reaches past it, in cells. */
    private static final float GROW = 0.07f;
    private static final float EPS = 0.002f;

    private record Ctx(PieceRenderer.Pen pen, float base, Grid g, Pattern pattern) {
        float top(int x, int y) {
            return base + (Grid.inside(x, y) ? Geometry.drawnHeight(g, x, y) : 0) * (float) Geometry.UNIT + 4 * EPS;
        }
    }

    private static float[] pt(float x, float y, float h) {
        return new float[] {x, y, h};
    }

    /** Everything but the stalks, for the pass without a depth test. */
    static void draw(PieceRenderer.Pen pen, float base, Piece piece, AimPreview aim) {
        Ctx c = new Ctx(pen, base, piece.g, piece.pattern);
        float high = c.top(aim.cx(), aim.cy());
        if (aim.nothing()) {
            dashed(pen, aim.x0(), aim.y0(), aim.x1() + 1, aim.y1() + 1, high);
            return;
        }
        rect(pen, aim.x0(), aim.y0(), aim.x1() + 1, aim.y1() + 1, 0.1f, high, OUTLINE);
        boolean both = aim.second() != null;
        if (both) {
            ForgeRule.Dir r = aim.forward().right();
            int ax = Math.max(0, aim.cx() - Math.abs(r.x())), bx = Math.min(Grid.W - 1, aim.cx() + Math.abs(r.x()));
            int ay = Math.max(0, aim.cy() - Math.abs(r.y())), by = Math.min(Grid.H - 1, aim.cy() + Math.abs(r.y()));
            rect(pen, ax + 0.16f, ay + 0.16f, bx + 1 - 0.16f, by + 1 - 0.16f, 0.06f, high, LINE_OF_3);
        }
        // Each blow's dark copies first, then its colour. The draw's lines go over the flatten's chevrons.
        for (int pass = 0; pass < 2; pass++) blow(c, aim, aim.first(), pass == 0);
        if (both) for (int pass = 0; pass < 2; pass++) blow(c, aim, aim.second(), pass == 0);
    }

    /**
     * The stalks under the draw's end marks, for the depth-tested pass: each drops from the end mark, which floats at
     * the giving square's height, straight down to the top of the landing square. Two upright strips crossed, so it
     * shows from every side.
     */
    static void stalks(PieceRenderer.Pen pen, float base, Piece piece, AimPreview aim) {
        AimPreview.Blow draw = aim.second();
        if (draw == null || aim.nothing()) return;
        Ctx c = new Ctx(pen, base, piece.g, piece.pattern);
        int light = LightCoordsUtil.FULL_BRIGHT;
        float w = 0.08f;
        for (ForgeRule.Move m : count(draw).keySet()) {
            float x = m.dx() + 0.5f, y = m.dy() + 0.5f, high = c.top(m.sx(), m.sy()), low = c.top(m.dx(), m.dy());
            if (high - low < EPS) continue;
            pen.wall(x - w, y, x + w, y, low, high, DRAW, light);
            pen.wall(x, y - w, x, y + w, low, high, DRAW, light);
        }
    }

    private static Map<ForgeRule.Move, Integer> count(AimPreview.Blow blow) {
        Map<ForgeRule.Move, Integer> units = new LinkedHashMap<>();
        for (ForgeRule.Move m : blow.moves()) units.merge(m, 1, Integer::sum);
        return units;
    }

    private static void blow(Ctx c, AimPreview aim, AimPreview.Blow blow, boolean dark) {
        float grow = dark ? GROW : 0;
        switch (blow.what()) {
            case FLATTEN -> chevrons(c, blow, dark ? EDGE : FLATTEN, grow);
            case DRAW -> lines(c, blow, dark ? EDGE : DRAW, grow, dark);
            case GATHER -> chevrons(c, blow, dark ? EDGE : WHITE, grow);
            case PUNCH -> {
                if (blow.punched()) {
                    float h = c.top(aim.cx(), aim.cy());
                    rect(c.pen, aim.cx() + 0.14f - grow, aim.cy() + 0.14f - grow, aim.cx() + 0.86f + grow, aim.cy() + 0.86f + grow, 0.14f + 2 * grow, h,
                            dark ? EDGE : WHITE);
                }
                chevrons(c, blow, dark ? EDGE : WHITE, grow);
            }
            case NONE -> {}
        }
    }

    /** The outline of a rectangle of the grid, {@code w} wide, lying inside it. */
    private static void rect(PieceRenderer.Pen pen, float ax, float ay, float bx, float by, float w, float h, int argb) {
        int light = LightCoordsUtil.FULL_BRIGHT;
        pen.top(ax, ay, bx, ay + w, h, argb, light);
        pen.top(ax, by - w, bx, by, h, argb, light);
        pen.top(ax, ay + w, ax + w, by - w, h, argb, light);
        pen.top(bx - w, ay + w, bx, by - w, h, argb, light);
    }

    /** The footprint of a blow that would move nothing: the same outline in grey dashes. */
    private static void dashed(PieceRenderer.Pen pen, float ax, float ay, float bx, float by, float h) {
        int light = LightCoordsUtil.FULL_BRIGHT;
        float w = 0.1f, on = 0.3f, step = 0.5f;
        for (float x = ax + 0.1f; x < bx - 0.05f; x += step) {
            float e = Math.min(bx, x + on);
            pen.top(x, ay, e, ay + w, h, NOTHING, light);
            pen.top(x, by - w, e, by, h, NOTHING, light);
        }
        for (float y = ay + 0.1f; y < by - 0.05f; y += step) {
            float e = Math.min(by, y + on);
            pen.top(ax, y, ax + w, e, h, NOTHING, light);
            pen.top(bx - w, y, bx, e, h, NOTHING, light);
        }
    }

    /**
     * One chevron for each unit, at the lip of its giving square: just outside the edge the metal crosses, flat at
     * the giving square's height, pointing outward. Several units over one edge are chevrons one behind the other.
     */
    private static void chevrons(Ctx c, AimPreview.Blow blow, int argb, float grow) {
        for (Map.Entry<ForgeRule.Move, Integer> e : count(blow).entrySet()) {
            ForgeRule.Move m = e.getKey();
            int dx = Integer.signum(m.dx() - m.sx()), dy = Integer.signum(m.dy() - m.sy());
            if (dx != 0 && dy != 0) dy = 0;
            // A little way out from the middle of the giving square's edge.
            float mx = m.sx() + 0.5f + 0.77f * dx, my = m.sy() + 0.5f + 0.77f * dy;
            float h = c.top(m.sx(), m.sy());
            int n = e.getValue();
            for (int k = 0; k < n; k++) {
                float along = (k - (n - 1) / 2f) * 0.3f;
                chevron(c.pen, mx + dx * along, my + dy * along, dx, dy, h, grow, argb);
            }
        }
    }

    /** A broad chevron centred on (mx, my), pointing along (dx, dy), flat at height h. */
    private static void chevron(PieceRenderer.Pen pen, float mx, float my, int dx, int dy, float h, float grow, int argb) {
        float b = 0.24f + grow, f = 0.24f + grow * 1.4f, w = 0.36f + grow, t = 0.26f + grow * 2.4f;
        float px = -dy, py = dx;
        float[] outer = pt(mx + dx * f, my + dy * f, h), inner = pt(mx + dx * (f - t), my + dy * (f - t), h);
        for (int side = -1; side <= 1; side += 2) {
            float wx = mx - dx * b + px * w * side, wy = my - dy * b + py * w * side;
            pen.quad(pt(wx, wy, h), pt(wx + dx * t, wy + dy * t, h), outer, inner, argb);
        }
    }

    /**
     * One line for each pair of giving and landing square, level at the giving square's height from its centre to
     * above the landing square's centre, with a knob where it starts and a square mark at its end.
     */
    private static void lines(Ctx c, AimPreview.Blow blow, int argb, float grow, boolean dark) {
        for (Map.Entry<ForgeRule.Move, Integer> e : count(blow).entrySet()) {
            ForgeRule.Move m = e.getKey();
            float half = (e.getValue() >= 2 ? 0.17f : 0.09f) + grow;
            float ax = m.sx() + 0.5f, ay = m.sy() + 0.5f, bx = m.dx() + 0.5f, by = m.dy() + 0.5f;
            float h = c.top(m.sx(), m.sy());
            float len = (float) Math.hypot(bx - ax, by - ay);
            if (len < 0.01f) continue;
            float ux = (bx - ax) / len, uy = (by - ay) / len, px = -uy * half, py = ux * half;
            c.pen.quad(pt(ax + px, ay + py, h), pt(bx + px, by + py, h), pt(bx - px, by - py, h), pt(ax - px, ay - py, h), argb);
            float k = 0.15f + grow;
            c.pen.top(ax - k, ay - k, ax + k, ay + k, h, argb, LightCoordsUtil.FULL_BRIGHT);
            float q = 0.27f + grow;
            boolean inside = c.pattern == null || c.pattern.mark(m.dx(), m.dy()) != '.';
            if (inside || dark) c.pen.top(bx - q, by - q, bx + q, by + q, h, argb, LightCoordsUtil.FULL_BRIGHT);
            else rect(c.pen, bx - q, by - q, bx + q, by + q, 0.15f, h, argb);
        }
    }
}
