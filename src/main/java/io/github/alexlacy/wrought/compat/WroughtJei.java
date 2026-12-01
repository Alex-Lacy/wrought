package io.github.alexlacy.wrought.compat;

import io.github.alexlacy.wrought.Wrought;
import io.github.alexlacy.wrought.forge.Forge;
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
 * JEI (loaded only when JEI is installed): heads, tools, ingots and handles are one item each, told apart by their
 * metal or wood, so JEI lists each metal and wood the creative tab shows instead of folding them into one entry.
 */
@JeiPlugin
public final class WroughtJei implements IModPlugin {
    @Override
    public Identifier getPluginUid() {
        return Wrought.id("jei");
    }

    @Override
    public void registerItemSubtypes(ISubtypeRegistration registration) {
        for (var t : Forge.TOOLS.values()) registration.registerSubtypeInterpreter(VanillaTypes.ITEM_STACK, t.get(), MADE_OF);
        for (var h : Forge.HEADS.values()) registration.registerSubtypeInterpreter(VanillaTypes.ITEM_STACK, h.get(), MADE_OF);
        registration.registerSubtypeInterpreter(VanillaTypes.ITEM_STACK, Forge.ALLOY_INGOT.get(), MADE_OF);
        registration.registerSubtypeInterpreter(VanillaTypes.ITEM_STACK, Forge.HANDLE_ITEM.get(), MADE_OF);
    }

    /** The metal (composition and working) and handle wood. */
    private static final ISubtypeInterpreter<ItemStack> MADE_OF = new ISubtypeInterpreter<>() {
        @Override
        public Object getSubtypeData(ItemStack stack, UidContext context) {
            var metal = stack.get(Forge.METAL.get());
            String wood = stack.get(Forge.HANDLE.get());
            if (metal == null && wood == null) return null;
            return List.of(metal == null ? "" : metal.composition() + "|" + metal.work() + "|" + metal.finish(), String.valueOf(wood));
        }
    };
}
