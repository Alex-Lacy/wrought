package wrought.smith;

import wrought.smith.rule.Piece;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/**
 * A piece in the hand: a workpiece (named Bloom, Billet or Unfinished pick head by its state), a rough head or a
 * finished head. Right-click on the top of a sturdy block sets it down as a resting piece; anvils and forges take it
 * themselves ({@link Handling#useHolder}).
 */
public class PieceItem extends Item {
    public PieceItem(Properties properties) {
        super(properties);
    }

    /** The workpiece's stage: 0 a bloom, 1 a billet, 2 an unfinished head (a billet with a pattern on). */
    public static int stage(ItemStack stack) {
        Piece p = Pieces.view(stack);
        if (p == null || p.isBloom()) return 0;
        return p.pattern == null ? 1 : 2;
    }

    @Override
    public Component getName(ItemStack stack) {
        if (!Pieces.isWorkpiece(stack)) return super.getName(stack);
        // A loose pile is named by its pieces; one piece laid alone is the billet it is.
        java.util.List<wrought.smith.rule.AnvilRule.Stock> pile = Stocks.pile(stack);
        if (pile != null && pile.size() >= 2) return Component.translatable("item.wrought.workpiece.pile", pile.size());
        // A bloom and a billet are named with their metal's label: "Bloom of steel".
        Component label = MetalText.label(Pieces.metal(stack));
        return switch (stage(stack)) {
            case 0 -> Component.translatable("item.wrought.workpiece.bloom", label);
            case 1 -> Component.translatable("item.wrought.workpiece.billet", label);
            default -> Component.translatable(Pieces.view(stack).pattern == wrought.smith.rule.Pattern.BARS ? "item.wrought.workpiece.bar_stock" : "item.wrought.workpiece.unfinished_pick_head", label);
        };
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Player player = ctx.getPlayer();
        if (player == null || ctx.getHand() != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        Level level = ctx.getLevel();
        if (!Handling.canRest(level, ctx.getClickedPos(), ctx.getClickedFace())) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        ItemStack stack = ctx.getItemInHand();
        if (!Handling.rest(level, ctx.getClickedPos(), ctx.getClickedFace(), player, stack.copyWithCount(1))) return InteractionResult.PASS;
        player.setItemInHand(ctx.getHand(), ItemStack.EMPTY);
        return InteractionResult.SUCCESS;
    }
}
