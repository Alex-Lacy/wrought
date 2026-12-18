package wrought.ore;

import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biome;

/**
 * Finding the ore type of a stack or a biome. Tooltips and every later process go through {@link #of}, so raw ore that
 * never got a type (loot, creative, commands) counts as the datapack's default iron ore, or the lowland ore of its metal.
 */
public final class OreTypes {
    private OreTypes() {}

    /** The metal whose ore tag this stack is in, or null if it isn't ore. */
    public static Metal metal(ItemStack stack) {
        if (stack.isEmpty()) return null;
        for (Metal m : Metal.values()) if (stack.typeHolder().is(m.oreTag())) return m;
        return null;
    }

    /** The ore type of a raw ore stack: its component, else the lowland ore type of its metal. Empty if it isn't ore. */
    public static Optional<Holder.Reference<OreType>> of(ItemStack stack, HolderLookup.Provider registries) {
        Metal metal = metal(stack);
        if (metal == null) return Optional.empty();
        ResourceKey<OreType> key = stack.get(OreComponents.ORE_TYPE.get());
        if (key == null && metal == Metal.IRON) key = ResourceKey.create(OreType.REGISTRY, net.minecraft.resources.Identifier.parse(OrePieces.numbers().defaultOre));
        if (key == null) key = lowland(metal, registries);
        return key == null ? Optional.empty() : registries.lookupOrThrow(OreType.REGISTRY).get(key);
    }

    /** The ore type of this metal mined in a biome: its region's, or the lowland region's if it is in none. */
    public static ResourceKey<OreType> forBiome(Holder<Biome> biome, Metal metal, HolderLookup.Provider registries) {
        OreData.RegionOres region = biome.getData(OreData.BIOME_ORES);
        return region != null ? region.of(metal) : lowland(metal, registries);
    }

    /** The lowland region's ore type for a metal, read from the data map of a biome in {@code #wrought:ore_region/lowland}. */
    public static ResourceKey<OreType> lowland(Metal metal, HolderLookup.Provider registries) {
        var biomes = registries.lookupOrThrow(Registries.BIOME).get(OreData.LOWLAND);
        if (biomes.isEmpty()) return null;
        for (Holder<Biome> b : biomes.get()) {
            OreData.RegionOres region = b.getData(OreData.BIOME_ORES);
            if (region != null) return region.of(metal);
        }
        return null;
    }
}
