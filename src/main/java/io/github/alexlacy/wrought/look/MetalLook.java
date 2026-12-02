package io.github.alexlacy.wrought.look;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Minecraft-free maths for how a piece of metal looks: the alloy's colour from its composition, the finish
 * a process leaves (cast, forged, quenched), the temper colour a steel shows after tempering, and the grain
 * pattern its additives (inclusions) draw. {@link #compose} layers them onto a greyscale 16 x 16 shape.
 *
 * <p>Colours mix in OKLab, a perceptual space, so a 50/50 mix looks halfway between its parts. Copper and gold
 * are strong tints: a little of either colours a whole alloy, as it does in real bronze and tumbaga.
 */
public final class MetalLook {
    private MetalLook() {}

    /** Size of an item texture. */
    public static final int SIZE = 16;

    // ----- colour spaces -----

    /** A colour in OKLab: lightness 0..1 and two opponent axes (a: green to red, b: blue to yellow). */
    public record Lab(double l, double a, double b) {
        public Lab lerp(Lab o, double t) {
            return new Lab(l + (o.l - l) * t, a + (o.a - a) * t, b + (o.b - b) * t);
        }

        public Lab withL(double nl) {
            return new Lab(nl, a, b);
        }
    }

    private static double toLinear(int c) {
        double v = c / 255.0;
        return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    private static int fromLinear(double v) {
        v = Math.max(0, Math.min(1, v));
        double s = v <= 0.0031308 ? v * 12.92 : 1.055 * Math.pow(v, 1 / 2.4) - 0.055;
        return (int) Math.round(Math.max(0, Math.min(1, s)) * 255);
    }

    public static Lab lab(int rgb) {
        double r = toLinear(rgb >> 16 & 255), g = toLinear(rgb >> 8 & 255), b = toLinear(rgb & 255);
        double l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
        double m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
        double s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
        return new Lab(0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
                1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
                0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s);
    }

    public static int rgb(Lab c) {
        double l = c.l + 0.3963377774 * c.a + 0.2158037573 * c.b;
        double m = c.l - 0.1055613458 * c.a - 0.0638541728 * c.b;
        double s = c.l - 0.0894841775 * c.a - 1.2914855480 * c.b;
        l = l * l * l;
        m = m * m * m;
        s = s * s * s;
        int r = fromLinear(4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s);
        int g = fromLinear(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s);
        int b = fromLinear(-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s);
        return r << 16 | g << 8 | b;
    }

    // ----- alloy colour -----

    /** Each element's colour as a polished metal (or, for non-metals, the tint it lends). */
    public static final Map<String, Integer> ELEMENT = new LinkedHashMap<>();
    /** How strongly an element tints a mix: copper and gold dominate, the white metals barely tint. */
    public static final Map<String, Double> STRENGTH = new LinkedHashMap<>();

    static {
        element("fe", 0xA9ADB1, 1.0);
        element("c", 0x3A3A3A, 0.6);
        element("cu", 0xC8754A, 3.0);
        element("au", 0xE7BE4B, 3.0);
        element("ag", 0xD9DCDF, 1.0);
        element("sn", 0xC9CBC4, 1.0);
        element("zn", 0xB8C1C6, 1.0);
        element("ni", 0xB9B4A6, 1.0);
        element("as", 0x9EA2A0, 1.0);
        element("p", 0xB9A779, 0.8);
        element("ti", 0x9E9FA8, 1.0);
        // Fantasy metals, tuned like the others.
        element("hihiirokane", 0xD8402E, 3.0);
        element("mithril", 0xC9E4F2, 1.5);
        element("netherite", 0x4D494D, 1.5);
        element("antarcticite", 0xA9DEF3, 2.0);
    }

    private static void element(String id, int rgb, double strength) {
        ELEMENT.put(id, rgb);
        STRENGTH.put(id, strength);
    }

    /**
     * The alloy's colour: lightness is the plain average of its parts, while hue and saturation are an average
     * weighted by each element's tint strength. Unknown elements count as grey iron.
     */
    public static int alloyColour(Map<String, Double> composition) {
        double total = 0, l = 0, a = 0, b = 0, wsum = 0;
        for (var e : composition.entrySet()) if (!e.getKey().startsWith("add_")) total += e.getValue(); // additives show in the grain, not the base colour
        if (total <= 0) return ELEMENT.get("fe");
        for (var e : composition.entrySet()) {
            if (e.getKey().startsWith("add_")) continue;
            double share = e.getValue() / total;
            Lab c = lab(ELEMENT.getOrDefault(e.getKey(), ELEMENT.get("fe")));
            double w = share * STRENGTH.getOrDefault(e.getKey(), 1.0);
            l += share * c.l;
            a += w * c.a;
            b += w * c.b;
            wsum += w;
        }
        return rgb(new Lab(l, a / wsum, b / wsum));
    }

    // ----- temper colours -----

    /** Temper (oxide film) colours on bright steel by temperature in degrees C, from a smith's chart. */
    private static final int[][] TEMPER = {
            {200, 0xF4EDC6}, {220, 0xF0DFA0}, {230, 0xE6CB78}, {240, 0xD6A955}, {255, 0xB07A3C},
            {265, 0x8E5A4E}, {275, 0x7A3F7C}, {285, 0x58398C}, {295, 0x3A50A8}, {310, 0x6A8FC0}, {330, 0x8C9AA6}};

    /** The temper colour for this temperature, or -1 below 200 C where no film forms. Above 330 C the film greys out. */
    public static int temperColour(int celsius) {
        if (celsius < TEMPER[0][0]) return -1;
        for (int i = 1; i < TEMPER.length; i++) {
            if (celsius <= TEMPER[i][0]) {
                double t = (celsius - TEMPER[i - 1][0]) / (double) (TEMPER[i][0] - TEMPER[i - 1][0]);
                return rgb(lab(TEMPER[i - 1][1]).lerp(lab(TEMPER[i][1]), t));
            }
        }
        return TEMPER[TEMPER.length - 1][1];
    }

    // ----- grain pattern -----

    /**
     * How strongly additives show, 0..1, from their volume fraction: nothing below 0.1%, full at 10% (where
     * the toughness model is already at its brittle floor, so a busy pattern warns of a brittle tool).
     */
    public static double patternLevel(double additiveFraction) {
        if (additiveFraction <= 0.001) return 0;
        return Math.min(1, Math.log10(additiveFraction / 0.001) / 2);
    }

    /** Smooth value noise on a 16-cell lattice that wraps, so patterns tile. */
    private static double noise(long seed, double x, double y, int period) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
        double fx = x - x0, fy = y - y0;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        double v00 = hash(seed, x0, y0, period), v10 = hash(seed, x0 + 1, y0, period);
        double v01 = hash(seed, x0, y0 + 1, period), v11 = hash(seed, x0 + 1, y0 + 1, period);
        return (v00 + (v10 - v00) * fx) + ((v01 + (v11 - v01) * fx) - (v00 + (v10 - v00) * fx)) * fy;
    }

    private static double hash(long seed, int x, int y, int period) {
        x = Math.floorMod(x, period);
        y = Math.floorMod(y, period);
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        return (h >>> 11) * 0x1.0p-53;
    }

    /**
     * The grain mask, 0..1 per pixel: wavy bands like a wootz or watered-steel pattern, warped by noise. Denser
     * and higher in contrast the more additive there is; the seed (per item or per pour) varies the waves.
     */
    public static double[] grain(long seed, double additiveFraction) {
        double level = patternLevel(additiveFraction);
        double[] out = new double[SIZE * SIZE];
        if (level <= 0) return out;
        double angle = hash(seed, 7, 3, 1 << 20) * Math.PI;
        double freq = 0.55 + 1.5 * level;
        double contrast = 0.35 + 0.65 * level;
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                double warp = 3.2 * noise(seed, x / 4.0, y / 4.0, 4) + 1.6 * noise(seed + 1, x / 2.0, y / 2.0, 8);
                double u = x * Math.cos(angle) + y * Math.sin(angle);
                double band = 0.5 + 0.5 * Math.sin(u * freq + warp * 2.2);
                // Sharpen: real patterns are fine bright lines on a darker matrix.
                band = Math.pow(band, 2.5 - level);
                out[y * SIZE + x] = band * contrast;
            }
        }
        return out;
    }

    // ----- finish and composition -----

    /** The surface a process leaves. */
    public enum Finish { CAST, FORGED, QUENCHED }

    /** Everything that decides a part's look. temperC below 200 (or 0) means untempered. */
    public record Spec(Map<String, Double> composition, Finish finish, int additiveRgb, double additiveFraction, int temperC, long seed) {}

    /**
     * Paints a part: shade is the part's greyscale shape (ARGB; the red channel is its lightness, alpha its
     * outline). Returns ARGB pixels, 16 x 16.
     */
    public static int[] compose(int[] shade, Spec spec) {
        Lab metal = lab(alloyColour(spec.composition()));
        Lab additive = lab(spec.additiveRgb());
        int temper = temperColour(spec.temperC());
        Lab film = temper < 0 ? null : lab(temper);
        double[] grain = grain(spec.seed(), spec.additiveFraction());
        int[] out = new int[SIZE * SIZE];
        for (int i = 0; i < out.length; i++) {
            int alpha = shade[i] >>> 24;
            if (alpha == 0) continue;
            int x = i % SIZE, y = i / SIZE;
            double light = (shade[i] >> 16 & 255) / 255.0; // 0..1 shading of the shape
            Lab c = metal.withL(metal.l() * (0.55 + 0.6 * light));
            switch (spec.finish()) {
                case CAST -> {
                    // A rough, sandy skin: speckled and a little dull.
                    double sand = hash(spec.seed() + 99, x, y, SIZE) - 0.5;
                    c = c.withL(c.l() * 0.9 + sand * 0.09);
                }
                case FORGED -> {
                    // Hammer facets: soft brighter patches.
                    double facet = noise(spec.seed() + 5, x / 3.0, y / 3.0, 6);
                    c = c.withL(Math.min(1, c.l() * (1.02 + 0.12 * facet)));
                }
                case QUENCHED -> {
                    // Dark mill scale in patches.
                    double scale = noise(spec.seed() + 11, x / 2.5, y / 2.5, 7);
                    c = c.lerp(new Lab(0.28, -0.005, -0.015), 0.55 + 0.3 * scale);
                }
            }
            if (grain[i] > 0) {
                // Additives draw lines in their own tint, keeping some of the metal's shading.
                Lab line = additive.withL((additive.l() + c.l()) / 2 + 0.08);
                c = c.lerp(line, grain[i]);
            }
            if (film != null && spec.finish() != Finish.QUENCHED) {
                // The temper film colours the bright metal but follows its shading.
                c = c.lerp(film.withL(film.l() * (0.7 + 0.35 * light)), 0.7);
            }
            out[i] = alpha << 24 | rgb(c);
        }
        return out;
    }

    // ----- placeholder part shapes (until real art exists) -----

    /** A diagonal blade with a bright edge, as a greyscale shape. */
    public static int[] bladeShape() {
        int[] s = new int[SIZE * SIZE];
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                // Distance from the blade's centre line (bottom-left to top-right).
                double d = (x + y - 15) / Math.sqrt(2);
                double along = (x - y + 15) / 2.0;
                if (along < 3 || along > 15 || Math.abs(d) > 1.6) continue;
                double light = d < -0.5 ? 0.95 : d < 0.6 ? 0.7 : 0.45;
                if (along > 14) light = 0.9; // the tip
                s[y * SIZE + x] = 0xFF000000 | ((int) (light * 255) << 16);
            }
        }
        return s;
    }

    /** A pickaxe head, as a greyscale shape. */
    public static int[] pickShape() {
        String[] rows = {
                "................",
                "....77777777....",
                "..779999999977..",
                ".7995555555997..",
                "795..........597",
                "75............57",
                "7..............7",
                "................",
                "................",
                "................",
                "................",
                "................",
                "................",
                "................",
                "................",
                "................"};
        int[] s = new int[SIZE * SIZE];
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                char ch = rows[y].charAt(x);
                if (ch == '.') continue;
                double light = (ch - '0') / 10.0;
                s[y * SIZE + x] = 0xFF000000 | ((int) (light * 255) << 16);
            }
        }
        return s;
    }
}
