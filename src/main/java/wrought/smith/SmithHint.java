package wrought.smith;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import wrought.smith.rule.Makeup;
import wrought.smith.rule.Piece;
import wrought.smith.rule.WorthRule;

/**
 * The anvil's hints of First iron (spec section 8): each is shown once to a player, on the action bar, at the moment
 * it is of use. What a player has seen is kept on the player, through death.
 */
public enum SmithHint {
    /** The first blow on a bloom. */
    SLAG("slag"),
    /** The bar pattern is first laid. */
    BARS("bars"),
    /** A second piece goes on a pile. */
    PILE("pile"),
    /** A bloom or bar worth under 100 uses is first held. */
    BRITTLE("brittle"),
    /** A bar or offcut is first held: what bars are for (spec 18.3). */
    STOCK("stock");

    /** A fine pick of fewer uses than this is too brittle alone. */
    public static final int BRITTLE_USES = 100;
    static final String MEMORY = "wrought_smith_hints";
    /** When the hint on bars was shown, and how long a hint is left alone on the action bar before the next. */
    static final String STOCK_AT = "wrought_stock_hint_at";
    static final int HINT_TICKS = Handling.HOLD_TICKS;

    private final String id;

    SmithHint(String id) {
        this.id = id;
    }

    public String key() {
        return "hint.wrought.smith." + id;
    }

    public Component line() {
        return Component.translatable(key());
    }

    private static CompoundTag memory(Player player) {
        return player.getPersistentData().getCompoundOrEmpty(Player.PERSISTED_NBT_TAG);
    }

    public boolean seenBy(Player player) {
        return (memory(player).getIntOr(MEMORY, 0) & 1 << ordinal()) != 0;
    }

    /** Shows the hint if this player has not seen it. Returns whether it was shown. */
    public boolean show(Player player) {
        if (player.level().isClientSide() || seenBy(player)) return false;
        CompoundTag kept = memory(player);
        kept.putInt(MEMORY, kept.getIntOr(MEMORY, 0) | 1 << ordinal());
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
        Handling.hint(player, line());
        Handling.hold(player);
        return true;
    }

    /** Forgets every anvil hint this player has seen. */
    public static void reset(Player player) {
        CompoundTag kept = memory(player);
        kept.remove(MEMORY);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
    }

    /** Whether this stack is a bloom, bar or offcut whose metal is too brittle alone. */
    public static boolean brittle(ItemStack stack) {
        Makeup m;
        if (Stocks.isStock(stack)) m = Stocks.makeup(stack);
        else if (Pieces.isWorkpiece(stack)) {
            Piece p = Pieces.view(stack);
            if (p == null || (!p.isBloom() && Stocks.pile(stack) == null)) return false;
            m = Pieces.metal(stack).makeup();
        } else return false;
        return WorthRule.uses(m) < BRITTLE_USES;
    }

    /** The brittle hint: looked for twice a second in the hand, and in tongs in the hand. */
    static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide() || player.tickCount % 10 != 0) return;
        Handling.tickHeld(player);
        held(player);
    }

    /** Shows the brittle hint if the player holds, in the main hand or in tongs there, a bloom or bar too brittle alone. */
    static void held(Player player) {
        if (BRITTLE.seenBy(player) && STOCK.seenBy(player)) return;
        ItemStack main = player.getMainHandItem();
        if (main.is(SmithContent.TONGS.get())) main = TongsItem.held(main);
        // What bars are for comes first. One hint at a time: the brittle one waits until this one has had its time.
        long now = player.level().getGameTime();
        if (Stocks.isStock(main) && STOCK.show(player)) {
            player.getPersistentData().putLong(STOCK_AT, now);
            return;
        }
        long since = now - player.getPersistentData().getLongOr(STOCK_AT, Long.MIN_VALUE / 2);
        if (since >= 0 && since < HINT_TICKS) return;
        if (brittle(main)) BRITTLE.show(player);
    }
}
