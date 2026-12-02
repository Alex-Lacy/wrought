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
public record Metal(Map<String, Double> composition, MetalLook.Finish finish, float work, int additiveRgb, float inclusions, int temperC, long seed,
                    String quench, float section, String flaw) {
    /** Flaws a quench can leave. A warped piece is trued by forging it hot again; a cracked one can only be remelted. */
    public static final String WARPED = "warped", CRACKED = "cracked";
    /** Default section thickness (inches) where the part type isn't known. */
    public static final float SECTION = 0.15f;

    public static final Codec<MetalLook.Finish> FINISH_CODEC = Codec.STRING.xmap(
            s -> MetalLook.Finish.valueOf(s.toUpperCase(Locale.ROOT)), f -> f.name().toLowerCase(Locale.ROOT));
    public static final Codec<Metal> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).fieldOf("composition").forGetter(Metal::composition),
            FINISH_CODEC.optionalFieldOf("finish", MetalLook.Finish.CAST).forGetter(Metal::finish),
            Codec.FLOAT.optionalFieldOf("work", 0f).forGetter(Metal::work),
            Codec.INT.optionalFieldOf("additive_rgb", 0xF2F2F2).forGetter(Metal::additiveRgb),
            Codec.FLOAT.optionalFieldOf("additive_fraction", 0f).forGetter(Metal::inclusions),
            Codec.INT.optionalFieldOf("temper_c", 0).forGetter(Metal::temperC),
            Codec.LONG.optionalFieldOf("seed", 0L).forGetter(Metal::seed),
            Codec.STRING.optionalFieldOf("quench", "").forGetter(Metal::quench),
            Codec.FLOAT.optionalFieldOf("section", SECTION).forGetter(Metal::section),
            Codec.STRING.optionalFieldOf("flaw", "").forGetter(Metal::flaw)).apply(i, Metal::new));
    public static final StreamCodec<ByteBuf, Metal> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

    public Metal {
        composition = quantise(composition);
    }

    /** A plain cast metal of this composition. */
    public static Metal cast(Map<String, Double> composition, float inclusions) {
        return new Metal(composition, MetalLook.Finish.CAST, 0, 0xF2F2F2, inclusions, 0, 0, "", SECTION, "");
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
        return new Metal(composition, finish, Math.max(0, Math.min(1, w)), additiveRgb, inclusions, temperC, seed, quench, section, flaw);
    }

    public Metal withInclusions(float f) {
        return new Metal(composition, finish, work, additiveRgb, Math.max(0, f), temperC, seed, quench, section, flaw);
    }

    public Metal withFinish(MetalLook.Finish f) {
        return new Metal(composition, f, work, additiveRgb, inclusions, temperC, seed, quench, section, flaw);
    }

    public Metal withComposition(Map<String, Double> c) {
        return new Metal(c, finish, work, additiveRgb, inclusions, temperC, seed, quench, section, flaw);
    }

    /** Quenched in this medium (a key of the model's quench severities), as a part this thick; clears any temper. */
    public Metal quenched(String medium, float sectionIn) {
        return new Metal(composition, MetalLook.Finish.QUENCHED, work, additiveRgb, inclusions, 0, seed, medium, sectionIn, flaw);
    }

    /** Heated past its critical temperature: the quench and its temper are gone. */
    public Metal unquenched() {
        return new Metal(composition, finish == MetalLook.Finish.QUENCHED ? MetalLook.Finish.FORGED : finish, work, additiveRgb, inclusions, 0, seed, "", section, flaw);
    }

    public Metal withTemper(int celsius) {
        return new Metal(composition, finish, work, additiveRgb, inclusions, celsius, seed, quench, section, flaw);
    }

    public Metal withFlaw(String f) {
        return new Metal(composition, finish, work, additiveRgb, inclusions, temperC, seed, quench, section, f);
    }

    public boolean isQuenched() {
        return !quench.isEmpty();
    }

    /** Carbon, as a weight percent of the piece. */
    public double carbonPct() {
        return 100 * share("c");
    }

    /** The share of one element (0 to 1). */
    public double share(String element) {
        return composition.getOrDefault(element, 0.0);
    }

    /** The main element, by weight. */
    public String main() {
        for (String k : composition.keySet()) if (!Additives.isKey(k)) return k;
        return "fe";
    }

    /** Simulated properties with this piece's quench, temper and inclusions. */
    public Alloy.Properties properties() {
        double trapped = inclusions + Additives.inclusions(composition);
        Alloy.Properties real = Alloy.properties(Fantasy.forModel(composition), new Alloy.Treatment(quench.isEmpty() ? null : quench,
                quench.isEmpty() || temperC < 100 ? Double.NaN : temperC, section, trapped));
        return Fantasy.properties(this, real, trapped);
    }

    /** Toughness index with this piece's flaws: a crack runs when it is struck, so a cracked piece is as good as broken. */
    public double toughness() {
        return properties().toughness() * (flaw.equals(CRACKED) ? 0.2 : 1);
    }

    /**
     * Hardness of the working edge (HV): from as-cast towards fully cold-hammered as {@code work} goes 0 to 1. A
     * quench and temper are already in both ends (see {@link #properties()}).
     */
    public double edgeHv() {
        Alloy.Properties p = properties();
        return p.hvAnnealed() + work * (p.hvWorked() - p.hvAnnealed());
    }

    /** Where it starts to melt and where it is fully molten (Celsius). */
    public double[] meltingRange() {
        return meltingRange(composition);
    }

    public static double[] meltingRange(Map<String, Double> composition) {
        return Fantasy.meltingRange(composition, Alloy.meltingRange(Fantasy.forModel(composition)));
    }

    public int colour() {
        return MetalLook.alloyColour(composition);
    }

    static final Map<String, String> NAMES = Map.ofEntries(Map.entry("fe", "iron"), Map.entry("c", "carbon"), Map.entry("cu", "copper"),
            Map.entry("au", "gold"), Map.entry("ag", "silver"), Map.entry("as", "arsenic"), Map.entry("p", "phosphorus"), Map.entry("v", "vanadium"),
            Map.entry("sn", "tin"), Map.entry("ni", "nickel"), Map.entry("ti", "titanium"), Map.entry("s", "sulfur"), Map.entry("mn", "manganese"),
            Map.entry("si", "silicon"), Map.entry("cr", "chromium"), Map.entry("co", "cobalt"), Map.entry("hihiirokane", "hihiirokane"), Map.entry("mithril", "mithril"), Map.entry("netherite", "netherite"), Map.entry("antarcticite", "antarcticite"));

    public static String elementName(String el) {
        Additives.Additive additive = Additives.byKey(el);
        return additive != null ? additive.label : NAMES.getOrDefault(el, el);
    }

    /** "70% copper, 30% gold", largest first; shares under 10% get one decimal. */
    public String describe() {
        StringBuilder sb = new StringBuilder();
        for (var e : composition.entrySet()) {
            double pct = 100 * e.getValue();
            if (sb.length() > 0) sb.append(", ");
            sb.append(pct >= 9.95 ? String.format(Locale.ROOT, "%.0f", pct) : pct >= 1.995 ? String.format(Locale.ROOT, "%.1f", pct) : String.format(Locale.ROOT, "%.2f", pct)).append("% ").append(elementName(e.getKey()));
        }
        return sb.toString();
    }

    /** A short name for the mix: the main metal, or "copper-gold alloy" for a real mix. */
    public String shortName() {
        var it = composition.entrySet().stream().filter(e -> !Additives.isKey(e.getKey())).iterator(); // named for its metals, not what is dissolved in it
        if (!it.hasNext()) return "metal";
        var first = it.next();
        if (first.getKey().equals("fe") && first.getValue() >= 0.9 && share("c") >= 0.0005) return share("c") > 0.021 ? "cast iron" : "steel";
        if (first.getValue() >= 0.97 || !it.hasNext()) return elementName(first.getKey());
        var second = it.next();
        return elementName(first.getKey()) + "-" + elementName(second.getKey()) + " alloy";
    }
}
