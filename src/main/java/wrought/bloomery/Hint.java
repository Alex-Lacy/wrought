package wrought.bloomery;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

/**
 * The eleven hints of the burn (spec section 8). A hint stays on the action bar until the player has done what it says or
 * its moment has passed; ten of them then never show that player again, and {@link #SHORT} shows each time it applies.
 * What a player has finished is kept on the player, through death.
 */
public enum Hint {
    /** The player lights a furnace. Until the flame is blue. */
    LIGHT("light", false),
    /** The flame first turns blue. Until two charcoal have been fed after the first ore. */
    BLUE("blue", false),
    /** The slag line first reaches the half mark. Until a tap. */
    SLAG("slag", false),
    /** The bloom stops growing under the notch, every time. By the rule an ore is always taken then. Until the ore, or the pull. */
    SHORT("short", true),
    /** The bloom first stops growing at the notch or over. Until white tips, or the pull. */
    FULL("full", true),
    /** White tips first show over a bloom that can take carbon. For 5 seconds. */
    TIPS("tips", false),
    /** The bloom first stalls. Until a charcoal fed after it showed, or the pull: never the shimmer coming back. */
    STALL("stall", true),
    /** The first steady sparks. Until the pull, or a roaring flame. */
    STEADY("steady", true),
    /** The first bursting sparks. Until the pull, or the drips. */
    BURST("burst", true),
    /** The first drips. Until the pull, or the drips stopping. */
    DRIPS("drips", true),
    /**
     * A player's first pull: where the bloom is and how to set it down. Until the bloom leaves the tongs. This one
     * belongs to the player and not to a burn: the furnace that was pulled keeps it up.
     */
    TONGS("tongs", false);

    /** How long {@link #TIPS} stays (ticks). */
    public static final int TIPS_TICKS = 100;
    /** Where a player's finished hints are kept, under the data that outlives death. */
    static final String MEMORY = "wrought_hints";

    private final String id;
    /** Whether pulling the bloom is one of the ways this hint is done. */
    public final boolean endsOnPull;

    Hint(String id, boolean endsOnPull) {
        this.id = id;
        this.endsOnPull = endsOnPull;
    }

    public String key() {
        return "hint.wrought." + id;
    }

    public Component line() {
        return Component.translatable(key());
    }

    /** {@link #SHORT} is never finished: it shows each time it applies. */
    public boolean everyTime() {
        return this == SHORT;
    }

    int bit() {
        return 1 << ordinal();
    }

    private static CompoundTag memory(Player player) {
        return player.getPersistentData().getCompoundOrEmpty(Player.PERSISTED_NBT_TAG);
    }

    public boolean finishedBy(Player player) {
        return !everyTime() && (memory(player).getIntOr(MEMORY, 0) & bit()) != 0;
    }

    /** This player has done what the hint says, or its moment has passed: it never shows them again. */
    public void finish(Player player) {
        if (everyTime()) return;
        CompoundTag kept = memory(player);
        kept.putInt(MEMORY, kept.getIntOr(MEMORY, 0) | bit());
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
    }

    /** Forgets every hint this player has finished. */
    public static void reset(Player player) {
        CompoundTag kept = memory(player);
        kept.remove(MEMORY);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
    }
}
