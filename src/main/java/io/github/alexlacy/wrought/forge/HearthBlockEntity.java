package io.github.alexlacy.wrought.forge;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * The hearth's fire. Fuel is counted in seconds of idle burning; the blast (0 to 1) from a bellows decays over several
 * seconds, raises the fire's temperature from about 850 C towards 1,600 C and burns fuel up to three times as fast.
 * The firebox heats quickly (8 s) and cools slowly (30 s), so a hot forge stays useful for a little while after the
 * fuel runs out.
 */
public class HearthBlockEntity extends BlockEntity {
    public static final double IDLE = 850, FULL_BLAST = 1600;
    /** Seconds of idle burning it can hold: 16 pieces of charcoal. */
    public static final int MAX_FUEL = 16 * 80;
    /**
     * Blast one bellows stroke adds, and how fast it dies down (time constant, seconds). A torch clock with 4, 6, 8 or
     * 10 repeaters at full delay holds the fire at about 1,410 / 1,240 / 1,160 / 1,100 C; fewer drive it near full blast.
     */
    public static final double STROKE = 0.3, BLAST_TAU = 8;

    double fuel;
    /** Of the fuel, the seconds that are coal: it smokes yellow. */
    double coal;
    boolean lit;
    double blast;
    double temperature = Heat.AIR;
    private int tick;

    public HearthBlockEntity(BlockPos pos, BlockState state) {
        super(Forge.HEARTH_BE.get(), pos, state);
    }

    /** Idle burn time of a fuel item, in seconds (a furnace's eight items per charcoal), or 0 if the hearth doesn't burn it. */
    public static int fuelSeconds(ItemStack s) {
        if (s.is(Items.CHARCOAL) || s.is(Items.COAL)) return 80;
        if (s.is(Items.COAL_BLOCK)) return 720;
        if (s.is(Forge.CHARCOAL_PIECE.get()) || s.is(Forge.COAL_PIECE.get())) return 9;
        return 0;
    }

    /** Coal (and coal pieces and blocks), as opposed to charcoal. */
    public static boolean isCoal(ItemStack s) {
        return s.is(Items.COAL) || s.is(Items.COAL_BLOCK) || s.is(Forge.COAL_PIECE.get());
    }

    public boolean addFuel(int seconds) {
        return addFuel(seconds, false);
    }

    public boolean addFuel(int seconds, boolean isCoal) {
        if (fuel + seconds > MAX_FUEL) return false;
        fuel += seconds;
        if (isCoal) coal += seconds;
        setChanged();
        return true;
    }

    public boolean light() {
        if (lit || fuel <= 0) return false;
        lit = true;
        setChanged();
        return true;
    }

    /** Share of the fuel that is coal. */
    public double coalShare() {
        return fuel <= 0 ? 0 : Math.min(1, coal / fuel);
    }

    public boolean lit() {
        return lit;
    }

    public double temperature() {
        return temperature;
    }

    public double blast() {
        return lit ? blast : 0;
    }

    /** One stroke of a bellows. */
    public void pump() {
        blast = Math.min(1, blast + STROKE);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, HearthBlockEntity be) {
        if (++be.tick % 5 != 0) return;
        double dt = 0.25;
        be.blast *= Math.exp(-dt / BLAST_TAU);
        if (be.blast < 0.01) be.blast = 0;
        double target = Heat.AIR;
        if (be.lit) {
            double was = be.fuel;
            be.fuel -= dt * (1 + 2 * be.blast);
            be.coal = be.fuel > 0 ? be.coal * be.fuel / was : 0; // coal and charcoal burn down together
            if (be.fuel <= 0) {
                be.fuel = 0;
                be.lit = false;
                level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.4f, 0.8f);
            } else target = IDLE + (FULL_BLAST - IDLE) * be.blast;
        }
        // a cold, dead hearth has nothing left to change: it must not mark its chunk for saving four times a second
        boolean idle = !be.lit && be.blast == 0 && Math.abs(be.temperature - target) < 0.05;
        double tau = target > be.temperature ? 8 : 30;
        be.temperature = idle ? target : target + (be.temperature - target) * Math.exp(-dt / tau);
        if (be.lit && level instanceof ServerLevel sl) {
            var rnd = level.getRandom();
            double x = pos.getX() + 0.5, y = pos.getY() + 1.02, z = pos.getZ() + 0.5;
            boolean covered = !level.getBlockState(pos.above()).isAir();
            if (!covered && rnd.nextInt(3) == 0) sl.sendParticles(ParticleTypes.FLAME, x, y, z, 1 + (int) (3 * be.blast), 0.2, 0.05, 0.2, 0.01);
            if (!covered && rnd.nextInt(6) == 0) sl.sendParticles(ParticleTypes.SMOKE, x, y + 0.2, z, 1, 0.15, 0.1, 0.15, 0.01);
            if (!covered && be.coalShare() >= CoalSmoke.SHOWS && rnd.nextInt(4) == 0) CoalSmoke.puff(sl, x, y + 0.2, z, 1, 0.2);
            if (be.blast > 0.4 && rnd.nextInt(4) == 0) sl.sendParticles(ParticleTypes.LAVA, x, y, z, 1, 0.25, 0, 0.25, 0);
            if (be.tick % 40 == 0) level.playSound(null, pos, SoundEvents.BLASTFURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 0.5f + 0.5f * (float) be.blast, 0.8f + 0.4f * (float) be.blast);
        }
        BlockState next = state.setValue(HearthBlock.LIT, be.lit).setValue(HearthBlock.HEAT, Heat.level(be.temperature));
        if (next != state) level.setBlock(pos, next, 3);
        if (!idle) be.setChanged();
    }

    public Component status() {
        if (!lit) return Component.literal((fuel > 0 ? "Hearth is not lit" : "Hearth is out of fuel")
                + (temperature >= Heat.COLD ? String.format(Locale.ROOT, " (%.0f C)", temperature) : ""));
        String fuelLeft = ". Fuel for about " + time(fuel / (1 + 2 * blast()));
        if (blast <= 0.15) return Component.literal(String.format(Locale.ROOT, "Hearth is at idle heat (%.0f C)", temperature) + fuelLeft);
        return Component.literal(String.format(Locale.ROOT, "Hearth, %.0f C (%s)", temperature, Heat.describe(temperature)) + fuelLeft);
    }

    private static String time(double seconds) {
        return seconds >= 90 ? String.format(Locale.ROOT, "%.0f min", seconds / 60) : String.format(Locale.ROOT, "%.0f s", seconds);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        fuel = in.read("fuel", Codec.DOUBLE).orElse(0.0);
        coal = in.read("coal", Codec.DOUBLE).orElse(0.0);
        lit = in.getBooleanOr("lit", false);
        blast = in.read("blast", Codec.DOUBLE).orElse(0.0);
        temperature = in.read("temperature", Codec.DOUBLE).orElse(Heat.AIR);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.store("fuel", Codec.DOUBLE, fuel);
        out.store("coal", Codec.DOUBLE, coal);
        out.putBoolean("lit", lit);
        out.store("blast", Codec.DOUBLE, blast);
        out.store("temperature", Codec.DOUBLE, temperature);
    }
}
