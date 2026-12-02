package io.github.alexlacy.wrought.forge;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;

/**
 * The tools that work three blocks square. The sledgehammer breaks the eight blocks around the one it is aimed at, in
 * the plane it is swung into; the scythe reaps the ripe crops around the one it cuts and leaves each replanted. Hold
 * sneak for a single block. Every extra block goes through the same break event as the first, so claims and
 * protections apply to each, and each costs the tool a use.
 */
public final class AreaTools {
    private AreaTools() {}

    /** Players whose extra blocks are being broken right now, so those breaks don't each start another square. */
    private static final Set<UUID> BUSY = new HashSet<>();

    /** Whether this player's wide head is breaking its extra blocks right now. */
    public static boolean busy(net.minecraft.world.entity.player.Player player) {
        return BUSY.contains(player.getUUID());
    }

    public static void onBreak(BreakBlockEvent event) {
        if (event.isCanceled() || !(event.getPlayer() instanceof ServerPlayer player) || !(event.getLevel() instanceof ServerLevel level)) return;
        if (BUSY.contains(player.getUUID())) return;
        ItemStack tool = player.getMainHandItem();
        if (!(tool.getItem() instanceof ForgedToolItem forged)) return;
        if (forged.type() == ToolType.SCYTHE && event.getState().getBlock() instanceof CropBlock && !player.isShiftKeyDown()) {
            event.setCanceled(true); // a scythe reaps; it never tears the plant out
            BUSY.add(player.getUUID());
            try {
                reap(level, event.getPos(), player, tool);
            } finally {
                BUSY.remove(player.getUUID());
            }
        } else if (forged.type() == ToolType.SLEDGEHAMMER && !player.isShiftKeyDown() && tool.isCorrectToolForDrops(event.getState())
                && event.getState().is(BlockTags.MINEABLE_WITH_PICKAXE)) {
            BUSY.add(player.getUUID());
            try {
                smash(level, event.getPos(), event.getState(), player);
            } finally {
                BUSY.remove(player.getUUID());
            }
        }
    }

    /** The eight blocks around {@code centre}, across the direction the player is looking. */
    static List<BlockPos> square(BlockPos centre, Direction.Axis across) {
        List<BlockPos> out = new java.util.ArrayList<>();
        for (int a = -1; a <= 1; a++)
            for (int b = -1; b <= 1; b++) {
                if (a == 0 && b == 0) continue;
                out.add(switch (across) {
                    case X -> centre.offset(0, a, b);
                    case Y -> centre.offset(a, 0, b);
                    case Z -> centre.offset(a, b, 0);
                });
            }
        return out;
    }

    /** Whether a sledgehammer's swing at a block of hardness {@code aimed} carries through a neighbour of this state. */
    static boolean smashes(BlockState state, ItemStack tool, float aimed, boolean hasBlockEntity) {
        float hardness = state.getBlock().defaultDestroyTime();
        // nothing much harder than what was aimed at (stone doesn't take obsidian with it), nothing unbreakable, no containers
        return !state.isAir() && !hasBlockEntity && hardness >= 0 && hardness <= aimed + 1.5f && state.is(BlockTags.MINEABLE_WITH_PICKAXE) && tool.isCorrectToolForDrops(state);
    }

    private static void smash(ServerLevel level, BlockPos centre, BlockState aimed, ServerPlayer player) {
        Direction.Axis across = Direction.getApproximateNearest(player.getLookAngle()).getAxis();
        float hardness = aimed.getBlock().defaultDestroyTime();
        for (BlockPos p : square(centre, across)) {
            ItemStack tool = player.getMainHandItem();
            if (!(tool.getItem() instanceof ForgedToolItem)) return; // it broke
            if (smashes(level.getBlockState(p), tool, hardness, level.getBlockEntity(p) != null)) player.gameMode.destroyBlock(p);
        }
    }

    /** Reaps the ripe crops in the three-by-three around {@code centre}: each drops its harvest less one seed, and starts again. */
    static int reap(ServerLevel level, BlockPos centre, ServerPlayer player, ItemStack tool) {
        int reaped = 0;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos p = centre.offset(dx, 0, dz);
                BlockState state = level.getBlockState(p);
                if (!(state.getBlock() instanceof CropBlock crop) || !crop.isMaxAge(state)) continue;
                if (!(tool.getItem() instanceof ForgedToolItem)) return reaped;
                if (!p.equals(centre) && NeoForge.EVENT_BUS.post(new BreakBlockEvent(level, p, state, player)).isCanceled()) continue; // someone else's field
                boolean seeded = false;
                for (ItemStack drop : Block.getDrops(state, level, p, null, player, tool)) {
                    if (!seeded && drop.getItem() instanceof BlockItem seed && seed.getBlock() == crop) {
                        drop.shrink(1); // the seed that goes back in the ground
                        seeded = true;
                    }
                    if (!drop.isEmpty()) Block.popResource(level, p, drop);
                }
                level.levelEvent(2001, p, Block.getId(state));
                level.setBlock(p, crop.getStateForAge(0), 3);
                Additives.fertilize(level, p.immutable(), tool);
                tool.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
                reaped++;
            }
        return reaped;
    }
}
