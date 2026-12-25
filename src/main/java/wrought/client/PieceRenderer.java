package wrought.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import wrought.Wrought;
import wrought.smith.AimPreview;
import wrought.smith.Geometry;
import wrought.smith.PieceBlockEntity;
import wrought.smith.PieceHolderBlock;
import wrought.smith.Pieces;
import wrought.smith.SmithContent;
import wrought.smith.StoneAnvilBlock;
import wrought.smith.rule.Grid;
import wrought.smith.rule.Heat;
import wrought.smith.rule.HeatState;
import wrought.smith.rule.AnvilRule;
import wrought.smith.rule.Pattern;
import wrought.smith.rule.Piece;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Draws the piece on a stone anvil or resting on a block, straight from its grid: one box per cell, as tall as the
 * cell's height, in the piece's heat colour and full-bright while it glows. Tops are shaded by height, thick metal
 * brightest, and the sides are a step darker than the top, so heights can be read from above and from the side. A
 * cell that holds slag stands taller by its slag, with a dark crusted top and pits, and sinks as the slag is driven
 * out; when its last slag leaves, it flashes. A crack is a dark line. Over a workpiece, for everyone: every cell of the pattern (wanted, filled or an eye to punch), and a green line
 * round it once it is met. For the smith holding the hammer only: the landing marks ({@link LandingMarks}). A finished
 * head is drawn bare. Placeholder look, flat colour.
 */
public class PieceRenderer implements BlockEntityRenderer<PieceBlockEntity, PieceRenderer.State> {
    /** One white pixel, tinted by vertex colour. */
    static final Identifier WHITE = Wrought.id("textures/misc/white.png");
    static final RenderType TYPE = RenderTypes.entityCutout(WHITE);
    /** Flat colour with no depth test, drawn after the metal: for the green edge and the landing marks, which taller metal must not hide. */
    static final RenderType OVER = RenderTypes.textSeeThrough(WHITE);

    // Placeholder colours. Dark metal by item; the markers.
    static final int WORKPIECE_DARK = 0x5E5A5C, ROUGH_HEAD = 0x4A4648, HEAD = 0x9A9AA0, PIT = 0x1E1A18, CRACK = 0x120E0C, CRUST = 0x2A211C;
    /**
     * How far a slag-holding cell's top is darkened toward the crust colour, by heat state from Dark to White. The
     * hotter the piece, the thinner the crust shows, so the heat colour is still what the smith reads: a crusted White
     * cell stays brighter than a clean Yellow one.
     */
    static final float[] CRUST_SHARE = {0.55f, 0.55f, 0.35f, 0.2f, 0.15f};
    /** How long a cell flashes when its last slag leaves. */
    static final int CLEAN_FLASH_TICKS = 2;
    static final int DOT = 0xFFFFFF, DOT_BACK = 0x000000, RING = 0xE02020, MET = 0x30D040, MET_FLASH = 0xFFFFFF;
    /** The groove cut round a full bar square. Placeholder art. */
    static final int GROOVE = 0x161210;
    /** A bar square's box that is neither the next one nor full. Placeholder art. */
    static final int BOX = 0x9A9AA0;
    /** The dot on thick metal. Placeholder art. */
    static final int GOLD = 0xFFC400;
    /** How long the outline flashes, white and broad, when its last square fills. */
    static final int FLASH_TICKS = 8;
    static final float SIDE = 0.72f;
    /** How bright a cell's top is, by its height: thick metal is brightest and finished thickness deepest, so thick and thin can be told from above. */
    static final float[] TOP_SHADE = {0f, 0.65f, 0.78f, 0.86f, 0.93f, 1f, 1f, 1f};

    public static class State extends BlockEntityRenderState {
        @Nullable Piece piece;
        Direction.Axis axis = Direction.Axis.X;
        float base;
        int colour, light;
        @Nullable AimPreview aim;
        /** Whether the piece is still being worked. A finished head shows no pattern outline. */
        boolean workpiece;
        /** A loose pile takes no blow but the weld, so it carries no gold dots. */
        boolean loose;
        /** Whether the last square of the outline has just been filled: the outline flashes once. */
        boolean flash;
        /** How far slag darkens a cell's top at the piece's heat. */
        float crust;
        /** The cells whose last slag has just left, which flash brighter; null if none. */
        boolean @Nullable [] cleaned;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    /**
     * The colour a piece shows at this temperature: its heat state's colour, blinking to the next one down for 2 ticks
     * in every 10 over its last 3 seconds in that state; {@code dark} below Red. {@code ticksToDrop} is how long the
     * piece has before it drops a state where it lies, infinite if it will not.
     */
    static int heatColour(double tempC, long gameTime, double ticksToDrop, int dark) {
        HeatState state = HeatState.of(tempC);
        if (state != HeatState.DARK && ticksToDrop <= Heat.FADE_TICKS && gameTime % 10 < 2) state = state.below();
        return state == HeatState.DARK ? dark : state.rgb;
    }

    static int darkColour(ItemStack stack) {
        if (stack.is(SmithContent.ROUGH_PICK_HEAD.get())) return ROUGH_HEAD;
        return stack.is(SmithContent.PICK_HEAD.get()) ? HEAD : WORKPIECE_DARK;
    }

    @Override
    public void extractRenderState(PieceBlockEntity be, State state, float partialTicks, Vec3 cameraPosition, ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderState.extractBase(be, state, breakProgress);
        ItemStack stack = be.piece();
        Level level = be.getLevel();
        state.piece = stack.isEmpty() ? null : Pieces.view(stack);
        state.aim = null;
        state.workpiece = Pieces.isWorkpiece(stack);
        state.loose = wrought.smith.Stocks.isLoose(stack);
        if (state.piece == null || level == null) return;
        state.axis = be.getBlockState().getValue(PieceHolderBlock.AXIS);
        state.base = be.getBlockState().getBlock() instanceof StoneAnvilBlock ? (float) Geometry.ANVIL_TOP : 0f;
        long now = level.getGameTime();
        double temp = Pieces.temp(stack, now);
        state.colour = heatColour(temp, now, Heat.ticksToDropState(temp), darkColour(stack));
        state.light = temp >= Heat.GLOW_C ? LightCoordsUtil.FULL_BRIGHT : state.lightCoords;
        state.crust = CRUST_SHARE[HeatState.of(temp).ordinal()];
        long sinceClean = now - be.cleanedAt;
        state.cleaned = state.workpiece && sinceClean >= 0 && sinceClean < CLEAN_FLASH_TICKS ? be.cleaned : null;
        long sinceFine = now - be.fineAt;
        state.flash = state.workpiece && sinceFine >= 0 && sinceFine < FLASH_TICKS;
        if (state.workpiece) state.aim = SmithClient.aimMarker(be, state.piece, HeatState.of(temp), partialTicks);
    }

    static int shade(int rgb, float f) {
        int r = (int) ((rgb >> 16 & 255) * f), g = (int) ((rgb >> 8 & 255) * f), b = (int) ((rgb & 255) * f);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** Emits quads in grid space: x and y in cells, heights in blocks above the block's base. */
    record Pen(PoseStack.Pose pose, VertexConsumer buffer, Direction.Axis axis) {
        void vertex(float gx, float gy, float y, int argb, int light) {
            buffer.addVertex(pose, (float) Geometry.localX(axis, gx, gy), y, (float) Geometry.localZ(axis, gx, gy))
                    .setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 1f, 0f);
        }

        /** A flat rectangle facing up. */
        void top(float x0, float y0, float x1, float y1, float y, int argb, int light) {
            vertex(x0, y0, y, argb, light);
            vertex(x0, y1, y, argb, light);
            vertex(x1, y1, y, argb, light);
            vertex(x1, y0, y, argb, light);
        }

        /** An upright rectangle along the grid line from (x0, y0) to (x1, y1), between two heights. */
        void wall(float x0, float y0, float x1, float y1, float low, float high, int argb, int light) {
            vertex(x0, y0, low, argb, light);
            vertex(x0, y0, high, argb, light);
            vertex(x1, y1, high, argb, light);
            vertex(x1, y1, low, argb, light);
        }

        /**
         * A flat four-cornered shape through four points, each {grid x, grid y, height}, given in order round the
         * shape, either way round. For the pass without a depth test, which draws one side only.
         */
        void quad(float[] a, float[] b, float[] c, float[] d, int argb) {
            float turn = a[0] * b[1] - b[0] * a[1] + b[0] * c[1] - c[0] * b[1] + c[0] * d[1] - d[0] * c[1] + d[0] * a[1] - a[0] * d[1];
            float[][] order = turn > 0 ? new float[][] {a, d, c, b} : new float[][] {a, b, c, d};
            for (float[] v : order) vertex(v[0], v[1], v[2], argb, LightCoordsUtil.FULL_BRIGHT);
        }

        /** A square outline inside a cell. */
        void square(int cx, int cy, float inset, float width, float y, int argb, int light) {
            float a = cx + inset, b = cx + 1 - inset, c = cy + inset, d = cy + 1 - inset;
            top(a, c, b, c + width, y, argb, light);
            top(a, d - width, b, d, y, argb, light);
            top(a, c + width, a + width, d - width, y, argb, light);
            top(b - width, c + width, b, d - width, y, argb, light);
        }
    }

    private static final float[][] PITS = {{0.15f, 0.2f}, {0.6f, 0.5f}, {0.25f, 0.68f}, {0.62f, 0.12f}};
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final float EPS = 0.002f;

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        Piece piece = state.piece;
        if (piece == null) return;
        collector.submitCustomGeometry(poseStack, TYPE, (pose, buffer) -> draw(new Pen(pose, buffer, state.axis), state, piece));
        boolean met = state.workpiece && piece.pattern != null && piece.gradeNow() != null;
        if (!met && state.aim == null) return;
        collector.submitCustomGeometry(poseStack, OVER, (pose, buffer) -> {
            Pen pen = new Pen(pose, buffer, state.axis);
            if (met) metEdge(pen, state, piece.pattern, state.flash);
            if (state.aim != null) LandingMarks.draw(pen, state.base, piece, state.aim);
        });
    }

    private static float top(State state, Grid g, int x, int y) {
        return state.base + (Grid.inside(x, y) ? Geometry.drawnHeight(g, x, y) : 0) * (float) Geometry.UNIT;
    }

    /** A colour part of the way toward another. */
    static int mix(int rgb, int toward, float f) {
        int r = (int) ((rgb >> 16 & 255) * (1 - f) + (toward >> 16 & 255) * f), g = (int) ((rgb >> 8 & 255) * (1 - f) + (toward >> 8 & 255) * f),
                b = (int) ((rgb & 255) * (1 - f) + (toward & 255) * f);
        return r << 16 | g << 8 | b;
    }

    static void draw(Pen pen, State state, Piece piece) {
        Grid g = piece.g;
        float unit = (float) Geometry.UNIT;
        int light = state.light, bright = LightCoordsUtil.FULL_BRIGHT;
        for (int y = 0; y < Grid.H; y++) {
            for (int x = 0; x < Grid.W; x++) {
                if (g.h(x, y) <= 0) continue;
                // Drawn as tall as its metal and its slag together; shaded by the metal alone.
                int h = Geometry.drawnHeight(g, x, y);
                float tint = TOP_SHADE[Math.min(g.h(x, y), TOP_SHADE.length - 1)];
                float top = state.base + h * unit;
                int face = shade(state.colour, tint);
                // Slag crusts the top dark. The moment the last of it leaves, the clean metal flashes.
                if (g.slag(x, y) > 0) face = mix(face, CRUST, state.crust);
                else if (state.cleaned != null && state.cleaned[y * Grid.W + x]) face = mix(state.colour, 0xFFFFFF, 0.6f);
                pen.top(x, y, x + 1, y + 1, top, 0xFF000000 | face, light);
                for (int[] s : SIDES) {
                    int nx = x + s[0], ny = y + s[1];
                    int nh = Grid.inside(nx, ny) ? Geometry.drawnHeight(g, nx, ny) : 0;
                    if (nh >= h) continue;
                    // The cell's edge on that side, as a grid line.
                    float ax = s[0] > 0 ? x + 1 : x, ay = s[1] > 0 ? y + 1 : y;
                    float bx = s[0] != 0 ? ax : x + 1, by = s[1] != 0 ? ay : y + 1;
                    pen.wall(ax, ay, bx, by, state.base + nh * unit, top, shade(state.colour, tint * SIDE), light);
                }
                int pits = g.slag(x, y);
                for (int i = 0; i < pits; i++) {
                    float[] p = PITS[(i + x * 3 + y * 5) % PITS.length];
                    pen.top(x + p[0], y + p[1], x + p[0] + 0.24f, y + p[1] + 0.24f, top + EPS, 0xFF000000 | PIT, light);
                }
            }
        }
        if (piece.crack) crack(pen, state, g);
        if (piece.pattern != null && state.workpiece) pattern(pen, state, piece, bright);
        if (state.workpiece && !state.loose) thick(pen, state, g, bright);
        if (state.aim != null) LandingMarks.stalks(pen, state.base, piece, state.aim);
    }

    /**
     * The fifth and last cell look (spec 20.1, placeholder art): a gold dot, a third of the cell wide, on every cell 3
     * high or more, inside the pattern and outside it. The gold dots are the metal a blow can move.
     */
    private static void thick(Pen pen, State state, Grid g, int light) {
        float a = 1 / 3f, b = 2 / 3f, rim = 0.06f;
        for (int y = 0; y < Grid.H; y++)
            for (int x = 0; x < Grid.W; x++) {
                if (g.h(x, y) < wrought.smith.BlowFeedback.THICK) continue;
                float top = top(state, g, x, y) + 5 * EPS;
                pen.top(x + a - rim, y + a - rim, x + b + rim, y + b + rim, top, 0xFF000000 | DOT_BACK, light);
                pen.top(x + a, y + a, x + b, y + b, top + EPS / 2, 0xFF000000 | GOLD, light);
            }
    }

    /** A jagged dark line across the piece, along its middle column of metal. */
    private static void crack(Pen pen, State state, Grid g) {
        int lo = Grid.W, hi = -1;
        for (int y = 0; y < Grid.H; y++)
            for (int x = 0; x < Grid.W; x++)
                if (g.h(x, y) > 0) {
                    lo = Math.min(lo, x);
                    hi = Math.max(hi, x);
                }
        if (hi < 0) return;
        int mid = (lo + hi) / 2;
        for (int y = 0; y < Grid.H; y++) {
            int x = g.h(mid, y) > 0 ? mid : g.h(Math.min(Grid.W - 1, mid + 1), y) > 0 ? Math.min(Grid.W - 1, mid + 1) : -1;
            if (x < 0) continue;
            float off = (y & 1) == 0 ? 0.3f : 0.52f;
            pen.top(x + off, y, x + off + 0.18f, y + 1, top(state, g, x, y) + 2 * EPS, 0xFF000000 | CRACK, state.light);
        }
    }

    /** A cell with no metal: an open square, light on a dark ground so it reads on cold iron and on white heat alike. */
    private static void empty(Pen pen, int x, int y, float top, int light) {
        pen.square(x, y, 0.2f, 0.18f, top, 0xFF000000 | DOT_BACK, light);
        pen.square(x, y, 0.24f, 0.1f, top + EPS / 2, 0xFF000000 | DOT, light);
    }

    /** A cell with metal 1 high, which wants one more layer: the open square, half filled with the green of a filled cell (spec 19.1). */
    private static void thin(Pen pen, int x, int y, float top, int light) {
        empty(pen, x, y, top, light);
        pen.top(x + 0.34f, y + 0.5f, x + 0.66f, y + 0.66f, top + EPS / 2, 0xFF000000 | MET, light);
    }

    /** A cell not yet 2 high: empty or thin. */
    private static void wanted(Pen pen, Grid g, int x, int y, float top, int light) {
        if (g.h(x, y) <= 0) empty(pen, x, y, top, light);
        else thin(pen, x, y, top, light);
    }

    /** A cell that is filled: a solid green mark on a dark ground. */
    private static void filled(Pen pen, int x, int y, float top, int light) {
        pen.top(x + 0.26f, y + 0.26f, x + 0.74f, y + 0.74f, top, 0xFF000000 | DOT_BACK, light);
        pen.top(x + 0.32f, y + 0.32f, x + 0.68f, y + 0.68f, top + EPS / 2, 0xFF000000 | MET, light);
    }

    /**
     * The pattern laid on a workpiece (spec 18.1, placeholder art). Every cell of it is drawn, on the bare anvil and
     * over the metal alike, in one of four looks: an open square where the cell is empty, the same half filled where its metal is thin (1 high), a solid green mark
     * where it is filled, and a red ring on an eye still to punch. Metal outside the pattern carries no mark.
     */
    private static void pattern(Pen pen, State state, Piece piece, int light) {
        Pattern pattern = piece.pattern;
        Grid g = piece.g;
        if (pattern == Pattern.BARS) {
            bars(pen, state, g, light);
            return;
        }
        for (int y = 0; y < Grid.H; y++) {
            for (int x = 0; x < Grid.W; x++) {
                char mark = pattern.mark(x, y);
                if (mark == '.') continue;
                float top = top(state, g, x, y) + 3 * EPS;
                if (mark == 'E') {
                    if (!g.eye(x, y)) pen.square(x, y, 0.1f, 0.2f, top, 0xFF000000 | RING, light);
                } else if (g.h(x, y) < Pattern.FULL) wanted(pen, g, x, y, top, light);
                else filled(pen, x, y, top, light);
            }
        }
    }

    /** A line of a box along one edge of a cell: dark, with a lighter line down its middle. */
    private static void boxLine(Pen pen, float x0, float y0, float x1, float y1, float y, int rgb, int light) {
        pen.top(x0, y0, x1, y1, y, 0xFF000000 | DOT_BACK, light);
        boolean along = x1 - x0 > y1 - y0;
        float w = (along ? y1 - y0 : x1 - x0) * 0.3f;
        if (along) pen.top(x0, y0 + w, x1, y1 - w, y + EPS / 2, 0xFF000000 | rgb, light);
        else pen.top(x0 + w, y0, x1 - w, y1, y + EPS / 2, 0xFF000000 | rgb, light);
    }

    /**
     * The bar pattern (spec 18.1, placeholder art): its six squares as six boxes, always in view on the anvil and over
     * the metal. Inside a box each cell is wanted or filled, as under a tool pattern. A box has three looks: plain
     * (grey), the one the bar line counts as "Next" (white and broad), and full (the cut groove, dark inside green).
     */
    private static void bars(Pen pen, State state, Grid g, int light) {
        // The square the bar line counts as "Next": the one with the most lit cells that is not yet full.
        int[] next = null;
        int most = -1;
        for (int[] sq : AnvilRule.BAR_SQUARES)
            if (!AnvilRule.squareFull(g, sq) && AnvilRule.squareLit(g, sq) > most) {
                most = AnvilRule.squareLit(g, sq);
                next = sq;
            }
        int end = AnvilRule.BAR_SIDE - 1;
        for (int[] sq : AnvilRule.BAR_SQUARES) {
            boolean full = AnvilRule.squareFull(g, sq), isNext = sq == next;
            int edge = full ? MET : isNext ? DOT : BOX;
            float w = full || isNext ? 0.2f : 0.12f;
            for (int y = sq[1]; y <= sq[1] + end; y++) {
                for (int x = sq[0]; x <= sq[0] + end; x++) {
                    float top = top(state, g, x, y) + 3 * EPS;
                    if (g.h(x, y) < Pattern.FULL) wanted(pen, g, x, y, top, light);
                    else filled(pen, x, y, top, light);
                    float line = top + EPS;
                    if (x == sq[0]) boxLine(pen, x, y, x + w, y + 1, line, edge, light);
                    if (x == sq[0] + end) boxLine(pen, x + 1 - w, y, x + 1, y + 1, line, edge, light);
                    if (y == sq[1]) boxLine(pen, x, y, x + 1, y + w, line, edge, light);
                    if (y == sq[1] + end) boxLine(pen, x, y + 1 - w, x + 1, y + 1, line, edge, light);
                    if (full) {
                        // The cut groove, inside the green edge.
                        float i = w, j = w + 0.1f;
                        if (x == sq[0]) pen.top(x + i, y, x + j, y + 1, line, 0xFF000000 | GROOVE, state.light);
                        if (x == sq[0] + end) pen.top(x + 1 - j, y, x + 1 - i, y + 1, line, 0xFF000000 | GROOVE, state.light);
                        if (y == sq[1]) pen.top(x, y + i, x + 1, y + j, line, 0xFF000000 | GROOVE, state.light);
                        if (y == sq[1] + end) pen.top(x, y + 1 - j, x + 1, y + 1 - i, line, 0xFF000000 | GROOVE, state.light);
                    }
                }
            }
        }
    }

    /**
     * The green line round a pattern that is met. It runs along the pattern's boundary at finished thickness, one
     * pixel above the face the piece lies on, and is drawn over the metal, so it sits on the metal that matters, taller
     * metal beside it cannot hide it, and it does not shift with the view. It is one outline whatever the grade; when
     * the last square fills it flashes once, white and broad.
     */
    private static void metEdge(Pen pen, State state, Pattern pattern, boolean flash) {
        float edge = state.base + Pattern.FULL * (float) Geometry.UNIT + EPS;
        int light = LightCoordsUtil.FULL_BRIGHT;
        for (int y = 0; y < Grid.H; y++) {
            for (int x = 0; x < Grid.W; x++) {
                if (pattern.mark(x, y) == '.') continue;
                for (int[] s : SIDES) {
                    int nx = x + s[0], ny = y + s[1];
                    if (Grid.inside(nx, ny) && pattern.mark(nx, ny) != '.') continue;
                    float w = flash ? 0.36f : 0.2f;
                    float x0 = s[0] > 0 ? x + 1 - w : x, x1 = s[0] < 0 ? x + w : x + 1, y0 = s[1] > 0 ? y + 1 - w : y, y1 = s[1] < 0 ? y + w : y + 1;
                    pen.top(x0, y0, x1, y1, edge, 0xFF000000 | (flash ? MET_FLASH : MET), light);
                }
            }
        }
    }
}
