package io.github.alexlacy.wrought;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import io.github.alexlacy.wrought.ore.Ores;
import org.slf4j.Logger;

/**
 * Wrought, a realistic metalworking mod, rebuilt from a clean slate. Each step of the process is added and tested on its
 * own. So far: ore types (the ore package), the sorting bench (sort), roasting (roast), the bloomery (smelt) and the
 * smithy (smith), which is the anvil feel check: forge, stone anvil, hammer and one pick head. The previous version is release v0.1.0-beta.9 (commit
 * b03db33); see REBUILD.md for what is worth reusing from it.
 */
@Mod(Wrought.MODID)
public class Wrought {
    public static final String MODID = "wrought";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Wrought(IEventBus modBus, ModContainer container) {
        Ores.register(modBus, NeoForge.EVENT_BUS);
        io.github.alexlacy.wrought.sort.SortingContent.register(modBus, NeoForge.EVENT_BUS);
        io.github.alexlacy.wrought.roast.RoastingContent.register(modBus, NeoForge.EVENT_BUS);
        io.github.alexlacy.wrought.smelt.BloomeryContent.register(modBus, NeoForge.EVENT_BUS);
        io.github.alexlacy.wrought.smith.SmithContent.register(modBus, NeoForge.EVENT_BUS);
        WroughtTab.register(modBus);
        LOGGER.info("Wrought loaded");
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MODID, path);
    }
}
