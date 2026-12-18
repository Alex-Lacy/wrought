package wrought.roast;

import wrought.Wrought;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.Unit;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Item components for roasting. Both are passing marks: no item in an inventory keeps either. */
public final class RoastComponents {
    private RoastComponents() {}

    static final DeferredRegister<DataComponentType<?>> COMPONENTS = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, Wrought.MODID);

    /**
     * Put on a campfire's result for the moment between the end of a roast step and the item appearing beside the fire,
     * where {@link CampfireRoasting} decides whether it drops off or goes back on.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Unit>> CAMPFIRE_ROAST = COMPONENTS.register("campfire_roast",
            () -> new DataComponentType.Builder<Unit>()
                    .persistent(Unit.CODEC)
                    .networkSynchronized(net.minecraft.network.codec.StreamCodec.unit(Unit.INSTANCE))
                    .build());

    /** On a piece lying on a campfire in the last seconds of its roast: it is drawn dull red. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Unit>> ROAST_ENDING = COMPONENTS.register("roast_ending",
            () -> new DataComponentType.Builder<Unit>()
                    .persistent(Unit.CODEC)
                    .networkSynchronized(net.minecraft.network.codec.StreamCodec.unit(Unit.INSTANCE))
                    .build());
}
