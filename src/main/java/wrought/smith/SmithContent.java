package wrought.smith;

import wrought.Wrought;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.util.Unit;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The smithy (the anvil feel check): the forge, the stone anvil, pieces resting on blocks, the workpiece and the tools
 * that work it. The blow rule is in {@link wrought.smith.rule.ForgeRule}; heat in
 * {@link wrought.smith.rule.Heat}.
 */
public final class SmithContent {
    private SmithContent() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Wrought.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Wrought.MODID);
    static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Wrought.MODID);
    static final DeferredRegister<DataComponentType<?>> COMPONENTS = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, Wrought.MODID);
    static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, Wrought.MODID);
    static final DeferredRegister<ParticleType<?>> PARTICLES = DeferredRegister.create(Registries.PARTICLE_TYPE, Wrought.MODID);

    /** A droplet of slag squeezed out by a blow. The server sends each one with its own velocity. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> SLAG_DROPLET = PARTICLES.register("slag_droplet", () -> new SimpleParticleType(false));

    /** A workpiece's grid and record; kept by the finished head and the pick. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Workpiece>> WORKPIECE = COMPONENTS.register("workpiece",
            () -> new DataComponentType.Builder<Workpiece>().persistent(Workpiece.CODEC).networkSynchronized(Workpiece.STREAM_CODEC).build());

    /** The piece a pair of tongs holds. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemStackTemplate>> HELD = COMPONENTS.register("held",
            () -> new DataComponentType.Builder<ItemStackTemplate>().persistent(ItemStackTemplate.CODEC).networkSynchronized(ItemStackTemplate.STREAM_CODEC).build());

    public static final DeferredBlock<ForgeBlock> FORGE = BLOCKS.registerBlock("forge", ForgeBlock::new,
            p -> p.strength(2.0f, 6.0f).sound(SoundType.STONE).mapColor(MapColor.COLOR_RED).noOcclusion().lightLevel(ForgeBlock::light));
    public static final DeferredItem<BlockItem> FORGE_ITEM = ITEMS.registerSimpleBlockItem(FORGE);

    public static final DeferredBlock<StoneAnvilBlock> STONE_ANVIL = BLOCKS.registerBlock("stone_anvil", StoneAnvilBlock::new,
            p -> p.strength(2.0f, 6.0f).sound(SoundType.STONE).mapColor(MapColor.STONE).noOcclusion().lightLevel(PieceHolderBlock::light));
    public static final DeferredItem<BlockItem> STONE_ANVIL_ITEM = ITEMS.registerSimpleBlockItem(STONE_ANVIL);

    /** A piece lying on a block. No item: it is placed by setting a piece down and removed by picking it up. */
    public static final DeferredBlock<RestingPieceBlock> RESTING_PIECE = BLOCKS.registerBlock("resting_piece", RestingPieceBlock::new,
            p -> p.strength(-1.0f, 0.0f).sound(SoundType.METAL).mapColor(MapColor.METAL).noOcclusion().noLootTable().forceSolidOn()
                    .pushReaction(PushReaction.IMMOVEABLE).lightLevel(PieceHolderBlock::light));

    public static final DeferredBlock<BellowsBlock> BELLOWS = BLOCKS.registerBlock("bellows", BellowsBlock::new,
            p -> p.strength(0.8f).sound(SoundType.WOOD).mapColor(MapColor.WOOD).noOcclusion());
    public static final DeferredItem<BlockItem> BELLOWS_ITEM = ITEMS.registerSimpleBlockItem(BELLOWS);

    /** A piece's heat: how hot, and since when. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Hot>> HOT = COMPONENTS.register("hot",
            () -> new DataComponentType.Builder<Hot>().persistent(Hot.CODEC).networkSynchronized(Hot.STREAM_CODEC).build());

    /** On a piece whose kind and traits have been told at an anvil, so they are said once. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Unit>> TOLD = COMPONENTS.register("told",
            () -> new DataComponentType.Builder<Unit>().persistent(Unit.CODEC).networkSynchronized(StreamCodec.unit(Unit.INSTANCE)).build());

    /** Hold a hot piece with these. */
    public static final DeferredItem<Item> TONGS = ITEMS.registerItem("tongs", TongsItem::new, p -> p.stacksTo(1));
    public static final DeferredItem<Item> STONE_HAMMER = ITEMS.registerItem("stone_hammer", HammerItem::new, p -> p.stacksTo(1));
    public static final DeferredItem<Item> PUNCH = ITEMS.registerSimpleItem("punch", p -> p.stacksTo(1));
    public static final DeferredItem<Item> PICK_HEAD_PATTERN = ITEMS.registerSimpleItem("pick_head_pattern", p -> p.stacksTo(1));
    /** A bloom, a billet or an unfinished head: one item, named and drawn by its state. */
    public static final DeferredItem<PieceItem> WORKPIECE_ITEM = ITEMS.registerItem("workpiece", PieceItem::new, p -> p.stacksTo(1));
    public static final DeferredItem<PieceItem> ROUGH_PICK_HEAD = ITEMS.registerItem("rough_pick_head", RoughHeadItem::new, p -> p.stacksTo(1));
    public static final DeferredItem<PieceItem> PICK_HEAD = ITEMS.registerItem("pick_head", PieceItem::new, p -> p.stacksTo(1));
    /**
     * The forged pick, of any metal. Its mining level, speed and uses are worked out from its metal and set on each
     * stack when it is hafted. The item's own properties are a vanilla iron pick's: a pick from a build before the
     * live burn carries no rules of its own and keeps mining as it did.
     */
    public static final DeferredItem<Item> FORGED_PICK = ITEMS.registerItem("forged_pick", ForgedPickItem::new, p -> p.pickaxe(ToolMaterial.IRON, 1.0f, -2.8f));

    static {
        // The pick's first id named one metal. Worlds that hold it read it as the forged pick.
        ITEMS.addAlias(Wrought.id("wrought_iron_pick"), Wrought.id("forged_pick"));
    }

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ForgeBlockEntity>> FORGE_BE = BLOCK_ENTITIES.register("forge",
            () -> new BlockEntityType<>(ForgeBlockEntity::new, FORGE.get()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PieceBlockEntity>> PIECE_BE = BLOCK_ENTITIES.register("piece",
            () -> new BlockEntityType<>(PieceBlockEntity::new, STONE_ANVIL.get(), RESTING_PIECE.get()));

    static {
        SERIALIZERS.register("haft", () -> HaftRecipe.SERIALIZER);
    }

    public static void register(IEventBus modBus, IEventBus gameBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        COMPONENTS.register(modBus);
        SERIALIZERS.register(modBus);
        PARTICLES.register(modBus);
        modBus.addListener(Striking::registerPayloads);
        gameBus.addListener(Handling::onPickup);
        gameBus.addListener(Handling::onBreak);
        gameBus.addListener(RoughHeadItem::onRightClickBlock);
    }
}
