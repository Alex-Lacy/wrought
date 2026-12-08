package io.github.alexlacy.wrought.smelt;

import io.github.alexlacy.wrought.Wrought;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Smelting: the bloomery, its bellows, and what comes out (bloom, metal cake, slag, matte). The chemistry is in
 * {@link io.github.alexlacy.wrought.chem.Bloomery}; the hearth's metal split in {@link io.github.alexlacy.wrought.metal.HearthSplit}.
 */
public final class BloomeryContent {
    private BloomeryContent() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Wrought.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Wrought.MODID);
    static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Wrought.MODID);
    static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, Wrought.MODID);
    static final DeferredRegister<DataComponentType<?>> COMPONENTS = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, Wrought.MODID);

    /** What a bloom, cake, slag or matte is made of. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<MetalStack>> METAL = COMPONENTS.register("metal",
            () -> new DataComponentType.Builder<MetalStack>().persistent(MetalStack.CODEC).networkSynchronized(MetalStack.STREAM_CODEC).build());

    /** A piece's progress down the shaft. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ShaftData>> SHAFT = COMPONENTS.register("shaft",
            () -> new DataComponentType.Builder<ShaftData>().persistent(ShaftData.CODEC).networkSynchronized(ShaftData.STREAM_CODEC).build());

    public static final DeferredBlock<BloomeryBlock> BLOOMERY = BLOCKS.registerBlock("bloomery", BloomeryBlock::new,
            p -> p.strength(1.5f, 4.0f).sound(SoundType.GRAVEL).mapColor(MapColor.CLAY).noOcclusion()
                    .lightLevel(s -> s.getValue(BloomeryBlock.LIT) ? 10 : 0));
    public static final DeferredItem<BlockItem> BLOOMERY_ITEM = ITEMS.registerSimpleBlockItem(BLOOMERY);

    public static final DeferredBlock<BellowsBlock> BELLOWS = BLOCKS.registerBlock("bellows", p -> new BellowsBlock(p, false),
            p -> p.strength(0.8f).sound(SoundType.WOOD).mapColor(MapColor.WOOD).noOcclusion());
    public static final DeferredItem<BlockItem> BELLOWS_ITEM = ITEMS.registerSimpleBlockItem(BELLOWS);
    public static final DeferredBlock<BellowsBlock> REINFORCED_BELLOWS = BLOCKS.registerBlock("reinforced_bellows", p -> new BellowsBlock(p, true),
            p -> p.strength(1.5f).sound(SoundType.WOOD).mapColor(MapColor.WOOD).noOcclusion());
    public static final DeferredItem<BlockItem> REINFORCED_BELLOWS_ITEM = ITEMS.registerSimpleBlockItem(REINFORCED_BELLOWS);

    public static final DeferredItem<Item> BLOOM = ITEMS.registerSimpleItem("bloom", p -> p.stacksTo(1));
    public static final DeferredItem<Item> METAL_CAKE = ITEMS.registerSimpleItem("metal_cake", p -> p.stacksTo(1));
    public static final DeferredItem<Item> SLAG = ITEMS.registerSimpleItem("slag", p -> p.stacksTo(1));
    public static final DeferredItem<Item> MATTE = ITEMS.registerSimpleItem("matte", p -> p.stacksTo(1));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BloomeryBlockEntity>> BLOOMERY_BE = BLOCK_ENTITIES.register("bloomery",
            () -> new BlockEntityType<>(BloomeryBlockEntity::new, BLOOMERY.get()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BellowsBlockEntity>> BELLOWS_BE = BLOCK_ENTITIES.register("bellows",
            () -> new BlockEntityType<>(BellowsBlockEntity::new, BELLOWS.get(), REINFORCED_BELLOWS.get()));

    public static final DeferredHolder<MenuType<?>, MenuType<BloomeryMenu>> BLOOMERY_MENU = MENUS.register("bloomery",
            () -> net.neoforged.neoforge.common.extensions.IMenuTypeExtension.create((id, inv, buf) -> new BloomeryMenu(id, inv, buf.readBlockPos())));
    public static final DeferredHolder<MenuType<?>, MenuType<BellowsMenu>> BELLOWS_MENU = MENUS.register("bellows",
            () -> new MenuType<>(BellowsMenu::new, FeatureFlags.VANILLA_SET));

    public static void register(IEventBus modBus, IEventBus gameBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        MENUS.register(modBus);
        COMPONENTS.register(modBus);
        gameBus.addListener(BloomerySettings::onReload);
    }
}
