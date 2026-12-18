package wrought.smith;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import wrought.smith.rule.MetalKind;
import wrought.smith.rule.MetalTrait;

/**
 * What a smelt made a piece of (spec section 11): the metal's kind and traits, its elements in percent, the ore it came
 * from and the smelt's number in its maker's log. Part of the {@code wrought:workpiece} component, and copied unchanged
 * from bloom to billet to head to tool.
 *
 * @param composition elements in percent by lower-case symbol, largest first
 * @param source      the ore type's id when every ore piece of the smelt was one type, otherwise {@link #MIXED}
 * @param smelt       the smelt's number, or 0 for a piece that came from no smelt
 */
public record MetalRecord(MetalKind kind, List<MetalTrait> traits, Map<String, Double> composition, String source, int smelt) {
    public static final String MIXED = "mixed";

    /** Bloomery iron with no traits from clean hematite: the smithy kit's blooms, and any piece that carries no record. */
    public static final MetalRecord PLAIN = new MetalRecord(MetalKind.BLOOMERY_IRON, List.of(), plainIron(), "wrought:clean_hematite", 0);

    public MetalRecord {
        Objects.requireNonNull(kind);
        traits = List.copyOf(traits);
        composition = Collections.unmodifiableMap(new LinkedHashMap<>(composition));
    }

    private static Map<String, Double> plainIron() {
        Map<String, Double> c = new LinkedHashMap<>();
        c.put("fe", 99.83);
        c.put("p", 0.10);
        c.put("c", 0.05);
        c.put("s", 0.02);
        return c;
    }

    public boolean has(MetalTrait trait) {
        return traits.contains(trait);
    }

    /** Element moles in {@code units} anvil units of this metal weighing {@code unitG} grams each, by upper-case symbol: what a piece charged as scrap gives back. */
    public Map<String, Double> moles(int units, double unitG) {
        Map<String, Double> out = new LinkedHashMap<>();
        double sum = 0;
        for (double v : composition.values()) sum += v;
        if (sum <= 0) return out;
        for (var e : composition.entrySet()) {
            String el = e.getKey().toUpperCase(java.util.Locale.ROOT);
            double mass;
            try {
                mass = wrought.hearth.Thermo.am(el);
            } catch (RuntimeException unknown) {
                continue;
            }
            out.put(el, units * unitG * e.getValue() / sum / mass);
        }
        return out;
    }

    private static final Codec<MetalKind> KIND = Codec.STRING.xmap(s -> {
        MetalKind k = MetalKind.byKey(s);
        return k != null ? k : MetalKind.BLOOMERY_IRON;
    }, MetalKind::key);

    private static final Codec<List<MetalTrait>> TRAITS = Codec.STRING.listOf().xmap(l -> {
        List<MetalTrait> out = new ArrayList<>();
        for (String s : l) {
            MetalTrait t = MetalTrait.byKey(s);
            if (t != null && !out.contains(t)) out.add(t);
        }
        return out;
    }, l -> l.stream().map(MetalTrait::key).toList());

    public static final Codec<MetalRecord> CODEC = RecordCodecBuilder.create(i -> i.group(
            KIND.fieldOf("kind").forGetter(MetalRecord::kind),
            TRAITS.optionalFieldOf("traits", List.of()).forGetter(MetalRecord::traits),
            Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("composition", Map.of()).forGetter(MetalRecord::composition),
            Codec.STRING.optionalFieldOf("source", MIXED).forGetter(MetalRecord::source),
            Codec.INT.optionalFieldOf("smelt", 0).forGetter(MetalRecord::smelt)
    ).apply(i, MetalRecord::new));
}
