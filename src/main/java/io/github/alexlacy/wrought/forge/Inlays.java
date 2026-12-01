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
 * <p>An inlay is set at the vanilla anvil's menu (finished tool on the left, inlay on the right) and chipped out,
 * and lost, at the vanilla grindstone's menu.
 */
public final class Inlays {
    private Inlays() {}

    public enum Inlay {
        /** Swift sneak: sneaking is nearly as fast as walking. */
        ECHO_SHARD("echo shard", "swift sneak"),
        /** A slight damage bonus (+1). */
        NETHER_QUARTZ("nether quartz", "+1 damage"),
        /** No mining slowdown underwater, and impaling: 2.5 more damage to creatures of the sea. */
        PRISMARINE_CRYSTALS("prismarine crystals", "digs underwater as fast as on land; impaling"),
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

    /** The type of a head or finished tool, or null for anything else. */
    public static ToolType typeOf(ItemStack piece) {
        if (piece.getItem() instanceof ForgedToolItem tool) return tool.type();
        return piece.getItem() instanceof PartItem part ? part.type() : null;
    }

    /** Sets an inlay into a head or a finished tool's head, if it has a free slot. */
    public static boolean fit(ItemStack piece, Inlay inlay) {
        ToolType type = typeOf(piece);
        if (type == null) return false;
        List<String> now = new ArrayList<>(piece.getOrDefault(Forge.INLAYS.get(), List.<String>of()));
        if (now.size() >= slots(type) || now.contains(inlay.id())) return false; // one of each: most are one-off abilities
        now.add(inlay.id());
        piece.set(Forge.INLAYS.get(), List.copyOf(now));
        refresh(piece);
        return true;
    }

    /** Works a finished tool's stats out again after its inlays change. */
    private static void refresh(ItemStack piece) {
        Metal m = piece.get(Forge.METAL.get());
        if (piece.getItem() instanceof ForgedToolItem tool && m != null) {
            Heat heat = piece.get(Forge.HEAT.get());
            Forge.finishTool(piece, tool.type(), m, piece.getOrDefault(Forge.HANDLE.get(), "oak"), null);
            if (heat != null) piece.set(Forge.HEAT.get(), heat);
        }
    }

    /**
     * The anvil's menu sets an inlay: the finished tool on the left, the inlay on the right. It takes one of the inlay,
     * fills the next free slot in the head, costs one level (the least the anvil allows) and doesn't add to the tool's
     * prior-work penalty.
     */
    public static void onAnvilUpdate(net.neoforged.neoforge.event.AnvilUpdateEvent event) {
        ItemStack left = event.getLeft();
        Inlay inlay = from(event.getRight());
        if (inlay == null || !(left.getItem() instanceof ForgedToolItem)) return;
        ItemStack out = left.copy();
        if (!fit(out, inlay)) {
            event.setCanceled(true); // no free slot: nothing comes out
            return;
        }
        event.setOutput(out);
        event.setXpCost(1);
        event.setMaterialCost(1);
    }

    /** Damage an impaling tool adds against creatures of the sea, as one level of the enchantment. */
    public static final float IMPALING = 2.5f;

    /** Prismarine crystals: impaling, on a direct hit with the tool in the main hand. */
    public static void onDamage(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) {
        if (!(event.getSource().getDirectEntity() instanceof net.minecraft.world.entity.LivingEntity attacker)) return;
        if (!event.getEntity().getType().builtInRegistryHolder().is(net.minecraft.tags.EntityTypeTags.SENSITIVE_TO_IMPALING)) return;
        if (count(attacker.getMainHandItem(), Inlay.PRISMARINE_CRYSTALS) > 0) event.setAmount(event.getAmount() + IMPALING);
    }

    /** The grindstone's menu chips the inlays out of a tool or head; they are lost. */
    public static void onGrindstone(net.neoforged.neoforge.event.GrindstoneEvent.OnPlaceItem event) {
        ItemStack top = event.getTopItem(), bottom = event.getBottomItem();
        if (!top.isEmpty() && !bottom.isEmpty()) return;
        ItemStack piece = top.isEmpty() ? bottom : top;
        if (typeOf(piece) == null || of(piece).isEmpty()) return;
        ItemStack out = piece.copy();
        out.remove(Forge.INLAYS.get());
        refresh(out);
        event.setOutput(out);
        event.setXp(0);
    }
}
