package wrought.smith;

import java.util.Locale;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import wrought.bloomery.rule.BurnNumbers;
import wrought.ore.OrePieces;
import wrought.smith.rule.AnvilRule;
import wrought.smith.rule.HeatState;
import wrought.smith.rule.Makeup;
import wrought.smith.rule.MetalTrait;
import wrought.smith.rule.WorthRule;
import wrought.smith.rule.MetalWorth;

/** How a metal is named and described in words: on a piece's name, its tooltip and the furnace's lines. */
public final class MetalText {
    private MetalText() {}

    /** The elements a make-up names after carbon, when the metal holds 0.01% or more of them. */
    private static final String[] NAMED = {"p", "s", "mn"};

    /** The label of this metal's carbon range: "soft iron", "mild steel", "steel", "hard steel". A label only. */
    public static MutableComponent label(MetalRecord metal) {
        return label(metal.makeup());
    }

    /**
     * The metal's name from its whole makeup: the carbon name, with "phosphoric" in front from 0.30% phosphorus and
     * "sulfurous" whenever it has free sulfur. "Soft iron" then reads "iron": phosphoric iron, sulfurous steel.
     */
    public static MutableComponent label(Makeup m) {
        boolean sulfurous = WorthRule.sulfurous(m), phosphoric = WorthRule.phosphoric(m);
        MetalWorth.Label base = WorthRule.carbonLabel(m);
        MutableComponent out = Component.translatable("metal.wrought.label." + ((sulfurous || phosphoric) && base == MetalWorth.Label.SOFT_IRON ? "iron" : base.key()));
        if (phosphoric) out = Component.translatable("metal.wrought.label.phosphoric", out);
        if (sulfurous) out = Component.translatable("metal.wrought.label.sulfurous", out);
        return out;
    }

    /** "0.41": a share in percent from whole thousandths, to two places, rounded half up. */
    public static String percent(int thousandths) {
        return carbon((thousandths + 5) / 10);
    }

    /** "Mines like iron. A fine pick: about 433 uses": what this metal is worth, without a full stop. */
    public static MutableComponent worth(Makeup m) {
        return Component.translatable("metal.wrought.worth", level(WorthRule.level(m)), WorthRule.uses(m));
    }

    /** "A fine pick from this: about 464 uses. Mines like iron.": what a bar, an offcut or a pile is worth. */
    public static MutableComponent stockWorth(Makeup m) {
        return Component.translatable("stock.wrought.worth", WorthRule.uses(m), level(WorthRule.level(m)));
    }

    private static String heats(java.util.List<HeatState> states) {
        return states.contains(HeatState.YELLOW) ? "yellow" : states.contains(HeatState.ORANGE) ? "orange" : states.contains(HeatState.RED) ? "red" : null;
    }

    /**
     * The keys of a metal's behaviour lines, each with the heat that applies: "Crumbles if struck at red heat." (or
     * below yellow, below white) and "Too stiff to move at red heat." (or below yellow). Empty for most metal.
     */
    public static java.util.List<String> behaviourKeys(Makeup m) {
        java.util.List<String> out = new java.util.ArrayList<>(2);
        String crumbles = heats(WorthRule.crumbleStates(m)), stiff = heats(WorthRule.stiffStates(m));
        if (crumbles != null) out.add("behaviour.wrought.crumbles." + crumbles);
        if (stiff != null) out.add("behaviour.wrought.stiff." + stiff);
        return out;
    }

    /**
     * A pile's one line for the action bar and the readout (spec 18.2): label, worth and, for two pieces or more, how
     * hard it is to weld. "Steel pile, about 503 uses. Can be welded." Makeup and behaviour are on the tooltip.
     */
    public static MutableComponent pileLine(java.util.List<AnvilRule.Stock> pile) {
        Makeup m = AnvilRule.pileMakeup(pile);
        if (pile.size() < 2) return Component.translatable("stock.wrought.bar_line.one", capital(label(m)), WorthRule.uses(m));
        Component weld = Component.translatable("smith.wrought.weld." + AnvilRule.weldLine(pile).id());
        MutableComponent out = Component.translatable("stock.wrought.bar_line.pile", capital(label(m)), WorthRule.uses(m), weld);
        // One thing on the action bar, 80 characters at most (spec 18.2): a long label drops the uses.
        return out.getString().length() <= Handling.LINE_MAX ? out : Component.translatable("stock.wrought.bar_line.pile.short", capital(label(m)), weld);
    }

    /** "3 heats. Each heat costs the tool about 2%.": the skin's slope on a piece still being worked (spec 7.1). */
    public static MutableComponent heatCost(int heats) {
        Component n = heats == 1 ? Component.translatable("tooltip.wrought.heats.one") : Component.translatable("tooltip.wrought.heats.many", heats);
        // From 8 heats on the slope is spent: "9 heats. More heats cost nothing more."
        return Component.translatable(heats >= AnvilRule.SKIN_SLOPE_HEATS ? "tooltip.wrought.heat_cost.spent" : "tooltip.wrought.heat_cost", n);
    }

    /** "Carbon 0.41%, phosphorus 0.06%": the makeup in numbers; carbon always, the rest from 0.01%. No full stop. */
    public static MutableComponent makeup(Makeup m) {
        MutableComponent out = Component.translatable("makeup.wrought.c", percent(m.c()));
        int[] v = {m.p(), m.s(), m.mn(), m.si()};
        String[] el = {"p", "s", "mn", "si"};
        for (int i = 0; i < v.length; i++) if (v[i] >= 5) out.append(", ").append(Component.translatable("makeup.wrought." + el[i], percent(v[i])));
        return capital(out);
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
