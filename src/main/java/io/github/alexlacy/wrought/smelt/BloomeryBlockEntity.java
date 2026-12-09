package io.github.alexlacy.wrought.smelt;

import io.github.alexlacy.wrought.chem.Bloomery;
import io.github.alexlacy.wrought.chem.BloomeryConfig;
import io.github.alexlacy.wrought.chem.Element;
import io.github.alexlacy.wrought.chem.Mineral;
import io.github.alexlacy.wrought.metal.HearthSplit;
import io.github.alexlacy.wrought.ore.OreComponents;
import io.github.alexlacy.wrought.ore.PieceAssay;
import io.github.alexlacy.wrought.roast.RoastReactions;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * The bloomery's shaft and hearth. The shaft is a column of layers, top (0) to bottom, each with 2 piece slots and a
 * charcoal slot; only the top 2 are loaded by hand and charges settle to the bottom. The fire burns the bottom layer's
 * charcoal first, then the fuel bed. When the bottom layer's own charcoal is gone it sinks; a layer loaded with no
 * charcoal first rests on the bed for 1 charcoal's burn. Its pieces then and its pieces smelt ({@link Bloomery#hearth}). Every quarter hour each layer's pieces react at that
 * layer's temperature ({@link Bloomery#shaftStep}). The hearth holds one body of metal, split
 * at its temperature into the bloom (solid, pull it any time) and the pool (liquid), which freezes into a cake when the
 * hearth cools. Slag and matte freeze into their own slots. The hearth temperature moves toward its target with a lag.
 */
public class BloomeryBlockEntity extends BlockEntity implements MenuProvider {
    public static final int LAYERS = 6, PER_LAYER = 3, LAYER_SLOTS = LAYERS * PER_LAYER;
    public static final int FUEL = LAYER_SLOTS, OUT_BLOOM = FUEL + 1, OUT_CAKE = FUEL + 2, OUT_SLAG = FUEL + 3, OUT_MATTE = FUEL + 4, SIZE = FUEL + 5;
    static final Codec<Map<String, Double>> GRAMS = Codec.unboundedMap(Codec.STRING, Codec.DOUBLE);

    public static int piece(int layer, int i) {
        return layer * PER_LAYER + i;
    }

    public static int charcoal(int layer) {
        return layer * PER_LAYER + 2;
    }

    final SimpleContainer items = new SimpleContainer(SIZE) {
        @Override
        public void setChanged() {
            super.setChanged();
            BloomeryBlockEntity.this.setChanged();
        }
    };
    boolean lit;
    double temp = Double.NaN;
    /** kg of the bottom layer's current charcoal already burned. */
    double burned;
    /** kg of the fuel bed's current charcoal already burned, and kg burned under a bottom layer that has run out. */
    double fuelBurned, restBurned;
    Map<String, Double> bloom = new LinkedHashMap<>(), pool = new LinkedHashMap<>();
    /** The pool's separate liquids (one per liquid phase), as of the last split. */
    List<Map<String, Double>> liquids = new ArrayList<>();
    /** Slag trapped in the bloom: the mass-weighted sum of each smelt's bloom slag %, and its weight. */
    double bloomSlagSum, bloomSlagWeight;
    Map<String, Double> slag = new LinkedHashMap<>(), matte = new LinkedHashMap<>();
    double slagFeoGrams, slagOxideGrams;
    /** Frozen, waiting for their output slot to be free. */
    ItemStack pendingCake = ItemStack.EMPTY, pendingSlag = ItemStack.EMPTY, pendingMatte = ItemStack.EMPTY;
    /** Whether any piece is in the bottom 3 layers, the hot zone. */
    public boolean zoneHasOre() {
        for (int l = Math.max(0, LAYERS - 3); l < LAYERS; l++)
            for (int i = 0; i < 2; i++) if (!items.getItem(piece(l, i)).isEmpty()) return true;
        return false;
    }

    /** Charcoal the bottom layer was charged with: the charge mix counts it while it burns down. */
    int bottomCharged;
    /** Charcoal burned for each piece slot's piece since its last shaft step (kg), shared among the pieces in the zone. */
    double[] zoneCharcoal = new double[LAYER_SLOTS];
    /** Ticks since the last quarter-hour shaft step. */
    int stepTicks;
    /** Open menus: the column settles only when nobody is loading it. */
    int viewers;
    /** Game tests set this to record each smelt. */
    java.util.List<String> smeltLog;
    /** Per piece slot: the piece and assay last seen there and its [kg now, kg dried, shaft heat MJ to come and paid], for the hearth ratio. */
    private final ItemStack[] shaftSeen = new ItemStack[LAYER_SLOTS];
    private final Object[] shaftSeenAssay = new Object[LAYER_SLOTS];
    private final double[][] shaftInfo = new double[LAYER_SLOTS][];
    /** Server ticks since the last split (counted, not read from the clock, so a test that runs many ticks at once sees the same). */
    private int sinceSplit = Integer.MAX_VALUE / 2;
    private double lastSplitTemp = Double.NaN;
    private boolean needSplit, viewDirty;
    private long lastViewSync = Long.MIN_VALUE / 2;

    public BloomeryBlockEntity(BlockPos pos, BlockState state) {
        super(BloomeryContent.BLOOMERY_BE.get(), pos, state);
    }

    public ItemStack getItem(int slot) {
        return items.getItem(slot);
    }

    public void setItem(int slot, ItemStack stack) {
        items.setItem(slot, stack);
    }

    public double temperature() {
        return Double.isNaN(temp) ? BloomerySettings.get().ambientC() : temp;
    }

    /** A layer's temperature: the hearth's at the bottom, each layer above {@code layer_drop_c} cooler. */
    public static double layerTemp(double hearthC, int layer, BloomeryConfig c) {
        return hearthC - c.smelt().layerDropC() * (LAYERS - 1 - layer);
    }

    public boolean lit() {
        return lit;
    }

    boolean hasCharcoal() {
        if (items.getItem(FUEL).is(Items.CHARCOAL)) return true;
        for (int l = 0; l < LAYERS; l++) if (!items.getItem(charcoal(l)).isEmpty()) return true;
        return false;
    }

    /** Lights it, if there is charcoal in the shaft or the fuel bed. */
    public boolean light() {
        if (lit || !hasCharcoal()) return false;
        lit = true;
        setChanged();
        return true;
    }

    /** The speed of a powered bellows blowing into the base, or 0. */
    public int bellowsSpeed() {
        if (level == null) return 0;
        int best = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos at = worldPosition.relative(d);
            BlockState s = level.getBlockState(at);
            if (s.getBlock() instanceof BellowsBlock bellows && s.getValue(BellowsBlock.FACING) == d.getOpposite() && s.getValue(BellowsBlock.POWERED)
                    && level.getBlockEntity(at) instanceof BellowsBlockEntity be)
                best = Math.max(best, Math.min(bellows.maxSpeed(), be.speed()));
        }
        return best;
    }

    /** Ore mass (kg) of a sorted piece: its 1 ingot of metal over the metal's share. */
    public static double oreKg(ItemStack s, BloomeryConfig c) {
        PieceAssay a = s.get(OreComponents.ASSAY.get());
        if (a == null || a.metalShare() <= 0) return 0;
        return c.ingotKg() / a.metalShare() * s.getCount();
    }

    /** A piece's [kg now, kg once dried, shaft heat MJ paid and still to pay], cached per slot. */
    private double[] shaftInfo(int slot, ItemStack s, BloomeryConfig c) {
        PieceAssay a = s.get(OreComponents.ASSAY.get());
        if (shaftSeen[slot] == s && shaftSeenAssay[slot] == a && shaftInfo[slot] != null) return shaftInfo[slot];
        double[] info = {0, 0, 0};
        if (a != null && a.metalShare() > 0 && level != null) {
            var m = moles(a, c);
            var stacked = Bloomery.stack(m[0], RoastReactions.sorted(level.registryAccess()), Bloomery.STACK_TEMP_C, Bloomery.STACK_HOURS);
            ShaftData d = s.get(BloomeryContent.SHAFT.get());
            double now = Bloomery.mass(m[0]) / 1000;
            info = new double[] {now, Bloomery.mass(stacked) / 1000, Bloomery.shaftHeatMjPerKg(m[0], stacked, c.smelt()) * now + (d == null ? 0 : d.heatMj())};
        }
        shaftSeen[slot] = s;
        shaftSeenAssay[slot] = a;
        shaftInfo[slot] = info;
        return info;
    }

    /**
     * Charcoal per kg of dried ore over the bottom 3 layers once the shaft's heat is paid: what sets the hearth heat
     * and the strength of the shaft gas. 1 with no ore there.
     */
    public double effectiveRatio() {
        BloomeryConfig c = BloomerySettings.get();
        double coal = 0, dry = 0, heat = 0;
        for (int l = Math.max(0, LAYERS - 3); l < LAYERS; l++) {
            coal += chargedCharcoal(l) * c.charcoalKg();
            for (int i = 0; i < 2; i++) {
                ItemStack p = items.getItem(piece(l, i));
                if (p.isEmpty()) continue;
                double[] info = shaftInfo(piece(l, i), p, c);
                dry += info[1];
                heat += info[2];
            }
        }
        return dry <= 0 ? 1.0 : Math.min(3.0, Math.max(0, coal - heat / c.smelt().charcoalMj()) / dry);
    }

    /** Charcoal a layer was charged with: the bottom layer's as it went in, before it burned down. */
    int chargedCharcoal(int l) {
        int now = items.getItem(charcoal(l)).getCount();
        return l == LAYERS - 1 ? Math.max(now, bottomCharged) : now;
    }

    /** Charcoal:ore by mass as charged over the bottom 3 layers, or 1 with no ore there. */
    public double ratio() {
        BloomeryConfig c = BloomerySettings.get();
        double coal = 0, ore = 0;
        for (int l = Math.max(0, LAYERS - 3); l < LAYERS; l++) {
            coal += chargedCharcoal(l) * c.charcoalKg();
            for (int i = 0; i < 2; i++) ore += oreKg(items.getItem(piece(l, i)), c);
        }
        return ore <= 0 ? 1.0 : Math.min(3.0, coal / ore);
    }

    boolean layerEmpty(int l) {
        for (int i = 0; i < PER_LAYER; i++) if (!items.getItem(l * PER_LAYER + i).isEmpty()) return false;
        return true;
    }

    private boolean bottomHasPieces() {
        return !items.getItem(piece(LAYERS - 1, 0)).isEmpty() || !items.getItem(piece(LAYERS - 1, 1)).isEmpty();
    }

    private boolean columnEmpty() {
        for (int l = 0; l < LAYERS; l++) if (!layerEmpty(l)) return false;
        return true;
    }

    /** Moves layer {@code from}'s contents (and its pieces' zone charcoal) to the empty layer {@code to}. */
    private void moveLayer(int from, int to) {
        for (int i = 0; i < PER_LAYER; i++) {
            items.setItem(to * PER_LAYER + i, items.getItem(from * PER_LAYER + i));
            items.setItem(from * PER_LAYER + i, ItemStack.EMPTY);
        }
        for (int i = 0; i < 2; i++) {
            zoneCharcoal[piece(to, i)] = zoneCharcoal[piece(from, i)];
            zoneCharcoal[piece(from, i)] = 0;
        }
    }

    /** A charge never floats: every layer settles onto the one below, so the empty layers are at the top. */
    void settle() {
        int target = LAYERS - 1;
        boolean bottomChanged = false;
        for (int l = LAYERS - 1; l >= 0; l--) {
            if (layerEmpty(l)) continue;
            if (l != target) {
                moveLayer(l, target);
                if (target == LAYERS - 1) bottomChanged = true;
            }
            target--;
        }
        if (bottomChanged) {
            bottomCharged = items.getItem(charcoal(LAYERS - 1)).getCount();
            restBurned = 0;
        }
    }

    /** "Fill with charcoal": up to 4 charcoal from the fuel slot into every empty layer below the top 2. Returns whether any went in. */
    public boolean fillWithCharcoal() {
        BloomeryConfig c = BloomerySettings.get();
        boolean any = false;
        for (int l = LAYERS - 1; l >= 2; l--) {
            if (!layerEmpty(l)) continue;
            ItemStack fuel = items.getItem(FUEL);
            if (!fuel.is(Items.CHARCOAL)) break;
            int n = Math.min(c.maxCharcoalPerLayer(), fuel.getCount());
            items.setItem(charcoal(l), new ItemStack(Items.CHARCOAL, n));
            fuel.shrink(n);
            items.setItem(FUEL, fuel.isEmpty() ? ItemStack.EMPTY : fuel);
            any = true;
        }
        settle();
        setChanged();
        return any;
    }

    /** Burns {@code kg} from the fuel bed. Returns whether there was any to burn. */
    private boolean burnFuel(double kg, BloomeryConfig c) {
        ItemStack fuel = items.getItem(FUEL);
        if (!fuel.is(Items.CHARCOAL)) return false;
        fuelBurned += kg;
        while (fuelBurned >= c.charcoalKg() && !fuel.isEmpty()) {
            fuelBurned -= c.charcoalKg();
            fuel.shrink(1);
        }
        items.setItem(FUEL, fuel.isEmpty() ? ItemStack.EMPTY : fuel);
        return true;
    }

    void serverTick(ServerLevel level) {
        BloomeryConfig c = BloomerySettings.get();
        if (Double.isNaN(temp)) temp = c.ambientC();
        if (viewers <= 0) settle();
        int speed = bellowsSpeed();
        double target = lit ? c.target(speed, effectiveRatio()) : c.ambientC();
        double tauTicks = (target > temp ? c.heatMinutes() : c.coolMinutes()) * 1200;
        temp += (target - temp) * (1 - Math.exp(-1 / tauTicks));
        bottomCharged = Math.max(bottomCharged, items.getItem(charcoal(LAYERS - 1)).getCount());
        if (lit) {
            double kg = c.burn(speed) / c.ticksPerGameHour();
            // the charcoal burned now counts for the pieces in the reduction zone, shared among them
            int inZone = 0;
            for (int l = Math.max(0, LAYERS - 3); l < LAYERS; l++)
                for (int i = 0; i < 2; i++) if (!items.getItem(piece(l, i)).isEmpty()) inZone++;
            if (inZone > 0)
                for (int l = Math.max(0, LAYERS - 3); l < LAYERS; l++)
                    for (int i = 0; i < 2; i++) if (!items.getItem(piece(l, i)).isEmpty()) zoneCharcoal[piece(l, i)] += kg / inZone;
            int bottom = charcoal(LAYERS - 1);
            boolean burning;
            if (!items.getItem(bottom).isEmpty()) {
                // the fire eats the bottom layer's charcoal first
                burned += kg;
                while (burned >= c.charcoalKg() && !items.getItem(bottom).isEmpty()) {
                    burned -= c.charcoalKg();
                    ItemStack coal = items.getItem(bottom);
                    coal.shrink(1);
                    items.setItem(bottom, coal.isEmpty() ? ItemStack.EMPTY : coal);
                }
                burning = true;
                if (items.getItem(bottom).isEmpty()) {
                    // its own charcoal is gone: the layer reaches the hearth and the column moves down
                    burned = 0;
                    restBurned = 0;
                    sink(level, speed, c);
                }
            } else {
                // then the fuel bed; a bottom layer loaded with no charcoal rests on it while one charcoal burns
                burning = burnFuel(kg, c);
                if (bottomHasPieces() && bottomCharged > 0) {
                    sink(level, speed, c);
                } else if (burning && bottomHasPieces()) {
                    restBurned += kg;
                    if (restBurned >= c.charcoalKg()) {
                        restBurned = 0;
                        sink(level, speed, c);
                    }
                } else if (layerEmpty(LAYERS - 1) && !columnEmpty() && viewers <= 0) {
                    // nothing left in the bottom layer: the column drops onto the bed (once nobody is loading the top rows)
                    sink(level, speed, c);
                }
            }
            if (!burning) lit = false;
            if (++stepTicks >= c.ticksPerGameHour() / 4) {
                stepTicks = 0;
                shaftStep(level, 0.25, c);
            }
        }
        if (sinceSplit < Integer.MAX_VALUE / 2) sinceSplit++;
        if (needSplit || Math.abs(temp - lastSplitTemp) >= 10 && sinceSplit >= 20) split(level);
        freeze(c);
        if (viewDirty && level.getGameTime() - lastViewSync >= 10) {
            viewDirty = false;
            lastViewSync = level.getGameTime();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
        // a cold, unlit bloomery changes nothing and leaves its chunk clean; item changes mark it through the container
        if (lit || Math.abs(temp - c.ambientC()) > 0.01) setChanged();
    }

    /** One step of {@code hours} for every piece in the shaft, each at its layer's temperature. */
    void shaftStep(ServerLevel level, double hours, BloomeryConfig c) {
        var reactions = RoastReactions.sorted(level.registryAccess());
        double gas = Bloomery.gas(effectiveRatio(), c.smelt());
        for (int l = 0; l < LAYERS; l++) {
            double t = layerTemp(temp, l, c);
            boolean zone = l >= LAYERS - 3;
            for (int i = 0; i < 2; i++) {
                int slot = piece(l, i);
                ItemStack p = items.getItem(slot);
                if (p.isEmpty()) continue;
                Bloomery.ShaftState st = state(p, c);
                if (st == null) continue;
                Bloomery.shaftStep(st, t, hours, gas, reactions, c.smelt());
                if (zone) st.zoneHours += hours;
                st.charcoalKg += zoneCharcoal[slot] / p.getCount();
                zoneCharcoal[slot] = 0;
                write(p, st, c);
            }
        }
    }

    /** A piece's state in the shaft, from its assay, porosity and shaft components. */
    static Bloomery.ShaftState state(ItemStack p, BloomeryConfig c) {
        PieceAssay a = p.get(OreComponents.ASSAY.get());
        if (a == null || a.metalShare() <= 0) return null;
        Float phi = p.get(OreComponents.POROSITY.get());
        var st = new Bloomery.ShaftState(moles(a, c)[0], phi == null ? Double.NaN : phi, c.smelt());
        ShaftData d = p.get(BloomeryContent.SHAFT.get());
        if (d != null) d.into(st);
        return st;
    }

    /** Writes a piece's shaft state back: its minerals into its assay (traces kept by mass), porosity and progress. */
    static void write(ItemStack p, Bloomery.ShaftState st, BloomeryConfig c) {
        PieceAssay a = p.get(OreComponents.ASSAY.get());
        double oreGramsBefore = c.ingotKg() * 1000 / a.metalShare();
        Map<String, Double> grams = new LinkedHashMap<>(), traces = new LinkedHashMap<>();
        double total = 0;
        for (var e : st.mol.entrySet()) {
            double g = e.getValue() * Mineral.get(e.getKey()).molarMass();
            if (g > 1e-9) {
                grams.put(e.getKey(), g);
                total += g;
            }
        }
        for (var e : a.traces().entrySet()) {
            double g = e.getValue() * oreGramsBefore;
            traces.put(e.getKey(), g);
            total += g;
        }
        final double t = total;
        grams.replaceAll((k, v) -> v / t);
        traces.replaceAll((k, v) -> v / t);
        try {
            p.set(OreComponents.ASSAY.get(), PieceAssay.of(a.source(), a.metal(), grams, traces));
        } catch (RuntimeException e) {
            io.github.alexlacy.wrought.Wrought.LOGGER.error("[wrought] Bloomery: could not write back the shaft state of {}: {}", p, e.toString());
            return;
        }
        p.set(OreComponents.POROSITY.get(), (float) st.phi);
        p.set(BloomeryContent.SHAFT.get(), ShaftData.of(st));
    }

    /** The bottom layer's pieces reach the hearth; every layer drops one; the top is left empty. */
    void sink(ServerLevel level, int speed, BloomeryConfig c) {
        for (int i = 0; i < 2; i++) {
            int slot = piece(LAYERS - 1, i);
            ItemStack p = items.getItem(slot);
            if (p.isEmpty()) continue;
            // the charcoal burned for it since its last step counts too
            Bloomery.ShaftState st = state(p, c);
            if (st != null) {
                st.charcoalKg += zoneCharcoal[slot] / p.getCount();
                write(p, st, c);
            }
            zoneCharcoal[slot] = 0;
            smelt(level, p, speed, c);
        }
        for (int i = 0; i < PER_LAYER; i++) items.setItem(piece(LAYERS - 1, 0) + i, ItemStack.EMPTY);
        for (int l = LAYERS - 2; l >= 0; l--) if (!layerEmpty(l)) moveLayer(l, l + 1);
        if (viewers <= 0) settle();
        bottomCharged = items.getItem(charcoal(LAYERS - 1)).getCount();
        burned = 0;
        restBurned = 0;
    }

    /** Moles of each mineral of a sorted piece, and its trace elements, for its 1 ingot of metal. */
    static Map<String, Double>[] moles(PieceAssay a, BloomeryConfig c) {
        double oreGrams = c.ingotKg() * 1000 / a.metalShare();
        Map<String, Double> mol = new LinkedHashMap<>(), traces = new LinkedHashMap<>();
        a.minerals().forEach((m, w) -> mol.put(m, w * oreGrams / Mineral.get(m).molarMass()));
        a.traces().forEach((el, w) -> traces.put(el, w * oreGrams / Element.weight(el)));
        @SuppressWarnings("unchecked") Map<String, Double>[] out = new Map[] {mol, traces};
        return out;
    }

    void smelt(ServerLevel level, ItemStack piece, int speed, BloomeryConfig c) {
        PieceAssay a = piece.get(OreComponents.ASSAY.get());
        if (a == null) return;
        if (temp < c.tooColdC()) {
            // too cold to reduce: it comes back out unchanged
            ItemStack back = piece.copy();
            back.remove(BloomeryContent.SHAFT.get());
            reject(back);
            return;
        }
        for (int k = 0; k < piece.getCount(); k++) {
            var m = moles(a, c);
            Bloomery.ShaftState st = state(piece, c);
            if (st == null) {
                // no metal in it to smelt: it comes back out as it went in
                ItemStack back = piece.copyWithCount(1);
                back.remove(BloomeryContent.SHAFT.get());
                reject(back);
                continue;
            }
            if (c.shaftHeatCostCPerKg() > 0) temp -= c.shaftHeatCostCPerKg() * Math.max(0, st.massInKg - st.massKg());
            Bloomery.Result r = Bloomery.hearth(st, m[1], temp, c.burn(speed), c.smelt());
            if (smeltLog != null) smeltLog.add(String.format(java.util.Locale.ROOT, "T %.0f eff %.2f zone %.2f phi %.2f red %.2f kept %.0f%%", temp,
                    r.ratioEff(), st.zoneHours, r.porosity(), ShaftData.reducedShare(st.mol, st.red, c.smelt()), 100 * r.ironYield()));
            // new metal joins the hearth's body; the split that follows decides what of it is liquid. It must not
            // count as pool, or a solid smelt would read as a pool that froze.
            r.metal().forEach((el, g) -> bloom.merge(el, g, Double::sum));
            if (r.form() == Bloomery.Form.BLOOM) {
                bloomSlagSum += r.bloomSlagPct() * r.metalGrams();
                bloomSlagWeight += r.metalGrams();
            }
            r.grams("slag").forEach((el, g) -> slag.merge(el, g, Double::sum));
            slagOxideGrams += r.slagGrams();
            slagFeoGrams += r.slagGrams() * r.slagFeoPct() / 100;
            r.grams("matte").forEach((el, g) -> matte.merge(el, g, Double::sum));
            if (r.ledger().get("fume").values().stream().anyMatch(g -> g > 1e-9))
                level.sendParticles(ParticleTypes.LARGE_SMOKE, worldPosition.getX() + 0.5, worldPosition.getY() + 2.1, worldPosition.getZ() + 0.5, 6, 0.1, 0.1, 0.1, 0.02);
        }
        needSplit = true;
        viewDirty = true;
    }

    private void reject(ItemStack s) {
        if (items.getItem(OUT_SLAG).isEmpty()) items.setItem(OUT_SLAG, s);
        else if (level != null) Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, s);
    }

    void needSplitForTest() {
        needSplit = true;
    }

    /** Re-splits the hearth's metal at its temperature into bloom and pool. A pool that has frozen becomes a cake. */
    void split(ServerLevel level) {
        needSplit = false;
        sinceSplit = 0;
        lastSplitTemp = temp;
        Map<String, Double> body = new LinkedHashMap<>(bloom);
        pool.forEach((k, v) -> body.merge(k, v, Double::sum));
        if (HearthSplit.total(body) < 1e-6) return;
        HearthSplit.Split s = HearthSplit.split(body, temp);
        if (HearthSplit.total(pool) > 1e-6 && s.liquidGrams() < 1e-6) {
            // the pool froze where it lay: a cake under the bloom, joining any cake still waiting for its slot
            Map<String, Double> cake = new LinkedHashMap<>(pool);
            MetalStack waiting = pendingCake.isEmpty() ? null : pendingCake.get(BloomeryContent.METAL.get());
            if (waiting != null) waiting.elementGrams().forEach((k, v) -> cake.merge(k, v, Double::sum));
            pendingCake = new ItemStack(BloomeryContent.METAL_CAKE.get());
            boolean iron = cake.getOrDefault("Fe", 0.0) > 0.5 * HearthSplit.total(cake);
            pendingCake.set(BloomeryContent.METAL.get(), MetalStack.of(iron ? MetalStack.Form.CAST_IRON : MetalStack.Form.CAKE, cake, 0, 0));
            pool.forEach((k, v) -> body.merge(k, -v, Double::sum));
            body.replaceAll((k, v) -> Math.max(0, v));
            bloom = body;
            pool = new LinkedHashMap<>();
            liquids = new ArrayList<>();
        } else {
            bloom = new LinkedHashMap<>(s.solid());
            pool = new LinkedHashMap<>(s.liquid());
            liquids = new ArrayList<>();
            for (Map<String, Double> m : s.liquids()) liquids.add(new LinkedHashMap<>(m));
        }
        viewDirty = true;
        showBloom();
    }

    /** Keeps the bloom slot showing the bloom as it stands. */
    void showBloom() {
        double g = HearthSplit.total(bloom);
        ItemStack shown = items.getItem(OUT_BLOOM);
        if (!shown.isEmpty() && !shown.is(BloomeryContent.BLOOM.get())) return;
        if (g < 1) {
            if (!shown.isEmpty()) items.setItem(OUT_BLOOM, ItemStack.EMPTY);
            return;
        }
        ItemStack s = new ItemStack(BloomeryContent.BLOOM.get());
        double slagPct = bloomSlagWeight > 0 ? bloomSlagSum / bloomSlagWeight : 0;
        s.set(BloomeryContent.METAL.get(), MetalStack.of(MetalStack.Form.BLOOM, bloom, slagPct, 0));
        items.setItem(OUT_BLOOM, s);
    }

    /** The player took the bloom: it leaves the hearth and a new one starts. */
    void bloomTaken(ItemStack taken) {
        MetalStack m = taken.get(BloomeryContent.METAL.get());
        if (m != null) m.elementGrams().forEach((k, v) -> bloom.computeIfPresent(k, (kk, old) -> Math.max(0, old - v)));
        bloom.values().removeIf(v -> v < 1e-6);
        bloomSlagSum = bloomSlagWeight = 0;
        setChanged();
    }

    /** Matte and slag freeze below their freezing points; frozen things go to their slots when those are free. */
    void freeze(BloomeryConfig c) {
        if (temp < c.matteFreezeC() && HearthSplit.total(matte) > 1e-3 && pendingMatte.isEmpty()) {
            pendingMatte = new ItemStack(BloomeryContent.MATTE.get());
            pendingMatte.set(BloomeryContent.METAL.get(), MetalStack.of(MetalStack.Form.MATTE, matte, 0, 0));
            matte = new LinkedHashMap<>();
            viewDirty = true;
        }
        if (temp < c.slagFreezeC() && HearthSplit.total(slag) > 1e-3 && pendingSlag.isEmpty()) {
            pendingSlag = new ItemStack(BloomeryContent.SLAG.get());
            double feo = slagOxideGrams > 0 ? 100 * slagFeoGrams / slagOxideGrams : 0;
            pendingSlag.set(BloomeryContent.METAL.get(), MetalStack.of(MetalStack.Form.SLAG, slag, 0, feo));
            slag = new LinkedHashMap<>();
            slagOxideGrams = slagFeoGrams = 0;
            viewDirty = true;
        }
        if (!pendingCake.isEmpty() && items.getItem(OUT_CAKE).isEmpty()) {
            items.setItem(OUT_CAKE, pendingCake);
            pendingCake = ItemStack.EMPTY;
        }
        if (!pendingSlag.isEmpty() && items.getItem(OUT_SLAG).isEmpty()) {
            items.setItem(OUT_SLAG, pendingSlag);
            pendingSlag = ItemStack.EMPTY;
        }
        if (!pendingMatte.isEmpty() && items.getItem(OUT_MATTE).isEmpty()) {
            items.setItem(OUT_MATTE, pendingMatte);
            pendingMatte = ItemStack.EMPTY;
        }
    }

    /** One liquid in the hearth: metal, slag or matte; its make-up in grams (slag as oxides), mass and density (g/cm³). */
    public record Molten(String kind, Map<String, Double> grams, double totalGrams, double density) {
        public double volume() {
            return totalGrams / density;
        }
    }

    /** The hearth's liquids as they stand, lightest first: each liquid metal, and slag and matte while above their freezing points. */
    public List<Molten> molten() {
        BloomeryConfig c = BloomerySettings.get();
        List<Molten> out = new ArrayList<>();
        for (Map<String, Double> m : liquids) {
            double g = HearthSplit.total(m);
            if (g >= 1) out.add(new Molten("metal", m, g, io.github.alexlacy.wrought.chem.LiquidDensity.metal(m)));
        }
        if (temperature() >= c.slagFreezeC() && HearthSplit.total(slag) >= 1) {
            Map<String, Double> ox = io.github.alexlacy.wrought.chem.LiquidDensity.oxides(slag);
            out.add(new Molten("slag", ox, HearthSplit.total(ox), io.github.alexlacy.wrought.chem.LiquidDensity.slag(ox)));
        }
        if (temperature() >= c.matteFreezeC() && HearthSplit.total(matte) >= 1)
            out.add(new Molten("matte", matte, HearthSplit.total(matte), io.github.alexlacy.wrought.chem.LiquidDensity.matte(matte)));
        out.sort(java.util.Comparator.comparingDouble(Molten::density));
        return out;
    }

    /** The bloom's element grams. */
    public Map<String, Double> bloomGrams() {
        return bloom;
    }

    /** Slag trapped in the bloom, % by mass. */
    public double bloomSlagPct() {
        return bloomSlagWeight > 0 ? bloomSlagSum / bloomSlagWeight : 0;
    }

    /** What a piece in the shaft has become: its mass now and as charged (kg), whether it is dried, and the share of its iron oxide reduced. */
    public record PieceView(double kgNow, double kgCharged, boolean dried, double reduced) {}

    public static PieceView view(ItemStack p) {
        BloomeryConfig c = BloomerySettings.get();
        Bloomery.ShaftState st = state(p, c);
        if (st == null) return null;
        boolean dried = true;
        for (var e : st.mol.entrySet())
            if (e.getValue() > 1e-9 && io.github.alexlacy.wrought.chem.Formula.atoms(Mineral.get(e.getKey()).formula()).containsKey("H")) dried = false;
        ShaftData d = p.get(BloomeryContent.SHAFT.get());
        double now = st.massKg();
        return new PieceView(now, d == null ? now : st.massInKg, dried, ShaftData.reducedShare(st.mol, st.red, c.smelt()));
    }

    /** Below this the hearth counts as cold once the fire is out (°C). */
    public static final double COLD_C = 100;

    /** Cold, preheating, smelting, or cooling after the fire went out. */
    public enum Status { COLD, PREHEATING, SMELTING, COOLING }

    public Status status() {
        if (!lit) return temperature() >= COLD_C ? Status.COOLING : Status.COLD;
        return temperature() < BloomerySettings.get().tooColdC() ? Status.PREHEATING : Status.SMELTING;
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level == null) return;
        // the bloom slot only shows the bloom: drop it once, as the bloom itself
        Containers.dropContents(level, pos, items);
        for (ItemStack s : new ItemStack[] {pendingCake, pendingSlag, pendingMatte})
            if (!s.isEmpty()) Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, s);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        NonNullList<ItemStack> list = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(in, list);
        for (int i = 0; i < SIZE; i++) items.setItem(i, list.get(i));
        lit = in.getBooleanOr("lit", false);
        temp = in.getDoubleOr("temp", Double.NaN);
        burned = in.getDoubleOr("burned", 0);
        bloom = new LinkedHashMap<>(in.read("bloom", GRAMS).orElse(Map.of()));
        pool = new LinkedHashMap<>(in.read("pool", GRAMS).orElse(Map.of()));
        slag = new LinkedHashMap<>(in.read("slag", GRAMS).orElse(Map.of()));
        matte = new LinkedHashMap<>(in.read("matte", GRAMS).orElse(Map.of()));
        bloomSlagSum = in.getDoubleOr("bloom_slag_sum", 0);
        bloomSlagWeight = in.getDoubleOr("bloom_slag_weight", 0);
        slagOxideGrams = in.getDoubleOr("slag_oxide", 0);
        slagFeoGrams = in.getDoubleOr("slag_feo", 0);
        pendingCake = in.read("pending_cake", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        pendingSlag = in.read("pending_slag", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        pendingMatte = in.read("pending_matte", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        fuelBurned = in.getDoubleOr("fuel_burned", 0);
        restBurned = in.getDoubleOr("rest_burned", 0);
        stepTicks = in.getIntOr("step_ticks", 0);
        var zc = in.read("zone_charcoal", Codec.DOUBLE.listOf()).orElse(java.util.List.of());
        for (int i = 0; i < LAYER_SLOTS; i++) zoneCharcoal[i] = i < zc.size() ? zc.get(i) : 0;
        liquids = new ArrayList<>();
        in.read("liquids", GRAMS.listOf()).ifPresent(l -> l.forEach(m -> liquids.add(new LinkedHashMap<>(m))));
        bottomCharged = in.getIntOr("bottom_charged", 0);
        needSplit = true;
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        NonNullList<ItemStack> list = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        for (int i = 0; i < SIZE; i++) list.set(i, items.getItem(i));
        ContainerHelper.saveAllItems(out, list);
        out.putBoolean("lit", lit);
        if (!Double.isNaN(temp)) out.putDouble("temp", temp);
        out.putDouble("burned", burned);
        out.store("bloom", GRAMS, bloom);
        out.store("pool", GRAMS, pool);
        out.store("slag", GRAMS, slag);
        out.store("matte", GRAMS, matte);
        out.putDouble("bloom_slag_sum", bloomSlagSum);
        out.putDouble("bloom_slag_weight", bloomSlagWeight);
        out.putDouble("slag_oxide", slagOxideGrams);
        out.putDouble("slag_feo", slagFeoGrams);
        out.store("pending_cake", ItemStack.OPTIONAL_CODEC, pendingCake);
        out.store("pending_slag", ItemStack.OPTIONAL_CODEC, pendingSlag);
        out.store("pending_matte", ItemStack.OPTIONAL_CODEC, pendingMatte);
        out.putInt("bottom_charged", bottomCharged);
        out.putDouble("fuel_burned", fuelBurned);
        out.putDouble("rest_burned", restBurned);
        out.putInt("step_ticks", stepTicks);
        out.store("zone_charcoal", Codec.DOUBLE.listOf(), java.util.Arrays.stream(zoneCharcoal).boxed().toList());
        out.store("liquids", GRAMS.listOf(), liquids);
    }

    /** What the menu keeps in step: hearth temperature, status, bellows speed, ratio ×100, pool grams. */
    final ContainerData data = new ContainerData() {
        @Override
        public int get(int i) {
            return switch (i) {
                case BloomeryMenu.TEMP -> (int) Math.round(temperature());
                case BloomeryMenu.STATUS -> status().ordinal();
                case BloomeryMenu.SPEED -> bellowsSpeed();
                case BloomeryMenu.RATIO -> zoneHasOre() ? (int) Math.round(effectiveRatio() * 100) : -1;
                case BloomeryMenu.POOL -> (int) Math.min(Short.MAX_VALUE, Math.round(HearthSplit.total(pool)));
                default -> 0;
            };
        }

        @Override
        public void set(int i, int value) {}

        @Override
        public int getCount() {
            return BloomeryMenu.DATA;
        }
    };

    @Override
    public Component getDisplayName() {
        return Component.translatable("container.wrought.bloomery");
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new BloomeryMenu(id, inventory, items, data, ContainerLevelAccess.create(level, worldPosition), this, worldPosition);
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public net.minecraft.nbt.CompoundTag getUpdateTag(net.minecraft.core.HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    /** Lit state for the block's look. */
    void syncLit(ServerLevel level) {
        BlockState s = getBlockState();
        if (s.hasProperty(BloomeryBlock.LIT) && s.getValue(BloomeryBlock.LIT) != lit) {
            level.setBlock(worldPosition, s.setValue(BloomeryBlock.LIT, lit), Block.UPDATE_ALL);
            BlockState up = level.getBlockState(worldPosition.above());
            if (up.is(s.getBlock())) level.setBlock(worldPosition.above(), up.setValue(BloomeryBlock.LIT, lit), Block.UPDATE_ALL);
        }
    }
}
