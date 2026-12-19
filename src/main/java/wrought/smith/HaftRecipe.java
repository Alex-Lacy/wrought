package wrought.smith;

import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.level.block.Block;
import wrought.bloomery.rule.BurnNumbers;
import wrought.ore.OrePieces;
import wrought.smith.rule.MetalWorth;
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
 * forged pick that keeps the head's record. Its uses come from the head's metal, grade and finish, and its mining
 * level and speed from the metal's hardness: all are set on the pick's own stack.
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
        ItemStack pick = head.transmuteCopy(SmithContent.FORGED_PICK.get());
        pick.remove(SmithContent.HOT.get());
        // A head with no grade keeps the durability the item was registered with.
        int durability = Pieces.durability(head);
        if (durability > 0) pick.set(DataComponents.MAX_DAMAGE, durability);
        pick.set(DataComponents.DAMAGE, 0);
        pick.set(DataComponents.TOOL, tool(Pieces.metal(head)));
        return pick;
    }

    /** What a pick of this metal can mine and how fast: by its hardness, from the numbers now loaded. */
    public static Tool tool(MetalRecord metal) {
        BurnNumbers k = OrePieces.burn();
        TagKey<Block> cannot = switch (MetalWorth.miningLevel(metal.carbon(), k)) {
            case WOOD -> BlockTags.INCORRECT_FOR_WOODEN_TOOL;
            case STONE -> BlockTags.INCORRECT_FOR_STONE_TOOL;
            case IRON -> BlockTags.INCORRECT_FOR_IRON_TOOL;
            case DIAMOND -> BlockTags.INCORRECT_FOR_DIAMOND_TOOL;
        };
        float speed = MetalWorth.miningSpeedTenths(metal.carbon(), k) / 10f;
        return new Tool(List.of(Tool.Rule.deniesDrops(BuiltInRegistries.BLOCK.getOrThrow(cannot)),
                Tool.Rule.minesAndDrops(BuiltInRegistries.BLOCK.getOrThrow(BlockTags.MINEABLE_WITH_PICKAXE), speed)), 1.0f, 1, true);
    }

    @Override
    public RecipeSerializer<HaftRecipe> getSerializer() {
        return SERIALIZER;
    }
}
