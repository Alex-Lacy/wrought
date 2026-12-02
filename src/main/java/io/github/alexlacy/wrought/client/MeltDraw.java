package io.github.alexlacy.wrought.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.alexlacy.wrought.forge.Forge;
import io.github.alexlacy.wrought.forge.Heat;
import io.github.alexlacy.wrought.forge.MeltBlockEntity;
import io.github.alexlacy.wrought.forge.Metal;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Drawing shared by the crucible and smelter renderers: solid pieces as small copies of their items, glowing with
 * their heat, and flat sheets of melt, crust, dross and fuel from block-atlas sprites (so animated ones animate).
 */
final class MeltDraw {
    private MeltDraw() {}

    static final Identifier MOLTEN = Identifier.fromNamespaceAndPath("wrought", "block/molten");
    static final Identifier CRUST = Identifier.fromNamespaceAndPath("wrought", "block/molten_crust");
    static final Identifier SOLID = Identifier.fromNamespaceAndPath("wrought", "block/solid_metal");
    static final Identifier DROSS = Identifier.fromNamespaceAndPath("wrought", "block/shaft_slag");
    static final Identifier FUEL = Identifier.withDefaultNamespace("block/coal_block");
    /** Heat from which a piece visibly glows and is drawn at full brightness. */
    static final double GLOWS = 550;

    static RenderType sheet() {
        return RenderTypes.entityTranslucent(TextureAtlas.LOCATION_BLOCKS);
    }

    static TextureAtlasSprite sprite(Identifier id) {
        return Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS).getSprite(id);
    }

    /** Light for something at this heat: full once it glows. */
    static int light(int lightCoords, double celsius) {
        return celsius >= GLOWS ? LightCoordsUtil.FULL_BRIGHT : lightCoords;
    }

    /** How strongly the glow shows over a thing's own colour (0 to 1), as {@link Heat#tint} weighs it. */
    static double glowStrength(double celsius) {
        return Heat.glow(celsius) < 0 ? 0 : Math.min(1, Math.max(0, (celsius - 450) / 350));
    }

    private static final Map<Metal, double[]> RANGES = new HashMap<>();

    /** How far through its melting range a piece is at this heat: 0 solid, 1 all liquid. */
    static float melt(Metal m, double celsius) {
        if (RANGES.size() > 256) RANGES.clear();
        double[] r = RANGES.computeIfAbsent(m, k -> k.meltingRange());
        if (Double.isNaN(r[0]) || Double.isNaN(r[1]) || celsius <= r[0]) return 0;
        return (float) Math.min(1, (celsius - r[0]) / Math.max(1, r[1] - r[0]));
    }

    /** A piece as drawn: its item, where it lies (blocks, in the renderer's space), how it turns, and its heat and melt. */
    record Piece(ItemStackRenderState item, float x, float y, float z, float yaw, float scale, double celsius, float melt) {}

    /** The item a piece shows as: what it went in as, or a cake of its metal. */
    static ItemStack itemOf(MeltBlockEntity.Piece p, double celsius) {
        if (!p.source().isEmpty()) return p.source().copyWithCount(1);
        return Forge.cake(p.metal(), p.nuggets(), celsius, 0);
    }

    static ItemStackRenderState resolve(ItemModelResolver resolver, ItemStack stack, Level level, int seed) {
        var state = new ItemStackRenderState();
        resolver.updateForTopItem(state, stack, ItemDisplayContext.FIXED, level, null, seed);
        return state;
    }

    /** A seeded spot in [lo, hi) on each axis and a turn, the same every frame for the same seed. */
    static float[] spot(long seed, float lo, float hi) {
        var rnd = RandomSource.create(seed);
        return new float[]{lo + rnd.nextFloat() * (hi - lo), lo + rnd.nextFloat() * (hi - lo), rnd.nextFloat() * 360};
    }

    /**
     * Lays a piece flat at its spot. As it melts it sinks and shrinks into what is under it; once it glows it is drawn
     * at full brightness with a sheet of its heat colour over it, stronger the hotter it is.
     */
    static void piece(Piece p, PoseStack pose, SubmitNodeCollector out, int lightCoords) {
        if (p.item().isEmpty() || p.melt() >= 1) return;
        float scale = p.scale() * (1 - 0.6f * p.melt());
        float y = p.y() - p.melt() * p.scale() * 0.12f;
        pose.pushPose();
        pose.translate(p.x(), y + scale / 32, p.z());
        pose.rotateDegrees(Axis.YP, p.yaw());
        pose.rotateDegrees(Axis.XP, 90);
        pose.scale(scale, scale, scale);
        p.item().submit(pose, out, light(lightCoords, p.celsius()), OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
        double k = glowStrength(p.celsius());
        if (k > 0) {
            int glow = Heat.glow(p.celsius());
            float h = scale * 0.42f;
            pose.pushPose();
            pose.translate(p.x(), y + scale / 16 + 0.002f, p.z());
            pose.rotateDegrees(Axis.YP, p.yaw());
            int argb = (int) (90 + 140 * k) << 24 | glow;
            flat(pose, out, sprite(MOLTEN), -h, -h, h, h, 0, argb, LightCoordsUtil.FULL_BRIGHT);
            pose.popPose();
        }
    }

    /** A flat, upward sheet over [x0, x1] by [z0, z1] at height y, textured with (the matching part of) a sprite. */
    static void flat(PoseStack pose, SubmitNodeCollector out, TextureAtlasSprite s, float x0, float z0, float x1, float z1, float y, int argb, int light) {
        out.submitCustomGeometry(pose, sheet(), (p, buf) -> {
            float u0 = s.getU(frac(x0)), u1 = s.getU(frac(x0) + (x1 - x0)), v0 = s.getV(frac(z0)), v1 = s.getV(frac(z0) + (z1 - z0));
            vertex(buf, p, x0, y, z0, u0, v0, argb, light, 0, 1, 0);
            vertex(buf, p, x0, y, z1, u0, v1, argb, light, 0, 1, 0);
            vertex(buf, p, x1, y, z1, u1, v1, argb, light, 0, 1, 0);
            vertex(buf, p, x1, y, z0, u1, v0, argb, light, 0, 1, 0);
        });
    }

    /** An upright box (no top or bottom) from (x0, y0, z0) to (x1, y1, z1): a falling stream. */
    static void column(PoseStack pose, SubmitNodeCollector out, TextureAtlasSprite s, float x0, float y0, float z0, float x1, float y1, float z1, int argb, int light) {
        out.submitCustomGeometry(pose, sheet(), (p, buf) -> {
            float u0 = s.getU0(), u1 = s.getU(Math.min(1, Math.max(x1 - x0, z1 - z0))), v0 = s.getV0(), v1 = s.getV(Math.min(1, y1 - y0));
            float[][] sides = {{x0, z0, x1, z0, 0, -1}, {x1, z1, x0, z1, 0, 1}, {x0, z1, x0, z0, -1, 0}, {x1, z0, x1, z1, 1, 0}};
            for (float[] f : sides) {
                vertex(buf, p, f[0], y1, f[1], u0, v0, argb, light, f[4], 0, f[5]);
                vertex(buf, p, f[0], y0, f[1], u0, v1, argb, light, f[4], 0, f[5]);
                vertex(buf, p, f[2], y0, f[3], u1, v1, argb, light, f[4], 0, f[5]);
                vertex(buf, p, f[2], y1, f[3], u1, v0, argb, light, f[4], 0, f[5]);
            }
        });
    }

    /** A sloped strip from (x0, y0, z0) to (x1, y1, z1), w wide across: the stream's run over the lip. */
    static void strip(PoseStack pose, SubmitNodeCollector out, TextureAtlasSprite s, float x0, float y0, float z0, float x1, float y1, float z1, float halfWidth, int argb, int light) {
        out.submitCustomGeometry(pose, sheet(), (p, buf) -> {
            float dx = x1 - x0, dz = z1 - z0, len = (float) Math.sqrt(dx * dx + dz * dz);
            float ax = -dz / len * halfWidth, az = dx / len * halfWidth;
            float u0 = s.getU0(), u1 = s.getU(Math.min(1, 2 * halfWidth)), v0 = s.getV0(), v1 = s.getV(Math.min(1, len));
            vertex(buf, p, x0 - ax, y0, z0 - az, u0, v0, argb, light, 0, 1, 0);
            vertex(buf, p, x1 - ax, y1, z1 - az, u0, v1, argb, light, 0, 1, 0);
            vertex(buf, p, x1 + ax, y1, z1 + az, u1, v1, argb, light, 0, 1, 0);
            vertex(buf, p, x0 + ax, y0, z0 + az, u1, v0, argb, light, 0, 1, 0);
        });
    }

    private static float frac(float v) {
        return v - (float) Math.floor(v);
    }

    private static void vertex(VertexConsumer buf, PoseStack.Pose p, float x, float y, float z, float u, float v, int argb, int light, float nx, float ny, float nz) {
        buf.addVertex(p, x, y, z).setColor(argb).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, nx, ny, nz);
    }

    /** Dark bits of floating fuel and grey flakes of dross over a surface, at seeded spots. */
    static void floaters(PoseStack pose, SubmitNodeCollector out, long seed, float lo, float hi, float y, int drossFlakes, int fuelBits, double celsius, int lightCoords) {
        var dross = sprite(DROSS);
        var fuel = sprite(FUEL);
        float room = hi - lo;
        for (int i = 0; i < drossFlakes; i++) {
            float[] at = spot(seed * 31 + i, lo, hi);
            float r = room * (0.12f + 0.05f * (i % 3));
            float x0 = Math.max(lo, at[0] - r), z0 = Math.max(lo, at[1] - r), x1 = Math.min(hi, at[0] + r), z1 = Math.min(hi, at[1] + r);
            flat(pose, out, dross, x0, z0, x1, z1, y + 0.004f + 0.0005f * i, 0xFF000000 | Heat.tint(0x8C8780, celsius), light(lightCoords, celsius));
        }
        for (int i = 0; i < fuelBits; i++) {
            float[] at = spot(seed * 57 + 1000 + i, lo, hi);
            float r = room * 0.05f;
            // embers: dark, with a dull red in the hot
            int colour = celsius >= GLOWS ? 0x3A1A10 : 0x222222;
            flat(pose, out, fuel, at[0] - r, at[1] - r, at[0] + r, at[1] + r, y + 0.008f, 0xFF000000 | colour, light(lightCoords, celsius));
        }
    }
}
