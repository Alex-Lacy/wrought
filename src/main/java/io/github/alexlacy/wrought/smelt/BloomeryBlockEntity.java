package io.github.alexlacy.wrought.smelt;

import io.github.alexlacy.wrought.chem.Bloomery;
import io.github.alexlacy.wrought.chem.BloomeryConfig;
import io.github.alexlacy.wrought.chem.Element;
import io.github.alexlacy.wrought.chem.Mineral;
import io.github.alexlacy.wrought.chem.RoastReaction;
import io.github.alexlacy.wrought.hearth.GasFlow;
import io.github.alexlacy.wrought.hearth.Hearth;
import io.github.alexlacy.wrought.hearth.ShaftReduction;
import io.github.alexlacy.wrought.hearth.Thermo;
import io.github.alexlacy.wrought.ore.OreComponents;
import io.github.alexlacy.wrought.ore.PieceAssay;
import io.github.alexlacy.wrought.roast.RoastReactions;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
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
 * charcoal first rests on the bed for 1 charcoal's burn. Its pieces then reach the hearth. Every quarter hour each
 * layer's pieces react at that layer's temperature and gas ({@link ShaftReduction}). The hearth is the hearth model
 * ({@link Hearth}): pieces join its pool and sponge, it lays out bands, and the player taps them or pulls the bloom.
 * Its chemistry runs on a worker thread ({@link #WORKER}); the server tick queues work and takes in finished jobs, and
 * the screen shows the last finished state. A cold hearth's frozen bands come out as cakes. The hearth temperature
 * moves toward its target with a lag.
 */
public class BloomeryBlockEntity extends BlockEntity implements MenuProvider {
    public static final int LAYERS = 6, PER_LAYER = 3, LAYER_SLOTS = LAYERS * PER_LAYER;
    public static final int FUEL = LAYER_SLOTS, SIZE = FUEL + 1;
    /** Saves from before the outputs moved into the world held 4 output slots after the fuel. */
    static final int LEGACY_SIZE = FUEL + 5;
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
    /** The hearth (owned by the worker while a job runs); its last finished state as JSON, and what the screen shows of it. */
    private Hearth hearth;
    private String hearthJson;
    public HearthView hearthView = HearthView.EMPTY;
    /** Waiting for the worker, kept until a job has taken them in: pieces that reached the hearth, taps (hole cm), claims of the bloom. */
    final List<Arrival> arrivals = new ArrayList<>();
    final List<Double> taps = new ArrayList<>();
    int claims;
    /** Hours not yet stepped: the shaft's (while lit) and the hearth's; and the hearth °C at its last step. */
    double shaftHours, hearthHours;
    double lastHearthC = Double.NaN;
    private CompletableFuture<Job> job;
    /** Out of the hearth (tapped, spilled, dug out, the bloom, a piece too cold to smelt), to land in front with the next tick. */
    final List<ItemStack> drops = new ArrayList<>();
    /** A shovel asked for the cold hearth to be dug out. */
    boolean digRequested;
    /** Sulfur is burning off until this game time: the smoke turns yellow. */
    long sulfurUntil;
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
    private boolean viewDirty;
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

    /** Whether the front wall is whole (it must be, to light). */
    public boolean wallWhole() {
        BlockState s = getBlockState();
        return !s.hasProperty(BloomeryBlock.WALL) || s.getValue(BloomeryBlock.WALL) == BloomeryBlock.WALL_WHOLE;
    }

    /** Lights it, if the front wall is whole and there is charcoal in the shaft or the fuel bed. */
    public boolean light() {
        if (lit || !wallWhole() || !hasCharcoal()) return false;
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
            if (s.getBlock() instanceof BellowsBlock bellows && s.getValue(BellowsBlock.FACING) == d.getOpposite())
                best = Math.max(best, bellows.speed(s));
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
        pollJob(level, c);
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
                shaftHours += 0.25;
            }
        }
        if (hearthView.hasContents() || !arrivals.isEmpty()) hearthHours += 1.0 / c.ticksPerGameHour();
        if (job == null) startJob(level, c, speed);
        dropPending(level);
        if (viewDirty && level.getGameTime() - lastViewSync >= 10) {
            viewDirty = false;
            lastViewSync = level.getGameTime();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
        // a cold, unlit bloomery changes nothing and leaves its chunk clean; item changes mark it through the container
        if (lit || Math.abs(temp - c.ambientC()) > 0.01) setChanged();
    }

    // ------------------------------------------------------------------ the hearth, on a worker thread

    /** One thread for every bloomery's hearth: the server tick never waits on the chemistry. */
    static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "wrought-hearth");
        t.setDaemon(true);
        return t;
    });
    static final double ORE_BULK = Thermo.CONSTANTS.getAsJsonObject("smelt").get("ORE_BULK").getAsDouble();
    /** Below this the hearth is not stepped: everything in it is frozen (°C). */
    public static final double HEARTH_MIN_C = 600;
    /** The hearth is stepped again once its temperature has moved this far (°C), or every quarter hour while lit. */
    static final double HEARTH_DT_C = 5;
    public static final Hearth.Furnace FURNACE = Hearth.Furnace.standard();

    /** A piece that reached the hearth: its elements (upper case, mol, from {@link ShaftReduction#elementsOf}), trace elements, and the hearth's °C. */
    record Arrival(Map<String, Double> elements, Map<String, Double> traces, double tempC, boolean drip) {
        static final Codec<Arrival> CODEC = RecordCodecBuilder.create(i -> i.group(
                GRAMS.fieldOf("elements").forGetter(Arrival::elements),
                GRAMS.fieldOf("traces").forGetter(Arrival::traces),
                Codec.DOUBLE.fieldOf("temp_c").forGetter(Arrival::tempC),
                Codec.BOOL.optionalFieldOf("drip", false).forGetter(Arrival::drip)
        ).apply(i, Arrival::new));

        Arrival(Map<String, Double> elements, Map<String, Double> traces, double tempC) {
            this(elements, traces, tempC, false);
        }
    }

    /**
     * One band in the hearth: metal, slag or matte; its make-up in element grams, its mass and density (g/cm³), its
     * bottom and top (cm above the floor, liquids filling the bed's voids first), its liquid share, and whether it
     * is frozen.
     */
    public record Molten(String kind, Map<String, Double> grams, double totalGrams, double density, double bottomCm, double topCm,
                         double liquidShare, boolean frozen) {
        public double volume() {
            return totalGrams / density;
        }

        public boolean liquid() {
            return !frozen && liquidShare > 0;
        }
    }

    /** What would run out of a tap hole: one entry per band above it (frozen ones report 0 g). */
    public record TapOut(String kind, double grams, boolean frozen) {}

    /**
     * What the screen shows of the hearth's last finished state: every band, bottom first; the bloom's element
     * grams, the share of its mass in its pores (%), where it sits (cm) and the temperature it starts to melt at (°C,
     * NaN unknown); the grams in bands; the charcoal bed (kg) and its top (cm); the bowl's depth (cm).
     */
    public record HearthView(List<Molten> bands, Map<String, Double> bloom, double porePct, double bloomBaseCm, double bloomMeltsC,
                             double bandGrams, double bedKg, double bedTopCm, double depthCm) {
        static final HearthView EMPTY = new HearthView(List.of(), Map.of(), 0, 0, Double.NaN, 0, 0, 0, FURNACE.depthCm());

        boolean hasContents() {
            return bandGrams > 0.5 || !bloom.isEmpty();
        }

        /** The liquid bands, top (lightest) first. */
        public List<Molten> liquids() {
            List<Molten> out = new ArrayList<>();
            for (Molten m : bands) if (m.liquid()) out.addFirst(m);
            return out;
        }

        double liquidGrams() {
            double g = 0;
            for (Molten m : liquids()) g += m.totalGrams() * m.liquidShare();
            return g;
        }

        /** What tapping at holeCm would let out now, as Hearth.tap does it: each liquid band's liquid above the hole. */
        public List<TapOut> tapPreview(double holeCm) {
            List<TapOut> out = new ArrayList<>();
            for (int i = bands.size() - 1; i >= 0; i--) {
                Molten b = bands.get(i);
                if (b.topCm() <= holeCm || b.totalGrams() < 1e-3) continue;
                if (b.frozen()) {
                    out.add(new TapOut(b.kind(), 0, true));
                    continue;
                }
                double share = Math.min(1.0, (b.topCm() - Math.max(holeCm, b.bottomCm())) / Math.max(b.topCm() - b.bottomCm(), 1e-9));
                double g = b.totalGrams() * b.liquidShare() * share;
                if (g >= 0.5) out.add(new TapOut(b.kind(), g, false));
            }
            return out;
        }

        static HearthView of(Hearth h) {
            List<Molten> bands = new ArrayList<>();
            double total = 0;
            for (Hearth.Band b : h.bands) {
                if (b.kind.equals("gas") || b.mass < 1e-3) continue;
                total += b.mass;
                bands.add(new Molten(kindOf(b.kind), Hearth.grams(b.elements), b.mass, b.density > 0 ? b.density : 1, b.bottom, b.top,
                        Double.isFinite(b.liquidShare) ? b.liquidShare : 0, b.frozen));
            }
            Map<String, Double> bloom = Hearth.grams(h.sponge);
            double sponge = Hearth.massOf(h.sponge), pores = Hearth.massOf(h.pore) + Hearth.massOf(h.locked);
            double melts = h.cachedSolidus();
            return new HearthView(List.copyOf(bands), Map.copyOf(bloom), sponge + pores > 0 ? 100 * pores / (sponge + pores) : 0,
                    bloom.isEmpty() ? 0 : h.spongeBase(), Double.isNaN(melts) ? Double.NaN : melts - 273.15, total, h.bedKg, h.bedHeight(), h.f.depthCm());
        }
    }

    /** A band or cake kind as metal, slag or matte. */
    static String kindOf(String kind) {
        if (kind.startsWith("metal")) return "metal";
        if (kind.startsWith("sulfide") || kind.startsWith("matte")) return "matte";
        return "slag";
    }

    /** One shaft piece's step for the worker: the stack it came from, its state, its layer's °C and CO₂:CO. */
    record ShaftTask(ItemStack stack, Bloomery.ShaftState st, double tempC, double co2co) {}

    /** One batch of hearth work, built on the server thread and run on the worker. */
    static final class Job {
        Hearth hearth;
        List<ShaftTask> shaft = List.of();
        double shaftDt, gasStrength, shaftGasMolEach;
        List<RoastReaction> reactions = List.of();
        BloomeryConfig.Smelt k;
        List<Arrival> arrivals = List.of();
        List<Double> taps = List.of();
        int claims;
        boolean step, dig;
        double dtH, tK, gasMol, bedKg;
        // results
        final List<Hearth.Cake> cakes = new ArrayList<>();
        /** Blooms pulled out (one per claim). */
        final List<Hearth.Bloom> blooms = new ArrayList<>();
        /** Whether sulfur went up the stack this job. */
        boolean sulfur;
        /** Per shaft task, what dripped out of it (mol), joining the hearth once its piece is found again. */
        final List<Map<String, Double>> drips = new ArrayList<>();
        String json;
        HearthView view;
        double bedUsed;
        boolean fumed;
        long nanos;
        RuntimeException error;

        void run() {
            long t0 = System.nanoTime();
            try {
                for (ShaftTask t : shaft) {
                    double o0 = t.st().oRemoved, s0 = t.st().fumed.getOrDefault("S", 0.0);
                    ShaftReduction.step(t.st(), t.tempC(), shaftDt, t.co2co(), gasStrength, shaftGasMolEach, reactions, k);
                    t.st().oStep = t.st().oRemoved - o0;
                    // whatever melted in the piece trickles down to the hearth instead of riding it
                    drips.add(ShaftReduction.drip(t.st(), t.tempC()));
                    if (t.st().fumed.getOrDefault("S", 0.0) > s0 + 1e-6) sulfur = true;
                }
                double hs0 = hearth.fume.getOrDefault("S", 0.0);
                hearth.bedKg = bedKg;
                double fume0 = total(hearth.fume);
                // the player acted on the layout they saw: taps and claims first
                for (double h : taps) cakes.addAll(hearth.tap(h));
                for (int i = 0; i < claims; i++) blooms.add(hearth.claimBloom(cakes));
                for (Arrival a : arrivals) {
                    if (a.drip()) {
                        // liquid that dripped from the shaft joins the pool as it is
                        hearth.add(new LinkedHashMap<>(a.elements()), null);
                        continue;
                    }
                    var mn = ShaftReduction.metalNow(a.elements(), a.tempC());
                    Map<String, Double> el = new LinkedHashMap<>(mn.elements());
                    a.traces().forEach((e, v) -> el.merge(e, v, Double::sum));
                    hearth.add(el, mn.metal().isEmpty() ? null : new LinkedHashMap<>(mn.metal()));
                }
                if (step) hearth.step(dtH, tK, null, gasMol);
                if (dig) cakes.addAll(hearth.digOut());
                if (!hearth.sponge.isEmpty()) hearth.solidus();
                bedUsed = Math.max(0, bedKg - hearth.bedKg);
                if (hearth.fume.getOrDefault("S", 0.0) > hs0 + 1e-6) sulfur = true;
                fumed = total(hearth.fume) > fume0 + 1e-9;
                json = hearth.save().toString();
                view = HearthView.of(hearth);
            } catch (RuntimeException e) {
                error = e;
            }
            nanos = System.nanoTime() - t0;
        }

        static double total(Map<String, Double> m) {
            double s = 0;
            for (double v : m.values()) s += v;
            return s;
        }
    }

    private Hearth hearth() {
        if (hearth == null) {
            if (hearthJson != null) {
                try {
                    hearth = Hearth.load(FURNACE, JsonParser.parseString(hearthJson).getAsJsonObject());
                } catch (RuntimeException e) {
                    io.github.alexlacy.wrought.Wrought.LOGGER.error("[wrought] Bloomery at {}: could not read its hearth, starting empty: {}", worldPosition, e.toString());
                }
            }
            if (hearth == null) hearth = new Hearth(FURNACE, temperature() + 273.15);
        }
        return hearth;
    }

    /** Charcoal in the fuel bed (kg). */
    private double fuelKg(BloomeryConfig c) {
        ItemStack fuel = items.getItem(FUEL);
        return fuel.is(Items.CHARCOAL) ? Math.max(0, fuel.getCount() * c.charcoalKg() - fuelBurned) : 0;
    }

    /** A shaft layer's height (cm): its charcoal and ore at their bulk densities. */
    private double layerHeightCm(int l, BloomeryConfig c) {
        double cm3 = items.getItem(charcoal(l)).getCount() * c.charcoalKg() * 1000 / Hearth.CHARCOAL_BULK;
        for (int i = 0; i < 2; i++) {
            ItemStack p = items.getItem(piece(l, i));
            if (!p.isEmpty()) cm3 += shaftInfo(piece(l, i), p, c)[0] * 1000 / ORE_BULK;
        }
        return Math.max(cm3 / FURNACE.areaCm2(), 2.0);
    }

    private boolean anyPiece() {
        for (int l = 0; l < LAYERS; l++)
            for (int i = 0; i < 2; i++) if (!items.getItem(piece(l, i)).isEmpty()) return true;
        return false;
    }

    /** Starts a worker job when there is anything to do: a shaft step, arrivals, taps, claims, the hearth's own step, or digging out a cold hearth. */
    private void startJob(ServerLevel level, BloomeryConfig c, int speed) {
        if (!anyPiece()) shaftHours = 0;
        boolean contents = hearthView.hasContents() || !arrivals.isEmpty();
        boolean hot = temp >= HEARTH_MIN_C;
        boolean stepIt = contents && hot && (!arrivals.isEmpty() || (lit ? hearthHours >= 0.25 : Math.abs(temp - lastHearthC) > HEARTH_DT_C)
                || Double.isNaN(lastHearthC));
        boolean dig = digRequested && !lit && temp < COLD_C;
        if (shaftHours <= 0 && !stepIt && !dig && taps.isEmpty() && claims == 0) return;
        Job j = new Job();
        j.hearth = hearth();
        j.k = c.smelt();
        if (shaftHours > 0) {
            double hours = shaftHours;
            shaftHours = 0;
            double gasMol = c.burn(speed) * hours * 1000 / 12.011 * GAS_PER_C;
            List<Bloomery.ShaftState> states = new ArrayList<>();
            List<GasFlow.Layer> profile = new ArrayList<>();
            for (int l = LAYERS - 1; l >= 0; l--) {
                double oStep = 0;
                for (int i = 0; i < 2; i++) {
                    ItemStack p = items.getItem(piece(l, i));
                    Bloomery.ShaftState st = p.isEmpty() ? null : state(p, c);
                    if (st != null) oStep += st.oStep;
                }
                profile.add(new GasFlow.Layer(layerTemp(temp, l, c) + 273.15, layerHeightCm(l, c), oStep, c.burn(speed) * hours * 1000 / 12.011));
            }
            List<Double> co2co = GasFlow.shaftProfile(profile, GasFlow.R_COMB);
            List<ShaftTask> tasks = new ArrayList<>();
            for (int l = 0; l < LAYERS; l++) {
                boolean zone = l >= LAYERS - 3;
                for (int i = 0; i < 2; i++) {
                    int slot = piece(l, i);
                    ItemStack p = items.getItem(slot);
                    if (p.isEmpty()) continue;
                    Bloomery.ShaftState st = state(p, c);
                    if (st == null) continue;
                    if (zone) st.zoneHours += hours;
                    st.charcoalKg += zoneCharcoal[slot] / p.getCount();
                    zoneCharcoal[slot] = 0;
                    tasks.add(new ShaftTask(p, st, layerTemp(temp, l, c), co2co.get(LAYERS - 1 - l)));
                    states.add(st);
                }
            }
            j.shaft = tasks;
            j.shaftDt = hours;
            j.gasStrength = Bloomery.gas(effectiveRatio(), c.smelt());
            j.shaftGasMolEach = gasMol / Math.max(1, tasks.size());
            j.reactions = RoastReactions.sorted(level.registryAccess());
        }
        j.arrivals = List.copyOf(arrivals);
        j.taps = List.copyOf(taps);
        j.claims = claims;
        j.dig = dig;
        if (dig) digRequested = false;
        j.step = stepIt;
        j.tK = temp + 273.15;
        j.dtH = hearthHours;
        j.gasMol = lit ? c.burn(speed) * hearthHours * 1000 / 12.011 * GAS_PER_C : 0;
        j.bedKg = fuelKg(c);
        if (stepIt) {
            hearthHours = 0;
            lastHearthC = temp;
        }
        job = CompletableFuture.supplyAsync(() -> {
            j.run();
            return j;
        }, WORKER);
    }

    /** Moles of gas per mole of carbon burned at the tuyere (CO and the air's nitrogen). */
    static final double GAS_PER_C = 2.88;

    /** Takes in a finished job: shaft states back onto their pieces, the hearth's new state, its cakes and the bed it used. */
    private void pollJob(ServerLevel level, BloomeryConfig c) {
        if (job == null || !job.isDone()) return;
        Job j = job.join();
        job = null;
        apply(level, j, c);
    }

    /** Game tests: waits for the job in flight, if any, and takes it in. */
    void finishJobForTest(ServerLevel level) {
        if (job == null) return;
        Job j = job.join();
        job = null;
        apply(level, j, BloomerySettings.get());
    }

    /** Game tests: every gram in the hearth by element (pool, sponge, pores, fume) and in pieces waiting to join it. */
    Map<String, Double> hearthGramsForTest(ServerLevel level) {
        finishJobForTest(level);
        Hearth h = hearth();
        Map<String, Double> mol = new LinkedHashMap<>();
        for (Map<String, Double> m : List.of(h.pool, h.sponge, h.pore, h.locked, h.fume)) m.forEach((e, v) -> mol.merge(e, v, Double::sum));
        for (Arrival a : arrivals) {
            a.elements().forEach((e, v) -> mol.merge(e, v, Double::sum));
            a.traces().forEach((e, v) -> mol.merge(e, v, Double::sum));
        }
        return Hearth.grams(mol);
    }

    /** Game tests: element moles (upper case) poured straight into the hearth, as if a piece of them had arrived. */
    void addToHearthForTest(Map<String, Double> elements) {
        arrivals.add(new Arrival(new LinkedHashMap<>(elements), Map.of(), temperature()));
    }

    private void apply(ServerLevel level, Job j, BloomeryConfig c) {
        arrivals.subList(0, Math.min(j.arrivals.size(), arrivals.size())).clear();
        taps.subList(0, Math.min(j.taps.size(), taps.size())).clear();
        claims = Math.max(0, claims - j.claims);
        if (j.error != null) {
            // the hearth may be half changed: go back to its last good state; what this job carried is dropped so it cannot fail again
            io.github.alexlacy.wrought.Wrought.LOGGER.error("[wrought] Bloomery at {}: the hearth failed ({} pieces, {} taps, {} claims dropped): {}", worldPosition,
                    j.arrivals.size(), j.taps.size(), j.claims, j.error.toString());
            hearth = null;
            return;
        }
        for (int k = 0; k < j.shaft.size(); k++) {
            ShaftTask t = j.shaft.get(k);
            for (int l = 0; l < LAYERS; l++)
                for (int i = 0; i < 2; i++)
                    if (items.getItem(piece(l, i)) == t.stack()) {
                        write(t.stack(), t.st(), c);
                        // its drip joins the hearth with the next job; a piece no longer there keeps it (its state was not written)
                        Map<String, Double> drip = k < j.drips.size() ? j.drips.get(k) : Map.of();
                        if (!drip.isEmpty()) arrivals.add(new Arrival(new LinkedHashMap<>(drip), Map.of(), temperature(), true));
                    }
        }
        hearthJson = j.json;
        hearthView = j.view;
        if (j.bedUsed > 0) burnFuel(j.bedUsed, c);
        for (Hearth.Cake cake : j.cakes) output(cake);
        for (Hearth.Bloom b : j.blooms) popBloom(b);
        if (j.sulfur) sulfurUntil = level.getGameTime() + 1200;
        if (!j.cakes.isEmpty() && j.taps.size() > 0) lavaAtFront(level);
        if (j.fumed)
            level.sendParticles(ParticleTypes.LARGE_SMOKE, worldPosition.getX() + 0.5, worldPosition.getY() + 2.1, worldPosition.getZ() + 0.5, 6, 0.1, 0.1, 0.1, 0.02);
        if (j.nanos > 500_000_000L)
            io.github.alexlacy.wrought.Wrought.LOGGER.warn("[wrought] Bloomery at {}: a hearth job took {} ms", worldPosition, j.nanos / 1_000_000);
        viewDirty = true;
        setChanged();
    }

    /**
     * A cake out of the hearth lands in front as its kind: metal (cast iron when mostly iron), slag or matte. It leaves
     * at the hearth's temperature; one dug from a cold hearth carries no heat.
     */
    private void output(Hearth.Cake cake) {
        Map<String, Double> g = new LinkedHashMap<>(Hearth.grams(cake.elements()));
        double total = g.values().stream().mapToDouble(Double::doubleValue).sum();
        if (total < 0.5) return;
        ItemStack s;
        switch (kindOf(cake.kind())) {
            case "metal" -> {
                s = new ItemStack(BloomeryContent.METAL_CAKE.get());
                boolean iron = g.getOrDefault("Fe", 0.0) > 0.5 * total;
                s.set(BloomeryContent.METAL.get(), MetalStack.of(iron ? MetalStack.Form.CAST_IRON : MetalStack.Form.CAKE, g, 0, 0));
            }
            case "matte" -> {
                s = new ItemStack(BloomeryContent.MATTE.get());
                s.set(BloomeryContent.METAL.get(), MetalStack.of(MetalStack.Form.MATTE, g, 0, 0));
            }
            default -> {
                s = new ItemStack(BloomeryContent.SLAG.get());
                double feo = 100 * g.getOrDefault("Fe", 0.0) * 71.844 / 55.845 / total;
                s.set(BloomeryContent.METAL.get(), MetalStack.of(MetalStack.Form.SLAG, g, 0, Math.min(100, feo)));
            }
        }
        if (level != null && temperature() >= COLD_C) s.set(BloomeryContent.HOT.get(), new Hot(temperature(), level.getGameTime()));
        drops.add(s);
    }

    /** The bloom pulled from the hearth pops out in front, as hot as the hearth. */
    private void popBloom(Hearth.Bloom b) {
        Map<String, Double> metal = Hearth.grams(b.metal());
        double g = metal.values().stream().mapToDouble(Double::doubleValue).sum(), pores = Hearth.massOf(b.pores());
        if (g < 1) return;
        ItemStack s = new ItemStack(BloomeryContent.BLOOM.get());
        s.set(BloomeryContent.METAL.get(), MetalStack.of(MetalStack.Form.BLOOM, metal, 100 * pores / (g + pores), 0));
        if (level != null) s.set(BloomeryContent.HOT.get(), new Hot(temperature(), level.getGameTime()));
        drops.add(s);
    }

    /** The front of the hearth: where things land, a little out from the arch. */
    private net.minecraft.world.phys.Vec3 front() {
        Direction f = getBlockState().hasProperty(BloomeryBlock.FACING) ? getBlockState().getValue(BloomeryBlock.FACING) : Direction.NORTH;
        return new net.minecraft.world.phys.Vec3(worldPosition.getX() + 0.5 + 0.75 * f.getStepX(), worldPosition.getY() + 0.25, worldPosition.getZ() + 0.5 + 0.75 * f.getStepZ());
    }

    /** What is waiting lands in front, thrown a little outward. */
    private void dropPending(ServerLevel level) {
        if (drops.isEmpty()) return;
        var at = front();
        Direction f = getBlockState().hasProperty(BloomeryBlock.FACING) ? getBlockState().getValue(BloomeryBlock.FACING) : Direction.NORTH;
        for (ItemStack s : drops) {
            var e = new net.minecraft.world.entity.item.ItemEntity(level, at.x, at.y, at.z, s, 0.12 * f.getStepX(), 0.15, 0.12 * f.getStepZ());
            e.setDefaultPickUpDelay();
            level.addFreshEntity(e);
        }
        drops.clear();
        setChanged();
    }

    /** Liquid running out of the tap: lava drips and a hiss at the front. */
    private void lavaAtFront(ServerLevel level) {
        var at = front();
        level.sendParticles(ParticleTypes.LAVA, at.x, at.y + 0.1, at.z, 8, 0.1, 0.05, 0.1, 0.0);
        level.sendParticles(ParticleTypes.DRIPPING_LAVA, at.x, at.y + 0.2, at.z, 6, 0.1, 0.05, 0.1, 0.0);
        level.playSound(null, worldPosition, net.minecraft.sounds.SoundEvents.LAVA_POP, net.minecraft.sounds.SoundSource.BLOCKS, 1f, 0.8f);
    }

    /** Opens tap hole {@code hole} (0 lowest): the liquid above it runs out. */
    public void tap(int hole) {
        if (hole < 0 || hole >= FURNACE.holesCm().size()) return;
        taps.add(FURNACE.holesCm().get(hole));
        setChanged();
    }

    /** The front wall is broken open: the fire goes out, clay falls, and the worker pulls the bloom (liquid above its base spills out too). */
    void breakFront(ServerLevel level) {
        BlockState st = getBlockState();
        if (st.hasProperty(BloomeryBlock.WALL)) level.setBlock(worldPosition, st.setValue(BloomeryBlock.WALL, 0), Block.UPDATE_ALL);
        lit = false;
        claims++;
        drops.add(new ItemStack(Items.CLAY_BALL, BloomeryBlock.WALL_DROPS));
        level.playSound(null, worldPosition, net.minecraft.sounds.SoundEvents.DECORATED_POT_SHATTER, net.minecraft.sounds.SoundSource.BLOCKS, 1f, 0.7f);
        viewDirty = true;
        setChanged();
    }

    /** A shovel at the open front of a cold hearth: its frozen bands come out with the next job. Returns whether there is anything to dig. */
    boolean digOut() {
        if (hearthView.bandGrams() <= 0.5 && arrivals.isEmpty()) return false;
        digRequested = true;
        setChanged();
        return true;
    }

    /**
     * Charcoal or a piece dropped into the shaft mouth: onto the top of the charge (the highest filled layer, if it
     * has room for it), else a new layer above it. Returns whether it went in.
     */
    boolean charge(ItemStack held) {
        BloomeryConfig c = BloomerySettings.get();
        boolean coal = held.is(Items.CHARCOAL);
        if (!coal && !BloomeryMenu.isPiece(held)) return false;
        int top = LAYERS;
        for (int l = 0; l < LAYERS; l++)
            if (!layerEmpty(l)) {
                top = l;
                break;
            }
        for (int l : new int[] {top, top - 1}) {
            if (l < 0 || l >= LAYERS) continue;
            if (coal) {
                ItemStack there = items.getItem(charcoal(l));
                if (there.getCount() >= c.maxCharcoalPerLayer()) continue;
                items.setItem(charcoal(l), new ItemStack(Items.CHARCOAL, there.getCount() + 1));
            } else {
                int free = items.getItem(piece(l, 0)).isEmpty() ? 0 : items.getItem(piece(l, 1)).isEmpty() ? 1 : -1;
                if (free < 0) continue;
                ItemStack one = held.copyWithCount(1);
                one.remove(BloomeryContent.SHAFT.get());
                items.setItem(piece(l, free), one);
            }
            if (l == LAYERS - 1) bottomCharged = Math.max(bottomCharged, items.getItem(charcoal(l)).getCount());
            setChanged();
            return true;
        }
        return false;
    }

    /** One step of {@code hours} for every piece in the shaft (game tests): queued for the worker with the next job. */
    void shaftStep(ServerLevel level, double hours, BloomeryConfig c) {
        shaftHours += hours;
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

    /** A piece reaches the hearth: too cold and it comes back out; otherwise it waits for the worker to join the hearth. */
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
            Bloomery.ShaftState st = state(piece, c);
            if (st == null) {
                // no metal in it to smelt: it comes back out as it went in
                ItemStack back = piece.copyWithCount(1);
                back.remove(BloomeryContent.SHAFT.get());
                reject(back);
                continue;
            }
            if (c.shaftHeatCostCPerKg() > 0) temp -= c.shaftHeatCostCPerKg() * Math.max(0, st.massInKg - st.massKg());
            Map<String, Double> traces = new LinkedHashMap<>();
            moles(a, c)[1].forEach((el, n) -> traces.merge(el.toUpperCase(java.util.Locale.ROOT), n, Double::sum));
            arrivals.add(new Arrival(ShaftReduction.elementsOf(st), traces, temp));
            if (smeltLog != null) smeltLog.add(String.format(java.util.Locale.ROOT, "T %.0f zone %.2f phi %.2f reduced %.2f", temp, st.zoneHours, st.phi, reduced(st)));
        }
        viewDirty = true;
    }

    private void reject(ItemStack s) {
        drops.add(s);
    }

    /** The hearth's liquids as they stand, lightest (top) first. */
    public List<Molten> molten() {
        return hearthView.liquids();
    }

    /** The bloom's element grams. */
    public Map<String, Double> bloomGrams() {
        return hearthView.bloom();
    }

    /** What is held in the bloom's pores (slag, matte or metal that did not drain), % of its mass. */
    public double bloomSlagPct() {
        return hearthView.porePct();
    }

    /** What a piece in the shaft has become: its mass now and as charged (kg), whether it is dried, and the share of its reducible oxygen given up. */
    public record PieceView(double kgNow, double kgCharged, boolean dried, double reduced) {}

    /** The share of the oxygen a piece can give up at its layer's gas that it has given up. */
    static double reduced(Bloomery.ShaftState st) {
        if (st.oRemoved <= 0) return 0;
        double left = Double.isNaN(st.oEq) ? 0 : Math.max(0, ShaftReduction.elementsOf(st).getOrDefault("O", 0.0) - st.oEq);
        return st.oRemoved / (st.oRemoved + left);
    }

    public static PieceView view(ItemStack p) {
        BloomeryConfig c = BloomerySettings.get();
        Bloomery.ShaftState st = state(p, c);
        if (st == null) return null;
        boolean dried = true;
        for (var e : st.mol.entrySet())
            if (e.getValue() > 1e-9 && io.github.alexlacy.wrought.chem.Formula.atoms(Mineral.get(e.getKey()).formula()).containsKey("H")) dried = false;
        ShaftData d = p.get(BloomeryContent.SHAFT.get());
        double now = st.massKg() - Hearth.massOf(st.dripped) / 1000;
        return new PieceView(now, d == null ? now : st.massInKg, dried, reduced(st));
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
        Containers.dropContents(level, pos, items);
        for (ItemStack s : drops) Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, s);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        NonNullList<ItemStack> list = NonNullList.withSize(LEGACY_SIZE, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(in, list);
        for (int i = 0; i < SIZE; i++) items.setItem(i, list.get(i));
        drops.clear();
        // an older save's output slots: their contents land in front
        for (int i = SIZE; i < LEGACY_SIZE; i++) if (!list.get(i).isEmpty() && !list.get(i).is(BloomeryContent.BLOOM.get())) drops.add(list.get(i));
        drops.addAll(in.read("drops", ItemStack.OPTIONAL_CODEC.listOf()).orElse(List.of()).stream().filter(x -> !x.isEmpty()).toList());
        for (String old : new String[] {"pending_cake", "pending_slag", "pending_matte"})
            in.read(old, ItemStack.OPTIONAL_CODEC).filter(x -> !x.isEmpty()).ifPresent(drops::add);
        digRequested = in.getBooleanOr("dig", false);
        sulfurUntil = in.getLongOr("sulfur_until", 0);
        lit = in.getBooleanOr("lit", false);
        temp = in.getDoubleOr("temp", Double.NaN);
        burned = in.getDoubleOr("burned", 0);
        fuelBurned = in.getDoubleOr("fuel_burned", 0);
        restBurned = in.getDoubleOr("rest_burned", 0);
        stepTicks = in.getIntOr("step_ticks", 0);
        var zc = in.read("zone_charcoal", Codec.DOUBLE.listOf()).orElse(java.util.List.of());
        for (int i = 0; i < LAYER_SLOTS; i++) zoneCharcoal[i] = i < zc.size() ? zc.get(i) : 0;
        bottomCharged = in.getIntOr("bottom_charged", 0);
        String json = in.getStringOr("hearth", "");
        if (job == null) {
            hearthJson = json.isEmpty() ? null : json;
            hearth = null;
        }
        hearthView = HearthView.EMPTY;
        if (hearthJson != null) {
            try {
                hearthView = HearthView.of(Hearth.load(FURNACE, JsonParser.parseString(hearthJson).getAsJsonObject()));
            } catch (RuntimeException e) {
                io.github.alexlacy.wrought.Wrought.LOGGER.error("[wrought] Bloomery at {}: could not read its hearth: {}", worldPosition, e.toString());
            }
        }
        arrivals.clear();
        arrivals.addAll(in.read("arrivals", Arrival.CODEC.listOf()).orElse(List.of()));
        taps.clear();
        taps.addAll(in.read("taps", Codec.DOUBLE.listOf()).orElse(List.of()));
        claims = in.getIntOr("claims", 0);
        shaftHours = in.getDoubleOr("shaft_hours", 0);
        hearthHours = in.getDoubleOr("hearth_hours", 0);
        lastHearthC = in.getDoubleOr("last_hearth_c", Double.NaN);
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
        out.store("drops", ItemStack.OPTIONAL_CODEC.listOf(), List.copyOf(drops));
        out.putBoolean("dig", digRequested);
        out.putLong("sulfur_until", sulfurUntil);
        out.putInt("bottom_charged", bottomCharged);
        out.putDouble("fuel_burned", fuelBurned);
        out.putDouble("rest_burned", restBurned);
        out.putInt("step_ticks", stepTicks);
        out.store("zone_charcoal", Codec.DOUBLE.listOf(), java.util.Arrays.stream(zoneCharcoal).boxed().toList());
        // the hearth as of its last finished job; what a running job carries is still in the queues below
        if (hearthJson != null) out.putString("hearth", hearthJson);
        out.store("arrivals", Arrival.CODEC.listOf(), List.copyOf(arrivals));
        out.store("taps", Codec.DOUBLE.listOf(), List.copyOf(taps));
        out.putInt("claims", claims);
        out.putDouble("shaft_hours", shaftHours);
        out.putDouble("hearth_hours", hearthHours);
        if (!Double.isNaN(lastHearthC)) out.putDouble("last_hearth_c", lastHearthC);
    }

    /** What the menu keeps in step: hearth temperature, status, bellows speed, ratio ×100, liquid grams. */
    final ContainerData data = new ContainerData() {
        @Override
        public int get(int i) {
            return switch (i) {
                case BloomeryMenu.TEMP -> (int) Math.round(temperature());
                case BloomeryMenu.STATUS -> status().ordinal();
                case BloomeryMenu.SPEED -> bellowsSpeed();
                case BloomeryMenu.RATIO -> zoneHasOre() ? (int) Math.round(effectiveRatio() * 100) : -1;
                case BloomeryMenu.POOL -> (int) Math.min(Short.MAX_VALUE, Math.round(hearthView.liquidGrams()));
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

    /** The block's look: lit, its glow from the hearth's heat, yellow smoke while sulfur burns off (both halves). */
    void syncState(ServerLevel level) {
        BlockState s = getBlockState();
        if (!s.hasProperty(BloomeryBlock.LIT)) return;
        int heat = BloomeryBlock.heatOf(temperature());
        boolean sulfur = lit && level.getGameTime() < sulfurUntil;
        if (s.getValue(BloomeryBlock.LIT) == lit && s.getValue(BloomeryBlock.HEAT) == heat && s.getValue(BloomeryBlock.SULFUR) == sulfur) return;
        level.setBlock(worldPosition, s.setValue(BloomeryBlock.LIT, lit).setValue(BloomeryBlock.HEAT, heat).setValue(BloomeryBlock.SULFUR, sulfur), Block.UPDATE_ALL);
        BlockState up = level.getBlockState(worldPosition.above());
        if (up.is(s.getBlock()))
            level.setBlock(worldPosition.above(), up.setValue(BloomeryBlock.LIT, lit).setValue(BloomeryBlock.HEAT, heat).setValue(BloomeryBlock.SULFUR, sulfur), Block.UPDATE_ALL);
    }
}
