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

    // The anvil's own sounds (spec 19.3): each has its own caption, so a smith without sound reads the thud and the ring.
    public static final DeferredHolder<SoundEvent, SoundEvent> SLAG_THUDS = sound("smith.slag_thuds");
    public static final DeferredHolder<SoundEvent, SoundEvent> IRON_RINGS = sound("smith.iron_rings");
    public static final DeferredHolder<SoundEvent, SoundEvent> IRON_RINGS_DULL = sound("smith.iron_rings_dull");
    public static final DeferredHolder<SoundEvent, SoundEvent> IRON_RINGS_CLEAR = sound("smith.iron_rings_clear");
    public static final DeferredHolder<SoundEvent, SoundEvent> HAMMER_TAPS = sound("smith.hammer_taps");
    public static final DeferredHolder<SoundEvent, SoundEvent> HAMMER_THUDS = sound("smith.hammer_thuds");
    public static final DeferredHolder<SoundEvent, SoundEvent> SLAG_HISSES = sound("smith.slag_hisses");
    public static final DeferredHolder<SoundEvent, SoundEvent> PUNCH_BITES = sound("smith.punch_bites");
    public static final DeferredHolder<SoundEvent, SoundEvent> METAL_CRUMBLES = sound("smith.metal_crumbles");
    public static final DeferredHolder<SoundEvent, SoundEvent> CHARCOAL_ADDED = sound("smith.charcoal_added");

    public static final DeferredHolder<SoundEvent, SoundEvent> METAL_CRACKS = sound("smith.metal_cracks");
    public static final DeferredHolder<SoundEvent, SoundEvent> COLD_IRON_CLANKS = sound("smith.cold_iron_clanks");
    public static final DeferredHolder<SoundEvent, SoundEvent> SCALE_FLAKES = sound("smith.scale_flakes");
    public static final DeferredHolder<SoundEvent, SoundEvent> WELD_TAKES = sound("smith.weld_takes");
    public static final DeferredHolder<SoundEvent, SoundEvent> BARS_BREAK_GLASSY = sound("smith.bars_break_glassy");
    public static final DeferredHolder<SoundEvent, SoundEvent> BARS_BREAK = sound("smith.bars_break");
    public static final DeferredHolder<SoundEvent, SoundEvent> HEAD_CHIMES = sound("smith.head_chimes");
    public static final DeferredHolder<SoundEvent, SoundEvent> HEAD_GRINDS = sound("smith.head_grinds");
    public static final DeferredHolder<SoundEvent, SoundEvent> IRON_SPARKS = sound("smith.iron_sparks");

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
