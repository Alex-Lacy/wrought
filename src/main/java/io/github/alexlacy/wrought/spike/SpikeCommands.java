package io.github.alexlacy.wrought.spike;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import io.github.alexlacy.wrought.Wrought;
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
 * /wrought floor <radius>: what lies below the bedrock floor in the chunks around you (or spawn, from the console).
 */
public final class SpikeCommands {
    private SpikeCommands() {}

    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("wrought")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("floor").then(Commands.argument("radius", IntegerArgumentType.integer(0, 8)).executes(SpikeCommands::floor)))
                .then(Commands.literal("antarcticite").then(Commands.argument("radius", IntegerArgumentType.integer(0, 8)).executes(SpikeCommands::antarcticite))));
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

    /** Finds the nearest biome that grows antarcticite and counts the crystal clusters in the chunks around that spot. */
    private static int antarcticite(CommandContext<CommandSourceStack> c) {
        ServerLevel level = c.getSource().getLevel();
        int r = IntegerArgumentType.getInteger(c, "radius");
        var found = level.findClosestBiome3d(b -> b.is(io.github.alexlacy.wrought.forge.AntarcticiteFeature.BIOMES), BlockPos.containing(c.getSource().getPosition()), 6400, 32, 64);
        if (found == null) {
            c.getSource().sendSuccess(() -> Component.literal("[wrought] antarcticite: no such biome within 6400 blocks"), false);
            return 0;
        }
        BlockPos centre = found.getFirst();
        Map<String, Integer> onWhat = new TreeMap<>();
        int chunks = 0, clusters = 0;
        for (int cx = (centre.getX() >> 4) - r; cx <= (centre.getX() >> 4) + r; cx++) {
            for (int cz = (centre.getZ() >> 4) - r; cz <= (centre.getZ() >> 4) + r; cz++) {
                ChunkAccess chunk = level.getChunk(cx, cz);
                chunks++;
                BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
                for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 40; y < 260; y++) {
                    if (!chunk.getBlockState(at.set(cx * 16 + x, y, cz * 16 + z)).is(io.github.alexlacy.wrought.forge.Forge.ANTARCTICITE_CRYSTAL.get())) continue;
                    clusters++;
                    onWhat.merge(BuiltInRegistries.BLOCK.getKey(chunk.getBlockState(at.below()).getBlock()).toString(), 1, Integer::sum);
                }
            }
        }
        String line = String.format("[wrought] antarcticite: %s at %s, %d chunks, %d clusters, standing on %s",
                found.getSecond().unwrapKey().map(k -> k.identifier().toString()).orElse("?"), centre.toShortString(), chunks, clusters, onWhat);
        Wrought.LOGGER.info(line);
        c.getSource().sendSuccess(() -> Component.literal(line), false);
        return 1;
    }
}
