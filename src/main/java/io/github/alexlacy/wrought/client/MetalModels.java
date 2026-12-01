package io.github.alexlacy.wrought.client;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import io.github.alexlacy.wrought.Wrought;
import io.github.alexlacy.wrought.spike.LookSpike;
import io.github.alexlacy.wrought.spike.Spikes;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterRangeSelectItemModelPropertyEvent;
import org.jspecify.annotations.Nullable;

/**
 * Client side of the metal look: a tint source (wrought:metal, channel alloy/additive/temper) and a numeric
 * item model property (wrought:metal, field grain/finish/tempered) that read the part's own wrought:metal
 * component. Item models use them like vanilla's dye tint and custom_model_data property, so the result is
 * ordinary baked item quads with vertex tints: the same path as leather armour, which shader packs handle.
 * Nothing is shared with other mods (no custom_model_data), and any item carrying the component can use them.
 */
@EventBusSubscriber(modid = Wrought.MODID, value = Dist.CLIENT)
public final class MetalModels {
    private MetalModels() {}

    @SubscribeEvent
    public static void tints(RegisterColorHandlersEvent.ItemTintSources event) {
        event.register(Wrought.id("metal"), MetalTint.CODEC);
    }

    @SubscribeEvent
    public static void properties(RegisterRangeSelectItemModelPropertyEvent event) {
        event.register(Wrought.id("metal"), MetalProperty.CODEC);
    }

    /** One of the part's three colours, opaque ARGB; the default when the stack has no metal. */
    public record MetalTint(String channel, int fallback) implements ItemTintSource {
        public static final MapCodec<MetalTint> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.fieldOf("channel").forGetter(MetalTint::channel),
                Codec.INT.optionalFieldOf("default", -1).forGetter(MetalTint::fallback)).apply(i, MetalTint::new));

        @Override
        public int calculate(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity owner) {
            LookSpike.Metal m = stack.get(Spikes.METAL.get());
            if (m == null) return fallback;
            LookSpike.Look look = LookSpike.look(m);
            int rgb = switch (channel) {
                case "additive" -> look.additiveRgb();
                case "temper" -> look.temperRgb();
                default -> look.alloyRgb();
            };
            return 0xFF000000 | rgb;
        }

        @Override
        public MapCodec<MetalTint> type() {
            return CODEC;
        }
    }

    /** grain: 0..1 pattern level; finish: 0 cast, 1 forged, 2 quenched; tempered: 1 or 0. */
    public record MetalProperty(String field) implements RangeSelectItemModelProperty {
        public static final MapCodec<MetalProperty> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.fieldOf("field").forGetter(MetalProperty::field)).apply(i, MetalProperty::new));

        @Override
        public float get(ItemStack stack, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
            LookSpike.Metal m = stack.get(Spikes.METAL.get());
            if (m == null) return 0;
            LookSpike.Look look = LookSpike.look(m);
            return switch (field) {
                case "finish" -> m.finish().ordinal();
                case "tempered" -> look.tempered() ? 1 : 0;
                default -> look.grain();
            };
        }

        @Override
        public MapCodec<MetalProperty> type() {
            return CODEC;
        }
    }
}
