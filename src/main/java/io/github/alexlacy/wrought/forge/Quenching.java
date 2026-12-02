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
        BlockPos pos = item.blockPosition();
        BlockState at = level.getBlockState(pos);
        if (at.is(Forge.TALLOW_CAULDRON.get())) return "tallow";
        if (at.is(Blocks.WATER_CAULDRON)) return "water";
        var fluid = level.getFluidState(pos);
        if (!fluid.isEmpty()) {
            // Dark Torch's two waters, when it is installed
            var id = net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(fluid.getType());
            if (id.getNamespace().equals("darktorch") && id.getPath().contains("dark_water")) return "dark_water";
            if (id.getNamespace().equals("darktorch") && id.getPath().contains("brightwater")) return "brightwater";
        }
        if (item.isInWater()) {
            var biome = level.getBiome(pos);
            return biome.is(net.minecraft.tags.BiomeTags.IS_OCEAN) || biome.is(net.minecraft.tags.BiomeTags.IS_BEACH) ? "brine" : "water"; // the sea is brine
        }
        if (at.is(Blocks.HONEY_BLOCK) || level.getBlockState(BlockPos.containing(item.getX(), item.getY() - 0.2, item.getZ())).is(Blocks.HONEY_BLOCK)) return "honey";
        return null;
    }

    /** Damage a blade quenched in dark water adds in full darkness, and one quenched in brightwater in full light. */
    public static final double LIGHT_BONUS = 3;
    /** The light a brightwater-quenched tool gives off in the hand. */
    public static final int BRIGHTWATER_GLOW = 7;

    /**
     * The fantasy quenches: a tool hardened in dark water hits harder the darker it is where its holder stands (nothing
     * from light 7 up), and one hardened in brightwater the brighter it is (nothing from light 8 down).
     */
    public static double lightBonus(Metal m, int light) {
        if (m == null) return 0;
        if (m.quench().equals("dark_water")) return LIGHT_BONUS * Math.max(0, 7 - light) / 7.0;
        if (m.quench().equals("brightwater")) return LIGHT_BONUS * Math.max(0, light - 8) / 7.0;
        return 0;
    }

    public static void onDamage(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) {
        var source = event.getSource();
        if (!(source.getDirectEntity() instanceof net.minecraft.world.entity.LivingEntity attacker) || source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) return;
        ItemStack held = attacker.getMainHandItem();
        if (!(held.getItem() instanceof ForgedToolItem)) return;
        double bonus = lightBonus(held.get(Forge.METAL.get()), attacker.level().getMaxLocalRawBrightness(attacker.blockPosition()));
        if (bonus > 0) event.setAmount((float) (event.getAmount() + bonus));
    }

    private static void dropped(ServerLevel level, ItemEntity item) {
        String medium = medium(level, item);
        if (medium == null) return;
        ItemStack stack = item.getItem();
        Heat h = stack.get(Forge.HEAT.get());
        double c = h.at(level.getGameTime());
        ItemStack cooled = stack.copy();
        cooled.remove(Forge.HEAT.get());
        Polish.heated(cooled, c); // quenched from past scorching heat: the polish is gone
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
            if (medium.equals("tallow") || medium.equals("honey")) sizzle(level, item, c, medium);
            else steam(level, item, c);
            if (!message.isEmpty()) {
                Player near = level.getNearestPlayer(item, 8);
                if (near != null) Forge.say(near, Component.literal(message), false);
            }
        }
        item.setItem(cooled);
    }

    /** Fat and honey don't boil off as steam: they smoke, and hot enough fat flares. */
    private static void sizzle(ServerLevel level, ItemEntity item, double celsius, String medium) {
        float heat = (float) Math.min(1, celsius / 900);
        level.playSound(null, item.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.3f + 0.4f * heat, 0.7f);
        level.sendParticles(ParticleTypes.SMOKE, item.getX(), item.getY() + 0.5, item.getZ(), 6 + (int) (12 * heat), 0.15, 0.2, 0.15, 0.01);
        if (medium.equals("tallow") && celsius >= 700) level.sendParticles(ParticleTypes.FLAME, item.getX(), item.getY() + 0.6, item.getZ(), 8, 0.2, 0.1, 0.2, 0.02);
        if (medium.equals("honey")) level.sendParticles(ParticleTypes.DRIPPING_HONEY, item.getX(), item.getY() + 0.4, item.getZ(), 4, 0.2, 0.1, 0.2, 0);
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
