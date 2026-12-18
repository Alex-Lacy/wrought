package wrought.roast;

import com.mojang.serialization.MapCodec;
import wrought.bloomery.rule.OrePiece;
import wrought.ore.OrePieces;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CampfireCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;

/**
 * One roast step on a campfire: {@code wrought:campfire_roasting}. Its cooking time is the step's length. It takes any
 * piece of ore that is not roasted through, and its result is the same piece with one more roast, carrying a mark so
 * {@link CampfireRoasting} can set it back on the fire if it needs another step.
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
    public boolean matches(SingleRecipeInput input, Level level) {
        if (!super.matches(input, level)) return false;
        OrePiece piece = OrePieces.of(input.item());
        return piece != null && !OrePieces.roastedThrough(piece);
    }

    @Override
    public ItemStack assemble(SingleRecipeInput input) {
        ItemStack out = input.item().copyWithCount(1);
        out.remove(RoastComponents.ROAST_ENDING.get());
        OrePieces.setRoasts(out, OrePieces.roasts(out) + 1);
        out.set(RoastComponents.CAMPFIRE_ROAST.get(), net.minecraft.util.Unit.INSTANCE);
        return out;
    }

    @Override
    public RecipeSerializer<CampfireCookingRecipe> getSerializer() {
        return SERIALIZER;
    }
}
