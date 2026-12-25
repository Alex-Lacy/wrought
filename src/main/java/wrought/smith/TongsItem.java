package wrought.smith;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Tongs hold one piece (the {@code wrought:held} component) and are how a hot piece is moved. All actions are
 * right-click with the tongs in the main hand; taking from and putting into a forge, anvil or resting piece is the
 * holder block's side ({@link Handling#useHolder}). Here: quench in water, set down on a block, and sneak to take the
 * piece into the inventory. Loaded tongs can be dropped, stored or carried like any item; the piece keeps cooling.
 */
public class TongsItem extends Item {
    public TongsItem(Properties properties) {
        super(properties);
    }

    /** A copy of the piece these tongs hold, or empty. */
    public static ItemStack held(ItemStack tongs) {
        ItemStackTemplate t = tongs.get(SmithContent.HELD.get());
        return t == null ? ItemStack.EMPTY : t.create();
    }

    public static void setHeld(ItemStack tongs, ItemStack piece) {
        if (piece.isEmpty()) tongs.remove(SmithContent.HELD.get());
        else tongs.set(SmithContent.HELD.get(), ItemStackTemplate.fromNonEmptyStack(piece));
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Player player = ctx.getPlayer();
        if (player == null || ctx.getHand() != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        ItemStack tongs = ctx.getItemInHand();
        ItemStack piece = held(tongs);
        if (piece.isEmpty()) return InteractionResult.PASS;
        Level level = ctx.getLevel();
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (player.isSecondaryUseActive()) return Handling.stow(level, player, tongs, piece);
        BlockPos pos = ctx.getClickedPos();
        if (Handling.holdsWater(level, pos)) return Handling.quench(level, pos, ctx.getClickLocation(), player, tongs, piece);
        BlockHitResult water = water(level, player);
        if (water != null) return Handling.quench(level, water.getBlockPos(), water.getLocation(), player, tongs, piece);
        // A hot piece brought to a cauldron with no water in it: say what is wrong, not that it cannot lie there.
        if (level.getBlockState(pos).is(net.minecraft.world.level.block.Blocks.CAULDRON) && Pieces.tooHot(piece, level.getGameTime())) {
            Handling.say(player, "cauldron_dry");
            return InteractionResult.CONSUME;
        }
        if (Handling.rest(level, pos, ctx.getClickedFace(), player, piece)) {
            setHeld(tongs, ItemStack.EMPTY);
            // A hot piece set down on bare ground says so (spec 19.6): it is small there, and easy to lose.
            if (Pieces.tooHot(piece, level.getGameTime())) Handling.say(player, "set_on_ground");
            return InteractionResult.SUCCESS;
        }
        Handling.say(player, "nowhere_to_set");
        return InteractionResult.CONSUME;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        ItemStack tongs = player.getItemInHand(hand);
        ItemStack piece = held(tongs);
        if (piece.isEmpty()) return InteractionResult.PASS;
        BlockHitResult water = water(level, player);
        if (!player.isSecondaryUseActive() && water == null) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (player.isSecondaryUseActive()) return Handling.stow(level, player, tongs, piece);
        return Handling.quench(level, water.getBlockPos(), water.getLocation(), player, tongs, piece);
    }

    /** The water source the player looks at, traced as a bucket does, or null. */
    private static BlockHitResult water(Level level, Player player) {
        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
        if (hit.getType() != HitResult.Type.BLOCK) return null;
        return Handling.holdsWater(level, hit.getBlockPos()) ? hit : null;
    }

    static Vec3 above(BlockPos pos) {
        return new Vec3(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5);
    }
}
