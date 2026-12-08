package io.github.alexlacy.wrought.sort;

import io.github.alexlacy.wrought.chem.Sorting;
import io.github.alexlacy.wrought.chem.SortingConfig;
import io.github.alexlacy.wrought.ore.Metal;
import io.github.alexlacy.wrought.ore.OreComponents;
import io.github.alexlacy.wrought.ore.OreType;
import io.github.alexlacy.wrought.ore.PieceAssay;
import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;
import net.minecraft.core.Holder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Turns one raw ore into sorted pieces and its waste item. */
public final class Sorter {
    private Sorter() {}

    /** The sorted piece item for a metal. */
    public static Item pieceItem(Metal metal) {
        return switch (metal) {
            case IRON -> SortingContent.SORTED_IRON_ORE.get();
            case COPPER -> SortingContent.SORTED_COPPER_ORE.get();
            case GOLD -> SortingContent.SORTED_GOLD_ORE.get();
        };
    }

    /** Raw iron, copper or gold (not raw blocks or ore blocks): what the ore slot takes. */
    public static Metal rawMetal(ItemStack stack) {
        for (Metal m : Metal.values()) if (stack.is(m.rawItem())) return m;
        return null;
    }

    public static List<ItemStack> pieces(Holder.Reference<OreType> ore, RandomGenerator random, SortingConfig config) {
        int n = Sorting.pieceCount(random, config);
        List<ItemStack> out = new ArrayList<>(n);
        OreType type = ore.value();
        for (int i = 0; i < n; i++) {
            Sorting.Piece p = Sorting.roll(type.metal().symbol(), type.minerals(), type.traces(), random, config);
            ItemStack s = new ItemStack(pieceItem(type.metal()));
            s.set(OreComponents.ASSAY.get(), PieceAssay.of(ore.key(), type.metal(), p.minerals(), p.traces()));
            s.set(OreComponents.POROSITY.get(), (float) io.github.alexlacy.wrought.chem.Porosity.initial(
                    io.github.alexlacy.wrought.chem.Porosity.moles(p.minerals()), io.github.alexlacy.wrought.smelt.BloomerySettings.get().smelt().porosity()));
            out.add(s);
        }
        return out;
    }

    public static ItemStack waste(OreType ore) {
        return new ItemStack(switch (Sorting.waste(ore.form() == OreType.Form.SAND, ore.minerals())) {
            case SAND -> Items.SAND;
            case CLAY_BALL -> Items.CLAY_BALL;
            case COBBLESTONE -> Items.COBBLESTONE;
        });
    }
}
