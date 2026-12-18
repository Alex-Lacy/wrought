package wrought.ore;

import net.minecraft.util.TriState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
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

    /**
     * Denies only the placing. The clicked block is still used as it always is, so a chest, a door or the furnace
     * answers a hand that holds such a block. Each hand gets its own click, so the off hand is covered as well. The
     * line is said only when the click would have placed the block: the player sneaks, or the clicked block has
     * nothing to open.
     */
    static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (!known(event.getItemStack())) return;
        event.setUseItem(TriState.FALSE);
        Player player = event.getEntity();
        BlockState clicked = event.getLevel().getBlockState(event.getPos());
        boolean opens = clicked.hasBlockEntity() || clicked.getMenuProvider(event.getLevel(), event.getPos()) != null;
        if (player.isSecondaryUseActive() || !opens) Handling.say(player, "ore.block_known");
    }
}
