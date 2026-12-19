package wrought.smith;

import java.util.Locale;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import wrought.bloomery.rule.BurnNumbers;
import wrought.ore.OrePieces;
import wrought.smith.rule.MetalTrait;
import wrought.smith.rule.MetalWorth;

/** How a metal is named and described in words: on a piece's name, its tooltip and the furnace's lines. */
public final class MetalText {
    private MetalText() {}

    /** The elements a make-up names after carbon, when the metal holds 0.01% or more of them. */
    private static final String[] NAMED = {"p", "s", "mn"};

    /** The label of this metal's carbon range: "soft iron", "mild steel", "steel", "hard steel". A label only. */
    public static MutableComponent label(MetalRecord metal) {
        return label(metal.c());
    }

    public static MutableComponent label(int carbonHundredths) {
        return Component.translatable("metal.wrought.label." + MetalWorth.label(carbonHundredths / 100.0, OrePieces.burn()).key());
    }

    /** "stone", "iron", "diamond": the vanilla pick this metal mines like. */
    public static MutableComponent level(MetalWorth.Level level) {
        return Component.translatable("metal.wrought.level." + level.key());
    }

    /** "0.36": carbon in percent from whole hundredths. */
    public static String carbon(int carbonHundredths) {
        return String.format(Locale.ROOT, "%d.%02d", carbonHundredths / 100, carbonHundredths % 100);
    }

    /** "6.2": mining speed from tenths. */
    public static String speed(int tenths) {
        return String.format(Locale.ROOT, "%d.%d", tenths / 10, tenths % 10);
    }

    /** "Mines like iron. A fine pick: about 433 uses": what a metal of this carbon is worth, without a full stop. */
    public static MutableComponent worth(int carbonHundredths) {
        BurnNumbers k = OrePieces.burn();
        double c = carbonHundredths / 100.0;
        return Component.translatable("metal.wrought.worth", level(MetalWorth.miningLevel(c, k)), MetalWorth.usesFine(c, k));
    }

    /** ", cold-short, sulfurous" for a metal with traits, in the order they are named; empty for one with none. */
    public static MutableComponent traits(MetalRecord metal) {
        MutableComponent out = Component.empty();
        boolean first = true;
        for (MetalTrait t : metal.traits()) {
            if (!first) out.append(", ");
            out.append(Component.translatable("metal.wrought.trait." + t.key()));
            first = false;
        }
        return out;
    }

    /** "Bog iron" for a smelt of one ore, "Mixed ores" for any other. */
    public static MutableComponent source(String source) {
        return MetalRecord.MIXED.equals(source) || source == null || source.isEmpty()
                ? Component.translatable("tooltip.wrought.source.mixed") : Component.translatable(OrePieces.nameKey(source));
    }

    /** "Carbon 0.37, phosphorus 1.45": carbon always, then phosphorus, sulfur and manganese at 0.01% or more. No full stop. */
    public static MutableComponent makeup(Map<String, Double> percent) {
        MutableComponent out = Component.translatable("makeup.wrought.c", two(percent.getOrDefault("c", 0.0)));
        for (String el : NAMED) {
            double v = percent.getOrDefault(el, 0.0);
            if (Math.round(v * 100) >= 1) out.append(", ").append(Component.translatable("makeup.wrought." + el, two(v)));
        }
        return capital(out);
    }

    private static String two(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    /** The text with its first letter made a capital, as the start of a sentence. */
    public static MutableComponent capital(Component text) {
        String s = text.getString();
        return Component.literal(s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1));
    }
}
