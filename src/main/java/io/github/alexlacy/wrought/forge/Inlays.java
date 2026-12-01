package io.github.alexlacy.wrought.forge;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Inlays: gems and the like set into a head, each with one marked effect that defines the tool. A head has a fixed
 * number of slots by its size (2 for a 3 or 6 ingot head, 3 for 9); they are kept on the head ({@code wrought:inlays})
 * and go with it onto the tool. Effects apply while the tool is in the main hand.
 *
 * <p>How an inlay is set into a head in play is not decided yet: {@link #fit} is the whole rule, waiting for its
 * workstation. The creative tab has inlaid examples.
 */
public final class Inlays {
    private Inlays() {}

    public enum Inlay {
        /** Swift sneak: sneaking is nearly as fast as walking. */
        ECHO_SHARD("echo shard", "swift sneak"),
        /** A slight damage bonus (+1). */
        NETHER_QUARTZ("nether quartz", "+1 damage"),
        /** No mining slowdown underwater. */
        PRISMARINE_CRYSTALS("prismarine crystals", "digs underwater as fast as on land"),
        /** One mining level higher, and a flat 250 uses that doesn't depend on the metal. */
        DIAMOND("diamond", "mines a level higher, +250 uses");

        public final String label, effect;

        Inlay(String label, String effect) {
            this.label = label;
            this.effect = effect;
        }

        public Item item() {
            return switch (this) {
                case ECHO_SHARD -> Items.ECHO_SHARD;
                case NETHER_QUARTZ -> Items.QUARTZ;
                case PRISMARINE_CRYSTALS -> Items.PRISMARINE_CRYSTALS;
                case DIAMOND -> Items.DIAMOND;
            };
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** The inlay an item makes, or null if it isn't one. */
    public static Inlay from(ItemStack s) {
        for (Inlay i : Inlay.values()) if (s.is(i.item())) return i;
        return null;
    }

    /** Slots on a head of this type. */
    public static int slots(ToolType type) {
        return type.ingots >= 18 ? 4 : type.ingots >= 9 ? 3 : 2;
    }

    /** The inlays set in a head or tool. */
    public static List<Inlay> of(ItemStack piece) {
        List<Inlay> out = new ArrayList<>();
        for (String id : piece.getOrDefault(Forge.INLAYS.get(), List.<String>of()))
            for (Inlay i : Inlay.values()) if (i.id().equals(id)) out.add(i);
        return out;
    }

    public static int count(ItemStack piece, Inlay inlay) {
        return (int) of(piece).stream().filter(i -> i == inlay).count();
    }

    /** Sets an inlay into a head, if it has a free slot. */
    public static boolean fit(ItemStack head, Inlay inlay) {
        if (!(head.getItem() instanceof PartItem part) || part.type() == null) return false;
        List<String> now = new ArrayList<>(head.getOrDefault(Forge.INLAYS.get(), List.<String>of()));
        if (now.size() >= slots(part.type())) return false;
        now.add(inlay.id());
        head.set(Forge.INLAYS.get(), List.copyOf(now));
        return true;
    }
}
