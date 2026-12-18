package wrought.smith;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** The forged pick. One item for every metal: its name follows the metal its head was forged from. */
public class ForgedPickItem extends Item {
    public ForgedPickItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable("item.wrought.pick." + Pieces.metal(stack).kind().key());
    }
}
