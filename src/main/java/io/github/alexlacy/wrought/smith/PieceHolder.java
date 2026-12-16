package io.github.alexlacy.wrought.smith;

import net.minecraft.world.item.ItemStack;

/**
 * One of the places a piece can be besides tongs and an inventory: the forge's fire slot, the stone anvil's slot, or a
 * resting piece block. Moving a piece is always "take from one holder, put in another" in one server action.
 */
public interface PieceHolder {
    boolean hasPiece();

    /** The piece's temperature at game time {@code now}. */
    double pieceTemp(long now);

    /** The message key for why this piece cannot go here, or null if it can. */
    String refuses(ItemStack piece);

    /** Puts the piece in. The holder must be empty. */
    void put(ItemStack piece, long now);

    /** Takes the piece out, carrying its heat as of {@code now}. */
    ItemStack take(long now);

    /** The message key for "already holds a piece". */
    String fullKey();
}
