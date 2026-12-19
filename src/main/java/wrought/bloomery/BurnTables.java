package wrought.bloomery;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import org.jspecify.annotations.Nullable;
import wrought.Wrought;
import wrought.bloomery.rule.Numbers;
import wrought.bloomery.rule.OrePiece;
import wrought.bloomery.rule.OreTable;
import wrought.ore.OrePieces;

/**
 * What a fire of each richness makes of an ore: the table the live burn reads ({@link OreTable}). A table is the
 * whole-charge smelting rule run 22 times for that ore, which is far too slow for the server thread, so it is made
 * once on a worker thread and kept. The worker reads no world, block entity or registry: a table is a pure function of
 * the piece and the numbers. No solve ever runs during a burn: a furnace takes no piece until the table is here.
 * <p>
 * This build smelts clean hematite only, and a roasted piece smelts as an unroasted one, so there is one table. It is
 * asked for when the server has started.
 */
public final class BurnTables {
    private BurnTables() {}

    /** The one ore this build smelts. */
    public static final String ORE = "wrought:clean_hematite";

    /**
     * A table is known by what it was made from: the piece and the text of the numbers file. Not by the numbers
     * object: in single player the client's copy of the ore table, read from the server's own message, takes the place
     * of the one the server loaded, and a table made at server start must still be found after that.
     */
    private record Key(OrePiece piece, String numbers) {}

    private static final Map<Key, OreTable> READY = new ConcurrentHashMap<>();
    private static final Set<Key> ASKED = ConcurrentHashMap.newKeySet();
    private static volatile @Nullable ExecutorService worker;
    /** Guards {@link #generation}. A table the worker began before {@link #forget} is not kept after it. */
    private static final Object LOCK = new Object();
    private static int generation;

    static void onStart(ServerAboutToStartEvent event) {
        ASKED.clear();
        worker = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "Wrought smelt worker");
            t.setDaemon(true);
            return t;
        });
    }

    static void onStarted(ServerStartedEvent event) {
        table();
    }

    static void onStop(ServerStoppingEvent event) {
        ExecutorService w = worker;
        worker = null;
        if (w != null) w.shutdownNow();
        ASKED.clear();
    }

    /** The piece every table of this build is made for: clean hematite as it is dug. */
    private static @Nullable OrePiece piece() {
        OrePiece p = OrePieces.of(ORE, 0);
        return p != null && p.ore().equals(ORE) ? p : null;
    }

    /** The table, or null while it is still being made. Asking starts the work if it has not begun. */
    public static @Nullable OreTable table() {
        OrePiece piece = piece();
        if (piece == null) return null;
        Numbers k = OrePieces.numbers();
        Key key = new Key(piece, k.json);
        OreTable t = READY.get(key);
        if (t != null) return t;
        ExecutorService w = worker;
        if (w == null || !ASKED.add(key)) return null;
        int asked;
        synchronized (LOCK) {
            asked = generation;
        }
        try {
            w.execute(() -> {
                try {
                    OreTable made = OreTable.of(piece, k);
                    // A table once known is never replaced: a burn holds on to the one it was given.
                    synchronized (LOCK) {
                        if (asked == generation) READY.putIfAbsent(key, made);
                    }
                } catch (Throwable e) {
                    Wrought.LOGGER.error("[wrought] The furnace's table could not be made", e);
                    ASKED.remove(key);
                }
            });
        } catch (RejectedExecutionException e) {
            ASKED.remove(key);
        }
        return null;
    }

    /** Forgets every table, as a server that has only just started has none. For tests. */
    public static void forget() {
        synchronized (LOCK) {
            generation++;
            READY.clear();
            ASKED.clear();
        }
    }

    /** Makes the table now, on the calling thread. For tests. */
    public static OreTable makeNow() {
        OrePiece piece = piece();
        if (piece == null) throw new IllegalStateException("clean hematite is not in the ore table");
        Numbers k = OrePieces.numbers();
        return READY.computeIfAbsent(new Key(piece, k.json), key -> OreTable.of(piece, k));
    }
}
