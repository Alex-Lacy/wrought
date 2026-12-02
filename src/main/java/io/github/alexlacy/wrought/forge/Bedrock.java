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
 * The bedrock charm: set in a pickaxe at mining level 7, it mines the overworld's bedrock floor, slowly and for no drop.
 * Only the floor band counts (Y -64 to -60 in the overworld), so the Nether roof and the End's exit portal stay as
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
    /** Ticks of mining one block of bedrock takes, whatever else speeds the tool up: about 30 seconds. */
    public static final int TICKS = 600;
    /** The least share of mithril an ingot needs to count as a mithril ingot in the charm's recipe. */
    public static final double MITHRIL_INGOT = 0.5;

    /** Whether this block is bedrock the charm can mine: the overworld's floor band. */
    public static boolean floor(Level level, BlockState state, BlockPos pos) {
        return state.is(Blocks.BEDROCK) && level.dimension() == Level.OVERWORLD && pos.getY() >= FLOOR_BOTTOM && pos.getY() <= FLOOR_TOP;
    }

    /** Whether this tool can mine bedrock: a bedrock charm, set in a tool that digs as a pickaxe, at mining level 7. */
    public static boolean tool(ItemStack held) {
        if (!(held.getItem() instanceof ForgedToolItem forged) || Inlays.count(held, Inlays.Inlay.BEDROCK_CHARM) == 0) return false;
        ToolType type = forged.type();
        if (type.mines != BlockTags.MINEABLE_WITH_PICKAXE && type.alsoMines != BlockTags.MINEABLE_WITH_PICKAXE) return false;
        Metal metal = held.get(Forge.METAL.get());
        if (metal == null) return false;
        ToolStats st = ToolStats.of(metal, held.getOrDefault(Forge.HANDLE.get(), "oak"), held.getOrDefault(Forge.SCORCH.get(), 0f)).withInlays(held);
        return st.level() == ToolStats.Level.ABOVE_NETHERITE;
    }

    /** The share of a block this player mines in one tick, or -1 if the charm has nothing to say about it. */
    public static float progress(Player player, BlockState state, BlockPos pos) {
        if (!floor(player.level(), state, pos) || !tool(player.getMainHandItem())) return -1;
        return 1f / TICKS;
    }

    /** A mithril ingot: a cast ingot that is at least half mithril. */
    public static boolean mithrilIngot(ItemStack s) {
        if (!s.is(Forge.ALLOY_INGOT.get())) return false;
        Metal m = s.get(Forge.METAL.get());
        return m != null && m.share(Fantasy.MITHRIL) >= MITHRIL_INGOT;
    }

    /** The charm's recipe names any cast ingot; this turns it down unless every one in the grid is a mithril ingot. */
    public static boolean refuses(ItemStack result, CraftingInput input) {
        if (!result.is(Forge.BEDROCK_CHARM.get())) return false;
        for (int i = 0; i < input.size(); i++) {
            ItemStack s = input.getItem(i);
            if (s.is(Forge.ALLOY_INGOT.get()) && !mithrilIngot(s)) return true;
        }
        return false;
    }
}
