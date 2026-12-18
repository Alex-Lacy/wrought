package wrought.bloomery;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import wrought.Wrought;
import wrought.ore.OrePieces;

/**
 * Every player's smelting log (spec sections 12 and 16), in the overworld's saved data, keyed by player id so an entry
 * can be written for a player who is offline. Each player keeps their newest smelts, newest first, and a counter that
 * only ever counts up. An entry is keyed by its smelt's id: a smelt worked out twice is written once and keeps its number.
 */
public class SmeltLog extends SavedData {
    private static final class Book {
        int counter;
        /** A smelt was written since this player last opened the book. */
        boolean unread;
        final List<LogEntry> entries = new ArrayList<>();

        static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.optionalFieldOf("counter", 0).forGetter(b -> b.counter),
                Codec.BOOL.optionalFieldOf("unread", false).forGetter(b -> b.unread),
                LogEntry.LIST_CODEC.optionalFieldOf("entries", List.of()).forGetter(b -> b.entries)
        ).apply(i, (counter, unread, entries) -> {
            Book b = new Book();
            b.counter = counter;
            b.unread = unread;
            b.entries.addAll(entries);
            return b;
        }));
    }

    private final Map<UUID, Book> books = new HashMap<>();

    private static final Codec<SmeltLog> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Book.CODEC).xmap(m -> {
        SmeltLog log = new SmeltLog();
        log.books.putAll(m);
        return log;
    }, log -> log.books);

    public static final SavedDataType<SmeltLog> TYPE = new SavedDataType<>(Wrought.id("smelt_log"), SmeltLog::new, CODEC);

    public static SmeltLog get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    /** The number this smelt has in the player's log, or the next one if it is not written yet. */
    public int numberFor(UUID player, String smeltId) {
        Book b = books.get(player);
        if (b == null) return 1;
        for (LogEntry e : b.entries) if (e.id().equals(smeltId)) return e.number();
        return b.counter + 1;
    }

    /** Writes the entry at the head of the player's log and returns its number. A smelt already written is left as it is. */
    public int write(UUID player, LogEntry entry) {
        Book b = books.computeIfAbsent(player, p -> new Book());
        for (LogEntry e : b.entries) if (e.id().equals(entry.id())) return e.number();
        int number = ++b.counter;
        b.entries.add(0, entry.numbered(number));
        b.unread = true;
        int kept = Math.max(1, Math.min(MOST_KEPT, OrePieces.numbers().logKept));
        while (b.entries.size() > kept) b.entries.remove(b.entries.size() - 1);
        setDirty();
        return number;
    }

    /** The most smelts a player's log keeps, whatever the numbers file asks for: the book is sent whole when it is opened. */
    public static final int MOST_KEPT = 256;

    /** Whether a smelt was written since this player last opened the book. Asking marks the book as opened. */
    public boolean takeUnread(UUID player) {
        Book b = books.get(player);
        if (b == null || !b.unread) return false;
        b.unread = false;
        setDirty();
        return true;
    }

    /** The player's smelts, newest first. */
    public List<LogEntry> entries(UUID player) {
        Book b = books.get(player);
        return b == null ? List.of() : List.copyOf(b.entries);
    }
}
