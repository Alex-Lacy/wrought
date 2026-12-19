package wrought.smith;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * The forged pick. One item for every metal: its name is the label of the metal its head was forged from ("Steel
 * pick"), and its mining level, speed and uses are set on each stack when it is hafted ({@link HaftRecipe#pick}).
 */
public class ForgedPickItem extends Item {
    public ForgedPickItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        return MetalText.capital(Component.translatable("item.wrought.forged_pick.of", MetalText.label(Pieces.metal(stack))));
    }
}
