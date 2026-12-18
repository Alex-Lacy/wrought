package wrought.roast;

import wrought.bloomery.rule.OrePiece;
import wrought.ore.OrePieces;
import net.minecraft.world.item.ItemStack;

/** Roast steps on a piece of ore: each raises its roast count by one, until it is roasted through. */
public final class Roaster {
    private Roaster() {}

    /** Whether the stack is ore that a roast would still change. */
    public static boolean active(ItemStack stack) {
        OrePiece p = OrePieces.of(stack);
        return p != null && !OrePieces.roastedThrough(p);
    }

    /** Gives the stack up to {@code steps} roast steps, stopping when it is roasted through. Returns whether it changed. */
    public static boolean roast(ItemStack stack, int steps) {
        boolean changed = false;
        for (int i = 0; i < steps && active(stack); i++) {
            OrePieces.setRoasts(stack, OrePieces.roasts(stack) + 1);
            changed = true;
        }
        return changed;
    }
}
