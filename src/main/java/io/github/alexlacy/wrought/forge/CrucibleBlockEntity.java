package io.github.alexlacy.wrought.forge;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * The block crucible: up to 9 ingots of metal over a heat source (see {@link MeltBlockEntity} for what happens inside).
 * The pool pours once it is molten; between solidus and liquidus it is mushy and pours badly, and off the heat it
 * freezes into a cake that melts again when reheated. Skim the dross with a shovel, or some of it ends up in the
 * casting as inclusions.
 *
 * <p>Heat: the crucible's temperature moves towards its heat source's (fire about 800 C, lava about 1,120 C, a forge
 * hearth up to 1,600 C) with a time constant of 15 s heating (8 s for the small one) and a few minutes cooling, longer the fuller it is.
 */
public class CrucibleBlockEntity extends MeltBlockEntity {
    public static final int CAPACITY = 81;
    private int tick;
    private boolean dirty;
    private double sentTemperature = Double.NaN;

    public CrucibleBlockEntity(BlockPos pos, BlockState state) {
        super(Forge.CRUCIBLE_BE.get(), pos, state);
    }

    /** The small crucible: three ingots, and it keeps its contents when it is picked up. */
    public boolean small() {
        return getBlockState().getBlock() instanceof SmallCrucibleBlock;
    }

    @Override
    public int capacity() {
        return small() ? SmallCrucibleBlock.CAPACITY : CAPACITY;
    }

    @Override
    protected void applyImplicitComponents(net.minecraft.core.component.DataComponentGetter components) {
        super.applyImplicitComponents(components);
        Contents c = components.get(Forge.CONTENTS.get());
        if (c != null) restore(c, Forge.gameTime());
    }

    @Override
    protected void collectImplicitComponents(net.minecraft.core.component.DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        Contents c = small() ? contents(Forge.gameTime()) : null;
        if (c != null) components.set(Forge.CONTENTS.get(), c);
    }

    /** The temperature the heat source under the crucible drives it towards (C). */
    public static double sourceTemperature(Level level, BlockPos below) {
        if (level.getBlockEntity(below) instanceof HearthBlockEntity h) return h.temperature();
        return sourceTemperature(level.getBlockState(below));
    }

    public static double sourceTemperature(BlockState below) {
        if (below.is(Blocks.LAVA)) return 1120;
        if (below.is(Blocks.SOUL_FIRE)) return 850;
        if (below.is(Blocks.FIRE)) return 800;
        if (below.is(Blocks.SOUL_CAMPFIRE) && below.getValue(CampfireBlock.LIT)) return 800;
        if (below.is(Blocks.CAMPFIRE) && below.getValue(CampfireBlock.LIT)) return 750;
        if (below.is(Blocks.MAGMA_BLOCK)) return 550;
        return Heat.AIR;
    }

    /** Heat above which coal floating on the melt smoulders. */
    static final double COAL_SMOKES = 500;

    public static void serverTick(Level level, BlockPos pos, BlockState state, CrucibleBlockEntity be) {
        if (++be.tick % 5 != 0) return;
        double target = sourceTemperature(level, pos.below());
        double tau = (target > be.temperature ? (be.small() ? 8 : 15) : coolingSeconds(be.metalNuggets())) * 20 / 5.0; // in 5-tick steps
        be.temperature = target + (be.temperature - target) * Math.exp(-1 / tau);
        // melt what is hot enough
        if (be.meltStep() > 0) level.playSound(null, pos, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 0.6f, 0.9f + level.getRandom().nextFloat() * 0.2f);
        if (be.tick % 10 == 0) be.absorbTossed((ServerLevel) level);
        if (be.tick % 20 == 0) be.chemistry(level, pos);
        if (be.poolState() == PoolState.MOLTEN && level.getRandom().nextInt(8) == 0) {
            ((ServerLevel) level).sendParticles(ParticleTypes.LAVA, pos.getX() + 0.5, pos.getY() + 0.8, pos.getZ() + 0.5, 1, 0.15, 0, 0.15, 0);
        }
        // coal on the melt burns off with a yellowish smoke
        if (be.temperature > COAL_SMOKES && be.carbon > 0 && CoalSmoke.share(be.carbon, be.carbonSulfur) >= CoalSmoke.SHOWS && level.getRandom().nextInt(6) == 0)
            CoalSmoke.puff((ServerLevel) level, pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5, 1, 0.15);
        be.updateState(state);
        // the client draws the glow from the temperature, so it is sent each time the heat crosses a 25 C step; a crucible at rest sends and saves nothing
        if (be.dirty || Math.floor(be.temperature / 25) != Math.floor(be.sentTemperature / 25)) {
            be.dirty = false;
            be.sentTemperature = be.temperature;
            be.setChanged();
            level.sendBlockUpdated(pos, state, level.getBlockState(pos), 2);
        }
    }

    /** Pulls in metal items tossed into the crucible (one item at a time from a stack). */
    void absorbTossed(ServerLevel level) {
        AABB inside = new AABB(worldPosition).deflate(0.15, 0, 0.15).move(0, 0.1, 0);
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, inside)) {
            ItemStack s = e.getItem();
            while (!s.isEmpty()) {
                var charge = chargeOf(s);
                if (charge.isEmpty() || !accept(charge.get())) break;
                s.shrink(1);
                level.playSound(null, worldPosition, poolState() == PoolState.MOLTEN ? SoundEvents.LAVA_EXTINGUISH : SoundEvents.STONE_HIT,
                        SoundSource.BLOCKS, 0.4f, 1.4f);
            }
            if (s.isEmpty()) e.discard();
            else {
                // what the pot won't take is tipped back out behind it, so it can't lie in wait and slip in later
                e.setItem(s);
                Direction back = getBlockState().getValue(CrucibleBlock.FACING).getOpposite();
                e.setPos(worldPosition.getX() + 0.5 + 0.8 * back.getStepX(), worldPosition.getY() + 0.9, worldPosition.getZ() + 0.5 + 0.8 * back.getStepZ());
                e.setDeltaMovement(0.1 * back.getStepX(), 0.15, 0.1 * back.getStepZ());
            }
        }
    }

    void updateState(BlockState state) {
        int fill = (metalNuggets() + 8) / 9;
        CrucibleBlock.Content content = metalNuggets() == 0 ? CrucibleBlock.Content.EMPTY
                : poolState() == PoolState.MOLTEN ? CrucibleBlock.Content.MOLTEN : CrucibleBlock.Content.SOLID;
        BlockState next = state.setValue(CrucibleBlock.FILL, Math.min(9, fill)).setValue(CrucibleBlock.CONTENT, content)
                .setValue(CrucibleBlock.HEAT, Heat.level(temperature));
        if (next != state && level != null) level.setBlock(worldPosition, next, 3);
    }

    void changed() {
        dirty = true;
        setChanged();
    }

    /** How much of a mushy pool is still solid, 0 to 1. */
    double solidShare() {
        double[] r = poolRange();
        return poolState() != PoolState.MUSHY ? 0 : Math.max(0, Math.min(1, (r[1] - temperature) / Math.max(1, r[1] - r[0])));
    }

    public Component status() {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.ROOT, "%s, %.0f C (%s): ", small() ? "Small crucible" : "Crucible", temperature, Heat.describe(temperature)));
        int metal = metalNuggets();
        if (metal == 0) sb.append("empty");
        else sb.append(String.format(Locale.ROOT, "%s of %d ingots", ingots(metal), capacity() / 9));
        if (poolNuggets() > 0) {
            Metal m = poolMetal();
            double[] r = poolRange();
            sb.append(". ").append(switch (poolState()) {
                case MOLTEN -> "Molten";
                case MUSHY -> String.format(Locale.ROOT, "Partly solid (%.0f%%), fully molten at %.0f C", 100 * solidShare(), r[1]);
                case FROZEN -> String.format(Locale.ROOT, "Solid, melts from %.0f C", r[0]);
                case EMPTY -> "";
            }).append(": ").append(m.describe());
        }
        String stalled = level == null ? null : stalled("crucible", Math.max(temperature, sourceTemperature(level, worldPosition.below())));
        if (stalled != null) sb.append(". ").append(stalled);
        else if (!pieces.isEmpty()) sb.append(String.format(Locale.ROOT, ". %d piece%s not melted yet", pieces.size(), pieces.size() == 1 ? "" : "s"));
        if (carbon > 0.005) sb.append(". Unmelted carbon on the surface");
        if (dross > 0) sb.append(String.format(Locale.ROOT, ". Dross crust: %d", dross));
        return Component.literal(sb.toString());
    }

    public static String ingots(int nuggets) {
        return nuggets % 9 == 0 ? String.valueOf(nuggets / 9) : String.format(Locale.ROOT, "%.1f", nuggets / 9.0);
    }

    /** Mould at the front of the crucible (same level or one down), if any. */
    MouldBlockEntity mouldInFront(Direction facing) {
        BlockPos front = worldPosition.relative(facing);
        if (level.getBlockEntity(front) instanceof MouldBlockEntity m) return m;
        if (level.getBlockEntity(front.below()) instanceof MouldBlockEntity m) return m;
        return null;
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (small()) return; // its contents go with it, on the item
        if (level != null) for (ItemStack s : contentsAsItems()) Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, s);
    }

    public int clientColour() {
        return clientColour;
    }
}
