package wrought.roast;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import wrought.Wrought;
import wrought.chem.RoastConfig;
import java.io.Reader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.neoforge.event.AddServerReloadListenersEvent;

/**
 * The roasting numbers, read from {@code data/wrought/wrought/roasting.json} on every data load. A missing or broken
 * file falls back to {@link RoastConfig#DEFAULT}, with the reason in the log. The campfire's cook time itself is in the
 * campfire recipes ({@code cookingtime}); {@code campfire_cook_ticks} here is only checked against them.
 */
public final class RoastingSettings {
    private RoastingSettings() {}

    public static final Identifier FILE = Wrought.id("wrought/roasting.json");

    public static final Codec<RoastConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.doubleRange(0, 2000).fieldOf("campfire_temp_c").forGetter(RoastConfig::campfireTempC),
            Codec.doubleRange(0, 2000).fieldOf("soul_campfire_temp_c").forGetter(RoastConfig::soulCampfireTempC),
            Codec.intRange(1, 1_000_000).fieldOf("campfire_cook_ticks").forGetter(RoastConfig::campfireCookTicks),
            Codec.intRange(0, 1000).fieldOf("campfire_hours_per_cook").forGetter(RoastConfig::campfireHoursPerCook),
            Codec.doubleRange(0, 2000).fieldOf("kiln_temp_c").forGetter(RoastConfig::kilnTempC),
            Codec.intRange(1, 1_000_000).fieldOf("kiln_ticks_per_step").forGetter(RoastConfig::kilnTicksPerStep),
            Codec.doubleRange(0.01, 100).fieldOf("step_hours").forGetter(RoastConfig::stepHours),
            Codec.doubleRange(0.01, 100).fieldOf("lump_radius_cm").forGetter(RoastConfig::lumpRadiusCm),
            Codec.doubleRange(0.0001, 1).fieldOf("o2_fraction").forGetter(RoastConfig::o2Fraction),
            Codec.doubleRange(0, 1).fieldOf("co2_fraction").forGetter(RoastConfig::co2Fraction),
            Codec.doubleRange(1e-6, 100).fieldOf("o2_diffusivity_cm2_s").forGetter(RoastConfig::o2DiffusivityCm2s),
            Codec.doubleRange(-273, 2000).fieldOf("diffusivity_ref_c").forGetter(RoastConfig::diffusivityRefC),
            Codec.doubleRange(0, 10).fieldOf("diffusivity_exponent").forGetter(RoastConfig::diffusivityExponent)
    ).apply(i, RoastConfig::new));

    private static volatile RoastConfig current = RoastConfig.DEFAULT;

    public static RoastConfig get() {
        return current;
    }

    /** Reads the file; the default numbers, with the reason in the log, if it is missing or broken. */
    public static RoastConfig read(ResourceManager resources) {
        var res = resources.getResource(FILE);
        if (res.isEmpty()) {
            Wrought.LOGGER.warn("[wrought] {} is missing; using the default roasting numbers", FILE);
            return RoastConfig.DEFAULT;
        }
        try (Reader in = res.get().openAsReader()) {
            return CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(in)).resultOrPartial(
                    e -> Wrought.LOGGER.error("[wrought] Bad {}: {}; using the default roasting numbers", FILE, e)).orElse(RoastConfig.DEFAULT);
        } catch (Exception e) {
            Wrought.LOGGER.error("[wrought] Could not read {}; using the default roasting numbers", FILE, e);
            return RoastConfig.DEFAULT;
        }
    }

    static void onReload(AddServerReloadListenersEvent event) {
        event.addListener(Wrought.id("roasting"), new SimplePreparableReloadListener<RoastConfig>() {
            @Override
            protected RoastConfig prepare(ResourceManager resources, ProfilerFiller profiler) {
                return read(resources);
            }

            @Override
            protected void apply(RoastConfig config, ResourceManager resources, ProfilerFiller profiler) {
                current = config;
            }
        });
    }
}
