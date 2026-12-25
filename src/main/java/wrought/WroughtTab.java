package wrought;

import wrought.bloomery.BloomeryContent;
import wrought.smith.Pieces;
import wrought.smith.SmithContent;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Wrought's own creative tab: the road from ore to a tool, in the order you use it. The roasting kiln is still registered
 * but is left out until it returns.
 */
public final class WroughtTab {
    private WroughtTab() {}

    static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Wrought.MODID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("wrought", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.wrought"))
            .icon(() -> new ItemStack(SmithContent.STONE_ANVIL_ITEM.get()))
            .displayItems((params, out) -> {
                out.accept(BloomeryContent.SMITHS_NOTES.get());
                out.accept(BloomeryContent.HEARTH_ITEM.get());
                out.accept(BloomeryContent.SHAFT_ITEM.get());
                out.accept(SmithContent.BELLOWS_ITEM.get());
                out.accept(SmithContent.FORGE_ITEM.get());
                out.accept(SmithContent.STONE_ANVIL_ITEM.get());
                out.accept(SmithContent.TONGS.get());
                out.accept(SmithContent.STONE_HAMMER.get());
                out.accept(SmithContent.PUNCH.get());
                out.accept(SmithContent.PICK_HEAD_PATTERN.get());
                out.accept(SmithContent.BAR_PATTERN.get());
                out.accept(Pieces.newBloom());
            })
            .build());

    static void register(IEventBus modBus) {
        TABS.register(modBus);
    }
}
