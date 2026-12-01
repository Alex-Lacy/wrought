package io.github.alexlacy.wrought.spike;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import io.github.alexlacy.wrought.Wrought;
import io.github.alexlacy.wrought.look.MetalLook;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * /wrought look <alloy> <finish> <additive %> <temper C>: a metal sample with that look.
 * /wrought floor <radius>: what lies below the bedrock floor in the chunks around you (or spawn, from the console).
 */
public final class SpikeCommands {
    private SpikeCommands() {}

    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("wrought")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("look").then(Commands.argument("alloy", StringArgumentType.word())
                        .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(LookSpike.ALLOYS.keySet(), b))
                        .then(Commands.argument("finish", StringArgumentType.word())
                                .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(new String[] {"cast", "forged", "quenched"}, b))
                                .then(Commands.argument("additivePercent", FloatArgumentType.floatArg(0, 20))
                                        .then(Commands.argument("temperC", IntegerArgumentType.integer(0, 400)).executes(SpikeCommands::look))))))
                .then(Commands.literal("floor").then(Commands.argument("radius", IntegerArgumentType.integer(0, 8)).executes(SpikeCommands::floor))));
    }

    private static int look(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        String alloy = StringArgumentType.getString(c, "alloy");
        Map<String, Double> comp = LookSpike.ALLOYS.get(alloy);
        if (comp == null) {
            c.getSource().sendFailure(Component.literal("Alloys: " + String.join(", ", LookSpike.ALLOYS.keySet())));
            return 0;
        }
        MetalLook.Finish finish;
        try {
            finish = MetalLook.Finish.valueOf(StringArgumentType.getString(c, "finish").toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            c.getSource().sendFailure(Component.literal("Finishes: cast, forged, quenched"));
            return 0;
        }
        var player = c.getSource().getPlayerOrException();
        var metal = new LookSpike.Metal(comp, finish, 0xF2F2F2, FloatArgumentType.getFloat(c, "additivePercent") / 100f,
                IntegerArgumentType.getInteger(c, "temperC"), player.getRandom().nextLong());
        player.getInventory().add(LookSpike.sample(alloy, metal));
        return 1;
    }

    /** Counts every block below the bedrock floor (blocks under the lowest bedrock of each column) in the chunks around. */
    private static int floor(CommandContext<CommandSourceStack> c) {
        ServerLevel level = c.getSource().getLevel();
        int r = IntegerArgumentType.getInteger(c, "radius");
        BlockPos centre = BlockPos.containing(c.getSource().getPosition());
        Map<String, Integer> below = new TreeMap<>();
        int columns = 0, lowestFloor = Integer.MAX_VALUE, highestFloor = Integer.MIN_VALUE;
        for (int cx = (centre.getX() >> 4) - r; cx <= (centre.getX() >> 4) + r; cx++) {
            for (int cz = (centre.getZ() >> 4) - r; cz <= (centre.getZ() >> 4) + r; cz++) {
                ChunkAccess chunk = level.getChunk(cx, cz);
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(cx * 16 + x, level.getMinY(), cz * 16 + z);
                        int floor = Integer.MIN_VALUE;
                        for (int y = level.getMinY(); y < level.getMinY() + 24; y++) {
                            if (chunk.getBlockState(at.setY(y)).is(Blocks.BEDROCK)) {
                                floor = y;
                                break;
                            }
                        }
                        columns++;
                        if (floor == Integer.MIN_VALUE) {
                            below.merge("(no bedrock floor)", 1, Integer::sum);
                            continue;
                        }
                        lowestFloor = Math.min(lowestFloor, floor);
                        highestFloor = Math.max(highestFloor, floor);
                        for (int y = level.getMinY(); y < floor; y++) {
                            BlockState s = chunk.getBlockState(at.setY(y));
                            below.merge(BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString(), 1, Integer::sum);
                        }
                        // In a normal-depth world, ore nested in the bedrock band counts too.
                        for (int y = floor; y < floor + 6; y++) {
                            if (chunk.getBlockState(at.setY(y)).is(Spikes.HIHIIRO_ORE.get())) below.merge("wrought:hihiiro_ore (in bedrock band)", 1, Integer::sum);
                        }
                    }
                }
            }
        }
        String line = String.format("[wrought] floor: world min y %d, %d columns, bedrock floor bottom y %d..%d, below/at floor: %s",
                level.getMinY(), columns, lowestFloor, highestFloor, below);
        Wrought.LOGGER.info(line);
        c.getSource().sendSuccess(() -> Component.literal(line), false);
        return 1;
    }
}
