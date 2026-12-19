package wrought.bloomery;

import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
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
 * The bloomery: the hearth and the shaft that make the furnace, its sounds, and the Smith's Notes. The live burn is
 * worked out in {@link wrought.bloomery.rule.Burn}; ore pieces are in the ore package, and the metal a bloom carries is
 * the smithy's {@link wrought.smith.MetalRecord}.
 */
public final class BloomeryContent {
    private BloomeryContent() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Wrought.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Wrought.MODID);
    static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Wrought.MODID);
    static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, Wrought.MODID);

    public static final DeferredBlock<HearthBlock> HEARTH = BLOCKS.registerBlock("bloomery_hearth", HearthBlock::new,
            p -> p.strength(1.5f, 4.0f).sound(SoundType.GRAVEL).mapColor(MapColor.CLAY).pushReaction(PushReaction.IMMOVEABLE).lightLevel(HearthBlock::light).noOcclusion());
    public static final DeferredItem<BlockItem> HEARTH_ITEM = ITEMS.registerSimpleBlockItem(HEARTH);

    public static final DeferredBlock<ShaftBlock> SHAFT = BLOCKS.registerBlock("bloomery_shaft", ShaftBlock::new,
            p -> p.strength(1.5f, 4.0f).sound(SoundType.GRAVEL).mapColor(MapColor.CLAY).pushReaction(PushReaction.IMMOVEABLE).lightLevel(ShaftBlock::light));
    public static final DeferredItem<BlockItem> SHAFT_ITEM = ITEMS.registerSimpleBlockItem(SHAFT);

    /** The Smith's Notes: the three pages on the furnace, then the nine on the anvil. */
    public static final DeferredItem<Item> SMITHS_NOTES = ITEMS.registerItem("smiths_notes", SmithsNotesItem::new, p -> p.stacksTo(1));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<HearthBlockEntity>> HEARTH_BE = BLOCK_ENTITIES.register("bloomery_hearth",
            () -> new BlockEntityType<>(HearthBlockEntity::new, HEARTH.get()));

    // The furnace's own sounds, each with its subtitle (assets/wrought/sounds.json).
    public static final DeferredHolder<SoundEvent, SoundEvent> BELLOWS_BREATHE = sound("bloomery.bellows_breathe");
    public static final DeferredHolder<SoundEvent, SoundEvent> PIECE_LANDS = sound("bloomery.piece_lands");
    public static final DeferredHolder<SoundEvent, SoundEvent> FURNACE_KNOCKS = sound("bloomery.furnace_knocks");
    public static final DeferredHolder<SoundEvent, SoundEvent> SLAG_RUNS = sound("bloomery.slag_runs");
    public static final DeferredHolder<SoundEvent, SoundEvent> IRON_DRIPS = sound("bloomery.iron_drips");
    public static final DeferredHolder<SoundEvent, SoundEvent> FIRE_SINKS = sound("bloomery.fire_sinks");
    /** The soft tick of a piece on the anvil dropping a heat. Its own event, so its subtitle does not name a button. */
    public static final DeferredHolder<SoundEvent, SoundEvent> PIECE_COOLS = sound("smith.piece_cools");

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(Wrought.id(name)));
    }

    public static void register(IEventBus modBus, IEventBus gameBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        SOUNDS.register(modBus);
        modBus.addListener(SmithsNotesItem::registerPayloads);
        gameBus.addListener(BurnTables::onStart);
        gameBus.addListener(BurnTables::onStarted);
        gameBus.addListener(BurnTables::onStop);
        gameBus.addListener(HearthBlock::onRightClick);
        gameBus.addListener(ShaftBlock::onRightClick);
    }
}
