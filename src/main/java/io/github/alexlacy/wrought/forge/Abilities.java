package io.github.alexlacy.wrought.forge;

import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * What a weapon does by its shape alone, with vanilla's controls (design doc, "innate weapon abilities"): a blade
 * sweeps, a spear lunges, an axe cleaves. How well comes from the metal:
 * <ul>
 *   <li>sweep: the share of the blow the sweep carries grows with the edge's hardness;</li>
 *   <li>lunge: a jab carries its wielder forward, further the lighter the head;</li>
 *   <li>cleave: a heavier head keeps a shield down longer and adds a little damage.</li>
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

    /** The little extra damage an axe's weight adds: 1 for a three-ingot copper head. */
    public static double cleave(double density, ToolType type) {
        return clamp(weight(density, type), 0.5, 2.5);
    }

    // ----- two-handed weapons, and the ultra greatsword's guard and heavy blow -----

    /** Ticks of charge a heavy blow needs. */
    public static final int CHARGE = 30;
    /** Ticks before the sword can be used again after a heavy blow, landed or not. */
    public static final int RECOVERY = 30;
    /** A heavy blow's damage against a normal one's. */
    public static final double HEAVY = 2;
    private static final net.minecraft.resources.Identifier HEAVY_ID = net.minecraft.resources.Identifier.fromNamespaceAndPath("wrought", "heavy_blow");

    /** Who is charging a heavy blow (not guarding). The client's and the server's players are different objects, so each side keeps its own. */
    private static final java.util.Set<LivingEntity> CHARGING = java.util.Collections.newSetFromMap(java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>()));

    private static boolean twoHanded(ItemStack held) {
        return held.getItem() instanceof ForgedToolItem tool && tool.type().twoHanded();
    }

    /** A two-handed weapon in the main hand leaves no hand for anything else. */
    public static void onUseItem(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem event) {
        if (event.getHand() == net.minecraft.world.InteractionHand.OFF_HAND && twoHanded(event.getEntity().getMainHandItem())) {
            event.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
            event.setCanceled(true);
        }
    }

    public static void onUseBlock(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() == net.minecraft.world.InteractionHand.OFF_HAND && twoHanded(event.getEntity().getMainHandItem())) {
            event.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
            event.setCanceled(true);
        }
    }

    public static void onUseEntity(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract event) {
        if (event.getHand() == net.minecraft.world.InteractionHand.OFF_HAND && twoHanded(event.getEntity().getMainHandItem())) {
            event.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
            event.setCanceled(true);
        }
    }

    /** Right-click with an ultra greatsword raises it as a guard; sneaking, it winds up a heavy blow instead. */
    public static void startUse(Player player) {
        if (player.isShiftKeyDown()) CHARGING.add(player);
        else CHARGING.remove(player);
    }

    public static boolean charging(LivingEntity entity) {
        return CHARGING.contains(entity) && entity.isUsingItem() && entity.getUseItem().getItem() instanceof ForgedToolItem tool && tool.type() == ToolType.ULTRA_GREATSWORD;
    }

    /** A blade wound back for a heavy blow guards nothing. */
    public static void onShieldBlock(net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent event) {
        if (charging(event.getEntity())) event.setBlocked(false);
    }

    /** The moment the charge is full: the wielder flashes. */
    public static void useTick(LivingEntity user, int used) {
        if (used != CHARGE || !charging(user) || !(user.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        user.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.GLOWING, 8, 0, false, false, false));
        level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.TRIDENT_RETURN, user.getSoundSource(), 0.9f, 0.6f);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.ENCHANTED_HIT, user.getX(), user.getY(1.0), user.getZ(), 12, 0.3, 0.4, 0.3, 0.1);
    }

    /** Letting go: a full charge strikes whatever is in reach ahead for {@link #HEAVY} times the blow, with more knockback; a short one does nothing. */
    public static void release(ItemStack stack, LivingEntity user, int used) {
        boolean charged = CHARGING.remove(user) && used >= CHARGE;
        if (!charged || !(user instanceof Player player) || !(user.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, stack.getAttackAnimation(), true);
        double reach = player.entityInteractionRange();
        Vec3 from = player.getEyePosition(), to = from.add(player.getLookAngle().scale(reach));
        var hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(player, from, to, player.getBoundingBox().expandTowards(player.getLookAngle().scale(reach)).inflate(1),
                e -> e.isPickable() && !e.isSpectator() && e != player, reach * reach);
        var block = level.clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, player.getSoundSource(), 1f, 0.6f);
        if (hit == null || block.getLocation().distanceToSqr(from) < hit.getLocation().distanceToSqr(from)) { // nothing there, or a wall first
            player.getCooldowns().addCooldown(stack, RECOVERY);
            return;
        }
        var damage = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
        var knockback = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_KNOCKBACK);
        var op = net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
        if (damage != null) damage.addOrUpdateTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(HEAVY_ID, HEAVY - 1, op));
        if (knockback != null) knockback.addOrUpdateTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(HEAVY_ID, 1.5,
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
        try {
            player.attack(hit.getEntity());
        } finally {
            if (damage != null) damage.removeModifier(HEAVY_ID);
            if (knockback != null) knockback.removeModifier(HEAVY_ID);
        }
        player.getCooldowns().addCooldown(stack, RECOVERY); // after the blow: a weapon on cooldown can't attack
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
