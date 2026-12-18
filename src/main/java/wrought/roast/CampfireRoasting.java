package wrought.roast;

import wrought.Wrought;
import wrought.bloomery.rule.Numbers;
import wrought.bloomery.rule.OrePiece;
import wrought.ore.OrePieces;
import wrought.smith.Handling;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Roasting ore on a campfire (spec section 4). The fire itself is vanilla: a piece goes on as food does and cooks for one
 * roast step. When the step ends the campfire drops its result inside its own block space; that is caught here, and a
 * piece that still needs fire goes straight back on, so the smith sees one piece lie there until it is roasted through
 * and then drop off. A piece taken off early keeps the steps it has finished, because the stack lying on the fire only
 * changes at the end of a step.
 * <p>
 * The signs come from the piece: blue flames and white fume while it holds sulfur, thin steam while it only loses water
 * or carbonate, and a dull red glow for its last three seconds.
 */
public final class CampfireRoasting {
    private CampfireRoasting() {}

    /** The glow before the piece drops, and how long before the end the fume of the last step stops (ticks). */
    static final int ENDING_TICKS = 60, FUME_STOPS_TICKS = 100;

    private record Pending(BlockPos pos, ItemStack stack) {}

    /** Pieces to set back on their fire at the end of this tick: the campfire is still holding the old stack while it drops the new one. */
    private static final Map<ResourceKey<Level>, List<Pending>> PENDING = new ConcurrentHashMap<>();
    /** Campfires that may have ore on them, for the signs. Forgotten at a restart, which only costs the signs of pieces already lying there. */
    private static final Map<ResourceKey<Level>, Set<BlockPos>> FIRES = new ConcurrentHashMap<>();

    private static final Field PROGRESS = field("cookingProgress"), TIME = field("cookingTime");

    private static Field field(String name) {
        try {
            Field f = CampfireBlockEntity.class.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Wrought.LOGGER.warn("[wrought] Cannot read a campfire's {}: roasting ore will not glow before it drops", name);
            return null;
        }
    }

    /** Ticks left of the slot's roast step, or -1 if the campfire's clock cannot be read. */
    static int ticksLeft(CampfireBlockEntity fire, int slot) {
        if (PROGRESS == null || TIME == null) return -1;
        try {
            return ((int[]) TIME.get(fire))[slot] - ((int[]) PROGRESS.get(fire))[slot];
        } catch (ReflectiveOperationException | RuntimeException e) {
            return -1;
        }
    }

    /** Moves the slot's clock to {@code left} ticks before the end of its step. For tests. */
    public static void skipTo(CampfireBlockEntity fire, int slot, int left) {
        try {
            ((int[]) PROGRESS.get(fire))[slot] = Math.max(0, ((int[]) TIME.get(fire))[slot] - left);
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A piece that is roasted through is refused with its line; any other piece is the campfire's own business. */
    static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        ItemStack stack = event.getItemStack();
        if (!OrePieces.isPiece(stack)) return;
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        if (!(level.getBlockState(pos).getBlock() instanceof CampfireBlock)) return;
        OrePiece piece = OrePieces.of(stack);
        if (piece == null) return;
        if (OrePieces.roastedThrough(piece)) {
            Handling.say(event.getEntity(), "roast.through");
            event.setCanceled(true);
            event.setCancellationResult(level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.CONSUME);
            return;
        }
        if (!level.isClientSide()) watch(level, pos);
    }

    static void watch(Level level, BlockPos pos) {
        FIRES.computeIfAbsent(level.dimension(), d -> ConcurrentHashMap.newKeySet()).add(pos.immutable());
    }

    /** The end of a roast step: the piece drops off if it is done or its fire is gone, and otherwise goes back on. */
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof ItemEntity item)) return;
        ItemStack stack = item.getItem();
        // The glow of a piece's last seconds belongs to the fire. A piece that left its fire glowing, because the
        // fire was broken or doused, must not keep the mark: it would never stack with its like again.
        if (stack.has(RoastComponents.ROAST_ENDING.get())) {
            stack = stack.copy();
            stack.remove(RoastComponents.ROAST_ENDING.get());
            item.setItem(stack);
        }
        if (!stack.has(RoastComponents.CAMPFIRE_ROAST.get())) return;
        ItemStack out = stack.copy();
        out.remove(RoastComponents.CAMPFIRE_ROAST.get());
        item.setItem(out);
        OrePiece piece = OrePieces.of(out);
        BlockPos pos = item.blockPosition();
        BlockState fire = event.getLevel().getBlockState(pos);
        if (piece == null || OrePieces.roastedThrough(piece) || !(fire.getBlock() instanceof CampfireBlock) || !fire.getValue(CampfireBlock.LIT)) return;
        event.setCanceled(true);
        PENDING.computeIfAbsent(event.getLevel().dimension(), d -> new ArrayList<>()).add(new Pending(pos.immutable(), out));
    }

    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        List<Pending> pending = PENDING.remove(level.dimension());
        if (pending != null) for (Pending p : pending) {
            if (level.getBlockEntity(p.pos) instanceof CampfireBlockEntity fire && fire.placeFood(level, null, p.stack)) watch(level, p.pos);
            else Containers.dropItemStack(level, p.pos.getX(), p.pos.getY(), p.pos.getZ(), p.stack);
        }
        Set<BlockPos> fires = FIRES.get(level.dimension());
        if (fires == null || fires.isEmpty()) return;
        long now = level.getGameTime();
        for (Iterator<BlockPos> it = fires.iterator(); it.hasNext(); ) {
            BlockPos pos = it.next();
            if (!level.isLoaded(pos)) continue;
            if (!(level.getBlockEntity(pos) instanceof CampfireBlockEntity fire) || !signs(level, pos, fire, now)) it.remove();
        }
    }

    /** Shows the signs of every piece of ore on this fire. Returns false when there is none, so the fire can be forgotten. */
    private static boolean signs(ServerLevel level, BlockPos pos, CampfireBlockEntity fire, long now) {
        boolean any = false;
        BlockState state = fire.getBlockState();
        boolean lit = state.getBlock() instanceof CampfireBlock && state.getValue(CampfireBlock.LIT);
        Numbers k = OrePieces.numbers();
        var items = fire.getItems();
        for (int slot = 0; slot < items.size(); slot++) {
            ItemStack stack = items.get(slot);
            OrePiece piece = OrePieces.of(stack);
            if (piece == null) continue;
            any = true;
            if (!lit) continue;
            int left = ticksLeft(fire, slot);
            boolean lastStep = piece.roastsToFinish() <= 1 || piece.roasts() + 1 >= k.roastMax;
            if (lastStep && left >= 0 && left <= ENDING_TICKS && !stack.has(RoastComponents.ROAST_ENDING.get())) {
                stack.set(RoastComponents.ROAST_ENDING.get(), net.minecraft.util.Unit.INSTANCE);
                fire.setChanged();
                level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
            }
            // The four places sit toward the corners; the signs rise from the piece's own.
            double x = pos.getX() + 0.5 + ((slot & 1) == 0 ? -0.2 : 0.2), y = pos.getY() + 0.5, z = pos.getZ() + 0.5 + ((slot & 2) == 0 ? -0.2 : 0.2);
            if (piece.sulfurous(k)) {
                boolean fuming = !(lastStep && left >= 0 && left <= FUME_STOPS_TICKS);
                if ((now + slot) % 4 == 0) level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, x, y, z, 1, 0.05, 0.02, 0.05, 0.005);
                if (fuming && (now + slot) % (lastStep ? 6 : 2) == 0) level.sendParticles(ParticleTypes.WHITE_SMOKE, x, y + 0.15, z, 1, 0.05, 0.05, 0.05, 0.01);
                if (fuming && (now + slot * 7L) % 30 == 0) level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.12f, 1.7f);
            } else if ((now + slot) % 12 == 0 && losesGas(piece)) {
                level.sendParticles(ParticleTypes.SMOKE, x, y + 0.15, z, 1, 0.03, 0.05, 0.03, 0.005);
            }
        }
        return any;
    }

    /** Whether the next roast step changes what the piece is made of: water or carbonate is leaving. */
    private static boolean losesGas(OrePiece piece) {
        OrePiece next = OrePieces.of(piece.ore(), piece.roasts() + 1);
        if (next == null || next == piece) return false;
        Set<String> minerals = new HashSet<>(piece.mol().keySet());
        minerals.addAll(next.mol().keySet());
        double moved = 0;
        for (String m : minerals) moved += Math.abs(piece.mol().getOrDefault(m, 0.0) - next.mol().getOrDefault(m, 0.0));
        return moved > 0.01;
    }

    /** A fire whose chunk unloads is forgotten: it is watched again when ore is next set on it. */
    static void onChunkUnload(ChunkEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Set<BlockPos> fires = FIRES.get(level.dimension());
        if (fires == null || fires.isEmpty()) return;
        ChunkPos chunk = event.getChunk().getPos();
        fires.removeIf(pos -> (pos.getX() >> 4) == chunk.x() && (pos.getZ() >> 4) == chunk.z());
    }

    static void onStopped(ServerStoppedEvent event) {
        PENDING.clear();
        FIRES.clear();
    }
}
