package io.github.alexlacy.wrought.forge;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.wrought.look.MetalLook;
import io.github.alexlacy.wrought.metal.Alloy;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import io.netty.buffer.ByteBuf;

/**
 * What a piece of metal is and how it was worked: the {@code wrought:metal} component on ingots, cakes, heads and
 * tools. Composition is weight fractions keyed by lower-case element symbol, rounded to 0.01% so that everything from
 * one pour is identical and stacks. {@code work} is how far it has been cold-hammered (0 to 1), {@code inclusions}
 * the volume fraction of slag or additives trapped in it.
 */
public record Metal(Map<String, Double> composition, MetalLook.Finish finish, float work, int additiveRgb, float inclusions, int temperC, long seed) {
    public static final Codec<MetalLook.Finish> FINISH_CODEC = Codec.STRING.xmap(
            s -> MetalLook.Finish.valueOf(s.toUpperCase(Locale.ROOT)), f -> f.name().toLowerCase(Locale.ROOT));
    public static final Codec<Metal> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).fieldOf("composition").forGetter(Metal::composition),
            FINISH_CODEC.optionalFieldOf("finish", MetalLook.Finish.CAST).forGetter(Metal::finish),
            Codec.FLOAT.optionalFieldOf("work", 0f).forGetter(Metal::work),
            Codec.INT.optionalFieldOf("additive_rgb", 0xF2F2F2).forGetter(Metal::additiveRgb),
            Codec.FLOAT.optionalFieldOf("additive_fraction", 0f).forGetter(Metal::inclusions),
            Codec.INT.optionalFieldOf("temper_c", 0).forGetter(Metal::temperC),
            Codec.LONG.optionalFieldOf("seed", 0L).forGetter(Metal::seed)).apply(i, Metal::new));
    public static final StreamCodec<ByteBuf, Metal> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

    public Metal {
        composition = quantise(composition);
    }

    /** A plain cast metal of this composition. */
    public static Metal cast(Map<String, Double> composition, float inclusions) {
        return new Metal(composition, MetalLook.Finish.CAST, 0, 0xF2F2F2, inclusions, 0, 0);
    }

    public static Metal pure(String element) {
        return cast(Map.of(element, 1.0), 0);
    }

    /** Weight fractions summing to 1, rounded to 0.0001, largest first; zero entries dropped. */
    public static Map<String, Double> quantise(Map<String, Double> comp) {
        double total = 0;
        for (double v : comp.values()) total += Math.max(v, 0);
        Map<String, Double> sorted = new TreeMap<>();
        if (total <= 0) return Map.of();
        for (var e : comp.entrySet()) {
            double q = Math.round(Math.max(e.getValue(), 0) / total * 1e4) / 1e4;
            if (q > 0) sorted.merge(e.getKey().toLowerCase(Locale.ROOT), q, Double::sum);
        }
        Map<String, Double> out = new LinkedHashMap<>();
        sorted.entrySet().stream().sorted((a, b) -> Double.compare(b.getValue(), a.getValue()))
                .forEach(e -> out.put(e.getKey(), e.getValue()));
        return java.util.Collections.unmodifiableMap(out);
    }

    public Metal withWork(float w) {
        return new Metal(composition, finish, Math.max(0, Math.min(1, w)), additiveRgb, inclusions, temperC, seed);
    }

    public Metal withInclusions(float f) {
        return new Metal(composition, finish, work, additiveRgb, Math.max(0, f), temperC, seed);
    }

    public Metal withFinish(MetalLook.Finish f) {
        return new Metal(composition, f, work, additiveRgb, inclusions, temperC, seed);
    }

    /** The share of one element (0 to 1). */
    public double share(String element) {
        return composition.getOrDefault(element, 0.0);
    }

    /** The main element, by weight. */
    public String main() {
        return composition.isEmpty() ? "fe" : composition.keySet().iterator().next();
    }

    /** Simulated properties as cast (or annealed), with this piece's inclusions. */
    public Alloy.Properties properties() {
        return Alloy.properties(composition, new Alloy.Treatment(null, Double.NaN, 0.15, inclusions));
    }

    /**
     * Hardness of the working edge (HV): from as-cast towards fully cold-hammered as {@code work} goes 0 to 1.
     * Quench and temper come with iron in the next milestone.
     */
    public double edgeHv() {
        Alloy.Properties p = properties();
        return p.hvAnnealed() + work * (p.hvWorked() - p.hvAnnealed());
    }

    /** Where it starts to melt and where it is fully molten (Celsius). */
    public double[] meltingRange() {
        return Alloy.meltingRange(composition);
    }

    public int colour() {
        return MetalLook.alloyColour(composition);
    }

    static final Map<String, String> NAMES = Map.ofEntries(Map.entry("fe", "iron"), Map.entry("c", "carbon"), Map.entry("cu", "copper"),
            Map.entry("au", "gold"), Map.entry("ag", "silver"), Map.entry("as", "arsenic"), Map.entry("p", "phosphorus"), Map.entry("v", "vanadium"),
            Map.entry("sn", "tin"), Map.entry("ni", "nickel"), Map.entry("ti", "titanium"), Map.entry("s", "sulfur"), Map.entry("mn", "manganese"),
            Map.entry("si", "silicon"), Map.entry("cr", "chromium"), Map.entry("co", "cobalt"), Map.entry("hihiirokane", "hihiirokane"));

    public static String elementName(String el) {
        return NAMES.getOrDefault(el, el);
    }

    /** "70% copper, 30% gold", largest first; shares under 10% get one decimal. */
    public String describe() {
        StringBuilder sb = new StringBuilder();
        for (var e : composition.entrySet()) {
            double pct = 100 * e.getValue();
            if (sb.length() > 0) sb.append(", ");
            sb.append(pct >= 9.95 ? String.format(Locale.ROOT, "%.0f", pct) : String.format(Locale.ROOT, "%.1f", pct)).append("% ").append(elementName(e.getKey()));
        }
        return sb.toString();
    }

    /** A short name for the mix: the main metal, or "copper-gold alloy" for a real mix. */
    public String shortName() {
        var it = composition.entrySet().iterator();
        if (!it.hasNext()) return "metal";
        var first = it.next();
        if (first.getValue() >= 0.97 || !it.hasNext()) return elementName(first.getKey());
        var second = it.next();
        return elementName(first.getKey()) + "-" + elementName(second.getKey()) + " alloy";
    }
}
