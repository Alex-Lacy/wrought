package io.github.alexlacy.wrought.forge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;

/** What the creative tab (and JEI) shows: the stations, handles, and a few worked metals as ingots, heads and tools. */
public final class Showcase {
    private Showcase() {}

    /** Example mixes from the simulator's checks (design doc and docs/wiki/Alloys.md). */
    public static final Map<String, Map<String, Double>> EXAMPLES = new LinkedHashMap<>();

    static {
        EXAMPLES.put("copper", Map.of("cu", 1.0));
        EXAMPLES.put("arsenical copper", Map.of("cu", 0.975, "as", 0.025));
        EXAMPLES.put("tumbaga", Map.of("cu", 0.7, "au", 0.3));
        EXAMPLES.put("red gold", Map.of("au", 0.75, "cu", 0.25));
        EXAMPLES.put("electrum", Map.of("au", 0.75, "ag", 0.25));
        EXAMPLES.put("gold", Map.of("au", 1.0));
    }

    public static List<ItemStack> all(HolderLookup.Provider registries) {
        List<ItemStack> out = new ArrayList<>();
        out.add(new ItemStack(Forge.CRUCIBLE_ITEM.get()));
        for (var m : Forge.MOULD_ITEMS.values()) out.add(new ItemStack(m.get()));
        out.add(new ItemStack(Forge.HAMMER.get()));
        for (String wood : ToolStats.WOODS.keySet()) out.add(Forge.handle(wood));
        for (var e : EXAMPLES.entrySet()) {
            Metal cast = Metal.cast(e.getValue(), 0), hammered = cast.withWork(1);
            ItemStack ingot = new ItemStack(Forge.ALLOY_INGOT.get());
            ingot.set(Forge.METAL.get(), cast);
            Forge.name(ingot, cast, "ingot");
            out.add(ingot);
            for (ToolType t : ToolType.values()) {
                ItemStack head = new ItemStack(Forge.HEADS.get(t).get());
                head.set(Forge.METAL.get(), hammered);
                Forge.name(head, hammered, t.part);
                out.add(head);
            }
            for (ToolType t : ToolType.values()) {
                ItemStack tool = new ItemStack(Forge.TOOLS.get(t).get());
                Forge.finishTool(tool, t, hammered, "oak", registries);
                out.add(tool);
            }
        }
        return out;
    }
}
