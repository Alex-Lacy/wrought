package io.github.alexlacy.wrought.forge;

import io.github.alexlacy.wrought.look.MetalLook;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Working metal on the vanilla anvil, without a menu. Sneak-use the anvil holding a piece to set it on the anvil;
 * sneak-use holding a smithing hammer to strike it; sneak-use with an empty hand to take it back. Otherwise the anvil
 * opens its normal menu.
 *
 * <p>Any metal can be struck at any heat; what a blow does follows from how hot the piece is against its own melting
 * point (see {@link #blow}). The ring of each blow rises in pitch as the piece hardens.
 */
public final class AnvilWork {
    private AnvilWork() {}

    static final String TAG = "wrought_anvil_piece";
    /** Blows to fully cold-work a piece, per ingot of metal in it. */
    static final int BLOWS_PER_INGOT = 3;

    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (!player.isShiftKeyDown() || event.getHand() != InteractionHand.MAIN_HAND) return;
        BlockState state = event.getLevel().getBlockState(event.getPos());
        if (!state.is(BlockTags.ANVIL)) return;
        ItemStack held = player.getMainHandItem();
        boolean hammer = held.is(Forge.HAMMER.get());
        boolean piece = workable(held);
        Display.ItemDisplay onAnvil = event.getLevel() instanceof ServerLevel sl ? find(sl, event.getPos()) : null;
        if (!hammer && !piece && !held.isEmpty()) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = event.getPos();
        if (hammer) {
            if (onAnvil == null) Forge.say(player, Component.literal("Nothing on the anvil: sneak-use it holding a piece to set it there"), true);
            else strike(level, pos, state, player, held, onAnvil);
        } else if (piece) {
            if (onAnvil != null) Forge.say(player, Component.literal("There is already a piece on the anvil"), true);
            else {
                place(level, pos, held.split(1));
                level.playSound(null, pos, SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.15f, 1.6f);
            }
        } else if (onAnvil != null) {
            ItemStack back = slot(onAnvil).get().copy();
            onAnvil.discard();
            Forge.give(player, back);
        }
    }

    /** Heads, ingots and cakes can go on the anvil. */
    static boolean workable(ItemStack s) {
        return s.getItem() instanceof PartItem && s.has(Forge.METAL.get()) && !s.is(Forge.SLAG.get()) && !s.is(Forge.PACKED_POT.get()) && !s.is(Forge.SPENT_CEMENT.get());
    }

    static SlotAccess slot(Display.ItemDisplay d) {
        return d.getSlot(0);
    }

    static Display.ItemDisplay find(ServerLevel level, BlockPos pos) {
        List<Display.ItemDisplay> found = level.getEntitiesOfClass(Display.ItemDisplay.class, new AABB(pos.above()).inflate(0.1),
                d -> d.entityTags().contains(TAG));
        return found.isEmpty() ? null : found.getFirst();
    }

    /** An item display lying flat on the anvil's face. */
    static void place(ServerLevel level, BlockPos pos, ItemStack stack) {
        CompoundTag tag = new CompoundTag();
        CompoundTag tr = new CompoundTag();
        tr.put("left_rotation", floats(-0.7071068f, 0, 0, 0.7071068f));
        tr.put("right_rotation", floats(0, 0, 0, 1));
        tr.put("translation", floats(0, 0, 0));
        tr.put("scale", floats(0.55f, 0.55f, 0.55f));
        tag.put("transformation", tr);
        tag.putString("item_display", "fixed");
        var display = EntityType.create(net.minecraft.world.entity.EntityTypes.ITEM_DISPLAY, TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag),
                level, EntitySpawnReason.COMMAND).orElse(null);
        if (!(display instanceof Display.ItemDisplay d)) return;
        slot(d).set(stack);
        d.addTag(TAG);
        d.setPos(pos.getX() + 0.5, pos.getY() + 1.01, pos.getZ() + 0.5);
        level.addFreshEntity(d);
    }

    private static ListTag floats(float... v) {
        ListTag l = new ListTag();
        for (float f : v) l.add(FloatTag.valueOf(f));
        return l;
    }

    static void strike(ServerLevel level, BlockPos pos, BlockState anvil, Player player, ItemStack hammer, Display.ItemDisplay d) {
        if (player.getCooldowns().isOnCooldown(hammer)) return;
        player.getCooldowns().addCooldown(hammer, 8);
        ItemStack piece = slot(d).get().copy();
        Metal m = piece.get(Forge.METAL.get());
        if (m == null) return;
        long now = level.getGameTime();
        Heat h = piece.get(Forge.HEAT.get());
        double t = h == null ? Heat.AIR : h.at(now);
        Result r = blow(m, t, ingotsIn(piece), level.getRandom().nextDouble());
        if (r.cracked()) level.playSound(null, pos, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 0.5f, 1.7f);
        piece.set(Forge.METAL.get(), r.metal());
        Forge.rename(piece, r.metal());
        slot(d).set(piece);
        hammer.hurtAndBreak(1, player, InteractionHand.MAIN_HAND.asEquipmentSlot());
        float pitch = 0.7f + 0.8f * r.metal().work();
        level.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.35f, pitch);
        level.sendParticles(t > 450 ? ParticleTypes.LAVA : ParticleTypes.CRIT, pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, 4, 0.1, 0.02, 0.1, 0.1);
        Forge.say(player, Component.literal(r.message()), true);
        if (level.getRandom().nextFloat() < 0.01f) { // anvils chip with use, as in vanilla
            BlockState damaged = AnvilBlock.damage(anvil);
            if (damaged == null) {
                level.removeBlock(pos, false);
                level.levelEvent(1029, pos, 0);
            } else level.setBlock(pos, damaged, 2);
        }
    }

    static int ingotsIn(ItemStack s) {
        if (s.getItem() instanceof PartItem p && p.type() != null) return p.type().ingots;
        if (s.is(Forge.METAL_CAKE.get())) return Math.max(1, s.getOrDefault(Forge.AMOUNT.get(), 9) / 9);
        return 1;
    }

    /** What one blow does. */
    record Result(Metal metal, String message, boolean cracked) {
        Result(Metal metal, String message) {
            this(metal, message, false);
        }
    }

    static Result blow(Metal m, double t, int ingots) {
        return blow(m, t, ingots, 1);
    }

    /**
     * One hammer blow on a piece at temperature t (C). Minecraft-free, so it can be checked directly. Nothing is
     * refused; the outcome follows from the temperature relative to the metal's own solidus, in kelvin (the
     * homologous temperature, theta):
     * <ul>
     *   <li>cold (theta under 0.3): the blow work-hardens fully;</li>
     *   <li>warm (0.3 to 0.5): the metal recovers as it is struck, so a blow hardens less and less;</li>
     *   <li>hot (from 0.35 up): existing cold work anneals away, all of it by 0.5;</li>
     *   <li>hot (from 0.4 up): the blow consolidates the casting, closing porosity and breaking up inclusions.</li>
     *   <li>brittle metal (cast iron, glass-hard untempered steel) may crack when struck cold; metal with a hot-short
     *       flaw (sulfur or copper in steel) may crack when struck hot;</li>
     *   <li>a hot blow trues a warped piece.</li>
     * </ul>
     * So hot forging first and cold hammering last gives the best piece; hammering only hot wastes the hardening.
     * {@code roll} is uniform 0 to 1 (1 = never cracks, for checking the rest).
     */
    static Result blow(Metal m, double t, int ingots, double roll) {
        double solidusK = m.meltingRange()[0] + 273.15;
        if (Double.isNaN(solidusK)) solidusK = 1300;
        double theta = (t + 273.15) / solidusK;
        double harden = clamp((0.5 - theta) / 0.2);   // 1 cold, 0 at theta 0.5
        double anneal = clamp((theta - 0.35) / 0.15); // 0 cold, 1 at theta 0.5
        double forge = clamp((theta - 0.4) / 0.2);    // consolidation, full by theta 0.6
        float step = 1f / (BLOWS_PER_INGOT * Math.max(1, ingots));
        float work = (float) (m.work() * (1 - anneal) + step * harden);
        Metal next = m.withWork(work);
        if (forge > 0) {
            next = next.withFinish(MetalLook.Finish.FORGED).withInclusions((float) (m.inclusions() * (1 - 0.15 * forge)));
        }
        if (m.isQuenched() && Thermal.steel(m) != null && t >= Thermal.steel(m).A1()) next = next.unquenched();
        // nothing is refused: a blow lands on whatever is there, and the metal answers for itself
        boolean wasCracked = m.flaw().equals(Metal.CRACKED);
        double pCrack = 0;
        String why = "";
        if (theta < 0.4 && m.toughness() < ToolStats.BRITTLE) {
            pCrack = 0.5 * (ToolStats.BRITTLE - m.toughness()) / ToolStats.BRITTLE + 0.1;
            why = "too brittle to hammer cold";
        } else if (forge > 0 && Thermal.steel(m) != null) {
            var iron = Thermal.iron(m); // the iron tears; the less of the piece it is, the less that matters
            pCrack = forge * iron.share() * io.github.alexlacy.wrought.metal.Steel.hotCrack(iron.wt(), io.github.alexlacy.wrought.metal.Alloy.normalise(m.composition()));
            why = "it tears when worked hot";
        }
        if (wasCracked) return new Result(next, "Cracked through: the blow can't close it. Only remelting saves the metal");
        if (roll < pCrack) return new Result(next.withFlaw(Metal.CRACKED), "It cracks under the hammer (" + why + "). Only remelting saves the metal", true);
        boolean trued = forge > 0 && m.flaw().equals(Metal.WARPED);
        if (trued) next = next.withFlaw("");
        double hv = next.edgeHv();
        String msg;
        if (trued) return new Result(next, "Hammered true again");
        if (forge > 0 && harden == 0) msg = String.format(Locale.ROOT, "Hot-forged at %.0f C: flaws %.1f%%, but the metal stays soft. Finish it cold to harden it",
                t, next.inclusions() * 100);
        else if (harden < 1) msg = String.format(Locale.ROOT, "Warm (%.0f C): the blow only partly hardens it. %.0f HV", t, hv);
        else if (next.work() >= 1) msg = String.format(Locale.ROOT, "Fully hammered: %.0f HV. More blows do nothing", hv);
        else msg = String.format(Locale.ROOT, "Cold-hammered %.0f%%: %.0f HV", next.work() * 100, hv);
        return new Result(next, msg);
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
