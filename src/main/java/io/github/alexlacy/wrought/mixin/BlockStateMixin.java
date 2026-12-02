package io.github.alexlacy.wrought.mixin;

import io.github.alexlacy.wrought.forge.Bedrock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The bedrock charm: vanilla gives no mining progress at all on a block with hardness -1, before any event is asked,
 * so the charm's progress on the bedrock floor is put in here (see {@link Bedrock}). Everything else mines as always.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateMixin {
    @Inject(method = "getDestroyProgress", at = @At("HEAD"), cancellable = true)
    private void wrought$bedrockCharm(Player player, BlockGetter level, BlockPos pos, CallbackInfoReturnable<Float> cir) {
        float progress = Bedrock.progress(player, (BlockState) (Object) this, pos);
        if (progress >= 0) cir.setReturnValue(progress);
    }
}
