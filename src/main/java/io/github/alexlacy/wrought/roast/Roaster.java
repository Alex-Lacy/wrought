package io.github.alexlacy.wrought.roast;

import io.github.alexlacy.wrought.chem.RoastConfig;
import io.github.alexlacy.wrought.chem.RoastReaction;
import io.github.alexlacy.wrought.chem.Roasting;
import io.github.alexlacy.wrought.ore.OreComponents;
import io.github.alexlacy.wrought.ore.PieceAssay;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;

/** Applies heat steps to a sorted piece's stack: its assay and hidden roast front change in place. */
public final class Roaster {
    private Roaster() {}

    /** Whether the stack is a sorted piece that would still change in the heat. */
    public static boolean active(ItemStack stack, List<RoastReaction> reactions) {
        PieceAssay a = stack.get(OreComponents.ASSAY.get());
        return a != null && Roasting.active(a.minerals(), reactions);
    }

    /** Roasts the stack for {@code steps} heat steps at {@code tempC}. Returns whether it changed. Anything but a sorted piece is left alone. */
    public static boolean roast(ItemStack stack, double tempC, int steps, HolderLookup.Provider registries) {
        PieceAssay a = stack.get(OreComponents.ASSAY.get());
        if (a == null || steps <= 0) return false;
        List<RoastReaction> reactions = RoastReactions.sorted(registries);
        if (!Roasting.active(a.minerals(), reactions)) return false;
        RoastConfig config = RoastingSettings.get();
        float front = stack.getOrDefault(RoastComponents.ROAST_FRONT.get(), 0f);
        Roasting.Result r = Roasting.roast(a.minerals(), a.traces(), front, tempC, steps, reactions, config);
        stack.set(OreComponents.ASSAY.get(), PieceAssay.of(a.source(), a.metal(), r.minerals(), r.traces()));
        stack.set(RoastComponents.ROAST_FRONT.get(), (float) r.front());
        return true;
    }
}
