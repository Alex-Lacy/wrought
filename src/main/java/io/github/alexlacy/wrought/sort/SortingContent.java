package io.github.alexlacy.wrought.sort;

import io.github.alexlacy.wrought.Wrought;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The sorting bench, where raw ore is sorted by hand into pieces that each hold 1 ingot of metal and their own mix of
 * impurities, and the sorted pieces.
 */
public final class SortingContent {
    private SortingContent() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Wrought.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Wrought.MODID);
    static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Wrought.MODID);
    static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, Wrought.MODID);

    public static final DeferredBlock<SortingBenchBlock> SORTING_BENCH = BLOCKS.registerBlock("sorting_bench", SortingBenchBlock::new,
            p -> p.strength(2.5f).sound(SoundType.WOOD).mapColor(MapColor.WOOD).ignitedByLava().noOcclusion());
    public static final DeferredItem<BlockItem> SORTING_BENCH_ITEM = ITEMS.registerSimpleBlockItem(SORTING_BENCH);

    public static final DeferredItem<Item> SORTED_IRON_ORE = ITEMS.registerSimpleItem("sorted_iron_ore");
    public static final DeferredItem<Item> SORTED_COPPER_ORE = ITEMS.registerSimpleItem("sorted_copper_ore");
    public static final DeferredItem<Item> SORTED_GOLD_ORE = ITEMS.registerSimpleItem("sorted_gold_ore");

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SortingBenchBlockEntity>> SORTING_BENCH_BE = BLOCK_ENTITIES.register("sorting_bench",
            () -> new BlockEntityType<>(SortingBenchBlockEntity::new, SORTING_BENCH.get()));

    public static final DeferredHolder<MenuType<?>, MenuType<SortingBenchMenu>> SORTING_BENCH_MENU = MENUS.register("sorting_bench",
            () -> new MenuType<>(SortingBenchMenu::new, FeatureFlags.VANILLA_SET));

    public static void register(IEventBus modBus, IEventBus gameBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        MENUS.register(modBus);
        modBus.addListener(SortingContent::creativeTabs);
        gameBus.addListener(SortingSettings::onReload);
    }

    private static void creativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) event.accept(SORTING_BENCH_ITEM.get());
    }
}
