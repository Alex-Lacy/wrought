package io.github.alexlacy.wrought.smith;

import io.github.alexlacy.wrought.smelt.BloomeryContent;
import io.github.alexlacy.wrought.smelt.Hot;
import io.github.alexlacy.wrought.smelt.MetalStack;
import io.github.alexlacy.wrought.smith.rule.Grade;
import io.github.alexlacy.wrought.smith.rule.Heat;
import io.github.alexlacy.wrought.smith.rule.HeatState;
import io.github.alexlacy.wrought.smith.rule.Piece;
import io.github.alexlacy.wrought.smith.rule.WorkingTable;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.world.item.ItemStack;

/**
 * Reading and writing pieces: a piece is one item stack of size 1, a workpiece (bloom, billet or unfinished head), a
 * rough head or a finished head. Its grid and record are the {@code wrought:workpiece} component, its metal the
 * {@code wrought:metal} component and its heat the {@code wrought:hot} component.
 */
public final class Pieces {
    private Pieces() {}

    /** Grams of metal in one unit of the grid (Design's figure; never shown). */
    public static final double GRAMS_PER_UNIT = 30;

    public static boolean isWorkpiece(ItemStack stack) {
        return stack.is(SmithContent.WORKPIECE_ITEM.get());
    }

    public static boolean isHead(ItemStack stack) {
        return stack.is(SmithContent.ROUGH_PICK_HEAD.get()) || stack.is(SmithContent.PICK_HEAD.get());
    }

    /** Anything that can lie on an anvil or a block. */
    public static boolean isPiece(ItemStack stack) {
        return isWorkpiece(stack) || isHead(stack);
    }

    /** A working copy of the stack's piece. A workpiece with no grid, such as one from /give, is the feel-check bloom. Null if the stack has none. */
    public static Piece read(ItemStack stack) {
        Workpiece w = stack.get(SmithContent.WORKPIECE.get());
        if (w != null) return w.piece();
        return isWorkpiece(stack) ? Piece.bloom() : null;
    }

    /** The stack's piece for reading only. */
    public static Piece view(ItemStack stack) {
        Workpiece w = stack.get(SmithContent.WORKPIECE.get());
        if (w != null) return w.view();
        return isWorkpiece(stack) ? Piece.bloom() : null;
    }

    /** The stack's whole record, with the metal it began with and kept; null if it carries none. */
    public static Workpiece record(ItemStack stack) {
        Workpiece w = stack.get(SmithContent.WORKPIECE.get());
        if (w != null) return w;
        return isWorkpiece(stack) ? Workpiece.of(Piece.bloom(), Piece.bloom().g.metal(), 0) : null;
    }

    /**
     * Stores the piece on the stack, and keeps the metal's mass in step with the grid. The metal the piece began with
     * and kept stay as they were; a piece stored for the first time began with the metal it has now.
     */
    public static void write(ItemStack stack, Piece piece) {
        Workpiece old = stack.get(SmithContent.WORKPIECE.get());
        stack.set(SmithContent.WORKPIECE.get(), old != null ? old.with(piece) : Workpiece.of(piece, piece.g.metal(), 0));
        MetalStack metal = stack.get(BloomeryContent.METAL.get());
        Map<String, Double> composition = metal != null ? metal.composition() : bloomeryIron();
        MetalStack.Form form = metal != null ? metal.form() : MetalStack.Form.BLOOM;
        stack.set(BloomeryContent.METAL.get(), new MetalStack(form, composition, piece.g.metal() * GRAMS_PER_UNIT, 0, 0));
    }

    /** Bloomery iron by weight: Fe 99.8, C 0.05, P 0.1, S 0.02. */
    static Map<String, Double> bloomeryIron() {
        Map<String, Double> c = new LinkedHashMap<>();
        c.put("Fe", 0.998);
        c.put("P", 0.001);
        c.put("C", 0.0005);
        c.put("S", 0.0002);
        return c;
    }

    /** A fresh feel-check bloom, cold. */
    public static ItemStack newBloom() {
        ItemStack s = new ItemStack(SmithContent.WORKPIECE_ITEM.get());
        write(s, Piece.bloom());
        return s;
    }

    /** What each heat state allows for this piece's metal. Bloomery iron is the only table so far. */
    public static WorkingTable table(ItemStack stack) {
        return WorkingTable.BLOOMERY_IRON;
    }

    /** The piece's temperature at game time {@code now}; air temperature if it carries no heat. */
    public static double temp(ItemStack stack, long now) {
        Hot h = stack.get(BloomeryContent.HOT.get());
        return h == null ? Heat.AIR_C : h.tempAt(now);
    }

    public static HeatState state(ItemStack stack, long now) {
        return HeatState.of(temp(stack, now));
    }

    public static boolean tooHot(ItemStack stack, long now) {
        return temp(stack, now) >= Heat.TOO_HOT_C;
    }

    public static void setTemp(ItemStack stack, double tempC, long now) {
        stack.set(BloomeryContent.HOT.get(), new Hot(tempC, now));
    }

    /**
     * Becoming a head: a workpiece that meets its pattern turns into the rough head, with the grade worked out afresh
     * and fixed. A cracked piece is Rough at best. Any other stack comes back unchanged.
     */
    public static ItemStack finish(ItemStack stack) {
        if (!isWorkpiece(stack)) return stack;
        Piece p = read(stack);
        if (p.pattern == null) return stack;
        Grade grade = p.gradeNow();
        if (grade == null) return stack;
        p.grade = p.crack ? Grade.ROUGH : grade;
        p.cold = 0;
        p.scaleDue = false;
        ItemStack head = stack.transmuteCopy(SmithContent.ROUGH_PICK_HEAD.get());
        write(head, p);
        head.set(SmithContent.WORKPIECE.get(), head.get(SmithContent.WORKPIECE.get()).finished());
        return head;
    }

    /** The durability of a tool made from this head: by its grade, times 0.75 if it was cracked when finished. */
    public static int durability(Piece p) {
        if (p == null || p.pattern == null || p.grade == null) return io.github.alexlacy.wrought.smith.rule.Pattern.PICK_HEAD.durability(Grade.ROUGH);
        int d = p.pattern.durability(p.grade);
        return p.crack ? (int) Math.floor(d * 0.75) : d;
    }
}
