package io.github.alexlacy.wrought.smith;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * Hafting, the feel check's stand-in for the handle system: a pick head and 2 sticks, in any arrangement, give a
 * wrought-iron pick that keeps the head's record and gets its durability from the head's grade and finish.
 */
public class HaftRecipe extends CustomRecipe {
    public static final HaftRecipe INSTANCE = new HaftRecipe();
    public static final MapCodec<HaftRecipe> MAP_CODEC = MapCodec.unit(INSTANCE);
    public static final StreamCodec<RegistryFriendlyByteBuf, HaftRecipe> STREAM_CODEC = StreamCodec.unit(INSTANCE);
    public static final RecipeSerializer<HaftRecipe> SERIALIZER = new RecipeSerializer<>(MAP_CODEC, STREAM_CODEC);

    /** The head in the grid, if the grid holds exactly one head and two sticks; otherwise empty. */
    private static ItemStack head(CraftingInput input) {
        ItemStack head = ItemStack.EMPTY;
        int sticks = 0;
        for (int i = 0; i < input.size(); i++) {
            ItemStack s = input.getItem(i);
            if (s.isEmpty()) continue;
            if (s.is(SmithContent.PICK_HEAD.get()) && head.isEmpty()) head = s;
            else if (s.is(Items.STICK)) sticks++;
            else return ItemStack.EMPTY;
        }
        return sticks == 2 ? head : ItemStack.EMPTY;
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return !head(input).isEmpty();
    }

    @Override
    public ItemStack assemble(CraftingInput input) {
        ItemStack head = head(input);
        if (head.isEmpty()) return ItemStack.EMPTY;
        return pick(head);
    }

    /** The pick a head makes. */
    public static ItemStack pick(ItemStack head) {
        ItemStack pick = head.transmuteCopy(SmithContent.WROUGHT_IRON_PICK.get());
        pick.remove(io.github.alexlacy.wrought.smelt.BloomeryContent.HOT.get());
        // A head the tables do not know keeps the durability the item was registered with.
        int durability = Pieces.durability(head);
        if (durability > 0) pick.set(DataComponents.MAX_DAMAGE, durability);
        pick.set(DataComponents.DAMAGE, 0);
        return pick;
    }

    @Override
    public RecipeSerializer<HaftRecipe> getSerializer() {
        return SERIALIZER;
    }
}
