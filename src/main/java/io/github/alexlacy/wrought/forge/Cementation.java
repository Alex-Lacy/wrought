package io.github.alexlacy.wrought.forge;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Salt cementation, with sand standing in for salt: the old way to part silver from gold, which melting can't do
 * (the two mix in every proportion).
 *
 * <p>Pack a cementation pot: hold the empty pot and use it with a piece of metal in the other hand, and sand and a
 * clay ball in the pack. Bake the packed pot in the fire of a forge shelf, hot but below the metal's melting point.
 * After a while (a small piece is quicker than a big one) the cement has drawn out half the silver. Use the pot
 * again, once it has cooled, to open it: out come the purer metal and the spent cement, which melts down to silver.
 * Repeat for purity: a quarter silver goes to an eighth, then a sixteenth. Overheat it and the metal melts in the
 * pot, traps its silver and the batch is wasted (the metal comes back as it went in).
 */
public final class Cementation {
    private Cementation() {}

    /** The window opens here (C) and closes at the metal's solidus. */
    public static final double BAKE_FROM = 700;
    /** Share of the silver one run moves into the cement, and seconds it takes per square root of a nugget of metal. */
    public static final double DRAWN = 0.5, SECONDS = 20;
    /** {@link Forge#CEMENT} while the pot is stalled: the metal melted inside. */
    public static final float STALLED = -1;

    public static double seconds(int nuggets) {
        return SECONDS * Math.sqrt(Math.max(1, nuggets));
    }

    /** What a piece is as a pot's charge: clean metal only (no ore, no fuel, no additive on its own, nothing with dross). */
    static MetalSources.Charge chargeable(ItemStack s) {
        if (s.isEmpty() || MetalSources.isRawOre(s) || s.getItem() instanceof ForgedToolItem || s.has(Forge.HEAT.get())) return null;
        var c = MetalSources.of(s);
        if (c.isEmpty() || c.get().nuggets() <= 0 || c.get().dross() > 0 || c.get().carbon() > 0 || Additives.only(c.get().metal())) return null;
        return c.get();
    }

    /** A pot packed with this metal. */
    public static ItemStack pack(Metal metal, int nuggets) {
        ItemStack pot = new ItemStack(Forge.PACKED_POT.get());
        pot.set(Forge.METAL.get(), Metal.cast(metal.composition(), metal.inclusions()));
        pot.set(Forge.AMOUNT.get(), nuggets);
        return pot;
    }

    public static boolean done(ItemStack pot) {
        return pot.getOrDefault(Forge.CEMENT.get(), 0f) >= seconds(pot.getOrDefault(Forge.AMOUNT.get(), 9));
    }

    public static boolean stalled(ItemStack pot) {
        return pot.getOrDefault(Forge.CEMENT.get(), 0f) == STALLED;
    }

    /** Half a second in the fire at {@code celsius}. Returns whether the pot changed. */
    static boolean bake(ItemStack pot, double celsius) {
        Metal m = pot.get(Forge.METAL.get());
        if (m == null || stalled(pot) || done(pot)) return false;
        double solidus = m.meltingRange()[0];
        if (!Double.isNaN(solidus) && celsius >= solidus) {
            pot.set(Forge.CEMENT.get(), STALLED);
            return true;
        }
        if (celsius < BAKE_FROM) return false;
        pot.set(Forge.CEMENT.get(), pot.getOrDefault(Forge.CEMENT.get(), 0f) + 0.5f);
        return true;
    }

    /** What a finished run leaves: the metal with {@link #DRAWN} of its silver gone, and the nuggets of silver in the cement. */
    public record Parted(Metal metal, int nuggets, int silver) {}

    public static Parted part(Metal m, int nuggets) {
        double silver = m.share("ag") * DRAWN;
        Map<String, Double> rest = new LinkedHashMap<>(m.composition());
        rest.merge("ag", -silver, Double::sum);
        int out = (int) Math.floor(silver * nuggets + 1e-6);
        return new Parted(Metal.cast(rest, m.inclusions()), nuggets - out, out);
    }

    /** Opens a pot: its contents, and the empty pot. */
    public static List<ItemStack> open(ItemStack pot, long now) {
        Metal m = pot.get(Forge.METAL.get());
        int nuggets = pot.getOrDefault(Forge.AMOUNT.get(), 9);
        List<ItemStack> out = new java.util.ArrayList<>();
        out.add(new ItemStack(Forge.CEMENTATION_POT.get()));
        if (m == null) return out;
        if (!done(pot)) { // unbaked, or stalled: the metal as it went in, and the cement is wasted
            out.add(piece(m, nuggets, now));
            return out;
        }
        Parted p = part(m, nuggets);
        if (p.nuggets() > 0) out.add(piece(p.metal(), p.nuggets(), now));
        if (p.silver() > 0) {
            ItemStack spent = new ItemStack(Forge.SPENT_CEMENT.get());
            spent.set(Forge.METAL.get(), Metal.pure("ag"));
            spent.set(Forge.AMOUNT.get(), p.silver());
            out.add(spent);
        }
        return out;
    }

    private static ItemStack piece(Metal m, int nuggets, long now) {
        return Forge.cake(m, nuggets, 0, now);
    }

    /** Using an empty pot packs it; using a packed one, cold, opens it. */
    public static void onUse(PlayerInteractEvent.RightClickItem event) {
        ItemStack held = event.getItemStack();
        Player player = event.getEntity();
        boolean empty = held.is(Forge.CEMENTATION_POT.get()), packed = held.is(Forge.PACKED_POT.get());
        if (!empty && !packed) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (packed) {
            Heat heat = held.get(Forge.HEAT.get());
            if (heat != null && heat.at(now) >= Heat.COLD) {
                Forge.say(player, Component.literal("The pot is too hot to open"), true);
                return;
            }
            String result = stalled(held) ? "The metal melted in the pot and kept its silver" : done(held) ? null : "The cement hasn't done its work yet";
            List<ItemStack> out = open(held, now);
            player.setItemInHand(event.getHand(), out.getFirst());
            for (ItemStack s : out.subList(1, out.size())) if (!player.getInventory().add(s)) player.drop(s, false, net.minecraft.util.Prediction.SERVER_ONLY);
            level.playSound(null, player.blockPosition(), SoundEvents.DECORATED_POT_INSERT, SoundSource.PLAYERS, 0.8f, 0.8f);
            if (result != null) Forge.say(player, Component.literal(result), true);
            return;
        }
        ItemStack other = player.getItemInHand(event.getHand() == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        MetalSources.Charge charge = chargeable(other);
        if (charge == null) {
            Forge.say(player, Component.literal("Hold a cold, clean piece of metal in the other hand to pack it"), true);
            return;
        }
        var pack = player.getInventory();
        int sand = pack.findSlotMatchingItem(new ItemStack(Items.SAND)), clay = pack.findSlotMatchingItem(new ItemStack(Items.CLAY_BALL));
        if (sand < 0) sand = pack.findSlotMatchingItem(new ItemStack(Items.RED_SAND));
        if (clay < 0) clay = pack.findSlotMatchingItem(new ItemStack(Items.BRICK));
        if (sand < 0 || clay < 0) {
            Forge.say(player, Component.literal("The cement needs sand and a clay ball or brick"), true);
            return;
        }
        if (!player.isCreative()) {
            pack.getItem(sand).shrink(1);
            pack.getItem(clay).shrink(1);
        }
        ItemStack pot = pack(charge.metal(), charge.nuggets());
        other.shrink(1);
        held.shrink(1);
        if (held.isEmpty()) player.setItemInHand(event.getHand(), pot);
        else if (!pack.add(pot)) player.drop(pot, false, net.minecraft.util.Prediction.SERVER_ONLY);
        level.playSound(null, player.blockPosition(), SoundEvents.SAND_PLACE, SoundSource.PLAYERS, 0.8f, 1.2f);
    }

    /** The tooltip of a packed pot. */
    public static String describe(ItemStack pot) {
        Metal m = pot.get(Forge.METAL.get());
        if (m == null) return "";
        int nuggets = pot.getOrDefault(Forge.AMOUNT.get(), 9);
        String state = stalled(pot) ? "The metal melted inside: wasted" : done(pot) ? "Done: open it when it is cold"
                : String.format(Locale.ROOT, "Bake it in a forge's fire, between %.0f C and its melting point, for about %.0f s", BAKE_FROM, seconds(nuggets));
        return String.format(Locale.ROOT, "Holds %s ingot%s: %s. %s", CrucibleBlockEntity.ingots(nuggets), nuggets == 9 ? "" : "s", m.describe(), state);
    }

    // ----- the touchstone -----

    /**
     * The streak a piece leaves on a touchstone, for gold and silver: its colour says roughly how much of each, and
     * nothing is used up. It gives bands, not numbers.
     */
    public static String streak(Metal m) {
        double gold = m.share("au"), silver = m.share("ag"), copper = m.share("cu");
        if (gold + silver < 0.3) return "A dull grey smear: neither gold nor silver to speak of";
        String streak;
        if (gold >= 0.95) streak = "A deep, rich yellow streak: fine gold";
        else if (gold >= 0.85) streak = "A full yellow streak, a shade pale: gold with a little in it, about a tenth";
        else if (gold >= 0.7) streak = "A pale yellow streak: gold with a good deal in it, about a quarter";
        else if (gold >= 0.45) streak = "A greenish-white streak with a yellow cast: about half gold (electrum)";
        else if (silver >= 0.9) streak = "A bright white streak: fine silver";
        else if (silver >= 0.6) streak = "A white streak, a little dull: mostly silver";
        else streak = "A pale, uncertain streak: a poor mix";
        if (gold >= 0.45 && silver < gold) streak += silver >= 0.04 ? ". The paleness is silver" : "";
        if (copper >= 0.04) streak += ". A reddish tinge: copper";
        return streak;
    }

    public static void onTouchstone(PlayerInteractEvent.RightClickItem event) {
        if (!event.getItemStack().is(Forge.TOUCHSTONE.get())) return;
        Player player = event.getEntity();
        ItemStack other = player.getItemInHand(event.getHand() == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        Metal m = other.get(Forge.METAL.get());
        if (m == null) m = MetalSources.of(other).filter(c -> c.nuggets() > 0 && !Additives.only(c.metal())).map(MetalSources.Charge::metal).orElse(null);
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (m == null) {
            Forge.say(player, Component.literal("Hold a piece of metal in the other hand to streak it"), true);
            return;
        }
        level.playSound(null, player.blockPosition(), SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 0.3f, 1.8f);
        Forge.say(player, Component.literal(streak(m)), false);
    }
}
