package wrought.ore;

import wrought.Wrought;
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

    /**
     * How many roast steps a piece of ore has had; absent for raw ore. With the ore type it is all a piece carries: what
     * it holds is looked up in {@link OrePieces}.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> ROASTS = COMPONENTS.register("roasts",
            () -> new DataComponentType.Builder<Integer>()
                    .persistent(com.mojang.serialization.Codec.intRange(1, 64))
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT)
                    .build());
}
