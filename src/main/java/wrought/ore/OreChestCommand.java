package wrought.ore;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import wrought.roast.RoastingContent;
import wrought.bloomery.BloomeryContent;
import wrought.smith.SmithContent;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

/**
 * {@code /wrought orechest [iron|copper|gold]}, a test command: places a chest in front of you filled with raw ore of
 * every ore type. With no metal, a double chest with 16 of each (iron, then copper, then gold, each by id) and 16 of
 * each trade ingot to compare; with a metal, a single chest of only that metal's ore types, 64 of each. Reads the ore
 * type registry, so ore types added later appear without code changes. Both end with a smelting kit (see {@link #kit()}).
 */
public final class OreChestCommand {
    private OreChestCommand() {}

    /** Adds {@code orechest} under {@code /wrought}. */
    static LiteralArgumentBuilder<CommandSourceStack> build() {
        var cmd = Commands.literal("orechest").executes(c -> place(c, null));
        for (Metal m : Metal.values()) cmd.then(Commands.literal(m.getSerializedName()).executes(c -> place(c, m)));
        return cmd;
    }

    /** Every ore type of the metal (all if null), iron then copper then gold, each by id. */
    static List<Holder.Reference<OreType>> oreTypes(ServerLevel level, Metal only) {
        return level.registryAccess().lookupOrThrow(OreType.REGISTRY).listElements()
                .filter(h -> only == null || h.value().metal() == only)
                .sorted(Comparator.<Holder.Reference<OreType>>comparingInt(h -> h.value().metal().ordinal())
                        .thenComparing(h -> h.key().identifier().toString()))
                .toList();
    }

    /** What goes in the chest, in slot order. */
    static List<ItemStack> contents(ServerLevel level, Metal only) {
        int count = only == null ? 16 : 64;
        List<ItemStack> out = new ArrayList<>();
        for (var ore : oreTypes(level, only)) {
            ItemStack s = new ItemStack(ore.value().metal().rawItem(), count);
            s.set(OreComponents.ORE_TYPE.get(), ore.key());
            out.add(s);
        }
        if (only == null) for (Metal m : Metal.values()) out.add(new ItemStack(m.ingot(), 16));
        out.addAll(kit());
        return out;
    }

    /** CHARCOAL_STACKS stacks of charcoal come with the smelting kit. */
    static final int CHARCOAL_STACKS = 4;

    /** A smelting kit after the ores: hearth, shaft, bellows with a lever, tongs, a campfire, torches, packing and charcoal. */
    static List<ItemStack> kit() {
        List<ItemStack> out = new ArrayList<>(List.of(
                new ItemStack(BloomeryContent.HEARTH_ITEM.get()),
                new ItemStack(BloomeryContent.SHAFT_ITEM.get()),
                new ItemStack(SmithContent.BELLOWS_ITEM.get()),
                new ItemStack(Items.LEVER),
                new ItemStack(Items.TORCH, 8),
                new ItemStack(Items.CAMPFIRE),
                new ItemStack(Items.STICK, 16),
                new ItemStack(SmithContent.TONGS.get())));
        for (int i = 0; i < CHARCOAL_STACKS; i++) out.add(new ItemStack(Items.CHARCOAL, 64));
        return out;
    }

    private static int place(CommandContext<CommandSourceStack> c, Metal only) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        ServerLevel level = c.getSource().getLevel();
        Direction ahead = player.getDirection();
        Direction front = ahead.getOpposite();
        BlockPos first = player.blockPosition().relative(ahead, 2);
        BlockState chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, front);
        Direction along = ChestBlock.getConnectedDirection(chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
        List<BlockPos> spots = new ArrayList<>(List.of(first));
        if (only == null) {
            chest = chest.setValue(ChestBlock.TYPE, ChestType.LEFT);
            spots.add(first.relative(along));
        }
        for (BlockPos p : spots) {
            if (!level.getBlockState(p).canBeReplaced()) {
                c.getSource().sendFailure(Component.translatable("commands.wrought.orechest.no_room"));
                return 0;
            }
        }
        level.setBlock(first, chest, 3);
        if (only == null) level.setBlock(spots.get(1), chest.setValue(ChestBlock.TYPE, ChestType.RIGHT), 3);
        Container box = ChestBlock.getContainer((ChestBlock) Blocks.CHEST, chest, level, first, true);
        if (box == null) {
            c.getSource().sendFailure(Component.translatable("commands.wrought.orechest.no_room"));
            return 0;
        }
        List<ItemStack> items = contents(level, only);
        int placed = Math.min(items.size(), box.getContainerSize());
        for (int i = 0; i < placed; i++) box.setItem(i, items.get(i));
        box.setChanged();
        int types = (int) items.stream().filter(s -> s.has(OreComponents.ORE_TYPE.get())).count();
        c.getSource().sendSuccess(() -> Component.translatable("commands.wrought.orechest.success", types), false);
        if (placed < items.size()) {
            int left = items.size() - placed;
            c.getSource().sendFailure(Component.translatable("commands.wrought.orechest.full", left));
        }
        return placed;
    }
}
