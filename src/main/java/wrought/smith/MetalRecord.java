package wrought.smith;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import wrought.smith.rule.Makeup;
import wrought.smith.rule.MetalTrait;

/**
 * What a piece is made of: its makeup, the traits its smelt named, its elements in percent and the ore it came from.
 * Part of the {@code wrought:workpiece} component, and copied unchanged from bloom to billet to head to tool.
 * Everything a piece is worth is worked out from the makeup ({@link wrought.smith.rule.WorthRule}); no name is stored
 * and none changes a stat.
 *
 * @param makeup      carbon, phosphorus, sulfur, manganese and silicon in whole thousandths of a percent
 * @param traits      what a stage 1 smelt named the metal. Read from older pieces; nothing at the anvil reads them now
 * @param composition elements in percent by lower-case symbol, largest first
 * @param source      the ore type's id when every ore piece of the smelt was one type, {@link #BAR} for metal that came
 *                    by way of a bar or an offcut (a bar remembers no ores), otherwise {@link #MIXED}
 * @param smelt       the number of a stage 1 smelt, or 0. Blooms of the live burn carry none.
 */
public record MetalRecord(Makeup makeup, List<MetalTrait> traits, Map<String, Double> composition, String source, int smelt) {
    public static final String MIXED = "mixed";
    /** The source of metal laid on the anvil as a bar or an offcut, or welded from a pile of them. */
    public static final String BAR = "bar";

    /** Soft iron from clean hematite at 0.05% carbon: the smithy kit's blooms, and any piece that carries no record. */
    public static final MetalRecord PLAIN = iron(5, "wrought:clean_hematite");

    public MetalRecord {
        traits = List.copyOf(traits);
        composition = Collections.unmodifiableMap(new LinkedHashMap<>(composition));
    }

    /** A record from before the makeup: carbon in whole hundredths of a percent and nothing else. */
    public MetalRecord(int c, List<MetalTrait> traits, Map<String, Double> composition, String source, int smelt) {
        this(Makeup.carbon(Math.max(0, c) * 10), traits, composition, source, smelt);
    }

    /** Iron and carbon, with this much carbon in whole hundredths of a percent, from this ore. */
    public static MetalRecord iron(int c, String source) {
        return of(Makeup.carbon(Math.max(0, c) * 10), source);
    }

    /** Metal of this makeup from this source; the rest of it is iron. */
    public static MetalRecord of(Makeup m, String source) {
        Map<String, Double> percent = new LinkedHashMap<>();
        percent.put("fe", (100000 - m.c() - m.p() - m.s() - m.mn() - m.si()) / 1000.0);
        percent.put("c", m.cPct());
        if (m.p() > 0) percent.put("p", m.pPct());
        if (m.s() > 0) percent.put("s", m.sPct());
        if (m.mn() > 0) percent.put("mn", m.mnPct());
        if (m.si() > 0) percent.put("si", m.siPct());
        return new MetalRecord(m, List.of(), percent, source, 0);
    }

    /** Carbon in whole hundredths of a percent, rounded half up: what the furnace's lines count in. */
    public int c() {
        return (makeup.c() + 5) / 10;
    }

    /** Carbon in percent. */
    public double carbon() {
        return makeup.cPct();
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

    /** A makeup as it is written: five whole numbers, each left out when 0. */
    public static final Codec<Makeup> MAKEUP_CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("c", 0).forGetter(Makeup::c),
            Codec.INT.optionalFieldOf("p", 0).forGetter(Makeup::p),
            Codec.INT.optionalFieldOf("s", 0).forGetter(Makeup::s),
            Codec.INT.optionalFieldOf("mn", 0).forGetter(Makeup::mn),
            Codec.INT.optionalFieldOf("si", 0).forGetter(Makeup::si)
    ).apply(i, Makeup::new));

    /**
     * As it is written. Older records are read as well as they can be: {@code c} is carbon in hundredths of a percent
     * from the burn build (times 10, the other elements 0), and {@code kind} a name from before that. Neither is
     * written now.
     */
    private record Raw(Optional<Makeup> makeup, Optional<Integer> c, Optional<String> kind, List<MetalTrait> traits, Map<String, Double> composition,
                       String source, int smelt) {
        static final Codec<Raw> CODEC = RecordCodecBuilder.create(i -> i.group(
                MAKEUP_CODEC.optionalFieldOf("makeup").forGetter(Raw::makeup),
                Codec.INT.optionalFieldOf("c").forGetter(Raw::c),
                Codec.STRING.optionalFieldOf("kind").forGetter(Raw::kind),
                TRAITS.optionalFieldOf("traits", List.of()).forGetter(Raw::traits),
                Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("composition", Map.of()).forGetter(Raw::composition),
                Codec.STRING.optionalFieldOf("source", MIXED).forGetter(Raw::source),
                Codec.INT.optionalFieldOf("smelt", 0).forGetter(Raw::smelt)
        ).apply(i, Raw::new));

        MetalRecord record() {
            Makeup m = makeup.orElseGet(() -> Makeup.carbon(10 * c.orElseGet(() -> legacyCarbon(kind.orElse("")))));
            return new MetalRecord(m, traits, composition, source, smelt);
        }

        static Raw of(MetalRecord m) {
            return new Raw(Optional.of(m.makeup), Optional.empty(), Optional.empty(), m.traits, m.composition, m.source, m.smelt);
        }
    }

    public static final Codec<MetalRecord> CODEC = Raw.CODEC.xmap(Raw::record, Raw::of);
}
