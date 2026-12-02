package io.github.alexlacy.wrought.mixin;

import io.github.alexlacy.wrought.forge.MetalSources;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A raw ore block broken back into nine raw ore gives them the signature it carried (see {@link ShapedRecipeMixin}). */
@Mixin(ShapelessRecipe.class)
public abstract class ShapelessRecipeMixin {
    @Inject(method = "assemble(Lnet/minecraft/world/item/crafting/CraftingInput;)Lnet/minecraft/world/item/ItemStack;", at = @At("RETURN"))
    private void wrought$oreKeepsSignature(CraftingInput input, CallbackInfoReturnable<ItemStack> cir) {
        MetalSources.carry(input, cir.getReturnValue());
    }
}
