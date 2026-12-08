package io.github.alexlacy.wrought.smelt;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.wrought.chem.Bloomery;
import io.github.alexlacy.wrought.chem.BloomeryConfig;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * A piece's progress down the bloomery shaft, the hidden item component {@code wrought:shaft}: its ore mass as charged
 * (kg), the shaft heat it has drawn (MJ), the charcoal burned for it in the reduction zone (kg), its hours there, and
 * the share of each iron oxide it has reduced. Its minerals and porosity live in its assay and porosity components.
 */
public record ShaftData(double massInKg, double heatMj, double charcoalKg, double zoneHours, Map<String, Double> reduced) {
    public static final Codec<ShaftData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.fieldOf("mass_in_kg").forGetter(ShaftData::massInKg),
            Codec.DOUBLE.fieldOf("heat_mj").forGetter(ShaftData::heatMj),
            Codec.DOUBLE.fieldOf("charcoal_kg").forGetter(ShaftData::charcoalKg),
            Codec.DOUBLE.fieldOf("zone_hours").forGetter(ShaftData::zoneHours),
            Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).fieldOf("reduced").forGetter(ShaftData::reduced)
    ).apply(i, ShaftData::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, ShaftData> STREAM_CODEC = ByteBufCodecs.fromCodecWithRegistries(CODEC);

    public static ShaftData of(Bloomery.ShaftState st) {
        return new ShaftData(st.massInKg, st.heatMj, st.charcoalKg, st.zoneHours, new LinkedHashMap<>(st.red));
    }

    /** Copies this progress into a fresh state. */
    public void into(Bloomery.ShaftState st) {
        st.massInKg = massInKg;
        st.heatMj = heatMj;
        st.charcoalKg = charcoalKg;
        st.zoneHours = zoneHours;
        reduced.forEach((k, v) -> st.red.put(k, v));
    }

    /** The reduced share of all its iron oxide, by iron, given the piece's minerals now. */
    public static double reducedShare(Map<String, Double> mol, Map<String, Double> reduced, BloomeryConfig.Smelt k) {
        double fe = 0, done = 0;
        for (var e : reduced.entrySet()) {
            double n = mol.getOrDefault(e.getKey(), 0.0) * io.github.alexlacy.wrought.chem.Formula.atoms(
                    io.github.alexlacy.wrought.chem.Mineral.get(e.getKey()).formula()).getOrDefault("Fe", 0);
            fe += n;
            done += n * e.getValue();
        }
        return fe > 0 ? done / fe : 0;
    }
}
