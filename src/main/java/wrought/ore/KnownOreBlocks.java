package wrought.ore;

import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import wrought.smith.Handling;

/**
 * A raw ore block that carries an ore type or a roast count cannot be placed. The block in the world is the vanilla
 * one and remembers nothing, so placing and mining it would give back a block with no type, which reads as the default
 * ore: any ore could be turned into that one. Blocks with no type place as they always did.
 */
public final class KnownOreBlocks {
    private KnownOreBlocks() {}

    /** Whether this stack is a raw ore block that knows what ore it is. */
    public static boolean known(ItemStack stack) {
        return stack.getItem() instanceof BlockItem && OreTypes.metal(stack) != null
                && (stack.has(OreComponents.ORE_TYPE.get()) || stack.has(OreComponents.ROASTS.get()));
    }

    static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (!known(event.getItemStack())) return;
        Handling.say(event.getEntity(), "ore.block_known");
        event.setCanceled(true);
        event.setCancellationResult(event.getLevel().isClientSide() ? InteractionResult.SUCCESS : InteractionResult.CONSUME);
    }
}
