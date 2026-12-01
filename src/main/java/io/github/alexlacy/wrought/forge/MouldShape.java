package io.github.alexlacy.wrought.forge;

import java.util.Locale;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** What a mould casts: an ingot (1 ingot) or a head or blade (3, 6 or 9 ingots by tier). */
public enum MouldShape {
    INGOT(null, 9),
    PICKAXE(ToolType.PICKAXE, 27),
    AXE(ToolType.AXE, 27),
    SHOVEL(ToolType.SHOVEL, 27),
    HOE(ToolType.HOE, 27),
    SPEAR(ToolType.SPEAR, 27),
    SWORD(ToolType.SWORD, 27),
    KATANA(ToolType.KATANA, 27),
    DAGGER(ToolType.DAGGER, 27),
    SHOVEL_PICKAXE(ToolType.SHOVEL_PICKAXE, 54),
    PICKAXE_AXE(ToolType.PICKAXE_AXE, 54),
    SHOVEL_AXE(ToolType.SHOVEL_AXE, 54),
    SHOVEL_HOE(ToolType.SHOVEL_HOE, 54),
    BATTLEAXE(ToolType.BATTLEAXE, 54),
    SCYTHE(ToolType.SCYTHE, 54),
    SLEDGEHAMMER(ToolType.SLEDGEHAMMER, 81),
    GREATSWORD(ToolType.GREATSWORD, 81),
    NAGINATA(ToolType.NAGINATA, 81);

    public final @Nullable ToolType tool;
    public final int nuggets;

    MouldShape(@Nullable ToolType tool, int nuggets) {
        this.tool = tool;
        this.nuggets = nuggets;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String label() {
        String s = tool == null ? "Ingot" : tool.part.replace('_', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /**
     * A full casting: the head or blade, or an ingot. An ingot of near-pure copper or gold (99.5% or better) comes out
     * as the plain vanilla ingot.
     */
    public ItemStack casting(Metal m, double celsius, long now) {
        if (tool == null) {
            if (m.share("cu") >= 0.995) return new ItemStack(Items.COPPER_INGOT);
            if (m.share("au") >= 0.995) return new ItemStack(Items.GOLD_INGOT);
        }
        ItemStack s = new ItemStack(tool == null ? Forge.ALLOY_INGOT.get() : Forge.HEADS.get(tool).get());
        s.set(Forge.METAL.get(), m);
        Forge.name(s, m, tool == null ? "ingot" : tool.part);
        if (celsius >= Heat.COLD) s.set(Forge.HEAT.get(), new Heat((float) celsius, now));
        return s;
    }
}
