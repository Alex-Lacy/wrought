package io.github.alexlacy.wrought.roast;

import com.mojang.serialization.Codec;
import io.github.alexlacy.wrought.Wrought;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.util.Unit;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Item components for roasting. Neither is ever shown. */
public final class RoastComponents {
    private RoastComponents() {}

    static final DeferredRegister<DataComponentType<?>> COMPONENTS = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, Wrought.MODID);

    /**
     * How much of a sorted piece the roast front has swept, 0 to 1 (none means 0). Physical state, so one long roast
     * equals many short ones. Hidden: no tooltip shows it.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Float>> ROAST_FRONT = COMPONENTS.register("roast_front",
            () -> new DataComponentType.Builder<Float>()
                    .persistent(Codec.floatRange(0, 1))
                    .networkSynchronized(ByteBufCodecs.FLOAT)
                    .build());

    /**
     * Put on a campfire's result for the moment between the cook and the item landing beside the fire, where the fire
     * is known: a soul campfire roasts hotter. See {@link CampfireRoasting}.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Unit>> CAMPFIRE_ROAST = COMPONENTS.register("campfire_roast",
            () -> new DataComponentType.Builder<Unit>()
                    .persistent(Unit.CODEC)
                    .networkSynchronized(net.minecraft.network.codec.StreamCodec.unit(Unit.INSTANCE))
                    .build());
}
