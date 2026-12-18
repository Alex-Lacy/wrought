package wrought.bloomery;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import wrought.Wrought;
import wrought.bloomery.rule.Numbers;
import wrought.bloomery.rule.Smelt;

/**
 * Where smelts are worked out (spec section 16). A smelt is a pure function of a snapshot taken on the server thread:
 * the pieces' minerals and porosity, the scrap's make-up, the charcoal count and the numbers. The worker reads no world,
 * block entity, registry or settings object. Smelts queue on one worker thread, made when the server starts and shut
 * down when it stops; a stopping server throws the queue away and never waits for it. Answers come back to a queue,
 * keyed by dimension, position, smelt id and revision, and are taken up in the server tick: an answer whose hearth is
 * not loaded, or whose id or revision no longer matches, is dropped, and the hearth asks again when it next needs one.
 * There is no wall-clock timeout: the work is bounded by the solver's own limits and the retry ladder.
 */
public final class SmeltWorker {
    private SmeltWorker() {}

    private record Key(Smelt.Charge charge, Numbers k) {}

    record Answer(ResourceKey<Level> dimension, BlockPos pos, UUID smelt, int revision, Smelt.Chem chem, Numbers k) {}

    private static final ConcurrentLinkedQueue<Answer> ANSWERS = new ConcurrentLinkedQueue<>();
    /** The same ordered charge gives the same result, so the last few are kept. */
    private static final Map<Key, Smelt.Chem> CACHE = Collections.synchronizedMap(new LinkedHashMap<>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, Smelt.Chem> eldest) {
            return size() > 64;
        }
    });
    private static volatile ExecutorService worker;

    static void onStart(ServerAboutToStartEvent event) {
        ANSWERS.clear();
        HELD.clear();
        worker = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "Wrought smelt worker");
            t.setDaemon(true);
            return t;
        });
    }

    static void onStop(ServerStoppingEvent event) {
        ExecutorService w = worker;
        worker = null;
        if (w != null) w.shutdownNow();
        ANSWERS.clear();
        HELD.clear();
    }

    /** The answer for this charge, if it has been worked out before; null otherwise. */
    static Smelt.Chem cached(Smelt.Charge charge, Numbers k) {
        return CACHE.get(new Key(charge, k));
    }

    /** Works the charge out now, on the calling thread. For tests and tools. */
    public static Smelt.Chem solveNow(Smelt.Charge charge, Numbers k) {
        Key key = new Key(charge, k);
        Smelt.Chem chem = CACHE.get(key);
        if (chem == null) CACHE.put(key, chem = Smelt.solve(charge, k));
        return chem;
    }

    /** Queues a smelt. Returns false if there is no worker to take it (the server is stopping). */
    static boolean ask(ResourceKey<Level> dimension, BlockPos pos, UUID smelt, int revision, Smelt.Charge charge, Numbers k) {
        ExecutorService w = worker;
        if (w == null) return false;
        BlockPos at = pos.immutable();
        try {
            w.execute(() -> {
                try {
                    ANSWERS.add(new Answer(dimension, at, smelt, revision, solveNow(charge, k), k));
                } catch (Throwable t) {
                    // Smelt.solve turns every failure of the solver into a sinter; this is for anything else.
                    Wrought.LOGGER.error("[wrought] A smelt could not be worked out", t);
                    ANSWERS.add(new Answer(dimension, at, smelt, revision, null, k));
                }
            });
            return true;
        } catch (RejectedExecutionException e) {
            return false;
        }
    }

    /** Hearths whose answers are kept back in the queue. For tests: this is how a slow smelt is played. */
    private static final java.util.Set<BlockPos> HELD = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Keeps answers for the hearth at {@code pos} waiting in the queue, or lets them through again. For tests. */
    public static void hold(BlockPos pos, boolean held) {
        if (held) HELD.add(pos.immutable());
        else HELD.remove(pos);
    }

    /** How many answers wait in the queue for the hearth at {@code pos}. For tests. */
    public static int waiting(BlockPos pos) {
        int n = 0;
        for (Answer a : ANSWERS) if (a.pos.equals(pos)) n++;
        return n;
    }

    /** Throws away the answers waiting for the hearth at {@code pos}, as a stopping server throws the queue away. For tests. */
    public static void discard(BlockPos pos) {
        ANSWERS.removeIf(a -> a.pos.equals(pos));
    }

    static void onTick(ServerTickEvent.Post event) {
        Answer a;
        java.util.List<Answer> kept = null;
        while ((a = ANSWERS.poll()) != null) {
            if (HELD.contains(a.pos)) {
                if (kept == null) kept = new java.util.ArrayList<>();
                kept.add(a);
                continue;
            }
            ServerLevel level = event.getServer().getLevel(a.dimension);
            if (level == null || !level.isLoaded(a.pos)) continue;
            if (level.getBlockEntity(a.pos) instanceof HearthBlockEntity hearth) hearth.answer(a);
        }
        if (kept != null) ANSWERS.addAll(kept);
    }
}
