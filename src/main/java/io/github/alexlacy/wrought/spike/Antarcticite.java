package io.github.alexlacy.wrought.spike;

import io.github.alexlacy.wrought.Wrought;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Spike 3: antarcticite (real: calcium chloride hexahydrate, melts at about 30 C) stays solid only in the cold.
 * Once a second, wherever the piece is (in an inventory or lying on the ground), it warms up outside cold
 * biomes and cools down in them. Warm long enough and it goes slushy (the dripping sprite, and the blade is
 * useless) until it has been back in the cold a few seconds. In the Nether it boils away for good.
 *
 * <p>"Cold" is a biome tag, wrought:antarcticite_stays_frozen (snowy and icy biomes by default, so packs and
 * Dominion presets can change it), or anywhere above y 160 (mountain air).
 */
public final class Antarcticite {
    private Antarcticite() {}

    public static final TagKey<Biome> COLD = TagKey.create(Registries.BIOME, Wrought.id("antarcticite_stays_frozen"));
    /** Seconds outside the cold before it goes slushy, and how much faster it refreezes than it melts. */
    public static final int MELT_SECONDS = 10, REFREEZE_RATE = 3;
    public static final int COLD_ABOVE_Y = 160;

    public enum Climate { COLD, WARM, BOILING }

    public static void register(IEventBus gameBus) {
        gameBus.addListener(Antarcticite::onEntityTick);
        gameBus.addListener(Antarcticite::onHit);
    }

    public static Climate climate(ServerLevel level, BlockPos pos) {
        if (level.dimension() == Level.NETHER) return Climate.BOILING;
        if (pos.getY() > COLD_ABOVE_Y || level.getBiome(pos).is(COLD)) return Climate.COLD;
        return Climate.WARM;
    }

    /**
     * One second of weather for a piece. Returns false if the piece boiled away (the caller removes it).
     * Components change only when the state does, so a piece sitting still sends no item updates.
     */
    public static boolean step(ItemStack stack, Climate climate) {
        if (climate == Climate.BOILING) return false;
        int warmth = stack.getOrDefault(Spikes.WARMTH.get(), 0);
        int next = climate == Climate.WARM ? Math.min(MELT_SECONDS, warmth + 1) : Math.max(0, warmth - REFREEZE_RATE);
        if (next != warmth) {
            if (next == 0) stack.remove(Spikes.WARMTH.get());
            else stack.set(Spikes.WARMTH.get(), next);
        }
        boolean slushy = stack.has(Spikes.SLUSHY.get());
        if (!slushy && next >= MELT_SECONDS) stack.set(Spikes.SLUSHY.get(), true);
        else if (slushy && next == 0) stack.remove(Spikes.SLUSHY.get());
        return true;
    }

    public static boolean slushy(ItemStack stack) {
        return stack.has(Spikes.SLUSHY.get());
    }

    static void boilOff(ServerLevel level, double x, double y, double z) {
        level.playSound(null, x, y, z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.6f, 1.6f);
        level.sendParticles(ParticleTypes.CLOUD, x, y + 0.5, z, 8, 0.2, 0.2, 0.2, 0.02);
    }

    /** Dropped pieces melt (and boil) too. */
    private static void onEntityTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof ItemEntity item) || !(item.level() instanceof ServerLevel level) || item.tickCount % 20 != 0) return;
        ItemStack stack = item.getItem();
        if (!(stack.getItem() instanceof AntarcticiteItem)) return;
        if (!step(stack, climate(level, item.blockPosition()))) {
            boilOff(level, item.getX(), item.getY(), item.getZ());
            item.discard();
        }
    }

    /** A frozen blade hits harder and frosts what it hits; a slushy one does nothing. */
    private static void onHit(LivingIncomingDamageEvent event) {
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker) || event.getSource().getDirectEntity() != attacker) return;
        ItemStack held = attacker.getMainHandItem();
        if (!(held.getItem() instanceof AntarcticiteItem)) return;
        // Blocks that wield tools through a fake player (a Create deployer and the like) don't tick its inventory, so
        // the blade's state would freeze in place: there it works only while the deployer itself stands in the cold.
        boolean fake = attacker instanceof net.neoforged.neoforge.common.util.FakePlayer;
        if (slushy(held) || (fake && attacker.level() instanceof ServerLevel sl && climate(sl, attacker.blockPosition()) != Climate.COLD)) {
            event.setCanceled(true);
            return;
        }
        event.setAmount(event.getAmount() + 5f);
        LivingEntity target = event.getEntity();
        target.setTicksFrozen(Math.min(target.getTicksRequiredToFreeze() + 60, target.getTicksFrozen() + 80));
    }
}
