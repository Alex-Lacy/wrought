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
 * <p>Inlays are set at the setting bench ({@link SettingMenu}), each in the slot the player picks, and come out only
 * under a punch there, one at a time, destroyed. A nether star (Subaru) takes a head slot and opens two floating ones.
 */
public final class Inlays {
    private Inlays() {}

    /** The sheet's "Gem/strip" column: a strip along the edge or blade, or a gem slot (a gem needn't be round). */
    public enum Style { STRIP, GEM }

    /** Head slots a tool can have at most, floating slots each star opens, and every position there is. */
    public static final int HEAD_SLOTS = 4, PER_STAR = 2, POSITIONS = HEAD_SLOTS + HEAD_SLOTS * PER_STAR;

    public enum Inlay {
        /** Swift sneak: sneaking is nearly as fast as walking. */
        ECHO_SHARD("echo shard", "swift sneak", Style.STRIP, 0x0E3B43, 0x29DFEB, "minecraft:echo_shard"),
        /** A slight damage bonus (+1). */
        NETHER_QUARTZ("nether quartz", "+1 damage", Style.STRIP, 0xEDE6DC, 0xC9B8A6, "minecraft:quartz"),
        /** No mining slowdown underwater, and impaling: 2.5 more damage to creatures of the sea. */
        PRISMARINE_CRYSTALS("prismarine crystals", "digs underwater as fast as on land; impaling", Style.STRIP, 0x8FD3C3, 0xD9F7EE, "minecraft:prismarine_crystals"),
        /** One mining level higher, and a flat 250 uses that doesn't depend on the metal. */
        DIAMOND("diamond", "mines a level higher, +250 uses", Style.STRIP, 0x4AEDD9, 0xFFFFFF, "minecraft:diamond"),
        /** A chance of wither on a hit. */
        WITHER_ROSE("wither rose", "hits may wither", Style.GEM, 0x1A1A1A, 0x6B0F1A, "minecraft:wither_rose"),
        /** Fire aspect. */
        BLAZE_ROD("blaze rod", "fire aspect", Style.STRIP, 0xFFB627, 0xFF6B1A, "minecraft:blaze_rod"),
        /** Poison on a hit. */
        SPIDER_EYE("spider eye", "hits poison", Style.GEM, 0xB2242E, 0xF05A64, "minecraft:spider_eye", "minecraft:fermented_spider_eye"),
        /** A moderate damage bonus (+2) at the cost of a fifth of the tool's life. */
        FLINT("flint", "+2 damage, wears a fifth faster", Style.STRIP, 0x3B3B3F, 0x6E6E73, "minecraft:flint"),
        /** Flat armour pierce, as Breach. */
        POINTED_DRIPSTONE("pointed dripstone", "pierces armour", Style.STRIP, 0x8B6B4A, 0xB89670, "minecraft:pointed_dripstone"),
        /** The tool can't be destroyed by fire, lava or explosions. */
        OBSIDIAN("obsidian", "the tool survives fire, lava and explosions", Style.STRIP, 0x14101F, 0x4A3A6B, "minecraft:obsidian"),
        /** Monsters killed with it sometimes drop an emerald. */
        EMERALD("emerald", "monsters may drop an emerald", Style.GEM, 0x17DD62, 0x0B8A3A, "minecraft:emerald"),
        /** A little of each blow comes back as health, and a burst on a kill. */
        SCULK_CATALYST("sculk catalyst", "lifesteal, more on a kill", Style.GEM, 0xE8E4D0, 0x18C9D8, "minecraft:sculk_catalyst"),
        /** Chimes when ore or crystal is within three blocks. */
        AMETHYST_SHARD("amethyst shard", "chimes near ore and crystal. \"Wants to do so many things.\"", Style.GEM, 0x9A5CC6, 0xD7B3F5, "minecraft:amethyst_shard"),
        /** Whatever it hits blinks away. */
        ENDER_PEARL("ender pearl", "what it hits blinks away", Style.GEM, 0x0D3D35, 0x2FD1A9, "minecraft:ender_pearl"),
        /** The weapon is sticky and holds on: its hits knock nothing back. */
        SLIME_BALL("slime ball", "hits deal no knockback", Style.GEM, 0x7DCB5F, 0xB5F09A, "minecraft:slime_ball"),
        /** In the main hand it saves its holder from dying, as a totem does, and cracks. */
        TOTEM_OF_UNDYING("totem of undying", "saves you from death once, then cracks", Style.GEM, 0xF2C94C, 0x3FBF5F, "minecraft:totem_of_undying"),
        /** A spent totem: it does nothing until it is punched out. It shows as a totem, but {@link #from} never makes one (the whole totem comes first). */
        CRACKED_TOTEM("cracked totem", "spent; punch it out", Style.GEM, 0xF2C94C, 0x3FBF5F, "minecraft:totem_of_undying"),
        /** Water breathing while held. */
        HEART_OF_THE_SEA("heart of the sea", "water breathing, and glows underwater", Style.GEM, 0x2A6FDB, 0xF4D35E, "minecraft:heart_of_the_sea"),
        /** Nacre: a chance that a hit lifts its target off the ground. */
        SHULKER_SHELL("nacre", "hits may levitate", Style.STRIP, 0x9B6FB5, 0xE0B8E8, "minecraft:shulker_shell"),
        /** A flat two levels of fortune and looting. */
        LAPIS_LAZULI("lapis lazuli", "fortune and looting +2", Style.STRIP, 0x1F3FBF, 0xE8C547, "minecraft:lapis_lazuli"),
        /** Piglin brutes leave the holder alone unless struck. */
        GILDED_BLACKSTONE("gilded blackstone", "piglin brutes leave you be", Style.STRIP, 0x2A2528, 0xE3B23C, "minecraft:gilded_blackstone"),
        /** The tool stays with its owner through death. */
        CRYING_OBSIDIAN("crying obsidian", "kept when you die", Style.STRIP, 0x1B0F2E, 0xA23BFF, "minecraft:crying_obsidian"),
        /** Now and then a burst of mining speed; a hit may leave its target open to the next one at once. */
        REDSTONE("redstone", "bursts of mining speed; hits may skip the hit delay", Style.STRIP, 0xB3170F, 0xFF3B2F, "minecraft:redstone"),
        /** Illagers near the holder lose their nerve and run. */
        OMINOUS_BOTTLE("ominous bottle", "illagers fear you", Style.GEM, 0x1E2A2A, 0x2E8B7A, "minecraft:ominous_bottle"),
        /** Shrieks, for the holder, when a monster is near. */
        SHRIEKER("sculk shrieker", "shrieks when a monster is near", Style.GEM, 0x0F4B5C, 0x3FF2FF, "minecraft:sculk_shrieker", "minecraft:sculk_sensor"),
        /** The same warning without the noise. */
        MUTED_SHRIEKER("muted shrieker", "pulses when a monster is near", Style.GEM, 0x0F4B5C, 0x9A9A9A, "wrought:muted_shrieker"),
        /** Silk touch. */
        FEATHER_CHARM("feather charm", "silk touch", Style.GEM, 0xF4F1EA, 0x9AA8C9, "wrought:feather_charm"),
        /** Crops it harvests are replanted from their own seed. */
        FERTILIZER_CHARM("fertilizer charm", "replants the crops it cuts", Style.STRIP, 0xA77B4F, 0xF2F0E6, "wrought:fertilizer_charm"),
        /** A hit spends up to five gunpowder from the pack; the target bursts once for each, two seconds on. It wears out. */
        GUNPOWDER_INJECTOR("gunpowder injector", "hits inject gunpowder, which bursts", Style.GEM, 0x8A8A8A, 0x4A4A4A, "wrought:gunpowder_injector"),
        WHITE_GLOW_GEM("white glow gem", "lights the way", Style.GEM, 0xF9FFFE, 0xFFFFFF, "wrought:white_glow_gem"),
        ORANGE_GLOW_GEM("orange glow gem", "lights the way", Style.GEM, 0xF9801D, 0xFFFFFF, "wrought:orange_glow_gem"),
        MAGENTA_GLOW_GEM("magenta glow gem", "lights the way", Style.GEM, 0xC74EBD, 0xFFFFFF, "wrought:magenta_glow_gem"),
        LIGHT_BLUE_GLOW_GEM("light blue glow gem", "lights the way", Style.GEM, 0x3AB3DA, 0xFFFFFF, "wrought:light_blue_glow_gem"),
        YELLOW_GLOW_GEM("yellow glow gem", "lights the way", Style.GEM, 0xFED83D, 0xFFFFFF, "wrought:yellow_glow_gem"),
        LIME_GLOW_GEM("lime glow gem", "lights the way", Style.GEM, 0x80C71F, 0xFFFFFF, "wrought:lime_glow_gem"),
        PINK_GLOW_GEM("pink glow gem", "lights the way", Style.GEM, 0xF38BAA, 0xFFFFFF, "wrought:pink_glow_gem"),
        GRAY_GLOW_GEM("gray glow gem", "lights the way", Style.GEM, 0x474F52, 0xFFFFFF, "wrought:gray_glow_gem"),
        LIGHT_GRAY_GLOW_GEM("light gray glow gem", "lights the way", Style.GEM, 0x9D9D97, 0xFFFFFF, "wrought:light_gray_glow_gem"),
        CYAN_GLOW_GEM("cyan glow gem", "lights the way", Style.GEM, 0x169C9C, 0xFFFFFF, "wrought:cyan_glow_gem"),
        PURPLE_GLOW_GEM("purple glow gem", "lights the way", Style.GEM, 0x8932B8, 0xFFFFFF, "wrought:purple_glow_gem"),
        BLUE_GLOW_GEM("blue glow gem", "lights the way", Style.GEM, 0x3C44AA, 0xFFFFFF, "wrought:blue_glow_gem"),
        BROWN_GLOW_GEM("brown glow gem", "lights the way", Style.GEM, 0x835432, 0xFFFFFF, "wrought:brown_glow_gem"),
        GREEN_GLOW_GEM("green glow gem", "lights the way", Style.GEM, 0x5E7C16, 0xFFFFFF, "wrought:green_glow_gem"),
        RED_GLOW_GEM("red glow gem", "lights the way", Style.GEM, 0xB02E26, 0xFFFFFF, "wrought:red_glow_gem"),
        BLACK_GLOW_GEM("black glow gem", "lights the way", Style.GEM, 0x1D1D21, 0xFFFFFF, "wrought:black_glow_gem"),
        /** Mending, as the enchantment. */
        PHOSPHOPHYLLITE("phosphophyllite", "mending", Style.GEM, 0x7FE0B8, 0xCFF7E5, "wrought:phosphophyllite"),
        /**
         * In the cold: a large damage boost, faster mining, frost on a hit and frost walking. Anywhere warmer it is
         * melted and does nothing, until it is back in the cold. In the Nether it boils out of the tool for good.
         */
        ANTARCTICITE("antarcticite", "in the cold: +4 damage, faster mining, frost; melted elsewhere", Style.GEM, 0xCFF3FF, 0x7FC8E8, "wrought:antarcticite"),
        /** Mines the overworld's bedrock floor, for no drop: about 30 seconds a block with a pickaxe, ages with anything else. Only a worthy tool takes it (see {@link Bedrock#worthy}). */
        BEDROCK_CHARM("bedrock charm", "mines the bedrock floor", Style.GEM, 0x2B2B2B, 0xBDBDBD, "wrought:bedrock_charm"),
        // The rest are made of Dark Torch's materials, and only exist beside it.
        /** Blindness on a hit. */
        DARKNESS_MATTER("darkness matter", "hits blind", Style.STRIP, 0x050508, 0x2B1E3F, "darktorch:darkness_matter"),
        /** Faster through wood and leaves. */
        GROVE_ESSENCE("grove essence", "cuts wood faster", Style.STRIP, 0x6B4A2B, 0x5FAE3D, "darktorch:grove_essence"),
        /** Faster through anything a wooden tool could mine. */
        TERRA_ESSENCE("terra essence", "digs soft materials faster", Style.STRIP, 0x7A5A3A, 0x9C9C9C, "darktorch:terra_essence"),
        /** Mending, half again as strong as the enchantment. */
        UNIVERSAL_ESSENCE("universal essence", "strong mending", Style.GEM, 0xFFFFFF, 0xFF66CC, "darktorch:universal_essence"),
        /** Monsters close by catch fire; hits burn and deal fire damage. */
        MICRO_SUN("micro sun", "burns monsters near you; fire aspect, +2 fire damage", Style.GEM, 0xFFF6C2, 0xFFB000, "darktorch:micro_sun"),
        /** Darkness on a hit. */
        SINGULARITY("singularity", "hits bring darkness", Style.GEM, 0x000000, 0x4B2A7A, "darktorch:darkness_singularity"),
        /** A deeper darkness on a hit: nothing to be seen through it. */
        CORRUPT_SINGULARITY("corrupt singularity", "hits bring absolute darkness", Style.GEM, 0x000000, 0x7A0F1F, "darktorch:corrupted_singularity"),
        /** Riptide, on the tool ability key: hold and let go, in water or rain. */
        NAUTILUS_SHELL("nautilus shell", "ability key: riptide", Style.STRIP, 0xE8DCC4, 0x9C6B4E, "minecraft:nautilus_shell"),
        /** On the tool ability key: everything alive nearby shows through walls for a few seconds. */
        EYE_OF_ENDER("eye of ender", "ability key: reveal what lives nearby", Style.GEM, 0x3E8E41, 0xE6D96B, "minecraft:ender_eye"),
        // The Pleiades: a nether star worked with one more thing. Each takes a head slot, as Subaru does, and opens none.
        MAIA("Maia", "faster on your feet and with the blade", Style.GEM, 0xBFE6FF, 0xFFFFFF, "wrought:maia_star"),
        ELECTRA("Electra", "lightning on a hit", Style.GEM, 0xFFF23A, 0x7AD7FF, "wrought:electra_star"),
        STEROPE("Sterope", "hits and mined blocks explode", Style.GEM, 0xFF4A1C, 0xFFD0A0, "wrought:sterope_star"),
        ALCYONE("Alcyone", "slow healing", Style.GEM, 0xFFC7D9, 0xFFFFFF, "wrought:alcyone_star"),
        CELAENO("Celaeno", "ability key: bind what you look at", Style.GEM, 0xD9D4CC, 0xFF8A1F, "wrought:celaeno_star"),
        TAYGETA("Taygeta", "a chance to dodge; a little fortune and luck", Style.GEM, 0x7BD88F, 0xF2C94C, "wrought:taygeta_star"),
        MEROPE("Merope", "unseen by mobs and players while crouched on the ground", Style.GEM, 0xE6E6F0, 0xFFFFFF, "wrought:merope_star"),
        ATLAS("Atlas", "no explosion harms you, nothing knocks you back", Style.GEM, 0x3A1E5C, 0x6B4A9C, "wrought:atlas_star"),
        PLEIONE("Pleione", "water breathing and fast swimming", Style.GEM, 0x2A8BDB, 0xBFE6FF, "wrought:pleione_star"),
        /** Subaru: takes a head slot and opens two floating slots, which orbit the head like stars. Several may be set, one per head slot. */
        NETHER_STAR("nether star", "Subaru: two floating slots", Style.GEM, 0xFFFFFF, 0xE8F0FF, "minecraft:nether_star");

        public final String label, effect;
        /**
         * How it shows on the tool, from the ideas sheet's Gem/strip and Color columns: its shape in a head slot, its
         * main colour and its accent. In a floating slot every inlay is a glowing orb of its main colour. Nothing draws
         * these yet; they are here for the visual pass.
         */
        public final Style style;
        public final int colour, accent;
        /** Item ids, so another mod's items can be named without that mod being there. The first is the one shown. */
        private final String[] items;
        /** The name it is stored under. Kept, not worked out: inlays are read on every swing, hit and tick. */
        private final String id;

        Inlay(String label, String effect, Style style, int colour, int accent, String... items) {
            this.label = label;
            this.effect = effect;
            this.style = style;
            this.colour = colour;
            this.accent = accent;
            this.items = items;
            this.id = name().toLowerCase(Locale.ROOT);
        }

        /** Whether its item exists here: an inlay of another mod's material is only there when that mod is. */
        public boolean present() {
            return net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(net.minecraft.resources.Identifier.parse(items[0]));
        }

        /** The item shown for it (air if the mod that owns it isn't loaded). */
        public Item item() {
            return net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(items[0]));
        }

        public boolean made(ItemStack s) {
            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
            for (String i : items) if (i.equals(id)) return true;
            return false;
        }

        /** A nether star, plain or worked: it only goes in a head slot. */
        public boolean star() {
            return this == NETHER_STAR || items[0].endsWith("_star");
        }

        /** Answers the tool ability key. A tool holds one of these at most. */
        public boolean active() {
            return this == NAUTILUS_SHELL || this == EYE_OF_ENDER || this == CELAENO;
        }

        /** A glow gem of any colour. */
        public boolean glows() {
            return name().endsWith("_GLOW_GEM");
        }

        public String id() {
            return id;
        }

        /** The inlay stored under this id, or null. */
        public static Inlay byId(String id) {
            return BY_ID.get(id);
        }

        private static final java.util.Map<String, Inlay> BY_ID = new java.util.HashMap<>();

        static {
            for (Inlay i : values()) BY_ID.put(i.id, i);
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

    /** What is in each position: head slots 0 to 3, then the two floating slots of the star in head slot 0, of slot 1, and so on. Null where empty. */
    public static Inlay[] positions(net.minecraft.core.component.DataComponentGetter piece) {
        Inlay[] out = new Inlay[POSITIONS];
        List<String> ids = piece.getOrDefault(Forge.INLAYS.get(), List.<String>of());
        for (int p = 0; p < Math.min(ids.size(), POSITIONS); p++) out[p] = Inlay.byId(ids.get(p));
        return out;
    }

    private static void store(ItemStack piece, Inlay[] positions) {
        int last = POSITIONS;
        while (last > 0 && positions[last - 1] == null) last--;
        if (last == 0) {
            piece.remove(Forge.INLAYS.get());
            return;
        }
        List<String> ids = new ArrayList<>();
        for (int p = 0; p < last; p++) ids.add(positions[p] == null ? "" : positions[p].id());
        piece.set(Forge.INLAYS.get(), List.copyOf(ids));
    }

    /** The inlays set in a head or tool. */
    public static List<Inlay> of(net.minecraft.core.component.DataComponentGetter piece) {
        List<Inlay> out = new ArrayList<>();
        for (Inlay i : positions(piece)) if (i != null) out.add(i);
        return out;
    }

    public static int count(net.minecraft.core.component.DataComponentGetter piece, Inlay inlay) {
        if (!piece.has(Forge.INLAYS.get())) return 0;
        int n = 0;
        for (Inlay i : positions(piece)) if (i == inlay) n++;
        return n;
    }

    /** The type of a head or finished tool, or null for anything else. */
    public static ToolType typeOf(ItemStack piece) {
        if (piece.getItem() instanceof ForgedToolItem tool) return tool.type();
        return piece.getItem() instanceof PartItem part ? part.type() : null;
    }

    /** The head slot whose star opens floating position {@code position}. */
    public static int starOf(int position) {
        return (position - HEAD_SLOTS) / PER_STAR;
    }

    /** Whether the piece has this position at all: a head slot its size gives, or a floating slot under a star. */
    public static boolean usable(ItemStack piece, int position) {
        ToolType type = typeOf(piece);
        if (type == null || position < 0 || position >= POSITIONS) return false;
        if (position < HEAD_SLOTS) return position < slots(type);
        return starOf(position) < slots(type) && positions(piece)[starOf(position)] == Inlay.NETHER_STAR;
    }

    /** Free positions: head slots, and floating slots under the stars already set. */
    public static int free(ItemStack piece) {
        Inlay[] now = positions(piece);
        int free = 0;
        for (int p = 0; p < POSITIONS; p++) if (now[p] == null && usable(piece, p)) free++;
        return free;
    }

    /**
     * Whether {@code inlay} may go in {@code position}: the position exists and is empty; a star takes a head slot
     * (floating slots hold no stars, plain or worked); anything else goes in a tool only once, since most are one-off
     * abilities; and a tool holds one inlay for the ability key at most.
     */
    public static boolean canSet(ItemStack piece, int position, Inlay inlay) {
        if (!inlay.present() || !usable(piece, position) || positions(piece)[position] != null) return false;
        if (inlay.star() && position >= HEAD_SLOTS) return false;
        if (inlay.active()) for (Inlay set : of(piece)) if (set.active()) return false;
        return inlay == Inlay.NETHER_STAR || count(piece, inlay) == 0;
    }

    /** Sets an inlay in a chosen position of a head or a finished tool's head. */
    public static boolean set(ItemStack piece, int position, Inlay inlay) {
        if (!canSet(piece, position, inlay)) return false;
        Inlay[] now = positions(piece);
        now[position] = inlay;
        store(piece, now);
        if (inlay == Inlay.GUNPOWDER_INJECTOR) piece.set(Forge.INJECTOR_USES.get(), Gadgets.rollInjector(java.util.concurrent.ThreadLocalRandom.current().nextDouble()));
        refresh(piece);
        return true;
    }

    /**
     * The vanilla anvil can rename a forged tool and nothing else: no repairing it with another tool (a copper blade
     * would mend a mithril one) and no enchanted books.
     */
    public static void onAnvil(net.neoforged.neoforge.event.AnvilUpdateEvent event) {
        if (event.getLeft().getItem() instanceof ForgedToolItem && !event.getRight().isEmpty()) event.setCanceled(true);
    }

    /** Punches one inlay out; it is destroyed. A star takes whatever floats under it along. Returns what was removed. */
    public static List<Inlay> remove(ItemStack piece, int position) {
        Inlay[] now = positions(piece);
        List<Inlay> gone = new ArrayList<>();
        if (position < 0 || position >= POSITIONS || now[position] == null) return gone;
        gone.add(now[position]);
        if (now[position] == Inlay.NETHER_STAR)
            for (int f = HEAD_SLOTS + position * PER_STAR; f < HEAD_SLOTS + (position + 1) * PER_STAR; f++) {
                if (now[f] != null) gone.add(now[f]);
                now[f] = null;
            }
        now[position] = null;
        store(piece, now);
        if (gone.contains(Inlay.GUNPOWDER_INJECTOR)) piece.remove(Forge.INJECTOR_USES.get());
        refresh(piece);
        return gone;
    }

    /** Puts an inlay in a position with no questions asked: for the tests, which run without the mods some inlays' items come from. */
    static void force(ItemStack piece, int position, Inlay inlay) {
        Inlay[] now = positions(piece);
        now[position] = inlay;
        store(piece, now);
        refresh(piece);
    }

    /** Sets an inlay in the first position that takes it. */
    public static boolean fit(ItemStack piece, Inlay inlay) {
        for (int p = 0; p < POSITIONS; p++) if (canSet(piece, p, inlay)) return set(piece, p, inlay);
        return false;
    }

    /** Works a finished tool's stats out again after its inlays change. */
    static void refresh(ItemStack piece) {
        Metal m = piece.get(Forge.METAL.get());
        if (piece.getItem() instanceof ForgedToolItem tool && m != null) {
            Heat heat = piece.get(Forge.HEAT.get());
            Forge.finishTool(piece, tool.type(), m, piece.getOrDefault(Forge.HANDLE.get(), "oak"), null);
            if (heat != null) piece.set(Forge.HEAT.get(), heat);
        }
    }

    /** Damage an impaling tool adds against creatures of the sea, as one level of the enchantment. */
    public static final float IMPALING = 2.5f;

    /** The holder's inlays when {@code source} is a blow struck directly with a forged tool in the main hand; otherwise none. */
    private static List<Inlay> struckWith(net.minecraft.world.damagesource.DamageSource source) {
        // an explosion a holder set off (an injector's, Sterope's) names them as its source, but it is not a blow with the tool
        if (!(source.getDirectEntity() instanceof LivingEntity attacker) || source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) return List.of();
        ItemStack held = attacker.getMainHandItem();
        return held.getItem() instanceof ForgedToolItem ? of(held) : List.of();
    }

    /** Before armour: impaling (prismarine crystals) and armour pierce (pointed dripstone). */
    public static void onDamage(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) {
        List<Inlay> inlays = struckWith(event.getSource());
        if (inlays.isEmpty()) return;
        if (inlays.contains(Inlay.PRISMARINE_CRYSTALS) && event.getEntity().getType().builtInRegistryHolder().is(net.minecraft.tags.EntityTypeTags.SENSITIVE_TO_IMPALING))
            event.setAmount(event.getAmount() + IMPALING);
        if (inlays.contains(Inlay.ELECTRA)) Gadgets.strike(event.getEntity());
        if (inlays.contains(Inlay.MICRO_SUN)) event.setAmount(event.getAmount() + SUN_DAMAGE);
        if (inlays.contains(Inlay.ANTARCTICITE) && cold(event.getSource().getDirectEntity())) {
            event.setAmount(event.getAmount() + FROZEN_DAMAGE);
            LivingEntity struck = event.getEntity();
            struck.setTicksFrozen(Math.min(struck.getTicksRequiredToFreeze() + 60, struck.getTicksFrozen() + 80));
        }
        if (inlays.contains(Inlay.REDSTONE) && event.getEntity().getRandom().nextFloat() < OPEN_CHANCE) event.getContainer().setPostAttackInvulnerabilityTicks(0);
        if (inlays.contains(Inlay.SLIME_BALL)) GRABBED.put(event.getEntity(), event.getEntity().level().getGameTime());
        if (inlays.contains(Inlay.POINTED_DRIPSTONE))
            event.addReductionModifier(net.neoforged.neoforge.common.damagesource.DamageContainer.Reduction.ARMOR, (container, reduction) -> reduction * (1 - PIERCE));
    }

    /** Who a slime-inlaid weapon struck, and on which tick: the knockback of that blow is dropped. */
    private static final java.util.Map<LivingEntity, Long> GRABBED = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** Slime ball: the blow that just landed knocks nothing back. */
    public static void onKnockback(net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent event) {
        Long tick = GRABBED.get(event.getEntity());
        if (tick != null && tick == event.getEntity().level().getGameTime()) event.setCanceled(true);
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
        if (inlays.contains(Inlay.BLAZE_ROD) || inlays.contains(Inlay.MICRO_SUN)) target.igniteForSeconds(4);
        if (inlays.contains(Inlay.DARKNESS_MATTER))
            target.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.BLINDNESS, 80, 0), attacker);
        if (inlays.contains(Inlay.SINGULARITY) || inlays.contains(Inlay.CORRUPT_SINGULARITY))
            target.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DARKNESS, 120, 0), attacker);
        if (inlays.contains(Inlay.CORRUPT_SINGULARITY))
            target.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.BLINDNESS, 120, 0), attacker);
        if (inlays.contains(Inlay.SCULK_CATALYST) && attacker.isAlive()) attacker.heal(LIFESTEAL * event.getHealthDamage());
        if (inlays.contains(Inlay.ENDER_PEARL) && target.isAlive()) blink(target);
        if (inlays.contains(Inlay.GUNPOWDER_INJECTOR)) Gadgets.inject(attacker, target);
        if (inlays.contains(Inlay.STEROPE)) Gadgets.burst(attacker, target.position().add(0, target.getBbHeight() / 2, 0), false);
        if (inlays.contains(Inlay.SHULKER_SHELL) && target.getRandom().nextFloat() < LEVITATE_CHANCE)
            target.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.LEVITATION, 40, 0), attacker);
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

    /** Chance a redstone-inlaid hit leaves its target open to the next blow at once, and that a block it breaks sets off a burst of haste. */
    public static final float OPEN_CHANCE = 0.25f, BURST_CHANCE = 0.08f;
    /** Damage a micro sun adds, and antarcticite while frozen; how much faster antarcticite and the essences mine. */
    public static final float SUN_DAMAGE = 2f, FROZEN_DAMAGE = 4f, FROZEN_SPEED = 1.5f, ESSENCE_SPEED = 1.6f;
    /** How far a micro sun sets monsters alight, in blocks. */
    public static final double SUN_RANGE = 3;
    /** Durability a universal essence mends per point of experience on top of mending's two. */
    public static final int EXTRA_MENDING = 1;

    /** Whether antarcticite is frozen where this entity stands: cold biomes, high mountain air and the End. */
    public static boolean cold(net.minecraft.world.entity.Entity holder) {
        if (holder == null || !(holder.level() instanceof net.minecraft.server.level.ServerLevel level)) return false;
        if (level.dimension() == net.minecraft.world.level.Level.END) return true;
        return io.github.alexlacy.wrought.spike.Antarcticite.climate(level, holder.blockPosition()) == io.github.alexlacy.wrought.spike.Antarcticite.Climate.COLD;
    }

    /** Antarcticite in a tool boils out in the Nether, wherever the tool is carried. Returns whether it did. */
    public static boolean boilOut(ItemStack tool, net.minecraft.world.entity.Entity owner) {
        if (owner.level().dimension() != net.minecraft.world.level.Level.NETHER || !tool.has(Forge.INLAYS.get())) return false;
        Inlay[] now = positions(tool);
        boolean boiled = false;
        for (int p = 0; p < POSITIONS; p++) if (now[p] == Inlay.ANTARCTICITE) boiled |= !remove(tool, p).isEmpty();
        if (boiled && owner.level() instanceof net.minecraft.server.level.ServerLevel level) {
            level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH, net.minecraft.sounds.SoundSource.PLAYERS, 0.6f, 1.6f);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, owner.getX(), owner.getY() + 0.5, owner.getZ(), 8, 0.2, 0.2, 0.2, 0.02);
        }
        return boiled;
    }

    /** Mining speed: the essences on what they favour, and frozen antarcticite on everything. */
    public static void onBreakSpeed(net.neoforged.neoforge.event.entity.player.PlayerEvent.BreakSpeed event) {
        ItemStack held = event.getEntity().getMainHandItem();
        if (!(held.getItem() instanceof ForgedToolItem) || !held.has(Forge.INLAYS.get())) return;
        List<Inlay> inlays = of(held);
        var state = event.getState();
        float speed = event.getNewSpeed();
        if (inlays.contains(Inlay.GROVE_ESSENCE) && (state.is(net.minecraft.tags.BlockTags.LOGS) || state.is(net.minecraft.tags.BlockTags.PLANKS)
                || state.is(net.minecraft.tags.BlockTags.LEAVES) || state.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_AXE))) speed *= ESSENCE_SPEED;
        if (inlays.contains(Inlay.TERRA_ESSENCE) && !state.is(net.minecraft.tags.BlockTags.NEEDS_STONE_TOOL) && !state.is(net.minecraft.tags.BlockTags.NEEDS_IRON_TOOL)
                && !state.is(net.minecraft.tags.BlockTags.NEEDS_DIAMOND_TOOL)) speed *= ESSENCE_SPEED;
        if (inlays.contains(Inlay.ANTARCTICITE) && coldForClient(event.getEntity())) speed *= FROZEN_SPEED;
        event.setNewSpeed(speed);
    }

    /** Break speed is worked out on both sides, so the cold has to be judged on the client too. */
    private static boolean coldForClient(net.minecraft.world.entity.player.Player player) {
        var level = player.level();
        if (level.dimension() == net.minecraft.world.level.Level.END) return true;
        if (level.dimension() == net.minecraft.world.level.Level.NETHER) return false;
        return player.getBlockY() > io.github.alexlacy.wrought.spike.Antarcticite.COLD_ABOVE_Y || level.getBiome(player.blockPosition()).is(io.github.alexlacy.wrought.spike.Antarcticite.COLD);
    }

    /** How much faster Maia makes its holder, on foot and with the blade. */
    public static final double MAIA_SPEED = 0.15;
    /** Chance Taygeta's holder slips a blow, and the fortune it adds. */
    public static final float DODGE_CHANCE = 0.15f;
    public static final int TAYGETA_FORTUNE = 1;

    /**
     * The stack if it is a finished tool, and nothing otherwise: an inlay works from a tool in the hand, never from a
     * bare head carried about.
     */
    private static net.minecraft.world.item.ItemInstance tool(net.minecraft.world.item.ItemInstance stack) {
        return stack.typeHolder().value() instanceof ForgedToolItem ? stack : ItemStack.EMPTY;
    }

    /** The holder's inlays, if what they hold in the main hand is a forged tool. */
    public static List<Inlay> held(LivingEntity holder) {
        ItemStack held = holder.getMainHandItem();
        return held.getItem() instanceof ForgedToolItem && held.has(Forge.INLAYS.get()) ? of(held) : List.of();
    }

    /** What the holder is spared: Atlas turns explosions aside, and Taygeta now and then a blow or a shot. */
    public static void onDefend(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) {
        LivingEntity holder = event.getEntity();
        List<Inlay> inlays = held(holder);
        if (inlays.isEmpty()) return;
        var source = event.getSource();
        if (inlays.contains(Inlay.ATLAS) && source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) {
            event.setCanceled(true);
            return;
        }
        if (inlays.contains(Inlay.TAYGETA) && source.getDirectEntity() != null && source.getDirectEntity() != holder && holder.getRandom().nextFloat() < DODGE_CHANCE) {
            event.setCanceled(true);
            if (holder.level() instanceof net.minecraft.server.level.ServerLevel level) {
                level.playSound(null, holder.blockPosition(), net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_NODAMAGE, holder.getSoundSource(), 0.7f, 1.6f);
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, holder.getX(), holder.getY(0.5), holder.getZ(), 6, 0.3, 0.4, 0.3, 0.02);
            }
        }
    }

    /** Taygeta: a level of fortune. */
    public static void onLuck(net.neoforged.neoforge.event.enchanting.GetEnchantmentLevelEvent event) {
        var key = net.minecraft.world.item.enchantment.Enchantments.FORTUNE;
        if (!event.isTargetting(key) || count(tool(event.getStack()), Inlay.TAYGETA) == 0) return;
        event.getHolder(key).ifPresent(h -> event.getEnchantments().set(h, event.getEnchantments().getLevel(h) + TAYGETA_FORTUNE));
    }

    /** Merope: crouched on the ground, its holder can't be seen by anything that looks for them. */
    public static boolean hidden(LivingEntity holder) {
        return holder.isShiftKeyDown() && holder.onGround() && held(holder).contains(Inlay.MEROPE);
    }

    /** Who Merope is hiding right now, so that they can be shown again the tick they stand up, jump or put the tool away. */
    private static final java.util.Set<java.util.UUID> HIDING = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static List<com.mojang.datafixers.util.Pair<net.minecraft.world.entity.EquipmentSlot, ItemStack>> worn(LivingEntity holder, boolean shown) {
        List<com.mojang.datafixers.util.Pair<net.minecraft.world.entity.EquipmentSlot, ItemStack>> out = new ArrayList<>();
        for (var slot : net.minecraft.world.entity.EquipmentSlot.VALUES)
            out.add(com.mojang.datafixers.util.Pair.of(slot, shown ? holder.getItemBySlot(slot).copy() : ItemStack.EMPTY));
        return out;
    }

    /**
     * Merope against other players: invisibility alone leaves armour and what is held showing, so while its holder is
     * hidden everyone watching is told they wear and hold nothing (the name tag of an invisible player isn't drawn).
     * It is checked every tick: jumping or falling shows the holder for exactly that moment. Nothing is taken off the
     * holder; the others are told the truth again the tick the hiding ends.
     */
    public static void onHide(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player)) return;
        boolean was = HIDING.contains(player.getUUID());
        boolean now = player.isShiftKeyDown() && player.isAlive() && !player.isSpectator() && hidden(player);
        if (!was && !now) return;
        var watchers = player.level().getChunkSource();
        if (now) {
            if (!was || player.tickCount % 10 == 0) { // again now and then: vanilla sends the real equipment to anyone who starts watching, or when it changes
                player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.INVISIBILITY, 30, 0, true, false, false));
                watchers.sendToTrackingPlayers(player, new net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket(player.getId(), worn(player, false)));
            }
            HIDING.add(player.getUUID());
            return;
        }
        HIDING.remove(player.getUUID());
        var effect = player.getEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY);
        if (effect != null && effect.isAmbient() && effect.getDuration() <= 30) player.removeEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY); // ours, not a potion's
        watchers.sendToTrackingPlayers(player, new net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket(player.getId(), worn(player, true)));
    }

    /** Whether Merope is hiding this player from other players right now (for the tests). */
    public static boolean concealed(net.minecraft.world.entity.player.Player player) {
        return HIDING.contains(player.getUUID());
    }

    public static void onVisibility(net.neoforged.neoforge.event.entity.living.LivingEvent.LivingVisibilityEvent event) {
        if (hidden(event.getEntity())) event.modifyVisibility(0);
    }

    /** Phosphophyllite and universal essence: mending. */
    public static void onMending(net.neoforged.neoforge.event.enchanting.GetEnchantmentLevelEvent event) {
        var key = net.minecraft.world.item.enchantment.Enchantments.MENDING;
        if (!event.isTargetting(key)) return;
        List<Inlay> inlays = of(tool(event.getStack()));
        if (!inlays.contains(Inlay.PHOSPHOPHYLLITE) && !inlays.contains(Inlay.UNIVERSAL_ESSENCE)) return;
        event.getHolder(key).ifPresent(h -> event.getEnchantments().set(h, Math.max(1, event.getEnchantments().getLevel(h))));
    }

    /** Universal essence: each point of experience picked up mends the held tool a little more, on top of mending, without being spent. */
    public static void onPickupXp(net.neoforged.neoforge.event.entity.player.PlayerXpEvent.PickupXp event) {
        ItemStack held = event.getEntity().getMainHandItem();
        if (event.getEntity().level().isClientSide() || !(held.getItem() instanceof ForgedToolItem) || !held.isDamaged() || count(held, Inlay.UNIVERSAL_ESSENCE) == 0) return;
        held.setDamageValue(Math.max(0, held.getDamageValue() - EXTRA_MENDING * event.getOrb().getValue()));
    }

    /** Chance nacre lifts what it hits, for two seconds. */
    public static final float LEVITATE_CHANCE = 0.2f;
    /** Levels of fortune and looting lapis adds. */
    public static final int LAPIS_LEVELS = 2;

    /**
     * A totem inlay in the main hand turns a death aside as a held totem would, and cracks. Vanilla's own totems are
     * spent first (they are checked before the death is announced), and what a totem can't stop, this can't either.
     */
    public static void onFatal(net.neoforged.neoforge.event.entity.living.LivingDeathEvent event) {
        LivingEntity dying = event.getEntity();
        ItemStack held = dying.getMainHandItem();
        if (dying.level().isClientSide() || !(held.getItem() instanceof ForgedToolItem)) return;
        if (event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        Inlay[] now = positions(held);
        for (int p = 0; p < POSITIONS; p++) {
            if (now[p] != Inlay.TOTEM_OF_UNDYING) continue;
            now[p] = Inlay.CRACKED_TOTEM;
            store(held, now);
            event.setCanceled(true);
            dying.setHealth(1f);
            net.minecraft.world.item.component.DeathProtection.TOTEM_OF_UNDYING.applyEffects(new ItemStack(Items.TOTEM_OF_UNDYING), dying);
            dying.level().broadcastEntityEvent(dying, (byte) 35);
            return;
        }
    }

    /** Lapis: two more levels of fortune and looting, whatever the tool already has. */
    public static void onEnchantmentLevel(net.neoforged.neoforge.event.enchanting.GetEnchantmentLevelEvent event) {
        if (count(tool(event.getStack()), Inlay.LAPIS_LAZULI) == 0) return;
        for (var key : List.of(net.minecraft.world.item.enchantment.Enchantments.FORTUNE, net.minecraft.world.item.enchantment.Enchantments.LOOTING))
            if (event.isTargetting(key))
                event.getHolder(key).ifPresent(h -> event.getEnchantments().set(h, event.getEnchantments().getLevel(h) + LAPIS_LEVELS));
    }

    /** The feather charm: silk touch. */
    public static void onSilkTouch(net.neoforged.neoforge.event.enchanting.GetEnchantmentLevelEvent event) {
        var key = net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH;
        if (!event.isTargetting(key) || count(tool(event.getStack()), Inlay.FEATHER_CHARM) == 0) return;
        event.getHolder(key).ifPresent(h -> event.getEnchantments().set(h, Math.max(1, event.getEnchantments().getLevel(h))));
    }

    /** Gilded blackstone: a piglin brute doesn't pick the holder as a target, unless the holder struck it. */
    public static void onTarget(net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent event) {
        LivingEntity target = event.getNewAboutToBeSetTarget();
        if (target == null || !(event.getEntity() instanceof net.minecraft.world.entity.monster.piglin.PiglinBrute brute)) return;
        if (brute.getLastHurtByMob() == target || !held(target).contains(Inlay.GILDED_BLACKSTONE)) return;
        event.setCanceled(true);
    }

    /** Redstone: a block broken with it now and then sets off a few seconds of haste. Sterope: the block goes up, and its neighbours with it. */
    public static void onBreak(net.neoforged.neoforge.event.level.block.BreakBlockEvent event) {
        var player = event.getPlayer();
        if (!event.isCanceled() && !player.level().isClientSide() && player.getMainHandItem().getItem() instanceof ForgedToolItem
                && count(player.getMainHandItem(), Inlay.STEROPE) > 0 && !player.isShiftKeyDown() && !AreaTools.busy(player)) // one burst a swing, not one for every block a wide head takes
            Gadgets.burst(player, net.minecraft.world.phys.Vec3.atCenterOf(event.getPos()), true);
        if (player.level().isClientSide() || !held(player).contains(Inlay.REDSTONE) || player.getRandom().nextFloat() >= BURST_CHANCE) return;
        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.HASTE, 80, 1, true, false, true));
        player.level().playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.REDSTONE_TORCH_BURNOUT, player.getSoundSource(), 0.4f, 1.8f);
    }

    /**
     * Crying obsidian: a finished tool (not a bare head) that would drop on its owner's death goes back into the dead player's inventory instead,
     * and {@link #onRespawn} hands it to the new one. It rides the player's own save, so logging out dead loses nothing.
     */
    public static void onPlayerDrops(net.neoforged.neoforge.event.entity.living.LivingDropsEvent event) {
        if (!(event.getEntity() instanceof net.minecraft.world.entity.player.Player player)) return;
        event.getDrops().removeIf(drop -> count(tool(drop.getItem()), Inlay.CRYING_OBSIDIAN) > 0 && player.getInventory().add(drop.getItem()));
    }

    public static void onRespawn(net.neoforged.neoforge.event.entity.player.PlayerEvent.Clone event) {
        if (!event.isWasDeath()) return;
        var old = event.getOriginal().getInventory();
        for (int i = 0; i < old.getContainerSize(); i++) {
            ItemStack kept = old.getItem(i);
            if (count(tool(kept), Inlay.CRYING_OBSIDIAN) == 0) continue;
            var now = event.getEntity().getInventory();
            ItemStack back = kept.copy();
            old.setItem(i, ItemStack.EMPTY);
            // its old place if that is free, else anywhere, else at the player's feet: it is never simply lost
            if (now.getItem(i).isEmpty()) now.setItem(i, back);
            else if (!now.add(back)) event.getEntity().drop(back, false, net.minecraft.util.Prediction.SERVER_ONLY);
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
        if (state.is(net.neoforged.neoforge.common.Tags.BlockItems.ORES.block()))
            return !state.is(net.neoforged.neoforge.common.Tags.BlockItems.ORES_COAL.block()) && !state.is(net.neoforged.neoforge.common.Tags.BlockItems.ORES_REDSTONE.block());
        return state.is(net.neoforged.neoforge.common.Tags.BlockItems.BUDDING_BLOCKS.block()) || state.is(net.neoforged.neoforge.common.Tags.BlockItems.CLUSTERS.block());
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
        List<Inlay> held = player.getMainHandItem().getItem() instanceof ForgedToolItem ? of(player.getMainHandItem()) : List.of();
        if (held.isEmpty()) return;
        Gadgets.everySecond(player, held);
        if (held.contains(Inlay.MICRO_SUN))
            for (LivingEntity near : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(SUN_RANGE),
                    e -> e instanceof net.minecraft.world.entity.monster.Enemy && e.isAlive() && !e.fireImmune())) near.igniteForSeconds(3);
        if (held.contains(Inlay.ALCYONE)) player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.REGENERATION, 60, 0, true, false, true));
        if (held.contains(Inlay.PLEIONE)) {
            player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WATER_BREATHING, 60, 0, true, false, true));
            if (player.isInWater()) player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DOLPHINS_GRACE, 40, 0, true, false, true));
        }
        if (held.contains(Inlay.HEART_OF_THE_SEA))
            player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WATER_BREATHING, 60, 0, true, false, true));
        if (!held.contains(Inlay.AMETHYST_SHARD) || !hearsOre(player.level(), player.blockPosition().above())) return;
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(net.minecraft.core.Holder.direct(net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME),
                net.minecraft.sounds.SoundSource.PLAYERS, player.getX(), player.getY(), player.getZ(), 0.6f, 0.8f + player.getRandom().nextFloat() * 0.6f, player.getRandom().nextLong()));
    }
}
