package io.github.alexlacy.wrought.smith;

import io.github.alexlacy.wrought.smith.rule.Piece;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * A rough head: a forged head, dark and scaled. Hold right-click on a vanilla grindstone with it in the main hand for
 * {@link #GRIND_TICKS} ticks and it becomes the finished head, with the metal outside its pattern ground away. The grindstone's own screen does not open meanwhile.
 */
public class RoughHeadItem extends PieceItem {
    public static final int GRIND_TICKS = 30;

    public RoughHeadItem(Properties properties) {
        super(properties);
    }

    private static boolean onGrindstone(Level level, BlockPos pos) {
        return level.getBlockState(pos).is(Blocks.GRINDSTONE);
    }

    /** With a rough head in the main hand, a grindstone never opens its screen, whatever the other hand holds. */
    static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() == InteractionHand.OFF_HAND && event.getEntity().getMainHandItem().getItem() instanceof RoughHeadItem
                && onGrindstone(event.getLevel(), event.getPos())) {
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        }
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext ctx) {
        Player player = ctx.getPlayer();
        if (player == null || ctx.getHand() != InteractionHand.MAIN_HAND || !onGrindstone(ctx.getLevel(), ctx.getClickedPos())) return InteractionResult.PASS;
        player.startUsingItem(ctx.getHand());
        return InteractionResult.CONSUME;
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (onGrindstone(ctx.getLevel(), ctx.getClickedPos())) return InteractionResult.PASS;
        return super.useOn(ctx);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return GRIND_TICKS;
    }

    @Override
    public ItemUseAnimation getUseAnimation(ItemStack stack) {
        return ItemUseAnimation.BRUSH;
    }

    /** The grindstone the entity is grinding on: the one it looks at within reach. */
    private static BlockPos grindstone(LivingEntity entity) {
        double reach = entity instanceof Player p ? p.blockInteractionRange() : 4.5;
        if (entity.pick(reach, 1f, false) instanceof BlockHitResult hit && onGrindstone(entity.level(), hit.getBlockPos())) return hit.getBlockPos();
        return null;
    }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remaining) {
        if (!(level instanceof ServerLevel server)) return;
        BlockPos pos = grindstone(entity);
        if (pos == null) {
            entity.stopUsingItem();
            return;
        }
        int done = GRIND_TICKS - remaining;
        if (done % 10 == 0) level.playSound(null, pos, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.6f, 1.2f);
        if (done % 3 == 0)
            server.sendParticles(ParticleTypes.CRIT, pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5, 3, 0.15, 0.05, 0.15, 0.1);
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (level.isClientSide() || grindstone(entity) == null) return stack;
        ItemStack head = stack.transmuteCopy(SmithContent.PICK_HEAD.get());
        // The metal outside the pattern is ground away from the kept grid.
        Piece p = Pieces.read(head);
        if (p != null && p.pattern != null) {
            p.pattern.trim(p.g);
            Pieces.write(head, p);
        }
        return head;
    }
}
