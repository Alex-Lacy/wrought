package wrought.smith;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import wrought.Wrought;
import wrought.bloomery.BloomeryContent;
import wrought.bloomery.HearthBlock;
import wrought.ore.OrePieces;
import wrought.ore.OreType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;

/**
 * {@code /wrought smithy}, the test kit: puts the player in survival mode and places a working smithy in front
 * of them on flat ground. Seen from where the player stands, three blocks ahead and from left to right: a bellows with a
 * lever on its near side (off), a forge with 16 charcoal and not lit, a gap, the stone anvil with open ground on all four
 * sides, a gap, and a full water cauldron. Two blocks behind that row: a chest with the tools, a grindstone and a
 * crafting table. Behind those, a row of 6 stone and 3 iron ore to mine. Two blocks right of the cauldron stands a built
 * bloomery: pit dug and packed, hearth, shaft, its own bellows and lever, and a step dug down in front of the arch.
 */
public final class SmithyCommand {
    private SmithyCommand() {}

    /** Adds {@code smithy} under {@code /wrought}. */
    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("smithy").executes(SmithyCommand::run);
    }

    /** The Smith's Notes. */
    public static ItemStack notes() {
        return new ItemStack(BloomeryContent.SMITHS_NOTES.get());
    }

    /** The ore the chest holds, each as raw iron of that type: a phosphoric ore, a clean rich one, a fluxing one, a sulfurous one and a flinty one. */
    static final Map<String, Integer> KIT_ORE = kitOre();

    private static Map<String, Integer> kitOre() {
        Map<String, Integer> m = new LinkedHashMap<>();
        m.put("bog_iron", 9);
        m.put("clean_hematite", 9);
        m.put("noric_siderite", 8);
        m.put("pyrite_iron", 8);
        m.put("banded_magnetite", 8);
        return m;
    }

    /** What the chest holds, in slot order. */
    public static List<ItemStack> kit() {
        List<ItemStack> out = new ArrayList<>(List.of(
                new ItemStack(SmithContent.TONGS.get()),
                new ItemStack(SmithContent.STONE_HAMMER.get()),
                new ItemStack(SmithContent.PUNCH.get()),
                new ItemStack(SmithContent.PICK_HEAD_PATTERN.get())));
        for (int i = 0; i < 3; i++) out.add(Pieces.newBloom());
        out.add(new ItemStack(Items.CHARCOAL, 16));
        out.add(new ItemStack(Items.FLINT_AND_STEEL));
        out.add(new ItemStack(Items.STICK, 8));
        out.add(notes());
        // For the furnace: a second one to build, its fuel, packing and light, a fire to roast on, and the ore.
        out.add(new ItemStack(BloomeryContent.HEARTH_ITEM.get()));
        out.add(new ItemStack(BloomeryContent.SHAFT_ITEM.get()));
        out.add(new ItemStack(Items.CHARCOAL, 64));
        out.add(new ItemStack(Items.STICK, 16));
        out.add(new ItemStack(Items.WHEAT, 8));
        out.add(new ItemStack(Items.TORCH, 8));
        out.add(new ItemStack(Items.CAMPFIRE));
        out.add(new ItemStack(SmithContent.TONGS.get()));
        // To dig the slag out of the pit and read it.
        out.add(new ItemStack(Items.STONE_PICKAXE));
        KIT_ORE.forEach((ore, n) -> out.add(OrePieces.stack(ResourceKey.create(OreType.REGISTRY, Wrought.id(ore)), 0, n)));
        return out;
    }

    /** Where each block of the smithy goes, for a player at {@code origin} facing {@code ahead}. */
    static Map<BlockPos, BlockState> layout(BlockPos origin, Direction ahead) {
        Direction right = ahead.getClockWise(), toPlayer = ahead.getOpposite();
        Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        BlockPos row = origin.relative(ahead, 3);
        out.put(row.relative(right, -2), SmithContent.FORGE.get().defaultBlockState());
        out.put(row.relative(right, -3), SmithContent.BELLOWS.get().defaultBlockState().setValue(BellowsBlock.FACING, right));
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
        // The furnace, to the right of the cauldron: the pit dug and packed, a step dug down in front of the arch, the
        // hearth with its arch toward the player, the shaft on it, and its own bellows and lever on its far side.
        BlockPos hearth = row.relative(right, 4);
        out.put(hearth.below(), BloomeryContent.PACKING.get().defaultBlockState());
        out.put(hearth.relative(toPlayer).below(), Blocks.AIR.defaultBlockState());
        out.put(hearth, BloomeryContent.HEARTH.get().defaultBlockState().setValue(HearthBlock.FACING, toPlayer).setValue(HearthBlock.PACKED, true));
        out.put(hearth.above(), BloomeryContent.SHAFT.get().defaultBlockState());
        out.put(hearth.relative(right), SmithContent.BELLOWS.get().defaultBlockState().setValue(BellowsBlock.FACING, right.getOpposite()));
        out.put(hearth.relative(right).relative(toPlayer), Blocks.LEVER.defaultBlockState()
                .setValue(FaceAttachedHorizontalDirectionalBlock.FACE, AttachFace.WALL)
                .setValue(FaceAttachedHorizontalDirectionalBlock.FACING, toPlayer));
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
            if (e.getValue().is(Blocks.LEVER) || e.getValue().is(BloomeryContent.SHAFT.get())) {
                if (!level.getBlockState(p).canBeReplaced()) return false;
            } else if (e.getValue().isAir() || e.getValue().is(BloomeryContent.PACKING.get())) {
                // The pit and the step are dug out of the ground: anything a player could dig, and nothing that holds things.
                if (level.getBlockState(p).getDestroySpeed(level, p) < 0 || level.getBlockEntity(p) != null) return false;
            } else if (e.getValue().is(BloomeryContent.HEARTH.get())) {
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
