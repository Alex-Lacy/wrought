package wrought.smith;

import java.util.Locale;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import wrought.ore.OrePieces;
import wrought.smith.rule.MetalKind;
import wrought.smith.rule.MetalTrait;

/** How a metal is named in words: on a piece's tooltip and in the smelting log. */
public final class MetalText {
    private MetalText() {}

    /** The elements a make-up names after carbon, when the metal holds 0.01% or more of them. */
    private static final String[] NAMED = {"p", "s", "mn"};

    /** "steely iron, cold-short". */
    public static MutableComponent kindAndTraits(String kind, Iterable<String> traits) {
        MutableComponent out = Component.translatable("metal.wrought.kind." + kind);
        for (String t : traits) out.append(", ").append(Component.translatable("metal.wrought.trait." + t));
        return out;
    }

    public static MutableComponent kindAndTraits(MetalRecord metal) {
        return kindAndTraits(metal.kind().key(), metal.traits().stream().map(MetalTrait::key).toList());
    }

    /** "Bog iron" for a smelt of one ore, "Mixed ores" for any other. */
    public static MutableComponent source(String source) {
        return MetalRecord.MIXED.equals(source) || source == null || source.isEmpty()
                ? Component.translatable("tooltip.wrought.source.mixed") : Component.translatable(OrePieces.nameKey(source));
    }

    /** The first line of a piece's tooltip: "Bog iron: steely iron, cold-short". */
    public static MutableComponent line(MetalRecord metal) {
        return Component.translatable("tooltip.wrought.metal_line", source(metal.source()), kindAndTraits(metal));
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

    /** The words for a bloom's size: full at 90 units or more, small from 40, a scrap below. */
    public static MutableComponent bloomSize(int metal) {
        return Component.translatable(metal >= 90 ? "tooltip.wrought.bloom.full" : metal >= 40 ? "tooltip.wrought.bloom.small" : "tooltip.wrought.bloom.scrap");
    }

    public static boolean plainIron(MetalRecord metal) {
        return metal.kind() == MetalKind.BLOOMERY_IRON && metal.traits().isEmpty();
    }
}
