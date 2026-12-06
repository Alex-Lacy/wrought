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
 * A fixed metal composition, such as trade iron: element mass fractions of the metal itself, summing to 1, plus the slag
 * it carries as a separate share of the whole piece (0 to 1). Datapack registry {@code wrought:metal_grade}, synced to clients; files live in
 * {@code data/<ns>/wrought/metal_grade/}. Vanilla ingots, nuggets and blocks map to a grade through the item data map
 * {@code wrought:metal_grade} (see {@link OreData#ITEM_GRADE}).
 */
public record MetalGrade(Metal metal, Map<String, Double> composition, double slag) {
    public static final ResourceKey<Registry<MetalGrade>> REGISTRY = ResourceKey.createRegistryKey(Wrought.id("metal_grade"));

    public static final Codec<MetalGrade> CODEC = RecordCodecBuilder.<MetalGrade>create(i -> i.group(
            Metal.CODEC.fieldOf("metal").forGetter(MetalGrade::metal),
            Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).fieldOf("composition").forGetter(MetalGrade::composition),
            Codec.doubleRange(0, 1).optionalFieldOf("slag", 0.0).forGetter(MetalGrade::slag)
    ).apply(i, MetalGrade::new)).validate(MetalGrade::validate);

    public MetalGrade {
        composition = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(composition));
    }

    private static DataResult<MetalGrade> validate(MetalGrade grade) {
        String problem = Assay.problem(Map.of(), grade.composition, 0);
        return problem == null ? DataResult.success(grade) : DataResult.error(() -> "Bad Wrought metal grade: " + problem);
    }

    public static String translationKey(ResourceKey<MetalGrade> key) {
        return "metal_grade." + key.identifier().getNamespace() + "." + key.identifier().getPath();
    }
}
