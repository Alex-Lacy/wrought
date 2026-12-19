package wrought.bloomery;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.TriState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * The bloomery's shaft: a clay chimney set on the hearth, with the flame standing on it. It holds nothing itself:
 * charcoal, ore, a cold bloom or a lighter clicked on it goes to the hearth below, one piece a click. No hopper or
 * dropper feeds or empties the furnace. Its one state, lit, gives its light.
 */
public class ShaftBlock extends Block {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    public ShaftBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIT);
    }

    public static int light(BlockState state) {
        return state.getValue(LIT) ? 13 : 0;
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    /** A shaft broken or taken away, by any cause, tells the hearth under it. */
    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        if (level.getBlockEntity(pos.below()) instanceof HearthBlockEntity hearth) hearth.shaftGone();
    }

    private static boolean ours(ItemStack stack) {
        return HearthBlock.lights(stack) || HearthBlockEntity.fed(stack) != null;
    }

    /** A sneaking player's click still feeds the shaft: sneaking taps only on the arch. */
    static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().getBlockState(event.getPos()).getBlock() instanceof ShaftBlock && event.getEntity().isSecondaryUseActive()
                && ours(event.getItemStack())) {
            event.setUseBlock(TriState.TRUE);
            event.setUseItem(TriState.FALSE);
        }
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !(level.getBlockEntity(pos.below()) instanceof HearthBlockEntity hearth)) return InteractionResult.PASS;
        if (!ours(stack)) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        // A torch on the shaft lights the furnace as one on the hearth does; it is never stuck on as a torch.
        if (hearth.out()) return HearthBlock.answer(player, hearth, "bloomery.fire_out");
        return HearthBlock.feedOrLight(stack, level, pos.below(), player, hand, hearth);
    }
}
