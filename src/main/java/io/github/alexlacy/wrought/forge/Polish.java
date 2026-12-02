package io.github.alexlacy.wrought.forge;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Polish, for looks only: a part or forged tool comes off the mould and the anvil dull, and holding it to a grindstone
 * (sneak-use, held for about a second and a half) grinds it bright. A tap is still the spark test. Heat past
 * {@link #SCORCHES} takes the polish off again; a hot piece can't be polished. Polish on a head goes with it into the
 * tool. The flag is {@link Forge#POLISHED}; the client reads it to dull what isn't polished.
 */
public final class Polish {
    private Polish() {}

    /** Ticks a piece must be held to the wheel, the most a held use may skip between repeats (vanilla repeats every 4), and the hottest a piece may be ground (C). */
    public static final int HOLD_TICKS = 30, GAP = 8;
    public static final double TOO_HOT = 100, SCORCHES = 200;

    /** What one use on the grindstone did. */
    public enum Step { TAP, GRINDING, POLISHED, TOO_HOT, DONE }

    /** Who is holding what to which wheel: the piece, the wheel, when they started and when the last repeat came. */
    private record Grinding(ItemStack piece, BlockPos wheel, long start, long last, boolean done) {}

    private static final Map<UUID, Grinding> GRINDING = new ConcurrentHashMap<>();

    public static boolean polished(ItemStack piece) {
        return piece.getOrDefault(Forge.POLISHED.get(), false);
    }

    /** Heat past {@link #SCORCHES} dulls a polished piece again. */
    public static void heated(ItemStack piece, double celsius) {
        if (celsius >= SCORCHES) piece.remove(Forge.POLISHED.get());
    }

    /**
     * One use (or one repeat of a held use) of {@code piece} on the grindstone at {@code wheel}, at game tick {@code now}.
     * The first use is a tap, and the caller runs the spark test; repeats that follow closely keep grinding, with sound
     * and sparks, until {@link #HOLD_TICKS} have passed and the piece is polished.
     */
    public static Step grind(Player player, ItemStack piece, BlockPos wheel, long now) {
        Grinding was = GRINDING.get(player.getUUID());
        boolean held = was != null && was.piece() == piece && was.wheel().equals(wheel) && now - was.last() <= GAP && now >= was.last();
        if (!held) {
            GRINDING.put(player.getUUID(), new Grinding(piece, wheel.immutable(), now, now, false));
            return Step.TAP;
        }
        if (was.done()) {
            GRINDING.put(player.getUUID(), new Grinding(piece, was.wheel(), was.start(), now, true));
            return Step.DONE;
        }
        Heat h = piece.get(Forge.HEAT.get());
        if (h != null && h.at(now) > TOO_HOT) {
            GRINDING.put(player.getUUID(), new Grinding(piece, was.wheel(), was.start(), now, true));
            Forge.say(player, Component.literal("Let it cool first"), true);
            return Step.TOO_HOT;
        }
        boolean finished = now - was.start() >= HOLD_TICKS;
        GRINDING.put(player.getUUID(), new Grinding(piece, was.wheel(), was.start(), now, finished));
        if (player.level() instanceof ServerLevel level) {
            if ((now - was.start()) % 8 < 4) level.playSound(null, wheel, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.5f, 0.9f + 0.2f * level.getRandom().nextFloat());
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, wheel.getX() + 0.5, wheel.getY() + 0.9, wheel.getZ() + 0.5, 4, 0.12, 0.05, 0.12, 0.12);
        }
        if (!finished) return Step.GRINDING;
        boolean already = polished(piece);
        piece.set(Forge.POLISHED.get(), true);
        if (player.level() instanceof ServerLevel level)
            level.playSound(null, wheel, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.4f, 1.6f);
        if (!already) Forge.say(player, Component.literal("Polished"), true);
        return Step.POLISHED;
    }

    public static void onLogout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        GRINDING.remove(event.getEntity().getUUID());
    }
}
