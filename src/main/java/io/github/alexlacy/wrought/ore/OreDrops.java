package io.github.alexlacy.wrought.ore;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.level.BlockDropsEvent;

/** Raw ore takes the ore type of the biome it was mined in. */
public final class OreDrops {
    private OreDrops() {}

    static void onBlockDrops(BlockDropsEvent event) {
        var level = event.getLevel();
        var biome = level.getBiome(event.getPos());
        for (var drop : event.getDrops()) {
            ItemStack stack = drop.getItem();
            Metal metal = OreTypes.metal(stack);
            if (metal == null || stack.has(OreComponents.ORE_TYPE.get())) continue;
            var key = OreTypes.forBiome(biome, metal, level.registryAccess());
            if (key != null) stack.set(OreComponents.ORE_TYPE.get(), key);
        }
    }
}
