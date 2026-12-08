package io.github.alexlacy.wrought.smelt;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.wrought.Wrought;
import io.github.alexlacy.wrought.chem.BloomeryConfig;
import java.io.Reader;
import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.neoforge.event.AddServerReloadListenersEvent;

/** The bloomery numbers, read from {@code data/wrought/wrought/bloomery.json} on every data load, for Balance to tune. */
public final class BloomerySettings {
    private BloomerySettings() {}

    public static final Identifier FILE = Wrought.id("wrought/bloomery.json");

    private static final Codec<BloomeryConfig.Speed> SPEED = RecordCodecBuilder.create(i -> i.group(
            Codec.doubleRange(0, 1000).fieldOf("burn_kg_per_hour").forGetter(BloomeryConfig.Speed::burnKgPerHour),
            Codec.doubleRange(0, 3000).fieldOf("target_c").forGetter(BloomeryConfig.Speed::targetC)
    ).apply(i, BloomeryConfig.Speed::new));

    private static final Codec<Map<String, Double>> AMOUNTS = Codec.unboundedMap(Codec.STRING, Codec.doubleRange(0, 10_000));

    private static final Codec<BloomeryConfig.Reduction> REDUCTION = RecordCodecBuilder.create(i -> i.group(
            Codec.doubleRange(0, 1000).fieldOf("zone_below_hearth_c").forGetter(BloomeryConfig.Reduction::zoneOffsetC),
            Codec.doubleRange(0, 3000).fieldOf("min_c").forGetter(BloomeryConfig.Reduction::reduceMinC),
            Codec.doubleRange(0.001, 1000).fieldOf("full_reduction_hours").forGetter(BloomeryConfig.Reduction::tauFullHours),
            Codec.doubleRange(0, 3000).fieldOf("reference_c").forGetter(BloomeryConfig.Reduction::tauRefC),
            Codec.doubleRange(0, 1000).fieldOf("activation_kj_per_mol").forGetter(BloomeryConfig.Reduction::tauEaKj),
            Codec.doubleRange(0.001, 2).fieldOf("reference_porosity").forGetter(BloomeryConfig.Reduction::porosityRef),
            Codec.doubleRange(0, 2).fieldOf("porosity_base").forGetter(BloomeryConfig.Reduction::porosityBase),
            AMOUNTS.fieldOf("mineral_factor").forGetter(BloomeryConfig.Reduction::mineralFactor)
    ).apply(i, BloomeryConfig.Reduction::new));

    private static final Codec<BloomeryConfig.Porosity> POROSITY = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(Codec.STRING, Codec.doubleRange(0, 0.99)).fieldOf("initial").forGetter(BloomeryConfig.Porosity::initial),
            Codec.doubleRange(0, 0.99).fieldOf("other_initial").forGetter(BloomeryConfig.Porosity::otherInitial),
            Codec.doubleRange(0, 0.99).fieldOf("max").forGetter(BloomeryConfig.Porosity::max)
    ).apply(i, BloomeryConfig.Porosity::new));

    private static final Codec<BloomeryConfig.Smelt> SMELT = RecordCodecBuilder.create(i -> i.group(
            Codec.doubleRange(0, 10).fieldOf("slag_base_ratio").forGetter(BloomeryConfig.Smelt::slagBaseRatio),
            Codec.doubleRange(0, 1).fieldOf("feo_floor").forGetter(BloomeryConfig.Smelt::feoFloor),
            Codec.doubleRange(0, 1).fieldOf("prill_loss").forGetter(BloomeryConfig.Smelt::prillLoss),
            Codec.doubleRange(0, 100).fieldOf("phosphorus_partition").forGetter(BloomeryConfig.Smelt::phosphorusPartition),
            Codec.doubleRange(1, 1000).fieldOf("phosphorus_temp_scale").forGetter(BloomeryConfig.Smelt::phosphorusTempScale),
            Codec.doubleRange(-10, 10).fieldOf("carbon_base_pct").forGetter(BloomeryConfig.Smelt::carbonBase),
            Codec.doubleRange(0, 10).fieldOf("gas_min_ratio").forGetter(BloomeryConfig.Smelt::gasMinRatio),
            Codec.doubleRange(0.01, 10).fieldOf("gas_full_ratio").forGetter(BloomeryConfig.Smelt::gasFullRatio),
            Codec.doubleRange(0.01, 100).fieldOf("charcoal_mj_per_kg").forGetter(BloomeryConfig.Smelt::charcoalMj),
            AMOUNTS.fieldOf("shaft_heat_kj_per_mol").forGetter(BloomeryConfig.Smelt::shaftHeatKjPerMol),
            Codec.doubleRange(0, 1000).fieldOf("layer_drop_c").forGetter(BloomeryConfig.Smelt::layerDropC),
            Codec.doubleRange(0, 1).fieldOf("shaft_co2").forGetter(BloomeryConfig.Smelt::shaftCo2),
            REDUCTION.fieldOf("reduction").forGetter(BloomeryConfig.Smelt::reduction),
            POROSITY.fieldOf("porosity").forGetter(BloomeryConfig.Smelt::porosity)
    ).apply(i, BloomeryConfig.Smelt::new));

    private static <T> RecordCodecBuilder<BloomeryConfig, T> f(Codec<T> c, String name, java.util.function.Function<BloomeryConfig, T> get) {
        return c.fieldOf(name).forGetter(get);
    }

    private static final Codec<double[]> HEAT = RecordCodecBuilder.create(i -> i.group(
            Codec.doubleRange(0.01, 100).fieldOf("heat_minutes").forGetter(a -> a[0]),
            Codec.doubleRange(0.01, 100).fieldOf("cool_minutes").forGetter(a -> a[1]),
            Codec.doubleRange(0, 3000).fieldOf("no_air_temp_c").forGetter(a -> a[2]),
            Codec.doubleRange(0, 1000).fieldOf("no_air_burn_kg_per_hour").forGetter(a -> a[3]),
            Codec.doubleRange(-50, 100).fieldOf("ambient_c").forGetter(a -> a[4]),
            Codec.doubleRange(0, 3000).fieldOf("height_cap_c").forGetter(a -> a[5]),
            Codec.doubleRange(0, 2000).fieldOf("ratio_heat_c").forGetter(a -> a[6]),
            Codec.doubleRange(0, 3000).fieldOf("too_cold_c").forGetter(a -> a[7]),
            Codec.doubleRange(0, 3000).fieldOf("matte_freeze_c").forGetter(a -> a[8]),
            Codec.doubleRange(0, 3000).fieldOf("slag_freeze_c").forGetter(a -> a[9]),
            Codec.doubleRange(0, 1000).fieldOf("shaft_heat_cost_c_per_kg").forGetter(a -> a[10])
    ).apply(i, (a, b, c, d, e, g, h, j, k, l, m) -> new double[] {a, b, c, d, e, g, h, j, k, l, m}));

    public static final Codec<BloomeryConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
            f(Codec.intRange(1, 12), "layers", BloomeryConfig::layers),
            f(Codec.intRange(1, 64), "max_charcoal_per_layer", BloomeryConfig::maxCharcoalPerLayer),
            f(Codec.intRange(1, 1_000_000), "ticks_per_game_hour", BloomeryConfig::ticksPerGameHour),
            f(HEAT, "heat", c -> new double[] {c.heatMinutes(), c.coolMinutes(), c.noAirTempC(), c.noAirBurnKg(), c.ambientC(), c.heightCapC(),
                    c.ratioHeat(), c.tooColdC(), c.matteFreezeC(), c.slagFreezeC(), c.shaftHeatCostCPerKg()}),
            f(Codec.doubleRange(0.01, 100), "charcoal_kg", BloomeryConfig::charcoalKg),
            f(Codec.doubleRange(0.01, 100), "ingot_kg", BloomeryConfig::ingotKg),
            f(Codec.intRange(1, 8), "bellows_max_speed", BloomeryConfig::bellowsMaxSpeed),
            f(Codec.intRange(1, 8), "reinforced_bellows_max_speed", BloomeryConfig::reinforcedMaxSpeed),
            f(SPEED.listOf(8, 8), "speeds", BloomeryConfig::speeds),
            f(SMELT, "smelt", BloomeryConfig::smelt)
    ).apply(i, (layers, perLayer, tph, h, coal, ingot, bmax, rmax, speeds, smelt) -> new BloomeryConfig(layers, perLayer, tph, h[0], h[1], h[2], h[3],
            h[4], h[5], h[6], h[7], h[8], h[9], coal, ingot, h[10], bmax, rmax, speeds, smelt)));

    private static volatile BloomeryConfig current = BloomeryConfig.DEFAULT;

    public static BloomeryConfig get() {
        return current;
    }

    static void onReload(AddServerReloadListenersEvent event) {
        event.addListener(Wrought.id("bloomery"), new SimplePreparableReloadListener<BloomeryConfig>() {
            @Override
            protected BloomeryConfig prepare(ResourceManager resources, ProfilerFiller profiler) {
                var res = resources.getResource(FILE);
                if (res.isEmpty()) {
                    Wrought.LOGGER.warn("[wrought] {} is missing; using the default bloomery numbers", FILE);
                    return BloomeryConfig.DEFAULT;
                }
                try (Reader in = res.get().openAsReader()) {
                    return CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(in)).resultOrPartial(
                            e -> Wrought.LOGGER.error("[wrought] Bad {}: {}; using the default bloomery numbers", FILE, e)).orElse(BloomeryConfig.DEFAULT);
                } catch (Exception e) {
                    Wrought.LOGGER.error("[wrought] Could not read {}; using the default bloomery numbers", FILE, e);
                    return BloomeryConfig.DEFAULT;
                }
            }

            @Override
            protected void apply(BloomeryConfig config, ResourceManager resources, ProfilerFiller profiler) {
                current = config;
            }
        });
    }
}
