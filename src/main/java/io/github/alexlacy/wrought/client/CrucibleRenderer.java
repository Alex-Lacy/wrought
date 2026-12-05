package io.github.alexlacy.wrought.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.alexlacy.wrought.forge.CrucibleBlockEntity;
import io.github.alexlacy.wrought.forge.Heat;
import io.github.alexlacy.wrought.forge.MeltBlockEntity;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What is in a crucible. Solid pieces lie as small copies of their items (up to nine, each at its own fixed spot),
 * glowing with the heat and sinking into the pool as they pass through their melting range. The pool is a sheet at
 * its fill height: the melt, tinted with its metal and heat and gently moving; with a crust of plates over it while
 * it is part solid; dull metal once it has set. Dross floats as grey flakes and charcoal as dark bits.
 */
public final class CrucibleRenderer implements BlockEntityRenderer<CrucibleBlockEntity, CrucibleRenderer.State> {
    /** Pieces drawn at most. */
    static final int SHOWN = 9;

    public static final class State extends BlockEntityRenderState {
        boolean small;
        double celsius;
        int colour;
        MeltBlockEntity.PoolState pool = MeltBlockEntity.PoolState.EMPTY;
        /** Share of the pool between solidus and liquidus that is liquid (for the crust), 0 to 1. */
        float liquid;
        float poolFill;
        int drossFlakes, fuelBits;
        float time;
        long seed;
        final List<MeltDraw.Piece> pieces = new ArrayList<>();
    }

    private final ItemModelResolver items;

    public CrucibleRenderer(BlockEntityRendererProvider.Context context) {
        this.items = context.itemModelResolver();
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    /** Inside of the pot, in blocks: the floor, the depth the contents fill, and the walls' inner edges. */
    static float floor(boolean small) {
        return small ? 1 / 16f : 2 / 16f;
    }

    static float depth(boolean small) {
        return small ? 6 / 16f : 10 / 16f;
    }

    static float lo(boolean small) {
        return small ? 5 / 16f : 4 / 16f;
    }

    static float hi(boolean small) {
        return 1 - lo(small);
    }

    @Override
    public void extractRenderState(CrucibleBlockEntity be, State s, float partialTicks, Vec3 camera, ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(be, s, partialTicks, camera, breakProgress);
        s.small = be.small();
        s.celsius = be.temperature();
        s.colour = be.clientColour();
        s.pool = be.poolState();
        double[] r = be.poolRange();
        s.liquid = s.pool == MeltBlockEntity.PoolState.MUSHY ? (float) Math.max(0, Math.min(1, (s.celsius - r[0]) / Math.max(1, r[1] - r[0]))) : s.pool == MeltBlockEntity.PoolState.MOLTEN ? 1 : 0;
        s.poolFill = Math.min(1, be.poolNuggets() / (float) be.capacity());
        s.drossFlakes = be.dross() <= 0 ? 0 : Math.min(10, 1 + be.dross() / 3);
        s.fuelBits = be.carbon() <= 0 ? 0 : Math.min(8, (int) Math.ceil(be.carbon() * 1.5));
        s.time = be.getLevel() == null ? 0 : (be.getLevel().getGameTime() % 24000) + partialTicks;
        s.seed = be.getBlockPos().asLong();
        s.pieces.clear();
        var pieces = be.pieces();
        float lo = lo(s.small), hi = hi(s.small), margin = s.small ? 1.2f / 16 : 1.8f / 16;
        float base = floor(s.small) + depth(s.small) * s.poolFill;
        float scale = s.small ? 0.22f : 0.3f;
        int first = Math.max(0, pieces.size() - SHOWN);
        for (int i = first; i < pieces.size(); i++) {
            var p = pieces.get(i);
            float[] at = MeltDraw.spot(s.seed * 17 + i, lo + margin, hi - margin);
            int n = i - first;
            float y = base + (n / 3) * scale / 12; // they pile up in threes
            s.pieces.add(new MeltDraw.Piece(MeltDraw.resolve(items, MeltDraw.itemOf(p, s.celsius), be.getLevel(), (int) s.seed + i),
                    at[0], y, at[1], at[2], scale, s.celsius, MeltDraw.melt(p.metal(), s.celsius)));
        }
    }

    @Override
    public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        float lo = lo(s.small), hi = hi(s.small);
        float top = floor(s.small) + depth(s.small) * s.poolFill;
        if (s.pool != MeltBlockEntity.PoolState.EMPTY) {
            if (s.pool == MeltBlockEntity.PoolState.FROZEN) {
                // a set cake: dull metal, glowing only while it is still red hot
                MeltDraw.flat(pose, out, MeltDraw.sprite(MeltDraw.SOLID), lo, lo, hi, hi, top, 0xFF000000 | Heat.tint(s.colour, s.celsius), MeltDraw.light(s.lightCoords, s.celsius));
            } else {
                float bob = (float) Math.sin(s.time * 0.08) * 0.004f;
                MeltDraw.flat(pose, out, MeltDraw.sprite(MeltDraw.MOLTEN), lo, lo, hi, hi, top + bob, 0xFF000000 | Heat.tint(s.colour, s.celsius), LightCoordsUtil.FULL_BRIGHT);
                if (s.liquid < 1) { // part solid: plates of plain metal over the melt, its glow showing in the cracks
                    int a = (int) (255 * Math.min(1, 1.2 * (1 - s.liquid)));
                    MeltDraw.flat(pose, out, MeltDraw.sprite(MeltDraw.CRUST), lo, lo, hi, hi, top + bob + 0.003f, a << 24 | s.colour, s.lightCoords);
                }
            }
        }
        float surface = s.pool == MeltBlockEntity.PoolState.EMPTY ? floor(s.small) : top;
        MeltDraw.floaters(pose, out, s.seed, lo, hi, surface, s.drossFlakes, s.fuelBits, s.celsius, s.lightCoords);
        for (var p : s.pieces) MeltDraw.piece(p, pose, out, s.lightCoords);
    }
}
