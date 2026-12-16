package io.github.alexlacy.wrought.smith;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.alexlacy.wrought.smelt.BellowsBlock;
import io.github.alexlacy.wrought.smelt.BloomeryContent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;

/**
 * {@code /wrought smithy}, the feel check's kit: puts the player in survival mode and places a working smithy in front
 * of them on flat ground. Seen from where the player stands, three blocks ahead and from left to right: a bellows with a
 * lever on its near side (off), a forge with 16 charcoal and not lit, a gap, the stone anvil with open ground on all four
 * sides, a gap, and a full water cauldron. Two blocks behind that row: a chest with the tools, a grindstone and a
 * crafting table. Behind those, a row of 6 stone and 3 iron ore to mine.
 */
public final class SmithyCommand {
    private SmithyCommand() {}

    /** Pages of the Smith's Notes: one per step, from the lang file. */
    public static final int NOTE_PAGES = 11;

    /** Adds {@code smithy} under {@code /wrought}. */
    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("smithy").executes(SmithyCommand::run);
    }

    /** The Smith's Notes: a written book, one page per step. */
    public static ItemStack notes() {
        List<Filterable<Component>> pages = new ArrayList<>();
        for (int i = 1; i <= NOTE_PAGES; i++) pages.add(Filterable.passThrough(Component.translatable("book.wrought.smiths_notes.page" + i)));
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Smith's Notes"), "Wrought", 0, pages, true));
        return book;
    }

    /** What the chest holds, in slot order. */
    public static List<ItemStack> kit() {
        List<ItemStack> out = new ArrayList<>(List.of(
                new ItemStack(BloomeryContent.TONGS.get()),
                new ItemStack(SmithContent.STONE_HAMMER.get()),
                new ItemStack(SmithContent.PUNCH.get()),
                new ItemStack(SmithContent.PICK_HEAD_PATTERN.get())));
        for (int i = 0; i < 3; i++) out.add(Pieces.newBloom());
        out.add(new ItemStack(Items.CHARCOAL, 16));
        out.add(new ItemStack(Items.FLINT_AND_STEEL));
        out.add(new ItemStack(Items.STICK, 8));
        out.add(notes());
        return out;
    }

    /** Where each block of the smithy goes, for a player at {@code origin} facing {@code ahead}. */
    static Map<BlockPos, BlockState> layout(BlockPos origin, Direction ahead) {
        Direction right = ahead.getClockWise(), toPlayer = ahead.getOpposite();
        Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        BlockPos row = origin.relative(ahead, 3);
        out.put(row.relative(right, -2), SmithContent.FORGE.get().defaultBlockState());
        out.put(row.relative(right, -3), BloomeryContent.BELLOWS.get().defaultBlockState().setValue(BellowsBlock.FACING, right));
        out.put(row.relative(right, -3).relative(toPlayer), Blocks.LEVER.defaultBlockState()
                .setValue(FaceAttachedHorizontalDirectionalBlock.FACE, AttachFace.WALL)
                .setValue(FaceAttachedHorizontalDirectionalBlock.FACING, toPlayer));
        out.put(row, SmithContent.STONE_ANVIL.get().defaultBlockState().setValue(PieceHolderBlock.AXIS, Geometry.axisFor(ahead)));
        out.put(row.relative(right, 2), Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
        BlockPos back = origin.relative(ahead, 5);
        out.put(back.relative(right, -2), Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, toPlayer));
        out.put(back, Blocks.GRINDSTONE.defaultBlockState()
                .setValue(FaceAttachedHorizontalDirectionalBlock.FACE, AttachFace.FLOOR)
                .setValue(FaceAttachedHorizontalDirectionalBlock.FACING, toPlayer));
        out.put(back.relative(right, 2), Blocks.CRAFTING_TABLE.defaultBlockState());
        BlockPos ore = origin.relative(ahead, 7);
        for (int i = 0; i < 9; i++) out.put(ore.relative(right, i - 4), (i < 6 ? Blocks.STONE : Blocks.IRON_ORE).defaultBlockState());
        return out;
    }

    /** The kit's forge: full of fuel but not lit. The tester lights it, and no fuel burns while they read. */
    static void stock(ForgeBlockEntity forge) {
        forge.setCharcoal(ForgeBlockEntity.MAX_CHARCOAL);
    }

    /** Builds the smithy. Returns false, placing nothing, if a spot is taken or has no solid ground under it. */
    public static boolean place(ServerLevel level, BlockPos origin, Direction ahead) {
        Map<BlockPos, BlockState> layout = layout(origin, ahead);
        for (var e : layout.entrySet()) {
            BlockPos p = e.getKey();
            if (e.getValue().is(Blocks.LEVER)) {
                if (!level.getBlockState(p).canBeReplaced()) return false;
            } else if (!level.getBlockState(p).canBeReplaced() || !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) {
                return false;
            }
        }
        // The lever goes on last, once the bellows it hangs on is there.
        layout.forEach((p, s) -> {
            if (!s.is(Blocks.LEVER)) level.setBlock(p, s, 3);
        });
        layout.forEach((p, s) -> {
            if (s.is(Blocks.LEVER)) level.setBlock(p, s, 3);
        });
        for (var e : layout.entrySet()) {
            BlockPos p = e.getKey();
            if (level.getBlockEntity(p) instanceof ForgeBlockEntity forge) stock(forge);
            if (e.getValue().is(Blocks.CHEST)) {
                Container box = ChestBlock.getContainer((ChestBlock) Blocks.CHEST, e.getValue(), level, p, true);
                if (box == null) continue;
                List<ItemStack> items = kit();
                for (int i = 0; i < items.size() && i < box.getContainerSize(); i++) box.setItem(i, items.get(i));
                box.setChanged();
            }
        }
        return true;
    }

    private static int run(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        if (!place(c.getSource().getLevel(), player.blockPosition(), player.getDirection())) {
            c.getSource().sendFailure(Component.translatable("commands.wrought.smithy.no_room"));
            return 0;
        }
        player.setGameMode(GameType.SURVIVAL);
        c.getSource().sendSuccess(() -> Component.translatable("commands.wrought.smithy.success"), false);
        return 1;
    }
}
