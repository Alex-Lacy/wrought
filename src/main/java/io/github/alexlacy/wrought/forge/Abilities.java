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

    /**
     * When each move may be used again, per wielder. Every move keeps its own clock: none of them uses the item
     * cooldown, which would also hold back plain swings and the weapon's other moves.
     */
    private static final java.util.Map<LivingEntity, java.util.Map<String, Long>> RESTS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    public static final String HEAVY_BLOW = "heavy_blow", DRAW_CUT = "draw_cut", PARRY_MOVE = "parry";

    static void rest(LivingEntity entity, String move, int ticks) {
        RESTS.computeIfAbsent(entity, e -> new java.util.concurrent.ConcurrentHashMap<>()).put(move, entity.level().getGameTime() + ticks);
    }

    private static void rested(LivingEntity entity, String move) {
        var rests = RESTS.get(entity);
        if (rests != null) rests.remove(move);
    }

    /** Whether this move is still waiting after its last use. */
    public static boolean resting(LivingEntity entity, String move) {
        var rests = RESTS.get(entity);
        Long until = rests == null ? null : rests.get(move);
        return until != null && entity.level().getGameTime() < until;
    }

    /**
     * The start of a right-click hold: sneaking picks the weapon's second move (heavy blow, draw cut, planted shield)
     * over its first (guard), unless that move is still resting.
     */
    public static void startUse(Player player, String move) {
        if (player.isShiftKeyDown() && (move == null || !resting(player, move))) {
            CHARGING.add(player);
            SINCE.put(player, 0);
        } else {
            CHARGING.remove(player);
            SINCE.remove(player);
        }
    }

    /** The use tick at which the sneaking move began: sneaking part way through a guard starts it then. */
    private static final java.util.Map<LivingEntity, Integer> SINCE = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** While the right-click is held: crouching swaps the guard for the second move, standing up swaps it back. */
    private static void follow(LivingEntity user, String move, int used) {
        boolean wants = user.isShiftKeyDown() && (move == null || !resting(user, move));
        if (wants && CHARGING.add(user)) SINCE.put(user, used);
        else if (!wants && CHARGING.remove(user)) SINCE.remove(user);
    }

    private static int held(LivingEntity user, int used) {
        return used - SINCE.getOrDefault(user, 0);
    }

    /** Holding the sneak right-click of this type: the ultra greatsword's wind-up, the oodachi's draw, the greatshield planted. */
    private static boolean sneakUsing(LivingEntity entity, ToolType type) {
        return CHARGING.contains(entity) && entity.isUsingItem() && entity.getUseItem().getItem() instanceof ForgedToolItem tool && tool.type() == type;
    }

    public static boolean charging(LivingEntity entity) {
        return sneakUsing(entity, ToolType.ULTRA_GREATSWORD);
    }

    /** A greatshield planted on the ground: its bearer can't move, and it stops blows from every side. */
    public static boolean planted(LivingEntity entity) {
        return sneakUsing(entity, ToolType.GREATSHIELD);
    }

    /** A blade wound back for a heavy blow guards nothing; a planted greatshield guards all round. */
    public static void onShieldBlock(net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent event) {
        LivingEntity entity = event.getEntity();
        if (charging(entity)) event.setBlocked(false);
        if (!planted(entity) || !event.getOriginalBlock()) return;
        var blocks = entity.getUseItem().get(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS);
        float stops = blocks == null || blocks.damageReductions().isEmpty() ? 1 : blocks.damageReductions().get(0).factor();
        event.setBlocked(true);
        event.setBlockedDamage(Math.max(event.getBlockedDamage(), event.getDamageContainer().getNewDamage() * stops));
    }

    private static final net.minecraft.resources.Identifier PLANT_ID = net.minecraft.resources.Identifier.fromNamespaceAndPath("wrought", "planted");

    private static void root(LivingEntity entity, boolean rooted) {
        var total = net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
        var add = net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE;
        var speed = entity.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        var jump = entity.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.JUMP_STRENGTH);
        var firm = entity.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE);
        if (rooted != rooted(entity)) stand(entity, rooted);
        if (rooted) {
            if (speed != null) speed.addOrUpdateTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(PLANT_ID, -1, total));
            if (jump != null) jump.addOrUpdateTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(PLANT_ID, -1, total));
            if (firm != null) firm.addOrUpdateTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(PLANT_ID, 1, add));
        } else {
            if (speed != null) speed.removeModifier(PLANT_ID);
            if (jump != null) jump.removeModifier(PLANT_ID);
            if (firm != null) firm.removeModifier(PLANT_ID);
        }
    }

    private static boolean rooted(LivingEntity entity) {
        var speed = entity.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        return speed != null && speed.hasModifier(PLANT_ID);
    }

    // ----- the oodachi: a parry, and a draw cut -----

    /** Ticks a parry lasts, the ticks after a good one in which the next swing is a sure critical with more reach, and the wait after a miss. */
    public static final int PARRY = 6, RIPOSTE = 20, PARRY_MISS = 100;
    /** Blocks ahead within which a parry cuts a projectile down. */
    public static final double PARRY_RANGE = 4;
    /** Extra reach of the riposte. */
    public static final double RIPOSTE_REACH = 1.5;
    /** Ticks to settle into the draw, blocks the cut carries, its damage against a normal blow, and the wait after. */
    public static final int DRAW = 20, DRAW_REST = 120;
    public static final double DRAW_LENGTH = 4, DRAW_DAMAGE = 1.5;
    private static final net.minecraft.resources.Identifier RIPOSTE_ID = net.minecraft.resources.Identifier.fromNamespaceAndPath("wrought", "riposte");
    private static final java.util.Map<LivingEntity, Long> PARRYING = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static final java.util.Map<LivingEntity, Long> RIPOSTING = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** The oodachi and the naginata parry. */
    private static boolean holdsOodachi(LivingEntity entity) {
        return entity.getMainHandItem().getItem() instanceof ForgedToolItem tool && (tool.type() == ToolType.OODACHI || tool.type() == ToolType.NAGINATA);
    }

    /** A parried blow is answered at once with this share of the wielder's own; a parried shot goes back the way it came. */
    public static final double COUNTER = 1.0;

    private static void counter(LivingEntity entity, LivingEntity attacker) {
        if (!(entity instanceof Player player) || !(entity.level() instanceof net.minecraft.server.level.ServerLevel level) || !attacker.isAlive()) return;
        if (attacker instanceof Player other && !player.canHarmPlayer(other)) return;
        float damage = (float) (player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) * COUNTER);
        attacker.hurtServer(level, level.damageSources().playerAttack(player), damage);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.SWEEP_ATTACK, attacker.getX(), attacker.getY(0.6), attacker.getZ(), 1, 0, 0, 0, 0);
        level.playSound(null, attacker.getX(), attacker.getY(), attacker.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, player.getSoundSource(), 1f, 1.1f);
    }

    /** Sends a shot back at whoever loosed it (or straight back), as the parrier's own. */
    private static void turn(net.minecraft.world.entity.projectile.Projectile shot, LivingEntity by) {
        var owner = shot.getOwner();
        Vec3 v = shot.getDeltaMovement();
        Vec3 dir = owner != null && owner.isAlive() && owner != by ? owner.getBoundingBox().getCenter().subtract(shot.position()) : v.scale(-1);
        if (dir.lengthSqr() < 1e-6) dir = by.getLookAngle();
        shot.setOwner(by);
        shot.setDeltaMovement(dir.normalize().scale(Math.max(v.length(), 1.5)));
        shot.needsSync = true;
    }

    /** Right-click: the blade comes up for a moment. Missing costs a short wait before the next try. */
    public static void parry(Player player, ItemStack stack) {
        CHARGING.remove(player);
        if (!(player.level() instanceof net.minecraft.server.level.ServerLevel level) || parryLocked(player)) return;
        PARRYING.put(player, level.getGameTime() + PARRY);
        rest(player, PARRY_MOVE, PARRY_MISS);
        player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, stack.getAttackAnimation(), true);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, player.getSoundSource(), 0.8f, 1.6f);
    }

    public static boolean parryLocked(LivingEntity entity) {
        return resting(entity, PARRY_MOVE);
    }

    public static boolean parrying(LivingEntity entity) {
        Long until = PARRYING.get(entity);
        return until != null && entity.level().getGameTime() <= until && holdsOodachi(entity);
    }

    public static boolean riposting(LivingEntity entity) {
        Long until = RIPOSTING.get(entity);
        return until != null && entity.level().getGameTime() <= until && holdsOodachi(entity);
    }

    /** A parry that met something: no wait, and for a second the next swing reaches further and is a sure critical. */
    private static void parried(LivingEntity entity) {
        if (!(entity.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        PARRYING.remove(entity);
        RIPOSTING.put(entity, level.getGameTime() + RIPOSTE);
        rested(entity, PARRY_MOVE);
        var reach = entity.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ENTITY_INTERACTION_RANGE);
        if (reach != null) reach.addOrUpdateTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(RIPOSTE_ID, RIPOSTE_REACH,
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
        level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.TRIDENT_HIT_GROUND, entity.getSoundSource(), 1f, 1.5f);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT, entity.getX(), entity.getY(1.0), entity.getZ(), 10, 0.3, 0.3, 0.3, 0.2);
    }

    private static void endRiposte(LivingEntity entity) {
        RIPOSTING.remove(entity);
        var reach = entity.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ENTITY_INTERACTION_RANGE);
        if (reach != null) reach.removeModifier(RIPOSTE_ID);
    }

    /** A blow or a shot that lands during the parry is turned aside. */
    public static void onParry(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) {
        LivingEntity entity = event.getEntity();
        var direct = event.getSource().getDirectEntity();
        if (direct == null || direct == entity || !parrying(entity)) return;
        if (!(direct instanceof LivingEntity) && !(direct instanceof net.minecraft.world.entity.projectile.Projectile)) return;
        event.setCanceled(true);
        parried(entity);
        if (direct instanceof LivingEntity attacker) counter(entity, attacker);
        else if (event.getSource().getEntity() instanceof LivingEntity shooter && shooter != entity) counter(entity, shooter); // a shot that got through the cut: answered all the same
    }

    /** The riposte: a sure critical, once. */
    public static void onCritical(net.neoforged.neoforge.event.entity.player.CriticalHitEvent event) {
        Player player = event.getEntity();
        if (player.level().isClientSide() || !riposting(player)) return;
        event.setCriticalHit(true);
        event.setDamageMultiplier(Math.max(event.getDamageMultiplier(), 1.5f));
        endRiposte(player);
    }

    /** Each tick: a parry cuts down what flies at its wielder from ahead; a spent riposte and a lifted shield let go. */
    public static void onPlayerTick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (!(player.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        if (RIPOSTING.containsKey(player) && !riposting(player)) endRiposte(player);
        if (rooted(player) && !planted(player)) root(player, false);
        if (!PARRYING.containsKey(player)) return;
        if (!parrying(player)) {
            PARRYING.remove(player);
            return;
        }
        Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
        for (var shot : level.getEntitiesOfClass(net.minecraft.world.entity.projectile.Projectile.class, player.getBoundingBox().inflate(PARRY_RANGE),
                p -> p.getOwner() != player && p.getDeltaMovement().lengthSqr() > 0.01 && !(p instanceof net.minecraft.world.entity.projectile.FishingHook))) {
            Vec3 to = shot.position().subtract(eye);
            if (to.length() > PARRY_RANGE || to.normalize().dot(look) < 0.3 || shot.getDeltaMovement().dot(to) > 0) continue; // behind, or flying away
            for (int i = 1; i <= 3; i++) {
                Vec3 at = eye.add(to.scale(i / 3.0));
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            }
            level.playSound(null, shot.getX(), shot.getY(), shot.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, player.getSoundSource(), 0.8f, 1.4f);
            turn(shot, player);
            parried(player);
        }
    }

    /**
     * The draw cut, from a settled draw: a dash of about three blocks and a cut through everything along
     * {@link #DRAW_LENGTH} blocks ahead, then a long rest. Each target goes through the usual attack checks.
     */
    public static void drawCut(ItemStack stack, LivingEntity user, int used) {
        boolean drawn = CHARGING.remove(user) && held(user, used) >= DRAW;
        SINCE.remove(user);
        if (!drawn || !(user instanceof Player player) || !(user.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        Vec3 look = player.getLookAngle();
        Vec3 dir = new Vec3(look.x, 0, look.z);
        if (dir.lengthSqr() < 1e-6) return;
        dir = dir.normalize();
        Vec3 line = dir.scale(DRAW_LENGTH);
        float damage = (float) (player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) * DRAW_DAMAGE);
        int cut = 0;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().expandTowards(line).inflate(0.75, 0.25, 0.75),
                e -> e != player && e.isAlive() && e.isPickable() && !player.isAlliedTo(e) && player.hasLineOfSight(e))) {
            if (target instanceof Player other && !player.canHarmPlayer(other)) continue;
            if (!net.neoforged.neoforge.common.CommonHooks.onPlayerAttackTarget(player, target)) continue;
            if (target.hurtServer(level, level.damageSources().playerAttack(player), damage)) cut++;
        }
        for (int i = 0; i <= 4; i++) {
            Vec3 at = player.position().add(line.scale(i / 4.0)).add(0, player.getBbHeight() * 0.6, 0);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, player.getSoundSource(), 1f, 0.8f);
        player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, stack.getAttackAnimation(), true);
        player.setDeltaMovement(dir.scale(1.5).add(0, 0.1, 0));
        if (player instanceof ServerPlayer sp) {
            sp.connection.send(new ClientboundSetEntityMotionPacket(player));
            player.syncVelocity = false;
        }
        if (cut > 0) stack.hurtAndBreak(cut, player, net.minecraft.world.entity.EquipmentSlot.MAINHAND);
        rest(player, DRAW_CUT, DRAW_REST);
    }

    /** Lifting a planted shield. */
    public static void lift(LivingEntity user) {
        CHARGING.remove(user);
        SINCE.remove(user);
        root(user, false);
    }

    /** Colour of the planted greatshield's dome, and its radius. */
    public static final int DOME_COLOUR = 0x8FD8FF;
    public static final double DOME = 1.7;

    /** The dome over a planted shield: three slowly turning rings of light and a crown. */
    private static void dome(net.minecraft.server.level.ServerLevel level, LivingEntity user) {
        var dust = new net.minecraft.core.particles.DustParticleOptions(DOME_COLOUR, 0.9f);
        double spin = level.getGameTime() * 0.06;
        double[][] rings = {{0.05, 20}, {0.6, 16}, {1.1, 10}};
        for (double[] ring : rings) {
            double r = DOME * Math.cos(ring[0]), y = user.getY() + 0.1 + DOME * Math.sin(ring[0]);
            for (int i = 0; i < ring[1]; i++) {
                double a = spin + 2 * Math.PI * i / ring[1];
                level.sendParticles(dust, user.getX() + r * Math.cos(a), y, user.getZ() + r * Math.sin(a), 1, 0, 0, 0, 0);
            }
        }
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD, user.getX(), user.getY() + 0.1 + DOME, user.getZ(), 1, 0.05, 0, 0.05, 0);
    }

    private static final java.util.Map<LivingEntity, net.minecraft.world.entity.Entity> STANDING = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** The shield stood on the ground a step ahead of its bearer, for as long as it is planted. */
    private static void stand(LivingEntity user, boolean up) {
        var old = STANDING.remove(user);
        if (old != null) old.discard();
        if (!up || !(user.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        Vec3 look = user.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z);
        flat = flat.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : flat.normalize();
        var shown = Gadgets.prop(level, user.getUseItem().copyWithCount(1), user.position().add(flat.scale(0.9)).add(0, 0.75, 0), user.getYRot(), 0, 20);
        if (shown != null) STANDING.put(user, shown);
        level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.ANVIL_LAND, user.getSoundSource(), 0.5f, 0.7f);
        level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.BEACON_ACTIVATE, user.getSoundSource(), 0.6f, 1.4f);
    }

    /** While held: a planted shield roots its bearer; a full charge or a settled draw flashes. */
    public static void useTick(LivingEntity user, ToolType type, int used) {
        if (type == ToolType.GREATSHIELD) {
            follow(user, null, used);
            if (user.level() instanceof net.minecraft.server.level.ServerLevel level) {
                if (planted(user) && !rooted(user)) root(user, true);
                else if (!planted(user) && rooted(user)) root(user, false);
                if (planted(user) && used % 3 == 0) dome(level, user);
                var standing = STANDING.get(user);
                if (standing != null) Gadgets.keep(standing, 20); // it falls with its bearer's grip, whatever becomes of them
            }
            return;
        }
        if (type == ToolType.ULTRA_GREATSWORD) follow(user, HEAVY_BLOW, used);
        if (!(user.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        int wind = type == ToolType.OODACHI ? DRAW : CHARGE;
        if (!sneakUsing(user, type)) {
            QUEUED.remove(user);
            return;
        }
        if (held(user, used) >= wind && QUEUED.contains(user) && user instanceof Player player) { // struck early: it goes the moment it is ready
            loose(player, type, used);
            return;
        }
        if (held(user, used) != wind) return;
        user.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.GLOWING, 8, 0, false, false, false));
        level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.TRIDENT_RETURN, user.getSoundSource(), 0.9f, 0.6f);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.ENCHANTED_HIT, user.getX(), user.getY(1.0), user.getZ(), 12, 0.3, 0.4, 0.3, 0.1);
    }

    /** Who has struck before the wind-up was done: the move goes as soon as it is. */
    private static final java.util.Set<LivingEntity> QUEUED = java.util.Collections.newSetFromMap(java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>()));

    /**
     * The attack button while block and crouch are held with an ultra greatsword or an oodachi: the heavy blow or the
     * draw cut. Wound up, it goes at once; struck early, it goes the moment the wind-up is done. Letting go of the
     * block instead calls it off.
     */
    public static boolean strike(Player player) {
        if (!player.isUsingItem() || !player.isShiftKeyDown() || player.getUsedItemHand() != net.minecraft.world.InteractionHand.MAIN_HAND
                || !(player.getUseItem().getItem() instanceof ForgedToolItem tool)) return false;
        ToolType type = tool.type();
        if (type != ToolType.ULTRA_GREATSWORD && type != ToolType.OODACHI) return false;
        if (resting(player, type == ToolType.OODACHI ? DRAW_CUT : HEAVY_BLOW)) return false;
        int used = player.getTicksUsingItem();
        if (CHARGING.add(player)) SINCE.put(player, used); // the wind-up had not been counted yet: it starts here
        if (held(player, used) >= (type == ToolType.OODACHI ? DRAW : CHARGE)) loose(player, type, used);
        else QUEUED.add(player);
        return true;
    }

    private static void loose(Player player, ToolType type, int used) {
        QUEUED.remove(player);
        ItemStack stack = player.getUseItem();
        if (type == ToolType.OODACHI) drawCut(stack, player, used);
        else release(stack, player, used);
        player.stopUsingItem();
    }

    /** Letting go of the block without striking: the wind-up is dropped. */
    public static void letGo(LivingEntity user) {
        CHARGING.remove(user);
        SINCE.remove(user);
        QUEUED.remove(user);
    }

    /** The heavy blow, if the wind-up is done: it strikes whatever is in reach ahead for {@link #HEAVY} times the blow, with more knockback. */
    public static void release(ItemStack stack, LivingEntity user, int used) {
        boolean charged = CHARGING.remove(user) && held(user, used) >= CHARGE;
        SINCE.remove(user);
        if (!charged || !(user instanceof Player player) || !(user.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, stack.getAttackAnimation(), true);
        double reach = player.entityInteractionRange();
        Vec3 from = player.getEyePosition(), to = from.add(player.getLookAngle().scale(reach));
        var hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(player, from, to, player.getBoundingBox().expandTowards(player.getLookAngle().scale(reach)).inflate(1),
                e -> e.isAlive() && e.isPickable() && !e.isSpectator() && e != player, reach * reach); // not a body still falling over
        var block = level.clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, player.getSoundSource(), 1f, 0.6f);
        for (int i = 1; i <= 3; i++) { // the swing shows whether it lands or not
            Vec3 at = from.add(player.getLookAngle().scale(reach * i / 3.0)).add(0, -0.3, 0);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        }
        net.minecraft.world.entity.Entity struck = hit == null || block.getLocation().distanceToSqr(from) < hit.getLocation().distanceToSqr(from) ? null : hit.getEntity();
        if (struck == null) { // not dead on: a blow this wide still catches the nearest thing in front
            Vec3 look = player.getLookAngle();
            double best = Double.MAX_VALUE;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(reach + 1), e -> e != player && e.isAlive() && e.isPickable() && !e.isSpectator())) {
                Vec3 towards = e.getBoundingBox().getCenter().subtract(from);
                double far = Math.max(0, towards.length() - e.getBbWidth() / 2);
                if (far > reach || towards.normalize().dot(look) < 0.6 || !player.hasLineOfSight(e) || far >= best) continue;
                best = far;
                struck = e;
            }
        }
        if (struck == null) {
            rest(player, HEAVY_BLOW, RECOVERY);
            return;
        }
        var damage = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
        var knockback = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_KNOCKBACK);
        var op = net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
        if (damage != null) damage.addOrUpdateTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(HEAVY_ID, HEAVY - 1, op));
        if (knockback != null) knockback.addOrUpdateTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(HEAVY_ID, 1.5,
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
        try {
            player.attack(struck);
        } finally {
            if (damage != null) damage.removeModifier(HEAVY_ID);
            if (knockback != null) knockback.removeModifier(HEAVY_ID);
        }
        rest(player, HEAVY_BLOW, RECOVERY);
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
