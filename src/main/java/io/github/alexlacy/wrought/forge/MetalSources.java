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

    /** Raw copper and gold signatures by biome (design doc, "Ore signatures by location"). */
    record Signature(Map<String, Double> composition, int dross, String note) {}

    private static final Map<String, Signature> COPPER = Map.of(
            "stony_peaks", new Signature(Map.of("cu", 0.975, "as", 0.025), 2, "arsenic, which hardens it (arsenical bronze)"),
            "mangrove_swamp", new Signature(Map.of("cu", 0.96, "fe", 0.02, "s", 0.02), 4, "sulfur and iron, and a lot of dross"));
    private static final Map<String, Signature> GOLD = Map.of(
            "jagged_peaks", new Signature(Map.of("au", 0.75, "ag", 0.25), 2, "a lot of silver: pale, soft, close to electrum"),
            "wooded_badlands", new Signature(Map.of("au", 0.92, "cu", 0.08), 2, "copper: red gold, harder than pure gold"));
    private static final Map<String, Signature> IRON = Map.of(
            "windswept_hills", new Signature(Map.of("fe", 0.994, "mn", 0.006), 2, "a little manganese: clean mountain iron, the best base for steel"),
            "badlands", new Signature(Map.of("fe", 0.990, "si", 0.008, "ti", 0.002), 3, "silicon and a trace of titanium (red hematite)"),
            "swamp", new Signature(Map.of("fe", 0.996, "p", 0.004), 4, "phosphorus (bog iron): hard but brittle in the cold"));
    static final Signature PLAIN_IRON = new Signature(Map.of("fe", 1.0), 2, "");
    static final Signature PLAIN_COPPER = new Signature(Map.of("cu", 1.0), 2, "");
    static final Signature PLAIN_HIHIIROKANE = new Signature(Map.of(Fantasy.HIHIIROKANE, 1.0), 2, "");
    static final Signature PLAIN_GOLD = new Signature(Map.of("au", 0.9, "ag", 0.1), 2, "");

    /** The signature a raw ore item mined in this biome carries, or null for none (plain ore). */
    static Signature signature(Item raw, ResourceKey<Biome> biome) {
        String b = biome.identifier().getNamespace().equals("minecraft") ? biome.identifier().getPath() : "";
        if (raw == Items.RAW_COPPER) return COPPER.get(b);
        if (raw == Items.RAW_GOLD) return GOLD.get(b);
        if (raw == Items.RAW_IRON) return IRON.get(b);
        return null;
    }

    /** Tags raw copper and gold with the signature of the biome they were mined in. */
    public static void onBlockDrops(BlockDropsEvent event) {
        ServerLevel level = event.getLevel();
        BlockPos pos = event.getPos();
        var biome = level.getBiome(pos).unwrapKey().orElse(null);
        if (biome == null) return;
        for (var drop : event.getDrops()) {
            ItemStack s = drop.getItem();
            Signature sig = signature(s.getItem(), biome);
            if (sig != null && !s.has(Forge.METAL.get())) {
                s.set(Forge.METAL.get(), Metal.cast(sig.composition(), 0));
                s.set(Forge.ORIGIN.get(), biome.identifier().getPath());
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
        if (charge.carbon() > 0) return Optional.of(new Charge(charge.metal(), 0, charge.dross(), charge.carbon(), charge.sulfur() * 0.3));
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
        String origin = s.get(Forge.ORIGIN.get());
        if (origin == null) return null;
        Item item = s.getItem();
        return (item == Items.RAW_COPPER || item == Items.RAW_COPPER_BLOCK ? COPPER : item == Items.RAW_IRON || item == Items.RAW_IRON_BLOCK ? IRON : GOLD).get(origin);
    }

    /** Whether any raw ore in a crafting grid carries a signature: such ore can't be packed into a block (see ShapedRecipeMixin). */
    public static boolean signedOre(net.minecraft.world.item.crafting.CraftingInput input) {
        for (ItemStack s : input.items()) if (isRawOre(s) && s.has(Forge.ORIGIN.get())) return true;
        return false;
    }

    /** The tooltip note for a signed raw ore ("Mined in stony peaks: carries arsenic, ..."), or null. */
    public static String note(ItemStack s) {
        String origin = s.get(Forge.ORIGIN.get());
        if (origin == null) return null;
        Signature sig = signatureOf(s);
        return sig == null ? null : "Mined in " + origin.replace('_', ' ') + ": carries " + sig.note() + ". Too distinct to pack into a block";
    }

}
