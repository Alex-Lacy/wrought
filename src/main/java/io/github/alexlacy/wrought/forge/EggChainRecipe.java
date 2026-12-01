package io.github.alexlacy.wrought.forge;

import com.mojang.serialization.MapCodec;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * The secret end of the compressed egg chain: nine of one tier of dense egg, filling the grid, make one of the next,
 * and nine of the last make a dragon egg (9^5 = 59,049 eggs in all). The first step, nine eggs to a dense egg, is an
 * ordinary recipe that recipe viewers show; this one is a special recipe, so the rest has to be found.
 */
public class EggChainRecipe extends CustomRecipe {
    public static final MapCodec<EggChainRecipe> MAP_CODEC = MapCodec.unit(EggChainRecipe::new);
    public static final StreamCodec<RegistryFriendlyByteBuf, EggChainRecipe> STREAM_CODEC = StreamCodec.of((buf, recipe) -> {}, buf -> new EggChainRecipe());
    public static final RecipeSerializer<EggChainRecipe> SERIALIZER = new RecipeSerializer<>(MAP_CODEC, STREAM_CODEC);

    /** What nine of this make, or null if it isn't part of the chain. */
    static Item next(ItemStack s) {
        for (int i = 0; i < Forge.DENSE_EGGS.size(); i++) {
            if (s.is(Forge.DENSE_EGGS.get(i).get())) return i + 1 < Forge.DENSE_EGGS.size() ? Forge.DENSE_EGGS.get(i + 1).get() : Items.DRAGON_EGG;
        }
        return null;
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        if (input.size() != 9 || input.ingredientCount() != 9) return false;
        ItemStack first = input.getItem(0);
        if (next(first) == null) return false;
        for (int i = 1; i < 9; i++) if (!input.getItem(i).is(first.getItem())) return false;
        return true;
    }

    @Override
    public ItemStack assemble(CraftingInput input) {
        Item next = next(input.getItem(0));
        return next == null ? ItemStack.EMPTY : new ItemStack(next);
    }

    @Override
    public RecipeSerializer<EggChainRecipe> getSerializer() {
        return SERIALIZER;
    }
}
