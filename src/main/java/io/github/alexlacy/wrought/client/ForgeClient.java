package io.github.alexlacy.wrought.client;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.wrought.Wrought;
import io.github.alexlacy.wrought.forge.CrucibleBlock;
import io.github.alexlacy.wrought.forge.CrucibleBlockEntity;
import io.github.alexlacy.wrought.forge.Forge;
import io.github.alexlacy.wrought.forge.Heat;
import io.github.alexlacy.wrought.forge.Metal;
import io.github.alexlacy.wrought.forge.MouldBlockEntity;
import java.util.List;
import java.util.Map;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import org.jspecify.annotations.Nullable;

/**
 * Client colours. Item models tint their greyscale layers with the {@code wrought:metal} tint source: channel "metal"
 * is the piece's alloy colour with its heat glow over it (worked out every frame from the heat component, so a hot
 * piece visibly cools in the hand), channel "handle" the handle's wood. The crucible's molten pool and a mould's
 * casting are tinted the same way from their block entities.
 */
@EventBusSubscriber(modid = Wrought.MODID, value = Dist.CLIENT)
public final class ForgeClient {
    private ForgeClient() {}

    /** Handle wood colours (a mid tone of each wood's planks). */
    public static final Map<String, Integer> WOOD = Map.ofEntries(
            Map.entry("oak", 0xB8945F), Map.entry("spruce", 0x7A5A34), Map.entry("birch", 0xD7CB8D), Map.entry("jungle", 0xB88764),
            Map.entry("acacia", 0xBA6337), Map.entry("dark_oak", 0x4F3220), Map.entry("mangrove", 0x773934), Map.entry("cherry", 0xE3B3AD),
            Map.entry("pale_oak", 0xE8DCD5), Map.entry("bamboo", 0xD9C56A), Map.entry("crimson", 0x7E3A56), Map.entry("warped", 0x3A8E8C),
            Map.entry("poplar", 0xC9B98E));

    @SubscribeEvent
    public static void itemTints(RegisterColorHandlersEvent.ItemTintSources event) {
        event.register(Wrought.id("metal"), MetalTint.CODEC);
    }

    @SubscribeEvent
    public static void renderers(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(Forge.CRUCIBLE_BE.get(), CrucibleRenderer::new);
        event.registerBlockEntityRenderer(Forge.SMELTER_BE.get(), SmelterRenderer::new);
    }

    @SubscribeEvent
    public static void screens(net.neoforged.neoforge.client.event.RegisterMenuScreensEvent event) {
        event.register(Forge.SETTING_MENU.get(), SettingScreen::new);
        event.register(Forge.SMELTER_MENU.get(), SmelterScreen::new);
    }

    @SubscribeEvent
    public static void blockTints(RegisterColorHandlersEvent.BlockTintSources event) {
        event.register(List.of(new PoolTint()), Forge.CRUCIBLE.get(), Forge.SMALL_CRUCIBLE.get());
        event.register(List.of(new PoolTint()), Forge.mouldBlocks().toArray(net.minecraft.world.level.block.Block[]::new));
        event.register(List.of(new PoolTint()), Forge.SMELTER_SHAFT.get());
    }

    /** A piece's colour: "metal" (alloy colour plus glow), "speck" and "grain" (the same, as its finish and its additives mark it),
     * "glow" (its lit layer, where it glows), "handle" (wood), or "inlay3" and "accent3" (the inlay in position 3). */
    public record MetalTint(String channel, int fallback) implements ItemTintSource {
        /** How much of its lightness and of its colour unpolished metal keeps. */
        public static final double DULL_LIGHT = 0.85, DULL_COLOUR = 0.45;

        public static final MapCodec<MetalTint> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.fieldOf("channel").forGetter(MetalTint::channel),
                Codec.INT.optionalFieldOf("default", -1).forGetter(MetalTint::fallback)).apply(i, MetalTint::new));

        @Override
        public int calculate(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity owner) {
            if (channel.equals("handle")) {
                String wood = stack.get(Forge.HANDLE.get());
                return wood == null ? fallback : 0xFF000000 | WOOD.getOrDefault(wood, 0xB8945F);
            }
            if (channel.startsWith("inlay") || channel.startsWith("accent")) {
                // an inlay overlay: the colour, or the accent, of what sits in that position (a pale star-white for an empty floating slot)
                boolean accent = channel.startsWith("accent");
                var inlay = InlayLook.at(stack, Integer.parseInt(channel.substring(accent ? 6 : 5)));
                return 0xFF000000 | (inlay == null ? 0xE8F0FF : accent ? inlay.accent : inlay.colour);
            }
            if (channel.equals("glow")) {
                // the lit layer of a glowing tool: the glow's own colour, nearer the metal's the fainter the glow is
                var lit = io.github.alexlacy.wrought.forge.Glow.of(stack);
                if (lit == null) return fallback;
                Metal under = stack.get(Forge.METAL.get());
                var glow = io.github.alexlacy.wrought.look.MetalLook.lab(lit.rgb());
                var mix = under == null ? glow : io.github.alexlacy.wrought.look.MetalLook.lab(under.colour()).lerp(glow, 0.5 + 0.4 * lit.strength());
                return 0xFF000000 | io.github.alexlacy.wrought.look.MetalLook.rgb(mix.withL(Math.min(1, mix.l() + 0.12)));
            }
            Metal m = stack.get(Forge.METAL.get());
            if (m == null) return fallback;
            int rgb = m.colour();
            if (channel.equals("speck") && !m.isQuenched()) {
                // the surface the making left: a casting's sandy pits are darker, a hammered face has brighter facets
                var lab = io.github.alexlacy.wrought.look.MetalLook.lab(rgb);
                boolean cast = m.finish() == io.github.alexlacy.wrought.look.MetalLook.Finish.CAST;
                rgb = io.github.alexlacy.wrought.look.MetalLook.rgb(lab.withL(Math.min(1, lab.l() * (cast ? 0.84 : 1.07))));
            }
            if (channel.equals("grain")) {
                // what was folded in shows as lines in its own tint, stronger the more of it there is
                double strength = io.github.alexlacy.wrought.look.MetalLook.patternLevel(m.inclusions());
                if (strength > 0) {
                    var lab = io.github.alexlacy.wrought.look.MetalLook.lab(rgb);
                    var additive = io.github.alexlacy.wrought.look.MetalLook.lab(m.additiveRgb());
                    rgb = io.github.alexlacy.wrought.look.MetalLook.rgb(lab.lerp(additive.withL((additive.l() + lab.l()) / 2 + 0.08), 0.35 + 0.55 * strength));
                }
            }
            if (m.isQuenched()) {
                // temper colours over hardened steel; dark quench scale until it is tempered
                int film = io.github.alexlacy.wrought.look.MetalLook.temperColour(m.temperC());
                var lab = io.github.alexlacy.wrought.look.MetalLook.lab(rgb);
                rgb = io.github.alexlacy.wrought.look.MetalLook.rgb(film >= 0 ? lab.lerp(io.github.alexlacy.wrought.look.MetalLook.lab(film), 0.6)
                        : lab.withL(lab.l() * 0.7));
            }
            // not polished yet (see Polish): the metal keeps its hue but is greyer and darker, as it comes off the mould or
            // the anvil. Ingots and cakes have no polish step and are never dulled.
            boolean piece = stack.getItem() instanceof io.github.alexlacy.wrought.forge.ForgedToolItem
                    || stack.getItem() instanceof io.github.alexlacy.wrought.forge.PartItem part && part.type() != null;
            if (piece && !io.github.alexlacy.wrought.forge.Polish.polished(stack)) {
                var lab = io.github.alexlacy.wrought.look.MetalLook.lab(rgb);
                rgb = io.github.alexlacy.wrought.look.MetalLook.rgb(new io.github.alexlacy.wrought.look.MetalLook.Lab(lab.l() * DULL_LIGHT, lab.a() * DULL_COLOUR, lab.b() * DULL_COLOUR));
            }
            // a glow (a glow gem, mithril's shine, hihiirokane's red, glowstone) leans the whole head a little towards its
            // colour; the light itself is the "glow" channel's emissive layer, above
            var shade = io.github.alexlacy.wrought.forge.Glow.of(stack);
            if (shade != null) {
                var lab = io.github.alexlacy.wrought.look.MetalLook.lab(rgb);
                rgb = io.github.alexlacy.wrought.look.MetalLook.rgb(lab.lerp(io.github.alexlacy.wrought.look.MetalLook.lab(shade.rgb()), 0.2 * shade.strength()));
            }
            Heat h = stack.get(Forge.HEAT.get());
            if (h != null && level != null) rgb = Heat.tint(rgb, h.at(level.getGameTime()));
            return 0xFF000000 | rgb;
        }

        @Override
        public MapCodec<MetalTint> type() {
            return CODEC;
        }
    }

    /** The crucible's pool or a mould's casting: metal colour with its glow. */
    static final class PoolTint implements BlockTintSource {
        @Override
        public int color(BlockState state) {
            return 0xFF8A8A8A;
        }

        @Override
        public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
            var be = level.getBlockEntity(pos);
            if (be instanceof CrucibleBlockEntity c) return 0xFF000000 | Heat.tint(c.clientColour(), c.temperature());
            if (be instanceof MouldBlockEntity m) return 0xFF000000 | Heat.tint(m.colour(), m.temperature());
            // a smelter's shaft: the pool lying in its bore, coloured as the smelter under it says
            var smelter = io.github.alexlacy.wrought.forge.SmelterBlockEntity.under(level, pos);
            if (smelter != null) return 0xFF000000 | Heat.tint(smelter.clientColour(), smelter.temperature());
            return color(state);
        }

    }
}
