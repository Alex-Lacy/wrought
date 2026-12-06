package io.github.alexlacy.wrought.client;

import io.github.alexlacy.wrought.ore.OreSummary;
import io.github.alexlacy.wrought.ore.OreType;
import io.github.alexlacy.wrought.ore.OreTypes;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * Raw ore shows its ore type and a brief breakdown under its name. Holding Shift shows the full assay: the minerals that
 * carry the metal, the waste rock, free water and traces, every share of the whole lump. Vanilla
 * ingots, nuggets and blocks get nothing for now.
 */
public final class OreTooltip {
    private OreTooltip() {}

    /** "Iron 40%", with the element's name from the lang file. */
    static MutableComponent element(String symbol, double share) {
        return Component.translatable(OreSummary.elementKey(symbol)).append(" " + OreSummary.percent(share));
    }

    /** "  Goethite 64%", indented under its group. */
    static Component mineral(String id, double share) {
        return Component.literal("  ").append(Component.translatable("mineral.wrought." + id))
                .append(" " + OreSummary.percent(share)).withStyle(ChatFormatting.DARK_GRAY);
    }

    static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (OreTypes.metal(stack) == null) return;
        HolderLookup.Provider registries = event.getContext().registries();
        if (registries == null && Minecraft.getInstance().level != null) registries = Minecraft.getInstance().level.registryAccess();
        if (registries == null) return;
        var ore = OreTypes.of(stack, registries).orElse(null);
        if (ore == null) return;
        OreType type = ore.value();
        List<Component> add = new ArrayList<>();
        add.add(Component.translatable(OreType.translationKey(ore.key())).withStyle(ChatFormatting.GRAY));
        MutableComponent line = element(type.metal().symbol(), type.metalShare());
        for (var t : OreSummary.notableTraces(type)) line.append(" · ").append(element(t.getKey(), t.getValue()));
        add.add(line.withStyle(ChatFormatting.GRAY));
        if (event.getFlags().hasShiftDown()) {
            // Every share is of the whole lump; the metal sits inside its minerals, not beside them.
            var metal = OreSummary.metalMinerals(type);
            add.add(Component.translatable("tooltip.wrought.ore.metal_minerals",
                    Component.translatable(OreSummary.elementKey(type.metal().symbol())), OreSummary.percent(OreSummary.total(metal))).withStyle(ChatFormatting.GRAY));
            metal.forEach(m -> add.add(mineral(m.getKey(), m.getValue())));
            var waste = OreSummary.wasteRock(type);
            if (!waste.isEmpty()) {
                add.add(Component.translatable("tooltip.wrought.ore.waste_rock", OreSummary.percent(OreSummary.total(waste))).withStyle(ChatFormatting.GRAY));
                waste.forEach(m -> add.add(mineral(m.getKey(), m.getValue())));
            }
            if (OreSummary.water(type) > 0)
                add.add(Component.translatable("tooltip.wrought.ore.water", OreSummary.percent(OreSummary.water(type))).withStyle(ChatFormatting.GRAY));
            if (!type.traces().isEmpty()) {
                StringBuilder traces = new StringBuilder();
                type.traces().entrySet().stream()
                        .sorted(java.util.Map.Entry.<String, Double>comparingByValue().reversed())
                        .forEach(t -> traces.append(traces.isEmpty() ? "" : " · ").append(t.getKey()).append(' ').append(OreSummary.percent(t.getValue())));
                add.add(Component.translatable("tooltip.wrought.ore.traces", traces.toString()).withStyle(ChatFormatting.GRAY));
            }
        }
        List<Component> tip = event.getToolTip();
        tip.addAll(Math.min(1, tip.size()), add);
    }
}
