package io.github.alexlacy.wrought.ore;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.wrought.Wrought;
import io.github.alexlacy.wrought.chem.Assay;
import java.util.Map;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;

/**
 * An ore type, stored the way an assay reports it: its metal, the minerals it holds and trace elements, all as mass
 * fractions of the raw lump that sum to 1. Datapack registry {@code wrought:ore_type}, synced to clients; files live in
 * {@code data/<ns>/wrought/ore_type/}. The simulation reads {@link #elements()} (or the minerals, for steps such as
 * roasting that act on a mineral) and needs no code per ore.
 *
 * @param elements element mass fractions, worked out from the minerals' formulas plus the traces, largest first
 */
public record OreType(Metal metal, Form form, Map<String, Double> minerals, Map<String, Double> traces, Map<String, Double> elements) implements Assayed {
    /** How the ore comes: a lump, or a sand. Only picks the sorting bench's waste item. */
    public enum Form implements net.minecraft.util.StringRepresentable {
        LUMP, SAND;

        public static final Codec<Form> CODEC = net.minecraft.util.StringRepresentable.fromEnum(Form::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final ResourceKey<Registry<OreType>> REGISTRY = ResourceKey.createRegistryKey(Wrought.id("ore_type"));

    private static final Codec<Map<String, Double>> FRACTIONS = Codec.unboundedMap(Codec.STRING, Codec.DOUBLE);

    public static final Codec<OreType> CODEC = RecordCodecBuilder.<OreType>create(i -> i.group(
            Metal.CODEC.fieldOf("metal").forGetter(OreType::metal),
            Form.CODEC.optionalFieldOf("form", Form.LUMP).forGetter(OreType::form),
            FRACTIONS.fieldOf("minerals").forGetter(OreType::minerals),
            FRACTIONS.optionalFieldOf("traces", Map.of()).forGetter(OreType::traces)
    ).apply(i, OreType::new)).validate(OreType::validate);

    public OreType(Metal metal, Form form, Map<String, Double> minerals, Map<String, Double> traces) {
        this(metal, form, minerals, traces, null);
    }

    public OreType {
        minerals = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(minerals));
        traces = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(traces));
        if (elements == null) elements = Assay.problem(minerals, traces, 0) == null ? Assay.elements(minerals, traces) : Map.of();
    }

    private static DataResult<OreType> validate(OreType ore) {
        String problem = Assay.problem(ore.minerals, ore.traces, 0);
        return problem == null ? DataResult.success(ore) : DataResult.error(() -> "Bad Wrought ore type: " + problem);
    }

    public static String translationKey(ResourceKey<OreType> key) {
        return "ore_type." + key.identifier().getNamespace() + "." + key.identifier().getPath();
    }
}
