package io.github.alexlacy.wrought.ore;

import io.github.alexlacy.wrought.Wrought;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Item components for ore. */
public final class OreComponents {
    private OreComponents() {}

    static final DeferredRegister<DataComponentType<?>> COMPONENTS = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, Wrought.MODID);

    /**
     * The ore type of a raw ore stack, set when it is mined. Only a short id, so all raw iron from one region stacks.
     * Read it through {@link OreTypes#of}, which also covers ore that has none.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ResourceKey<OreType>>> ORE_TYPE = COMPONENTS.register("ore_type",
            () -> new DataComponentType.Builder<ResourceKey<OreType>>()
                    .persistent(ResourceKey.codec(OreType.REGISTRY))
                    .networkSynchronized(ResourceKey.streamCodec(OreType.REGISTRY))
                    .build());

    /** A sorted piece's own assay. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<PieceAssay>> ASSAY = COMPONENTS.register("assay",
            () -> new DataComponentType.Builder<PieceAssay>()
                    .persistent(PieceAssay.CODEC)
                    .networkSynchronized(PieceAssay.STREAM_CODEC)
                    .build());

    /**
     * A sorted piece's porosity, the pore share of its volume, 0 to 1. Set when the piece is sorted, raised by every
     * roasting step as gases leave. Porous pieces reduce faster in the bloomery. Hidden: no tooltip shows it.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Float>> POROSITY = COMPONENTS.register("porosity",
            () -> new DataComponentType.Builder<Float>()
                    .persistent(com.mojang.serialization.Codec.floatRange(0, 1))
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.FLOAT)
                    .build());
}
