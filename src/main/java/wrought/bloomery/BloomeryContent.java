package wrought.bloomery;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import wrought.Wrought;

/**
 * First iron, stage 1: the three-block bloomery (hearth, shaft and the pit under them), the slag block, and the Smith's
 * Notes with the smelting log. The smelt itself is worked out in {@link wrought.bloomery.rule.Smelt}; ore pieces and
 * roasting are in the ore and roast packages, and the metal a bloom carries is the smithy's
 * {@link wrought.smith.MetalRecord}.
 */
public final class BloomeryContent {
    private BloomeryContent() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Wrought.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Wrought.MODID);
    static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Wrought.MODID);

    public static final DeferredBlock<HearthBlock> HEARTH = BLOCKS.registerBlock("bloomery_hearth", HearthBlock::new,
            p -> p.strength(1.5f, 4.0f).sound(SoundType.GRAVEL).mapColor(MapColor.CLAY).pushReaction(PushReaction.IMMOVEABLE).lightLevel(HearthBlock::light).noOcclusion());
    public static final DeferredItem<BlockItem> HEARTH_ITEM = ITEMS.registerSimpleBlockItem(HEARTH);

    public static final DeferredBlock<ShaftBlock> SHAFT = BLOCKS.registerBlock("bloomery_shaft", ShaftBlock::new,
            p -> p.strength(1.5f, 4.0f).sound(SoundType.GRAVEL).mapColor(MapColor.CLAY).pushReaction(PushReaction.IMMOVEABLE).lightLevel(ShaftBlock::light));
    public static final DeferredItem<BlockItem> SHAFT_ITEM = ITEMS.registerSimpleBlockItem(SHAFT);

    /** Sticks or straw packed into the pit: it holds the charge up, burns away in the smelt and leaves room for the slag. It drops nothing and has no item. */
    public static final DeferredBlock<Block> PACKING = BLOCKS.registerSimpleBlock("pit_packing",
            p -> p.strength(0.3f).sound(SoundType.GRASS).mapColor(MapColor.COLOR_YELLOW).pushReaction(PushReaction.IMMOVEABLE).noLootTable().ignitedByLava());

    public static final DeferredBlock<SlagBlock> SLAG = BLOCKS.registerBlock("bloomery_slag", SlagBlock::new,
            p -> p.strength(1.5f, 6.0f).requiresCorrectToolForDrops().mapColor(MapColor.COLOR_BLACK).lightLevel(SlagBlock::light));
    public static final DeferredItem<BlockItem> SLAG_ITEM = ITEMS.registerSimpleBlockItem(SLAG);

    /** The Smith's Notes: the fixed pages, then the holder's own smelts. */
    public static final DeferredItem<Item> SMITHS_NOTES = ITEMS.registerItem("smiths_notes", SmithsNotesItem::new, p -> p.stacksTo(1));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<HearthBlockEntity>> HEARTH_BE = BLOCK_ENTITIES.register("bloomery_hearth",
            () -> new BlockEntityType<>(HearthBlockEntity::new, HEARTH.get()));

    public static void register(IEventBus modBus, IEventBus gameBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        modBus.addListener(SmithsNotesItem::registerPayloads);
        gameBus.addListener(SmeltWorker::onStart);
        gameBus.addListener(SmeltWorker::onStop);
        gameBus.addListener(SmeltWorker::onTick);
        gameBus.addListener(ShaftBlock::onRightClick);
    }
}
