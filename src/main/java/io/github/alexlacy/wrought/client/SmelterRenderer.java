package io.github.alexlacy.wrought.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.alexlacy.wrought.forge.Heat;
import io.github.alexlacy.wrought.forge.MeltBlockEntity;
import io.github.alexlacy.wrought.forge.SmelterBlock;
import io.github.alexlacy.wrought.forge.SmelterBlockEntity;
import io.github.alexlacy.wrought.forge.SmelterShaftBlock;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What shows of a smelter's contents beyond the shaft's own surface model: the top of the charge as its items (ore,
 * ingots and the fuel among them), lying on that surface and glowing with the shaft's heat, sinking as the charge melts
 * down; and with the metal tap open, a glowing stream from the tap over the lip and down into what stands in front.
 */
public final class SmelterRenderer implements BlockEntityRenderer<SmelterBlockEntity, SmelterRenderer.State> {
    public static final class State extends BlockEntityRenderState {
        double celsius;
        int colour;
        @Nullable Direction facing;
        boolean stream;
        float streamTo;
        final List<MeltDraw.Piece> pieces = new ArrayList<>();
    }

    private final ItemModelResolver items;

    public SmelterRenderer(BlockEntityRendererProvider.Context context) {
        this.items = context.itemModelResolver();
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public AABB getRenderBoundingBox(SmelterBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(2, 0, 2).expandTowards(0, SmelterBlockEntity.MAX_HEIGHT + 1, 0).expandTowards(0, -1, 0);
    }

    @Override
    public void extractRenderState(SmelterBlockEntity be, State s, float partialTicks, Vec3 camera, ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(be, s, partialTicks, camera, breakProgress);
        var level = be.getLevel();
        s.celsius = be.temperature();
        s.colour = be.clientColour();
        s.facing = be.getBlockState().getValue(SmelterBlock.FACING);
        s.pieces.clear();
        s.stream = false;
        if (level == null) return;
        BlockPos pos = be.getBlockPos();

        // the tap: open, with molten metal behind it
        if (be.tapOpen() && be.poolState() == MeltBlockEntity.PoolState.MOLTEN) {
            s.stream = true;
            BlockPos front = pos.relative(s.facing);
            s.streamTo = level.getBlockState(front).isAir() ? -0.9f : 0.2f; // into what stands in front, or down to the block below
        }

        // the top of the charge, on the surface the shaft shows
        Direction side = be.side();
        if (side == null || be.height() == 0) return;
        Direction back = s.facing.getOpposite();
        int layer = 0, quarters = 0;
        SmelterShaftBlock.Surface surface = SmelterShaftBlock.Surface.NONE;
        for (int up = 1; up <= be.height(); up++) {
            var st = level.getBlockState(pos.above(up));
            if (st.is(io.github.alexlacy.wrought.forge.Forge.SMELTER_SHAFT.get()) && st.getValue(SmelterShaftBlock.SURFACE) != SmelterShaftBlock.Surface.NONE) {
                layer = up;
                quarters = st.getValue(SmelterShaftBlock.LEVEL);
                surface = st.getValue(SmelterShaftBlock.SURFACE);
            }
        }
        if (surface != SmelterShaftBlock.Surface.CHARGE && surface != SmelterShaftBlock.Surface.FIRE) return;
        float y = layer + (surface == SmelterShaftBlock.Surface.FIRE ? 0.5f : 4 * quarters) / 16f + 0.01f;
        // the bore, in this block's space: the two-block square less the walls
        float wall = SmelterShaftBlock.WALL / 16f;
        float x0 = Math.min(0, Math.min(side.getStepX(), back.getStepX())) + wall, x1 = Math.max(0, Math.max(side.getStepX(), back.getStepX())) + 1 - wall;
        float z0 = Math.min(0, Math.min(side.getStepZ(), back.getStepZ())) + wall, z1 = Math.max(0, Math.max(side.getStepZ(), back.getStepZ())) + 1 - wall;
        List<ItemStack> shown = new ArrayList<>();
        List<io.github.alexlacy.wrought.forge.Metal> metals = new ArrayList<>();
        if (surface == SmelterShaftBlock.Surface.CHARGE)
            for (var p : be.pieces()) {
                shown.add(MeltDraw.itemOf(p, s.celsius));
                metals.add(p.metal());
            }
        int fuel = be.carbon() <= 0 ? 0 : Math.min(4, (int) Math.ceil(be.carbon() / 4));
        for (int i = 0; i < fuel; i++) {
            shown.add(new ItemStack(Items.CHARCOAL));
            metals.add(null);
        }
        long seed = pos.asLong();
        float margin = 0.15f;
        for (int i = 0; i < shown.size(); i++) {
            float[] at = MeltDraw.spot(seed * 13 + i, 0, 1);
            float x = x0 + margin + at[0] * (x1 - x0 - 2 * margin), z = z0 + margin + at[1] * (z1 - z0 - 2 * margin);
            var m = metals.get(i);
            s.pieces.add(new MeltDraw.Piece(MeltDraw.resolve(items, shown.get(i), level, (int) seed + i), x, y + (i / 4) * 0.02f, z, at[2], 0.42f, s.celsius,
                    m == null ? 0 : MeltDraw.melt(m, s.celsius)));
        }
    }

    @Override
    public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        int light = LightCoordsUtil.pack(Math.max(LightCoordsUtil.block(s.lightCoords), Heat.light(Heat.level(s.celsius))), LightCoordsUtil.sky(s.lightCoords));
        for (var p : s.pieces) MeltDraw.piece(p, pose, out, light);
        if (s.stream && s.facing != null) {
            // out of the tap (5 px up the front), over the lip, and down
            int argb = 0xFF000000 | Heat.tint(s.colour, s.celsius);
            var molten = MeltDraw.sprite(MeltDraw.MOLTEN);
            float fx = s.facing.getStepX(), fz = s.facing.getStepZ();
            float sx = 0.5f + 0.5f * fx, sz = 0.5f + 0.5f * fz, ex = 0.5f + 0.72f * fx, ez = 0.5f + 0.72f * fz;
            float w = 1 / 16f, tap = 5 / 16f, lip = 4 / 16f;
            MeltDraw.strip(pose, out, molten, sx, tap, sz, ex, lip, ez, w, argb, LightCoordsUtil.FULL_BRIGHT);
            MeltDraw.column(pose, out, molten, ex - w + 0.04f * fx, s.streamTo, ez - w + 0.04f * fz, ex + w + 0.04f * fx, lip, ez + w + 0.04f * fz, argb, LightCoordsUtil.FULL_BRIGHT);
        }
    }
}
