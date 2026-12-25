package wrought.smith;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import wrought.smith.rule.AnvilRule;
import wrought.smith.rule.AnvilRule.Stock;
import wrought.smith.rule.Makeup;
import wrought.smith.rule.Piece;

/**
 * Bars, offcuts and piles (First iron whole, spec 6.2 and 6.3).
 * <ul>
 * <li>A <b>bar</b> is 32 units of one makeup and nothing else: the {@code wrought:makeup} component on a bar item. Bars
 * of the same makeup stack to 16.</li>
 * <li>An <b>offcut</b> is 1 to 160 units of one makeup: the {@code wrought:makeup} and {@code wrought:units}
 * components. It does not stack.</li>
 * <li>A <b>pile</b> is cold stock stacked on the anvil. It is a workpiece item that also carries the
 * {@code wrought:pile} component, the pieces in the order they went on. Its grid is the pile's shape and its metal
 * record the makeup a weld would give, so everything that draws or reads a piece reads a pile. One piece alone is a
 * billet that has not been touched yet: the first blow, pattern or tongs turns it into one. Two or more are a loose
 * pile, which takes no blow but the weld.</li>
 * </ul>
 */
public final class Stocks {
    private Stocks() {}

    public static final Codec<Stock> STOCK_CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("units").forGetter(Stock::units),
            MetalRecord.MAKEUP_CODEC.fieldOf("makeup").forGetter(Stock::makeup)
    ).apply(i, Stock::new));

    public static boolean isBar(ItemStack stack) {
        return stack.is(SmithContent.BAR.get());
    }

    public static boolean isOffcut(ItemStack stack) {
        return stack.is(SmithContent.OFFCUT.get());
    }

    /** A bar or an offcut: what goes on a pile. */
    public static boolean isStock(ItemStack stack) {
        return isBar(stack) || isOffcut(stack);
    }

    public static Makeup makeup(ItemStack stack) {
        Makeup m = stack.get(SmithContent.MAKEUP.get());
        return m != null ? m : Makeup.SOFT_IRON;
    }

    /** One piece of this stack as the rule sees it; null if it is no bar or offcut. */
    public static Stock read(ItemStack stack) {
        if (isBar(stack)) return new Stock(AnvilRule.BAR_UNITS, makeup(stack));
        if (isOffcut(stack)) return new Stock(Math.max(1, Math.min(AnvilRule.OFFCUT_MAX, stack.getOrDefault(SmithContent.UNITS.get(), AnvilRule.BAR_UNITS))), makeup(stack));
        return null;
    }

    public static ItemStack bar(Makeup m, int count) {
        ItemStack s = new ItemStack(SmithContent.BAR.get(), count);
        s.set(SmithContent.MAKEUP.get(), m);
        return s;
    }

    public static ItemStack offcut(int units, Makeup m) {
        ItemStack s = new ItemStack(SmithContent.OFFCUT.get());
        s.set(SmithContent.MAKEUP.get(), m);
        s.set(SmithContent.UNITS.get(), units);
        return s;
    }

    /** The item a piece of stock is: exactly a bar's worth is a bar, anything else an offcut. */
    public static ItemStack item(Stock q) {
        return q.units() == AnvilRule.BAR_UNITS ? bar(q.makeup(), 1) : offcut(q.units(), q.makeup());
    }

    /** The pieces of a pile, in the order they went on; null if the stack is no pile. */
    public static List<Stock> pile(ItemStack stack) {
        List<Stock> pile = stack.get(SmithContent.PILE.get());
        return pile == null || pile.isEmpty() ? null : pile;
    }

    /** A loose pile: two or more pieces, not yet welded. */
    public static boolean isLoose(ItemStack stack) {
        List<Stock> pile = pile(stack);
        return pile != null && pile.size() >= 2;
    }

    /** One piece laid alone and not yet touched: a billet to the hammer, and still a bar or an offcut to the hand. */
    public static boolean isLaid(ItemStack stack) {
        List<Stock> pile = pile(stack);
        return pile != null && pile.size() == 1;
    }

    /** The pile as one item, cold: its shape as the grid, and the makeup a weld would give as its metal. */
    public static ItemStack pileStack(List<Stock> pile) {
        ItemStack s = new ItemStack(SmithContent.WORKPIECE_ITEM.get());
        writePile(s, pile);
        return s;
    }

    /** Sets the stack's pieces, and its grid and metal to match them. Heat and everything else on the stack stay. */
    public static void writePile(ItemStack stack, List<Stock> pile) {
        Piece p = new Piece(AnvilRule.pileGrid(AnvilRule.pileUnits(pile)), 0);
        p.pieces = pile.size();
        stack.set(SmithContent.WORKPIECE.get(), Workpiece.of(p, p.g.metal(), 0).withMetal(MetalRecord.of(AnvilRule.pileMakeup(pile), MetalRecord.BAR)));
        stack.set(SmithContent.PILE.get(), List.copyOf(pile));
    }

    /**
     * A laid piece becomes the billet it is: the pile component goes, and nothing else changes. Its heats start at 0,
     * because a bar remembers none. Any other stack comes back as it is.
     */
    public static ItemStack billet(ItemStack stack) {
        if (!isLaid(stack)) return stack;
        ItemStack out = stack.copy();
        out.remove(SmithContent.PILE.get());
        return out;
    }

    /**
     * The welded billet of a loose pile: one piece of the averaged makeup in the pile's shape, its heats at 1 and no
     * scale owed. Heat stays as it is on the stack.
     */
    public static ItemStack welded(ItemStack stack) {
        List<Stock> pile = pile(stack);
        ItemStack out = stack.copy();
        out.remove(SmithContent.PILE.get());
        Piece p = AnvilRule.welded(pile);
        out.set(SmithContent.WORKPIECE.get(), Workpiece.of(p, p.g.metal(), 0).withMetal(MetalRecord.of(AnvilRule.pileMakeup(pile), MetalRecord.BAR)));
        return out;
    }

    /** The pieces of a pile as items, for an anvil that is broken under it. */
    public static List<ItemStack> items(ItemStack stack) {
        List<ItemStack> out = new ArrayList<>();
        List<Stock> pile = pile(stack);
        if (pile != null) for (Stock q : pile) out.add(item(q));
        return out;
    }
}
