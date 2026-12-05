package io.github.alexlacy.wrought.forge;

import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.neoforge.event.level.BlockDropsEvent;

/**
 * What a crucible gets from each item tossed in: metal (in nuggets, 9 to the ingot) and dross (rock and slag that
 * floats as a crust). Vanilla ingots and nuggets are pure. Raw ore carries its biome's trace signature, applied when it
 * is mined (the vanilla furnace still turns it into a plain ingot, so the signature only matters in a crucible).
 */
public final class MetalSources {
    private MetalSources() {}

    /** One thing in a crucible: its metal, how much (nuggets) and how much dross comes with it. */
    public record Charge(Metal metal, int nuggets, int dross, double carbon, double sulfur) {
        public Charge(Metal metal, int nuggets, int dross) {
            this(metal, nuggets, dross, 0, 0);
        }

        /** Fuel as a carbon source: carbon (and the sulfur coal brings) in nuggets, plus ash. */
        /** A dragon egg: no metal of its own, it turns the batch it is dropped into to mithril. */
        static final Charge EGG = new Charge(Metal.pure(Fantasy.MITHRIL), 0, 0, 0, 0);

        public boolean transmutes() {
            return this == EGG;
        }

        static Charge carbon(double carbon, double sulfur, int ash) {
            return new Charge(Metal.pure("c"), 0, ash, carbon, sulfur);
        }
    }

    /** Sulfur in coal, as a share of its carbon: why coal-smelted iron was poor until coke. */
    static final double COAL_SULFUR = 0.02;
    /** Share of a fuel's sulfur that stays in a smelter's fuel bed: the rest goes up the shaft. */
    static final double SMELTER_SULFUR = 0.3;

    /** Raw copper and gold signatures by biome (design doc, "Ore signatures by location"). */
    record Signature(Map<String, Double> composition, int dross, String note) {}

    /**
     * Every biome's ore, from {@code wrought/ore_signatures.json}: six climate bands (frozen, boreal, temperate, wet,
     * arid, sea) each with an iron, a copper and a gold, the band of every vanilla biome, and biomes with ore of their
     * own. Keyed "origin/ore", where the origin is a biome with ore of its own or else a band.
     */
    private static final Map<String, Signature> SIGNATURES = new java.util.HashMap<>();
    private static final Map<String, String> BANDS = new java.util.HashMap<>();
    /** How a band reads on a raw ore's tooltip. */
    private static final Map<String, String> BAND_LABELS = Map.of("frozen", "From frozen country", "boreal", "From the northern forests", "temperate", "From temperate country",
            "wet", "From the wet lowlands", "arid", "From dry country", "sea", "From the sea and its shores");

    static {
        try (var in = MetalSources.class.getResourceAsStream("/wrought/ore_signatures.json")) {
            if (in == null) throw new IllegalStateException("wrought/ore_signatures.json is missing");
            var root = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            for (String group : new String[]{"bands", "overrides"})
                for (var origin : root.getAsJsonObject(group).entrySet())
                    for (var ore : origin.getValue().getAsJsonObject().entrySet()) {
                        var o = ore.getValue().getAsJsonObject();
                        Map<String, Double> mix = new java.util.LinkedHashMap<>();
                        for (var e : o.getAsJsonObject("composition").entrySet()) mix.put(e.getKey(), e.getValue().getAsDouble());
                        SIGNATURES.put(origin.getKey() + "/" + ore.getKey(), new Signature(Map.copyOf(mix), o.get("dross").getAsInt(), o.get("note").getAsString()));
                    }
            for (var e : root.getAsJsonObject("biome_band").entrySet()) BANDS.put(e.getKey(), e.getValue().getAsString());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static String ore(Item raw) {
        return raw == Items.RAW_COPPER || raw == Items.RAW_COPPER_BLOCK ? "copper" : raw == Items.RAW_IRON || raw == Items.RAW_IRON_BLOCK ? "iron"
                : raw == Items.RAW_GOLD || raw == Items.RAW_GOLD_BLOCK ? "gold" : null;
    }

    static final Signature PLAIN_IRON = new Signature(Map.of("fe", 1.0), 2, "");
    static final Signature PLAIN_COPPER = new Signature(Map.of("cu", 1.0), 2, "");
    static final Signature PLAIN_HIHIIROKANE = new Signature(Map.of(Fantasy.HIHIIROKANE, 1.0), 2, "");
    static final Signature PLAIN_GOLD = new Signature(Map.of("au", 0.9, "ag", 0.1), 2, "");

    /**
     * Where a raw ore mined in this biome counts as coming from: the biome itself when it has ore of its own, else its
     * climate band, else null (plain ore). Ore of one band is all alike, so it stacks whichever biome it came out of.
     */
    static String origin(Item raw, ResourceKey<Biome> biome) {
        String ore = ore(raw);
        if (ore == null || !biome.identifier().getNamespace().equals("minecraft")) return null;
        String b = biome.identifier().getPath();
        if (SIGNATURES.containsKey(b + "/" + ore)) return b;
        String band = BANDS.get(b);
        return band != null && SIGNATURES.containsKey(band + "/" + ore) ? band : null;
    }

    /** The same for any biome: one the table doesn't list (another mod's, or a new vanilla one) is placed in a band by its climate. */
    static String origin(Item raw, net.minecraft.core.Holder<Biome> biome) {
        String ore = ore(raw);
        if (ore == null) return null;
        var key = biome.unwrapKey().orElse(null);
        String known = key == null ? null : origin(raw, key);
        if (known != null) return known;
        float t = biome.value().getBaseTemperature();
        return biome.is(net.minecraft.tags.BiomeTags.IS_OCEAN) || biome.is(net.minecraft.tags.BiomeTags.IS_BEACH) || biome.is(net.minecraft.tags.BiomeTags.IS_RIVER) ? "sea"
                : t < 0.15f ? "frozen" : t < 0.5f ? "boreal" : t < 0.9f ? "temperate" : biome.value().hasPrecipitation() ? "wet" : "arid";
    }

    /** The signature a raw ore item mined in this biome carries, or null for none (plain ore). */
    static Signature signature(Item raw, ResourceKey<Biome> biome) {
        String origin = origin(raw, biome);
        return origin == null ? null : SIGNATURES.get(origin + "/" + ore(raw));
    }

    /** Tags raw iron, copper and gold with the signature of where they were mined. */
    public static void onBlockDrops(BlockDropsEvent event) {
        ServerLevel level = event.getLevel();
        BlockPos pos = event.getPos();
        var biome = level.getBiome(pos);
        for (var drop : event.getDrops()) {
            ItemStack s = drop.getItem();
            String origin = origin(s.getItem(), biome);
            Signature sig = origin == null ? null : SIGNATURES.get(origin + "/" + ore(s.getItem()));
            if (sig != null && !s.has(Forge.METAL.get())) {
                s.set(Forge.METAL.get(), Metal.cast(sig.composition(), 0));
                s.set(Forge.ORIGIN.get(), origin);
            }
        }
    }

    /** What one of this item gives a crucible, if it is metal at all. */
    public static Optional<Charge> of(ItemStack s) {
        if (s.isEmpty()) return Optional.empty();
        Item item = s.getItem();
        Metal m = s.get(Forge.METAL.get());
        if (item == Forge.ALLOY_INGOT.get() && m != null) return Optional.of(new Charge(m, 9, 0));
        if (item == Forge.METAL_CAKE.get() && m != null) return Optional.of(new Charge(m, Math.max(1, s.getOrDefault(Forge.AMOUNT.get(), 9)), 0));
        if (item == Forge.SPENT_CEMENT.get() && m != null) return Optional.of(new Charge(m, Math.max(1, s.getOrDefault(Forge.AMOUNT.get(), 1)), 2));
        if (item == Forge.SLAG.get()) return m == null ? Optional.empty() : Optional.of(new Charge(m, 1, 1));
        if (item == Items.CHARCOAL) return Optional.of(Charge.carbon(1, 0, 0));
        if (item == Items.COAL) return Optional.of(Charge.carbon(1, COAL_SULFUR, 1));
        if (item == Items.COAL_BLOCK) return Optional.of(Charge.carbon(9, 9 * COAL_SULFUR, 9));
        if (item == Forge.CHARCOAL_PIECE.get()) return Optional.of(Charge.carbon(1 / 9.0, 0, 0));
        if (item == Forge.COAL_PIECE.get()) return Optional.of(Charge.carbon(1 / 9.0, COAL_SULFUR / 9, 0));
        if (item instanceof PartItem part && m != null && part.type() != null) return Optional.of(new Charge(m, part.type().nuggets(), 0));
        // Salvage: a forged tool gives back its head's metal, less what is lost reworking it.
        if (item instanceof ForgedToolItem tool && m != null) return Optional.of(new Charge(m, tool.type().nuggets() - 3, 1));
        if (item == Items.RAW_COPPER) return Optional.of(raw(s, m, PLAIN_COPPER, 9));
        if (item == Items.RAW_GOLD) return Optional.of(raw(s, m, PLAIN_GOLD, 9));
        if (item == Items.RAW_COPPER_BLOCK) return Optional.of(raw(s, m, PLAIN_COPPER, 81));
        if (item == Items.RAW_GOLD_BLOCK) return Optional.of(raw(s, m, PLAIN_GOLD, 81));
        if (item == Items.RAW_IRON) return Optional.of(raw(s, m, PLAIN_IRON, 9));
        if (item == Items.RAW_IRON_BLOCK) return Optional.of(raw(s, m, PLAIN_IRON, 81));
        if (item == Forge.ANTARCTICITE.get()) return Optional.of(new Charge(Metal.pure(Frost.KEY), 9, 0));
        if (item == Items.NETHERITE_INGOT) return Optional.of(new Charge(Metal.pure(Fantasy.NETHERITE), 9, 0));
        if (item == Items.NETHERITE_BLOCK) return Optional.of(new Charge(Metal.pure(Fantasy.NETHERITE), 81, 0));
        if (item == Items.DRAGON_EGG) return Optional.of(Charge.EGG);
        if (item == io.github.alexlacy.wrought.spike.Spikes.RAW_HIHIIROKANE.get()) return Optional.of(raw(s, m, PLAIN_HIHIIROKANE, 9));
        if (item == Items.IRON_BLOCK) return Optional.of(new Charge(Metal.pure("fe"), 81, 0));
        if (item == Items.COPPER_INGOT) return Optional.of(new Charge(Metal.pure("cu"), 9, 0));
        if (item == Items.COPPER_NUGGET) return Optional.of(new Charge(Metal.pure("cu"), 1, 0));
        if (item == Items.COPPER_BLOCK.weathering().unaffected()) return Optional.of(new Charge(Metal.pure("cu"), 81, 0));
        if (item == Items.GOLD_INGOT) return Optional.of(new Charge(Metal.pure("au"), 9, 0));
        if (item == Items.GOLD_NUGGET) return Optional.of(new Charge(Metal.pure("au"), 1, 0));
        if (item == Items.GOLD_BLOCK) return Optional.of(new Charge(Metal.pure("au"), 81, 0));
        if (item == Items.IRON_INGOT) return Optional.of(new Charge(Metal.pure("fe"), 9, 0));
        if (item == Items.IRON_NUGGET) return Optional.of(new Charge(Metal.pure("fe"), 1, 0));
        return Additives.charge(s); // anything else that dissolves: a nugget's worth of an additive
    }

    /**
     * Raw ore is mostly rock. A crucible has no slag tap, so most of the metal stays trapped in the dross: it gets a
     * third of what a furnace or smelter would, and the rest of the ore's bulk is dross crowding the pot. The ore's
     * trace elements (its signature) all stay in the melt.
     */
    private static Charge raw(ItemStack s, Metal tagged, Signature plain, int nuggets) {
        Metal m = tagged != null ? tagged : Metal.cast(plain.composition(), 0);
        Signature sig = signatureOf(s);
        int extra = (sig != null ? sig : plain).dross() - 2; // dirtier ores carry more
        int metal = nuggets / 3;
        return new Charge(m, metal, nuggets - metal + extra * nuggets / 9);
    }

    /**
     * What one of this item gives a smelter. Raw ore gives all its metal: the rock runs off as slag instead of trapping
     * it, and the draft carries the ore's sulfur off as fumes (its other traces stay). Everything else is as in a
     * crucible, except that fuel burns in the furnace's draft, so only some of coal's sulfur reaches the metal.
     */
    public static Optional<Charge> smelted(ItemStack s) {
        Optional<Charge> c = of(s);
        if (c.isEmpty()) return c;
        Charge charge = c.get();
        if (charge.transmutes()) return c;
        if (charge.carbon() > 0) return Optional.of(new Charge(charge.metal(), 0, charge.dross(), charge.carbon(), charge.sulfur() * SMELTER_SULFUR));
        if (!isRawOre(s)) return c;
        int nuggets = s.is(Items.RAW_COPPER_BLOCK) || s.is(Items.RAW_GOLD_BLOCK) || s.is(Items.RAW_IRON_BLOCK) ? 81 : 9;
        Signature sig = signatureOf(s);
        int dross = (sig != null ? sig.dross() : 2) * nuggets / 9;
        Map<String, Double> comp = new java.util.LinkedHashMap<>(charge.metal().composition());
        comp.remove("s");
        return Optional.of(new Charge(charge.metal().withComposition(comp), nuggets, dross));
    }

    /** True for raw ore, whose crucible yield is poor. */
    public static boolean isRawOre(ItemStack s) {
        return s.is(Items.RAW_COPPER) || s.is(Items.RAW_GOLD) || s.is(Items.RAW_IRON) || s.is(Items.RAW_COPPER_BLOCK) || s.is(Items.RAW_GOLD_BLOCK)
                || s.is(Items.RAW_IRON_BLOCK) || s.is(io.github.alexlacy.wrought.spike.Spikes.RAW_HIHIIROKANE.get());
    }

    private static Signature signatureOf(ItemStack s) {
        String origin = s.get(Forge.ORIGIN.get()), ore = ore(s.getItem());
        return origin == null || ore == null ? null : SIGNATURES.get(origin + "/" + ore);
    }

    /**
     * Whether the raw ore in a crafting grid is of more than one kind: signed ore from different places, or signed
     * among plain. Such a grid can't be packed into a block, which holds one signature (see the recipe mixins).
     */
    public static boolean mixedOre(net.minecraft.world.item.crafting.CraftingInput input) {
        ItemStack first = null;
        for (ItemStack s : input.items()) {
            if (!isRawOre(s)) continue;
            if (first == null) first = s;
            else if (!java.util.Objects.equals(first.get(Forge.ORIGIN.get()), s.get(Forge.ORIGIN.get())) || !java.util.Objects.equals(first.get(Forge.METAL.get()), s.get(Forge.METAL.get()))) return true;
        }
        return false;
    }

    /**
     * Raw ore packed into a block, or a block broken back into ore, keeps its signature: what comes out of the grid
     * carries what went in. (A block set down in the world is a plain block, and gives plain ore.)
     */
    public static void carry(net.minecraft.world.item.crafting.CraftingInput input, ItemStack result) {
        if (result.isEmpty() || !isRawOre(result) || mixedOre(input)) return;
        for (ItemStack s : input.items()) {
            if (!isRawOre(s)) continue;
            String origin = s.get(Forge.ORIGIN.get());
            Metal metal = s.get(Forge.METAL.get());
            if (origin == null || metal == null || ore(s.getItem()) == null || !ore(s.getItem()).equals(ore(result.getItem()))) return;
            result.set(Forge.ORIGIN.get(), origin);
            result.set(Forge.METAL.get(), metal);
            return;
        }
    }

    /** The tooltip note for a signed raw ore ("Mined in stony peaks: carries arsenic, ..."), or null. */
    public static String note(ItemStack s) {
        String origin = s.get(Forge.ORIGIN.get());
        Signature sig = signatureOf(s);
        if (sig == null) return null;
        String band = BAND_LABELS.get(origin);
        return (band != null ? band : "Mined in " + origin.replace('_', ' ')) + ": carries " + sig.note();
    }

}
