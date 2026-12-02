package io.github.alexlacy.wrought.forge;

import io.github.alexlacy.wrought.spike.Antarcticite;
import io.github.alexlacy.wrought.spike.Spikes;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Antarcticite as a head: a salt that melts at about 30 C, so it is cast the wrong way round. Melt the crystals over
 * any fire and pour them into a mould in the cold, where they set; anywhere warm the mould just stays full of brine.
 *
 * <p>A head or tool that is at least half antarcticite is light, quick and sharp while frozen, hits a little harder
 * and frosts what it strikes. Carried or dropped outside the cold it warms, and after ten seconds goes slushy: it
 * strikes and digs nothing until it has been back in the cold a few seconds. In the Nether it boils away for good
 * (a tool leaves its handle). In a chest or a frame nothing ticks, so nothing melts. The End counts as cold.
 */
public final class Frost {
    private Frost() {}

    public static final String KEY = "antarcticite";
    /** From this share of the metal the piece behaves as ice. */
    public static final double ICY = 0.5;
    /** Extra damage from a frozen head. */
    public static final float FROZEN_DAMAGE = 3;
    /** Warm air holds a mould of it this hot (C): above its melting point. */
    public static final double WARM_AIR = 35;

    public static boolean icy(Map<String, Double> composition) {
        return composition.getOrDefault(KEY, 0.0) >= ICY;
    }

    public static boolean icy(ItemStack stack) {
        if (!(stack.getItem() instanceof ForgedToolItem) && !(stack.getItem() instanceof PartItem)) return false;
        Metal m = stack.get(Forge.METAL.get());
        return m != null && icy(m.composition());
    }

    public static boolean slushy(ItemStack stack) {
        return stack.has(Spikes.SLUSHY.get());
    }

    public static Antarcticite.Climate climate(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server)) return Antarcticite.Climate.WARM;
        if (level.dimension() == Level.END) return Antarcticite.Climate.COLD;
        return Antarcticite.climate(server, pos);
    }

    /** One second for a carried piece. A piece that boils is used up; a tool's handle is left to its carrier. */
    static void carried(ItemStack stack, Entity owner) {
        if (!icy(stack)) return;
        if (Antarcticite.step(stack, climate(owner.level(), owner.blockPosition()))) return;
        ItemStack handle = stack.getItem() instanceof ForgedToolItem ? Forge.handle(stack.getOrDefault(Forge.HANDLE.get(), "oak")) : ItemStack.EMPTY;
        stack.setCount(0);
        boil((ServerLevel) owner.level(), owner.getX(), owner.getY(), owner.getZ());
        if (handle.isEmpty()) return;
        if (owner instanceof Player player) {
            if (!player.getInventory().add(handle)) player.drop(handle, false, net.minecraft.util.Prediction.SERVER_ONLY);
        } else owner.spawnAtLocation((ServerLevel) owner.level(), handle);
    }

    private static void boil(ServerLevel level, double x, double y, double z) {
        level.playSound(null, x, y, z, net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH, net.minecraft.sounds.SoundSource.PLAYERS, 0.6f, 1.6f);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, x, y + 0.5, z, 8, 0.2, 0.2, 0.2, 0.02);
    }

    /** Dropped pieces warm, refreeze and boil too. */
    public static void onEntityTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof ItemEntity item) || item.tickCount % 20 != 0 || !(item.level() instanceof ServerLevel level) || !icy(item.getItem())) return;
        ItemStack stack = item.getItem();
        if (Antarcticite.step(stack, climate(level, item.blockPosition()))) return;
        boil(level, item.getX(), item.getY(), item.getZ());
        if (stack.getItem() instanceof ForgedToolItem) item.setItem(Forge.handle(stack.getOrDefault(Forge.HANDLE.get(), "oak")));
        else item.discard();
    }

    /** What a mould of it does where it stands: returns the temperature to hold it at, or NaN if it has boiled away. */
    static double inMould(Level level, BlockPos pos, double celsius) {
        return switch (climate(level, pos)) {
            case COLD -> celsius;
            case WARM -> Math.max(celsius, WARM_AIR);
            case BOILING -> Double.NaN;
        };
    }

    static void boilMould(Level level, BlockPos pos) {
        if (level instanceof ServerLevel server) boil(server, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
    }

    private static ItemStack heldBy(Entity entity) {
        return entity instanceof LivingEntity living && icy(living.getMainHandItem()) && living.getMainHandItem().getItem() instanceof ForgedToolItem ? living.getMainHandItem() : ItemStack.EMPTY;
    }

    /** A frozen head hits harder and frosts what it hits; a slushy one does nothing. */
    public static void onDamage(LivingIncomingDamageEvent event) {
        var source = event.getSource();
        if (source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) return;
        ItemStack held = heldBy(source.getDirectEntity());
        if (held.isEmpty()) return;
        if (slushy(held)) {
            event.setCanceled(true);
            return;
        }
        event.setAmount(event.getAmount() + FROZEN_DAMAGE);
        LivingEntity target = event.getEntity();
        target.setTicksFrozen(Math.min(target.getTicksRequiredToFreeze() + 60, target.getTicksFrozen() + 80));
    }

    /** Slush digs nothing. */
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        ItemStack held = heldBy(event.getEntity());
        if (!held.isEmpty() && slushy(held)) event.setCanceled(true);
    }
}
