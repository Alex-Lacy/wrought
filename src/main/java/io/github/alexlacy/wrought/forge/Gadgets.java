package io.github.alexlacy.wrought.forge;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The inlays that are small machines rather than plain bonuses: the gunpowder injector, the shrieker's warning, the
 * ominous bottle's fear, the fertilizer charm's replanting, and the light a glow gem carries.
 */
public final class Gadgets {
    private Gadgets() {}

    // ----- gunpowder injector -----

    /** Gunpowder one hit injects at most, ticks until the first burst and between bursts, and the size of each (TNT is 4). */
    public static final int DOSE = 5, FUSE = 80, GAP = 80;
    public static final float BURST = 3f;
    /** Uses an injector has: between 5 and 50, weighted towards 50. */
    public static final int INJECTOR_MIN = 5, INJECTOR_MAX = 50;

    /** An injector's life from one roll of 0 to 1: the square root leans it towards the top. */
    public static int rollInjector(double roll) {
        return INJECTOR_MIN + (int) Math.round((INJECTOR_MAX - INJECTOR_MIN) * Math.sqrt(Math.max(0, Math.min(1, roll))));
    }

    private static final class Charge {
        final ServerLevel level;
        final LivingEntity target;
        final UUID by;
        Vec3 at;
        int left;
        long next;

        Charge(ServerLevel level, LivingEntity target, UUID by, int left, long next) {
            this.level = level;
            this.target = target;
            this.by = by;
            this.at = target.position();
            this.left = left;
            this.next = next;
        }
    }

    private static final List<Charge> CHARGES = new ArrayList<>();

    /**
     * A hit with an injector: up to {@link #DOSE} gunpowder leaves the attacker's pack and goes into the target, which
     * bursts once for each after {@link #FUSE} ticks. Each hit that injects anything costs the injector a use; at none
     * left it breaks and its slot is free again.
     */
    public static void inject(LivingEntity attacker, LivingEntity target) {
        if (!(attacker instanceof Player player) || !(target.level() instanceof ServerLevel level)) return;
        ItemStack held = player.getMainHandItem();
        int dose = 0;
        var pack = player.getInventory();
        for (int i = 0; i < pack.getContainerSize() && dose < DOSE; i++) {
            ItemStack s = pack.getItem(i);
            if (!s.is(Items.GUNPOWDER)) continue;
            int take = Math.min(DOSE - dose, s.getCount());
            if (!player.isCreative()) s.shrink(take);
            dose += take;
        }
        if (dose == 0) return;
        synchronized (CHARGES) {
            CHARGES.add(new Charge(level, target, player.getUUID(), dose, level.getGameTime() + FUSE));
        }
        level.sendParticles(ParticleTypes.SMOKE, target.getX(), target.getY(0.6), target.getZ(), 6, 0.2, 0.2, 0.2, 0.01);
        level.playSound(null, target.blockPosition(), SoundEvents.TNT_PRIMED, player.getSoundSource(), 0.7f, 1.6f);
        int uses = held.getOrDefault(Forge.INJECTOR_USES.get(), INJECTOR_MAX) - 1;
        if (uses > 0) {
            held.set(Forge.INJECTOR_USES.get(), uses);
            return;
        }
        Inlays.Inlay[] now = Inlays.positions(held);
        for (int p = 0; p < now.length; p++) if (now[p] == Inlays.Inlay.GUNPOWDER_INJECTOR) Inlays.remove(held, p);
        level.playSound(null, player.blockPosition(), SoundEvents.ITEM_BREAK.value(), player.getSoundSource(), 0.8f, 1.2f);
    }

    /** Each server tick: the charges whose fuse has run burst where their target is, or where it last was. */
    public static void onServerTick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        synchronized (CHARGES) {
            for (Iterator<Charge> it = CHARGES.iterator(); it.hasNext();) {
                Charge c = it.next();
                if (c.target.isAlive() && c.target.level() == c.level) c.at = c.target.position();
                if (c.level.getGameTime() < c.next) continue;
                // the one who injected is the explosion's source, so claims and kill credit see a player's explosion
                Player by = c.level.getServer().getPlayerList().getPlayer(c.by);
                c.level.explode(by, c.at.x, c.at.y + 0.5, c.at.z, BURST, Level.ExplosionInteraction.TNT);
                c.next = c.level.getGameTime() + GAP;
                if (--c.left <= 0) it.remove();
                else if (c.target.isAlive()) c.level.sendParticles(ParticleTypes.SMOKE, c.at.x, c.at.y + 0.6, c.at.z, 6, 0.2, 0.2, 0.2, 0.01);
            }
        }
        loosen();
        strike();
        if (event.getServer().getTickCount() % 2 == 0) for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            carryLight(player);
            frostWalk(player);
            if (event.getServer().getTickCount() % 10 == 0) Glow.drift(player);
        }
    }

    /** Pending bursts, for the tests. */
    public static int charges() {
        synchronized (CHARGES) {
            return CHARGES.stream().mapToInt(c -> c.left).sum();
        }
    }

    // ----- the light a glow gem carries -----

    /** How bright a glow gem is. */
    public static final int GLOW = 12;
    /** How bright a heart of the sea is, with its holder's head under water. */
    public static final int SEA_GLOW = 10;
    /** Where each holder's light block stands. */
    private static final Map<UUID, GlobalPos> LIGHTS = new ConcurrentHashMap<>();

    /**
     * How bright the light the tool in the player's main hand carries is: a heart of the sea under water, glowstone in
     * the metal, or a brightwater quench. Glow gems, mithril and hihiirokane only colour the tool and the air around its
     * holder (see {@link Glow}); they light nothing.
     */
    private static int glow(Player player) {
        if (!player.isAlive() || player.isSpectator() || !(player.getMainHandItem().getItem() instanceof ForgedToolItem)) return 0;
        int sea = 0;
        for (Inlays.Inlay i : Inlays.of(player.getMainHandItem()))
            if (i == Inlays.Inlay.HEART_OF_THE_SEA && player.level().getFluidState(BlockPos.containing(player.getEyePosition())).is(net.minecraft.tags.FluidTags.WATER)) sea = SEA_GLOW;
        Metal metal = player.getMainHandItem().get(Forge.METAL.get());
        return Math.max(Math.max(sea, Additives.glow(metal)), metal != null && metal.quench().equals("brightwater") ? Quenching.BRIGHTWATER_GLOW : 0);
    }

    /**
     * A glow gem's light is a vanilla light block that follows its holder: set in the air at head height, taken away
     * when the holder moves on, puts the tool away, leaves or dies. It only ever replaces air or still water (a light
     * block holds water, and gives it back when it goes), and only a light block is ever taken away, so it can't eat
     * or leave anything else.
     */
    static void carryLight(ServerPlayer player) {
        GlobalPos was = LIGHTS.get(player.getUUID());
        int glow = glow(player);
        GlobalPos now = glow > 0 ? GlobalPos.of(player.level().dimension(), BlockPos.containing(player.getEyePosition())) : null;
        if (was != null && was.equals(now)) return;
        if (was != null) {
            douse(player.level().getServer().getLevel(was.dimension()), was.pos());
            LIGHTS.remove(player.getUUID());
        }
        if (now == null) return;
        BlockState there = player.level().getBlockState(now.pos());
        boolean water = there.is(Blocks.WATER) && there.getFluidState().isSource();
        if (!there.isAir() && !water) return;
        player.level().setBlock(now.pos(), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, glow).setValue(LightBlock.WATERLOGGED, water), 3);
        LIGHTS.put(player.getUUID(), now);
    }

    private static void douse(ServerLevel level, BlockPos pos) {
        if (level == null || !level.isLoaded(pos)) return;
        BlockState state = level.getBlockState(pos);
        if (state.is(Blocks.LIGHT)) level.setBlock(pos, state.getFluidState().createLegacyBlock(), 3);
    }

    public static void onLogout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        GlobalPos was = LIGHTS.remove(event.getEntity().getUUID());
        if (was != null && event.getEntity().level().getServer() != null) douse(event.getEntity().level().getServer().getLevel(was.dimension()), was.pos());
    }

    public static void onServerStopping(net.neoforged.neoforge.event.server.ServerStoppingEvent event) {
        LIGHTS.forEach((id, was) -> douse(event.getServer().getLevel(was.dimension()), was.pos()));
        LIGHTS.clear();
        BOUND.clear();
        synchronized (CHARGES) {
            CHARGES.clear();
        }
    }

    // ----- the stars: Electra's lightning, Sterope's blast, Celaeno's hold, Merope's making -----

    /** Damage Electra's bolt adds, Sterope's blast size, and seconds a nether star must lie in the dark to become Merope. */
    public static final float BOLT_DAMAGE = 5f, BLAST = 2f;
    /** Sterope's blast from a mined block breaks rock as TNT does, but hurts only as the small blast would. */
    public static final float MINING_BLAST = 3f;
    public static final int MEROPE_SECONDS = 60;

    /**
     * Electra: a bolt on the target, in any weather. The bolt is for show (no fire, no charged creepers, no witches
     * from villagers); the hurt is added to the blow as lightning would have dealt it.
     */
    static void strike(LivingEntity target) {
        if (!(target.level() instanceof ServerLevel level)) return;
        var bolt = net.minecraft.world.entity.EntityTypes.LIGHTNING_BOLT.create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        if (bolt == null) return;
        bolt.setVisualOnly(true);
        bolt.snapTo(target.position());
        level.addFreshEntity(bolt);
        STRUCK.put(target, level.getGameTime());
    }

    private static final Map<LivingEntity, Long> STRUCK = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** The bolt's share of the blow, added once armour has had its say on the blade's. */
    public static void onStruck(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Pre event) {
        Long tick = STRUCK.remove(event.getEntity());
        if (tick != null && tick == event.getEntity().level().getGameTime()) event.setNewDamage(event.getNewDamage() + BOLT_DAMAGE);
    }

    /**
     * Sterope: a blast at {@code at} that never hurts the one who set it off. On a hit it breaks nothing; from a mined
     * block it breaks blocks as TNT does, with the miner as the explosion's source so claims can judge it.
     */
    static void burst(LivingEntity by, Vec3 at, boolean breaksBlocks) {
        burst(by, at, breaksBlocks ? MINING_BLAST : BLAST, breaksBlocks);
    }

    static void burst(LivingEntity by, Vec3 at, float size, boolean breaksBlocks) {
        if (!(by.level() instanceof ServerLevel level) || BURSTING.get()) return;
        BURSTING.set(true);
        try {
            level.explode(by, null, new net.minecraft.world.level.ExplosionDamageCalculator() {
                @Override
                public boolean shouldDamageEntity(net.minecraft.world.level.Explosion explosion, net.minecraft.world.entity.Entity entity) {
                    return entity != by && !(entity instanceof net.minecraft.world.entity.item.ItemEntity);
                }

                /** However big the blast is for the rock, it hurts as one of {@link #BLAST} would. */
                @Override
                public float getEntityDamageAmount(net.minecraft.world.level.Explosion explosion, net.minecraft.world.entity.Entity entity, float exposure) {
                    double reach = Math.min(size, BLAST) * 2.0;
                    double power = (1.0 - Math.sqrt(entity.distanceToSqr(explosion.center())) / reach) * exposure;
                    return power <= 0 ? 0 : (float) ((power * power + power) / 2.0 * 7.0 * reach + 1.0);
                }
            }, at.x, at.y, at.z, size, false, breaksBlocks ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE);
        } finally {
            BURSTING.set(false);
        }
    }

    /** A blast's own hurt is not a blow with the tool: it must not set off another. */
    private static final ThreadLocal<Boolean> BURSTING = ThreadLocal.withInitial(() -> false);

    private static final net.minecraft.resources.Identifier HELD_ID = net.minecraft.resources.Identifier.fromNamespaceAndPath("wrought", "bound");
    private static final Map<LivingEntity, Long> BOUND = new ConcurrentHashMap<>();

    /** Holds a creature where it stands for {@code ticks}. */
    public static void hold(LivingEntity target, int ticks) {
        var op = net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
        for (var attribute : List.of(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED, net.minecraft.world.entity.ai.attributes.Attributes.JUMP_STRENGTH,
                net.minecraft.world.entity.ai.attributes.Attributes.FLYING_SPEED)) {
            var instance = target.getAttribute(attribute);
            if (instance != null) instance.addOrUpdateTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(HELD_ID, -1, op));
        }
        if (target instanceof net.minecraft.world.entity.Mob mob) mob.getNavigation().stop();
        target.setDeltaMovement(Vec3.ZERO);
        BOUND.put(target, target.level().getGameTime() + ticks);
    }

    // ----- things shown in the world for a while: a planted shield, the chains of a bind -----

    public static final String PROP_TAG = "wrought_prop";
    private static final Map<net.minecraft.world.entity.Entity, Long> PROPS = new ConcurrentHashMap<>();

    /** Shows an item standing in the world for {@code ticks}. It is only for show: nothing can pick it up, and it never outlives a restart. */
    public static net.minecraft.world.entity.Entity prop(ServerLevel level, ItemStack shown, Vec3 at, float yaw, float pitch, int ticks) {
        var display = net.minecraft.world.entity.EntityTypes.ITEM_DISPLAY.create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        if (display == null) return null;
        var slot = display.getSlot(0);
        if (slot != null) slot.set(shown);
        display.snapTo(at.x, at.y, at.z, yaw, pitch);
        display.addTag(PROP_TAG);
        level.addFreshEntity(display);
        PROPS.put(display, ticks == Integer.MAX_VALUE ? Long.MAX_VALUE : level.getGameTime() + ticks);
        return display;
    }

    /** Keeps a prop standing for {@code ticks} more from now. */
    public static void keep(net.minecraft.world.entity.Entity prop, int ticks) {
        PROPS.computeIfPresent(prop, (p, until) -> p.level().getGameTime() + ticks);
    }

    private static void strike() {
        PROPS.entrySet().removeIf(e -> {
            var prop = e.getKey();
            if (prop.isRemoved()) return true;
            if (prop.level().getGameTime() < e.getValue()) return false;
            prop.discard();
            return true;
        });
    }

    /** A prop read back from disk was left behind by a crash or a restart: it goes. */
    public static void onJoin(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() && event.getEntity().entityTags().contains(PROP_TAG)) event.setCanceled(true);
    }

    /** Roots and chains come up out of the ground around a bound creature and hold it, so it is plain which one is held. */
    public static void chain(LivingEntity target, int ticks) {
        if (!(target.level() instanceof ServerLevel level)) return;
        double r = target.getBbWidth() / 2 + 0.25, h = target.getBbHeight();
        for (int i = 0; i < 4; i++) {
            double a = Math.PI / 4 + i * Math.PI / 2;
            Vec3 at = new Vec3(target.getX() + r * Math.cos(a), target.getY(), target.getZ() + r * Math.sin(a));
            float yaw = (float) Math.toDegrees(a) + 90;
            for (double y = 0.4; y < h + 0.3; y += 0.8) prop(level, new ItemStack(Items.IRON_CHAIN), at.add(0, y, 0), yaw, 0, ticks);
            prop(level, new ItemStack(Items.HANGING_ROOTS), at.add(0, 0.35, 0), yaw + 180, 180, ticks);
        }
        var roots = new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.MANGROVE_ROOTS.defaultBlockState());
        level.sendParticles(roots, target.getX(), target.getY() + 0.1, target.getZ(), 40, r, 0.1, r, 0.1);
        level.sendParticles(ParticleTypes.ENCHANTED_HIT, target.getX(), target.getY(0.5), target.getZ(), 16, 0.3, 0.5, 0.3, 0.05);
        target.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.GLOWING, ticks, 0, true, false, false));
        level.playSound(null, target.blockPosition(), SoundEvents.CHAIN_PLACE, net.minecraft.sounds.SoundSource.PLAYERS, 1f, 0.7f);
    }

    public static boolean bound(LivingEntity target) {
        return BOUND.containsKey(target);
    }

    private static void loosen() {
        BOUND.entrySet().removeIf(e -> {
            LivingEntity target = e.getKey();
            if (target.isAlive() && target.level().getGameTime() < e.getValue()) return false;
            for (var attribute : List.of(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED, net.minecraft.world.entity.ai.attributes.Attributes.JUMP_STRENGTH,
                    net.minecraft.world.entity.ai.attributes.Attributes.FLYING_SPEED)) {
                var instance = target.getAttribute(attribute);
                if (instance != null) instance.removeModifier(HELD_ID);
            }
            return true;
        });
    }

    /**
     * Merope, the star that hides: a nether star left lying in complete darkness (no block light, no sky light, as in
     * a sealed room) for a minute becomes one. There is no recipe to look up.
     */
    public static void onItemTick(net.neoforged.neoforge.event.tick.EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof net.minecraft.world.entity.item.ItemEntity item) || item.tickCount % 20 != 0 || !(item.level() instanceof ServerLevel level)) return;
        if (!item.getItem().is(Items.NETHER_STAR)) return;
        var data = item.getPersistentData();
        int dark = level.getMaxLocalRawBrightness(item.blockPosition()) == 0 ? data.getIntOr("wrought_dark", 0) + 1 : 0;
        data.putInt("wrought_dark", dark);
        if (dark < MEROPE_SECONDS) return;
        item.setItem(new ItemStack(Forge.STARS.get("merope").get(), item.getItem().getCount()));
        data.putInt("wrought_dark", 0);
        level.playSound(null, item.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, net.minecraft.sounds.SoundSource.BLOCKS, 0.5f, 0.5f);
    }

    // ----- frozen antarcticite walks on water -----

    /** How far around the holder's feet water freezes. */
    public static final int FROST_REACH = 2;

    /** As Frost Walker: still water under and around a holder on the ground turns to frosted ice, which melts again by itself. */
    static void frostWalk(Player player) {
        if (!player.onGround() || !(player.getMainHandItem().getItem() instanceof ForgedToolItem)
                || !Inlays.held(player).contains(Inlays.Inlay.ANTARCTICITE) || !Inlays.cold(player)) return;
        Level level = player.level();
        BlockState ice = Blocks.FROSTED_ICE.defaultBlockState();
        BlockPos feet = player.blockPosition();
        for (BlockPos at : BlockPos.betweenClosed(feet.offset(-FROST_REACH, -1, -FROST_REACH), feet.offset(FROST_REACH, -1, FROST_REACH))) {
            if (!at.closerToCenterThan(player.position(), FROST_REACH + 0.5) || !level.getBlockState(at.above()).isAir()) continue;
            BlockState water = level.getBlockState(at);
            if (!water.is(Blocks.WATER) || !water.getFluidState().isSource() || !ice.canSurvive(level, at)
                    || !level.isUnobstructed(ice, at, net.minecraft.world.phys.shapes.CollisionContext.empty())) continue;
            level.setBlockAndUpdate(at, ice);
            level.scheduleTick(at, Blocks.FROSTED_ICE, net.minecraft.util.Mth.nextInt(player.getRandom(), 60, 120));
        }
    }

    // ----- phosphophyllite and antarcticite, found -----

    /** Chance slag composted yields a layer, and a phosphophyllite crystal. */
    public static final float SLAG_COMPOST = 0.3f, PHOS_CHANCE = 0.01f;

    /**
     * Slag goes in a composter like any scrap (its phosphate is what bone meal is made of), and very rarely a crystal of
     * phosphophyllite turns up in it.
     */
    public static void onUseComposter(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        ItemStack held = event.getItemStack();
        BlockState state = event.getLevel().getBlockState(event.getPos());
        if (!held.is(Forge.SLAG.get()) || !state.is(Blocks.COMPOSTER) || state.getValue(net.minecraft.world.level.block.ComposterBlock.LEVEL) >= 7) return;
        event.setCanceled(true);
        event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Player player = event.getEntity();
        if (!player.isCreative()) held.shrink(1);
        BlockPos pos = event.getPos();
        boolean layer = level.getRandom().nextFloat() < SLAG_COMPOST;
        if (layer) {
            BlockState next = state.setValue(net.minecraft.world.level.block.ComposterBlock.LEVEL, state.getValue(net.minecraft.world.level.block.ComposterBlock.LEVEL) + 1);
            level.setBlock(pos, next, 3);
            if (next.getValue(net.minecraft.world.level.block.ComposterBlock.LEVEL) == 7) level.scheduleTick(pos, next.getBlock(), 20);
        }
        level.levelEvent(net.minecraft.world.level.block.LevelEvent.COMPOSTER_FILL, pos, layer ? 1 : 0);
        if (level.getRandom().nextFloat() < PHOS_CHANCE)
            net.minecraft.world.level.block.Block.popResource(level, pos.above(), new ItemStack(Forge.PHOSPHOPHYLLITE.get()));
    }

    // ----- shrieker and ominous bottle -----

    /** How far a shrieker senses monsters and an ominous bottle frightens illagers, in blocks. */
    public static final double SENSE = 8, FEAR = 10;
    /** Chance each second that an illager in range bolts, and how long it stays afraid, in ticks. */
    public static final float FEAR_CHANCE = 0.25f;
    public static final int FEAR_TICKS = 80;
    private static final Map<LivingEntity, Long> AFRAID = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static final Map<UUID, Long> SHRIEKED = new ConcurrentHashMap<>();

    /** Whether this mob is running from an ominous bottle just now. */
    public static boolean afraid(LivingEntity mob) {
        Long until = AFRAID.get(mob);
        return until != null && mob.level().getGameTime() < until;
    }

    /** Once a second, for a player and the inlays of the forged tool in their main hand. */
    static void everySecond(ServerPlayer player, List<Inlays.Inlay> inlays) {
        if (inlays.isEmpty()) return;
        ServerLevel level = player.level();
        boolean loud = inlays.contains(Inlays.Inlay.SHRIEKER);
        if ((loud || inlays.contains(Inlays.Inlay.MUTED_SHRIEKER))
                && !level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(SENSE), e -> e instanceof net.minecraft.world.entity.monster.Enemy && e.isAlive()).isEmpty()) {
            // for the holder alone: a pulse of sculk, and from an unmuted one a shriek every few seconds
            player.connection.send(new net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket(ParticleTypes.SCULK_CHARGE_POP, false, false,
                    player.getX(), player.getY(1.0), player.getZ(), 0.3f, 0.3f, 0.3f, 0.02f, 6));
            long time = level.getGameTime();
            if (loud && time - SHRIEKED.getOrDefault(player.getUUID(), -1000L) >= 100) {
                SHRIEKED.put(player.getUUID(), time);
                player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(net.minecraft.core.Holder.direct(SoundEvents.SCULK_SHRIEKER_SHRIEK),
                        net.minecraft.sounds.SoundSource.PLAYERS, player.getX(), player.getY(), player.getZ(), 0.7f, 1.2f, player.getRandom().nextLong()));
            }
        }
        if (inlays.contains(Inlays.Inlay.OMINOUS_BOTTLE))
            for (var illager : level.getEntitiesOfClass(net.minecraft.world.entity.monster.illager.AbstractIllager.class, player.getBoundingBox().inflate(FEAR), LivingEntity::isAlive)) {
                if (afraid(illager) || illager.getRandom().nextFloat() >= FEAR_CHANCE) continue;
                frighten(illager, player);
            }
    }

    /** The illager drops its target and runs from the holder for a few seconds. */
    static void frighten(net.minecraft.world.entity.monster.illager.AbstractIllager illager, Player from) {
        AFRAID.put(illager, illager.level().getGameTime() + FEAR_TICKS);
        illager.setTarget(null);
        Vec3 away = net.minecraft.world.entity.ai.util.DefaultRandomPos.getPosAway(illager, 16, 7, from.position());
        if (away != null) illager.getNavigation().moveTo(away.x, away.y, away.z, 1.3);
    }

    /** A frightened illager doesn't pick a target. */
    public static void onTarget(net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent event) {
        if (event.getNewAboutToBeSetTarget() != null && afraid(event.getEntity())) event.setCanceled(true);
    }

    // ----- fertilizer charm -----

    /**
     * A crop cut with a fertilizer charm is replanted from its own drops: one seed (or one of the crop, where the crop
     * is its own seed) is taken back and the plant set again at its youngest. Nothing to plant with, nothing replanted.
     */
    public static void onBlockDrops(net.neoforged.neoforge.event.level.BlockDropsEvent event) {
        BlockState state = event.getState();
        if (!state.is(net.minecraft.tags.BlockTags.CROPS) && !state.is(Blocks.NETHER_WART)) return;
        if (!(event.getTool().getItem() instanceof ForgedToolItem) || Inlays.count(event.getTool(), Inlays.Inlay.FERTILIZER_CHARM) == 0) return;
        ServerLevel level = event.getLevel();
        BlockPos pos = event.getPos();
        BlockState young = state.getBlock().defaultBlockState();
        if (!level.getBlockState(pos).isAir() || !young.canSurvive(level, pos)) return;
        for (var drop : event.getDrops()) {
            ItemStack s = drop.getItem();
            if (!(s.getItem() instanceof BlockItem seed) || seed.getBlock() != state.getBlock()) continue;
            s.shrink(1);
            if (s.isEmpty()) event.getDrops().remove(drop);
            level.setBlock(pos, young, 3);
            Additives.fertilize(level, pos, event.getTool());
            return;
        }
    }
}
