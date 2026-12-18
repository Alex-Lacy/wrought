package wrought.bloomery;

import com.google.gson.Gson;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import wrought.bloomery.rule.Outcome;
import wrought.bloomery.rule.OrePiece;
import wrought.ore.OrePieces;

/**
 * One smelt as the Smith's Notes write it down (spec section 12): what went in, the fire, where the iron went, the
 * metal, the slag and why. It holds facts, not sentences: the client turns it into the page's text. Stored and sent as
 * JSON text.
 *
 * @param id       the smelt's id, so a smelt worked out twice is written once
 * @param number   its number in its maker's log, which only ever counts up
 * @param ores     ore pieces grouped by type and roast state, most first
 * @param flame    starved, reducing or rich
 * @param kind     the metal's kind, or empty for no bloom
 * @param metal    the bloom's elements in percent, largest first
 * @param slag     the slag block's kind
 * @param slagPct  the slag's largest oxides in percent, largest first
 * @param why      one or two why lines
 */
public record LogEntry(String id, int number, List<Ore> ores, int scrap, int charcoal, double perOre, String flame, boolean fume,
                       int ironIn, int ironOut, int ironRan, int ironSlag, String kind, List<String> traits, Map<String, Double> metal,
                       String slag, boolean beads, boolean lumps, Map<String, Integer> slagPct, List<String> why) {
    /** @param roast raw, half or roasted */
    public record Ore(String ore, String roast, int count) {}

    private static final Gson GSON = new Gson();

    /** One entry as its JSON text. A text that cannot be read is an error of that entry, not an exception. */
    public static final Codec<LogEntry> CODEC = Codec.STRING.comapFlatMap(LogEntry::read, LogEntry::toJson);
    /** A player's entries. One that cannot be read is skipped and the rest are kept. */
    public static final Codec<List<LogEntry>> LIST_CODEC = Codec.STRING.listOf().xmap(texts -> {
        List<LogEntry> out = new ArrayList<>();
        for (String text : texts) read(text).result().ifPresent(out::add);
        return out;
    }, entries -> entries.stream().map(LogEntry::toJson).toList());

    static DataResult<LogEntry> read(String json) {
        try {
            LogEntry e = fromJson(json);
            // An entry is known by its smelt's id: without one it is not an entry.
            if (e.id() == null || e.id().isEmpty()) return DataResult.error(() -> "a smelt log entry with no smelt id");
            return DataResult.success(e);
        } catch (RuntimeException ex) {
            return DataResult.error(() -> "a smelt log entry that cannot be read: " + ex.getMessage());
        }
    }

    public String toJson() {
        return GSON.toJson(this);
    }

    public static LogEntry fromJson(String json) {
        LogEntry e = GSON.fromJson(json, LogEntry.class);
        return new LogEntry(e.id, e.number, e.ores == null ? List.of() : e.ores, e.scrap, e.charcoal, e.perOre, e.flame == null ? "reducing" : e.flame, e.fume,
                e.ironIn, e.ironOut, e.ironRan, e.ironSlag, e.kind == null ? "" : e.kind, e.traits == null ? List.of() : e.traits,
                e.metal == null ? Map.of() : e.metal, e.slag == null ? "sinter" : e.slag, e.beads, e.lumps, e.slagPct == null ? Map.of() : e.slagPct,
                e.why == null ? List.of() : e.why);
    }

    public LogEntry numbered(int n) {
        return new LogEntry(id, n, ores, scrap, charcoal, perOre, flame, fume, ironIn, ironOut, ironRan, ironSlag, kind, traits, metal, slag, beads, lumps, slagPct, why);
    }

    /** The charge's ore pieces grouped by type and roast state, most first, ties in the order they were charged. */
    public static List<Ore> group(List<OrePiece> pieces) {
        Map<String, int[]> counts = new LinkedHashMap<>();
        Map<String, Ore> first = new LinkedHashMap<>();
        for (OrePiece p : pieces) {
            String roast = switch (OrePieces.state(p)) {
                case RAW -> "raw";
                case HALF -> "half";
                case ROASTED -> "roasted";
            };
            String key = p.ore() + "|" + roast;
            counts.computeIfAbsent(key, k -> new int[1])[0]++;
            first.putIfAbsent(key, new Ore(p.ore(), roast, 0));
        }
        List<Ore> out = new ArrayList<>();
        first.forEach((key, o) -> out.add(new Ore(o.ore(), o.roast(), counts.get(key)[0])));
        out.sort((a, b) -> Integer.compare(b.count(), a.count()));
        return out;
    }

    /** The entry of a smelt that was worked out. */
    public static LogEntry of(String id, List<OrePiece> pieces, int scrap, int charcoal, double perOre, Outcome o) {
        Map<String, Double> metal = new LinkedHashMap<>();
        if (o.kind() != null) o.metalPct().entrySet().stream().sorted((a, b) -> Double.compare(b.getValue(), a.getValue())).forEach(e -> metal.put(e.getKey(), e.getValue()));
        return new LogEntry(id, 0, group(pieces), scrap, charcoal, perOre, o.flame().key(), o.whiteFume(),
                o.ironIn(), o.ironOut(), o.ironRan(), o.ironSlag(), o.kind() == null ? "" : o.kind().key(), o.traits().stream().map(t -> t.key()).toList(),
                metal, o.slag().key(), o.beads(), o.lumps(), new LinkedHashMap<>(o.slagPct()), o.why().stream().map(Outcome.Why::key).toList());
    }

    /** The why key of a smelt lost because the furnace was broken while it burned. It is not one of the rule's. */
    public static final String BROKEN = "broken";

    /**
     * The entry of a smelt with no result: everything is clinker. {@code why} is {@link #BROKEN} for a furnace broken
     * while it burned, or the rule's sintered key for a charge that could not be worked out.
     */
    public static LogEntry lost(String id, List<OrePiece> pieces, int scrap, int scrapIron, int charcoal, double perOre, boolean fume, String flame, String why) {
        int iron = scrapIron;
        for (OrePiece p : pieces) iron += p.ironUnits();
        return new LogEntry(id, 0, group(pieces), scrap, charcoal, perOre, flame, fume, iron, 0, 0, iron, "",
                List.of(), Map.of(), Outcome.SlagKind.SINTER.key(), false, false, Map.of(), List.of(why));
    }
}
