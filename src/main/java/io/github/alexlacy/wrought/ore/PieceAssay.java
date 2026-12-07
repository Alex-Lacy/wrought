package io.github.alexlacy.wrought.ore;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.wrought.chem.Assay;
import java.util.Map;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;

/**
 * A sorted piece's own assay, the item component {@code wrought:assay}: the ore type it came from, its metal, and its
 * minerals and traces summing to 1. The simulation reads a piece exactly as it reads an ore type.
 */
public record PieceAssay(ResourceKey<OreType> source, Metal metal, Map<String, Double> minerals, Map<String, Double> traces,
                         Map<String, Double> elements) implements Assayed {
    private static final Codec<Map<String, Double>> FRACTIONS = Codec.unboundedMap(Codec.STRING, Codec.DOUBLE);

    public static final Codec<PieceAssay> CODEC = RecordCodecBuilder.<PieceAssay>create(i -> i.group(
            ResourceKey.codec(OreType.REGISTRY).fieldOf("source").forGetter(PieceAssay::source),
            Metal.CODEC.fieldOf("metal").forGetter(PieceAssay::metal),
            FRACTIONS.fieldOf("minerals").forGetter(PieceAssay::minerals),
            FRACTIONS.optionalFieldOf("traces", Map.of()).forGetter(PieceAssay::traces)
    ).apply(i, PieceAssay::new)).validate(PieceAssay::validate);

    public static final StreamCodec<RegistryFriendlyByteBuf, PieceAssay> STREAM_CODEC = ByteBufCodecs.fromCodecWithRegistries(CODEC);

    public PieceAssay(ResourceKey<OreType> source, Metal metal, Map<String, Double> minerals, Map<String, Double> traces) {
        this(source, metal, minerals, traces, null);
    }

    public PieceAssay {
        minerals = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(minerals));
        traces = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(traces));
        if (elements == null) elements = Assay.problem(minerals, traces, 0) == null ? Assay.elements(minerals, traces) : Map.of();
    }

    /** A piece's assay, checked when written: throws unless the minerals and traces are known and sum to 1. */
    public static PieceAssay of(ResourceKey<OreType> source, Metal metal, Map<String, Double> minerals, Map<String, Double> traces) {
        String problem = Assay.problem(minerals, traces, 0);
        if (problem != null) throw new IllegalArgumentException("Bad sorted piece assay: " + problem);
        return new PieceAssay(source, metal, minerals, traces);
    }

    private static DataResult<PieceAssay> validate(PieceAssay piece) {
        String problem = Assay.problem(piece.minerals, piece.traces, 0);
        return problem == null ? DataResult.success(piece) : DataResult.error(() -> "Bad sorted piece assay: " + problem);
    }
}
