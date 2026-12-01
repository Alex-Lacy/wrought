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
        EXAMPLES.put("antarcticite", Map.of(Frost.KEY, 1.0));
        EXAMPLES.put("netherite steel", Map.of(Fantasy.NETHERITE, 0.992, "c", 0.008));
        EXAMPLES.put("mithril steel", Map.of(Fantasy.MITHRIL, 0.992, "c", 0.008));
        EXAMPLES.put("hihiirokane steel", Map.of(Fantasy.HIHIIROKANE, 0.992, "c", 0.008));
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
        out.add(new ItemStack(Forge.FERTILIZER_CHARM.get()));
        out.add(new ItemStack(Forge.GUNPOWDER_INJECTOR.get()));
        for (var star : Forge.STARS.entrySet()) if (!star.getKey().equals("merope")) out.add(new ItemStack(star.getValue().get())); // Merope is a secret
        for (var gem : Forge.GLOW_GEMS.values()) out.add(new ItemStack(gem.get()));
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
        // steels: as cast, and hardened in water then tempered (straw for a hard edge, blue for a tough one)
        Object[][] steels = {{0.002, 0}, {0.006, 0}, {0.006, 300}, {0.008, 230}, {0.010, 180}, {0.036, 0}};
        for (Object[] row : steels) {
            double c = (double) row[0];
            int temper = (int) row[1];
            Metal cast = Metal.cast(Map.of("fe", 1 - c, "c", c), 0);
            ItemStack ingot = new ItemStack(Forge.ALLOY_INGOT.get());
            ingot.set(Forge.METAL.get(), cast);
            Forge.name(ingot, cast, "ingot");
            if (temper == 0) out.add(ingot);
            for (ToolType t : ToolType.values()) {
                Metal m = temper == 0 ? cast : cast.quenched("water", t.section).withTemper(temper);
                ItemStack head = new ItemStack(Forge.HEADS.get(t).get());
                head.set(Forge.METAL.get(), m);
                Forge.name(head, m, t.part);
                out.add(head);
                ItemStack tool = new ItemStack(Forge.TOOLS.get(t).get());
                Forge.finishTool(tool, t, m, "oak", registries);
                out.add(tool);
            }
        }
        // inlaid examples
        Metal steel = Metal.cast(Map.of("fe", 0.992, "c", 0.008), 0);
        Object[][] inlaid = {{ToolType.PICKAXE, Inlays.Inlay.DIAMOND, Inlays.Inlay.PRISMARINE_CRYSTALS}, {ToolType.SWORD, Inlays.Inlay.NETHER_QUARTZ, Inlays.Inlay.ECHO_SHARD},
                {ToolType.GREATSWORD, Inlays.Inlay.NETHER_QUARTZ, Inlays.Inlay.ECHO_SHARD, Inlays.Inlay.DIAMOND}};
        for (Object[] row : inlaid) {
            ToolType t = (ToolType) row[0];
            Metal m = steel.quenched("water", t.section).withTemper(230);
            ItemStack head = new ItemStack(Forge.HEADS.get(t).get());
            head.set(Forge.METAL.get(), m);
            Forge.name(head, m, t.part);
            for (int i = 1; i < row.length; i++) Inlays.fit(head, (Inlays.Inlay) row[i]);
            out.add(head);
            ItemStack tool = new ItemStack(Forge.TOOLS.get(t).get());
            tool.set(Forge.INLAYS.get(), head.get(Forge.INLAYS.get()));
            Forge.finishTool(tool, t, m, "oak", registries);
            out.add(tool);
        }
        return out;
    }
}
