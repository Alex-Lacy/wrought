package wrought.ore;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.Objects;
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
 * A crafting recipe that keeps the ore: it wraps an ordinary crafting recipe ({@code "recipe": {...}}) and copies the
 * ingredients' ore type and roast count onto the result. Nine raw iron of one type and one roast count make a raw
 * block that carries both, and the block gives nine of the same back. A grid of mixed types or mixed roast counts
 * crafts nothing: a block with no type reads as the default ore, so mixing would turn any ore into that one. Ore
 * with no type at all counts as one type of its own, so loot raw ore still crafts. The recipe book and its display
 * are the wrapped recipe's.
 */
public record KeepOreRecipe(CraftingRecipe inner) implements CraftingRecipe {
    public static final MapCodec<KeepOreRecipe> MAP_CODEC = Recipe.DIRECT_CODEC.comapFlatMap(
            r -> r instanceof CraftingRecipe c ? DataResult.success(new KeepOreRecipe(c)) : DataResult.error(() -> "wrought:keep_ore wraps a crafting recipe"),
            r -> r.inner).fieldOf("recipe");
    public static final StreamCodec<RegistryFriendlyByteBuf, KeepOreRecipe> STREAM_CODEC = Recipe.STREAM_CODEC.map(
            r -> new KeepOreRecipe((CraftingRecipe) r), KeepOreRecipe::inner);
    public static final RecipeSerializer<KeepOreRecipe> SERIALIZER = new RecipeSerializer<>(MAP_CODEC, STREAM_CODEC);

    /** The first ore ingredient, or empty if there is none. */
    private static ItemStack firstOre(CraftingInput input) {
        for (ItemStack s : input.items()) if (!s.isEmpty() && OreTypes.metal(s) != null) return s;
        return ItemStack.EMPTY;
    }

    /** Whether every ore ingredient has the same ore type (none at all counts as one type) and the same roast count. */
    static boolean uniform(CraftingInput input) {
        ItemStack first = firstOre(input);
        for (ItemStack s : input.items()) {
            if (s.isEmpty() || OreTypes.metal(s) == null) continue;
            if (!Objects.equals(first.get(OreComponents.ORE_TYPE.get()), s.get(OreComponents.ORE_TYPE.get()))) return false;
            if (!Objects.equals(first.get(OreComponents.ROASTS.get()), s.get(OreComponents.ROASTS.get()))) return false;
        }
        return true;
    }

    @Override
    public ItemStack assemble(CraftingInput input) {
        ItemStack out = inner.assemble(input);
        ItemStack first = firstOre(input);
        if (first.isEmpty() || OreTypes.metal(out) == null || !uniform(input)) return out;
        ResourceKey<OreType> type = first.get(OreComponents.ORE_TYPE.get());
        Integer roasts = first.get(OreComponents.ROASTS.get());
        if (type != null) out.set(OreComponents.ORE_TYPE.get(), type);
        if (roasts != null) out.set(OreComponents.ROASTS.get(), roasts);
        return out;
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return inner.matches(input, level) && uniform(input);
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
