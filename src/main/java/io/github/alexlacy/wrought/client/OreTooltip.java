package io.github.alexlacy.wrought.client;

import io.github.alexlacy.wrought.chem.Mineral;
import io.github.alexlacy.wrought.ore.Assayed;
import io.github.alexlacy.wrought.ore.OreComponents;
import io.github.alexlacy.wrought.ore.OreSummary;
import io.github.alexlacy.wrought.ore.PieceAssay;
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
 * Raw ore and sorted pieces show its ore type and a brief breakdown under its name; holding Shift lists every mineral and
 * trace, coloured by type. Vanilla
 * ingots, nuggets and blocks get nothing for now.
 */
public final class OreTooltip {
    private OreTooltip() {}

    /** "Iron 40%", with the element's name from the lang file. */
    static MutableComponent element(String symbol, double share) {
        return Component.translatable(OreSummary.elementKey(symbol)).append(" " + OreSummary.percent(share));
    }

    static ChatFormatting mineralColour(Assayed type, String mineral) {
        if (mineral.equals("water")) return ChatFormatting.AQUA;
        return Mineral.get(mineral).elements().containsKey(type.metal().symbol()) ? ChatFormatting.GOLD : ChatFormatting.DARK_GRAY;
    }

    static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        PieceAssay piece = stack.get(OreComponents.ASSAY.get());
        if (piece == null && OreTypes.metal(stack) == null) return;
        HolderLookup.Provider registries = event.getContext().registries();
        if (registries == null && Minecraft.getInstance().level != null) registries = Minecraft.getInstance().level.registryAccess();
        if (registries == null) return;
        Assayed type;
        net.minecraft.resources.ResourceKey<OreType> name;
        if (piece != null) {
            type = piece;
            name = piece.source();
        } else {
            var ore = OreTypes.of(stack, registries).orElse(null);
            if (ore == null) return;
            type = ore.value();
            name = ore.key();
        }
        List<Component> add = new ArrayList<>();
        add.add(Component.translatable(OreType.translationKey(name)).withStyle(ChatFormatting.GRAY));
        MutableComponent line = element(type.metal().symbol(), type.metalShare());
        for (var t : OreSummary.notableTraces(type)) line.append(" · ").append(element(t.getKey(), t.getValue()));
        add.add(line.withStyle(ChatFormatting.GRAY));
        if (event.getFlags().hasShiftDown()) {
            // Colour by type: minerals carrying the metal gold, waste rock dark grey, free water aqua, traces light purple.
            type.minerals().entrySet().stream()
                    .sorted(java.util.Map.Entry.<String, Double>comparingByValue().reversed())
                    .forEach(m -> add.add(Component.literal("  ")
                            .append(Component.translatable("mineral.wrought." + m.getKey()))
                            .append(" " + OreSummary.percent(m.getValue())).withStyle(mineralColour(type, m.getKey()))));
            type.traces().entrySet().stream()
                    .sorted(java.util.Map.Entry.<String, Double>comparingByValue().reversed())
                    .forEach(t -> add.add(Component.literal("  " + t.getKey() + " " + OreSummary.percent(t.getValue())).withStyle(ChatFormatting.LIGHT_PURPLE)));
        }
        List<Component> tip = event.getToolTip();
        tip.addAll(Math.min(1, tip.size()), add);
    }
}
