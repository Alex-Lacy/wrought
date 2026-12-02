package io.github.alexlacy.wrought.forge;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * A cauldron of rendered fat: the gentle, oil-type quench. Made by using three tallow on an empty cauldron; an empty
 * hand scoops the tallow back out. Quenching doesn't use it up.
 */
public class TallowCauldronBlock extends Block {
    public static final int TALLOW = 3;
    private static final VoxelShape SHAPE = Shapes.join(Shapes.block(),
            Shapes.or(Block.column(16.0, 8.0, 0.0, 3.0), Block.column(8.0, 16.0, 0.0, 3.0), Block.column(12.0, 0.0, 3.0), Block.column(12.0, 4.0, 16.0)), BooleanOp.ONLY_FIRST);

    public TallowCauldronBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide()) {
            level.setBlock(pos, Blocks.CAULDRON.defaultBlockState(), 3);
            ItemStack back = new ItemStack(Forge.TALLOW.get(), TALLOW);
            if (!player.getInventory().add(back)) player.drop(back, false, net.minecraft.util.Prediction.SERVER_ONLY);
            level.playSound(null, pos, SoundEvents.HONEY_BLOCK_BREAK, SoundSource.BLOCKS, 0.8f, 0.9f);
        }
        return InteractionResult.SUCCESS;
    }

    /** Three tallow into an empty cauldron. */
    public static void onUseCauldron(PlayerInteractEvent.RightClickBlock event) {
        ItemStack held = event.getItemStack();
        Level level = event.getLevel();
        if (!held.is(Forge.TALLOW.get()) || !level.getBlockState(event.getPos()).is(Blocks.CAULDRON)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (level.isClientSide()) return;
        Player player = event.getEntity();
        if (held.getCount() < TALLOW && !player.getAbilities().instabuild) {
            Forge.say(player, net.minecraft.network.chat.Component.literal("A cauldron takes " + TALLOW + " tallow"), true);
            return;
        }
        if (!player.getAbilities().instabuild) held.shrink(TALLOW);
        level.setBlock(event.getPos(), Forge.TALLOW_CAULDRON.get().defaultBlockState(), 3);
        level.playSound(null, event.getPos(), SoundEvents.HONEY_BLOCK_PLACE, SoundSource.BLOCKS, 0.8f, 0.8f);
    }
}
