package io.github.alexlacy.wrought.forge;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;

/**
 * The block crucible: up to 9 ingots of metal over a heat source. Things tossed in sit as solid pieces until the
 * crucible is hotter than each piece's own melting point, then join the molten pool, whose composition is the sum of
 * everything melted. The pool pours once it is fully molten (above its liquidus); between solidus and liquidus it is
 * mushy, and off the heat it freezes into a cake that melts again when reheated. Dross (rock from raw ore, slag)
 * floats as a crust: skim it with a shovel, or some of it ends up in the casting as inclusions.
 *
 * <p>Heat: the crucible's temperature moves towards its heat source's (fire about 800 C, lava about 1,120 C) with a
 * time constant of 15 s heating and 25 s cooling. The phase calculation runs only when the pool's mix changes.
 */
public class CrucibleBlockEntity extends BlockEntity {
    public static final int CAPACITY = 81;
    public static final int MAX_DROSS = 81;
    /** Share of the dross-to-metal ratio that ends up in a casting as inclusions (by volume). */
    static final double DROSS_INCLUSION = 0.1;

    /** A solid piece waiting to melt. */
    public record Piece(Metal metal, int nuggets) {
        static final Codec<Piece> CODEC = RecordCodecBuilder.create(i -> i.group(
                Metal.CODEC.fieldOf("metal").forGetter(Piece::metal),
                Codec.INT.fieldOf("nuggets").forGetter(Piece::nuggets)).apply(i, Piece::new));
    }

    final List<Piece> pieces = new ArrayList<>();
    /** Molten (or frozen) pool: element to amount in nuggets. */
    final Map<String, Double> pool = new LinkedHashMap<>();
    int dross;
    /** Charcoal or coal floating on the charge, not yet dissolved (nuggets of carbon), and the sulfur it carries. */
    double carbon, carbonSulfur;
    public static final double MAX_CARBON = 9;
    /** Air blown across the melt by a bellows aimed at the crucible (0 to 1, dying down in a few seconds): it burns carbon out fast. */
    double air;

    /** One stroke of a bellows aimed at the crucible. */
    public void blow() {
        air = Math.min(1, air + 0.3);
    }
    double temperature = Heat.AIR;
    float poolInclusions;
    private double[] range;
    private int tick;
    private boolean dirty;
    /** Client view, synced. */
    int clientColour = 0x808080;

    public CrucibleBlockEntity(BlockPos pos, BlockState state) {
        super(Forge.CRUCIBLE_BE.get(), pos, state);
    }

    // ----- contents -----

    public int poolNuggets() {
        double t = 0;
        for (double v : pool.values()) t += v;
        return (int) Math.round(t);
    }

    public int solidNuggets() {
        return pieces.stream().mapToInt(Piece::nuggets).sum();
    }

    public int metalNuggets() {
        return poolNuggets() + solidNuggets();
    }

    public Metal poolMetal() {
        return Metal.cast(pool, poolInclusions);
    }

    /** Solidus and liquidus of the pool (C), worked out when its mix changes. */
    public double[] poolRange() {
        if (range == null) range = pool.isEmpty() ? new double[]{Double.NaN, Double.NaN} : io.github.alexlacy.wrought.metal.Alloy.meltingRange(Metal.quantise(pool));
        return range;
    }

    public enum PoolState { EMPTY, FROZEN, MUSHY, MOLTEN }

    public PoolState poolState() {
        if (poolNuggets() <= 0) return PoolState.EMPTY;
        double[] r = poolRange();
        if (Double.isNaN(r[0]) || temperature < r[0]) return PoolState.FROZEN;
        if (Double.isNaN(r[1]) || temperature < r[1]) return PoolState.MUSHY;
        return PoolState.MOLTEN;
    }

    /** Adds one item's worth if it is metal and fits. */
    public boolean accept(MetalSources.Charge c) {
        // the pot's volume is shared by metal and the dross floating on it
        if (metalNuggets() + dross + c.nuggets() + c.dross() > CAPACITY) return false;
        if (c.carbon() > 0) {
            if (carbon + c.carbon() > MAX_CARBON + 1e-6) return false;
            carbon += c.carbon();
            carbonSulfur += c.sulfur();
        }
        if (c.nuggets() > 0) pieces.add(new Piece(c.metal(), c.nuggets()));
        dross = Math.min(MAX_DROSS, dross + c.dross());
        changed();
        return true;
    }

    private void meltIn(Piece p) {
        for (var e : p.metal().composition().entrySet()) pool.merge(e.getKey(), e.getValue() * p.nuggets(), Double::sum);
        // inclusions already in a piece (remelted casting) stay in the mix, by weight
        double total = poolNuggets();
        poolInclusions = (float) ((poolInclusions * (total - p.nuggets()) + p.metal().inclusions() * p.nuggets()) / Math.max(total, 1));
        range = null;
    }

    /** Removes n nuggets of the pool, keeping its mix; returns the metal removed. */
    Metal takePool(int n) {
        Metal m = poolMetal();
        double total = poolNuggets();
        double k = Math.max(0, (total - n) / total);
        pool.replaceAll((e, v) -> v * k);
        pool.values().removeIf(v -> v < 1e-6);
        if (poolNuggets() == 0) {
            pool.clear();
            poolInclusions = 0;
        }
        range = null;
        changed();
        return m;
    }

    /** Inclusions a pour picks up: what's already in the pool plus a share of the unskimmed dross. */
    float pourInclusions() {
        double metal = Math.max(poolNuggets(), 1);
        return (float) (poolInclusions + DROSS_INCLUSION * dross / (metal + dross));
    }

    // ----- heat -----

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

    public static void serverTick(Level level, BlockPos pos, BlockState state, CrucibleBlockEntity be) {
        if (++be.tick % 5 != 0) return;
        double target = sourceTemperature(level, pos.below());
        double tau = (target > be.temperature ? 15 : 25) * 20 / 5.0; // in 5-tick steps
        be.temperature = target + (be.temperature - target) * Math.exp(-1 / tau);
        // melt what is hot enough
        for (var it = be.pieces.iterator(); it.hasNext(); ) {
            Piece p = it.next();
            double[] r = p.metal().meltingRange();
            if (!Double.isNaN(r[1]) && be.temperature >= r[1]) {
                it.remove();
                be.meltIn(p);
                be.changed();
                level.playSound(null, pos, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 0.6f, 0.9f + level.getRandom().nextFloat() * 0.2f);
            }
        }
        if (be.tick % 10 == 0) be.absorbTossed((ServerLevel) level);
        if (be.tick % 20 == 0) be.chemistry(level, pos);
        if (be.poolState() == PoolState.MOLTEN && level.getRandom().nextInt(8) == 0) {
            ((ServerLevel) level).sendParticles(ParticleTypes.LAVA, pos.getX() + 0.5, pos.getY() + 0.8, pos.getZ() + 0.5, 1, 0.15, 0, 0.15, 0);
        }
        be.updateState(state);
        if (be.dirty || be.tick % 40 == 0) {
            be.dirty = false;
            be.setChanged();
            level.sendBlockUpdated(pos, state, level.getBlockState(pos), 2);
        }
    }

    private double poolShare(String el) {
        double t = 0;
        for (double v : pool.values()) t += v;
        return t <= 0 ? 0 : pool.getOrDefault(el, 0.0) / t;
    }

    /** Sets one element's share of the pool, keeping the pool's size (carbon sits between the iron atoms; sulfur is a trace). */
    private void setPoolShare(String el, double share) {
        double total = 0;
        for (double v : pool.values()) total += v;
        double rest = total - pool.getOrDefault(el, 0.0);
        if (total <= 0 || rest <= 0) return;
        double k = total * (1 - share) / rest;
        pool.replaceAll((e, v) -> e.equals(el) ? 0 : v * k);
        if (share > 0) pool.put(el, total * share);
        else pool.remove(el);
        range = null;
    }

    /**
     * Once a second: what the charge does chemically.
     * <ul>
     *   <li>Floating carbon dissolves into molten iron (up to saturation, which rises with heat) and, more slowly,
     *       soaks into solid iron above about 900 C, lowering its melting point: this is how iron is melted at all
     *       below 1,538 C. In a melt with no iron it doesn't dissolve and slowly burns away.</li>
     *   <li>A solid piece dissolves into the molten pool when the mix of the two would be liquid.</li>
     *   <li>Carbon burns out of molten iron: slowly on its own, quickly when a bellows blows across it. Sulfur and other
     *       traces stay: a crucible has no fume draft or slag tap to carry them off.</li>
     * </ul>
     */
    void chemistry(Level level, BlockPos pos) {
        double blast = air;
        air *= Math.exp(-1 / 4.0);
        if (air < 0.01) air = 0;
        PoolState state = poolState();
        boolean liquid = state == PoolState.MOLTEN || state == PoolState.MUSHY;
        double poolN = poolNuggets();
        boolean ironPool = liquid && poolShare("fe") > 0.5;
        if (carbon > 1e-6) {
            double sulfurPerCarbon = carbonSulfur / carbon;
            double taken = 0;
            if (ironPool) {
                double sat = 1.3 + 0.00257 * temperature; // carbon saturation of liquid iron, wt%
                double now = 100 * poolShare("c");
                double add = Math.min(Math.min(0.3, sat - now), 100 * carbon / poolN);
                if (add > 1e-4) {
                    setPoolShare("c", (now + add) / 100);
                    taken = add / 100 * poolN;
                }
            } else if (temperature > 900 && pieces.stream().anyMatch(p -> p.metal().share("fe") > 0.5)) {
                double rate = 0.1 * (temperature - 900) / 500; // wt% per second into solid iron
                for (int i = 0; i < pieces.size() && carbon - taken > 1e-6; i++) {
                    Piece p = pieces.get(i);
                    if (p.metal().share("fe") <= 0.5) continue;
                    double now = p.metal().carbonPct();
                    double add = Math.min(Math.min(rate, 4.3 - now), 100 * (carbon - taken) / p.nuggets());
                    if (add <= 0) continue;
                    double next = now + add;
                    pieces.set(i, new Piece(p.metal().withComposition(Thermal.withCarbon(p.metal().composition(), next)), p.nuggets()));
                    taken += add / 100 * p.nuggets();
                }
            } else if (temperature > 500) {
                taken = Math.min(carbon, 0.01); // nothing to dissolve into: it just burns, sulfur and all
                carbonSulfur = Math.max(0, carbonSulfur - taken * sulfurPerCarbon);
            }
            if (taken > 0) {
                carbon = Math.max(0, carbon - taken);
                if (carbon < 1e-4) carbon = 0;
                changed();
            }
        }
        // the sulfur the fuel brought goes into molten iron (traces too fine to follow while the iron is still solid)
        if (ironPool && carbonSulfur > 0) {
            double move = carbon <= 0 ? carbonSulfur : Math.min(carbonSulfur, 0.01);
            setPoolShare("s", poolShare("s") + move / poolN);
            carbonSulfur -= move;
            changed();
        } else if (carbon <= 0 && carbonSulfur > 0 && pieces.stream().noneMatch(p -> p.metal().share("fe") > 0.5)) carbonSulfur = 0;
        if (state == PoolState.MOLTEN && !pieces.isEmpty()) {
            Piece p = pieces.getFirst();
            Map<String, Double> mix = new LinkedHashMap<>(pool);
            for (var e : p.metal().composition().entrySet()) mix.merge(e.getKey(), e.getValue() * p.nuggets(), Double::sum);
            double liquidus = io.github.alexlacy.wrought.metal.Alloy.meltingRange(Metal.quantise(mix))[1];
            if (!Double.isNaN(liquidus) && temperature >= liquidus) {
                pieces.removeFirst();
                meltIn(p);
                changed();
                level.playSound(null, pos, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 0.6f, 0.7f + level.getRandom().nextFloat() * 0.2f);
            }
        }
        if (ironPool && state == PoolState.MOLTEN) {
            double c = 100 * poolShare("c");
            // wt% carbon per second: a slow loss to the air, a fast one with air blown across it (floating fuel shields it,
            // unless the air is blowing). Burning carbon gives off heat, which is what keeps a blown melt liquid as its
            // melting point climbs.
            double burn = Math.min(c, blast > 0.05 ? 0.004 + 0.05 * blast : carbon > 1e-6 ? 0 : 0.004);
            if (burn > 0) {
                setPoolShare("c", (c - burn) / 100);
                if (blast > 0.05) temperature += 120 * burn;
                changed();
                if (blast > 0.3 && level instanceof ServerLevel sl)
                    sl.sendParticles(ParticleTypes.LAVA, pos.getX() + 0.5, pos.getY() + 0.85, pos.getZ() + 0.5, 2, 0.15, 0, 0.15, 0);
            }
        }
    }

    /** Pulls in metal items tossed into the crucible (one item at a time from a stack). */
    void absorbTossed(ServerLevel level) {
        AABB inside = new AABB(worldPosition).deflate(0.15, 0, 0.15).move(0, 0.1, 0);
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, inside)) {
            ItemStack s = e.getItem();
            while (!s.isEmpty()) {
                var charge = MetalSources.of(s);
                if (charge.isEmpty() || !accept(charge.get())) break;
                s.shrink(1);
                level.playSound(null, worldPosition, poolState() == PoolState.MOLTEN ? SoundEvents.LAVA_EXTINGUISH : SoundEvents.STONE_HIT,
                        SoundSource.BLOCKS, 0.4f, 1.4f);
            }
            if (s.isEmpty()) e.discard();
            else e.setItem(s);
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

    // ----- what the player reads -----

    public Component status() {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.ROOT, "Crucible, %.0f C (%s): ", temperature, Heat.describe(temperature)));
        int metal = metalNuggets();
        if (metal == 0) sb.append("empty");
        else sb.append(String.format(Locale.ROOT, "%s of 9 ingots", ingots(metal)));
        if (poolNuggets() > 0) {
            Metal m = poolMetal();
            double[] r = poolRange();
            sb.append(". ").append(switch (poolState()) {
                case MOLTEN -> "Molten";
                case MUSHY -> String.format(Locale.ROOT, "Mushy, fully molten at %.0f C", r[1]);
                case FROZEN -> String.format(Locale.ROOT, "A solid cake, melts from %.0f C", r[0]);
                case EMPTY -> "";
            }).append(": ").append(m.describe());
        }
        if (!pieces.isEmpty()) sb.append(String.format(Locale.ROOT, ". %d piece%s not melted yet", pieces.size(), pieces.size() == 1 ? "" : "s"));
        if (carbon > 0.005) sb.append(String.format(Locale.ROOT, ". Fuel floating on it: %.1f (carbon it hasn't taken up yet)", carbon));
        if (dross > 0) sb.append(String.format(Locale.ROOT, ". Dross crust: %d (skim with a shovel)", dross));
        return Component.literal(sb.toString());
    }

    static String ingots(int nuggets) {
        return nuggets % 9 == 0 ? String.valueOf(nuggets / 9) : String.format(Locale.ROOT, "%.1f", nuggets / 9.0);
    }

    /** Mould at the front of the crucible (same level or one down), if any. */
    MouldBlockEntity mouldInFront(Direction facing) {
        BlockPos front = worldPosition.relative(facing);
        if (level.getBlockEntity(front) instanceof MouldBlockEntity m) return m;
        if (level.getBlockEntity(front.below()) instanceof MouldBlockEntity m) return m;
        return null;
    }

    /** Everything inside, as cakes, for when the crucible is broken (dross is lost). */
    List<ItemStack> contentsAsItems() {
        List<ItemStack> out = new ArrayList<>();
        long now = level == null ? 0 : level.getGameTime();
        if (poolNuggets() > 0) out.add(Forge.cake(poolMetal(), poolNuggets(), temperature, now));
        for (Piece p : pieces) out.add(Forge.cake(p.metal(), p.nuggets(), temperature, now));
        return out;
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level != null) for (ItemStack s : contentsAsItems()) Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, s);
    }

    // ----- saving and syncing -----

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        pieces.clear();
        pieces.addAll(in.read("pieces", Codec.list(Piece.CODEC)).orElse(List.of()));
        pool.clear();
        pool.putAll(in.read("pool", Codec.unboundedMap(Codec.STRING, Codec.DOUBLE)).orElse(Map.of()));
        dross = in.getIntOr("dross", 0);
        carbon = in.read("carbon", Codec.DOUBLE).orElse(0.0);
        carbonSulfur = in.read("carbon_sulfur", Codec.DOUBLE).orElse(0.0);
        temperature = in.read("temperature", Codec.DOUBLE).orElse(Heat.AIR);
        poolInclusions = in.read("inclusions", Codec.FLOAT).orElse(0f);
        clientColour = in.getIntOr("colour", 0x808080);
        range = null;
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.store("pieces", Codec.list(Piece.CODEC), List.copyOf(pieces));
        out.store("pool", Codec.unboundedMap(Codec.STRING, Codec.DOUBLE), Map.copyOf(pool));
        out.putInt("dross", dross);
        out.store("carbon", Codec.DOUBLE, carbon);
        out.store("carbon_sulfur", Codec.DOUBLE, carbonSulfur);
        out.store("temperature", Codec.DOUBLE, temperature);
        out.store("inclusions", Codec.FLOAT, poolInclusions);
        out.putInt("colour", pool.isEmpty() ? 0x808080 : poolMetal().colour());
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    public int clientColour() {
        return clientColour;
    }

    public double temperature() {
        return temperature;
    }
}
