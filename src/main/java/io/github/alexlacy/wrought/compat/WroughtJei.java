package io.github.alexlacy.wrought.compat;

import io.github.alexlacy.wrought.Wrought;
import io.github.alexlacy.wrought.spike.Spikes;
import io.github.alexlacy.wrought.tool.ForgedTools;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.registration.ISubtypeRegistration;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * JEI (loaded only when JEI is installed): forged tools and heads are one item each, told apart by what they're made
 * of, so JEI lists every metal and handle the creative tab shows instead of folding them into one entry.
 */
@JeiPlugin
public final class WroughtJei implements IModPlugin {
    @Override
    public Identifier getPluginUid() {
        return Wrought.id("jei");
    }

    @Override
    public void registerItemSubtypes(ISubtypeRegistration registration) {
        for (ForgedTools.Type t : ForgedTools.Type.values()) {
            registration.registerSubtypeInterpreter(VanillaTypes.ITEM_STACK, t.tool(), MADE_OF);
            registration.registerSubtypeInterpreter(VanillaTypes.ITEM_STACK, t.head(), MADE_OF);
        }
    }

    /** The metal and handle wood, as the subtype (any difference in either is a different entry). */
    private static final ISubtypeInterpreter<ItemStack> MADE_OF = new ISubtypeInterpreter<>() {
        public Object getSubtypeData(ItemStack stack, UidContext context) {
            var metal = stack.get(Spikes.METAL.get());
            return metal == null ? null : List.of(metal, String.valueOf(stack.get(ForgedTools.HANDLE.get())), String.valueOf(stack.get(net.minecraft.core.component.DataComponents.ITEM_NAME)));
        }

        public String getLegacyStringSubtypeInfo(ItemStack stack, UidContext context) {
            Object o = getSubtypeData(stack, context);
            return o == null ? "" : o.toString();
        }
    };
}
