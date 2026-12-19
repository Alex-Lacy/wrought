package wrought.bloomery;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import wrought.ore.OrePieces;
import wrought.smith.MetalText;

/**
 * A smelt as the Smith's Notes write it (spec section 12): its number, the charge, the fire, where the iron went, the
 * metal, the slag and one or two lines of why. Each line is one paragraph of the entry.
 */
public final class LogText {
    private LogText() {}

    public static List<Component> lines(LogEntry e) {
        List<Component> out = new ArrayList<>();
        out.add(Component.translatable("log.wrought.heading", e.number()).withStyle(ChatFormatting.BOLD));
        out.add(charge(e));
        out.add(fire(e));
        out.add(e.ironRan() > 0 ? Component.translatable("log.wrought.iron.ran", e.ironIn(), e.ironOut(), e.ironRan(), e.ironSlag())
                : Component.translatable("log.wrought.iron", e.ironIn(), e.ironOut(), e.ironSlag()));
        out.add(e.kind().isEmpty() ? Component.translatable("log.wrought.no_bloom")
                : Component.translatable("log.wrought.metal", Component.translatable("metal.wrought.kind." + e.kind()), MetalText.makeup(e.metal())));
        out.add(slag(e));
        for (String why : e.why()) out.add(Component.translatable("log.wrought.why." + why));
        return out;
    }

    /** "2 bog iron, 1 noric siderite (roasted), 6 charcoal": ore by type and roast state, most first, then scrap, then charcoal. */
    static Component charge(LogEntry e) {
        MutableComponent out = Component.empty();
        boolean first = true;
        for (LogEntry.Ore o : e.ores()) {
            String name = Component.translatable(OrePieces.nameKey(o.ore())).getString().toLowerCase(Locale.ROOT);
            String key = switch (o.roast()) {
                case "roasted" -> "log.wrought.ore.roasted";
                case "half" -> "log.wrought.ore.half";
                default -> "log.wrought.ore";
            };
            if (!first) out.append(", ");
            out.append(Component.translatable(key, o.count(), name));
            first = false;
        }
        if (e.scrap() > 0) {
            if (!first) out.append(", ");
            out.append(Component.translatable("log.wrought.scrap", e.scrap()));
            first = false;
        }
        if (!first) out.append(", ");
        return out.append(Component.translatable("log.wrought.charcoal", e.charcoal()));
    }

    static Component fire(LogEntry e) {
        Component flame = Component.translatable("log.wrought.flame." + e.flame());
        int ore = e.ores().stream().mapToInt(LogEntry.Ore::count).sum();
        if (ore == 0) return Component.translatable("log.wrought.fire.no_ore", flame);
        // Scrap counts in the ratio by its weight, so the line says the ratio is over ore and scrap.
        String key = e.scrap() > 0 ? "log.wrought.fire.scrap" : "log.wrought.fire";
        return Component.translatable(e.fume() ? key + ".fume" : key, String.format(Locale.ROOT, "%.1f", e.perOre()), flame);
    }

    /** "Slag: stony, beads. Iron oxide 64, silica 28, alumina 5, manganese oxide 2." */
    static Component slag(LogEntry e) {
        MutableComponent kind = Component.translatable("log.wrought.slag.kind." + e.slag());
        if (e.beads()) kind.append(", ").append(Component.translatable("log.wrought.slag.beads"));
        if (e.lumps()) kind.append(", ").append(Component.translatable("log.wrought.slag.lumps"));
        List<Map.Entry<String, Integer>> oxides = e.slagPct().entrySet().stream().filter(x -> x.getValue() > 0)
                .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue())).limit(4).toList();
        if (oxides.isEmpty()) return Component.translatable("log.wrought.slag.bare", kind);
        MutableComponent list = Component.empty();
        for (int i = 0; i < oxides.size(); i++) {
            if (i > 0) list.append(", ");
            list.append(Component.translatable("log.wrought.oxide." + oxides.get(i).getKey(), oxides.get(i).getValue()));
        }
        return Component.translatable("log.wrought.slag", kind, MetalText.capital(list));
    }
}
