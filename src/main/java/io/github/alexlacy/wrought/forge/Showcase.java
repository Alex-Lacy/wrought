package io.github.alexlacy.wrought.forge;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;

/** What the creative tab (and JEI) shows: the stations, materials and handles, and one example of each head and tool. */
public final class Showcase {
    private Showcase() {}

    /**
     * The one worked example: mithril with half a percent of carbon, hardened and tempered. Nothing about any metal is
     * prescribed (a piece's name and numbers come from what is in it), so the tab shows only this, labelled as an
     * example, to have one of each head and tool to look at.
     */
    public static Metal example(ToolType type) {
        return Metal.cast(Map.of(Fantasy.MITHRIL, 0.995, "c", 0.005), 0).quenched("oil", type.section).withTemper(400);
    }

    private static ItemStack named(ItemStack s, String noun) {
        s.set(net.minecraft.core.component.DataComponents.ITEM_NAME, net.minecraft.network.chat.Component.literal("Example " + noun.replace('_', ' ')));
        return s;
    }

    public static List<ItemStack> all(HolderLookup.Provider registries) {
        List<ItemStack> out = new ArrayList<>();
        out.add(new ItemStack(Forge.CRUCIBLE_ITEM.get()));
        out.add(new ItemStack(Forge.SMALL_CRUCIBLE_ITEM.get()));
        for (var e : Forge.MOULD_ITEMS.entrySet()) {
            out.add(new ItemStack(e.getValue().get()));
            var right = Forge.MOULD_RIGHT_ITEMS.get(e.getKey());
            if (right != null) out.add(new ItemStack(right.get()));
        }
        out.add(new ItemStack(Forge.HEARTH_ITEM.get()));
        out.add(new ItemStack(Forge.BELLOWS_ITEM.get()));
        out.add(new ItemStack(Forge.SHELF_ITEM.get()));
        out.add(new ItemStack(Forge.SMELTER_ITEM.get()));
        out.add(new ItemStack(Forge.FIRE_BRICKS_ITEM.get()));
        out.add(new ItemStack(Forge.FIRE_BRICK.get()));
        out.add(new ItemStack(Forge.UNFIRED_FIRE_BRICK.get()));
        out.add(new ItemStack(Forge.CHARCOAL_PIECE.get()));
        out.add(new ItemStack(Forge.COAL_PIECE.get()));
        out.add(new ItemStack(Forge.HAMMER.get()));
        out.add(new ItemStack(Forge.SETTING_BENCH_ITEM.get()));
        out.add(new ItemStack(Forge.PUNCH.get()));
        out.add(new ItemStack(Forge.TOUCHSTONE.get()));
        out.add(new ItemStack(Forge.CEMENTATION_POT.get()));
        out.add(new ItemStack(Forge.DENSE_EGGS.getFirst().get())); // the later tiers are a secret
        out.add(new ItemStack(io.github.alexlacy.wrought.spike.Spikes.HIHIIRO_ORE_ITEM.get()));
        out.add(new ItemStack(io.github.alexlacy.wrought.spike.Spikes.RAW_HIHIIROKANE.get()));
        out.add(new ItemStack(Forge.TALLOW.get()));
        out.add(Nothing.sword()); // listed, with no recipe: how it is made is a secret
        out.add(new ItemStack(Forge.PHOSPHOPHYLLITE.get()));
        out.add(new ItemStack(Forge.ANTARCTICITE.get()));
        out.add(new ItemStack(Forge.MUTED_SHRIEKER.get()));
        out.add(new ItemStack(Forge.FEATHER_CHARM.get()));
        out.add(new ItemStack(Forge.BEDROCK_CHARM.get()));
        out.add(new ItemStack(Forge.FERTILIZER_CHARM.get()));
        out.add(new ItemStack(Forge.GUNPOWDER_INJECTOR.get()));
        for (var star : Forge.STARS.entrySet()) if (!star.getKey().equals("merope")) out.add(new ItemStack(star.getValue().get())); // Merope is a secret
        for (var gem : Forge.GLOW_GEMS.values()) out.add(new ItemStack(gem.get()));
        for (String wood : ToolStats.WOODS.keySet()) out.add(Forge.handle(wood));
        for (ToolType t : ToolType.values()) {
            ItemStack head = new ItemStack(Forge.HEADS.get(t).get());
            head.set(Forge.METAL.get(), example(t));
            out.add(named(head, t.part));
        }
        for (ToolType t : ToolType.values()) {
            ItemStack tool = new ItemStack(Forge.TOOLS.get(t).get());
            Forge.finishTool(tool, t, example(t), "oak", registries);
            out.add(named(tool, t.name));
        }
        return out;
    }
}
