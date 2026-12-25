package wrought.smith;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import wrought.Wrought;
import wrought.bloomery.BloomeryContent;
import wrought.bloomery.HearthBlock;
import wrought.ore.OrePieces;
import wrought.ore.OreType;
import wrought.smith.rule.Makeup;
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
 * bloomery: hearth, shaft, and its own bellows and lever.
 */
public final class SmithyCommand {
    private SmithyCommand() {}

    /** Adds {@code smithy} under {@code /wrought}. */
    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("smithy").executes(c -> run(c, kit(), "commands.wrought.smithy.success")).then(Commands.literal("anvil").executes(c -> {
            SmithHint.reset(c.getSource().getPlayerOrException());
            return run(c, anvilKit(), "commands.wrought.smithy.anvil.success");
        }));
    }

    /** The Smith's Notes. */
    public static ItemStack notes() {
        return new ItemStack(BloomeryContent.SMITHS_NOTES.get());
    }

    /** The one ore the chest holds, and how many pieces of it: this build smelts clean hematite only. */
    static final String KIT_ORE = "clean_hematite";
    static final int KIT_ORE_COUNT = 12;

    /** What the chest holds, in slot order. */
    public static List<ItemStack> kit() {
        List<ItemStack> out = new ArrayList<>(List.of(
                new ItemStack(SmithContent.TONGS.get()),
                new ItemStack(SmithContent.STONE_HAMMER.get()),
                new ItemStack(SmithContent.PUNCH.get()),
                new ItemStack(SmithContent.PICK_HEAD_PATTERN.get())));
        out.add(new ItemStack(Items.CHARCOAL, 16));
        out.add(new ItemStack(Items.FLINT_AND_STEEL));
        out.add(new ItemStack(Items.STICK, 8));
        out.add(notes());
        // For the furnace: a second one to build, its fuel and light, tongs for the bloom, and the ore.
        out.add(new ItemStack(BloomeryContent.HEARTH_ITEM.get()));
        out.add(new ItemStack(BloomeryContent.SHAFT_ITEM.get()));
        out.add(new ItemStack(Items.CHARCOAL, 64));
        out.add(new ItemStack(Items.TORCH, 4));
        out.add(new ItemStack(SmithContent.TONGS.get()));
        // To take a furnace down.
        out.add(new ItemStack(Items.STONE_PICKAXE));
        out.add(OrePieces.stack(ResourceKey.create(OreType.REGISTRY, Wrought.id(KIT_ORE)), 0, KIT_ORE_COUNT));
        // To fill the cauldron again: quenching a piece at orange or hotter costs it a level.
        out.add(new ItemStack(Items.WATER_BUCKET));
        return out;
    }

    /** The feel-check bloom of the new anvil loop: 150 units of soft iron, well tapped, with 34 of slag. */
    public static final int ANVIL_BLOOM = 150, ANVIL_BLOOM_SLAG = 34;
    /** The two foreign bars of the anvil kit: bog iron (1.21% phosphorus) and hard steel (0.77% carbon). */
    public static final Makeup BOG_IRON = new Makeup(80, 1210, 0, 0, 0), HARD_STEEL = Makeup.carbon(770);

    /** The anvil kit's bloom. */
    public static ItemStack anvilBloom() {
        return Pieces.bloom(ANVIL_BLOOM, ANVIL_BLOOM_SLAG, MetalRecord.of(Makeup.SOFT_IRON, "wrought:" + KIT_ORE));
    }

    /**
     * The kit of {@code /wrought smithy anvil}, for the new anvil loop's feel-check: the smithy's kit, and with it the
     * bar pattern, a ready-made bloom, one bog-iron bar and one hard-steel bar.
     */
    public static List<ItemStack> anvilKit() {
        // What the anvil loop needs and nothing of the bloomery (spec 19.6): nothing in the chest is a false lead.
        return new ArrayList<>(List.of(
                new ItemStack(SmithContent.TONGS.get()),
                new ItemStack(SmithContent.STONE_HAMMER.get()),
                new ItemStack(SmithContent.PUNCH.get()),
                new ItemStack(SmithContent.PICK_HEAD_PATTERN.get()),
                new ItemStack(SmithContent.BAR_PATTERN.get()), anvilBloom(), Stocks.bar(BOG_IRON, 1), Stocks.bar(HARD_STEEL, 1),
                // Two soft-iron bars more (spec 20.3): the weld can be reached whatever was done with the bloom.
                Stocks.bar(Makeup.SOFT_IRON, 2),
                // Enough to last a sitting with the bellows left on.
                new ItemStack(Items.CHARCOAL, 64),
                new ItemStack(Items.FLINT_AND_STEEL),
                new ItemStack(Items.STICK, 8),
                notes(),
                // To fill the cauldron again: quenching a piece at orange or hotter costs it a level.
                new ItemStack(Items.WATER_BUCKET)));
    }

    /** Where each block of the smithy goes, for a player at {@code origin} facing {@code ahead}. */
    static Map<BlockPos, BlockState> layout(BlockPos origin, Direction ahead) {
        Direction right = ahead.getClockWise(), toPlayer = ahead.getOpposite();
        Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        BlockPos row = origin.relative(ahead, 3);
        out.put(row.relative(right, -2), SmithContent.FORGE.get().defaultBlockState());
        // The bellows stand behind the forge with their lever on the side that faces the anvil (spec 20.3): the smith
        // works them from the anvil, and all four sides of the anvil stay free to stand at.
        BlockPos bellows = row.relative(right, -2).relative(ahead);
        out.put(bellows, SmithContent.BELLOWS.get().defaultBlockState().setValue(BellowsBlock.FACING, toPlayer));
        out.put(bellows.relative(right), Blocks.LEVER.defaultBlockState()
                .setValue(FaceAttachedHorizontalDirectionalBlock.FACE, AttachFace.WALL)
                .setValue(FaceAttachedHorizontalDirectionalBlock.FACING, right));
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
        // The furnace, to the right of the cauldron: the hearth with its arch toward the player, the shaft on it, and
        // its own bellows and lever on its far side.
        BlockPos hearth = row.relative(right, 4);
        out.put(hearth, BloomeryContent.HEARTH.get().defaultBlockState().setValue(HearthBlock.FACING, toPlayer));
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

    /**
     * Whether the smithy may take this spot's place: air, anything replaceable such as grass, and any plant or other
     * block with no body to it, such as a flower or a sapling. The command clears those itself.
     */
    static boolean clearable(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.canBeReplaced()) return true;
        return s.getCollisionShape(level, p).isEmpty() && s.getFluidState().isEmpty() && !s.hasBlockEntity();
    }

    /**
     * What stops the smithy being built, as a line for the player, or null if nothing does: the first block in the
     * way, by name and place, or the first spot with no solid ground under it.
     */
    static Component obstacle(ServerLevel level, Map<BlockPos, BlockState> layout) {
        for (var e : layout.entrySet()) {
            BlockPos p = e.getKey();
            if (!clearable(level, p))
                return Component.translatable("commands.wrought.smithy.blocked", level.getBlockState(p).getBlock().getName(), p.getX(), p.getY(), p.getZ());
            boolean hangs = e.getValue().is(Blocks.LEVER) || e.getValue().is(BloomeryContent.SHAFT.get());
            if (!hangs && !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP))
                return Component.translatable("commands.wrought.smithy.no_ground", p.getX(), p.getY() - 1, p.getZ());
        }
        return null;
    }

    /** Builds the smithy. Returns false, placing nothing, if a spot is taken or has no solid ground under it. */
    public static boolean place(ServerLevel level, BlockPos origin, Direction ahead) {
        return place(level, origin, ahead, kit());
    }

    /** Builds the smithy with these items in its chest. */
    public static boolean place(ServerLevel level, BlockPos origin, Direction ahead, List<ItemStack> items) {
        Map<BlockPos, BlockState> layout = layout(origin, ahead);
        if (obstacle(level, layout) != null) return false;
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
                for (int i = 0; i < items.size() && i < box.getContainerSize(); i++) box.setItem(i, items.get(i));
                box.setChanged();
            }
        }
        return true;
    }

    private static int run(CommandContext<CommandSourceStack> c, List<ItemStack> items, String success) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        // A refusal says what is in the way (spec 18.6).
        Component obstacle = obstacle(c.getSource().getLevel(), layout(player.blockPosition(), player.getDirection()));
        if (obstacle != null || !place(c.getSource().getLevel(), player.blockPosition(), player.getDirection(), items)) {
            c.getSource().sendFailure(obstacle != null ? obstacle : Component.translatable("commands.wrought.smithy.no_room"));
            return 0;
        }
        player.setGameMode(GameType.SURVIVAL);
        c.getSource().sendSuccess(() -> Component.translatable(success), false);
        return 1;
    }
}
