package wrought.smith;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import wrought.smith.rule.AnvilRule;
import wrought.smith.rule.AnvilRule.Stock;
import wrought.smith.rule.Heat;

/**
 * Stacking cold bars and offcuts on the anvil (First iron whole, spec 6.3). Only bars and offcuts go on a pile, only
 * onto an empty anvil or a cold pile, up to 192 units and 12 pieces. An empty hand takes the top piece back while the
 * pile is cold. Each time a piece goes on or comes off, the pile says what it would be when welded.
 */
public final class Piling {
    private Piling() {}

    /** Right-click on the anvil with a bar or an offcut in the main hand. */
    static InteractionResult put(PieceBlockEntity be, ItemStack stack, Level level, BlockPos pos, Player player, InteractionHand hand) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        Stock q = Stocks.read(stack);
        ItemStack on = be.piece();
        long now = level.getGameTime();
        List<Stock> pile;
        if (on.isEmpty()) {
            pile = List.of(q);
            be.put(Stocks.pileStack(pile), now);
        } else {
            List<Stock> was = Stocks.pile(on);
            // Where a piece cannot take it, the anvil says why (spec 18.3).
            if (was == null) {
                Handling.say(player, Pieces.temp(on, now) >= Heat.TOO_HOT_C ? "pile.hot" : "pile.worked");
                return InteractionResult.CONSUME;
            }
            if (Pieces.temp(on, now) >= Heat.TOO_HOT_C) {
                Handling.say(player, "pile.hot");
                return InteractionResult.CONSUME;
            }
            if (!AnvilRule.pileTakes(was, q.units())) {
                Handling.say(player, "pile.full");
                return InteractionResult.CONSUME;
            }
            pile = new ArrayList<>(was);
            pile.add(q);
            ItemStack next = on.copy();
            Stocks.writePile(next, pile);
            be.update(next);
        }
        if (!player.getAbilities().instabuild) stack.shrink(1);
        level.playSound(null, pos, SoundEvents.LANTERN_PLACE, SoundSource.BLOCKS, 0.5f, 0.8f + 0.05f * pile.size());
        // Each piece that goes on brings the pile's line. The second also brings the hint, once; it waits for the line.
        Handling.sayLine(player, MetalText.pileLine(pile));
        if (pile.size() == 2) SmithHint.PILE.show(player);
        return InteractionResult.SUCCESS;
    }

    /** Whether an empty hand on this anvil takes a piece of stock back off it. */
    static boolean holdsStock(PieceBlockEntity be) {
        return Stocks.pile(be.piece()) != null;
    }

    /** Right-click on the anvil with an empty main hand while it holds a pile or one laid piece: the top piece comes back. */
    static InteractionResult takeTop(PieceBlockEntity be, Level level, BlockPos pos, Player player, InteractionHand hand) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        ItemStack on = be.piece();
        long now = level.getGameTime();
        if (Pieces.temp(on, now) >= Heat.TOO_HOT_C) {
            Handling.tooHot(level, pos, player);
            return InteractionResult.CONSUME;
        }
        List<Stock> pile = new ArrayList<>(Stocks.pile(on));
        Stock top = pile.remove(pile.size() - 1);
        if (pile.isEmpty()) be.take(now);
        else {
            ItemStack next = on.copy();
            Stocks.writePile(next, pile);
            be.update(next);
            Handling.sayLine(player, MetalText.pileLine(pile));
        }
        player.setItemInHand(hand, Stocks.item(top));
        level.playSound(null, pos, SoundEvents.LANTERN_PLACE, SoundSource.BLOCKS, 0.5f, 1.3f);
        return InteractionResult.SUCCESS;
    }

    /** The readout of a hot loose pile: how many of its pieces glisten, and whether one sparks or burns. */
    public static Component surfaceLine(List<Stock> pile, double tempC) {
        int glisten = 0, sparks = 0, burning = 0;
        for (Stock q : pile) {
            AnvilRule.Surface s = AnvilRule.surface(q.makeup(), tempC);
            if (s != AnvilRule.Surface.DRY) glisten++;
            if (s == AnvilRule.Surface.SPARKS) sparks++;
            if (s == AnvilRule.Surface.BURNING) burning++;
        }
        String key = glisten == 0 ? "dry" : glisten < pile.size() ? "some" : "all";
        Component line = Component.translatable("smith.wrought.pile.glisten." + key, glisten, pile.size());
        if (burning > 0) return Component.translatable("smith.wrought.pile.and", line, Component.translatable("smith.wrought.pile.burning." + (burning == 1 ? "one" : "many"), burning));
        if (sparks > 0) return Component.translatable("smith.wrought.pile.and", line, Component.translatable("smith.wrought.pile.sparks." + (sparks == 1 ? "one" : "many"), sparks));
        return line;
    }
}
