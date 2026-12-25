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
 * out; when its last slag leaves, it flashes. A crack is a dark line. Over a workpiece, for everyone: the pattern's marks, and a green line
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
        if (state.aim != null) LandingMarks.stalks(pen, state.base, piece, state.aim);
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

    /** The pattern laid on a workpiece: one dot where a cell still wants metal and a red ring on an unpunched eye. */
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
                if (mark == 'E' && !g.eye(x, y)) {
                    pen.square(x, y, 0.1f, 0.2f, top, 0xFF000000 | RING, light);
                } else if (mark != 'E' && g.h(x, y) < Pattern.FULL) {
                    pen.top(x + 0.28f, y + 0.28f, x + 0.72f, y + 0.72f, top, 0xFF000000 | DOT_BACK, light);
                    pen.top(x + 0.38f, y + 0.38f, x + 0.62f, y + 0.62f, top + EPS / 2, 0xFF000000 | DOT, light);
                }
            }
        }
    }

    /**
     * The bar pattern (placeholder art): each of the six squares boxed; the square the bar line calls "Next" boxed in
     * white with a dot on each of its cells not yet 2 high; a full square boxed in green with a dark groove inside.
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
        for (int[] sq : AnvilRule.BAR_SQUARES) {
            boolean full = AnvilRule.squareFull(g, sq), isNext = sq == next;
            // Every square is boxed, so a bar can be seen before it is made: white for the next one, green and
            // grooved when full, dark otherwise.
            int edge = 0xFF000000 | (full ? MET : isNext ? DOT : GROOVE);
            float w = full || isNext ? 0.16f : 0.08f;
            for (int y = sq[1]; y < sq[1] + AnvilRule.BAR_SIDE; y++) {
                for (int x = sq[0]; x < sq[0] + AnvilRule.BAR_SIDE; x++) {
                    float top = top(state, g, x, y) + 3 * EPS;
                    // In the next square, a dot on every cell not yet 2 high: a cell lights (loses its dot) as it fills.
                    if (isNext && g.h(x, y) < 2) {
                        pen.top(x + 0.28f, y + 0.28f, x + 0.72f, y + 0.72f, top, 0xFF000000 | DOT_BACK, light);
                        pen.top(x + 0.38f, y + 0.38f, x + 0.62f, y + 0.62f, top + EPS / 2, 0xFF000000 | DOT, light);
                    }
                    float line = top + EPS;
                    if (x == sq[0]) pen.top(x, y, x + w, y + 1, line, edge, light);
                    if (x == sq[0] + AnvilRule.BAR_SIDE - 1) pen.top(x + 1 - w, y, x + 1, y + 1, line, edge, light);
                    if (y == sq[1]) pen.top(x, y, x + 1, y + w, line, edge, light);
                    if (y == sq[1] + AnvilRule.BAR_SIDE - 1) pen.top(x, y + 1 - w, x + 1, y + 1, line, edge, light);
                    if (full) {
                        // The cut groove, inside the green edge.
                        float i = w, j = w + 0.1f;
                        if (x == sq[0]) pen.top(x + i, y, x + j, y + 1, line, 0xFF000000 | GROOVE, state.light);
                        if (x == sq[0] + AnvilRule.BAR_SIDE - 1) pen.top(x + 1 - j, y, x + 1 - i, y + 1, line, 0xFF000000 | GROOVE, state.light);
                        if (y == sq[1]) pen.top(x, y + i, x + 1, y + j, line, 0xFF000000 | GROOVE, state.light);
                        if (y == sq[1] + AnvilRule.BAR_SIDE - 1) pen.top(x, y + 1 - j, x + 1, y + 1 - i, line, 0xFF000000 | GROOVE, state.light);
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
