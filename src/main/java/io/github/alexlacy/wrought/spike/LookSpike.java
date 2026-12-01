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
import net.minecraft.world.item.component.CustomModelData;

/**
 * Spike 1: a part's look generated from what it is. The server derives the look from the part's
 * {@link Metal} component and writes it into vanilla's custom_model_data component (colours and two numbers),
 * which vanilla item models can read without any client code: the finish picks the shading layer, the grain
 * level picks one of three grain overlays, and three tints colour the layers (alloy, additive, temper film).
 * See assets/wrought/items/metal_sample.json.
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

    /** The custom_model_data that shows this metal: floats [grain level, finish], flags [tempered], colours [alloy, additive, temper]. */
    public static CustomModelData modelData(Metal m) {
        int temper = MetalLook.temperColour(m.temperC());
        boolean tempered = temper >= 0 && m.finish() != MetalLook.Finish.QUENCHED;
        return new CustomModelData(
                List.of((float) MetalLook.patternLevel(m.additiveFraction()), (float) m.finish().ordinal()),
                List.of(tempered), List.of(),
                List.of(MetalLook.alloyColour(m.composition()), m.additiveRgb(), tempered ? temper : 0xFFFFFF));
    }

    /** A sample item showing this metal. */
    public static ItemStack sample(String alloyName, Metal m) {
        ItemStack s = new ItemStack(Spikes.METAL_SAMPLE.get());
        s.set(Spikes.METAL.get(), m);
        s.set(DataComponents.CUSTOM_MODEL_DATA, modelData(m));
        s.set(DataComponents.CUSTOM_NAME, Component.literal(alloyName.replace('_', ' ') + ", " + m.finish().name().toLowerCase(java.util.Locale.ROOT)
                + (m.additiveFraction() > 0 ? String.format(", %.1f%% additive", m.additiveFraction() * 100) : "")
                + (m.temperC() >= 200 ? ", tempered at " + m.temperC() + " C" : "")));
        return s;
    }
}
