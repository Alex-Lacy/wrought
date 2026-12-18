package io.github.alexlacy.wrought.client;

import io.github.alexlacy.wrought.Wrought;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;

/** Client-only setup. */
@Mod(value = Wrought.MODID, dist = Dist.CLIENT)
public class WroughtClient {
    public WroughtClient(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(OreTooltip::onTooltip);
        modBus.addListener(WroughtClient::screens);
        SmithClient.register(modBus, NeoForge.EVENT_BUS);
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterItemModelsEvent event) -> event.register(ForgedItemModel.ID, ForgedItemModel.Unbaked.MAP_CODEC));
    }

    private static void screens(net.neoforged.neoforge.client.event.RegisterMenuScreensEvent event) {
        event.register(io.github.alexlacy.wrought.sort.SortingContent.SORTING_BENCH_MENU.get(), SortingBenchScreen::new);
        event.register(io.github.alexlacy.wrought.roast.RoastingContent.ROASTING_KILN_MENU.get(), RoastingKilnScreen::new);
        event.register(io.github.alexlacy.wrought.smelt.BloomeryContent.BLOOMERY_MENU.get(), BloomeryScreen::new);
    }
}
