package io.github.alexlacy.wrought.smelt;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

/**
 * What came out of a bloomery, the item component {@code wrought:metal}: its form, its composition by element (weight
 * fractions summing to 1), its mass in grams, the slag trapped in a bloom (% of the bloom) and a slag's FeO share (%).
 */
public record MetalStack(Form form, Map<String, Double> composition, double grams, double slagPct, double feoPct) {
    public enum Form implements StringRepresentable {
        BLOOM, CAST_IRON, CAKE, SLAG, MATTE;

        public static final Codec<Form> CODEC = StringRepresentable.fromEnum(Form::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private static final Codec<Map<String, Double>> FRACTIONS = Codec.unboundedMap(Codec.STRING, Codec.DOUBLE);

    public static final Codec<MetalStack> CODEC = RecordCodecBuilder.create(i -> i.group(
            Form.CODEC.fieldOf("form").forGetter(MetalStack::form),
            FRACTIONS.fieldOf("composition").forGetter(MetalStack::composition),
            Codec.DOUBLE.fieldOf("grams").forGetter(MetalStack::grams),
            Codec.DOUBLE.optionalFieldOf("slag_pct", 0.0).forGetter(MetalStack::slagPct),
            Codec.DOUBLE.optionalFieldOf("feo_pct", 0.0).forGetter(MetalStack::feoPct)
    ).apply(i, MetalStack::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, MetalStack> STREAM_CODEC = ByteBufCodecs.fromCodecWithRegistries(CODEC);

    public MetalStack {
        composition = Collections.unmodifiableMap(new LinkedHashMap<>(composition));
    }

    /** From element grams: the composition sorted largest first. */
    public static MetalStack of(Form form, Map<String, Double> grams, double slagPct, double feoPct) {
        double total = 0;
        for (double v : grams.values()) total += Math.max(0, v);
        Map<String, Double> comp = new LinkedHashMap<>();
        final double t = total;
        if (t > 0) grams.entrySet().stream().filter(e -> e.getValue() > 0)
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .forEach(e -> comp.put(e.getKey(), e.getValue() / t));
        return new MetalStack(form, comp, total, slagPct, feoPct);
    }

    /** Element grams. */
    public Map<String, Double> elementGrams() {
        Map<String, Double> g = new LinkedHashMap<>();
        composition.forEach((k, v) -> g.put(k, v * grams));
        return g;
    }
}
