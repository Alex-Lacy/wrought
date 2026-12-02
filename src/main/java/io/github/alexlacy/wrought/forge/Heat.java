package io.github.alexlacy.wrought.forge;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.wrought.look.MetalLook;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * How hot a piece is: its temperature at a moment (game time). The current heat is worked out on read, cooling
 * towards the air (Newton's law), so a hot piece needs no ticking and sends no updates while it cools.
 * The {@code wrought:heat} component; it is dropped once the piece is cold so cold pieces stack again.
 */
public record Heat(float celsius, long since) {
    public static final Codec<Heat> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.FLOAT.fieldOf("celsius").forGetter(Heat::celsius),
            Codec.LONG.fieldOf("since").forGetter(Heat::since)).apply(i, Heat::new));
    public static final StreamCodec<ByteBuf, Heat> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, Heat::celsius, ByteBufCodecs.VAR_LONG, Heat::since, Heat::new);

    public static final double AIR = 20;
    /**
     * Cooling time constants of a loose piece in air, in ticks: 60 s while it glows (so there is time to carry it from
     * the fire to the anvil or the quench), 25 s once it is below a glow (a pour still goes cold in about two minutes).
     */
    public static final double TAU_TICKS = 1200, TAU_DARK_TICKS = 500;
    /** Where a cooling piece changes from the glowing rate to the dark one. */
    public static final double GLOWING = 475;
    /** Below this it counts as cold (the component goes, pieces stack, handles can be fitted). */
    public static final double COLD = 60;

    public double at(long gameTime) {
        return coolPiece(celsius, Math.max(0, gameTime - since));
    }

    /** A loose piece cooling in air for this many ticks: slowly while it glows, faster below that (exact, in closed form). */
    public static double coolPiece(double from, double ticks) {
        if (from <= GLOWING) return cool(from, ticks, TAU_DARK_TICKS);
        double toDark = TAU_TICKS * Math.log((from - AIR) / (GLOWING - AIR));
        if (ticks <= toDark) return cool(from, ticks, TAU_TICKS);
        return cool(GLOWING, ticks - toDark, TAU_DARK_TICKS);
    }

    public static double cool(double from, double ticks, double tau) {
        return AIR + (from - AIR) * Math.exp(-ticks / tau);
    }

    /** Smith's names for heat colours, by the lowest temperature at which each shows. */
    private static final Object[][] GLOW = {
            {475, "a faint red", 0x5A1408}, {550, "blood red", 0x8E1C0C}, {650, "cherry red", 0xC22A0E}, {750, "bright cherry red", 0xE04A12},
            {850, "orange", 0xF27A1A}, {950, "yellow-orange", 0xFFA531}, {1050, "yellow", 0xFFD25A}, {1175, "pale yellow", 0xFFE89A}, {1300, "white", 0xFFF6DC}};

    /** "glowing cherry red", "too hot to touch", "warm" or "cold". */
    public static String describe(double c) {
        String name = null;
        for (Object[] g : GLOW) if (c >= (int) g[0]) name = (String) g[1];
        if (name != null) return "glowing " + name;
        if (c >= 150) return "too hot to touch";
        if (c >= COLD) return "warm";
        return "cold";
    }

    /** The glow colour at this temperature, or -1 when it doesn't glow. */
    public static int glow(double c) {
        if (c < (int) GLOW[0][0]) return -1;
        for (int i = 1; i < GLOW.length; i++) {
            int t0 = (int) GLOW[i - 1][0], t1 = (int) GLOW[i][0];
            if (c <= t1) {
                double t = (c - t0) / (t1 - t0);
                return MetalLook.rgb(MetalLook.lab((int) GLOW[i - 1][2]).lerp(MetalLook.lab((int) GLOW[i][2]), t));
            }
        }
        return (int) GLOW[GLOW.length - 1][2];
    }

    /** The metal's colour with its glow over it: none below a faint red, all glow from bright cherry up. */
    public static int tint(int metalRgb, double c) {
        int g = glow(c);
        if (g < 0) return metalRgb;
        double k = Math.min(1, Math.max(0, (c - 450) / 350));
        return MetalLook.rgb(MetalLook.lab(metalRgb).lerp(MetalLook.lab(g), k));
    }

    /** Block light for a heat level: none cold, rising with the glow to 15 when white-hot. */
    public static int light(int level) {
        return level <= 0 ? 0 : Math.min(15, 2 * level + 1);
    }

    /** 0 (no glow) to 7 (white), for block states and light. */
    public static int level(double c) {
        if (c < 475) return 0;
        return (int) Math.min(7, 1 + (c - 475) / 105);
    }
}
