package io.github.alexlacy.wrought;

import com.mojang.logging.LogUtils;
import io.github.alexlacy.wrought.spike.Spikes;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/**
 * Wrought, a forging mod. This build holds a first look at forged tools and their heads (tool package; no forging
 * yet) and the feasibility spikes for its hardest parts (see docs/spikes.md): generated metal looks, a floor lowered
 * under the bedrock for hihiirokane, and antarcticite that melts.
 */
@Mod(Wrought.MODID)
public class Wrought {
    public static final String MODID = "wrought";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Wrought(IEventBus modBus, ModContainer container) {
        Spikes.register(modBus, NeoForge.EVENT_BUS);
        io.github.alexlacy.wrought.forge.Forge.register(modBus, NeoForge.EVENT_BUS);
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MODID, path);
    }
}
