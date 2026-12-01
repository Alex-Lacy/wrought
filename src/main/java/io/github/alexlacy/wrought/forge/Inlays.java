package io.github.alexlacy.wrought.forge;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Inlays: gems and the like set into a head, each with one marked effect that defines the tool. A head has a fixed
 * number of slots by its size (2 for a 3 or 6 ingot head, 3 for 9, 4 for 18); they are kept on the head ({@code wrought:inlays})
 * and go with it onto the tool. Effects apply while the tool is in the main hand.
 *
 * <p>An inlay is set at the vanilla anvil's menu (finished tool on the left, inlay on the right) and chipped out,
 * and lost, at the vanilla grindstone's menu.
 */
public final class Inlays {
    private Inlays() {}

    public enum Inlay {
        /** Swift sneak: sneaking is nearly as fast as walking. */
        ECHO_SHARD("echo shard", "swift sneak", Items.ECHO_SHARD),
        /** A slight damage bonus (+1). */
        NETHER_QUARTZ("nether quartz", "+1 damage", Items.QUARTZ),
        /** No mining slowdown underwater, and impaling: 2.5 more damage to creatures of the sea. */
        PRISMARINE_CRYSTALS("prismarine crystals", "digs underwater as fast as on land; impaling", Items.PRISMARINE_CRYSTALS),
        /** One mining level higher, and a flat 250 uses that doesn't depend on the metal. */
        DIAMOND("diamond", "mines a level higher, +250 uses", Items.DIAMOND),
        /** A chance of wither on a hit. */
        WITHER_ROSE("wither rose", "hits may wither", Items.WITHER_ROSE),
        /** Fire aspect. */
        BLAZE_ROD("blaze rod", "fire aspect", Items.BLAZE_ROD),
        /** Poison on a hit. */
        SPIDER_EYE("spider eye", "hits poison", Items.SPIDER_EYE, Items.FERMENTED_SPIDER_EYE),
        /** A moderate damage bonus (+2) at the cost of a fifth of the tool's life. */
        FLINT("flint", "+2 damage, wears a fifth faster", Items.FLINT),
        /** Flat armour pierce, as Breach. */
        POINTED_DRIPSTONE("pointed dripstone", "pierces armour", Items.POINTED_DRIPSTONE),
        /** The tool can't be destroyed by fire, lava or explosions. */
        OBSIDIAN("obsidian", "the tool survives fire, lava and explosions", Items.OBSIDIAN),
        /** Monsters killed with it sometimes drop an emerald. */
        EMERALD("emerald", "monsters may drop an emerald", Items.EMERALD),
        /** A little of each blow comes back as health, and a burst on a kill. */
        SCULK_CATALYST("sculk catalyst", "lifesteal, more on a kill", Items.SCULK_CATALYST),
        /** Chimes when ore or crystal is within three blocks. */
        AMETHYST_SHARD("amethyst shard", "chimes near ore and crystal", Items.AMETHYST_SHARD),
        /** Whatever it hits blinks away. */
        ENDER_PEARL("ender pearl", "what it hits blinks away", Items.ENDER_PEARL);

        public final String label, effect;
        private final Item[] items;

        Inlay(String label, String effect, Item... items) {
            this.label = label;
            this.effect = effect;
            this.items = items;
        }

        public Item item() {
            return items[0];
        }

        public boolean made(ItemStack s) {
            for (Item i : items) if (s.is(i)) return true;
            return false;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** The inlay an item makes, or null if it isn't one. */
    public static Inlay from(ItemStack s) {
        for (Inlay i : Inlay.values()) if (i.made(s)) return i;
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

    /** The holder's inlays when {@code source} is a blow struck directly with a forged tool in the main hand; otherwise none. */
    private static List<Inlay> struckWith(net.minecraft.world.damagesource.DamageSource source) {
        if (!(source.getDirectEntity() instanceof LivingEntity attacker)) return List.of();
        ItemStack held = attacker.getMainHandItem();
        return held.getItem() instanceof ForgedToolItem ? of(held) : List.of();
    }

    /** Before armour: impaling (prismarine crystals) and armour pierce (pointed dripstone). */
    public static void onDamage(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) {
        List<Inlay> inlays = struckWith(event.getSource());
        if (inlays.isEmpty()) return;
        if (inlays.contains(Inlay.PRISMARINE_CRYSTALS) && event.getEntity().getType().builtInRegistryHolder().is(net.minecraft.tags.EntityTypeTags.SENSITIVE_TO_IMPALING))
            event.setAmount(event.getAmount() + IMPALING);
        if (inlays.contains(Inlay.POINTED_DRIPSTONE))
            event.addReductionModifier(net.neoforged.neoforge.common.damagesource.DamageContainer.Reduction.ARMOR, (container, reduction) -> reduction * (1 - PIERCE));
    }

    /** Share of the target's armour pointed dripstone ignores (Breach I). */
    public static final float PIERCE = 0.15f;
    /** Chance a wither rose withers on a hit. */
    public static final float WITHER_CHANCE = 0.25f;
    /** Share of the damage dealt a sculk catalyst gives back, and the health a kill gives. */
    public static final float LIFESTEAL = 0.08f, KILL_HEAL = 2f;
    /** Chance a monster killed with an emerald-inlaid tool drops an emerald. */
    public static final float EMERALD_CHANCE = 0.05f;

    /** After a blow has landed: the on-hit inlays. */
    public static void onHit(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post event) {
        List<Inlay> inlays = struckWith(event.getSource());
        if (inlays.isEmpty() || event.getHealthDamage() <= 0) return;
        LivingEntity target = event.getEntity();
        LivingEntity attacker = (LivingEntity) event.getSource().getDirectEntity();
        if (target == attacker) return;
        if (inlays.contains(Inlay.WITHER_ROSE) && target.getRandom().nextFloat() < WITHER_CHANCE)
            target.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WITHER, 100, 0), attacker);
        if (inlays.contains(Inlay.SPIDER_EYE))
            target.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.POISON, 80, 0), attacker);
        if (inlays.contains(Inlay.BLAZE_ROD)) target.igniteForSeconds(4);
        if (inlays.contains(Inlay.SCULK_CATALYST) && attacker.isAlive()) attacker.heal(LIFESTEAL * event.getHealthDamage());
        if (inlays.contains(Inlay.ENDER_PEARL) && target.isAlive()) blink(target);
    }

    /** Throws the target somewhere within eight blocks, as a chorus fruit would. Bosses stay put. */
    private static void blink(LivingEntity target) {
        if (target.getType().builtInRegistryHolder().is(net.neoforged.neoforge.common.Tags.EntityTypes.BOSSES) || target.isPassenger()) return;
        var level = target.level();
        double x0 = target.getX(), y0 = target.getY(), z0 = target.getZ();
        for (int i = 0; i < 16; i++) {
            double x = x0 + (target.getRandom().nextDouble() - 0.5) * 16;
            double y = Math.clamp(y0 + (target.getRandom().nextInt(16) - 8), level.getMinY(), level.getMaxY() - 1);
            double z = z0 + (target.getRandom().nextDouble() - 0.5) * 16;
            if (!target.randomTeleport(x, y, z, true, net.minecraft.tags.BlockTags.CONSUMABLE_DOES_NOT_TELEPORT_TO)) continue;
            level.playSound(null, x0, y0, z0, net.minecraft.sounds.SoundEvents.ENDERMAN_TELEPORT, target.getSoundSource(), 0.8f, 1.2f);
            return;
        }
    }

    /** A kill: the sculk catalyst's burst of health. */
    public static void onDeath(net.neoforged.neoforge.event.entity.living.LivingDeathEvent event) {
        if (!struckWith(event.getSource()).contains(Inlay.SCULK_CATALYST)) return;
        LivingEntity attacker = (LivingEntity) event.getSource().getDirectEntity();
        if (attacker != event.getEntity() && attacker.isAlive()) attacker.heal(KILL_HEAL);
    }

    /** A monster killed by a player with an emerald-inlaid tool sometimes drops an emerald. */
    public static void onDrops(net.neoforged.neoforge.event.entity.living.LivingDropsEvent event) {
        LivingEntity dead = event.getEntity();
        if (!(dead instanceof net.minecraft.world.entity.monster.Enemy) || !(event.getSource().getDirectEntity() instanceof net.minecraft.world.entity.player.Player)) return;
        if (!struckWith(event.getSource()).contains(Inlay.EMERALD) || dead.getRandom().nextFloat() >= EMERALD_CHANCE) return;
        event.getDrops().add(new net.minecraft.world.entity.item.ItemEntity(dead.level(), dead.getX(), dead.getY(), dead.getZ(), new ItemStack(Items.EMERALD)));
    }

    /** How far an amethyst inlay hears ore, in blocks. */
    public static final int CHIME_RANGE = 3;

    /** Ore or crystal the amethyst answers to: any ore but coal and redstone, and amethyst itself. */
    public static boolean chimesAt(net.minecraft.world.level.block.state.BlockState state) {
        if (state.is(net.neoforged.neoforge.common.Tags.Blocks.ORES))
            return !state.is(net.neoforged.neoforge.common.Tags.Blocks.ORES_COAL) && !state.is(net.neoforged.neoforge.common.Tags.Blocks.ORES_REDSTONE);
        return state.is(net.neoforged.neoforge.common.Tags.Blocks.BUDDING_BLOCKS) || state.is(net.neoforged.neoforge.common.Tags.Blocks.CLUSTERS);
    }

    /** Whether anything the amethyst answers to lies within {@link #CHIME_RANGE} of {@code centre}. */
    public static boolean hearsOre(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos centre) {
        for (net.minecraft.core.BlockPos p : net.minecraft.core.BlockPos.betweenClosed(centre.offset(-CHIME_RANGE, -CHIME_RANGE, -CHIME_RANGE),
                centre.offset(CHIME_RANGE, CHIME_RANGE, CHIME_RANGE)))
            if (level.isLoaded(p) && chimesAt(level.getBlockState(p))) return true;
        return false;
    }

    /** Amethyst: once a second, a tool held in the main hand chimes softly, for its holder alone, when ore is near. */
    public static void onPlayerTick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) || (player.tickCount + player.getId()) % 20 != 0) return;
        if (count(player.getMainHandItem(), Inlay.AMETHYST_SHARD) == 0 || !hearsOre(player.level(), player.blockPosition().above())) return;
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(net.minecraft.core.Holder.direct(net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME),
                net.minecraft.sounds.SoundSource.PLAYERS, player.getX(), player.getY(), player.getZ(), 0.6f, 0.8f + player.getRandom().nextFloat() * 0.6f, player.getRandom().nextLong()));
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
