package wrought.ore;

import wrought.Wrought;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Ore types: raw iron, copper and gold carry the ore type of the biome they were mined in, an assay of minerals that
 * the simulation turns into elements. Vanilla ingots, nuggets and blocks stay plain trade grade.
 */
public final class Ores {
    private Ores() {}

    static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, Wrought.MODID);

    static {
        SERIALIZERS.register("keep_ore", () -> KeepOreRecipe.SERIALIZER);
    }

    public static void register(IEventBus modBus, IEventBus gameBus) {
        OreComponents.COMPONENTS.register(modBus);
        SERIALIZERS.register(modBus);
        modBus.addListener(OreData::registries);
        modBus.addListener(OreData::dataMaps);
        modBus.addListener(OrePieces::registerPayloads);
        gameBus.addListener(OrePieces::onReload);
        gameBus.addListener(OrePieces::onSync);
        gameBus.addListener(OreDrops::onBlockDrops);
        gameBus.addListener(KnownOreBlocks::onRightClick);
        gameBus.addListener(Ores::commands);
        OreGameTests.register(modBus);
    }

    private static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("wrought")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(OreChestCommand.build())
                .then(wrought.smith.SmithyCommand.build())
                .then(Commands.literal("hints").then(Commands.literal("reset").executes(c -> {
                    wrought.bloomery.Hint.reset(c.getSource().getPlayerOrException());
                    c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.translatable("commands.wrought.hints.reset"), false);
                    return 1;
                }))));
    }
}
