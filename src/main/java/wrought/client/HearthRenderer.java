package wrought.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import wrought.bloomery.HearthBlock;
import wrought.bloomery.HearthBlockEntity;
import wrought.bloomery.ShaftBlock;
import wrought.bloomery.rule.Burn;
import wrought.bloomery.rule.BurnNumbers;
import wrought.ore.OrePieces;
import wrought.smith.rule.HeatState;

/**
 * Draws the furnace's three signs (burn feel-check spec, section 3): the flame on the shaft top, the bloom in the open
 * arch with its notch, and the slag line at the arch's foot with its two marks. All of it is drawn from what the client
 * was last told ({@link HearthBlockEntity.Look}); no block state changes while a fire burns.
 * <p>
 * <b>Drawn frames.</b> Each sign is drawn from its frames in {@code textures/sign/} ({@link SignFrames}): the flame's four
 * looks on two crossed planes on the shaft top, the bloom's face on the lump with its shimmer over it, and sparks, drips,
 * the slag's front, its stream and its overflow laid on the hearth's face. A sign whose frames are missing is drawn the
 * plain way, as coloured boxes: an orange, blue, white-tipped or white flame, a glowing lump, a glowing pool.
 */
public class HearthRenderer implements BlockEntityRenderer<HearthBlockEntity, HearthRenderer.State> {
    /** The arch's opening, in pixels: 8 wide, 8 high and 10 deep, standing on a floor 3 up. */
    static final float ARCH_X0 = 4, ARCH_X1 = 12, ARCH_FLOOR = 3, ARCH_HIGH = 8, ARCH_DEEP = 10;
    /** A full slag pool stands this high in the arch (pixels). */
    static final float SLAG_HIGH = 4;
    /** The flame's height on the shaft top at the fire's weakest, at the three edges between its looks and at its richest (pixels). */
    static final float[] FLAME_HIGH = {2, 6, 10, 14, 20};
    static final int FLAME_ORANGE = 0xFFFF8A1E, FLAME_EMBER = 0xFFC8421A, FLAME_BLUE = 0xFF3D7BFF, FLAME_DEEP_BLUE = 0xFF2450C8, FLAME_WHITE = 0xFFF6FAFF;
    static final int SLAG = 0xFFFF6A00, SLAG_DROWNED = 0xFFD82A08, MARK_NOTCH = 0xFFE8E0D0, MARK_HALF = 0xFFC86A1E, MARK_BRIM = 0xFFD02810, CHARCOAL = 0xFF2B2622;
    static final int SHIMMER = 0xFFFFFFFF, NOTCH_WIRE = 0xFF141210;

    public static class State extends BlockEntityRenderState {
        Direction facing = Direction.NORTH;
        boolean shaft;
        HearthBlockEntity.Look look = HearthBlockEntity.Look.NONE;
        /** The flame's height and half-width in pixels; 0 with no flame. */
        float flameHigh, flameHalf;
        Burn.Flame flame = Burn.Flame.OUT;
        float shimmer, stream, time;
        int markLight, bloomColour;
        double pickMark, bloomFull, poolFull, half, brim, show;
        /** The frames to draw this time; null where a sign has none and is drawn the plain way. */
        @Nullable RenderType flameFrame, bloomFrame, shimmerFrame, sparksFrame, dripsFrame, poolFrame, streamFrame, drownedFrame;
    }

    /** The flame frames' names by look, and the height each look is drawn at in its 16 by 24 frame (pixels). */
    static final String[] FLAME_NAMES = {null, "flame_starved", "flame_iron", "flame_steel", "flame_roaring"};
    static final float[] FLAME_DRAWN = {0, 6, 10, 14, 20};
    static final float FLAME_FRAME_HIGH = 24;
    static final String[] SPARK_NAMES = {null, "sparks_few", "sparks_steady", "sparks_burst"};

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public AABB getRenderBoundingBox(HearthBlockEntity be) {
        BlockPos pos = be.getBlockPos();
        return new AABB(pos.getX() - 0.5, pos.getY(), pos.getZ() - 0.5, pos.getX() + 1.5, pos.getY() + 3.5, pos.getZ() + 1.5);
    }

    /** The flame's height for a fire of richness {@code c}: a line through the edges between its looks, so it never jumps. */
    static float flameHigh(double c, BurnNumbers k) {
        double[] at = {k.cMin, k.flameStarved, k.flameSteel, k.flameRich, k.cMax};
        if (c <= at[0]) return FLAME_HIGH[0];
        for (int i = 1; i < at.length; i++)
            if (c <= at[i]) return (float) (FLAME_HIGH[i - 1] + (FLAME_HIGH[i] - FLAME_HIGH[i - 1]) * (c - at[i - 1]) / (at[i] - at[i - 1]));
        return FLAME_HIGH[at.length - 1];
    }

    @Override
    public void extractRenderState(HearthBlockEntity be, State state, float partialTicks, Vec3 cameraPosition, ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderState.extractBase(be, state, breakProgress);
        Level level = be.getLevel();
        state.look = HearthBlockEntity.Look.NONE;
        state.flame = Burn.Flame.OUT;
        state.flameHigh = 0;
        if (level == null) return;
        long now = level.getGameTime();
        BurnNumbers k = OrePieces.burn();
        HearthBlockEntity.Look look = be.seen();
        BlockPos pos = be.getBlockPos();
        state.look = look;
        state.facing = be.getBlockState().getValue(HearthBlock.FACING);
        state.shaft = level.getBlockState(pos.above()).getBlock() instanceof ShaftBlock;
        state.time = now + partialTicks;
        state.shimmer = be.shimmer();
        state.stream = be.stream(now);
        state.markLight = LightCoordsUtil.getLightCoords(level, pos.relative(state.facing));
        state.bloomColour = HeatState.YELLOW.rgb;
        state.pickMark = k.pickMark;
        state.bloomFull = k.bloomFull;
        state.poolFull = k.poolFullG;
        state.show = k.poolLooksG[0];
        state.half = k.poolLooksG[1];
        state.brim = k.poolLooksG[2];
        if (look.flame() > 0 && state.shaft) {
            state.flame = Burn.Flame.values()[Math.min(Burn.Flame.values().length - 1, look.flame())];
            boolean roar = state.flame == Burn.Flame.TOO_RICH;
            // It flickers about its height, harder when it roars; it dips when ore goes in and sinks to a flicker while the bellows are off.
            float high = flameHigh(be.shownC(), k) + (float) Math.sin(state.time * (roar ? 1.7 : 0.8)) * (roar ? 1.2f : 0.4f);
            high *= 1f - 0.45f * be.dip(now);
            // A fed charcoal makes it leap, and every breath of the bellows makes it jump.
            high += be.leap(now);
            if (look.bellowsOff()) high = 1.5f;
            if (look.drowned()) high *= 0.5f;
            state.flameHigh = Math.max(1f, high);
            state.flameHalf = roar ? 3.5f : state.flame == Burn.Flame.STARVED ? 2f : 2.5f;
        }
        // The frames for this moment. Nothing moves while the bellows are off: the frame stands still.
        float t = look.bellowsOff() ? 0f : state.time;
        int f = state.flame.ordinal();
        state.flameFrame = state.flameHigh > 0f && f > 0 && f < FLAME_NAMES.length ? SignFrames.at(FLAME_NAMES[f], t, f == 4 ? 1.5f : 2f) : null;
        state.bloomFrame = look.units() >= 1 ? SignFrames.at("bloom", 0f, 1f) : null;
        state.shimmerFrame = look.units() >= 1 && state.shimmer > 0.5f ? SignFrames.at("shimmer", t, 4f) : null;
        int sparks = look.sparks();
        state.sparksFrame = sparks > 0 && sparks < SPARK_NAMES.length ? SignFrames.at(SPARK_NAMES[sparks], t, 2f) : null;
        state.dripsFrame = look.drips() ? SignFrames.at("drips", t, 2f) : null;
        state.poolFrame = look.poolG() >= state.show ? SignFrames.at("slag_pool", t, 6f) : null;
        state.streamFrame = state.stream > 0f ? SignFrames.at("slag_stream", state.time, 2f) : null;
        state.drownedFrame = look.drowned() ? SignFrames.at("slag_drowned", state.time, 5f) : null;
    }

    /** Quads in the furnace's own space: the arch faces north, x and z across the block, y up from the hearth's base, in pixels. */
    private record Pen(PoseStack.Pose pose, VertexConsumer buffer) {
        static final float PX = 1 / 16f;

        void vertex(float x, float y, float z, int argb, int light, float nx, float ny, float nz) {
            buffer.addVertex(pose, x * PX, y * PX, z * PX).setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        }

        /** A rectangle on a plane of constant z, seen from the north. */
        void north(float x0, float y0, float x1, float y1, float z, int argb, int light) {
            vertex(x1, y0, z, argb, light, 0, 0, -1);
            vertex(x0, y0, z, argb, light, 0, 0, -1);
            vertex(x0, y1, z, argb, light, 0, 0, -1);
            vertex(x1, y1, z, argb, light, 0, 0, -1);
        }

        /** The same, seen from the south. */
        void south(float x0, float y0, float x1, float y1, float z, int argb, int light) {
            vertex(x0, y0, z, argb, light, 0, 0, 1);
            vertex(x1, y0, z, argb, light, 0, 0, 1);
            vertex(x1, y1, z, argb, light, 0, 0, 1);
            vertex(x0, y1, z, argb, light, 0, 0, 1);
        }

        /** A rectangle on a plane of constant y, seen from above. */
        void up(float x0, float z0, float x1, float z1, float y, int argb, int light) {
            vertex(x0, y, z0, argb, light, 0, 1, 0);
            vertex(x0, y, z1, argb, light, 0, 1, 0);
            vertex(x1, y, z1, argb, light, 0, 1, 0);
            vertex(x1, y, z0, argb, light, 0, 1, 0);
        }

        /** A rectangle on a plane of constant x, seen from the west or from the east. */
        void side(float x, float y0, float z0, float y1, float z1, boolean west, int argb, int light) {
            float n = west ? -1 : 1;
            if (west) {
                vertex(x, y0, z0, argb, light, n, 0, 0);
                vertex(x, y0, z1, argb, light, n, 0, 0);
                vertex(x, y1, z1, argb, light, n, 0, 0);
                vertex(x, y1, z0, argb, light, n, 0, 0);
            } else {
                vertex(x, y0, z1, argb, light, n, 0, 0);
                vertex(x, y0, z0, argb, light, n, 0, 0);
                vertex(x, y1, z0, argb, light, n, 0, 0);
                vertex(x, y1, z1, argb, light, n, 0, 0);
            }
        }

        /** A corner of a picture, at its own brightness. */
        void corner(float x, float y, float z, float u, float v) {
            buffer.addVertex(pose, x * PX, y * PX, z * PX).setColor(0xFFFFFFFF).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT)
                    .setNormal(pose, 0, 1, 0);
        }

        /** A picture on a plane of constant z, the right way round from the north: v0 is the picture's top edge shown, v1 its bottom. */
        void picture(float x0, float y0, float x1, float y1, float z, float v0, float v1) {
            corner(x1, y0, z, 0f, v1);
            corner(x0, y0, z, 1f, v1);
            corner(x0, y1, z, 1f, v0);
            corner(x1, y1, z, 0f, v0);
        }

        /** A picture on a plane of constant x. */
        void pictureSide(float x, float y0, float z0, float y1, float z1, float v0, float v1) {
            corner(x, y0, z0, 0f, v1);
            corner(x, y0, z1, 1f, v1);
            corner(x, y1, z1, 1f, v0);
            corner(x, y1, z0, 0f, v0);
        }

        /** A picture lying flat, seen from above. */
        void pictureUp(float x0, float z0, float x1, float z1, float y) {
            pictureUp(x0, z0, x1, z1, y, 0f);
        }

        /** A picture lying flat, seen from above, showing only what lies below {@code v0} of it. */
        void pictureUp(float x0, float z0, float x1, float z1, float y, float v0) {
            corner(x0, y, z0, 1f, 1f);
            corner(x0, y, z1, 1f, v0);
            corner(x1, y, z1, 0f, v0);
            corner(x1, y, z0, 0f, 1f);
        }

        /** A picture on every face of a box that can be seen. */
        void pictureBox(float x0, float y0, float z0, float x1, float y1, float z1) {
            picture(x0, y0, x1, y1, z0, 0f, 1f);
            pictureSide(x0, y0, z0, y1, z1, 0f, 1f);
            pictureSide(x1, y0, z1, y1, z0, 0f, 1f);
            pictureUp(x0, z0, x1, z1, y1);
        }

        /** A box seen from outside, without its underside. */
        void box(float x0, float y0, float z0, float x1, float y1, float z1, int argb, int light) {
            int wall = PieceRenderer.shade(argb, 0.85f);
            up(x0, z0, x1, z1, y1, argb, light);
            north(x0, y0, x1, y1, z0, wall, light);
            south(x0, y0, x1, y1, z1, wall, light);
            side(x0, y0, z0, y1, z1, true, wall, light);
            side(x1, y0, z0, y1, z1, false, wall, light);
        }

        /**
         * A box that gives its own light: every face at its full colour whatever way it faces, so a white flame is
         * white from the ground and not the grey of a shaded wall.
         */
        void glow(float x0, float y0, float z0, float x1, float y1, float z1, int argb) {
            int light = LightCoordsUtil.FULL_BRIGHT;
            float[][] quads = {
                    {x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0},
                    {x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0},
                    {x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1},
                    {x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0},
                    {x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1}};
            for (float[] q : quads)
                for (int i = 0; i < 12; i += 3) vertex(q[i], q[i + 1], q[i + 2], argb, light, 0, 1, 0);
        }

        /** The notch's bars: one on each jamb of the arch, on the face of the hearth, wide and bright. */
        void bars(float y, int argb) {
            float t = 0.45f, z = -0.02f;
            int light = LightCoordsUtil.FULL_BRIGHT;
            north(ARCH_X0 - 3.2f, y - t, ARCH_X0 - 0.1f, y + t, z, argb, light);
            north(ARCH_X1 + 0.1f, y - t, ARCH_X1 + 3.2f, y + t, z, argb, light);
        }

        /** A thin wire across the mouth of the arch. */
        void wire(float y, int argb) {
            float t = 0.22f;
            north(ARCH_X0, y - t, ARCH_X1, y + t, 0.05f, argb, LightCoordsUtil.FULL_BRIGHT);
        }

        /** A level line round the inside of the arch: on both side walls and the back. */
        void line(float y, int argb, int light) {
            float t = 0.3f;
            side(ARCH_X0 + 0.06f, y - t, 0.1f, y + t, ARCH_DEEP - 0.1f, false, argb, light);
            side(ARCH_X1 - 0.06f, y - t, 0.1f, y + t, ARCH_DEEP - 0.1f, true, argb, light);
            north(ARCH_X0, y - t, ARCH_X1, y + t, ARCH_DEEP - 0.12f, argb, light);
        }

        /** A tick on the front of both jambs of the arch. */
        void ticks(float y, int argb, int light) {
            float t = 0.35f, z = -0.06f;
            north(ARCH_X0 - 1.6f, y - t, ARCH_X0 - 0.1f, y + t, z, argb, light);
            north(ARCH_X1 + 0.1f, y - t, ARCH_X1 + 1.6f, y + t, z, argb, light);
        }
    }

    private static int mix(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int r = (int) ((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t), g = (int) ((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t),
                bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        poseStack.translate(0.5f, 0f, 0.5f);
        poseStack.rotate(Axis.YP.rotationDegrees(180f - state.facing.toYRot()));
        poseStack.translate(-0.5f, 0f, -0.5f);
        collector.submitCustomGeometry(poseStack, PieceRenderer.TYPE, (pose, buffer) -> draw(new Pen(pose, buffer), state));
        pictures(state, poseStack, collector);
        poseStack.popPose();
    }

    /** The bloom's half-width and height in the arch, in pixels, for a bloom of so many units. */
    private static float[] lump(State state) {
        float grown = Math.min(1f, state.look.units() / (float) state.bloomFull);
        return new float[] {(3f + 3f * grown) / 2f, Math.max(0.6f, ARCH_HIGH * grown) - 0.05f};
    }

    private static final float LUMP_X = 8f, LUMP_Z = 5.5f;

    /** The signs that have drawn frames, each its own picture. */
    private static void pictures(State state, PoseStack poseStack, SubmitNodeCollector collector) {
        HearthBlockEntity.Look look = state.look;
        if (state.bloomFrame != null) {
            float[] l = lump(state);
            float w = l[0], h = l[1];
            collector.submitCustomGeometry(poseStack, state.bloomFrame,
                    (pose, buffer) -> new Pen(pose, buffer).pictureBox(LUMP_X - w, ARCH_FLOOR, LUMP_Z - w, LUMP_X + w, ARCH_FLOOR + h, LUMP_Z + w));
            if (state.shimmerFrame != null) {
                float e = 0.06f;
                collector.submitCustomGeometry(poseStack, state.shimmerFrame,
                        (pose, buffer) -> new Pen(pose, buffer).pictureBox(LUMP_X - w - e, ARCH_FLOOR, LUMP_Z - w - e, LUMP_X + w + e, ARCH_FLOOR + h + e, LUMP_Z + w + e));
            }
        }
        if (state.poolFrame != null) {
            // The pool's front: more of the picture shows as the pool rises, its bright top row always on top.
            float full = Math.min(1f, look.poolG() / (float) state.poolFull), h = SLAG_HIGH * full;
            collector.submitCustomGeometry(poseStack, state.poolFrame, (pose, buffer) -> {
                Pen pen = new Pen(pose, buffer);
                pen.picture(ARCH_X0, ARCH_FLOOR, ARCH_X1, ARCH_FLOOR + h, 0.1f, 0f, full);
                // The surface is the picture without its bright top row, so the rim stays a line and the pool stays darker than the bloom.
                if (!look.drowned()) pen.pictureUp(ARCH_X0, 0.1f, ARCH_X1, ARCH_DEEP, ARCH_FLOOR + h, 0.25f);
            });
        }
        // Laid on the hearth's face, a hair in front of it: drips fall, slag runs out along the floor, sparks fly up, in that order from the back.
        float z = -0.03f;
        for (RenderType frame : new RenderType[] {state.dripsFrame, state.drownedFrame, state.streamFrame, state.sparksFrame}) {
            if (frame == null) continue;
            float at = z;
            collector.submitCustomGeometry(poseStack, frame, (pose, buffer) -> new Pen(pose, buffer).picture(0f, 0f, 16f, 16f, at, 0f, 1f));
            z -= 0.01f;
        }
        if (state.flameFrame != null) {
            // Two crossed planes on the shaft top. The frame is drawn at its look's full height and sinks with the fire.
            float high = FLAME_FRAME_HIGH * state.flameHigh / FLAME_DRAWN[state.flame.ordinal()], base = 32f;
            collector.submitCustomGeometry(poseStack, state.flameFrame, (pose, buffer) -> {
                Pen pen = new Pen(pose, buffer);
                pen.picture(0f, base, 16f, base + high, 8f, 0f, 1f);
                pen.pictureSide(8f, base, 0f, base + high, 16f, 0f, 1f);
            });
        }
    }

    private static void draw(Pen pen, State state) {
        HearthBlockEntity.Look look = state.look;
        int bright = LightCoordsUtil.FULL_BRIGHT, dim = state.markLight;
        // The marks, always there to read against: the notch for a pick head, and the slag line's half and brim.
        float notch = ARCH_FLOOR + ARCH_HIGH * (float) (state.pickMark / state.bloomFull);
        float half = ARCH_FLOOR + SLAG_HIGH * (float) (state.half / state.poolFull), brim = ARCH_FLOOR + SLAG_HIGH * (float) (state.brim / state.poolFull);
        pen.line(notch, MARK_NOTCH, dim);
        // The notch must read from three blocks: a bar on each jamb, bright whatever the light, and a dark wire across
        // the mouth of the arch at the same height, so the bloom's glowing top is seen under it, at it or over it.
        pen.bars(notch, MARK_NOTCH);
        pen.wire(notch, NOTCH_WIRE);
        pen.ticks(half, MARK_HALF, dim);
        pen.ticks(brim, MARK_BRIM, dim);

        // Charcoal laid before lighting.
        for (int i = 0; i < look.cold(); i++) pen.box(5.5f + i * 3f, ARCH_FLOOR, 4f, 7.5f + i * 3f, ARCH_FLOOR + 2f, 6f, CHARCOAL, dim);

        // The bloom: a glowing lump that grows smoothly, up to the arch's crown when it is full.
        if (look.units() >= 1 && state.bloomFrame == null) {
            float[] l = lump(state);
            float h = l[1], w = l[0], cx = LUMP_X, cz = LUMP_Z;
            int colour = mix(state.bloomColour, SHIMMER, state.shimmer * (0.35f + 0.35f * (float) Math.sin(state.time * 0.25)));
            pen.box(cx - w, ARCH_FLOOR, cz - w, cx + w, ARCH_FLOOR + h, cz + w, colour, bright);
            if (state.shimmer > 0.02f) {
                // The shimmer: a bright band that climbs the lump, slowly.
                float at = ARCH_FLOOR + h * ((state.time % 30f) / 30f), t = Math.min(0.7f, h / 4f), e = 0.12f;
                int band = mix(state.bloomColour, SHIMMER, state.shimmer);
                float y0 = Math.max(ARCH_FLOOR, at - t), y1 = Math.min(ARCH_FLOOR + h, at + t);
                pen.north(cx - w - e, y0, cx + w + e, y1, cz - w - e, band, bright);
                pen.side(cx - w - e, y0, cz - w - e, y1, cz + w + e, true, band, bright);
                pen.side(cx + w + e, y0, cz - w - e, y1, cz + w + e, false, band, bright);
            }
        }

        // The slag line: a glowing pool across the arch's floor that rises to the brim, and wells out when it drowns the fire.
        if (look.poolG() >= state.show) {
            float h = SLAG_HIGH * Math.min(1f, look.poolG() / (float) state.poolFull);
            int colour = look.drowned() ? mix(SLAG_DROWNED, SLAG, 0.5f + 0.5f * (float) Math.sin(state.time * 0.4)) : SLAG;
            // Welling out is drawn here only when it has no picture of its own.
            boolean welling = look.drowned() && state.drownedFrame == null;
            float front = welling ? -1.2f : 0.1f;
            // With a drawn front the surface is drawn from the same picture.
            if (state.poolFrame == null || look.drowned()) pen.up(ARCH_X0, front, ARCH_X1, ARCH_DEEP, ARCH_FLOOR + h, colour, bright);
            if (welling || state.poolFrame == null) pen.north(ARCH_X0, welling ? 0f : ARCH_FLOOR, ARCH_X1, ARCH_FLOOR + h, front, PieceRenderer.shade(colour, 0.85f), bright);
            if (welling) {
                pen.side(ARCH_X0, 0f, front, ARCH_FLOOR + h, 0.1f, true, PieceRenderer.shade(colour, 0.7f), bright);
                pen.side(ARCH_X1, 0f, front, ARCH_FLOOR + h, 0.1f, false, PieceRenderer.shade(colour, 0.7f), bright);
            }
        }

        // The tap: for two seconds the slag runs out over the lip and down.
        if (state.stream > 0f && state.streamFrame == null) {
            float w = 0.6f + 1.4f * state.stream, cx = 8f;
            pen.up(cx - w, -3f, cx + w, 1f, ARCH_FLOOR + 0.3f, SLAG, bright);
            pen.north(cx - w, 0f, cx + w, ARCH_FLOOR + 0.3f, -3f, PieceRenderer.shade(SLAG, 0.85f), bright);
            pen.side(cx - w, 0f, -3f, ARCH_FLOOR + 0.3f, 1f, true, PieceRenderer.shade(SLAG, 0.7f), bright);
            pen.side(cx + w, 0f, -3f, ARCH_FLOOR + 0.3f, 1f, false, PieceRenderer.shade(SLAG, 0.7f), bright);
        }

        // The flame on the shaft top. Four looks: low and orange, blue, blue with white tips, white and roaring.
        if (state.flameHigh > 0f && state.flameFrame == null) {
            float base = 32f, top = base + state.flameHigh, r = state.flameHalf, cx = 8f, cz = 8f;
            switch (state.flame) {
                case STARVED -> {
                    pen.glow(cx - r, base, cz - r, cx + r, base + state.flameHigh * 0.5f, cz + r, FLAME_EMBER);
                    pen.glow(cx - r * 0.7f, base + state.flameHigh * 0.5f, cz - r * 0.7f, cx + r * 0.7f, top, cz + r * 0.7f, FLAME_ORANGE);
                }
                case IRON -> {
                    pen.glow(cx - r, base, cz - r, cx + r, base + state.flameHigh * 0.6f, cz + r, FLAME_DEEP_BLUE);
                    pen.glow(cx - r * 0.7f, base + state.flameHigh * 0.6f, cz - r * 0.7f, cx + r * 0.7f, top, cz + r * 0.7f, FLAME_BLUE);
                }
                case STEEL -> {
                    // The white tips are a fixed 4 pixels, so they read the same on a low flame and a high one.
                    float tips = Math.min(4f, state.flameHigh * 0.4f);
                    pen.glow(cx - r, base, cz - r, cx + r, top - tips, cz + r, FLAME_BLUE);
                    pen.glow(cx - r * 0.7f, top - tips, cz - r * 0.7f, cx + r * 0.7f, top, cz + r * 0.7f, FLAME_WHITE);
                }
                case TOO_RICH -> {
                    pen.glow(cx - r, base, cz - r, cx + r, base + state.flameHigh * 0.7f, cz + r, FLAME_WHITE);
                    pen.glow(cx - r * 0.6f, base + state.flameHigh * 0.7f, cz - r * 0.6f, cx + r * 0.6f, top, cz + r * 0.6f, FLAME_WHITE);
                }
                default -> { }
            }
        }
    }
}
