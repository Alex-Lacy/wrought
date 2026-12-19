package wrought.ore;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import wrought.Wrought;
import wrought.bloomery.rule.BurnNumbers;
import wrought.bloomery.rule.Numbers;
import wrought.bloomery.rule.OrePiece;
import wrought.chem.RoastConfig;
import wrought.roast.RoastReactions;
import wrought.roast.RoastingSettings;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.event.AddServerReloadListenersEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

/**
 * Ore pieces (spec sections 3 and 16). One raw iron is one piece for the furnace, and it is two facts: its ore type and
 * its roast count. What that piece holds (minerals, porosity, traits, sulfur, iron) is worked out once per ore type and
 * roast count when data loads, kept here with the numbers of {@code first_iron.json}, and sent to every client at login
 * and on reload. Nothing is worked out per item or per frame.
 */
public final class OrePieces {
    private OrePieces() {}

    public static final Identifier FILE = Wrought.id("wrought/first_iron.json");
    public static final Identifier BURN_FILE = Wrought.id("wrought/burn.json");

    /** Raw, part-way through a roast that sulfur needs, or roasted. */
    public enum RoastState {
        RAW, HALF, ROASTED
    }

    /** The numbers and every iron ore type's pieces, by ore id, at roast counts 0 to the most the game hands out. */
    public record Table(Numbers k, BurnNumbers burn, Map<String, List<OrePiece>> byOre) {
        static final Table EMPTY = new Table(Numbers.SHIPPED, BurnNumbers.SHIPPED, Map.of());
    }

    private static volatile Table table = Table.EMPTY;

    public static Table table() {
        return table;
    }

    public static Numbers numbers() {
        return table.k;
    }

    /** The numbers of the live burn and of what a metal is worth ({@code burn.json}). */
    public static BurnNumbers burn() {
        return table.burn;
    }

    public static void set(Table t) {
        table = t;
    }

    /** One raw iron is one piece of ore. */
    public static boolean isPiece(ItemStack stack) {
        return stack.is(Items.RAW_IRON);
    }

    /** The piece's ore type id; raw iron that carries none is the datapack's default ore. */
    public static String oreId(ItemStack stack) {
        ResourceKey<OreType> key = stack.get(OreComponents.ORE_TYPE.get());
        return key != null ? key.identifier().toString() : table.k.defaultOre;
    }

    public static int roasts(ItemStack stack) {
        return Math.max(0, stack.getOrDefault(OreComponents.ROASTS.get(), 0));
    }

    /** The piece this stack is, or null if it is no ore piece or its ore type is unknown. */
    public static @Nullable OrePiece of(ItemStack stack) {
        return isPiece(stack) ? of(oreId(stack), roasts(stack)) : null;
    }

    public static @Nullable OrePiece of(String ore, int roasts) {
        Table t = table;
        List<OrePiece> row = t.byOre.get(ore);
        if (row == null) row = t.byOre.get(t.k.defaultOre);
        if (row == null || row.isEmpty()) return null;
        return row.get(Math.max(0, Math.min(row.size() - 1, roasts)));
    }

    public static RoastState state(OrePiece p) {
        if (p.roasts() == 0) return RoastState.RAW;
        return p.sulfurous(table.k) ? RoastState.HALF : RoastState.ROASTED;
    }

    /** More fire changes nothing: it has had a step and its sulfur is gone, or it has had every step there is. */
    public static boolean roastedThrough(OrePiece p) {
        return p.roastsToFinish() == 0 || p.roasts() >= table.k.roastMax;
    }

    /** A stack of pieces of one ore type and roast count. */
    public static ItemStack stack(ResourceKey<OreType> ore, int roasts, int count) {
        ItemStack s = new ItemStack(Items.RAW_IRON, count);
        s.set(OreComponents.ORE_TYPE.get(), ore);
        setRoasts(s, roasts);
        return s;
    }

    public static void setRoasts(ItemStack stack, int roasts) {
        if (roasts <= 0) stack.remove(OreComponents.ROASTS.get());
        else stack.set(OreComponents.ROASTS.get(), roasts);
    }

    /** The translation key of an ore id such as {@code wrought:bog_iron}. */
    public static String nameKey(String ore) {
        int colon = ore.indexOf(':');
        return "ore_type." + (colon < 0 ? "wrought." + ore : ore.substring(0, colon) + "." + ore.substring(colon + 1));
    }

    // ---- building it when data loads ----

    /** Every iron ore type's pieces. An ore the roasting model cannot run is left out, with the reason in the log. */
    public static Table build(Numbers k, BurnNumbers burn, RoastConfig roast, HolderLookup.Provider registries) {
        Map<String, List<OrePiece>> out = new TreeMap<>();
        var reactions = RoastReactions.sorted(registries);
        registries.lookupOrThrow(OreType.REGISTRY).listElements().forEach(h -> {
            if (h.value().metal() != Metal.IRON) return;
            String id = h.key().identifier().toString();
            try {
                out.put(id, OrePiece.table(id, h.value().minerals(), reactions, roast, k));
            } catch (RuntimeException e) {
                Wrought.LOGGER.error("[wrought] Could not work out the pieces of ore type {}", id, e);
            }
        });
        return new Table(k, burn, Collections.unmodifiableMap(out));
    }

    private record Loaded(Numbers k, BurnNumbers burn, RoastConfig roast) {}

    static void onReload(AddServerReloadListenersEvent event) {
        HolderLookup.Provider registries = event.getServerResources().getRegistryLookup();
        event.addListener(Wrought.id("first_iron"), new SimplePreparableReloadListener<Loaded>() {
            @Override
            protected Loaded prepare(ResourceManager resources, ProfilerFiller profiler) {
                Numbers k = Numbers.SHIPPED;
                var res = resources.getResource(FILE);
                if (res.isEmpty()) {
                    Wrought.LOGGER.warn("[wrought] {} is missing; using the numbers the mod ships", FILE);
                } else {
                    try (var in = res.get().open()) {
                        k = Numbers.parse(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                    } catch (Exception e) {
                        Wrought.LOGGER.error("[wrought] Could not read {}; using the numbers the mod ships", FILE, e);
                    }
                }
                BurnNumbers burn = BurnNumbers.SHIPPED;
                var burnRes = resources.getResource(BURN_FILE);
                if (burnRes.isEmpty()) {
                    Wrought.LOGGER.warn("[wrought] {} is missing; using the numbers the mod ships", BURN_FILE);
                } else {
                    try (var in = burnRes.get().open()) {
                        burn = BurnNumbers.parse(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                    } catch (Exception e) {
                        Wrought.LOGGER.error("[wrought] Could not read {}; using the numbers the mod ships", BURN_FILE, e);
                    }
                }
                return new Loaded(k, burn, RoastingSettings.read(resources));
            }

            @Override
            protected void apply(Loaded loaded, ResourceManager resources, ProfilerFiller profiler) {
                try {
                    table = build(loaded.k, loaded.burn, loaded.roast, registries);
                    Wrought.LOGGER.info("[wrought] First iron: {} iron ore types worked out", table.byOre.size());
                } catch (RuntimeException e) {
                    Wrought.LOGGER.error("[wrought] Could not work out the ore pieces", e);
                    table = new Table(loaded.k, loaded.burn, Map.of());
                }
            }
        });
    }

    // ---- sending it to clients ----

    /** The numbers file's text and the piece table, as one JSON text. */
    public record SyncPayload(String json) implements CustomPacketPayload {
        public static final Type<SyncPayload> TYPE = new Type<>(Wrought.id("first_iron"));
        public static final StreamCodec<ByteBuf, SyncPayload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(1 << 21), SyncPayload::json, SyncPayload::new);

        @Override
        public Type<SyncPayload> type() {
            return TYPE;
        }
    }

    public static String encode(Table t) {
        JsonObject root = new JsonObject();
        root.addProperty("numbers", t.k.json);
        root.addProperty("burn", t.burn.json);
        JsonObject ores = new JsonObject();
        t.byOre.forEach((id, row) -> {
            JsonArray a = new JsonArray();
            for (OrePiece p : row) {
                JsonObject o = new JsonObject();
                JsonObject mol = new JsonObject();
                p.mol().forEach(mol::addProperty);
                o.add("mol", mol);
                o.addProperty("phi", p.phi());
                o.addProperty("sulfur", p.sulfurPct());
                JsonArray traits = new JsonArray();
                p.traits().forEach(tr -> traits.add(tr.key()));
                o.add("traits", traits);
                o.addProperty("finish", p.roastsToFinish());
                o.addProperty("iron", p.ironUnits());
                a.add(o);
            }
            ores.add(id, a);
        });
        root.add("ores", ores);
        return root.toString();
    }

    public static Table decode(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        Numbers k = Numbers.parse(root.get("numbers").getAsString());
        BurnNumbers burn = root.has("burn") ? BurnNumbers.parse(root.get("burn").getAsString()) : BurnNumbers.SHIPPED;
        Map<String, List<OrePiece>> out = new TreeMap<>();
        for (var e : root.getAsJsonObject("ores").entrySet()) {
            List<OrePiece> row = new ArrayList<>();
            for (var el : e.getValue().getAsJsonArray()) {
                JsonObject o = el.getAsJsonObject();
                Map<String, Double> mol = new LinkedHashMap<>();
                o.getAsJsonObject("mol").entrySet().forEach(m -> mol.put(m.getKey(), m.getValue().getAsDouble()));
                List<OrePiece.OreTrait> traits = new ArrayList<>();
                o.getAsJsonArray("traits").forEach(t -> traits.add(OrePiece.OreTrait.valueOf(t.getAsString().toUpperCase(Locale.ROOT))));
                row.add(new OrePiece(e.getKey(), row.size(), Collections.unmodifiableMap(mol), o.get("phi").getAsDouble(),
                        Collections.unmodifiableMap(OrePiece.elements(mol)), o.get("sulfur").getAsDouble(), List.copyOf(traits),
                        o.get("finish").getAsInt(), o.get("iron").getAsInt()));
            }
            out.put(e.getKey(), Collections.unmodifiableList(row));
        }
        return new Table(k, burn, Collections.unmodifiableMap(out));
    }

    static void registerPayloads(RegisterPayloadHandlersEvent event) {
        // The client's handler is registered by the client.
        event.registrar("2").playToClient(SyncPayload.TYPE, SyncPayload.STREAM_CODEC);
    }

    /** At login the one player gets it; after a reload, every player. */
    static void onSync(OnDatapackSyncEvent event) {
        SyncPayload payload = new SyncPayload(encode(table));
        event.getRelevantPlayers().forEach(p -> PacketDistributor.sendToPlayer(p, payload));
    }
}
