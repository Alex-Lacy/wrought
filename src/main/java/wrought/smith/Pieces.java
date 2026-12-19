package wrought.smith;

import wrought.smith.Hot;
import wrought.ore.OrePieces;
import wrought.bloomery.rule.Numbers;
import wrought.smith.rule.Blooms;
import wrought.smith.rule.Grade;
import wrought.smith.rule.Heat;
import wrought.smith.rule.HeatState;
import wrought.smith.rule.Piece;
import wrought.smith.rule.WorkingTable;
import wrought.smith.rule.Worth;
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
    }

    /** The metal the stack's piece is made of; soft iron at 0.05% carbon if it carries no record. */
    public static MetalRecord metal(ItemStack stack) {
        Workpiece w = stack.get(SmithContent.WORKPIECE.get());
        return w != null ? w.metal() : MetalRecord.PLAIN;
    }

    /** A bloom of {@code metal} units holding {@code slag} units of slag, of this metal, cold: what a smelt hands over. */
    public static ItemStack bloom(int metal, int slag, MetalRecord record) {
        return bloom(metal, slag, record, false);
    }

    /** The same, marked slaggy if it sat in its slag when it was pulled. */
    public static ItemStack bloom(int metal, int slag, MetalRecord record, boolean slaggy) {
        ItemStack s = new ItemStack(SmithContent.WORKPIECE_ITEM.get());
        Piece p = Blooms.of(metal, slag);
        s.set(SmithContent.WORKPIECE.get(), Workpiece.of(p, p.g.metal(), 0).withMetal(record).withSlaggy(slaggy));
        return s;
    }

    /** Whether this stack is a bloom that was pulled sitting in its slag. */
    public static boolean slaggy(ItemStack stack) {
        Workpiece w = stack.get(SmithContent.WORKPIECE.get());
        return w != null && w.slaggy();
    }

    /** A fresh feel-check bloom, cold. */
    public static ItemStack newBloom() {
        ItemStack s = new ItemStack(SmithContent.WORKPIECE_ITEM.get());
        write(s, Piece.bloom());
        return s;
    }

    private record TableKey(Numbers k, wrought.bloomery.rule.BurnNumbers burn, int c, java.util.List<wrought.smith.rule.MetalTrait> traits) {}

    private static final Map<TableKey, WorkingTable> TABLES = new java.util.concurrent.ConcurrentHashMap<>();

    /** What each heat state allows for this piece's metal: worked out from its carbon and traits, from the numbers now loaded. */
    public static WorkingTable table(ItemStack stack) {
        return table(metal(stack));
    }

    public static WorkingTable table(MetalRecord metal) {
        Numbers k = OrePieces.numbers();
        wrought.bloomery.rule.BurnNumbers burn = OrePieces.burn();
        TableKey key = new TableKey(k, burn, metal.c(), metal.traits());
        WorkingTable t = TABLES.get(key);
        if (t == null) {
            if (TABLES.size() > 256) TABLES.clear();
            TABLES.put(key, t = WorkingTable.of(metal.carbon(), metal.traits(), k, burn));
        }
        return t;
    }

    /** The piece's temperature at game time {@code now}; air temperature if it carries no heat. */
    public static double temp(ItemStack stack, long now) {
        Hot h = stack.get(SmithContent.HOT.get());
        return h == null ? Heat.AIR_C : h.tempAt(now);
    }

    public static HeatState state(ItemStack stack, long now) {
        return HeatState.of(temp(stack, now));
    }

    public static boolean tooHot(ItemStack stack, long now) {
        return temp(stack, now) >= Heat.TOO_HOT_C;
    }

    public static void setTemp(ItemStack stack, double tempC, long now) {
        stack.set(SmithContent.HOT.get(), new Hot(tempC, now));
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

    /** The durability of the tool made from this head: by its tool and metal, its grade and its finish ({@link Worth}). 0 if it is no head. */
    public static int durability(ItemStack head) {
        return Worth.durability(view(head), table(head));
    }
}
