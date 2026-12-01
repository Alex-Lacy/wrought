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
 * constant of 10 s) and sets once below its solidus; then an empty hand lifts the casting out, still hot. A full
 * mould gives its head or ingot, a short pour a cake. Every casting wears the mould; after {@link #LIFE} it cracks.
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

    public int space() {
        return shape().nuggets - nuggets;
    }

    double[] range() {
        if (range == null) range = nuggets == 0 ? new double[]{Double.NaN, Double.NaN} : Metal.cast(composition, 0).meltingRange();
        return range;
    }

    public boolean molten() {
        return nuggets > 0 && !(temperature < range()[0]);
    }

    /** Takes a pour. Onto metal that has already set, the new pour doesn't fully fuse: a cold shut, a weak seam. */
    void receive(Map<String, Double> comp, int n, double celsius, float incl) {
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
        if (++be.tick % 5 != 0 || be.nuggets == 0) return;
        be.temperature = Heat.cool(be.temperature, 5, 10 * 20);
        MouldBlock.Content content = be.molten() ? MouldBlock.Content.MOLTEN : MouldBlock.Content.SET;
        BlockState next = state.setValue(MouldBlock.CONTENT, content).setValue(MouldBlock.HEAT, Heat.level(be.temperature));
        if (next != state) level.setBlock(pos, next, 3);
        if (be.tick % 20 == 0) be.sync();
    }

    /** Takes the casting out: a head or ingot if full, otherwise a cake; wears the mould. */
    ItemStack takeCasting() {
        Metal m = Metal.cast(composition, inclusions);
        long now = level.getGameTime();
        ItemStack out = nuggets == shape().nuggets ? shape().casting(m, temperature, now) : Forge.cake(m, nuggets, temperature, now);
        composition = new LinkedHashMap<>();
        nuggets = 0;
        inclusions = 0;
        temperature = Heat.AIR;
        range = null;
        pours++;
        if (level != null) level.setBlock(worldPosition, getBlockState().setValue(MouldBlock.CONTENT, MouldBlock.Content.EMPTY).setValue(MouldBlock.HEAT, 0), 3);
        sync();
        return out;
    }

    void sync() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    public Component status() {
        StringBuilder sb = new StringBuilder(shape().label()).append(" mould");
        if (nuggets == 0) sb.append(", empty");
        else sb.append(String.format(Locale.ROOT, ", %s of %s ingots, %.0f C (%s), %s: %s", CrucibleBlockEntity.ingots(nuggets),
                CrucibleBlockEntity.ingots(shape().nuggets), temperature, Heat.describe(temperature), molten() ? "still molten" : "set",
                Metal.cast(composition, 0).describe()));
        sb.append(String.format(Locale.ROOT, ". Good for %d more pour%s", LIFE - pours, LIFE - pours == 1 ? "" : "s"));
        return Component.literal(sb.toString());
    }

    public int colour() {
        return nuggets == 0 ? 0x808080 : Metal.cast(composition, 0).colour();
    }

    public double temperature() {
        return temperature;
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
