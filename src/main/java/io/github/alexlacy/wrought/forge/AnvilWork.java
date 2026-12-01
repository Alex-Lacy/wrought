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
 * <p>Copper, gold and silver alloys are hammered cold: each blow work-hardens the piece towards its fully hammered
 * hardness (the simulator's cold-worked value). Hammered hot (above about half its melting point, in kelvin), the
 * metal anneals instead: it becomes "forged" and loses any cold work, so copper is always cold-hammered last.
 * The ring of each blow rises in pitch as the piece hardens. Iron and steel come in the next milestone.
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
        return s.getItem() instanceof PartItem && s.has(Forge.METAL.get()) && !s.is(Forge.SLAG.get());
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
        Result r = blow(m, t, ingotsIn(piece));
        piece.set(Forge.METAL.get(), r.metal());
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
    record Result(Metal metal, String message) {}

    /** One hammer blow on a piece at temperature t (C). Minecraft-free, so it can be checked directly. */
    static Result blow(Metal m, double t, int ingots) {
        double solidusK = m.meltingRange()[0] + 273.15;
        if (Double.isNaN(solidusK)) solidusK = 1300;
        double hotK = 0.5 * solidusK, coldK = 0.35 * solidusK, tK = t + 273.15;
        if (m.share("fe") > 0.5)
            return new Result(m, "Iron and steel are worked at the forge, which comes next");
        if (tK >= hotK) {
            Metal next = m.withFinish(MetalLook.Finish.FORGED).withWork(0);
            return new Result(next, String.format(Locale.ROOT, "Hot-forged at %.0f C: the metal stays soft (annealed). Hammer it cold to harden it", t));
        }
        if (tK > coldK) return new Result(m, String.format(Locale.ROOT, "Too warm to work-harden (%.0f C): let it cool", t));
        float step = 1f / (BLOWS_PER_INGOT * Math.max(1, ingots));
        Metal next = m.withWork(m.work() + step);
        double hv = next.edgeHv();
        String msg = next.work() >= 1 ? String.format(Locale.ROOT, "Fully hammered: %.0f HV. More blows do nothing", hv)
                : String.format(Locale.ROOT, "Cold-hammered %.0f%%: %.0f HV", next.work() * 100, hv);
        return new Result(next, msg);
    }
}
