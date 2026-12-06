package io.github.alexlacy.wrought.ore;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.wrought.Wrought;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.neoforge.registries.NewDatapackRegistryEvent;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

/**
 * The registries and data maps behind ore types: which ore type each biome's iron, copper and gold is, and which trade
 * grade each vanilla ingot, nugget and block is.
 */
public final class OreData {
    private OreData() {}

    /** A region's ore types, one per metal: the value of the biome data map {@code wrought:ore_types}. */
    public record RegionOres(ResourceKey<OreType> iron, ResourceKey<OreType> copper, ResourceKey<OreType> gold) {
        public static final Codec<RegionOres> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceKey.codec(OreType.REGISTRY).fieldOf("iron").forGetter(RegionOres::iron),
                ResourceKey.codec(OreType.REGISTRY).fieldOf("copper").forGetter(RegionOres::copper),
                ResourceKey.codec(OreType.REGISTRY).fieldOf("gold").forGetter(RegionOres::gold)
        ).apply(i, RegionOres::new));

        public ResourceKey<OreType> of(Metal metal) {
            return switch (metal) {
                case IRON -> iron;
                case COPPER -> copper;
                case GOLD -> gold;
            };
        }
    }

    /** What a vanilla metal item is: its grade and its size in nuggets (1, 9 or 81). The item data map {@code wrought:metal_grade}. */
    public record GradedItem(ResourceKey<MetalGrade> grade, int nuggets) {
        public static final Codec<GradedItem> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceKey.codec(MetalGrade.REGISTRY).fieldOf("grade").forGetter(GradedItem::grade),
                Codec.intRange(1, 10000).fieldOf("nuggets").forGetter(GradedItem::nuggets)
        ).apply(i, GradedItem::new));
    }

    /** Biome to ore types, keyed in the data file by the region tags {@code #wrought:ore_region/<region>}. */
    public static final DataMapType<Biome, RegionOres> BIOME_ORES = DataMapType.builder(Wrought.id("ore_types"), Registries.BIOME, RegionOres.CODEC)
            .synced(RegionOres.CODEC, false).build();

    /** Vanilla ingot, nugget or block to its trade grade. Nothing reads it yet; later steps look up vanilla metal here. */
    public static final DataMapType<Item, GradedItem> ITEM_GRADE = DataMapType.builder(Wrought.id("metal_grade"), Registries.ITEM, GradedItem.CODEC)
            .synced(GradedItem.CODEC, false).build();

    /** The region every biome outside a region tag (another mod's) counts as, and the ore type of untagged raw ore. */
    public static final TagKey<Biome> LOWLAND = region("lowland");

    public static TagKey<Biome> region(String name) {
        return TagKey.create(Registries.BIOME, Wrought.id("ore_region/" + name));
    }

    static void registries(NewDatapackRegistryEvent event) {
        event.worldRegistry(OreType.REGISTRY, OreType.CODEC, OreType.CODEC);
        event.worldRegistry(MetalGrade.REGISTRY, MetalGrade.CODEC, MetalGrade.CODEC);
    }

    static void dataMaps(RegisterDataMapTypesEvent event) {
        event.register(BIOME_ORES);
        event.register(ITEM_GRADE);
    }
}
