package wrought.smith;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import wrought.smith.rule.MetalTrait;

/**
 * What a piece is made of: its carbon, its traits, its elements in percent and the ore it came from. Part of the
 * {@code wrought:workpiece} component, and copied unchanged from bloom to billet to head to tool. Everything a piece is
 * worth is worked out from this ({@link wrought.smith.rule.MetalWorth}); no name is stored and none changes a stat.
 *
 * @param c           carbon in whole hundredths of a percent, fixed when the bloom was pulled
 * @param composition elements in percent by lower-case symbol, largest first
 * @param source      the ore type's id when every ore piece of the smelt was one type, otherwise {@link #MIXED}
 * @param smelt       the number of a stage 1 smelt, or 0. Blooms of the live burn carry none.
 */
public record MetalRecord(int c, List<MetalTrait> traits, Map<String, Double> composition, String source, int smelt) {
    public static final String MIXED = "mixed";

    /** Soft iron from clean hematite at 0.05% carbon: the smithy kit's blooms, and any piece that carries no record. */
    public static final MetalRecord PLAIN = iron(5, "wrought:clean_hematite");

    public MetalRecord {
        c = Math.max(0, c);
        traits = List.copyOf(traits);
        composition = Collections.unmodifiableMap(new LinkedHashMap<>(composition));
    }

    /** Iron and carbon, with this much carbon in whole hundredths of a percent, from this ore. */
    public static MetalRecord iron(int c, String source) {
        Map<String, Double> makeup = new LinkedHashMap<>();
        makeup.put("fe", (10000 - c) / 100.0);
        makeup.put("c", c / 100.0);
        return new MetalRecord(c, List.of(), makeup, source, 0);
    }

    /** Carbon in percent. */
    public double carbon() {
        return c / 100.0;
    }

    public boolean has(MetalTrait trait) {
        return traits.contains(trait);
    }

    /** Element moles in {@code units} anvil units of this metal weighing {@code unitG} grams each, by upper-case symbol. */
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

    /** The carbon a record from before the live burn reads as: it stored a kind and no carbon number. */
    static int legacyCarbon(String kind) {
        return switch (kind) {
            case "steely_iron" -> 50;
            case "hard_steel" -> 120;
            default -> 5;
        };
    }

    private static final Codec<List<MetalTrait>> TRAITS = Codec.STRING.listOf().xmap(l -> {
        List<MetalTrait> out = new ArrayList<>();
        for (String s : l) {
            MetalTrait t = MetalTrait.byKey(s);
            if (t != null && !out.contains(t)) out.add(t);
        }
        return out;
    }, l -> l.stream().map(MetalTrait::key).toList());

    /** As it is written. {@code kind} is read from older records and never written. */
    private record Raw(Optional<Integer> c, Optional<String> kind, List<MetalTrait> traits, Map<String, Double> composition, String source, int smelt) {
        static final Codec<Raw> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.optionalFieldOf("c").forGetter(Raw::c),
                Codec.STRING.optionalFieldOf("kind").forGetter(Raw::kind),
                TRAITS.optionalFieldOf("traits", List.of()).forGetter(Raw::traits),
                Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("composition", Map.of()).forGetter(Raw::composition),
                Codec.STRING.optionalFieldOf("source", MIXED).forGetter(Raw::source),
                Codec.INT.optionalFieldOf("smelt", 0).forGetter(Raw::smelt)
        ).apply(i, Raw::new));

        MetalRecord record() {
            return new MetalRecord(c.orElseGet(() -> legacyCarbon(kind.orElse(""))), traits, composition, source, smelt);
        }

        static Raw of(MetalRecord m) {
            return new Raw(Optional.of(m.c), Optional.empty(), m.traits, m.composition, m.source, m.smelt);
        }
    }

    public static final Codec<MetalRecord> CODEC = Raw.CODEC.xmap(Raw::record, Raw::of);
}
