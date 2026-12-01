package io.github.alexlacy.wrought.forge;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Quenching: a hot piece tossed into water (a pool, a stream or a filled cauldron) is quenched there, with a hiss of
 * steam. What the quench does is {@link Thermal#quench}. Also keeps the pieces shown on anvils and shelves honest:
 * if the block under a displayed piece is gone, the piece drops.
 */
public final class Quenching {
    private Quenching() {}

    public static void onEntityTick(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof ItemEntity item) {
            if ((item.tickCount & 3) == 0 && item.level() instanceof ServerLevel level && item.getItem().has(Forge.HEAT.get())) dropped(level, item);
        } else if (event.getEntity() instanceof Display.ItemDisplay d && d.tickCount % 20 == 0 && d.level() instanceof ServerLevel level) {
            if (d.entityTags().contains(AnvilWork.TAG) && !level.getBlockState(d.blockPosition().below()).is(BlockTags.ANVIL)
                    && !level.getBlockState(d.blockPosition()).is(BlockTags.ANVIL)) {
                ItemStack s = d.getSlot(0).get();
                if (!s.isEmpty()) d.spawnAtLocation(level, s.copy());
                d.discard();
            } else if (d.entityTags().contains(ShelfBlockEntity.TAG) && !(level.getBlockEntity(d.blockPosition()) instanceof ShelfBlockEntity)) {
                d.discard();
            }
        }
    }

    /** The medium an item entity is lying in, or null. */
    static String medium(ServerLevel level, ItemEntity item) {
        if (item.isInWater()) return "water";
        BlockState at = level.getBlockState(item.blockPosition());
        if (at.is(Blocks.WATER_CAULDRON)) return "water";
        return null;
    }

    private static void dropped(ServerLevel level, ItemEntity item) {
        String medium = medium(level, item);
        if (medium == null) return;
        ItemStack stack = item.getItem();
        Heat h = stack.get(Forge.HEAT.get());
        double c = h.at(level.getGameTime());
        ItemStack cooled = stack.copy();
        cooled.remove(Forge.HEAT.get());
        if (c >= 100) {
            String message = "";
            Metal m = stack.get(Forge.METAL.get());
            if (m != null && stack.getItem() instanceof PartItem part) {
                float section = part.type() == null ? 0.5f : part.type().section;
                double warpiness = part.type() == null ? 0.1 : part.type().warpiness;
                var rnd = level.getRandom();
                Thermal.Quench q = Thermal.quench(m, c, medium, section, warpiness, rnd.nextDouble(), rnd.nextDouble());
                cooled.set(Forge.METAL.get(), q.metal());
                message = q.message();
                if (q.metal().flaw().equals(Metal.CRACKED) && !m.flaw().equals(Metal.CRACKED))
                    level.playSound(null, item.blockPosition(), SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 0.6f, 1.8f);
            }
            steam(level, item, c);
            if (!message.isEmpty()) {
                Player near = level.getNearestPlayer(item, 8);
                if (near != null) Forge.say(near, Component.literal(message), false);
            }
        }
        item.setItem(cooled);
    }

    private static void steam(ServerLevel level, ItemEntity item, double celsius) {
        BlockPos pos = item.blockPosition();
        float heat = (float) Math.min(1, celsius / 900);
        level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.4f + 0.6f * heat, 1.4f - 0.5f * heat);
        level.sendParticles(ParticleTypes.CLOUD, item.getX(), item.getY() + 0.4, item.getZ(), 4 + (int) (14 * heat), 0.15, 0.2, 0.15, 0.03);
        level.sendParticles(ParticleTypes.BUBBLE_POP, item.getX(), item.getY() + 0.3, item.getZ(), 6, 0.2, 0.1, 0.2, 0.02);
        BlockState at = level.getBlockState(pos);
        // a red-hot piece boils a layer off a cauldron
        if (celsius >= 600 && at.is(Blocks.WATER_CAULDRON)) LayeredCauldronBlock.lowerFillLevel(at, level, pos);
    }
}
