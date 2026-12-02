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
 * A vessel of metal being melted: the shared state and chemistry of the crucible and the smelter. Things put in sit
 * as solid pieces until the vessel is hotter than each piece's own melting point, then join the molten pool, whose
 * composition is the sum of everything melted. Dross (rock from raw ore, slag) floats as a crust; fuel floats too,
 * as carbon the iron can take up.
 */
public abstract class MeltBlockEntity extends BlockEntity {
    /** Share of the dross-to-metal ratio that ends up in a casting as inclusions (by volume). */
    static final double DROSS_INCLUSION = 0.1;

    /**
     * A solid piece waiting to melt: its metal, and the item it went in as with the dross it brought, so that it can be
     * raked back out as it was (see {@link #rake}). Pieces from before raking, or made inside, have no item.
     */
    public record Piece(Metal metal, int nuggets, int dross, ItemStack source) {
        static final Codec<Piece> CODEC = RecordCodecBuilder.create(i -> i.group(
                Metal.CODEC.fieldOf("metal").forGetter(Piece::metal),
                Codec.INT.fieldOf("nuggets").forGetter(Piece::nuggets),
                Codec.INT.optionalFieldOf("dross", 0).forGetter(Piece::dross),
                ItemStack.OPTIONAL_CODEC.optionalFieldOf("source", ItemStack.EMPTY).forGetter(Piece::source)).apply(i, Piece::new));

        public Piece(Metal metal, int nuggets) {
            this(metal, nuggets, 0, ItemStack.EMPTY);
        }

        Piece withMetal(Metal m) {
            return new Piece(m, nuggets, dross, source);
        }
    }

    /** A vessel's whole contents with their heat at a moment, kept on the item of a vessel that is carried full (the small crucible). */
    public record Contents(List<Piece> pieces, Map<String, Double> pool, int dross, double carbon, double carbonSulfur, float inclusions, float celsius, long since) {
        public static final Codec<Contents> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.list(Piece.CODEC).optionalFieldOf("pieces", List.of()).forGetter(Contents::pieces),
                Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("pool", Map.of()).forGetter(Contents::pool),
                Codec.INT.optionalFieldOf("dross", 0).forGetter(Contents::dross),
                Codec.DOUBLE.optionalFieldOf("carbon", 0.0).forGetter(Contents::carbon),
                Codec.DOUBLE.optionalFieldOf("carbon_sulfur", 0.0).forGetter(Contents::carbonSulfur),
                Codec.FLOAT.optionalFieldOf("inclusions", 0f).forGetter(Contents::inclusions),
                Codec.FLOAT.optionalFieldOf("celsius", (float) Heat.AIR).forGetter(Contents::celsius),
                Codec.LONG.optionalFieldOf("since", 0L).forGetter(Contents::since)).apply(i, Contents::new));

        /** Nuggets of metal, melted or not. */
        public int nuggets() {
            double t = 0;
            for (double v : pool.values()) t += v;
            return (int) Math.round(t) + pieces.stream().mapToInt(Piece::nuggets).sum();
        }
    }

    /**
     * Cooling time constant of a vessel off the heat, in seconds: a fuller pot holds its heat longer. Set so that metal
     * a little over its melting point stays pourable for about 20 s in a small crucible and 30 s in a full block one.
     */
    static double coolingSeconds(int nuggets) {
        return 150 + 1.5 * nuggets;
    }

    /** Everything inside as it is now, or null if there is nothing. */
    Contents contents(long now) {
        if (metalNuggets() == 0 && dross == 0 && carbon <= 0) return null;
        return new Contents(List.copyOf(pieces), Map.copyOf(pool), dross, carbon, carbonSulfur, poolInclusions, (float) temperature, now);
    }

    /** Puts carried contents back in, cooled by however long they were carried. */
    void restore(Contents c, long now) {
        pieces.clear();
        pieces.addAll(c.pieces());
        pool.clear();
        pool.putAll(c.pool());
        dross = c.dross();
        carbon = c.carbon();
        carbonSulfur = c.carbonSulfur();
        poolInclusions = c.inclusions();
        temperature = Heat.cool(c.celsius(), Math.max(0, now - c.since()), 20 * coolingSeconds(c.nuggets()));
        range = null;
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
    /** Client view, synced. */
    int clientColour = 0x808080;

    protected MeltBlockEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** How much it holds, metal and dross together (nuggets). */
    public abstract int capacity();

    /** Marks the contents changed (to save and to send to clients). */
    abstract void changed();

    /** True where the floating carbon is the vessel's own fuel bed (the smelter), burned for heat by the vessel itself. */
    boolean carbonIsFuel() {
        return false;
    }

    /** How much floating carbon it can hold (nuggets). */
    double maxCarbon() {
        return MAX_CARBON;
    }

    /** What one of this item gives this vessel, if it is metal or fuel at all. */
    public java.util.Optional<MetalSources.Charge> chargeOf(ItemStack s) {
        return MetalSources.of(s);
    }

    // ----- contents -----

    /** The solid pieces, oldest first (read-only; on a client, what was last sent). */
    public List<Piece> pieces() {
        return java.util.Collections.unmodifiableList(pieces);
    }

    public int dross() {
        return dross;
    }

    /** Charcoal or coal floating on top, in nuggets of carbon. */
    public double carbon() {
        return carbon;
    }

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
        if (range == null) range = pool.isEmpty() ? new double[]{Double.NaN, Double.NaN} : Metal.meltingRange(Metal.quantise(pool));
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
        return accept(c, ItemStack.EMPTY);
    }

    /** Takes a charge in; {@code source} is the one item it came from, kept so an unmelted piece can be raked back out. */
    public boolean accept(MetalSources.Charge c, ItemStack source) {
        if (c.transmutes()) return transmute();
        // the pot's volume is shared by metal and the dross floating on it
        if (metalNuggets() + dross + c.nuggets() + c.dross() > capacity()) return false;
        if (c.carbon() > 0) {
            if (carbon + c.carbon() > maxCarbon() + 1e-6) return false;
            carbon += c.carbon();
            carbonSulfur += c.sulfur();
        }
        if (c.nuggets() > 0) pieces.add(new Piece(c.metal(), c.nuggets(), c.dross(), source.copyWithCount(1)));
        dross += c.dross();
        changed();
        return true;
    }

    /**
     * Rakes the last unmelted piece that went in as an item back out, as it went in, with the dross it brought; empty if
     * there is none.
     */
    public ItemStack rake() {
        for (int i = pieces.size() - 1; i >= 0; i--) {
            Piece p = pieces.get(i);
            if (p.source().isEmpty()) continue;
            pieces.remove(i);
            dross = Math.max(0, dross - p.dross());
            changed();
            return p.source().copy();
        }
        return ItemStack.EMPTY;
    }

    /**
     * A dragon egg dropped in: the whole batch, molten or not, becomes mithril. What is dissolved in it stays, and so
     * does the heat, so a pool cooler than mithril's melting point freezes. Nothing happens to an empty vessel.
     */
    boolean transmute() {
        if (metalNuggets() <= 0) return false;
        Map<String, Double> turned = Fantasy.transmute(pool);
        pool.clear();
        pool.putAll(turned);
        pieces.replaceAll(p -> p.withMetal(p.metal().withComposition(Fantasy.transmute(p.metal().composition()))));
        range = null;
        if (level instanceof net.minecraft.server.level.ServerLevel sl) {
            sl.playSound(null, worldPosition, SoundEvents.ENDER_DRAGON_GROWL, SoundSource.BLOCKS, 0.5f, 1.6f);
            sl.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1f, 0.6f);
            sl.sendParticles(net.minecraft.core.particles.ParticleTypes.PORTAL, worldPosition.getX() + 0.5, worldPosition.getY() + 1.1, worldPosition.getZ() + 0.5, 40, 0.3, 0.3, 0.3, 0.02);
            sl.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD, worldPosition.getX() + 0.5, worldPosition.getY() + 1.1, worldPosition.getZ() + 0.5, 20, 0.3, 0.4, 0.3, 0.05);
        }
        changed();
        return true;
    }

    /**
     * The plain reason nothing more is melting, or null while the charge is on its way: a fact, never advice. {@code reach}
     * is the heat the vessel is heading for as things stand.
     */
    String stalled(String vessel, double reach) {
        if (pieces.isEmpty()) return null;
        double need = meltsAt();
        if (!Double.isNaN(need)) return reach >= need ? null
                : String.format(Locale.ROOT, "Not melting: needs about %,.0f C, the %s is at %,.0f C", need, vessel, temperature);
        return poolState() != PoolState.MOLTEN ? "Not dissolving: nothing in the " + vessel + " is molten" : null;
    }

    /** The heat at which the next solid piece goes in (C), or NaN when no piece is waiting on heat. */
    double meltsAt() {
        double need = Double.NaN;
        for (Piece p : pieces) {
            if (Additives.only(p.metal())) continue;
            double liquidus = p.metal().meltingRange()[1];
            if (poolState() == PoolState.MOLTEN) { // a molten pool takes a piece in at the melting point of the two together
                Map<String, Double> mix = new LinkedHashMap<>(pool);
                for (var e : p.metal().composition().entrySet()) mix.merge(e.getKey(), e.getValue() * p.nuggets(), Double::sum);
                double joined = Metal.meltingRange(Metal.quantise(mix))[1];
                if (!Double.isNaN(joined)) liquidus = Double.isNaN(liquidus) ? joined : Math.min(liquidus, joined);
            }
            if (!Double.isNaN(liquidus) && !(liquidus >= need)) need = liquidus;
        }
        return need;
    }

    /** Melts every piece the vessel is now hot enough for; returns how many went in. */
    int meltStep() {
        int melted = 0;
        for (var it = pieces.iterator(); it.hasNext(); ) {
            Piece p = it.next();
            if (Additives.only(p.metal())) { // an additive has no melting point of its own: it dissolves once there is molten metal to take it
                if (poolState() != PoolState.MOLTEN) continue;
                it.remove();
                meltIn(p);
                melted++;
                continue;
            }
            double[] r = p.metal().meltingRange();
            if (!Double.isNaN(r[1]) && temperature >= r[1]) {
                it.remove();
                meltIn(p);
                melted++;
            }
        }
        if (melted > 0) changed();
        return melted;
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

    /** Molten metal run in from elsewhere (a smelter's tap): it joins the pool and brings its heat with it. */
    void receiveMolten(Map<String, Double> composition, int n, double celsius, float inclusions) {
        double before = metalNuggets();
        for (var e : composition.entrySet()) pool.merge(e.getKey(), e.getValue() * n, Double::sum);
        double total = Math.max(poolNuggets(), 1);
        poolInclusions = (float) ((poolInclusions * (total - n) + inclusions * n) / total);
        // the pot itself has to be heated too, about an ingot's worth
        temperature = (temperature * (before + 9) + celsius * n) / (before + 9 + n);
        range = null;
        changed();
    }

    /** Room left for metal and dross together (nuggets). */
    public int space() {
        return Math.max(0, capacity() - metalNuggets() - dross);
    }

    /**
     * Takes the dross off as slag, which carries a little metal with it (a nugget per 9 dross). Only the slag that
     * carried metal off remembers it (and gives it back when remelted); the rest is barren rock.
     */
    List<ItemStack> skim() {
        List<ItemStack> out = slagFrom(dross);
        dross = 0;
        changed();
        return out;
    }

    /** The slag this much dross makes once it is out of the vessel (the dross itself is the caller's to remove). */
    List<ItemStack> slagFrom(int dross) {
        List<ItemStack> out = new ArrayList<>();
        if (dross <= 0) return out;
        int slag = (dross + 2) / 3;
        int lost = Math.min(dross / 9, poolNuggets());
        if (lost > 0) {
            Metal main = takePool(lost);
            ItemStack rich = new ItemStack(Forge.SLAG.get(), lost);
            rich.set(Forge.METAL.get(), Metal.cast(main.composition(), 0));
            out.add(rich);
        }
        if (slag > lost) out.add(new ItemStack(Forge.SLAG.get(), slag - lost));
        return out;
    }

    /** Inclusions a pour picks up: what's already in the pool plus a share of the unskimmed dross. */
    float pourInclusions() {
        double metal = Math.max(poolNuggets(), 1);
        return (float) (poolInclusions + DROSS_INCLUSION * dross / (metal + dross));
    }

    // ----- heat -----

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

    /** Sets a trace element's share of the pool (see {@link #setPoolShare}). */
    void addToPool(String el, double share) {
        setPoolShare(el, share);
        changed();
    }

    /**
     * Once a second: what the charge does chemically.
     * <ul>
     *   <li>Floating carbon dissolves into molten iron (up to saturation, which rises with heat) and, more slowly,
     *       soaks into solid iron above about 900 C, lowering its melting point: this is how iron is melted at all
     *       below 1,538 C. In a melt with no iron it doesn't dissolve and slowly burns away.</li>
     *   <li>A solid piece dissolves into the molten pool when the mix of the two would be liquid.</li>
     *   <li>Carbon burns out of molten iron: slowly on its own, quickly when a bellows blows across it. The same blast
     *       carries sulfur and arsenic off from any molten pool; left alone they stay, since a crucible has no draft.</li>
     * </ul>
     */
    void chemistry(Level level, BlockPos pos) {
        double blast = air;
        air *= Math.exp(-1 / 4.0);
        if (air < 0.01) air = 0;
        PoolState state = poolState();
        boolean liquid = state == PoolState.MOLTEN || state == PoolState.MUSHY;
        double poolN = poolNuggets();
        // iron and the advanced metals take up carbon and give it back to blown air alike
        // carbon lives only in the iron: a melt takes up as much as it has iron for (copper, gold and the rest hold none)
        double ironShare = poolShare("fe") + poolShare(Fantasy.HIHIIROKANE) + poolShare(Fantasy.NETHERITE); // mithril, like copper, takes none
        boolean ironPool = liquid && ironShare > 0.005;
        if (carbon > 1e-6) {
            double sulfurPerCarbon = carbonSulfur / carbon;
            double taken = 0;
            if (ironPool) {
                double sat = (1.3 + 0.00257 * temperature) * Math.min(1, ironShare / (1 - poolShare("c"))); // carbon saturation of liquid iron, wt% of the whole pool
                double now = 100 * poolShare("c");
                double add = Math.min(Math.min(0.3 * ironShare, sat - now), 100 * carbon / poolN);
                if (add > 1e-4) {
                    setPoolShare("c", (now + add) / 100);
                    taken = add / 100 * poolN;
                }
            } else if (temperature > 900 && pieces.stream().anyMatch(p -> Fantasy.ferrous(p.metal().composition()) > 0.005)) {
                double rate = 0.1 * (temperature - 900) / 500; // wt% per second into solid iron
                for (int i = 0; i < pieces.size() && carbon - taken > 1e-6; i++) {
                    Piece p = pieces.get(i);
                    double holds = Fantasy.ferrous(p.metal().composition()); // how much of the piece is iron to take it
                    if (holds <= 0.005) continue;
                    double now = p.metal().carbonPct();
                    double add = Math.min(Math.min(rate * holds, 4.3 * holds - now), 100 * (carbon - taken) / p.nuggets());
                    if (add <= 0) continue;
                    double next = now + add;
                    pieces.set(i, p.withMetal(p.metal().withComposition(Thermal.withCarbon(p.metal().composition(), next))));
                    taken += add / 100 * p.nuggets();
                }
            } else if (temperature > 500 && !carbonIsFuel()) {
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
        } else if (carbon <= 0 && carbonSulfur > 0 && pieces.stream().noneMatch(p -> Fantasy.ferrous(p.metal().composition()) > 0.005)) carbonSulfur = 0;
        if (state == PoolState.MOLTEN && !pieces.isEmpty()) {
            Piece p = pieces.getFirst();
            Map<String, Double> mix = new LinkedHashMap<>(pool);
            for (var e : p.metal().composition().entrySet()) mix.merge(e.getKey(), e.getValue() * p.nuggets(), Double::sum);
            double liquidus = Metal.meltingRange(Metal.quantise(mix))[1];
            if (!Double.isNaN(liquidus) && temperature >= liquidus) {
                pieces.removeFirst();
                meltIn(p);
                changed();
                level.playSound(null, pos, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 0.6f, 0.7f + level.getRandom().nextFloat() * 0.2f);
            }
        }
        // air blown across any molten pool carries its sulfur and arsenic off as fumes (wt% per second)
        if (state == PoolState.MOLTEN && blast > 0.05) {
            for (String el : new String[]{"s", "as"}) {
                double now = 100 * poolShare(el);
                if (now <= 0) continue;
                setPoolShare(el, Math.max(0, now - 0.02 * blast) / 100);
                changed();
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

    // ----- what the player reads -----

    /** Everything inside, as cakes, for when the crucible is broken (dross is lost). */
    List<ItemStack> contentsAsItems() {
        List<ItemStack> out = new ArrayList<>();
        long now = level == null ? 0 : level.getGameTime();
        if (poolNuggets() > 0) out.add(Forge.cake(poolMetal(), poolNuggets(), temperature, now));
        for (Piece p : pieces) out.add(Forge.cake(p.metal(), p.nuggets(), temperature, now));
        return out;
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

    public double temperature() {
        return temperature;
    }
}
