package io.github.alexlacy.wrought.smelt;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * The item component {@code wrought:hot}: a bloom pulled from the hearth at {@code tempC} at game time {@code since}.
 * It cools toward the air along a lag curve ({@link #COOL_TICKS}); above {@link #BURNS_C} it burns a bare hand.
 */
public record Hot(double tempC, long since) {
    public static final Codec<Hot> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.fieldOf("temp_c").forGetter(Hot::tempC),
            Codec.LONG.fieldOf("since").forGetter(Hot::since)
    ).apply(i, Hot::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, Hot> STREAM_CODEC = ByteBufCodecs.fromCodecWithRegistries(CODEC);

    /** Ticks for the gap to the air to fall by e (a few kilograms of iron in open air: estimate). */
    public static final double COOL_TICKS = 6000;
    /** Too hot to hold above this (°C). */
    public static final double BURNS_C = 150;

    /** Its temperature at game time {@code now}. */
    public double tempAt(long now) {
        double air = BloomerySettings.get().ambientC();
        return air + (tempC - air) * Math.exp(-Math.max(0, now - since) / COOL_TICKS);
    }

    /** The stack's temperature now, or NaN if it carries no heat. */
    public static double of(ItemStack stack, Level level) {
        Hot h = stack.get(BloomeryContent.HOT.get());
        return h == null ? Double.NaN : h.tempAt(level.getGameTime());
    }

    /** Whether the stack is too hot to touch without tongs. */
    public static boolean burns(ItemStack stack, Level level) {
        double t = of(stack, level);
        return !Double.isNaN(t) && t > BURNS_C;
    }
}
