package io.github.alexlacy.wrought.forge;

import com.mojang.serialization.Codec;
import io.github.alexlacy.wrought.Wrought;
import io.github.alexlacy.wrought.look.MetalLook;
import io.github.alexlacy.wrought.spike.Spikes;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jspecify.annotations.Nullable;

/**
 * The first playable loop: melt copper, gold and silver in a block crucible over a fire or lava, pour into sandstone
 * moulds, cold-hammer the casting on the anvil, and fit handles at the smithing table. Everything this registers.
 */
public final class Forge {
    private Forge() {}

    public static final DeferredRegister.Blocks BLOCKS = Spikes.BLOCKS;
    public static final DeferredRegister.Items ITEMS = Spikes.ITEMS;
    public static final DeferredRegister<DataComponentType<?>> COMPONENTS = Spikes.COMPONENTS;
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Wrought.MODID);
    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, Wrought.MODID);
    public static final DeferredRegister<net.minecraft.world.inventory.MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, Wrought.MODID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Wrought.MODID);

    // ----- components -----

    /** What a piece is made of and how it was worked. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Metal>> METAL = COMPONENTS.register("metal",
            () -> new DataComponentType.Builder<Metal>().persistent(Metal.CODEC).networkSynchronized(Metal.STREAM_CODEC).build());
    /** How hot a piece is, while it is hot. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Heat>> HEAT = COMPONENTS.register("heat",
            () -> new DataComponentType.Builder<Heat>().persistent(Heat.CODEC).networkSynchronized(Heat.STREAM_CODEC).build());
    /** A handle's (or tool's handle's) wood. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> HANDLE = COMPONENTS.register("handle",
            () -> new DataComponentType.Builder<String>().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
    /** Nuggets of metal in a cake. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> AMOUNT = COMPONENTS.register("amount",
            () -> new DataComponentType.Builder<Integer>().persistent(Codec.intRange(1, 1000)).networkSynchronized(ByteBufCodecs.VAR_INT).build());
    /** Uses left on the handle's finish (see {@link Handles}). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> FINISH = COMPONENTS.register("finish",
            () -> new DataComponentType.Builder<Integer>().persistent(com.mojang.serialization.Codec.intRange(0, 100000)).networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT).build());
    /** How charred a tool's handle is, from fitting a hot head (0 to 1). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Float>> SCORCH = COMPONENTS.register("scorch",
            () -> new DataComponentType.Builder<Float>().persistent(Codec.floatRange(0, 1)).networkSynchronized(ByteBufCodecs.FLOAT).build());
    /** Pours a mould has taken, kept on the item so breaking and replacing it doesn't make it new. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> POURS = COMPONENTS.register("pours",
            () -> new DataComponentType.Builder<Integer>().persistent(Codec.intRange(0, 1000)).networkSynchronized(ByteBufCodecs.VAR_INT).build());
    /** What a small crucible holds while it is an item. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<MeltBlockEntity.Contents>> CONTENTS = COMPONENTS.register("contents",
            () -> new DataComponentType.Builder<MeltBlockEntity.Contents>().persistent(MeltBlockEntity.Contents.CODEC)
                    .networkSynchronized(ByteBufCodecs.fromCodec(MeltBlockEntity.Contents.CODEC)).build());
    /** The inlays set in a head or tool, by id (see {@link Inlays}). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<List<String>>> INLAYS = COMPONENTS.register("inlays",
            () -> new DataComponentType.Builder<List<String>>().persistent(Codec.STRING.listOf())
                    .networkSynchronized(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list())).build());
    /** Seconds a packed cementation pot has baked ({@link Cementation#STALLED} once its metal has melted). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Float>> CEMENT = COMPONENTS.register("cement",
            () -> new DataComponentType.Builder<Float>().persistent(Codec.FLOAT).networkSynchronized(ByteBufCodecs.FLOAT).build());
    /** Hits an inlaid gunpowder injector has left. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> INJECTOR_USES = COMPONENTS.register("injector_uses",
            () -> new DataComponentType.Builder<Integer>().persistent(Codec.intRange(0, 1000)).networkSynchronized(ByteBufCodecs.VAR_INT).build());
    /** The biome raw ore was mined in, when it carries that biome's signature. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> ORIGIN = COMPONENTS.register("origin",
            () -> new DataComponentType.Builder<String>().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());

    // ----- blocks -----

    public static final DeferredBlock<CrucibleBlock> CRUCIBLE = BLOCKS.registerBlock("crucible", CrucibleBlock::new,
            p -> p.strength(1.5f, 6f).sound(SoundType.DECORATED_POT).mapColor(MapColor.TERRACOTTA_ORANGE).noOcclusion()
                    .lightLevel(s -> s.getValue(CrucibleBlock.HEAT) * 2));
    public static final DeferredItem<BlockItem> CRUCIBLE_ITEM = ITEMS.registerSimpleBlockItem(CRUCIBLE);
    public static final DeferredBlock<SmallCrucibleBlock> SMALL_CRUCIBLE = BLOCKS.registerBlock("small_crucible", SmallCrucibleBlock::new,
            p -> p.strength(0.1f, 6f).sound(SoundType.DECORATED_POT).mapColor(MapColor.TERRACOTTA_ORANGE).noOcclusion()
                    .lightLevel(s -> s.getValue(CrucibleBlock.HEAT) * 2));
    public static final DeferredItem<BlockItem> SMALL_CRUCIBLE_ITEM = ITEMS.registerSimpleBlockItem(SMALL_CRUCIBLE);
    public static final Map<MouldShape, DeferredBlock<MouldBlock>> MOULDS = new EnumMap<>(MouldShape.class);
    public static final Map<MouldShape, DeferredItem<BlockItem>> MOULD_ITEMS = new EnumMap<>(MouldShape.class);
    /** The right halves of the two-block moulds; their left halves are in {@link #MOULDS}. */
    public static final Map<MouldShape, DeferredBlock<MouldBlock>> MOULD_RIGHTS = new EnumMap<>(MouldShape.class);
    public static final Map<MouldShape, DeferredItem<BlockItem>> MOULD_RIGHT_ITEMS = new EnumMap<>(MouldShape.class);

    static {
        for (MouldShape s : MouldShape.values()) {
            var block = mould(s, s.halved() ? MouldBlock.Side.LEFT : MouldBlock.Side.WHOLE);
            MOULDS.put(s, block);
            MOULD_ITEMS.put(s, ITEMS.registerSimpleBlockItem(block));
            if (s.halved()) {
                var right = mould(s, MouldBlock.Side.RIGHT);
                MOULD_RIGHTS.put(s, right);
                MOULD_RIGHT_ITEMS.put(s, ITEMS.registerSimpleBlockItem(right));
            }
        }
    }

    private static DeferredBlock<MouldBlock> mould(MouldShape s, MouldBlock.Side side) {
        String id = s.id() + (side == MouldBlock.Side.WHOLE ? "" : "_" + side.name().toLowerCase(Locale.ROOT)) + "_mould";
        return BLOCKS.registerBlock(id, p -> new MouldBlock(s, side, p),
                p -> p.strength(0.8f).sound(SoundType.STONE).mapColor(MapColor.SAND).noOcclusion().lightLevel(st -> st.getValue(MouldBlock.HEAT) * 2));
    }

    /** Every mould block, halves included. */
    public static java.util.List<net.minecraft.world.level.block.Block> mouldBlocks() {
        java.util.List<net.minecraft.world.level.block.Block> out = new java.util.ArrayList<>();
        for (var b : MOULDS.values()) out.add(b.get());
        for (var b : MOULD_RIGHTS.values()) out.add(b.get());
        return out;
    }

    public static final DeferredBlock<HearthBlock> HEARTH = BLOCKS.registerBlock("hearth", HearthBlock::new,
            p -> p.strength(2f, 6f).sound(SoundType.STONE).mapColor(MapColor.COLOR_RED).requiresCorrectToolForDrops()
                    .lightLevel(s -> s.getValue(HearthBlock.LIT) ? Math.max(9, s.getValue(HearthBlock.HEAT) * 2) : s.getValue(HearthBlock.HEAT)));
    public static final DeferredItem<BlockItem> HEARTH_ITEM = ITEMS.registerSimpleBlockItem(HEARTH);
    public static final DeferredBlock<BellowsBlock> BELLOWS = BLOCKS.registerBlock("bellows", BellowsBlock::new,
            p -> p.strength(1f).sound(SoundType.WOOD).mapColor(MapColor.WOOD).noOcclusion().ignitedByLava());
    public static final DeferredItem<BlockItem> BELLOWS_ITEM = ITEMS.registerSimpleBlockItem(BELLOWS);
    public static final DeferredBlock<ShelfBlock> SHELF = BLOCKS.registerBlock("forge_shelf", ShelfBlock::new,
            p -> p.strength(2f, 6f).sound(SoundType.STONE).mapColor(MapColor.COLOR_RED).requiresCorrectToolForDrops().noOcclusion());
    public static final DeferredItem<BlockItem> SHELF_ITEM = ITEMS.registerSimpleBlockItem(SHELF);
    public static final DeferredBlock<net.minecraft.world.level.block.Block> FIRE_BRICKS = BLOCKS.registerSimpleBlock("fire_bricks",
            p -> p.strength(2f, 6f).sound(SoundType.STONE).mapColor(MapColor.SAND).requiresCorrectToolForDrops());
    public static final DeferredItem<BlockItem> FIRE_BRICKS_ITEM = ITEMS.registerSimpleBlockItem(FIRE_BRICKS);
    public static final DeferredBlock<SmelterShaftBlock> SMELTER_SHAFT = BLOCKS.registerBlock("smelter_shaft", SmelterShaftBlock::new,
            p -> p.strength(2f, 6f).sound(SoundType.STONE).mapColor(MapColor.SAND).requiresCorrectToolForDrops().noOcclusion()
                    .isSuffocating((s, l, q) -> false).isViewBlocking((s, l, q, a) -> false));
    public static final DeferredBlock<SmelterBlock> SMELTER = BLOCKS.registerBlock("smelter", SmelterBlock::new,
            p -> p.strength(2f, 6f).sound(SoundType.STONE).mapColor(MapColor.SAND).requiresCorrectToolForDrops()
                    .lightLevel(s -> s.getValue(SmelterBlock.LIT) ? Math.max(9, s.getValue(SmelterBlock.HEAT) * 2) : s.getValue(SmelterBlock.HEAT)));
    public static final DeferredItem<BlockItem> SMELTER_ITEM = ITEMS.registerSimpleBlockItem(SMELTER);
    /** Where inlays are set and punched out. */
    public static final DeferredBlock<SettingBenchBlock> SETTING_BENCH = BLOCKS.registerBlock("setting_bench", SettingBenchBlock::new,
            p -> p.strength(2.5f).sound(SoundType.WOOD).mapColor(MapColor.WOOD).ignitedByLava());
    public static final DeferredItem<BlockItem> SETTING_BENCH_ITEM = ITEMS.registerSimpleBlockItem(SETTING_BENCH);
    public static final DeferredHolder<net.minecraft.world.inventory.MenuType<?>, net.minecraft.world.inventory.MenuType<SettingMenu>> SETTING_MENU = MENUS.register("setting_bench",
            () -> new net.minecraft.world.inventory.MenuType<>(SettingMenu::new, net.minecraft.world.flag.FeatureFlags.VANILLA_SET));
    public static final DeferredHolder<net.minecraft.world.inventory.MenuType<?>, net.minecraft.world.inventory.MenuType<SmelterMenu>> SMELTER_MENU = MENUS.register("smelter",
            () -> new net.minecraft.world.inventory.MenuType<>(SmelterMenu::new, net.minecraft.world.flag.FeatureFlags.VANILLA_SET));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SmelterBlockEntity>> SMELTER_BE = BLOCK_ENTITIES.register("smelter",
            () -> new BlockEntityType<>(SmelterBlockEntity::new, SMELTER.get()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<HearthBlockEntity>> HEARTH_BE = BLOCK_ENTITIES.register("hearth",
            () -> new BlockEntityType<>(HearthBlockEntity::new, HEARTH.get()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ShelfBlockEntity>> SHELF_BE = BLOCK_ENTITIES.register("forge_shelf",
            () -> new BlockEntityType<>(ShelfBlockEntity::new, SHELF.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CrucibleBlockEntity>> CRUCIBLE_BE = BLOCK_ENTITIES.register("crucible",
            () -> new BlockEntityType<>(CrucibleBlockEntity::new, CRUCIBLE.get(), SMALL_CRUCIBLE.get()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MouldBlockEntity>> MOULD_BE = BLOCK_ENTITIES.register("mould",
            () -> new BlockEntityType<>(MouldBlockEntity::new, mouldBlocks().toArray(net.minecraft.world.level.block.Block[]::new)));

    // ----- items -----

    public static final DeferredItem<PartItem> ALLOY_INGOT = ITEMS.registerItem("alloy_ingot", p -> new PartItem(null, p));
    public static final DeferredItem<PartItem> METAL_CAKE = ITEMS.registerItem("metal_cake", p -> new PartItem(null, p), p -> p.stacksTo(16));
    public static final DeferredItem<PartItem> SLAG = ITEMS.registerItem("slag", p -> new PartItem(null, p));
    /** A ninth of a piece of charcoal or coal, for adding carbon to a crucible in fine steps. */
    public static final DeferredItem<Item> CHARCOAL_PIECE = ITEMS.registerItem("charcoal_piece", Item::new);
    public static final DeferredItem<Item> COAL_PIECE = ITEMS.registerItem("coal_piece", Item::new);
    public static final DeferredItem<Item> UNFIRED_FIRE_BRICK = ITEMS.registerItem("unfired_fire_brick", Item::new);
    public static final DeferredItem<Item> FIRE_BRICK = ITEMS.registerItem("fire_brick", Item::new);
    public static final DeferredItem<Item> HANDLE_ITEM = ITEMS.registerItem("handle", Item::new);
    /** Knocks one inlay out at the setting bench, destroying it. */
    public static final DeferredItem<Item> PUNCH = ITEMS.registerItem("inlay_punch", Item::new, p -> p.durability(64));
    /** Salt cementation (see {@link Cementation}): the pot, the pot packed with metal and cement, and the cement afterwards, which holds the silver. */
    public static final DeferredItem<Item> CEMENTATION_POT = ITEMS.registerItem("cementation_pot", Item::new, p -> p.stacksTo(16));
    public static final DeferredItem<PartItem> PACKED_POT = ITEMS.registerItem("packed_cementation_pot", p -> new PartItem(null, p), p -> p.stacksTo(1));
    public static final DeferredItem<PartItem> SPENT_CEMENT = ITEMS.registerItem("spent_cement", p -> new PartItem(null, p), p -> p.stacksTo(1));
    /** A black stone that takes a streak: reads gold and silver, roughly. */
    public static final DeferredItem<Item> TOUCHSTONE = ITEMS.registerItem("touchstone", Item::new, p -> p.stacksTo(1));
    /** A mint-green phosphate crystal, very rare: found now and then when slag is composted. */
    public static final DeferredItem<Item> PHOSPHOPHYLLITE = ITEMS.registerItem("phosphophyllite", Item::new);
    /** A salt crystal that only stays solid in the cold: found in ice. */
    public static final DeferredItem<Item> ANTARCTICITE = ITEMS.registerItem("antarcticite", Item::new);
    /** Antarcticite as found in the world (see {@link AntarcticiteFeature}). */
    public static final DeferredBlock<AntarcticiteCrystalBlock> ANTARCTICITE_CRYSTAL = BLOCKS.registerBlock("antarcticite_crystal", AntarcticiteCrystalBlock::new,
            p -> p.strength(0.5f).noCollision().noOcclusion().randomTicks().sound(SoundType.AMETHYST_CLUSTER).lightLevel(s -> 2).mapColor(MapColor.ICE)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.POPPED));
    public static final DeferredRegister<com.mojang.serialization.MapCodec<? extends net.minecraft.world.level.levelgen.feature.Feature>> FEATURE_TYPES =
            DeferredRegister.create(Registries.FEATURE_TYPE, Wrought.MODID);
    public static final DeferredHolder<com.mojang.serialization.MapCodec<? extends net.minecraft.world.level.levelgen.feature.Feature>, com.mojang.serialization.MapCodec<AntarcticiteFeature>> ANTARCTICITE_FEATURE =
            FEATURE_TYPES.register("antarcticite", () -> AntarcticiteFeature.CODEC);
    /** The compressed egg chain (see {@link EggChainRecipe}): each is nine of the one before, and all throw like an egg. */
    public static final List<String> DENSE_EGG_NAMES = List.of("dense_egg", "denser_egg", "densest_egg", "impossible_egg");
    public static final List<DeferredItem<net.minecraft.world.item.EggItem>> DENSE_EGGS = DENSE_EGG_NAMES.stream()
            .map(n -> ITEMS.registerItem(n, net.minecraft.world.item.EggItem::new, p -> p.stacksTo(16))).toList();
    /** Rendered fat: a handle finish, and three of it fill a cauldron for the oil-type quench. */
    public static final DeferredItem<Item> TALLOW = ITEMS.registerItem("tallow", Item::new);
    public static final DeferredBlock<TallowCauldronBlock> TALLOW_CAULDRON = BLOCKS.registerBlock("tallow_cauldron", TallowCauldronBlock::new,
            p -> p.strength(2f).requiresCorrectToolForDrops().noOcclusion().mapColor(MapColor.STONE));
    /** The secret sword (see {@link Nothing}). */
    public static final DeferredItem<Item> RETURN_TO_NOTHING = ITEMS.registerItem("return_to_nothing", Item::new,
            p -> p.stacksTo(1).rarity(net.minecraft.world.item.Rarity.EPIC).fireResistant().component(DataComponents.ATTRIBUTE_MODIFIERS, Nothing.attributes()));
    /** Inlay pieces that are made, not found (see {@link Inlays}). */
    public static final DeferredItem<Item> MUTED_SHRIEKER = ITEMS.registerItem("muted_shrieker", Item::new);
    public static final DeferredItem<Item> FEATHER_CHARM = ITEMS.registerItem("feather_charm", Item::new);
    public static final DeferredItem<Item> FERTILIZER_CHARM = ITEMS.registerItem("fertilizer_charm", Item::new);
    public static final DeferredItem<Item> GUNPOWDER_INJECTOR = ITEMS.registerItem("gunpowder_injector", Item::new);
    public static final Map<net.minecraft.world.item.DyeColor, DeferredItem<Item>> GLOW_GEMS = new EnumMap<>(net.minecraft.world.item.DyeColor.class);
    /** The Pleiades: a nether star worked with one more thing (Merope is found, not crafted). */
    public static final List<String> STAR_NAMES = List.of("maia", "electra", "sterope", "alcyone", "celaeno", "taygeta", "merope", "atlas", "pleione");
    public static final Map<String, DeferredItem<Item>> STARS = new java.util.LinkedHashMap<>();
    public static final DeferredItem<Item> HAMMER = ITEMS.registerItem("smithing_hammer", Item::new, p -> p.durability(250));
    public static final Map<ToolType, DeferredItem<PartItem>> HEADS = new EnumMap<>(ToolType.class);
    public static final Map<ToolType, DeferredItem<ForgedToolItem>> TOOLS = new EnumMap<>(ToolType.class);

    static {
        for (String star : STAR_NAMES) STARS.put(star, ITEMS.registerItem(star + "_star", Item::new, p -> p.rarity(net.minecraft.world.item.Rarity.RARE).component(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true)));
        for (net.minecraft.world.item.DyeColor c : net.minecraft.world.item.DyeColor.values()) GLOW_GEMS.put(c, ITEMS.registerItem(c.getName() + "_glow_gem", Item::new));
        for (ToolType t : ToolType.values()) {
            HEADS.put(t, ITEMS.registerItem(t.part, p -> new PartItem(t, p), p -> p.stacksTo(16)));
            TOOLS.put(t, ITEMS.registerItem("forged_" + t.name, p -> new ForgedToolItem(t, p), p -> switch (t) {
                case PICKAXE, SLEDGEHAMMER -> p.pickaxe(ToolMaterial.IRON, t.attack, t.speed);
                case AXE, PICKAXE_AXE, SHOVEL_AXE -> p.axe(ToolMaterial.IRON, t.attack, t.speed);
                case SHOVEL, SHOVEL_PICKAXE -> p.shovel(ToolMaterial.IRON, t.attack, t.speed);
                case HOE, SHOVEL_HOE, SCYTHE -> p.hoe(ToolMaterial.IRON, t.attack, t.speed);
                case SPEAR -> p.spear(ToolMaterial.IRON, 0.95F, 0.95F, 0.6F, 2.5F, 11.0F, 6.75F, 5.1F, 11.25F, 4.6F);
                case SWORD, KATANA, DAGGER, BATTLEAXE, GREATSWORD, NAGINATA, ULTRA_GREATSWORD, OODACHI -> p.sword(ToolMaterial.IRON, t.attack, t.speed);
                case GREATSHIELD -> p.durability(336).component(DataComponents.BREAK_SOUND, net.minecraft.sounds.SoundEvents.SHIELD_BREAK);
            }));
        }
    }

    // ----- recipes and tab -----

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<AssemblyRecipe>> ASSEMBLY = SERIALIZERS.register("assembly", () -> AssemblyRecipe.SERIALIZER);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<EggChainRecipe>> EGG_CHAIN = SERIALIZERS.register("egg_chain", () -> EggChainRecipe.SERIALIZER);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<FinishRecipe>> FINISHING = SERIALIZERS.register("finish", () -> FinishRecipe.SERIALIZER);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("wrought", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.wrought"))
            .icon(() -> new ItemStack(CRUCIBLE_ITEM.get()))
            .displayItems((params, out) -> out.acceptAll(Showcase.all(params.holders())))
            .build());

    public static void register(IEventBus modBus, IEventBus gameBus) {
        BLOCK_ENTITIES.register(modBus);
        FEATURE_TYPES.register(modBus);
        SERIALIZERS.register(modBus);
        TABS.register(modBus);
        MENUS.register(modBus);
        gameBus.addListener(MetalSources::onBlockDrops);
        gameBus.addListener(AnvilWork::onRightClickBlock);
        gameBus.addListener(SparkTest::onRightClickBlock);
        gameBus.addListener(Inlays::onDamage);
        gameBus.addListener(Inlays::onHit);
        gameBus.addListener(Inlays::onDeath);
        gameBus.addListener(Inlays::onDrops);
        gameBus.addListener(Inlays::onPlayerTick);
        gameBus.addListener(Abilities::onUseItem);
        gameBus.addListener(Abilities::onUseBlock);
        gameBus.addListener(Abilities::onUseEntity);
        gameBus.addListener(Abilities::onShieldBlock);
        gameBus.addListener(net.neoforged.bus.api.EventPriority.LOW, Handles::onShieldBlock);
        gameBus.addListener(net.neoforged.bus.api.EventPriority.HIGH, Abilities::onParry);
        gameBus.addListener(Abilities::onCritical);
        gameBus.addListener(Abilities::onPlayerTick);
        gameBus.addListener(Inlays::onKnockback);
        gameBus.addListener(net.neoforged.bus.api.EventPriority.LOW, Inlays::onFatal);
        gameBus.addListener(Inlays::onEnchantmentLevel);
        gameBus.addListener(Inlays::onTarget);
        gameBus.addListener(net.neoforged.bus.api.EventPriority.HIGH, Inlays::onPlayerDrops);
        gameBus.addListener(Inlays::onRespawn);
        gameBus.addListener(Inlays::onSilkTouch);
        gameBus.addListener(Inlays::onBreak);
        gameBus.addListener(Inlays::onHide);
        gameBus.addListener(Inlays::onBreakSpeed);
        gameBus.addListener(Inlays::onMending);
        gameBus.addListener(Inlays::onPickupXp);
        gameBus.addListener(Gadgets::onUseComposter);
        gameBus.addListener(net.neoforged.bus.api.EventPriority.HIGH, Inlays::onDefend);
        gameBus.addListener(Inlays::onLuck);
        gameBus.addListener(Inlays::onVisibility);
        gameBus.addListener(Gadgets::onStruck);
        gameBus.addListener(Gadgets::onItemTick);
        modBus.addListener(ToolKey::register);
        gameBus.addListener(Additives::onDamage);
        gameBus.addListener(Additives::onHit);
        gameBus.addListener(Additives::onKnockback);
        gameBus.addListener(Additives::onBreakSpeed);
        gameBus.addListener(Additives::onEnchantmentLevel);
        gameBus.addListener(Additives::onTarget);
        gameBus.addListener(Additives::onPlayerTick);
        gameBus.addListener(Additives::onMeetMerchant);
        gameBus.addListener(Cementation::onUse);
        gameBus.addListener(Inlays::onAnvil);
        gameBus.addListener(Handles::onPlayerTick);
        gameBus.addListener(Frost::onEntityTick);
        gameBus.addListener(Frost::onDamage);
        gameBus.addListener(Frost::onBreakSpeed);
        gameBus.addListener(net.neoforged.bus.api.EventPriority.LOWEST, Nothing::onDamage);
        gameBus.addListener(Nothing::onDrops);
        gameBus.addListener(Handles::onGameEvent);
        gameBus.addListener(TallowCauldronBlock::onUseCauldron);
        gameBus.addListener(Quenching::onDamage);
        gameBus.addListener(Cementation::onTouchstone);
        gameBus.addListener(Gadgets::onServerTick);
        gameBus.addListener(Gadgets::onJoin);
        gameBus.addListener(Gadgets::onLogout);
        gameBus.addListener(Gadgets::onServerStopping);
        gameBus.addListener(Gadgets::onTarget);
        gameBus.addListener(Gadgets::onBlockDrops);
        gameBus.addListener(net.neoforged.bus.api.EventPriority.LOW, AreaTools::onBreak);
        gameBus.addListener(Forge::tooltip);
        gameBus.addListener(Quenching::onEntityTick);
        modBus.addListener(Forge::defaultComponents);
    }

    /** Forged tools take no enchantments and aren't mended with ingots on the anvil: they are repaired by reworking. */
    static void defaultComponents(net.neoforged.neoforge.event.ModifyDefaultComponentsEvent event) {
        for (var tool : TOOLS.values())
            event.modify(tool, (components, context, item) -> components.set(DataComponents.ENCHANTABLE, null).set(DataComponents.REPAIRABLE, null));
    }

    // ----- helpers -----

    /** A cake of metal (a short pour or the contents of a broken crucible). */
    public static ItemStack cake(Metal m, int nuggets, double celsius, long now) {
        ItemStack s = new ItemStack(METAL_CAKE.get());
        s.set(METAL.get(), m);
        s.set(AMOUNT.get(), nuggets);
        name(s, m, "cake");
        if (celsius >= Heat.COLD) s.set(HEAT.get(), new Heat((float) celsius, now));
        return s;
    }

    /** Names a piece by its metal: "Copper-gold alloy pickaxe head". */
    public static void name(ItemStack s, Metal m, String noun) {
        s.set(DataComponents.ITEM_NAME, Component.literal(capital(m.shortName() + " " + noun.replace('_', ' '))));
    }

    public static ItemStack handle(String wood) {
        ItemStack s = new ItemStack(HANDLE_ITEM.get());
        s.set(HANDLE.get(), wood);
        s.set(DataComponents.ITEM_NAME, Component.literal(capital(wood.replace('_', ' ')) + " handle"));
        return s;
    }

    /** Puts metal, handle and stats on a tool stack. */
    public static void finishTool(ItemStack tool, ToolType type, Metal m, String wood, HolderLookup.@Nullable Provider registries) {
        tool.set(METAL.get(), m);
        tool.set(HANDLE.get(), wood);
        name(tool, m, type.name);
        tool.remove(HEAT.get());
        float scorch = tool.getOrDefault(SCORCH.get(), 0f);
        if (registries == null) {
            var server = ServerLifecycleHooks.getCurrentServer();
            if (server != null) registries = server.registryAccess();
        }
        ToolStats stats = ToolStats.of(m, wood, scorch).withInlays(tool);
        if (registries != null) stats.apply(tool, type, wood, registries);
        else stats.apply(tool, type, wood, null);
    }

    /** A short line over the hotbar, or (overlay false) a reading in chat, where long text wraps and stays. */
    public static void say(net.minecraft.world.entity.player.Player player, Component message, boolean overlay) {
        if (overlay) player.sendOverlayMessage(message);
        else player.sendSystemMessage(message);
    }

    /** The overworld's game time, for heat worked out outside a level (recipes). */
    public static long gameTime() {
        var server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? 0 : server.overworld().getGameTime();
    }

    /** Into the inventory, or dropped at the player's feet. */
    public static void give(net.minecraft.world.entity.player.Player player, ItemStack stack) {
        if (!player.getInventory().add(stack)) player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
    }

    // ----- tooltips -----

    static void tooltip(ItemTooltipEvent event) {
        ItemStack s = event.getItemStack();
        List<Component> lines = event.getToolTip();
        List<Component> add = new ArrayList<>();
        String note = MetalSources.note(s);
        if (note != null) add.add(Component.literal(note).withStyle(ChatFormatting.GRAY));
        Metal m = s.get(METAL.get());
        boolean ours = s.getItem() instanceof PartItem || s.getItem() instanceof ForgedToolItem;
        if (m != null && ours) {
            add.add(Component.literal(m.describe()).withStyle(ChatFormatting.GRAY));
            String how = m.finish() == MetalLook.Finish.FORGED ? "Hot-forged" : "Cast";
            if (m.work() > 0) how += String.format(Locale.ROOT, ", cold-hammered %.0f%%", m.work() * 100);
            if (m.isQuenched()) how += ", quenched in " + m.quench().replace('_', ' ')
                    + (m.temperC() >= 100 ? String.format(Locale.ROOT, ", tempered at %d C (%s)", m.temperC(), io.github.alexlacy.wrought.metal.Steel.temperColour(m.temperC())) : ", not tempered");
            if (m.inclusions() > 0.001f) how += String.format(Locale.ROOT, ", %.1f%% inclusions", m.inclusions() * 100);
            add.add(Component.literal(how).withStyle(ChatFormatting.GRAY));
            if (m.flaw().equals(Metal.CRACKED)) add.add(Component.literal("Cracked: remelt it").withStyle(ChatFormatting.RED));
            if (m.flaw().equals(Metal.WARPED)) add.add(Component.literal("Warped: heat it and hammer it true").withStyle(ChatFormatting.YELLOW));
            if (s.getItem() instanceof PartItem part && !m.isQuenched()) {
                double crit = Thermal.hardensAbove(m);
                if (!Double.isNaN(crit)) {
                    float section = part.type() == null ? 0.5f : part.type().section;
                    add.add(Component.literal(String.format(Locale.ROOT, (Thermal.steel(m) != null ? "Steel" : "Carbon " + m.shortName()) + ": hardens if quenched from above %.0f C (crack risk in water about %.0f%%)", crit,
                            100 * Thermal.crackRisk(m, "water", section))).withStyle(ChatFormatting.GRAY));
                }
            }
            for (String flaw : m.properties().flaws()) add.add(Component.literal(capital(flaw)).withStyle(ChatFormatting.DARK_RED));
            Integer amount = s.get(AMOUNT.get());
            if (amount != null) add.add(Component.literal(CrucibleBlockEntity.ingots(amount) + " ingots of metal").withStyle(ChatFormatting.GRAY));
            if (s.getItem() instanceof PartItem p && p.type() != null || s.getItem() instanceof ForgedToolItem) {
                String wood = s.getOrDefault(HANDLE.get(), "oak");
                ToolStats st = ToolStats.of(m, wood, s.getOrDefault(SCORCH.get(), 0f)).withInlays(s);
                String head = s.getItem() instanceof ForgedToolItem ? "" : "As a tool: ";
                add.add(Component.literal(String.format(Locale.ROOT, "%sedge %.0f HV, toughness %.2f: mines like %s, %d uses%s", head, st.edgeHv(),
                        st.toughness(), st.level().label, st.durability(), st.brittle() ? ", brittle (chips)" : "")).withStyle(ChatFormatting.DARK_GRAY));
                if (s.getItem() instanceof ForgedToolItem) {
                    float scorch = s.getOrDefault(SCORCH.get(), 0f);
                    add.add(Component.literal("Handle: " + wood.replace('_', ' ') + (scorch > 0
                            ? String.format(Locale.ROOT, ", scorched %.0f%% (fitted hot)", scorch * 100) : "")
                            + (Handles.PERKS.containsKey(wood) ? ". " + Handles.PERKS.get(wood) : "")).withStyle(ChatFormatting.GRAY));
                    int finish = s.getOrDefault(FINISH.get(), 0);
                    add.add(Component.literal(finish > 0 ? "Finished: the handle spares the tool some wear (" + finish + " uses left)"
                            : "Bare handle: craft with tallow or honeycomb to finish it").withStyle(ChatFormatting.GRAY));
                    double light = Quenching.lightBonus(m, 0) > 0 ? 1 : Quenching.lightBonus(m, 15) > 0 ? 2 : 0;
                    if (light == 1) add.add(Component.literal("Dark water: hits harder the darker it is").withStyle(ChatFormatting.DARK_AQUA));
                    if (light == 2) add.add(Component.literal("Brightwater: hits harder the brighter it is, and glows faintly").withStyle(ChatFormatting.YELLOW));
                }
                ToolType inlaid = s.getItem() instanceof PartItem pt ? pt.type() : ((ForgedToolItem) s.getItem()).type();
                List<Inlays.Inlay> inlays = Inlays.of(s);
                for (Inlays.Inlay i : inlays) add.add(Component.literal("Inlaid " + i.label + ": " + i.effect
                        + (i == Inlays.Inlay.GUNPOWDER_INJECTOR ? " (" + s.getOrDefault(INJECTOR_USES.get(), Gadgets.INJECTOR_MAX) + " uses left)" : "")).withStyle(ChatFormatting.AQUA));
                int free = Inlays.free(s);
                if (free > 0) add.add(Component.literal(free + " inlay slot" + (free == 1 ? "" : "s") + " free").withStyle(ChatFormatting.DARK_GRAY));
                add.add(Component.literal("Placeholder numbers until the balance pass").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
            }
        }
        if (m != null && ours) for (String line : Additives.describe(m)) add.add(Component.literal(line).withStyle(ChatFormatting.LIGHT_PURPLE));
        Additives.Additive additive = Additives.from(s);
        if (additive != null) add.add(Component.literal("Additive, in molten metal: " + additive.effect + ". Costs toughness").withStyle(ChatFormatting.DARK_PURPLE));
        if (!ours && additive == null) MetalSources.of(s).filter(c -> c.nuggets() > 0).ifPresent(c -> add.add(Component.literal(String.format(Locale.ROOT, "Melts down to %s ingot%s of %s%s",
                CrucibleBlockEntity.ingots(c.nuggets()), c.nuggets() == 9 ? "" : "s", c.metal().describe(),
                MetalSources.isRawOre(s) ? " in a crucible, where most of the ore is lost as dross. A smelter gets it all" : c.dross() > 0 ? ", with some dross" : "")).withStyle(ChatFormatting.GRAY)));
        if (s.is(HANDLE_ITEM.get())) {
            String wood = s.getOrDefault(HANDLE.get(), "oak");
            add.add(Component.literal(wood.replace('_', ' ') + " wood" + (Handles.PERKS.containsKey(wood) ? ". " + Handles.PERKS.get(wood) : "")).withStyle(ChatFormatting.GRAY));
        }
        if (m != null && Frost.icy(s)) add.add(Component.literal(Frost.slushy(s) ? "Slushy: useless until it refreezes in the cold"
                : "Antarcticite: frosts what it hits while frozen. Goes slushy outside the cold; boils away in the Nether").withStyle(Frost.slushy(s) ? ChatFormatting.RED : ChatFormatting.AQUA));
        if (s.is(TALLOW.get())) add.add(Component.literal("Craft with a forged tool to finish its handle. Three fill a cauldron: a gentle quench").withStyle(ChatFormatting.GRAY));
        Heat h = s.get(HEAT.get());
        if (h != null && event.getContext().level() != null) {
            double c = h.at(event.getContext().level().getGameTime());
            if (c >= Heat.COLD) add.add(Component.literal(String.format(Locale.ROOT, "%s (%.0f C)", capital(Heat.describe(c)), c)).withStyle(ChatFormatting.GOLD));
        }
        if (s.getItem() instanceof BlockItem bi && bi.getBlock() instanceof MouldBlock mb) {
            int left = MouldBlockEntity.LIFE - s.getOrDefault(POURS.get(), 0);
            add.add(Component.literal(String.format(Locale.ROOT, "Holds %s ingot%s. Good for %d more pour%s", CrucibleBlockEntity.ingots(mb.shape().nuggets),
                    mb.shape().nuggets == 9 ? "" : "s", left, left == 1 ? "" : "s")).withStyle(ChatFormatting.GRAY));
            if (mb.side() != MouldBlock.Side.WHOLE) add.add(Component.literal("Half a mould: set the " + (mb.side() == MouldBlock.Side.LEFT ? "right" : "left")
                    + " half beside it. It holds two crucibles' worth: pour both at once, or run it hot from a smelter's tap").withStyle(ChatFormatting.GRAY));
        }
        if (s.is(SETTING_BENCH_ITEM.get())) add.add(Component.literal("Sets inlays into a head or a finished tool, each in the slot you choose").withStyle(ChatFormatting.GRAY));
        if (s.is(CEMENTATION_POT.get())) add.add(Component.literal("Parts silver from gold. Use it with a cold piece of metal in the other hand, and sand and a clay ball in your pack").withStyle(ChatFormatting.GRAY));
        if (s.is(PACKED_POT.get())) add.add(Component.literal(Cementation.describe(s)).withStyle(ChatFormatting.GRAY));
        if (s.is(SPENT_CEMENT.get())) add.add(Component.literal("Cement that has drawn silver out of gold. Melt it down for the silver").withStyle(ChatFormatting.GRAY));
        if (s.is(TOUCHSTONE.get())) add.add(Component.literal("Use it with a piece of metal in the other hand: the streak shows its gold and silver, roughly").withStyle(ChatFormatting.GRAY));
        if (s.is(PUNCH.get())) add.add(Component.literal("At a setting bench, click a set inlay with this to knock it out. The inlay is destroyed").withStyle(ChatFormatting.GRAY));
        Inlays.Inlay made = ours ? null : Inlays.from(s);
        if (made != null) add.add(Component.literal("Inlay: " + made.effect).withStyle(ChatFormatting.DARK_AQUA));
        if (s.is(HEARTH_ITEM.get())) add.add(Component.literal("Burns charcoal or coal; light it with flint and steel. A crucible sits on top").withStyle(ChatFormatting.GRAY));
        if (s.is(BELLOWS_ITEM.get())) add.add(Component.literal("Against a hearth: pump for steel heat. Against a crucible: blows carbon out of molten iron").withStyle(ChatFormatting.GRAY));
        if (s.is(SHELF_ITEM.get())) add.add(Component.literal("Set it against a hearth: one place in the fire, one on the warm ledge for tempering").withStyle(ChatFormatting.GRAY));
        if (s.is(SMELTER_ITEM.get())) add.add(Component.literal("One corner of a two-by-two shaft of fire bricks, up to five layers above the base. Charge it at the top, pump it, tap the slag, then the metal").withStyle(ChatFormatting.GRAY));
        if (s.is(FIRE_BRICKS_ITEM.get())) add.add(Component.literal("Builds a smelter's shaft: taller holds more and runs hotter").withStyle(ChatFormatting.GRAY));
        if (s.is(UNFIRED_FIRE_BRICK.get())) add.add(Component.literal("Fire it in a furnace").withStyle(ChatFormatting.GRAY));
        if (s.is(CHARCOAL_PIECE.get()) || s.is(COAL_PIECE.get()) || s.is(net.minecraft.world.item.Items.CHARCOAL) || s.is(net.minecraft.world.item.Items.COAL))
            add.add(Component.literal(s.is(COAL_PIECE.get()) || s.is(net.minecraft.world.item.Items.COAL)
                    ? "In a crucible: carbon for steel, but coal brings sulfur" : "In a crucible: clean carbon for steel").withStyle(ChatFormatting.GRAY));
        if (s.is(SMALL_CRUCIBLE_ITEM.get())) {
            MeltBlockEntity.Contents c = s.get(CONTENTS.get());
            if (c == null) add.add(Component.literal("Holds 2 ingots, for precise mixes. Keeps its contents when picked up").withStyle(ChatFormatting.GRAY));
            else {
                double now = event.getContext().level() == null ? c.celsius()
                        : Heat.cool(c.celsius(), Math.max(0, event.getContext().level().getGameTime() - c.since()), 20 * MeltBlockEntity.coolingSeconds(c.nuggets()));
                add.add(Component.literal(String.format(Locale.ROOT, "Holds %s ingot%s of metal", CrucibleBlockEntity.ingots(c.nuggets()), c.nuggets() == 9 ? "" : "s")
                        + (c.pool().isEmpty() ? "" : ": " + Metal.cast(c.pool(), c.inclusions()).describe())).withStyle(ChatFormatting.GRAY));
                if (now >= Heat.COLD) add.add(Component.literal(String.format(Locale.ROOT, "%s (%.0f C)", capital(Heat.describe(now)), now)).withStyle(ChatFormatting.GOLD));
            }
        }
        if (s.is(CRUCIBLE_ITEM.get())) add.add(Component.literal("Holds 9 ingots. Set it on fire or lava; toss metal in").withStyle(ChatFormatting.GRAY));
        lines.addAll(Math.min(1, lines.size()), add);
    }

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
