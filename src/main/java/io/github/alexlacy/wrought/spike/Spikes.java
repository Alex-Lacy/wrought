package io.github.alexlacy.wrought.spike;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import io.github.alexlacy.wrought.Wrought;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Everything the spikes register. */
public final class Spikes {
    private Spikes() {}

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Wrought.MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Wrought.MODID);
    public static final DeferredRegister<DataComponentType<?>> COMPONENTS = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, Wrought.MODID);
    public static final DeferredRegister<MapCodec<? extends Feature>> FEATURE_TYPES = DeferredRegister.create(Registries.FEATURE_TYPE, Wrought.MODID);

    // ----- spike 2: hihiirokane under a lowered floor -----

    public static final DeferredBlock<Block> HIHIIRO_ORE = BLOCKS.registerBlock("hihiiro_ore", Block::new,
            p -> p.strength(30f, 1200f).requiresCorrectToolForDrops().sound(SoundType.ANCIENT_DEBRIS).lightLevel(s -> 4).mapColor(MapColor.COLOR_RED));
    public static final DeferredItem<BlockItem> HIHIIRO_ORE_ITEM = ITEMS.registerSimpleBlockItem(HIHIIRO_ORE);
    public static final DeferredItem<Item> RAW_HIHIIROKANE = ITEMS.registerSimpleItem("raw_hihiirokane");
    public static final DeferredHolder<MapCodec<? extends Feature>, MapCodec<HihiiroOreFeature>> HIHIIRO_FEATURE = FEATURE_TYPES.register("hihiiro_ore",
            () -> HihiiroOreFeature.CODEC);

    // ----- spike 3: antarcticite melts outside the cold -----

    /** Seconds of warmth an antarcticite piece has taken (0 = frozen solid). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> WARMTH = COMPONENTS.register("warmth",
            () -> new DataComponentType.Builder<Integer>().persistent(Codec.intRange(0, 1000)).networkSynchronized(ByteBufCodecs.VAR_INT).build());
    /** Present while the piece is slushy and can't be used; the item model shows the dripping sprite. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> SLUSHY = COMPONENTS.register("slushy",
            () -> new DataComponentType.Builder<Boolean>().persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL).build());
    public static final DeferredItem<AntarcticiteItem> ANTARCTICITE_BLADE = ITEMS.registerItem("antarcticite_blade", AntarcticiteItem::new, p -> p.stacksTo(1));

    public static void register(IEventBus modBus, IEventBus gameBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        COMPONENTS.register(modBus);
        FEATURE_TYPES.register(modBus);
        SpikeGameTests.register(modBus);
        gameBus.addListener(SpikeCommands::register);
        // WROUGHT_INSPECT="wrought antarcticite 6": a dedicated server runs that command once it is up and stops (worldgen checks from a script)
        gameBus.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> {
            String command = System.getenv("WROUGHT_INSPECT");
            if (command == null || command.isBlank() || !e.getServer().isDedicatedServer()) return;
            for (String c : command.split(";")) e.getServer().getCommands().performPrefixedCommand(e.getServer().createCommandSourceStack(), c.trim());
            e.getServer().halt(false);
        });
        Antarcticite.register(gameBus);
    }
}
