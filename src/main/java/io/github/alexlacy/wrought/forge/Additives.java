package io.github.alexlacy.wrought.forge;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Additives: things dissolved into the metal at the crucible or smelter, where inlays are set into the finished head.
 * An additive is part of the chemistry: it is carried in the composition beside the real elements (under a key
 * starting {@code add_}, which the alloy model passes over), so it mixes, pours, re-melts and dilutes like any of them.
 *
 * <p>Effects are continuous: each scales with the additive's {@link #level}, which grows with its share of the metal
 * a little slower than in proportion and has no cap. The price is toughness: every additive is an inclusion
 * ({@link #inclusions}), and the first percent costs the most.
 *
 * <p>Like every tool effect, these apply while the tool is in the main hand, unless an entry says otherwise. Numbers
 * are placeholders for the balance pass.
 */
public final class Additives {
    private Additives() {}

    public static final String PREFIX = "add_";

    public enum Additive {
        ECHO_SHARD("echo shard", "more damage to the warden", 0x0E3B43, "minecraft:echo_shard"),
        NETHERITE_SCRAP("netherite scrap", "the tool won't burn; with enough, not even in lava", 0x4D494D, "minecraft:netherite_scrap"),
        AMETHYST("amethyst", "Gold + Lapis | Agate, Phos, Pearl. Our friend?", 0x9A5CC6, "minecraft:amethyst_shard"),
        BLAZE("blaze", "fire damage; shields you a little from fire", 0xFFB627, "minecraft:blaze_powder", "minecraft:blaze_rod"),
        LAPIS("lapis lazuli", "fortune and looting", 0x1F3FBF, "minecraft:lapis_lazuli"),
        GLOWSTONE("glowstone", "a faint glow", 0xFFD966, "minecraft:glowstone_dust"),
        REDSTONE("redstone", "mines faster", 0xB3170F, "minecraft:redstone"),
        PRISMARINE("prismarine", "mines faster underwater", 0x8FD3C3, "minecraft:prismarine_crystals"),
        NAUTILUS("nautilus shell", "quicker on land and in water", 0xE8DCC4, "minecraft:nautilus_shell"),
        SCUTE("scute", "unbreaking", 0x8E6B4F, "minecraft:armadillo_scute", "minecraft:turtle_scute"),
        OMINOUS("ominous bottle", "more damage to illagers", 0x1E2A2A, "minecraft:ominous_bottle"),
        SCULK_VEIN("sculk vein", "lifesteal", 0x0F4B5C, "minecraft:sculk_vein"),
        DIAMOND("diamond", "unbreaking", 0x4AEDD9, "minecraft:diamond"),
        EMERALD("emerald", "villagers ask less while you carry it", 0x17DD62, "minecraft:emerald"),
        GILDED_BLACKSTONE("gilded blackstone", "piglins leave you be", 0xE3B23C, "minecraft:gilded_blackstone"),
        CRYING_OBSIDIAN("crying obsidian", "much heavier blows, much slower swings", 0x1B0F2E, "minecraft:crying_obsidian"),
        OBSIDIAN("obsidian", "heavier blows, slower swings", 0x14101F, "minecraft:obsidian"),
        QUARTZ("nether quartz", "a little more damage", 0xEDE6DC, "minecraft:quartz"),
        FLINT("flint", "more damage", 0x3B3B3F, "minecraft:flint"),
        GUNPOWDER("gunpowder", "volatile: hits may burst; costs twice the toughness", 0x4A4A4A, "minecraft:gunpowder"),
        SPIDER_EYE("spider eye", "bane of arthropods", 0xB2242E, "minecraft:spider_eye", "minecraft:fermented_spider_eye"),
        SLIME("slime", "hits slow, and knock back less", 0x7DCB5F, "minecraft:slime_ball"),
        BONE("bone", "replanted crops may get a start", 0xF2F0E6, "minecraft:bone_meal", "minecraft:bone"),
        DRIPSTONE("pointed dripstone", "pierces armour", 0x8B6B4A, "minecraft:pointed_dripstone"),
        PHOSPHOPHYLLITE("phosphophyllite", "slowly mends itself", 0x7FE0B8, "wrought:phosphophyllite"),
        // Dark Torch's materials, beside Dark Torch only.
        WORLD_ESSENCE("world essence", "a flux: other additives cost less toughness", 0xC9C9D9, "darktorch:world_essence"),
        GROVE_ESSENCE("grove essence", "cuts wood faster", 0x6B4A2B, "darktorch:grove_essence"),
        TERRA_ESSENCE("terra essence", "digs soft materials faster", 0x7A5A3A, "darktorch:terra_essence"),
        UNIVERSAL_ESSENCE("universal essence", "a flux: other additives cost less toughness", 0xFFFFFF, "darktorch:universal_essence");

        public final String label, effect, key;
        /** Its colour in the metal's grain, for the visual pass. */
        public final int colour;
        private final String[] items;

        Additive(String label, String effect, int colour, String... items) {
            this.label = label;
            this.effect = effect;
            this.colour = colour;
            this.items = items;
            this.key = PREFIX + name().toLowerCase(Locale.ROOT);
        }

        boolean made(ItemStack s) {
            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
            for (String i : items) if (i.equals(id)) return true;
            return false;
        }
    }

    private static final Map<String, Additive> BY_KEY = new java.util.HashMap<>();

    static {
        for (Additive a : Additive.values()) BY_KEY.put(a.key, a);
    }

    public static boolean isKey(String element) {
        return element.startsWith(PREFIX);
    }

    /** Every additive's key in a composition. */
    public static java.util.Set<String> keys() {
        return java.util.Collections.unmodifiableSet(BY_KEY.keySet());
    }

    public static Additive byKey(String element) {
        return BY_KEY.get(element);
    }

    /** The additive an item is when it goes into a melt, or null. */
    public static Additive from(ItemStack s) {
        if (s.isEmpty() || s.has(Forge.METAL.get())) return null;
        for (Additive a : Additive.values()) if (a.made(s)) return a;
        return null;
    }

    /** What one of the item adds to a melt: a nugget's worth of the additive. */
    public static java.util.Optional<MetalSources.Charge> charge(ItemStack s) {
        Additive a = from(s);
        return a == null ? java.util.Optional.empty() : java.util.Optional.of(new MetalSources.Charge(Metal.cast(Map.of(a.key, 1.0), 0), 1, 0));
    }

    /** True for a piece that is nothing but additive: it has no melting point of its own and dissolves into a molten pool. */
    public static boolean only(Metal m) {
        if (m.composition().isEmpty()) return false;
        for (String k : m.composition().keySet()) if (!isKey(k)) return false;
        return true;
    }

    // ----- how much, and what it costs -----

    /** An additive's share of this metal (0 to 1). */
    public static double share(Metal m, Additive a) {
        return m == null ? 0 : m.share(a.key);
    }

    /** Strength from a share: 1 at one percent, about 3 at five and 5 at ten. Slightly diminishing, never capped. */
    public static double level(double share) {
        return share <= 0 ? 0 : Math.pow(100 * share, 0.7);
    }

    public static double level(Metal m, Additive a) {
        return level(share(m, a));
    }

    /** The level of an additive in the metal of this stack, if it is a forged tool; else 0. */
    public static double level(DataComponentGetter stack, Additive a) {
        Metal m = stack.get(Forge.METAL.get());
        return m == null ? 0 : level(m, a);
    }

    private static double held(LivingEntity holder, Additive a) {
        ItemStack held = holder.getMainHandItem();
        return held.getItem() instanceof ForgedToolItem ? level(held, a) : 0;
    }

    /** Most a flux takes off the toughness cost of the other additives. */
    public static final double FLUX_MAX = 0.75;

    /**
     * The inclusion fraction a metal's additives add up to, on top of its slag. Gunpowder counts double (its pores).
     * The essences that are fluxes count nothing themselves and cut the rest: 15% per level of each, to at most
     * {@link #FLUX_MAX}.
     */
    public static double inclusions(Map<String, Double> composition) {
        double f = 0, flux = 0;
        for (var e : composition.entrySet()) {
            if (!isKey(e.getKey())) continue;
            Additive a = byKey(e.getKey());
            if (a == Additive.WORLD_ESSENCE || a == Additive.UNIVERSAL_ESSENCE) flux += 0.15 * level(e.getValue());
            else f += e.getValue() * (a == Additive.GUNPOWDER ? 2 : 1);
        }
        return f * (1 - Math.min(FLUX_MAX, flux));
    }

    /** The additives in a metal, largest first. */
    public static List<Additive> in(Metal m) {
        List<Additive> out = new ArrayList<>();
        if (m != null) for (String k : m.composition().keySet()) if (isKey(k) && byKey(k) != null) out.add(byKey(k));
        return out;
    }

    // ----- the numbers, per level -----

    public static final double WARDEN = 1.5, ILLAGER = 1.5, ARTHROPOD = 1.25, FIRE = 0.5, QUARTZ = 0.25, FLINT = 0.4, OBSIDIAN = 0.6, CRYING = 1.0;
    public static final double OBSIDIAN_SLOW = 0.03, CRYING_SLOW = 0.05, KNOCKBACK = 0.1;
    public static final double FIRE_GUARD = 0.08, FIRE_GUARD_MAX = 0.8, PIERCE = 0.03, PIERCE_MAX = 0.6, LIFESTEAL = 0.02;
    public static final double EFFICIENCY = 0.08, WOOD = 0.1, SOFT = 0.1, SUBMERGED = 0.3, MOVE = 0.02, SWIM = 0.05;
    public static final double BURST_CHANCE = 0.05, BURST_CHANCE_MAX = 0.5, SLOW_TICKS = 20, GRIP = 0.2, FERTILIZE = 0.1, DISCOUNT = 0.05, DISCOUNT_MAX = 0.3;
    /** The share of netherite scrap at which the tool survives lava as well as fire (about an ingot in a nine-ingot pot). */
    public static final double LAVAPROOF = 0.10;
    /** Fortune and looting from lapis: a level per two additive levels, to at most three (fortune feeds Dominion's ore output). */
    public static final int FORTUNE_MAX = 3;
    /** Smite from silver and mending from gold scale with the metal's share of them, not an additive: full strength for the pure metal. */
    public static final double SMITE = 6, GOLD_MEND_PER_MINUTE = 2, PHOS_MEND_PER_MINUTE = 0.08;

    public static int fortune(Metal m) {
        return (int) Math.min(FORTUNE_MAX, Math.floor(level(m, Additive.LAPIS) / 2));
    }

    public static int unbreaking(Metal m) {
        return (int) Math.round(level(m, Additive.SCUTE) + level(m, Additive.DIAMOND));
    }

    /** Light a glowstone additive gives off (0 to 15). */
    public static int glow(Metal m) {
        return (int) Math.min(15, Math.round(3 * level(m, Additive.GLOWSTONE)));
    }

    /** Extra damage against the undead from the silver in the metal. */
    public static double smite(Metal m) {
        return m == null ? 0 : SMITE * Math.pow(m.share("ag"), 0.7);
    }

    /** Points of wear the metal mends by itself each minute: from its gold, and from phosphophyllite. */
    public static double mendPerMinute(Metal m) {
        return m == null ? 0 : GOLD_MEND_PER_MINUTE * Math.pow(m.share("au"), 0.7) + PHOS_MEND_PER_MINUTE * level(m, Additive.PHOSPHOPHYLLITE);
    }

    // ----- effects -----

    private static Metal struckWith(net.minecraft.world.damagesource.DamageSource source) {
        if (!(source.getDirectEntity() instanceof LivingEntity attacker) || source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) return null;
        ItemStack held = attacker.getMainHandItem();
        return held.getItem() instanceof ForgedToolItem ? held.get(Forge.METAL.get()) : null;
    }

    /** Who a hihiirokane blow set burning, until which tick, and how much harder its burns hurt them. */
    private static final Map<LivingEntity, double[]> KINDLED = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** How much harder burns hurt this creature now, from a hihiirokane blow that lit it (0 if none). */
    static double kindled(LivingEntity target) {
        double[] k = KINDLED.get(target);
        return k == null || k[0] < target.level().getGameTime() ? 0 : k[1];
    }

    /** Before armour: the bonuses against kinds of creature, fire damage, armour pierce; and the holder's own shelter from fire. */
    public static void onDamage(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) {
        LivingEntity target = event.getEntity();
        var source = event.getSource();
        if (source.is(net.minecraft.world.damagesource.DamageTypes.ON_FIRE)) { // the burns a hihiirokane blow lit hurt more
            double kindled = kindled(target);
            if (kindled > 0) event.setAmount((float) (event.getAmount() * (1 + kindled)));
        }
        if (source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE)) {
            double guard = held(target, Additive.BLAZE);
            if (guard > 0) event.setAmount((float) (event.getAmount() * (1 - Math.min(FIRE_GUARD_MAX, FIRE_GUARD * guard))));
        }
        Metal m = struckWith(source);
        if (m == null) return;
        var type = target.getType().builtInRegistryHolder();
        double bonus = FIRE * level(m, Additive.BLAZE);
        if (target instanceof net.minecraft.world.entity.monster.warden.Warden) bonus += WARDEN * level(m, Additive.ECHO_SHARD);
        if (type.is(EntityTypeTags.ILLAGER)) bonus += ILLAGER * level(m, Additive.OMINOUS);
        if (type.is(EntityTypeTags.SENSITIVE_TO_BANE_OF_ARTHROPODS)) bonus += ARTHROPOD * level(m, Additive.SPIDER_EYE);
        if (type.is(EntityTypeTags.SENSITIVE_TO_SMITE)) bonus += smite(m);
        if (bonus > 0) event.setAmount((float) (event.getAmount() + bonus));
        double pierce = Math.min(PIERCE_MAX, PIERCE * level(m, Additive.DRIPSTONE));
        if (pierce > 0) event.addReductionModifier(net.neoforged.neoforge.common.damagesource.DamageContainer.Reduction.ARMOR, (container, reduction) -> (float) (reduction * (1 - pierce)));
        double grip = Math.min(1, GRIP * level(m, Additive.SLIME));
        if (grip > 0) GRIPPED.put(target, new double[]{target.level().getGameTime(), 1 - grip});
    }

    /** Whom a slime-bearing blow struck, on which tick, and the share of its knockback that is left. */
    private static final Map<LivingEntity, double[]> GRIPPED = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    public static void onKnockback(net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent event) {
        double[] grip = GRIPPED.get(event.getEntity());
        if (grip != null && grip[0] == event.getEntity().level().getGameTime()) event.setStrength((float) (event.getStrength() * grip[1]));
    }

    /** After a blow has landed: lifesteal, the slime's slowing, and a volatile metal's burst. */
    public static void onHit(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post event) {
        Metal m = struckWith(event.getSource());
        if (m == null || event.getHealthDamage() <= 0) return;
        LivingEntity target = event.getEntity();
        LivingEntity attacker = (LivingEntity) event.getSource().getDirectEntity();
        if (target == attacker) return;
        double hihiiro = Fantasy.strength(m, Fantasy.HIHIIROKANE);
        if (hihiiro > 0) {
            if (attacker.getRandom().nextDouble() < Fantasy.HIHIIRO_IGNITE * hihiiro) target.igniteForSeconds(Fantasy.HIHIIRO_IGNITE_SECONDS);
            if (target.isOnFire()) KINDLED.put(target, new double[]{target.level().getGameTime() + Math.max(target.getRemainingFireTicks(), 20 * Fantasy.HIHIIRO_IGNITE_SECONDS),
                    Fantasy.HIHIIRO_BURN * hihiiro});
        }
        double steal = LIFESTEAL * level(m, Additive.SCULK_VEIN);
        if (steal > 0 && attacker.isAlive()) attacker.heal((float) (steal * event.getHealthDamage()));
        double slow = level(m, Additive.SLIME);
        if (slow > 0) target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, (int) Math.round(SLOW_TICKS * slow), 0), attacker);
        double volatile_ = level(m, Additive.GUNPOWDER);
        if (volatile_ > 0 && attacker.getRandom().nextDouble() < Math.min(BURST_CHANCE_MAX, BURST_CHANCE * volatile_))
            // a small blast with knockback and damage that breaks nothing and spares the holder, growing with the amount
            Gadgets.burst(attacker, target.position().add(0, target.getBbHeight() / 2, 0), (float) Math.min(3, 1 + 0.2 * volatile_), false);
    }

    /** Mining speed: redstone on everything, the essences on what they favour. */
    public static void onBreakSpeed(net.neoforged.neoforge.event.entity.player.PlayerEvent.BreakSpeed event) {
        ItemStack held = event.getEntity().getMainHandItem();
        Metal m = held.getItem() instanceof ForgedToolItem ? held.get(Forge.METAL.get()) : null;
        if (m == null) return;
        var state = event.getState();
        double speed = 1 + EFFICIENCY * level(m, Additive.REDSTONE);
        if (state.is(net.minecraft.tags.BlockTags.LOGS) || state.is(net.minecraft.tags.BlockTags.PLANKS) || state.is(net.minecraft.tags.BlockTags.LEAVES)
                || state.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_AXE)) speed *= 1 + WOOD * level(m, Additive.GROVE_ESSENCE);
        if (!state.is(net.minecraft.tags.BlockTags.NEEDS_STONE_TOOL) && !state.is(net.minecraft.tags.BlockTags.NEEDS_IRON_TOOL) && !state.is(net.minecraft.tags.BlockTags.NEEDS_DIAMOND_TOOL))
            speed *= 1 + SOFT * level(m, Additive.TERRA_ESSENCE);
        if (speed != 1) event.setNewSpeed((float) (event.getNewSpeed() * speed));
    }

    /** Lapis is fortune and looting; scutes and diamond are unbreaking. */
    public static void onEnchantmentLevel(net.neoforged.neoforge.event.enchanting.GetEnchantmentLevelEvent event) {
        Metal m = event.getStack().get(Forge.METAL.get());
        if (m == null || !(event.getStack().typeHolder().value() instanceof ForgedToolItem)) return; // an ingot or a bare head in the hand is not a tool
        int fortune = fortune(m), unbreaking = unbreaking(m);
        if (fortune > 0) for (var key : List.of(net.minecraft.world.item.enchantment.Enchantments.FORTUNE, net.minecraft.world.item.enchantment.Enchantments.LOOTING))
            if (event.isTargetting(key)) event.getHolder(key).ifPresent(h -> event.getEnchantments().set(h, event.getEnchantments().getLevel(h) + fortune));
        var key = net.minecraft.world.item.enchantment.Enchantments.UNBREAKING;
        if (unbreaking > 0 && event.isTargetting(key)) event.getHolder(key).ifPresent(h -> event.getEnchantments().set(h, event.getEnchantments().getLevel(h) + unbreaking));
    }

    /** Gilded blackstone, any amount: piglins (not brutes) don't turn on the holder unless struck. */
    public static void onTarget(net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent event) {
        LivingEntity target = event.getNewAboutToBeSetTarget();
        if (target == null || !(event.getEntity() instanceof net.minecraft.world.entity.monster.piglin.Piglin piglin)) return;
        if (piglin.getLastHurtByMob() != target && held(target, Additive.GILDED_BLACKSTONE) > 0) event.setCanceled(true);
    }

    /**
     * Self-mending, from gold in the metal or phosphophyllite: it works wherever the tool is carried, since a repair
     * that only ran in the hand would never be seen. Called once a second from the tool's inventory tick.
     */
    static void mend(ItemStack tool, ServerLevel level) {
        if (!tool.isDamaged()) return;
        double perSecond = mendPerMinute(tool.get(Forge.METAL.get())) / 60;
        if (perSecond <= 0) return;
        int whole = (int) perSecond;
        if (level.getRandom().nextDouble() < perSecond - whole) whole++;
        if (whole > 0) tool.setDamageValue(Math.max(0, tool.getDamageValue() - whole));
    }

    /** The bone additive: a crop just replanted may be given a start, as a pinch of bone meal would. */
    static void fertilize(ServerLevel level, net.minecraft.core.BlockPos pos, ItemStack tool) {
        double chance = FERTILIZE * level(tool, Additive.BONE);
        if (chance <= 0 || level.getRandom().nextDouble() >= chance) return;
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof net.minecraft.world.level.block.BonemealableBlock crop && crop.isValidBonemealTarget(level, pos, state, net.minecraft.world.level.block.BonemealSource.INTERACTION)) {
            crop.performBonemeal(level, level.getRandom(), pos, state, net.minecraft.world.level.block.BonemealSource.INTERACTION);
            level.levelEvent(net.minecraft.world.level.block.LevelEvent.PARTICLES_AND_SOUND_PLANT_GROWTH, pos, 15);
        }
    }

    /** The best emerald discount among the forged tools a player carries (it works from the pack, not only the hand). */
    public static double discount(Player player) {
        double best = 0;
        var pack = player.getInventory();
        for (int i = 0; i < pack.getContainerSize(); i++) {
            ItemStack s = pack.getItem(i);
            if (s.getItem() instanceof ForgedToolItem) best = Math.max(best, level(s, Additive.EMERALD));
        }
        return Math.min(DISCOUNT_MAX, DISCOUNT * best);
    }

    /** Whom each player last went to trade with, and which merchant menu has already had its discount. */
    private static final Map<Player, net.minecraft.world.entity.npc.villager.AbstractVillager> MET = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static final Map<Player, Integer> DISCOUNTED = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    public static void onMeetMerchant(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract event) {
        if (event.getTarget() instanceof net.minecraft.world.entity.npc.villager.AbstractVillager merchant && !event.getLevel().isClientSide()) MET.put(event.getEntity(), merchant);
    }

    /**
     * The emerald additive: when a trading screen opens, each price drops by the discount (at least one emerald stays),
     * the same way a hero of the village is charged less. A villager clears these again when trading stops; for any other
     * merchant it is done here.
     */
    public static void onPlayerTick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!(player.containerMenu instanceof net.minecraft.world.inventory.MerchantMenu menu)) {
            if (DISCOUNTED.remove(player) != null && MET.get(player) instanceof net.minecraft.world.entity.npc.villager.AbstractVillager left
                    && !(left instanceof net.minecraft.world.entity.npc.villager.Villager) && left.getTradingPlayer() == null)
                for (var offer : left.getOffers()) offer.resetSpecialPriceDiff(); // only a villager clears these itself
            return;
        }
        Integer done = DISCOUNTED.get(player);
        if (done != null && done == menu.containerId) return;
        DISCOUNTED.put(player, menu.containerId);
        double discount = discount(player);
        var merchant = MET.get(player);
        if (discount <= 0 || merchant == null || merchant.getTradingPlayer() != player) return;
        var offers = merchant.getOffers();
        // a villager wipes its special prices when trading starts and stops; a wandering trader never does, so the
        // discount would pile up every time the screen was opened
        if (!(merchant instanceof net.minecraft.world.entity.npc.villager.Villager)) for (var offer : offers) offer.resetSpecialPriceDiff();
        for (var offer : offers) offer.addToSpecialPriceDiff(-(int) Math.floor(discount * offer.getBaseCostA().getCount()));
        int level = merchant instanceof net.minecraft.world.entity.npc.villager.Villager villager ? villager.getVillagerData().level() : 1;
        player.sendMerchantOffers(menu.containerId, offers, level, merchant.getVillagerXp(), merchant.showProgressBar(), merchant.canRestock());
    }

    /** Tooltip lines for a metal's additives. */
    public static List<String> describe(Metal m) {
        List<String> out = new ArrayList<>();
        for (Additive a : in(m)) out.add(a == Additive.AMETHYST ? a.effect : capital(a.label) + ": " + a.effect);
        if (m != null && smite(m) >= 0.5) out.add("Silver: smite");
        if (m != null && m.share("au") >= 0.01) out.add("Gold: slowly mends itself");
        return out;
    }

    private static String capital(String s) {
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
