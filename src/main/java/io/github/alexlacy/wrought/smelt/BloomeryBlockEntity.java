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
import java.util.LinkedHashMap;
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
 * charcoal slot. The bottom layer's charcoal burns at the bellows' rate; when it is gone the column drops a layer and
 * that layer's pieces reach the hearth and smelt ({@link Bloomery#smelt}). Nothing moves while it is unlit; a layer
 * charged with no charcoal sinks after 1 charcoal's burn time, and an empty one drops straight through. The hearth holds one body of metal, split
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
    Map<String, Double> bloom = new LinkedHashMap<>(), pool = new LinkedHashMap<>();
    /** Slag trapped in the bloom: the mass-weighted sum of each smelt's bloom slag %, and its weight. */
    double bloomSlagSum, bloomSlagWeight;
    Map<String, Double> slag = new LinkedHashMap<>(), matte = new LinkedHashMap<>();
    double slagFeoGrams, slagOxideGrams;
    /** Frozen, waiting for their output slot to be free. */
    ItemStack pendingCake = ItemStack.EMPTY, pendingSlag = ItemStack.EMPTY, pendingMatte = ItemStack.EMPTY;
    /** Game hours each layer has spent lit in the reduction zone (the bottom 3 layers); it sinks with the layer. */
    double[] zoneHours = new double[LAYERS];
    /** Charcoal the bottom layer was charged with: the charge mix counts it while it burns down. */
    int bottomCharged;
    /** Game tests set this to record each smelt. */
    java.util.List<String> smeltLog;
    /** Per piece slot: the piece last seen there and its [kg as charged, kg dried, shaft heat MJ/kg], for the hearth ratio. */
    private final ItemStack[] shaftSeen = new ItemStack[LAYER_SLOTS];
    private final double[][] shaftInfo = new double[LAYER_SLOTS][];
    private long lastSplit = Long.MIN_VALUE / 2;
    private double lastSplitTemp = Double.NaN;
    private boolean needSplit;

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

    public boolean lit() {
        return lit;
    }

    boolean hasCharcoal() {
        for (int l = 0; l < LAYERS; l++) if (!items.getItem(charcoal(l)).isEmpty()) return true;
        return false;
    }

    /** Lights it, if there is charcoal in the shaft. */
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
    static double oreKg(ItemStack s, BloomeryConfig c) {
        PieceAssay a = s.get(OreComponents.ASSAY.get());
        if (a == null || a.metalShare() <= 0) return 0;
        return c.ingotKg() / a.metalShare() * s.getCount();
    }

    /** A piece's [kg as charged, kg dried by the upper shaft, shaft heat MJ per kg], cached per slot. */
    private double[] shaftInfo(int slot, ItemStack s, BloomeryConfig c) {
        if (shaftSeen[slot] == s && shaftInfo[slot] != null) return shaftInfo[slot];
        PieceAssay a = s.get(OreComponents.ASSAY.get());
        double[] info = {0, 0, 0};
        if (a != null && a.metalShare() > 0 && level != null) {
            var m = moles(a, c);
            var stacked = Bloomery.stack(m[0], RoastReactions.sorted(level.registryAccess()), Bloomery.STACK_TEMP_C, Bloomery.STACK_HOURS);
            info = new double[] {Bloomery.mass(m[0]) / 1000 * s.getCount(), Bloomery.mass(stacked) / 1000 * s.getCount(),
                    Bloomery.shaftHeatMjPerKg(m[0], stacked, c.smelt())};
        }
        shaftSeen[slot] = s;
        shaftInfo[slot] = info;
        return info;
    }

    /**
     * Charcoal per kg of dried ore over the bottom 3 layers once the shaft's heat is paid: what sets the hearth heat
     * (the same rule {@link Bloomery#smelt} uses per piece). 1 with no ore there.
     */
    public double effectiveRatio() {
        BloomeryConfig c = BloomerySettings.get();
        double coal = 0, dry = 0, heatCoal = 0;
        for (int l = Math.max(0, LAYERS - 3); l < LAYERS; l++) {
            coal += chargedCharcoal(l) * c.charcoalKg();
            for (int i = 0; i < 2; i++) {
                ItemStack p = items.getItem(piece(l, i));
                if (p.isEmpty()) continue;
                double[] info = shaftInfo(piece(l, i), p, c);
                dry += info[1];
                heatCoal += info[2] * info[0] / c.smelt().charcoalMj();
            }
        }
        return dry <= 0 ? 1.0 : Math.min(3.0, Math.max(0, coal - heatCoal) / dry);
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

    private boolean layerEmpty(int l) {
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

    void serverTick(ServerLevel level) {
        BloomeryConfig c = BloomerySettings.get();
        if (Double.isNaN(temp)) temp = c.ambientC();
        // an empty top layer takes charcoal from the fuel slot
        ItemStack fuel = items.getItem(FUEL);
        if (layerEmpty(0) && fuel.is(Items.CHARCOAL)) {
            int n = Math.min(c.maxCharcoalPerLayer(), fuel.getCount());
            items.setItem(charcoal(0), new ItemStack(Items.CHARCOAL, n));
            fuel.shrink(n);
            items.setItem(FUEL, fuel.isEmpty() ? ItemStack.EMPTY : fuel);
        }
        int speed = bellowsSpeed();
        if (lit && !hasCharcoal()) lit = false;
        double target = lit ? c.target(speed, effectiveRatio()) : c.ambientC();
        double tauTicks = (target > temp ? c.heatMinutes() : c.coolMinutes()) * 1200;
        temp += (target - temp) * (1 - Math.exp(-1 / tauTicks));
        bottomCharged = Math.max(bottomCharged, items.getItem(charcoal(LAYERS - 1)).getCount());
        if (lit) {
            for (int l = Math.max(0, LAYERS - 3); l < LAYERS; l++) if (!layerEmpty(l)) zoneHours[l] += 1.0 / c.ticksPerGameHour();
            burned += c.burn(speed) / c.ticksPerGameHour();
            int bottom = charcoal(LAYERS - 1);
            if (!items.getItem(bottom).isEmpty()) {
                while (burned >= c.charcoalKg() && !items.getItem(bottom).isEmpty()) {
                    burned -= c.charcoalKg();
                    ItemStack coal = items.getItem(bottom);
                    coal.shrink(1);
                    items.setItem(bottom, coal.isEmpty() ? ItemStack.EMPTY : coal);
                }
                if (items.getItem(bottom).isEmpty()) burned = 0;
            } else if (!bottomHasPieces()) {
                burned = 0;
            }
            // The column sinks only while lit: when the bottom layer's charcoal has burned, straight away for an empty
            // layer, and after 1 charcoal's burn for a layer charged with ore and no charcoal.
            for (int guard = 0; guard < LAYERS && !columnEmpty() && items.getItem(bottom).isEmpty(); guard++) {
                if (bottomHasPieces() && bottomCharged == 0) {
                    if (burned < c.charcoalKg()) break;
                    burned = 0;
                }
                sink(level, speed, c);
            }
        }
        if (needSplit || Math.abs(temp - lastSplitTemp) >= 10 && level.getGameTime() - lastSplit >= 20) split(level);
        freeze(c);
        setChanged();
    }

    /** The bottom layer's pieces reach the hearth; every layer drops one; the top is left empty. */
    void sink(ServerLevel level, int speed, BloomeryConfig c) {
        double ratio = ratio();
        for (int i = 0; i < 2; i++) {
            ItemStack p = items.getItem(piece(LAYERS - 1, i));
            if (!p.isEmpty()) smelt(level, p, ratio, speed, c);
        }
        for (int l = LAYERS - 1; l > 0; l--) {
            for (int i = 0; i < PER_LAYER; i++) items.setItem(l * PER_LAYER + i, items.getItem((l - 1) * PER_LAYER + i));
            zoneHours[l] = zoneHours[l - 1];
        }
        for (int i = 0; i < PER_LAYER; i++) items.setItem(i, ItemStack.EMPTY);
        zoneHours[0] = 0;
        bottomCharged = items.getItem(charcoal(LAYERS - 1)).getCount();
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

    void smelt(ServerLevel level, ItemStack piece, double ratio, int speed, BloomeryConfig c) {
        PieceAssay a = piece.get(OreComponents.ASSAY.get());
        if (a == null) return;
        if (temp < c.tooColdC()) {
            // too cold to reduce: it comes back out unchanged
            reject(piece.copy());
            return;
        }
        var reactions = RoastReactions.sorted(level.registryAccess());
        for (int k = 0; k < piece.getCount(); k++) {
            var m = moles(a, c);
            if (c.shaftHeatCostCPerKg() > 0) {
                double before = mass(m[0]), after = mass(Bloomery.stack(m[0], reactions, Bloomery.STACK_TEMP_C, Bloomery.STACK_HOURS));
                temp -= c.shaftHeatCostCPerKg() * Math.max(0, before - after) / 1000;
            }
            Float phi = piece.get(OreComponents.POROSITY.get());
            Bloomery.Result r = Bloomery.smelt(m[0], m[1], temp, ratio, c.burn(speed), zoneHours[LAYERS - 1], phi == null ? Double.NaN : phi,
                    reactions, c.smelt());
            if (smeltLog != null) smeltLog.add(String.format(java.util.Locale.ROOT, "T %.0f eff %.2f zone %.2f phi %.2f kept %.0f%%", temp, r.ratioEff(),
                    zoneHours[LAYERS - 1], r.porosity(), 100 * r.ironYield()));
            r.metal().forEach((el, g) -> pool.merge(el, g, Double::sum));
            if (r.form() == Bloomery.Form.BLOOM) {
                bloomSlagSum += r.bloomSlagPct() * r.metalGrams();
                bloomSlagWeight += r.metalGrams();
            }
            r.grams("slag").forEach((el, g) -> slag.merge(el, g, Double::sum));
            slagOxideGrams += r.slagGrams();
            slagFeoGrams += r.slagGrams() * r.slagFeoPct() / 100;
            r.grams("matte").forEach((el, g) -> matte.merge(el, g, Double::sum));
            if (!r.ledger().get("fume").isEmpty())
                level.sendParticles(ParticleTypes.LARGE_SMOKE, worldPosition.getX() + 0.5, worldPosition.getY() + 2.1, worldPosition.getZ() + 0.5, 6, 0.1, 0.1, 0.1, 0.02);
        }
        needSplit = true;
    }

    private static double mass(Map<String, Double> mol) {
        double g = 0;
        for (var e : mol.entrySet()) g += Math.max(0, e.getValue()) * Mineral.get(e.getKey()).molarMass();
        return g;
    }

    private void reject(ItemStack s) {
        if (items.getItem(OUT_SLAG).isEmpty()) items.setItem(OUT_SLAG, s);
        else if (level != null) Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, s);
    }

    /** Re-splits the hearth's metal at its temperature into bloom and pool. A pool that has frozen becomes a cake. */
    void split(ServerLevel level) {
        needSplit = false;
        lastSplit = level.getGameTime();
        lastSplitTemp = temp;
        Map<String, Double> body = new LinkedHashMap<>(bloom);
        pool.forEach((k, v) -> body.merge(k, v, Double::sum));
        if (HearthSplit.total(body) < 1e-6) return;
        HearthSplit.Split s = HearthSplit.split(body, temp);
        if (HearthSplit.total(pool) > 1e-6 && s.liquidGrams() < 1e-6 && pendingCake.isEmpty()) {
            // the pool froze where it lay: a cake under the bloom
            pendingCake = new ItemStack(BloomeryContent.METAL_CAKE.get());
            boolean iron = pool.getOrDefault("Fe", 0.0) > 0.5 * HearthSplit.total(pool);
            pendingCake.set(BloomeryContent.METAL.get(), MetalStack.of(iron ? MetalStack.Form.CAST_IRON : MetalStack.Form.CAKE, pool, 0, 0));
            pool.forEach((k, v) -> body.merge(k, -v, Double::sum));
            body.replaceAll((k, v) -> Math.max(0, v));
            bloom = body;
            pool = new LinkedHashMap<>();
        } else {
            bloom = new LinkedHashMap<>(s.solid());
            pool = new LinkedHashMap<>(s.liquid());
        }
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
        }
        if (temp < c.slagFreezeC() && HearthSplit.total(slag) > 1e-3 && pendingSlag.isEmpty()) {
            pendingSlag = new ItemStack(BloomeryContent.SLAG.get());
            double feo = slagOxideGrams > 0 ? 100 * slagFeoGrams / slagOxideGrams : 0;
            pendingSlag.set(BloomeryContent.METAL.get(), MetalStack.of(MetalStack.Form.SLAG, slag, 0, feo));
            slag = new LinkedHashMap<>();
            slagOxideGrams = slagFeoGrams = 0;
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

    /** Cold, preheating or smelting. */
    public enum Status { COLD, PREHEATING, SMELTING }

    public Status status() {
        if (!lit) return Status.COLD;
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
        var zh = in.read("zone_hours", Codec.DOUBLE.listOf()).orElse(java.util.List.of());
        for (int l = 0; l < LAYERS; l++) zoneHours[l] = l < zh.size() ? zh.get(l) : 0;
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
        out.store("zone_hours", Codec.DOUBLE.listOf(), java.util.Arrays.stream(zoneHours).boxed().toList());
    }

    /** What the menu keeps in step: hearth temperature, status, bellows speed, ratio ×100, pool grams. */
    final ContainerData data = new ContainerData() {
        @Override
        public int get(int i) {
            return switch (i) {
                case BloomeryMenu.TEMP -> (int) Math.round(temperature());
                case BloomeryMenu.STATUS -> status().ordinal();
                case BloomeryMenu.SPEED -> bellowsSpeed();
                case BloomeryMenu.RATIO -> (int) Math.round(effectiveRatio() * 100);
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
        return new BloomeryMenu(id, inventory, items, data, ContainerLevelAccess.create(level, worldPosition), this);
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
