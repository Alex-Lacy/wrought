package io.github.alexlacy.wrought.smelt;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.wrought.smith.rule.Heat;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * The item component {@code wrought:hot}: a piece at {@code tempC} at game time {@code since}. Its temperature now is
 * worked out on read by the cooling law in {@link Heat}, so nothing ticks to cool it; at {@link #BURNS_C} or hotter it
 * is too hot to touch.
 */
public record Hot(double tempC, long since) {
    public static final Codec<Hot> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.fieldOf("temp_c").forGetter(Hot::tempC),
            Codec.LONG.fieldOf("since").forGetter(Hot::since)
    ).apply(i, Hot::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, Hot> STREAM_CODEC = ByteBufCodecs.fromCodecWithRegistries(CODEC);

    /** Too hot to touch at this temperature or hotter (°C). */
    public static final double BURNS_C = Heat.TOO_HOT_C;

    /** Its temperature at game time {@code now}. */
    public double tempAt(long now) {
        return Heat.cool(tempC, Math.max(0, now - since));
    }

    /** The stack's temperature now, or NaN if it carries no heat. */
    public static double of(ItemStack stack, Level level) {
        Hot h = stack.get(BloomeryContent.HOT.get());
        return h == null ? Double.NaN : h.tempAt(level.getGameTime());
    }

    /** Whether the stack is too hot to touch without tongs. */
    public static boolean burns(ItemStack stack, Level level) {
        double t = of(stack, level);
        return !Double.isNaN(t) && t >= BURNS_C;
    }
}
