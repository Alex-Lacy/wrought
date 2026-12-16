package io.github.alexlacy.wrought.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.alexlacy.wrought.smith.ForgeBlockEntity;
import io.github.alexlacy.wrought.smith.rule.Heat;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Draws the piece in the forge's fire: a small lump on the charcoal bed, in its heat colour. */
public class ForgeRenderer implements BlockEntityRenderer<ForgeBlockEntity, ForgeRenderer.State> {
    public static class State extends BlockEntityRenderState {
        boolean lump;
        int colour, light;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(ForgeBlockEntity be, State state, float partialTicks, Vec3 cameraPosition, ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderState.extractBase(be, state, breakProgress);
        Level level = be.getLevel();
        state.lump = level != null && be.hasPiece();
        if (!state.lump) return;
        long now = level.getGameTime();
        double temp = be.pieceTemp(now);
        state.colour = PieceRenderer.heatColour(temp, now, be.pieceTicksToDropState(now), PieceRenderer.WORKPIECE_DARK);
        state.light = temp >= Heat.GLOW_C ? LightCoordsUtil.FULL_BRIGHT : state.lightCoords;
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.lump) return;
        collector.submitCustomGeometry(poseStack, PieceRenderer.TYPE, (pose, buffer) -> {
            // Grid space with the forge's bed as the base: a lump 6 by 4 cells and 3 pixels high in the middle.
            PieceRenderer.Pen pen = new PieceRenderer.Pen(pose, buffer, Direction.Axis.X);
            float low = 10 / 16f, high = 13 / 16f;
            int top = PieceRenderer.shade(state.colour, 1f), side = PieceRenderer.shade(state.colour, PieceRenderer.SIDE);
            pen.top(3, 2, 9, 6, high, top, state.light);
            pen.wall(3, 2, 9, 2, low, high, side, state.light);
            pen.wall(3, 6, 9, 6, low, high, side, state.light);
            pen.wall(3, 2, 3, 6, low, high, side, state.light);
            pen.wall(9, 2, 9, 6, low, high, side, state.light);
        });
    }
}
