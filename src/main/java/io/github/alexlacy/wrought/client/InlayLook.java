package io.github.alexlacy.wrought.client;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.wrought.Wrought;
import io.github.alexlacy.wrought.forge.ForgedToolItem;
import io.github.alexlacy.wrought.forge.Forge;
import io.github.alexlacy.wrought.forge.Inlays;
import java.util.List;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.conditional.ConditionalItemModelProperty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterConditionalItemModelPropertyEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import org.jspecify.annotations.Nullable;

/**
 * How inlays show on a tool, and how the two-handed weapons are held.
 *
 * <p>A tool's item definition lays small models over its sprite, one for each thing a position could show, each behind
 * the {@code wrought:inlay} test below (the JSON is written by tools/textures/assets.py). Positions are those of
 * {@link Inlays#positions}: 0 to 3 are the head's slots, which show a strip along the blade, a cut gem or a star by
 * what is set there; 4 to 11 are the floating slots, two to each star, which hang by the head as a constellation: an
 * orb of the inlay's colour where one is filled, a faint point of light where a star has opened one and it is empty.
 * The models take their colours from {@link ForgeClient.MetalTint}'s "inlay" and "accent" channels.
 */
@EventBusSubscriber(modid = Wrought.MODID, value = Dist.CLIENT)
public final class InlayLook {
    private InlayLook() {}

    /** What position {@code position} of a tool shows as: "strip", "gem" or "star" in a head slot, "orb" or "open" in a floating one, or null for nothing. */
    public static @Nullable String styleAt(ItemStack stack, int position) {
        List<String> ids = stack.get(Forge.INLAYS.get());
        if (ids == null || position < 0 || position >= Inlays.POSITIONS) return null;
        Inlays.Inlay here = position < ids.size() ? Inlays.Inlay.byId(ids.get(position)) : null;
        if (position < Inlays.HEAD_SLOTS) {
            if (here == null) return null;
            return here.star() ? "star" : here.style == Inlays.Style.STRIP ? "strip" : "gem";
        }
        if (here != null) return "orb";
        int star = (position - Inlays.HEAD_SLOTS) / Inlays.PER_STAR;
        return star < ids.size() && Inlays.Inlay.byId(ids.get(star)) == Inlays.Inlay.NETHER_STAR ? "open" : null;
    }

    /** The inlay in a position, or null. */
    public static Inlays.@Nullable Inlay at(ItemStack stack, int position) {
        List<String> ids = stack.get(Forge.INLAYS.get());
        return ids == null || position < 0 || position >= ids.size() ? null : Inlays.Inlay.byId(ids.get(position));
    }

    /** True when the stack shows {@code style} in {@code position}. */
    public record Shows(int position, String style) implements ConditionalItemModelProperty {
        public static final MapCodec<Shows> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.INT.fieldOf("position").forGetter(Shows::position),
                Codec.STRING.fieldOf("style").forGetter(Shows::style)).apply(i, Shows::new));

        @Override
        public boolean get(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity owner, int seed, ItemDisplayContext context) {
            return style.equals(styleAt(stack, position));
        }

        @Override
        public MapCodec<Shows> type() {
            return CODEC;
        }
    }

    /** True when the stack glows (see {@link io.github.alexlacy.wrought.forge.Glow}) strongly, or faintly, as {@code strong} asks. */
    public record Glows(boolean strong) implements ConditionalItemModelProperty {
        /** At and above this strength a glow is shown at full light. */
        public static final double STRONG = 0.6;
        public static final MapCodec<Glows> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.BOOL.fieldOf("strong").forGetter(Glows::strong)).apply(i, Glows::new));

        @Override
        public boolean get(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity owner, int seed, ItemDisplayContext context) {
            var shade = io.github.alexlacy.wrought.forge.Glow.of(stack);
            return shade != null && (shade.strength() >= STRONG) == strong;
        }

        @Override
        public MapCodec<Glows> type() {
            return CODEC;
        }
    }

    @SubscribeEvent
    public static void properties(RegisterConditionalItemModelPropertyEvent event) {
        event.register(Wrought.id("glows"), Glows.CODEC);
        event.register(Wrought.id("inlay"), Shows.CODEC);
    }

    /**
     * The weapons that take both hands are held in both: arms out in front as a loaded crossbow is carried, which
     * brings the off hand onto the grip (their held models tip the blade forward to suit). Only at rest in the main
     * hand: a swing, a guard or a parry keeps the game's own pose.
     */
    @SubscribeEvent
    public static void extensions(RegisterClientExtensionsEvent event) {
        Item[] twoHanded = Forge.TOOLS.values().stream().map(h -> (Item) h.get())
                .filter(i -> i instanceof ForgedToolItem t && t.type().twoHanded()).toArray(Item[]::new);
        if (twoHanded.length == 0) return;
        event.registerItem(new IClientItemExtensions() {
            @Override
            public HumanoidModel.@Nullable ArmPose getArmPose(LivingEntity holder, InteractionHand hand, ItemStack stack) {
                if (hand != InteractionHand.MAIN_HAND || holder.isSwinging() || holder.isUsingItem()) return null;
                return HumanoidModel.ArmPose.CROSSBOW_HOLD;
            }
        }, twoHanded);
    }
}
