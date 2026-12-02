package io.github.alexlacy.wrought.forge;

import com.mojang.serialization.Codec;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * A sandstone mould with metal in it: what was poured, how much, how hot. The metal cools in the stone (a time
 * constant of 10 s for a small casting, longer for a big one) and sets once below its solidus; then an empty hand
 * lifts the casting out, still hot. A full mould gives its head or ingot, a short pour a cake. Every casting wears
 * the mould; after {@link #LIFE} it cracks.
 *
 * <p>The two halves of a big mould are one cavity. The left half holds the metal for both (it is the {@link #master});
 * everything asked of the right half is answered by the left. Twice a crucible's worth has to arrive before the first
 * of it sets, or the casting carries a cold shut: pour from two crucibles at once, or run it from a smelter's tap.
 */
public class MouldBlockEntity extends BlockEntity {
    /** Pours a mould takes before it cracks. */
    public static final int LIFE = 16;

    Map<String, Double> composition = new LinkedHashMap<>();
    int nuggets;
    float inclusions;
    double temperature = Heat.AIR;
    int pours;
    private double[] range;
    private int tick;

    public MouldBlockEntity(BlockPos pos, BlockState state) {
        super(Forge.MOULD_BE.get(), pos, state);
    }

    public MouldShape shape() {
        return ((MouldBlock) getBlockState().getBlock()).shape();
    }

    public MouldBlock.Side side() {
        return ((MouldBlock) getBlockState().getBlock()).side();
    }

    /** The other half of a two-block mould, if it is in place: same shape, same facing, on the correct side. */
    public @org.jspecify.annotations.Nullable MouldBlockEntity partner() {
        MouldBlock.Side side = side();
        if (side == MouldBlock.Side.WHOLE || level == null) return null;
        var facing = getBlockState().getValue(MouldBlock.FACING);
        BlockPos there = MouldBlock.partnerPos(worldPosition, facing, side);
        if (!level.isLoaded(there) || !(level.getBlockEntity(there) instanceof MouldBlockEntity other)) return null;
        BlockState state = other.getBlockState();
        return state.getBlock() instanceof MouldBlock b && b.shape() == shape() && b.side() != side && b.side() != MouldBlock.Side.WHOLE
                && state.getValue(MouldBlock.FACING) == facing ? other : null;
    }

    /** The block that holds the metal: the left half of a joined pair, otherwise this one. */
    public MouldBlockEntity master() {
        if (side() != MouldBlock.Side.RIGHT) return this;
        MouldBlockEntity left = partner();
        return left == null ? this : left;
    }

    /** What the cavity holds: the whole shape, or half of it for a half on its own. */
    public int capacity() {
        return side() == MouldBlock.Side.WHOLE || partner() != null ? shape().nuggets : shape().nuggets / 2;
    }

    public int space() {
        MouldBlockEntity m = master();
        return m != this ? m.space() : Math.max(0, capacity() - nuggets);
    }

    double[] range() {
        if (range == null) range = nuggets == 0 ? new double[]{Double.NaN, Double.NaN} : Metal.cast(composition, 0).meltingRange();
        return range;
    }

    public boolean molten() {
        MouldBlockEntity m = master();
        if (m != this) return m.molten();
        return nuggets > 0 && !(temperature < range()[0]);
    }

    /** Takes a pour. Onto metal that has already set, the new pour doesn't fully fuse: a cold shut, a weak seam. */
    void receive(Map<String, Double> comp, int n, double celsius, float incl) {
        MouldBlockEntity m = master();
        if (m != this) {
            m.receive(comp, n, celsius, incl);
            return;
        }
        if (n <= 0) return;
        if (nuggets > 0 && !molten()) incl += 0.15f;
        Map<String, Double> mix = new LinkedHashMap<>();
        for (var e : composition.entrySet()) mix.merge(e.getKey(), e.getValue() * nuggets, Double::sum);
        for (var e : comp.entrySet()) mix.merge(e.getKey(), e.getValue() * n, Double::sum);
        inclusions = (inclusions * nuggets + incl * n) / (nuggets + n);
        temperature = nuggets == 0 ? celsius : (temperature * nuggets + celsius * n) / (nuggets + n);
        nuggets += n;
        composition = Metal.quantise(mix);
        range = null;
        sync();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, MouldBlockEntity be) {
        if (++be.tick % 5 != 0) return;
        MouldBlockEntity other = be.partner();
        if (be.master() != be) { // a right half that has found its left: anything it held runs across into the shared pool
            if (be.nuggets > 0) {
                Map<String, Double> comp = be.composition;
                int n = be.nuggets;
                double celsius = be.temperature;
                float incl = be.inclusions;
                be.clear();
                be.setChanged();
                other.receive(comp, n, celsius, incl);
            }
            return; // the left half shows for both
        }
        MouldBlock.Content content = MouldBlock.Content.EMPTY;
        int heat = 0;
        if (be.nuggets > 0) {
            be.temperature = Heat.cool(be.temperature, 5, coolingTicks(be.nuggets));
            if (Frost.icy(be.composition)) { // antarcticite sets only in the cold, and boils off in the Nether
                be.temperature = Frost.inMould(level, pos, be.temperature);
                if (Double.isNaN(be.temperature)) {
                    Frost.boilMould(level, pos);
                    be.clear();
                    be.sync();
                }
            }
            content = be.nuggets == 0 ? MouldBlock.Content.EMPTY : be.molten() ? MouldBlock.Content.MOLTEN : MouldBlock.Content.SET;
            heat = Heat.level(be.temperature);
        }
        show(level, pos, state, content, heat);
        if (other != null) show(level, other.getBlockPos(), other.getBlockState(), content, heat);
        if (be.nuggets > 0 && be.tick % 20 == 0) be.sync();
    }

    private static void show(Level level, BlockPos pos, BlockState state, MouldBlock.Content content, int heat) {
        BlockState next = state.setValue(MouldBlock.CONTENT, content).setValue(MouldBlock.HEAT, heat);
        if (next != state) level.setBlock(pos, next, 3);
    }

    /** The cooling time constant: 10 s up to a three-ingot casting, then growing as volume over surface does. */
    static double coolingTicks(int nuggets) {
        return 200 * Math.max(1, Math.pow(nuggets / 27.0, 2.0 / 3));
    }

    private void clear() {
        composition = new LinkedHashMap<>();
        nuggets = 0;
        inclusions = 0;
        temperature = Heat.AIR;
        range = null;
    }

    /** Takes the casting out: a head or ingot if full, otherwise a cake; wears the mould. */
    ItemStack takeCasting() {
        Metal m = Metal.cast(composition, inclusions);
        long now = level.getGameTime();
        ItemStack out = nuggets == shape().nuggets ? shape().casting(m, temperature, now) : Forge.cake(m, nuggets, temperature, now);
        clear();
        pours++;
        MouldBlockEntity other = partner();
        if (other != null) {
            other.pours++;
            other.setChanged();
        }
        if (level != null) {
            show(level, worldPosition, getBlockState(), MouldBlock.Content.EMPTY, 0);
            if (other != null) show(level, other.getBlockPos(), other.getBlockState(), MouldBlock.Content.EMPTY, 0);
        }
        sync();
        return out;
    }

    void sync() {
        setChanged();
        if (level == null) return;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        MouldBlockEntity other = partner(); // the other half is tinted from this one's metal: redraw it too
        if (other != null) level.sendBlockUpdated(other.getBlockPos(), other.getBlockState(), other.getBlockState(), 2);
    }

    public Component status() {
        StringBuilder sb = new StringBuilder(shape().label()).append(" mould");
        if (side() != MouldBlock.Side.WHOLE && partner() == null) sb.append(" (one half: it needs the other beside it to cast the shape)");
        if (nuggets == 0) sb.append(", empty");
        else sb.append(String.format(Locale.ROOT, ", %s of %s ingots, %.0f C (%s), %s: %s", CrucibleBlockEntity.ingots(nuggets),
                CrucibleBlockEntity.ingots(capacity()), temperature, Heat.describe(temperature), molten() ? "still molten" : "set",
                Metal.cast(composition, 0).describe()));
        sb.append(String.format(Locale.ROOT, ". Good for %d more pour%s", LIFE - pours, LIFE - pours == 1 ? "" : "s"));
        return Component.literal(sb.toString());
    }

    public int colour() {
        MouldBlockEntity m = master();
        if (m != this) return m.colour();
        return nuggets == 0 ? 0x808080 : Metal.cast(composition, 0).colour();
    }

    public double temperature() {
        MouldBlockEntity m = master();
        return m != this ? m.temperature() : temperature;
    }

    @Override
    protected void applyImplicitComponents(net.minecraft.core.component.DataComponentGetter components) {
        super.applyImplicitComponents(components);
        pours = components.getOrDefault(Forge.POURS.get(), 0);
    }

    @Override
    protected void collectImplicitComponents(net.minecraft.core.component.DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (pours > 0) components.set(Forge.POURS.get(), pours);
    }

    @Override
    public void removeComponentsFromTag(ValueOutput output) {
        output.discard("pours");
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level != null && nuggets > 0)
            Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    Forge.cake(Metal.cast(composition, inclusions), nuggets, temperature, level.getGameTime()));
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        composition = new LinkedHashMap<>(in.read("composition", Codec.unboundedMap(Codec.STRING, Codec.DOUBLE)).orElse(Map.of()));
        nuggets = in.getIntOr("nuggets", 0);
        inclusions = in.read("inclusions", Codec.FLOAT).orElse(0f);
        temperature = in.read("temperature", Codec.DOUBLE).orElse(Heat.AIR);
        pours = in.getIntOr("pours", 0);
        range = null;
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.store("composition", Codec.unboundedMap(Codec.STRING, Codec.DOUBLE), Map.copyOf(composition));
        out.putInt("nuggets", nuggets);
        out.store("inclusions", Codec.FLOAT, inclusions);
        out.store("temperature", Codec.DOUBLE, temperature);
        out.putInt("pours", pours);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }
}
