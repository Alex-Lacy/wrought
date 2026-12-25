package wrought.smith;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** A bar or an offcut, named with its metal: "Steel bar", "Phosphoric iron offcut". Laying it on the anvil is the anvil's side ({@link Piling}). */
public class StockItem extends Item {
    public StockItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable(getDescriptionId() + ".of", MetalText.capital(MetalText.label(Stocks.makeup(stack))));
    }
}
