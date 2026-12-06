package io.github.alexlacy.wrought.ore;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.level.Level;

/**
 * A crafting recipe that keeps the ore type: it wraps an ordinary crafting recipe ({@code "recipe": {...}}) and copies
 * the ingredients' ore type onto the result. Nine raw iron of one type make a raw block of that type, and the block
 * gives nine of its type. Mixed or missing types give a result with none, which counts as the lowland type, so loot raw
 * ore still crafts. Matching, the recipe book and its display are the wrapped recipe's.
 */
public record KeepOreRecipe(CraftingRecipe inner) implements CraftingRecipe {
    public static final MapCodec<KeepOreRecipe> MAP_CODEC = Recipe.DIRECT_CODEC.comapFlatMap(
            r -> r instanceof CraftingRecipe c ? DataResult.success(new KeepOreRecipe(c)) : DataResult.error(() -> "wrought:keep_ore wraps a crafting recipe"),
            r -> r.inner).fieldOf("recipe");
    public static final StreamCodec<RegistryFriendlyByteBuf, KeepOreRecipe> STREAM_CODEC = Recipe.STREAM_CODEC.map(
            r -> new KeepOreRecipe((CraftingRecipe) r), KeepOreRecipe::inner);
    public static final RecipeSerializer<KeepOreRecipe> SERIALIZER = new RecipeSerializer<>(MAP_CODEC, STREAM_CODEC);

    /** The ore type every ore ingredient shares, or null if they differ or any has none. */
    static ResourceKey<OreType> shared(CraftingInput input) {
        ResourceKey<OreType> shared = null;
        for (ItemStack s : input.items()) {
            if (s.isEmpty() || OreTypes.metal(s) == null) continue;
            ResourceKey<OreType> type = s.get(OreComponents.ORE_TYPE.get());
            if (type == null || (shared != null && !shared.equals(type))) return null;
            shared = type;
        }
        return shared;
    }

    @Override
    public ItemStack assemble(CraftingInput input) {
        ItemStack out = inner.assemble(input);
        ResourceKey<OreType> type = shared(input);
        if (type != null && OreTypes.metal(out) != null) out.set(OreComponents.ORE_TYPE.get(), type);
        return out;
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return inner.matches(input, level);
    }

    @Override
    public RecipeSerializer<KeepOreRecipe> getSerializer() {
        return SERIALIZER;
    }

    @Override
    public CraftingBookCategory category() {
        return inner.category();
    }

    @Override
    public RecipeBookCategory recipeBookCategory() {
        return inner.recipeBookCategory();
    }

    @Override
    public boolean isSpecial() {
        return inner.isSpecial();
    }

    @Override
    public boolean showNotification() {
        return inner.showNotification();
    }

    @Override
    public String group() {
        return inner.group();
    }

    @Override
    public PlacementInfo placementInfo() {
        return inner.placementInfo();
    }

    @Override
    public List<RecipeDisplay> display() {
        return inner.display();
    }
}
