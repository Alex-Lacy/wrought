package io.github.alexlacy.wrought;

import io.github.alexlacy.wrought.smelt.BloomeryContent;
import io.github.alexlacy.wrought.smith.Pieces;
import io.github.alexlacy.wrought.smith.SmithContent;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Wrought's own creative tab. This build is the anvil feel check, so the tab holds only the smithy, in the order you use
 * it. The ore, sorting, roasting and bloomery blocks and items are still registered but are left out.
 */
public final class WroughtTab {
    private WroughtTab() {}

    static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Wrought.MODID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("wrought", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.wrought"))
            .icon(() -> new ItemStack(SmithContent.STONE_ANVIL_ITEM.get()))
            .displayItems((params, out) -> {
                out.accept(SmithContent.FORGE_ITEM.get());
                out.accept(BloomeryContent.BELLOWS_ITEM.get());
                out.accept(SmithContent.STONE_ANVIL_ITEM.get());
                out.accept(BloomeryContent.TONGS.get());
                out.accept(SmithContent.STONE_HAMMER.get());
                out.accept(SmithContent.PUNCH.get());
                out.accept(SmithContent.PICK_HEAD_PATTERN.get());
                out.accept(Pieces.newBloom());
            })
            .build());

    static void register(IEventBus modBus) {
        TABS.register(modBus);
    }
}
