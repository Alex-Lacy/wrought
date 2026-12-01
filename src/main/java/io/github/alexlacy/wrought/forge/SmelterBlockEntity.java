package io.github.alexlacy.wrought.forge;

import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;

/**
 * The smelter: a shaft furnace built of fire bricks, two blocks square. This block is its base corner, with the taps on
 * its front and a tuyere for a bellows in its side; the rest of the base and one to five layers of shaft above it are
 * fire bricks. Ore and charcoal are tossed in at the top, the fuel burns in the shaft itself, and a bellows drives it.
 *
 * <ul>
 *   <li>Each layer of shaft holds 16 ingots and makes it run hotter: about 1,100 C at full blast with one layer,
 *       1,200 with two, 1,400 with four and 1,550 with five. Without a bellows it only idles (700 to 900 C).</li>
 *   <li>Raw ore gives all its metal here (a crucible traps two thirds of it in the dross), and the draft carries the
 *       ore's sulfur off as fumes. With no open sky above the top the fumes gather and poison whoever is near.</li>
 *   <li>The metal sits in the fuel, so iron takes up all the carbon it can hold and runs out as cast iron, to be fined
 *       down to steel in a crucible.</li>
 *   <li>Two taps, each with a clay plug: the upper runs the slag off onto the ground, the lower runs the metal into the
 *       crucible or mould in front of it. Slag not tapped off first partly follows the metal. With nothing in front the
 *       metal runs out on the ground.</li>
 * </ul>
 */
public class SmelterBlockEntity extends MeltBlockEntity {
    public static final int MAX_HEIGHT = 5;
    /** Nuggets of metal and slag one layer of shaft holds (16 ingots). */
    public static final int LAYER = 144;
    /** Pieces of charcoal one layer of shaft holds. */
    public static final int FUEL_LAYER = 16;
    /** Temperature at full blast by shaft height (C). */
    private static final double[] FULL_BLAST = {0, 1100, 1200, 1300, 1400, 1550};
    /** Nuggets through the open tap per quarter second. */
    private static final int FLOW = 3;

    int height;
    /** Which side of this block the rest of the shaft stands on (clockwise or anticlockwise of its facing), once found. */
    private Direction side;
    boolean lit;
    double blast;
    boolean open;
    /** The upper tap, and the slag that has run out of it since it was opened. */
    boolean slagOpen;
    private int slagRun;
    private int tick;
    private boolean dirty;
    /** Slag carried along by the running metal, and metal run out on the ground, not yet a whole piece. */
    private double slagCarry;
    private int spilled;
    private Metal spilledMetal;

    public SmelterBlockEntity(BlockPos pos, BlockState state) {
        super(Forge.SMELTER_BE.get(), pos, state);
    }

    @Override
    public int capacity() {
        return LAYER * height;
    }

    @Override
    boolean carbonIsFuel() {
        return true;
    }

    @Override
    double maxCarbon() {
        return FUEL_LAYER * height;
    }

    @Override
    public Optional<MetalSources.Charge> chargeOf(ItemStack s) {
        return MetalSources.smelted(s);
    }

    @Override
    void changed() {
        dirty = true;
        setChanged();
    }

    // ----- the shaft -----

    /** Finds the shaft: the three fire bricks completing this block's square, and the layers of four above. */
    void survey() {
        Direction facing = getBlockState().getValue(SmelterBlock.FACING);
        int best = 0;
        Direction bestSide = null;
        for (Direction s : new Direction[]{facing.getClockWise(), facing.getCounterClockWise()}) {
            int h = shaft(s, facing.getOpposite());
            if (h > best) {
                best = h;
                bestSide = s;
            }
        }
        if (best != height || bestSide != side) {
            height = best;
            side = bestSide;
            changed();
        }
    }

    private int shaft(Direction s, Direction back) {
        BlockPos p = worldPosition;
        if (!brick(p.relative(s)) || !brick(p.relative(back)) || !brick(p.relative(s).relative(back))) return 0;
        int h = 0;
        while (h < MAX_HEIGHT) {
            BlockPos q = p.above(h + 1);
            if (!brick(q) || !brick(q.relative(s)) || !brick(q.relative(back)) || !brick(q.relative(s).relative(back))) break;
            h++;
        }
        return h;
    }

    private boolean brick(BlockPos p) {
        return level.getBlockState(p).is(Forge.FIRE_BRICKS.get());
    }

    /** The middle of the shaft's open top. */
    private double[] top() {
        Direction back = getBlockState().getValue(SmelterBlock.FACING).getOpposite();
        Direction s = side == null ? back.getClockWise() : side;
        return new double[]{worldPosition.getX() + 0.5 + 0.5 * (s.getStepX() + back.getStepX()), worldPosition.getY() + height + 1,
                worldPosition.getZ() + 0.5 + 0.5 * (s.getStepZ() + back.getStepZ())};
    }

    // ----- running it -----

    public boolean light() {
        if (lit || carbon <= 0 || height == 0) return false;
        lit = true;
        changed();
        return true;
    }

    /** One stroke of a bellows at the tuyere. */
    public void pump() {
        blast = Math.min(1, blast + 0.3);
    }

    /** Pieces of charcoal burned per second: more for a bigger shaft and a harder blast. */
    double burnRate() {
        return (1 + 2 * blast) * (0.5 + 0.5 * height) / 80;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, SmelterBlockEntity be) {
        if (++be.tick % 5 != 0) return;
        ServerLevel sl = (ServerLevel) level;
        double dt = 0.25;
        if (be.tick % 20 == 0 || be.tick == 5) be.survey();
        be.blast *= Math.exp(-dt / 4);
        if (be.blast < 0.01) be.blast = 0;
        double target = Heat.AIR;
        if (be.lit) {
            double burn = Math.min(be.carbon, dt * be.burnRate());
            if (be.carbon > 0) be.carbonSulfur *= (be.carbon - burn) / be.carbon; // its sulfur goes up the shaft with the smoke
            be.carbon -= burn;
            if (be.carbon <= 1e-6 || be.height == 0) {
                if (be.carbon <= 1e-6) be.carbon = 0;
                be.lit = false;
                level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5f, 0.7f);
            } else {
                double idle = 650 + 50 * be.height;
                target = idle + (FULL_BLAST[be.height] - idle) * be.blast;
            }
            be.setChanged();
        }
        // a big furnace is slow to come up to heat and, full of brick, slow to lose it
        double tau = target > be.temperature ? 12 + 4 * be.height : 90;
        be.temperature = target + (be.temperature - target) * Math.exp(-dt / tau);
        if (be.meltStep() > 0) level.playSound(null, pos, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 0.6f, 0.8f);
        if (be.tick % 10 == 0 && be.height > 0) be.absorbTossed(sl);
        if (be.tick % 20 == 0) be.chemistry(level, pos);
        if (be.slagOpen) be.runSlag(sl, state);
        if (be.open) be.run(sl, state);
        if (be.lit) be.effects(sl);
        BlockState next = state.setValue(SmelterBlock.LIT, be.lit).setValue(SmelterBlock.OPEN, be.open).setValue(SmelterBlock.SLAG, be.slagOpen).setValue(SmelterBlock.HEAT, Heat.level(be.temperature));
        if (next != state) level.setBlock(pos, next, 3);
        if (be.dirty) {
            be.dirty = false;
            be.setChanged();
        }
    }

    /** Pulls in what has been tossed onto the top of the shaft. */
    private void absorbTossed(ServerLevel level) {
        double[] t = top();
        AABB mouth = new AABB(t[0] - 1, t[1] - 0.1, t[2] - 1, t[0] + 1, t[1] + 0.6, t[2] + 1);
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, mouth)) {
            ItemStack s = e.getItem();
            boolean took = false;
            while (!s.isEmpty()) {
                var charge = chargeOf(s);
                if (charge.isEmpty() || !accept(charge.get())) break;
                s.shrink(1);
                took = true;
            }
            if (took) {
                level.playSound(null, e.blockPosition(), lit ? SoundEvents.LAVA_EXTINGUISH : SoundEvents.STONE_HIT, SoundSource.BLOCKS, 0.4f, 1.1f);
                if (lit) level.sendParticles(ParticleTypes.LAVA, e.getX(), t[1] + 0.1, e.getZ(), 2, 0.1, 0, 0.1, 0);
            }
            if (s.isEmpty()) e.discard();
            else e.setItem(s);
        }
    }

    /** The tap is open: molten metal runs out of it, into whatever is in front. */
    private void run(ServerLevel level, BlockState state) {
        if (poolState() != PoolState.MOLTEN) {
            finishSpill(level, state);
            return;
        }
        Direction facing = state.getValue(SmelterBlock.FACING);
        BlockPos front = worldPosition.relative(facing);
        MeltBlockEntity pot = null;
        MouldBlockEntity mould = null;
        for (BlockPos p : new BlockPos[]{front, front.below()}) {
            if (pot == null && mould == null && level.getBlockEntity(p) instanceof MeltBlockEntity m && m != this) pot = m;
            if (pot == null && mould == null && level.getBlockEntity(p) instanceof MouldBlockEntity m) mould = m;
        }
        int room = pot != null ? pot.space() : mould != null ? mould.space() : FLOW;
        if (room <= 0) { // full: the metal backs up to the tap, and the plug goes back in
            setTap(false);
            return;
        }
        int n = Math.min(Math.min(FLOW, poolNuggets()), room);
        // slag still in the furnace partly follows the metal out
        double carried = dross <= 0 ? 0 : 0.5 * n * dross / (poolNuggets() + dross);
        float inclusions = poolInclusions;
        double x = front.getX() + 0.5 - 0.35 * facing.getStepX(), z = front.getZ() + 0.5 - 0.35 * facing.getStepZ();
        Metal metal = takePool(n);
        slagCarry += carried;
        int slag = Math.min((int) slagCarry, dross);
        slagCarry -= slag;
        dross -= slag;
        if (pot != null) {
            pot.receiveMolten(metal.composition(), n, temperature, inclusions);
            pot.dross += Math.min(slag, pot.space());
            pot.changed();
        } else if (mould != null) {
            mould.receive(metal.composition(), n, temperature, (float) (inclusions + DROSS_INCLUSION * slag / n));
        } else {
            spilled += n;
            spilledMetal = metal.withInclusions((float) (inclusions + DROSS_INCLUSION * slag / n));
            if (spilled >= 9) finishSpill(level, state);
        }
        level.sendParticles(ParticleTypes.LAVA, x, worldPosition.getY() + 0.3, z, 2, 0.05, 0.05, 0.05, 0);
        level.sendParticles(ParticleTypes.FALLING_LAVA, x, worldPosition.getY() + 0.25, z, 3, 0.03, 0.05, 0.03, 0);
        if (tick % 20 == 0) level.playSound(null, front, SoundEvents.LAVA_AMBIENT, SoundSource.BLOCKS, 0.7f, 1.3f);
        if (poolNuggets() == 0) finishSpill(level, state);
    }

    /** Drops what has run out on the ground as a cake. */
    private void finishSpill(ServerLevel level, BlockState state) {
        if (spilled <= 0 || spilledMetal == null) return;
        BlockPos front = worldPosition.relative(state.getValue(SmelterBlock.FACING));
        Containers.dropItemStack(level, front.getX() + 0.5, front.getY() + 0.2, front.getZ() + 0.5, Forge.cake(spilledMetal, spilled, temperature, level.getGameTime()));
        level.playSound(null, front, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.5f, 0.9f);
        spilled = 0;
        spilledMetal = null;
    }

    /** Opens the tap or puts the clay plug back. */
    void setTap(boolean nowOpen) {
        if (open == nowOpen) return;
        open = nowOpen;
        if (!open && level instanceof ServerLevel sl) finishSpill(sl, getBlockState());
        if (level != null) level.playSound(null, worldPosition, open ? SoundEvents.DECORATED_POT_INSERT_FAIL : SoundEvents.MUD_PLACE, SoundSource.BLOCKS, 0.9f, open ? 0.7f : 0.9f);
        changed();
    }

    /** Opens the slag tap or plugs it again. */
    void setSlagTap(boolean nowOpen) {
        if (slagOpen == nowOpen) return;
        slagOpen = nowOpen;
        if (!slagOpen) dropSlag();
        if (level != null) level.playSound(null, worldPosition, slagOpen ? SoundEvents.DECORATED_POT_INSERT_FAIL : SoundEvents.MUD_PLACE, SoundSource.BLOCKS, 0.9f, slagOpen ? 0.9f : 1.1f);
        changed();
    }

    /** The slag tap is open: slag runs out of it, and it is plugged again once the slag is gone. */
    private void runSlag(ServerLevel level, BlockState state) {
        int n = Math.min(FLOW, dross);
        dross -= n;
        slagRun += n;
        if (n > 0) {
            Direction facing = state.getValue(SmelterBlock.FACING);
            level.sendParticles(ParticleTypes.FALLING_LAVA, worldPosition.getX() + 0.5 + 0.55 * facing.getStepX(), worldPosition.getY() + 0.75,
                    worldPosition.getZ() + 0.5 + 0.55 * facing.getStepZ(), 2, 0.05, 0.02, 0.05, 0);
            changed();
        }
        if (dross == 0) setSlagTap(false);
    }

    /** What has run out of the slag tap cools into slag on the ground in front. */
    private void dropSlag() {
        if (slagRun <= 0 || level == null) return;
        BlockPos front = worldPosition.relative(getBlockState().getValue(SmelterBlock.FACING));
        for (ItemStack s : slagFrom(slagRun)) Containers.dropItemStack(level, front.getX() + 0.5, front.getY() + 0.2, front.getZ() + 0.5, s);
        level.playSound(null, front, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.4f, 0.7f);
        slagRun = 0;
    }

    /** Fire and smoke out of the top; fumes, where they can't get away. */
    private void effects(ServerLevel level) {
        double[] t = top();
        var rnd = level.getRandom();
        BlockPos above = BlockPos.containing(t[0] - 0.5, t[1] + 0.5, t[2] - 0.5);
        boolean vented = level.canSeeSky(above) || level.canSeeSky(above.east()) || level.canSeeSky(above.south()) || level.canSeeSky(above.east().south());
        if (rnd.nextInt(2) == 0) level.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, t[0], t[1] + 0.2, t[2], 0, (rnd.nextDouble() - 0.5) * 0.02, 1, (rnd.nextDouble() - 0.5) * 0.02, 0.06 + 0.04 * blast);
        if (blast > 0.15) level.sendParticles(ParticleTypes.FLAME, t[0], t[1] + 0.1, t[2], 2 + (int) (6 * blast), 0.3, 0.15, 0.3, 0.02);
        if (blast > 0.5 && rnd.nextInt(3) == 0) level.sendParticles(ParticleTypes.LAVA, t[0], t[1] + 0.1, t[2], 1, 0.3, 0, 0.3, 0);
        if (tick % 40 == 0) level.playSound(null, worldPosition, SoundEvents.BLASTFURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 0.7f + 0.6f * (float) blast, 0.6f + 0.3f * (float) blast);
        if (!vented && tick % 40 == 0) {
            level.sendParticles(ParticleTypes.LARGE_SMOKE, t[0], worldPosition.getY() + 1.2, t[2], 12, 1.8, 0.8, 1.8, 0.01);
            for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, new AABB(worldPosition).inflate(6, 4, 6).expandTowards(0, height, 0))) {
                if (p.isCreative() || p.isSpectator()) continue;
                p.addEffect(new MobEffectInstance(MobEffects.POISON, 100, 0));
                Forge.say(p, Component.literal("The smelter's fumes have nowhere to go: open its top to the sky"), true);
            }
        }
    }

    // ----- what the player reads and gets back -----

    public Component status() {
        if (height == 0) return Component.literal("Smelter: not built yet. It is one corner of a two-by-two base of fire bricks (taps facing out), with one to five "
                + "two-by-two layers of fire bricks on top");
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.ROOT, "Smelter, %d high, %.0f C (%s), ", height, temperature, Heat.describe(temperature)));
        sb.append(lit ? (blast > 0.6 ? "roaring" : blast > 0.15 ? "blown up" : "burning, wants a bellows") : carbon > 0 ? "laid but not lit (use flint and steel)" : "no fuel");
        sb.append(String.format(Locale.ROOT, ". Fuel: %.1f of %d charcoal", carbon, FUEL_LAYER * height));
        if (lit) sb.append(String.format(Locale.ROOT, " (about %.0f min at this rate)", carbon / burnRate() / 60));
        int metal = metalNuggets();
        sb.append(String.format(Locale.ROOT, ". Charge: %s of %d ingots", metal == 0 ? "none" : CrucibleBlockEntity.ingots(metal), capacity() / 9));
        if (poolNuggets() > 0) {
            double[] r = poolRange();
            sb.append(". ").append(switch (poolState()) {
                case MOLTEN -> "Molten";
                case MUSHY -> String.format(Locale.ROOT, "Mushy, fully molten at %.0f C", r[1]);
                case FROZEN -> String.format(Locale.ROOT, "Set solid, melts from %.0f C", r[0]);
                case EMPTY -> "";
            }).append(": ").append(poolMetal().describe());
        }
        if (!pieces.isEmpty()) sb.append(String.format(Locale.ROOT, ". %d piece%s not melted yet", pieces.size(), pieces.size() == 1 ? "" : "s"));
        if (dross > 0) sb.append(String.format(Locale.ROOT, ". Slag: %d (tap it off before the metal)", dross));
        sb.append(slagOpen ? ". Slag tap open" : ". Slag tap plugged").append(open ? ", metal tap open" : ", metal tap plugged")
                .append(" (sneak-use the upper or lower half to open or plug)");
        return Component.literal(sb.toString());
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level == null) return;
        dropSlag();
        finishSpill((ServerLevel) level, state);
        for (ItemStack s : contentsAsItems()) Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, s);
        if (!lit && carbon >= 1) Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                new ItemStack(Items.CHARCOAL, (int) Math.min(64, Math.floor(carbon)))); // coal comes back coked, never the other way
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        height = in.getIntOr("height", 0);
        lit = in.getBooleanOr("lit", false);
        open = in.getBooleanOr("open", false);
        slagOpen = in.getBooleanOr("slag_open", false);
        slagRun = in.getIntOr("slag_run", 0);
        blast = in.read("blast", com.mojang.serialization.Codec.DOUBLE).orElse(0.0);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("height", height);
        out.putBoolean("lit", lit);
        out.putBoolean("open", open);
        out.putBoolean("slag_open", slagOpen);
        out.putInt("slag_run", slagRun);
        out.store("blast", com.mojang.serialization.Codec.DOUBLE, blast);
    }
}
