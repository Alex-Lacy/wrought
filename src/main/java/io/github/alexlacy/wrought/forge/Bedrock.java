package io.github.alexlacy.wrought.forge;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The bedrock charm: it mines the overworld's bedrock floor, slowly and for no drop. Only a worthy tool takes it: one
 * with any mithril in its metal at all that reaches mining level 7, inlays counted. Bedrock digs as stone does: a
 * pickaxe (or a tool that digs as one) takes about 30 seconds a block, any other tool ages, as the wrong tool on
 * obsidian does. Only the floor band counts (Y -64 to -60 in the overworld), so the Nether roof and the End's exit portal stay as
 * they are. The block is broken the ordinary way, through the server's break, so whatever guards a block from being
 * broken (a Dominion claim, spawn protection) guards bedrock too.
 *
 * <p>Vanilla stops all mining of a block with hardness -1 before any event is asked, so the progress itself comes from
 * a mixin on {@code getDestroyProgress} ({@code BlockStateMixin}), on both sides, so the client's crack animation and
 * the server's check agree.
 */
public final class Bedrock {
    private Bedrock() {}

    /** The overworld's bedrock floor, by Y. */
    public static final int FLOOR_BOTTOM = -64, FLOOR_TOP = -60;
    /** Ticks of mining one block of bedrock takes, whatever else speeds the tool up: about 30 seconds with a pickaxe,
     * and as long as the wrong tool takes on obsidian (hardness 50, a fifth of the speed: about four minutes) with anything else. */
    public static final int TICKS = 600, WRONG_TOOL_TICKS = 5000;

    /** Whether this block is bedrock the charm can mine: the overworld's floor band. */
    public static boolean floor(Level level, BlockState state, BlockPos pos) {
        return state.is(Blocks.BEDROCK) && level.dimension() == Level.OVERWORLD && pos.getY() >= FLOOR_BOTTOM && pos.getY() <= FLOOR_TOP;
    }

    /** Whether a tool is worthy of the charm: any mithril at all in its metal, and mining level 7 with its inlays counted. */
    public static boolean worthy(ItemStack piece) {
        if (!(piece.getItem() instanceof ForgedToolItem)) return false;
        Metal metal = piece.get(Forge.METAL.get());
        if (metal == null || metal.share(Fantasy.MITHRIL) <= 0) return false;
        ToolStats st = ToolStats.of(metal, piece.getOrDefault(Forge.HANDLE.get(), "oak"), piece.getOrDefault(Forge.SCORCH.get(), 0f)).withInlays(piece);
        return st.level() == ToolStats.Level.ABOVE_NETHERITE;
    }

    /** Whether this tool can mine bedrock: a bedrock charm set in it, and it is still worthy of it. */
    public static boolean tool(ItemStack held) {
        return held.getItem() instanceof ForgedToolItem && Inlays.count(held, Inlays.Inlay.BEDROCK_CHARM) > 0 && worthy(held);
    }

    /** Whether the tool digs as a pickaxe does, which is what bedrock wants. */
    public static boolean pickaxe(ItemStack held) {
        if (!(held.getItem() instanceof ForgedToolItem forged)) return false;
        return forged.type().mines == BlockTags.MINEABLE_WITH_PICKAXE || forged.type().alsoMines == BlockTags.MINEABLE_WITH_PICKAXE;
    }

    /** The share of a block this player mines in one tick, or -1 if the charm has nothing to say about it. */
    public static float progress(Player player, BlockState state, BlockPos pos) {
        if (!floor(player.level(), state, pos)) return -1;
        ItemStack held = player.getMainHandItem();
        if (!tool(held)) return -1;
        return 1f / (pickaxe(held) ? TICKS : WRONG_TOOL_TICKS);
    }

    /** The charm refused: an ominous line across the middle of the screen that fades slowly, and a low curse. */
    public static void unworthy(Player player) {
        if (!(player instanceof net.minecraft.server.level.ServerPlayer server) || server.connection == null) return;
        server.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket(20, 40, 100));
        server.connection.send(new net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket(net.minecraft.network.chat.Component.empty()));
        server.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(
                net.minecraft.network.chat.Component.literal("This tool is unworthy").withStyle(net.minecraft.ChatFormatting.DARK_RED, net.minecraft.ChatFormatting.ITALIC)));
        server.level().playSound(null, server.blockPosition(), net.minecraft.sounds.SoundEvents.ELDER_GUARDIAN_CURSE, net.minecraft.sounds.SoundSource.PLAYERS, 0.5f, 0.6f);
    }

    /** A mithril ingot: a cast ingot with any mithril in it at all. */
    public static boolean mithrilIngot(ItemStack s) {
        if (!s.is(Forge.ALLOY_INGOT.get())) return false;
        Metal m = s.get(Forge.METAL.get());
        return m != null && m.share(Fantasy.MITHRIL) > 0;
    }

    /** The charm's recipe names any cast ingot; this turns it down unless every one in the grid has mithril in it. */
    public static boolean refuses(ItemStack result, CraftingInput input) {
        if (!result.is(Forge.BEDROCK_CHARM.get())) return false;
        for (int i = 0; i < input.size(); i++) {
            ItemStack s = input.getItem(i);
            if (s.is(Forge.ALLOY_INGOT.get()) && !mithrilIngot(s)) return true;
        }
        return false;
    }
}
