package io.github.alexlacy.wrought.forge;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/** Rubbing tallow or honeycomb wax into a forged tool's handle: the tool comes back as it was, damage and all, with a fresh finish. */
public class FinishRecipe extends CustomRecipe {
    public static final MapCodec<FinishRecipe> MAP_CODEC = MapCodec.unit(FinishRecipe::new);
    public static final StreamCodec<RegistryFriendlyByteBuf, FinishRecipe> STREAM_CODEC = StreamCodec.of((buf, recipe) -> {}, buf -> new FinishRecipe());
    public static final RecipeSerializer<FinishRecipe> SERIALIZER = new RecipeSerializer<>(MAP_CODEC, STREAM_CODEC);

    private static ItemStack tool(CraftingInput input) {
        if (input.ingredientCount() != 2) return ItemStack.EMPTY;
        ItemStack tool = ItemStack.EMPTY;
        boolean finish = false;
        for (int i = 0; i < input.size(); i++) {
            ItemStack s = input.getItem(i);
            if (s.isEmpty()) continue;
            if (s.getItem() instanceof ForgedToolItem && s.has(Forge.HANDLE.get())) tool = s;
            else if (Handles.finishes(s)) finish = true;
        }
        return finish ? tool : ItemStack.EMPTY;
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return !tool(input).isEmpty();
    }

    @Override
    public ItemStack assemble(CraftingInput input) {
        ItemStack tool = tool(input);
        return tool.isEmpty() ? ItemStack.EMPTY : Handles.finished(tool);
    }

    @Override
    public RecipeSerializer<FinishRecipe> getSerializer() {
        return SERIALIZER;
    }
}
