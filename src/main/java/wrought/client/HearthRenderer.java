package wrought.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import wrought.bloomery.HearthBlock;
import wrought.bloomery.HearthBlockEntity;
import wrought.bloomery.ShaftBlock;
import wrought.bloomery.rule.OrePiece;
import wrought.ore.OrePieces;
import wrought.smith.rule.Heat;

/**
 * Draws what the furnace shows of its inside: the charge behind the sight slit down the shaft's front, as up to 12 steps
 * with a notch at 9, and the first bloom glowing in the open arch. Placeholder looks, for Visual to replace.
 */
public class HearthRenderer implements BlockEntityRenderer<HearthBlockEntity, HearthRenderer.State> {
    /** The slit shows this many steps; the notch marks the charge that makes a pick: three ore and six charcoal. */
    static final int STEPS = 12, NOTCH = 9;
    static final int SLIT_DARK = 0xFF16110E, NOTCH_COLOUR = 0xFFE8E0D0, CHARCOAL = 0xFF2B2622, SCRAP = 0xFF8E8E96, RAW_ORE = 0xFFC9A184, HALF_ORE = 0xFFB8894F, ROASTED_ORE = 0xFFA8604E;

    public static class State extends BlockEntityRenderState {
        Direction facing = Direction.NORTH;
        boolean shaft, bloom;
        final List<Integer> steps = new ArrayList<>();
        int slitLight, bloomColour, bloomLight;
        float bloomSize;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public AABB getRenderBoundingBox(HearthBlockEntity be) {
        BlockPos pos = be.getBlockPos();
        return new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 2, pos.getZ() + 1);
    }

    static int colour(ItemStack measure) {
        HearthBlockEntity.Measure kind = HearthBlockEntity.measure(measure);
        if (kind == HearthBlockEntity.Measure.CHARCOAL) return CHARCOAL;
        if (kind == HearthBlockEntity.Measure.SCRAP) return SCRAP;
        OrePiece piece = OrePieces.of(measure);
        if (piece == null) return RAW_ORE;
        return switch (OrePieces.state(piece)) {
            case RAW -> RAW_ORE;
            case HALF -> HALF_ORE;
            case ROASTED -> ROASTED_ORE;
        };
    }

    @Override
    public void extractRenderState(HearthBlockEntity be, State state, float partialTicks, Vec3 cameraPosition, ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderState.extractBase(be, state, breakProgress);
        Level level = be.getLevel();
        state.steps.clear();
        state.bloom = false;
        state.shaft = false;
        if (level == null) return;
        long now = level.getGameTime();
        state.facing = be.getBlockState().getValue(HearthBlock.FACING);
        BlockPos pos = be.getBlockPos();
        state.shaft = level.getBlockState(pos.above()).getBlock() instanceof ShaftBlock;
        if (state.shaft) {
            // What still stands in the shaft: the burn takes the oldest measures first, from the bottom.
            List<ItemStack> charge = be.charge();
            int standing = Math.min(Math.min(STEPS, charge.size()), be.inShaft(be.clock(now)));
            for (int i = charge.size() - standing; i < charge.size(); i++) state.steps.add(colour(charge.get(i)));
            state.slitLight = LightCoordsUtil.getLightCoords(level, pos.above().relative(state.facing));
        }
        if (be.state() == HearthBlockEntity.State.OPEN && !be.blooms().isEmpty()) {
            state.bloom = true;
            double temp = be.insideTemp(now);
            state.bloomColour = PieceRenderer.heatColour(temp, now, 1e9, PieceRenderer.WORKPIECE_DARK);
            state.bloomLight = temp >= Heat.GLOW_C ? LightCoordsUtil.FULL_BRIGHT : LightCoordsUtil.getLightCoords(level, pos.relative(state.facing));
            int metal = wrought.smith.Pieces.view(be.blooms().getFirst()) == null ? 98 : wrought.smith.Pieces.view(be.blooms().getFirst()).g.metal();
            state.bloomSize = metal >= 90 ? 1f : metal >= 40 ? 0.8f : 0.6f;
        }
    }

    /** Quads in the furnace's own space: the arch faces north, x and z across the block, y up from the hearth's base, in blocks. */
    private record Pen(PoseStack.Pose pose, VertexConsumer buffer) {
        void vertex(float x, float y, float z, int argb, int light, float nx, float ny, float nz) {
            buffer.addVertex(pose, x, y, z).setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        }

        /** A rectangle on a plane of constant z, seen from the north. */
        void north(float x0, float y0, float x1, float y1, float z, int argb, int light) {
            vertex(x1, y0, z, argb, light, 0, 0, -1);
            vertex(x0, y0, z, argb, light, 0, 0, -1);
            vertex(x0, y1, z, argb, light, 0, 0, -1);
            vertex(x1, y1, z, argb, light, 0, 0, -1);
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
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.shaft && !state.bloom) return;
        poseStack.pushPose();
        poseStack.translate(0.5f, 0f, 0.5f);
        poseStack.rotate(Axis.YP.rotationDegrees(180f - state.facing.toYRot()));
        poseStack.translate(-0.5f, 0f, -0.5f);
        collector.submitCustomGeometry(poseStack, PieceRenderer.TYPE, (pose, buffer) -> {
            Pen pen = new Pen(pose, buffer);
            float px = 1 / 16f;
            if (state.shaft) {
                // The slit: a dark strip two pixels wide, twelve steps tall, just proud of the shaft's front.
                float z = -0.004f, x0 = 7 * px, x1 = 9 * px, base = 1 + 2 * px;
                pen.north(x0, base, x1, base + STEPS * px, z, SLIT_DARK, state.slitLight);
                for (int i = 0; i < state.steps.size(); i++)
                    pen.north(x0, base + i * px, x1, base + (i + 1) * px, z - 0.002f, state.steps.get(i), state.slitLight);
                float notch = base + NOTCH * px;
                pen.north(9.5f * px, notch - 0.25f * px, 11 * px, notch + 0.25f * px, z, NOTCH_COLOUR, state.slitLight);
                pen.north(5 * px, notch - 0.25f * px, 6.5f * px, notch + 0.25f * px, z, NOTCH_COLOUR, state.slitLight);
            }
            if (state.bloom) {
                // The first bloom, a lump on the arch's floor.
                float half = 2.6f * px * state.bloomSize, cx = 8 * px, cz = 5 * px, low = 3.6f * px, high = low + 4.2f * px * state.bloomSize;
                int top = PieceRenderer.shade(state.bloomColour, 1f), wall = PieceRenderer.shade(state.bloomColour, PieceRenderer.SIDE);
                pen.up(cx - half, cz - half, cx + half, cz + half, high, top, state.bloomLight);
                pen.north(cx - half, low, cx + half, high, cz - half, wall, state.bloomLight);
                pen.side(cx - half, low, cz - half, high, cz + half, true, wall, state.bloomLight);
                pen.side(cx + half, low, cz - half, high, cz + half, false, wall, state.bloomLight);
            }
        });
        poseStack.popPose();
    }
}
