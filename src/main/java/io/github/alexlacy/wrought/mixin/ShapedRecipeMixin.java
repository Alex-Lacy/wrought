package io.github.alexlacy.wrought.mixin;

import io.github.alexlacy.wrought.forge.Bedrock;
import io.github.alexlacy.wrought.forge.MetalSources;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Raw ore carries the signature of where it was mined, and a raw ore block made of it carries the same one. Nine
 * pieces that aren't all alike can't be packed together, since a block holds one signature. Vanilla offers no event
 * that can refuse a crafting input or dress the result, so both sit on the recipe itself; anything that isn't raw ore
 * crafts as always. The bedrock charm's recipe names any cast ingot, and only a mithril one will do.
 */
@Mixin(ShapedRecipe.class)
public abstract class ShapedRecipeMixin {
    @Shadow @Final private ItemStackTemplate result;

    @Inject(method = "matches(Lnet/minecraft/world/item/crafting/CraftingInput;Lnet/minecraft/world/level/Level;)Z", at = @At("RETURN"), cancellable = true)
    private void wrought$oneKindOfOre(CraftingInput input, Level level, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && (MetalSources.mixedOre(input) || Bedrock.refuses(result.create(), input))) cir.setReturnValue(false);
    }

    @Inject(method = "assemble(Lnet/minecraft/world/item/crafting/CraftingInput;)Lnet/minecraft/world/item/ItemStack;", at = @At("RETURN"))
    private void wrought$blockKeepsSignature(CraftingInput input, CallbackInfoReturnable<ItemStack> cir) {
        MetalSources.carry(input, cir.getReturnValue());
    }
}
