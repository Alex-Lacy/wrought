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
 * Wrought, a forging mod: metal is melted, alloyed, cast, worked and heat-treated, and what a piece can do comes from
 * what is in it (see the forge package, and the metal package for the alloy model). The spike package holds what grew
 * out of the early feasibility spikes and is still in use: the hihiirokane ore under the lowered floor, and
 * antarcticite's climate.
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
