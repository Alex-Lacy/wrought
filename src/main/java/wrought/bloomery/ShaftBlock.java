package wrought.bloomery;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.TriState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import wrought.smith.Handling;

/**
 * The bloomery's shaft: a clay chimney set on the hearth. The charge goes in here and the flame stands on it (spec
 * sections 5 and 6). It holds nothing itself: every click is passed to the hearth below.
 * <ul>
 * <li>charcoal, raw iron ore of any type and roast, or a cold iron piece goes in, one per click, or up to 4 while sneaking;</li>
 * <li>an empty hand on a cold furnace takes the last item back.</li>
 * </ul>
 * Its one state, lit, gives its light.
 */
public class ShaftBlock extends Block {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    /** A sneaking click puts in up to this many. */
    public static final int MANY = 4;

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

    /** A sneaking player's click still reaches the shaft, so that sneaking can put in four. */
    static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().getBlockState(event.getPos()).getBlock() instanceof ShaftBlock && event.getEntity().isSecondaryUseActive()
                && chargeable(event.getItemStack())) event.setUseBlock(TriState.TRUE);
    }

    private static boolean chargeable(ItemStack stack) {
        return HearthBlockEntity.measure(stack) != null || stack.is(Items.COAL) || stack.is(Items.RAW_COPPER) || stack.is(Items.RAW_GOLD);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        // A torch on the shaft lights the furnace as one on the hearth does; it is never stuck on as a torch.
        if (HearthBlock.lights(stack) && level.getBlockEntity(pos.below()) instanceof HearthBlockEntity)
            return level.getBlockState(pos.below()).useItemOn(stack, level, player, hand, hit.withPosition(pos.below()));
        if (!stack.isEmpty() && !chargeable(stack)) return InteractionResult.PASS;
        if (!(level.getBlockEntity(pos.below()) instanceof HearthBlockEntity hearth)) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        long now = level.getGameTime();
        if (stack.isEmpty()) {
            ItemStack back = hearth.takeBack();
            if (back.isEmpty()) {
                Handling.sayLine(player, hearth.reading(now));
                return InteractionResult.SUCCESS;
            }
            player.setItemInHand(hand, back);
            level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.4f, 0.8f);
            return InteractionResult.SUCCESS;
        }
        String no;
        HearthBlockEntity.Measure kind = HearthBlockEntity.measure(stack);
        if (stack.is(Items.COAL)) no = "bloomery.coal";
        else if (kind == null) no = "bloomery.copper_gold";
        else no = hearth.charge(stack, player, player.isSecondaryUseActive() ? MANY : 1);
        if (no != null) {
            if (no.isEmpty()) Handling.sayLine(player, hearth.reading(now));
            else Handling.say(player, no);
            level.playSound(null, pos, SoundEvents.STONE_BUTTON_CLICK_OFF, SoundSource.BLOCKS, 0.3f, 0.6f);
            return InteractionResult.CONSUME;
        }
        if (kind == HearthBlockEntity.Measure.CHARCOAL) level.playSound(null, pos, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.8f, 0.6f);
        else level.playSound(null, pos, SoundEvents.GRAVEL_PLACE, SoundSource.BLOCKS, 0.8f, 0.6f);
        Handling.sayLine(player, hearth.reading(now));
        return InteractionResult.SUCCESS;
    }
}
