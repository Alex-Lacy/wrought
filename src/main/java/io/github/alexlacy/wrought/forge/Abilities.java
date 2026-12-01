package io.github.alexlacy.wrought.forge;

import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * What a weapon does by its shape alone, with vanilla's controls (design doc, "innate weapon abilities"): a blade
 * sweeps, a spear lunges, an axe cleaves. How well comes from the metal:
 * <ul>
 *   <li>sweep: the share of the blow the sweep carries grows with the edge's hardness;</li>
 *   <li>lunge: a jab carries its wielder forward, further the lighter the head;</li>
 *   <li>cleave: a heavier head keeps a shield down longer and bites through more of the armour.</li>
 * </ul>
 * All numbers are placeholders until the balance pass.
 */
public final class Abilities {
    private Abilities() {}

    /** Vanilla's Lunge I, the push of a spear head as heavy as three ingots of copper. */
    private static final double LUNGE = 0.458;

    /** Share of the attack a sweep deals to those around the target: 0.2 for soft copper up to 0.75 (Sweeping Edge III) at HV 600. */
    public static double sweep(double edgeHv) {
        return clamp(0.2 + 0.55 * edgeHv / 600, 0.2, 0.75);
    }

    /** A head's weight against three ingots of copper. */
    public static double weight(double density, ToolType type) {
        return density / 8.9 * Math.sqrt(type.ingots / 3.0);
    }

    /** How far a jab throws its wielder, as a multiple of Lunge I: lighter heads go further. */
    public static double lunge(double density, ToolType type) {
        return clamp(1 / weight(density, type), 0.4, 1.8);
    }

    /** Seconds an axe keeps a shield down (vanilla's axes: 5). */
    public static float shieldBreak(double density, ToolType type) {
        return (float) clamp(5 * weight(density, type), 3, 10);
    }

    /** Share of the target's armour an axe ignores. */
    public static double cleave(double density, ToolType type) {
        return clamp(0.15 * weight(density, type), 0.05, 0.4);
    }

    /** The cleave: an axe blow loses less to armour. */
    public static void onDamage(LivingIncomingDamageEvent event) {
        if (!(event.getSource().getDirectEntity() instanceof LivingEntity attacker)) return;
        ItemStack held = attacker.getMainHandItem();
        Metal m = held.get(Forge.METAL.get());
        if (m == null || !(held.getItem() instanceof ForgedToolItem tool) || !tool.type().axe()) return;
        float keep = (float) (1 - cleave(m.properties().density(), tool.type()));
        event.addReductionModifier(DamageContainer.Reduction.ARMOR, (container, reduction) -> reduction * keep);
    }

    /**
     * The lunge, after a spear's jab (called from the mixin on {@code LivingEntity.postPiercingAttack}). Vanilla's
     * Lunge rules: not while riding, gliding or in water; it tires a player, and a hungry one can't.
     */
    public static void lunge(LivingEntity user) {
        if (user.level().isClientSide()) return;
        ItemStack held = user.getMainHandItem();
        Metal m = held.get(Forge.METAL.get());
        if (m == null || !(held.getItem() instanceof ForgedToolItem tool) || tool.type() != ToolType.SPEAR) return;
        if (user.isPassenger() || user.isFallFlying() || user.isInWater()) return;
        double power = lunge(m.properties().density(), tool.type());
        if (user instanceof Player p && !p.isCreative()) {
            if (p.getFoodData().getFoodLevel() < 7) return;
            p.causeFoodExhaustion((float) (4 * power));
        }
        Vec3 look = user.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z);
        if (flat.lengthSqr() < 1e-6) return;
        user.addDeltaMovement(flat.normalize().scale(LUNGE * power * flat.length()));
        if (user instanceof ServerPlayer sp) {
            sp.connection.send(new ClientboundSetEntityMotionPacket(user));
            user.syncVelocity = false;
        } else {
            user.syncVelocity = true;
        }
        user.applyPostImpulseGraceTime(10);
        user.level().playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.LUNGE_1, user.getSoundSource(), 1f, 1f);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
