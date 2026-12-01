package io.github.alexlacy.wrought.spike;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.wrought.look.MetalLook;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * Spike 1: a part's look generated from what it is. The part carries a {@link Metal} component (synced to
 * clients); the client's wrought:metal model property picks the finish's shading layer, one of three grain
 * overlays and the temper film, and the wrought:metal tint source colours them (alloy, additive, temper).
 * See client/MetalModels and assets/wrought/items/metal_sample.json.
 */
public final class LookSpike {
    private LookSpike() {}

    /** A part's metal: composition (element to share), finish, additive colour and volume fraction, temper temperature, pattern seed. */
    public record Metal(Map<String, Double> composition, MetalLook.Finish finish, int additiveRgb, float additiveFraction, int temperC, long seed) {
        public static final Codec<Metal> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).fieldOf("composition").forGetter(Metal::composition),
                Codec.STRING.xmap(s -> MetalLook.Finish.valueOf(s.toUpperCase(java.util.Locale.ROOT)), f -> f.name().toLowerCase(java.util.Locale.ROOT))
                        .fieldOf("finish").forGetter(Metal::finish),
                Codec.INT.optionalFieldOf("additive_rgb", 0xF2F2F2).forGetter(Metal::additiveRgb),
                Codec.FLOAT.optionalFieldOf("additive_fraction", 0f).forGetter(Metal::additiveFraction),
                Codec.INT.optionalFieldOf("temper_c", 0).forGetter(Metal::temperC),
                Codec.LONG.optionalFieldOf("seed", 0L).forGetter(Metal::seed)).apply(i, Metal::new));
    }

    /** Named alloys for /wrought look, the same as the preview sheet's rows. */
    public static final Map<String, Map<String, Double>> ALLOYS = new LinkedHashMap<>();

    static {
        ALLOYS.put("wrought_iron", Map.of("fe", 0.997, "c", 0.001, "p", 0.002));
        ALLOYS.put("steel", Map.of("fe", 0.99, "c", 0.01));
        ALLOYS.put("copper", Map.of("cu", 1.0));
        ALLOYS.put("bronze", Map.of("cu", 0.88, "sn", 0.12));
        ALLOYS.put("gold", Map.of("au", 1.0));
        ALLOYS.put("tumbaga", Map.of("au", 0.3, "cu", 0.7));
        ALLOYS.put("thirds", Map.of("fe", 1 / 3.0, "au", 1 / 3.0, "cu", 1 / 3.0));
        ALLOYS.put("hihiirokane", Map.of("hihiirokane", 1.0));
    }

    /** What the client draws for a metal: grain level 0..1, whether a temper film shows, and the three colours. */
    public record Look(float grain, boolean tempered, int alloyRgb, int additiveRgb, int temperRgb) {}

    /** Looks are worked out once per distinct metal and kept (the tint is asked every frame). */
    private static final java.util.Map<Metal, Look> LOOKS = java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<Metal, Look> e) {
            return size() > 512;
        }
    });

    public static Look look(Metal m) {
        Look cached = LOOKS.get(m);
        if (cached != null) return cached;
        int temper = MetalLook.temperColour(m.temperC());
        boolean tempered = temper >= 0 && m.finish() != MetalLook.Finish.QUENCHED;
        Look look = new Look((float) MetalLook.patternLevel(m.additiveFraction()), tempered,
                MetalLook.alloyColour(m.composition()), m.additiveRgb(), tempered ? temper : 0xFFFFFF);
        LOOKS.put(m, look);
        return look;
    }

    /** A sample item showing this metal. */
    public static ItemStack sample(String alloyName, Metal m) {
        ItemStack s = new ItemStack(Spikes.METAL_SAMPLE.get());
        s.set(Spikes.METAL.get(), m);
        s.set(DataComponents.CUSTOM_NAME, Component.literal(alloyName.replace('_', ' ') + ", " + m.finish().name().toLowerCase(java.util.Locale.ROOT)
                + (m.additiveFraction() > 0 ? String.format(", %.1f%% additive", m.additiveFraction() * 100) : "")
                + (m.temperC() >= 200 ? ", tempered at " + m.temperC() + " C" : "")));
        return s;
    }
}
