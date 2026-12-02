package io.github.alexlacy.wrought.forge;

import io.github.alexlacy.wrought.Wrought;
import java.util.List;
import java.util.Map;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * The tool ability key (default R): the one key every active inlay answers to. A tool holds at most one active inlay,
 * so the key never has to choose. Riptide is held and let go; the eye of ender and Celaeno's bind act on the press.
 * Each keeps its own wait and none of them holds back swings or the weapon's own moves.
 */
public final class ToolKey {
    private ToolKey() {}

    /** The key going down or coming up, from the client. */
    public record Press(boolean down) implements CustomPacketPayload {
        public static final Type<Press> TYPE = new Type<>(Wrought.id("tool_key"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Press> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Press::down, Press::new);

        @Override
        public Type<Press> type() {
            return TYPE;
        }
    }

    /** The attack button pressed while block and crouch are held: the heavy blow or the draw cut (vanilla drops attack clicks while an item is in use). */
    public record Strike() implements CustomPacketPayload {
        public static final Type<Strike> TYPE = new Type<>(Wrought.id("strike"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Strike> CODEC = StreamCodec.unit(new Strike());

        @Override
        public Type<Strike> type() {
            return TYPE;
        }
    }

    public static void register(net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(Press.TYPE, Press.CODEC, (press, context) -> {
            if (context.player() instanceof ServerPlayer player) handle(player, press.down());
        }).playToServer(Strike.TYPE, Strike.CODEC, (strike, context) -> {
            if (context.player() instanceof ServerPlayer player && player.isAlive() && !player.isSpectator()) Abilities.strike(player);
        });
    }

    /** Ticks riptide must be held, as a trident's; its push (Riptide I is 1.5, II 2.25); the eye's reach, glow and wait; the bind's reach, hold and wait. */
    public static final int RIPTIDE_CHARGE = 10;
    public static final float RIPTIDE_PUSH = 2.25f;
    public static final double EYE_RANGE = 24, BIND_REACH = 8;
    public static final int EYE_GLOW = 120, EYE_REST = 400, BIND_TICKS = 60, BIND_BOSS_TICKS = 10, BIND_REST = 160;
    public static final String EYE = "eye_of_ender", BIND = "celaeno_bind";

    private static final Map<Player, Long> HELD = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** The active inlay of the forged tool in the main hand, or null. */
    public static Inlays.Inlay active(Player player) {
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof ForgedToolItem)) return null;
        for (Inlays.Inlay i : Inlays.of(held)) if (i.active()) return i;
        return null;
    }

    public static void handle(ServerPlayer player, boolean down) {
        Inlays.Inlay inlay = active(player);
        if (inlay == null || player.isSpectator() || !player.isAlive()) {
            HELD.remove(player);
            return;
        }
        long now = player.level().getGameTime();
        if (down) {
            HELD.put(player, now);
            if (inlay == Inlays.Inlay.EYE_OF_ENDER) reveal(player);
            if (inlay == Inlays.Inlay.CELAENO) bind(player);
            return;
        }
        Long since = HELD.remove(player);
        if (inlay == Inlays.Inlay.NAUTILUS_SHELL && since != null && now - since >= RIPTIDE_CHARGE) riptide(player);
    }

    /** Riptide, as a trident's: only in water or rain, not while riding; it wears the tool by one. */
    public static boolean riptide(Player player) {
        if (!player.isInWaterOrRain() || player.isPassenger()) return false;
        ItemStack held = player.getMainHandItem();
        Vec3 push = player.getLookAngle().normalize().scale(RIPTIDE_PUSH);
        player.push(push.x, push.y, push.z);
        player.startAutoSpinAttack(20, 8.0F, held);
        if (player.onGround()) player.move(MoverType.SELF, new Vec3(0, 1.2, 0));
        if (player instanceof ServerPlayer sp) {
            sp.connection.send(new ClientboundSetEntityMotionPacket(player));
            player.syncVelocity = false;
        }
        held.hurtAndBreak(1, player, net.minecraft.world.entity.EquipmentSlot.MAINHAND);
        player.level().playSound(null, player, SoundEvents.TRIDENT_RIPTIDE_2.value(), player.getSoundSource(), 1f, 1f);
        return true;
    }

    /** The eye of ender: everything alive within {@link #EYE_RANGE} blocks shows through walls for a few seconds. */
    public static boolean reveal(Player player) {
        if (Abilities.resting(player, EYE) || !(player.level() instanceof ServerLevel level)) return false;
        List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(EYE_RANGE),
                e -> e != player && e.isAlive() && !e.isSpectator() && e.distanceToSqr(player) <= EYE_RANGE * EYE_RANGE);
        for (LivingEntity e : near) e.addEffect(new MobEffectInstance(MobEffects.GLOWING, EYE_GLOW, 0, true, false, false));
        level.playSound(null, player.blockPosition(), SoundEvents.ENDER_EYE_DEATH, player.getSoundSource(), 0.8f, 1.2f);
        Abilities.rest(player, EYE, EYE_REST);
        return true;
    }

    /** Celaeno: whatever stands in the line of sight within {@link #BIND_REACH} blocks is held in place, a boss only for a moment. */
    public static boolean bind(Player player) {
        if (Abilities.resting(player, BIND) || !(player.level() instanceof ServerLevel level)) return false;
        Vec3 from = player.getEyePosition(), to = from.add(player.getLookAngle().scale(BIND_REACH));
        var hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(player, from, to, player.getBoundingBox().expandTowards(player.getLookAngle().scale(BIND_REACH)).inflate(1),
                e -> e instanceof LivingEntity && e.isAlive() && e.isPickable() && !e.isSpectator() && e != player, BIND_REACH * BIND_REACH);
        if (hit == null || !(hit.getEntity() instanceof LivingEntity target) || !player.hasLineOfSight(target)) return false;
        if (target instanceof Player other && !player.canHarmPlayer(other)) return false;
        boolean boss = target.getType().builtInRegistryHolder().is(net.neoforged.neoforge.common.Tags.EntityTypes.BOSSES);
        Gadgets.hold(target, boss ? BIND_BOSS_TICKS : BIND_TICKS);
        level.playSound(null, target.blockPosition(), SoundEvents.CREAKING_FREEZE, player.getSoundSource(), 1f, 1f);
        Gadgets.chain(target, boss ? BIND_BOSS_TICKS : BIND_TICKS);
        Abilities.rest(player, BIND, BIND_REST);
        return true;
    }
}
