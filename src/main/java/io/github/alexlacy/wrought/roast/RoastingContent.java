package io.github.alexlacy.wrought.roast;

import io.github.alexlacy.wrought.Wrought;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.crafting.RecipeSerializer;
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
 * Roasting: hours of steady heat on sorted pieces. A campfire does a short roast; the roasting kiln is for long ones.
 * The chemistry is in {@link io.github.alexlacy.wrought.chem.Roasting}.
 */
public final class RoastingContent {
    private RoastingContent() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Wrought.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Wrought.MODID);
    static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Wrought.MODID);
    static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, Wrought.MODID);
    static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, Wrought.MODID);

    public static final DeferredBlock<RoastingKilnBlock> ROASTING_KILN = BLOCKS.registerBlock("roasting_kiln", RoastingKilnBlock::new,
            p -> p.strength(2.0f, 6.0f).sound(SoundType.STONE).mapColor(MapColor.STONE).noOcclusion());
    public static final DeferredItem<BlockItem> ROASTING_KILN_ITEM = ITEMS.registerSimpleBlockItem(ROASTING_KILN);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RoastingKilnBlockEntity>> ROASTING_KILN_BE = BLOCK_ENTITIES.register("roasting_kiln",
            () -> new BlockEntityType<>(RoastingKilnBlockEntity::new, ROASTING_KILN.get()));

    public static final DeferredHolder<MenuType<?>, MenuType<RoastingKilnMenu>> ROASTING_KILN_MENU = MENUS.register("roasting_kiln",
            () -> new MenuType<>(RoastingKilnMenu::new, FeatureFlags.VANILLA_SET));

    static {
        SERIALIZERS.register("campfire_roasting", () -> CampfireRoastRecipe.SERIALIZER);
    }

    public static void register(IEventBus modBus, IEventBus gameBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        MENUS.register(modBus);
        SERIALIZERS.register(modBus);
        RoastComponents.COMPONENTS.register(modBus);
        modBus.addListener(RoastReactions::registries);
        modBus.addListener(RoastingContent::creativeTabs);
        gameBus.addListener(RoastingSettings::onReload);
        gameBus.addListener(CampfireRoasting::onJoin);
    }

    private static void creativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) event.accept(ROASTING_KILN_ITEM.get());
    }
}
