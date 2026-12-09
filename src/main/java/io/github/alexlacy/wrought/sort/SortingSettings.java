package io.github.alexlacy.wrought.sort;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.wrought.Wrought;
import io.github.alexlacy.wrought.chem.SortingConfig;
import java.io.Reader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.neoforge.event.AddServerReloadListenersEvent;

/**
 * The sorting numbers, read from {@code data/wrought/wrought/sorting.json} on every data load so Balance can tune them
 * without code. A missing or broken file falls back to {@link SortingConfig#DEFAULT}, with the reason in the log.
 */
public final class SortingSettings {
    private SortingSettings() {}

    public static final Identifier FILE = Wrought.id("wrought/sorting.json");

    public static final Codec<SortingConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(1, 64).fieldOf("pieces").forGetter(SortingConfig::pieces),
            Codec.doubleRange(0, 1).fieldOf("extra_piece_chance").forGetter(SortingConfig::extraPieceChance),
            Codec.intRange(0, 64).fieldOf("furnace_nuggets").forGetter(SortingConfig::furnaceNuggets),
            Codec.doubleRange(0, 1).fieldOf("rock_removed").forGetter(SortingConfig::rockRemoved),
            Codec.doubleRange(0, 1).fieldOf("rock_removed_spread").forGetter(SortingConfig::rockRemovedSpread),
            Codec.doubleRange(0.01, 100).fieldOf("impurity_min").forGetter(SortingConfig::impurityMin),
            Codec.doubleRange(0.01, 100).fieldOf("impurity_max").forGetter(SortingConfig::impurityMax),
            Codec.intRange(1, 64).fieldOf("gauge_buckets").forGetter(SortingConfig::gaugeBuckets),
            Codec.intRange(1, 1000).fieldOf("sorts_per_bucket").forGetter(SortingConfig::sortsPerBucket)
    ).apply(i, SortingConfig::new));

    private static volatile SortingConfig current = SortingConfig.DEFAULT;

    /** The numbers in use on this server. */
    public static SortingConfig get() {
        return current;
    }

    static void onReload(AddServerReloadListenersEvent event) {
        event.addListener(Wrought.id("sorting"), new SimplePreparableReloadListener<SortingConfig>() {
            @Override
            protected SortingConfig prepare(ResourceManager resources, ProfilerFiller profiler) {
                var res = resources.getResource(FILE);
                if (res.isEmpty()) {
                    Wrought.LOGGER.warn("[wrought] {} is missing; using the default sorting numbers", FILE);
                    return SortingConfig.DEFAULT;
                }
                try (Reader in = res.get().openAsReader()) {
                    return CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(in)).resultOrPartial(
                            e -> Wrought.LOGGER.error("[wrought] Bad {}: {}; using the default sorting numbers", FILE, e)).orElse(SortingConfig.DEFAULT);
                } catch (Exception e) {
                    Wrought.LOGGER.error("[wrought] Could not read {}; using the default sorting numbers", FILE, e);
                    return SortingConfig.DEFAULT;
                }
            }

            @Override
            protected void apply(SortingConfig config, ResourceManager resources, ProfilerFiller profiler) {
                if (config.maxPieces() > SortingBenchBlockEntity.PIECE_SLOTS) {
                    // refused rather than losing pieces at the bench
                    Wrought.LOGGER.error("[wrought] sorting.json can give {} pieces but the bench has {} piece slots; keeping the previous sorting numbers",
                            config.maxPieces(), SortingBenchBlockEntity.PIECE_SLOTS);
                    return;
                }
                current = config;
            }
        });
    }
}
