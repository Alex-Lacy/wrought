package io.github.alexlacy.wrought;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

/**
 * Wrought, a realistic metalworking mod, rebuilt from a clean slate. The mod loads and adds nothing to the game yet;
 * each step of the process is added and tested on its own. The previous version is release v0.1.0-beta.9 (commit
 * b03db33); see REBUILD.md for what is worth reusing from it.
 */
@Mod(Wrought.MODID)
public class Wrought {
    public static final String MODID = "wrought";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Wrought(IEventBus modBus, ModContainer container) {
        LOGGER.info("Wrought loaded (clean slate, nothing registered yet)");
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MODID, path);
    }
}
