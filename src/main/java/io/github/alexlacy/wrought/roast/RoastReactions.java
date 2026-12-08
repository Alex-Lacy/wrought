package io.github.alexlacy.wrought.roast;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.wrought.Wrought;
import io.github.alexlacy.wrought.chem.RoastReaction;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.neoforged.neoforge.registries.NewDatapackRegistryEvent;

/**
 * The datapack registry {@code wrought:roast_reaction}: one file per reaction in {@code data/<ns>/wrought/roast_reaction/}.
 * A file naming an unknown species, or whose equation does not balance element by element, is rejected at load.
 */
public final class RoastReactions {
    private RoastReactions() {}

    public static final ResourceKey<Registry<RoastReaction>> REGISTRY = ResourceKey.createRegistryKey(Wrought.id("roast_reaction"));

    private static final Codec<RoastReaction.Kind> KIND = Codec.STRING.comapFlatMap(s -> {
        try {
            return DataResult.success(RoastReaction.Kind.valueOf(s.toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            return DataResult.error(() -> "Unknown roast reaction kind " + s + "; use thermal, carbonate, front or surface");
        }
    }, k -> k.name().toLowerCase(Locale.ROOT));

    private static final Codec<RoastReaction.Co2Equilibrium> CO2 = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.fieldOf("a").forGetter(RoastReaction.Co2Equilibrium::a),
            Codec.DOUBLE.fieldOf("b").forGetter(RoastReaction.Co2Equilibrium::b)
    ).apply(i, RoastReaction.Co2Equilibrium::new));

    private static final Codec<java.util.Map<String, Integer>> SIDE = Codec.unboundedMap(Codec.STRING, Codec.INT);

    /** The id is left blank here: it is the registry key, filled in by {@link #sorted}. */
    public static final Codec<RoastReaction> CODEC = RecordCodecBuilder.<RoastReaction>create(i -> i.group(
            KIND.fieldOf("kind").forGetter(RoastReaction::kind),
            SIDE.fieldOf("reactants").forGetter(RoastReaction::reactants),
            SIDE.fieldOf("products").forGetter(RoastReaction::products),
            Codec.DOUBLE.fieldOf("half_life_hours").forGetter(RoastReaction::halfLifeHours),
            Codec.DOUBLE.fieldOf("reference_temp_c").forGetter(RoastReaction::referenceTempC),
            Codec.DOUBLE.fieldOf("activation_energy_kj").forGetter(RoastReaction::activationEnergyKj),
            CO2.optionalFieldOf("co2_equilibrium").forGetter(r -> java.util.Optional.ofNullable(r.co2Equilibrium()))
    ).apply(i, (kind, a, b, half, ref, ea, co2) -> new RoastReaction("", kind, a, b, half, ref, ea, co2.orElse(null)))).validate(r -> {
        String problem = r.problem();
        return problem == null ? DataResult.success(r) : DataResult.error(() -> "Bad roast reaction: " + problem);
    });

    static void registries(NewDatapackRegistryEvent event) {
        event.worldRegistry(REGISTRY, CODEC, CODEC);
    }

    private static volatile HolderLookup.RegistryLookup<RoastReaction> cachedFrom;
    private static volatile List<RoastReaction> cached = List.of();

    /** Every loaded reaction with its id, sorted by id: the order the heat step runs them in. */
    public static List<RoastReaction> sorted(HolderLookup.Provider registries) {
        HolderLookup.RegistryLookup<RoastReaction> lookup = registries.lookupOrThrow(REGISTRY);
        if (lookup != cachedFrom) {
            cached = lookup.listElements()
                    .map(h -> {
                        RoastReaction r = h.value();
                        return new RoastReaction(h.key().identifier().toString(), r.kind(), r.reactants(), r.products(),
                                r.halfLifeHours(), r.referenceTempC(), r.activationEnergyKj(), r.co2Equilibrium());
                    })
                    .sorted(Comparator.comparing(RoastReaction::id))
                    .toList();
            cachedFrom = lookup;
        }
        return cached;
    }
}
