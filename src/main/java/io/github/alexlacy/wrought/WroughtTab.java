package io.github.alexlacy.wrought;

import io.github.alexlacy.wrought.roast.RoastingContent;
import io.github.alexlacy.wrought.sort.SortingContent;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Wrought's own creative tab, holding the mod's blocks in the order you use them. */
public final class WroughtTab {
    private WroughtTab() {}

    static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Wrought.MODID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("wrought", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.wrought"))
            .icon(() -> new ItemStack(SortingContent.SORTING_BENCH_ITEM.get()))
            .displayItems((params, out) -> {
                out.accept(SortingContent.SORTING_BENCH_ITEM.get());
                out.accept(RoastingContent.ROASTING_KILN_ITEM.get());
                out.accept(io.github.alexlacy.wrought.smelt.BloomeryContent.BLOOMERY_ITEM.get());
                out.accept(io.github.alexlacy.wrought.smelt.BloomeryContent.BELLOWS_ITEM.get());
                out.accept(io.github.alexlacy.wrought.smelt.BloomeryContent.REINFORCED_BELLOWS_ITEM.get());
                out.accept(io.github.alexlacy.wrought.smelt.BloomeryContent.TAPPING_ROD.get());
                out.accept(io.github.alexlacy.wrought.smelt.BloomeryContent.TONGS.get());
            })
            .build());

    static void register(IEventBus modBus) {
        TABS.register(modBus);
    }
}
