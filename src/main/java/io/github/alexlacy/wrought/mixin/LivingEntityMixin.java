package io.github.alexlacy.wrought.mixin;

import io.github.alexlacy.wrought.forge.Abilities;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A forged spear's lunge: vanilla runs its Lunge enchantment after a jab and offers no event there. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Inject(method = "postPiercingAttack", at = @At("TAIL"))
    private void wrought$lunge(CallbackInfo ci) {
        Abilities.lunge((LivingEntity) (Object) this);
    }
}
