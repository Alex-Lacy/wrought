package io.github.alexlacy.wrought.mixin;

import io.github.alexlacy.wrought.forge.MetalSources;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Raw ore that carries its biome's signature can't be packed into a raw ore block: the block is a plain item and
 * would forget what was in the ore. Vanilla offers no event that can refuse one crafting input, so the check sits
 * on the recipe match itself; plain ore crafts as always.
 */
@Mixin(ShapedRecipe.class)
public abstract class ShapedRecipeMixin {
    @Inject(method = "matches(Lnet/minecraft/world/item/crafting/CraftingInput;Lnet/minecraft/world/level/Level;)Z", at = @At("RETURN"), cancellable = true)
    private void wrought$signedOre(CraftingInput input, Level level, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && MetalSources.signedOre(input)) cir.setReturnValue(false);
    }
}
