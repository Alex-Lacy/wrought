package io.github.alexlacy.wrought.forge;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * A tool's glow: a colour it takes on and faint motes of that colour drifting around whoever holds it. It lights
 * nothing (a light block that follows the holder is an idea for later). A glow gem gives the tool the gem's colour;
 * otherwise mithril's silvery shine, hihiirokane's faint red and glowstone's warm yellow blend by how strongly each is
 * in the metal. The tool's render reads {@link #of} too (the client's metal tint), so both always agree.
 */
public final class Glow {
    private Glow() {}

    /** A glow: its colour (RGB) and how strong it is, 0 to 1. */
    public record Shade(int rgb, double strength) {}

    /** Glowstone's colour, and its level at which its glow is at full strength. */
    public static final int GLOWSTONE = 0xFFD966;
    public static final double GLOWSTONE_FULL = 5;

    /** The glow of a forged piece, or null if it has none. */
    public static Shade of(ItemStack piece) {
        for (Inlays.Inlay i : Inlays.of(piece)) if (i.glows()) return new Shade(i.colour, 1);
        Metal m = piece.get(Forge.METAL.get());
        if (m == null) return null;
        double mithril = Fantasy.strength(m, Fantasy.MITHRIL), hihiiro = Fantasy.strength(m, Fantasy.HIHIIROKANE),
                glowstone = Math.min(1, Additives.level(m, Additives.Additive.GLOWSTONE) / GLOWSTONE_FULL);
        double total = mithril + hihiiro + glowstone;
        if (total <= 0) return null;
        double r = 0, g = 0, b = 0;
        int[] colours = {Fantasy.MITHRIL_SHINE, Fantasy.HIHIIRO_GLOW, GLOWSTONE};
        double[] weights = {mithril, hihiiro, glowstone};
        for (int i = 0; i < 3; i++) {
            r += weights[i] * (colours[i] >> 16 & 255);
            g += weights[i] * (colours[i] >> 8 & 255);
            b += weights[i] * (colours[i] & 255);
        }
        int rgb = (int) Math.round(r / total) << 16 | (int) Math.round(g / total) << 8 | (int) Math.round(b / total);
        return new Shade(rgb, Math.max(mithril, Math.max(hihiiro, glowstone)));
    }

    /** Faint motes of the held tool's glow drifting around its holder, seen by everyone near. */
    static void drift(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || !(player.getMainHandItem().getItem() instanceof ForgedToolItem)) return;
        Shade shade = of(player.getMainHandItem());
        if (shade == null || !(player.level() instanceof ServerLevel level)) return;
        int motes = shade.strength() > 0.6 ? 2 : 1;
        level.sendParticles(new DustParticleOptions(shade.rgb(), 0.6f), player.getX(), player.getY() + 1.1, player.getZ(), motes, 0.45, 0.5, 0.45, 0.01);
    }
}
