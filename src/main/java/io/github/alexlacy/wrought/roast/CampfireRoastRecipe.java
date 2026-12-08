package io.github.alexlacy.wrought.roast;

import com.mojang.serialization.MapCodec;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CampfireCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SingleRecipeInput;

/**
 * A campfire recipe whose result is the same sorted piece, roasted: {@code wrought:campfire_roasting}. The result here
 * only carries a mark; {@link CampfireRoasting} roasts it where it lands, once the fire (plain or soul) is known.
 */
public class CampfireRoastRecipe extends CampfireCookingRecipe {
    @SuppressWarnings("unchecked")
    public static final MapCodec<CampfireCookingRecipe> MAP_CODEC =
            (MapCodec<CampfireCookingRecipe>) (MapCodec<?>) cookingMapCodec(CampfireRoastRecipe::new);
    @SuppressWarnings("unchecked")
    public static final StreamCodec<RegistryFriendlyByteBuf, CampfireCookingRecipe> STREAM_CODEC =
            (StreamCodec<RegistryFriendlyByteBuf, CampfireCookingRecipe>) (StreamCodec<?, ?>) cookingStreamCodec(CampfireRoastRecipe::new);
    public static final RecipeSerializer<CampfireCookingRecipe> SERIALIZER = new RecipeSerializer<>(MAP_CODEC, STREAM_CODEC);

    public CampfireRoastRecipe(CommonInfo commonInfo, AbstractCookingRecipe.CookingBookInfo bookInfo, Ingredient ingredient,
                               ItemStackTemplate result, float experience, int cookingTime) {
        super(commonInfo, bookInfo, ingredient, result, experience, cookingTime);
    }

    @Override
    public ItemStack assemble(SingleRecipeInput input) {
        ItemStack out = input.item().copyWithCount(1);
        out.set(RoastComponents.CAMPFIRE_ROAST.get(), net.minecraft.util.Unit.INSTANCE);
        return out;
    }

    @Override
    public RecipeSerializer<CampfireCookingRecipe> getSerializer() {
        return SERIALIZER;
    }
}
