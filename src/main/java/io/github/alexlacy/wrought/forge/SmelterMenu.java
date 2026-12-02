package io.github.alexlacy.wrought.forge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;

/**
 * The smelter's screen: what an empty hand on the smelter shows, in place of a paragraph of chat. It holds no items
 * and changes nothing; it is a window onto the shaft that stays up to date while it is open. Everything it shows
 * travels as the small numbers a menu keeps in step by itself (each fits in a short), so there is no packet of its own.
 */
public class SmelterMenu extends AbstractContainerMenu {
    public static final int HEIGHT = 0, TEMPERATURE = 1, FLAGS = 2, BLAST = 3, FUEL = 4, FUEL_MAX = 5, MINUTES = 6, METAL = 7, CAPACITY = 8, POOL = 9, PIECES = 10,
            SLAG = 11, WEAR = 12, STATE = 13, SOLIDUS = 14, LIQUIDUS = 15, COLOUR_HIGH = 16, COLOUR_LOW = 17, MELTS_AT = 18, FIRST_ELEMENT = 19;
    /** How many of the pool's elements are sent (the largest), as pairs of which element and its share in ten-thousandths. */
    public static final int ELEMENTS = 12;
    /** The same for the charge that has not melted yet, all its pieces taken together. */
    public static final int FIRST_UNMELTED = FIRST_ELEMENT + 2 * ELEMENTS, UNMELTED = 6;
    public static final int SIZE = FIRST_UNMELTED + 2 * UNMELTED;
    /** A part smaller than this share of the melt is too little to change anything a player would notice: it is not listed by name. */
    public static final double TRACE = 0.0002;
    public static final int LIT = 1, TAP_OPEN = 2, SLAG_OPEN = 4, FUMES = 8, OVERHEATED = 16;

    /** Every element a melt can hold, in an order both sides agree on, so one can be sent as a number. */
    public static final List<String> KNOWN = known();

    private static List<String> known() {
        List<String> out = new ArrayList<>(new TreeSet<>(Metal.NAMES.keySet()));
        out.addAll(new TreeSet<>(Additives.keys()));
        return List.copyOf(out);
    }

    private final ContainerLevelAccess access;
    private final ContainerData data;

    public SmelterMenu(int id, Inventory inventory) {
        this(id, ContainerLevelAccess.NULL, new SimpleContainerData(SIZE));
    }

    public SmelterMenu(int id, ContainerLevelAccess access, ContainerData data) {
        super(Forge.SMELTER_MENU.get(), id);
        this.access = access;
        this.data = data;
        addDataSlots(data);
    }

    /** The numbers of a smelter, read fresh each time the menu looks. */
    public static ContainerData of(SmelterBlockEntity be) {
        return new ContainerData() {
            @Override
            public int get(int i) {
                return read(be, i);
            }

            @Override
            public void set(int i, int value) {}

            @Override
            public int getCount() {
                return SIZE;
            }
        };
    }

    static int read(SmelterBlockEntity be, int i) {
        double[] range = be.poolRange();
        switch (i) {
            case HEIGHT: return be.height;
            case TEMPERATURE: return (int) Math.round(be.temperature);
            case FLAGS: return (be.lit ? LIT : 0) | (be.open ? TAP_OPEN : 0) | (be.slagOpen ? SLAG_OPEN : 0) | (be.fumesTrapped() ? FUMES : 0) | (be.overheated() > 50 ? OVERHEATED : 0);
            case BLAST: return (int) Math.round(100 * be.blast);
            case FUEL: return (int) Math.round(10 * be.carbon);
            case FUEL_MAX: return SmelterBlockEntity.FUEL_LAYER * be.height;
            case MINUTES: return be.lit && be.burnRate() > 0 ? (int) Math.min(30000, Math.round(10 * be.carbon / be.burnRate() / 60)) : -1;
            case METAL: return be.metalNuggets();
            case CAPACITY: return be.capacity();
            case POOL: return be.poolNuggets();
            case PIECES: return be.pieces.size();
            case SLAG: return be.dross;
            case WEAR: return (int) Math.round(1000 * Math.min(1, be.wear));
            case STATE: return be.poolState().ordinal();
            case SOLIDUS: return Double.isNaN(range[0]) ? -1 : (int) Math.round(range[0]);
            case LIQUIDUS: return Double.isNaN(range[1]) ? -1 : (int) Math.round(range[1]);
            case COLOUR_HIGH: return be.poolNuggets() > 0 ? be.poolMetal().colour() >> 16 & 0xFF : 0;
            case COLOUR_LOW: return be.poolNuggets() > 0 ? be.poolMetal().colour() & 0xFFFF : 0;
            case MELTS_AT: return Double.isNaN(be.meltsAt()) ? -1 : (int) Math.round(be.meltsAt());
            default:
        }
        if (i < FIRST_ELEMENT || i >= SIZE) return 0;
        if (i < FIRST_UNMELTED) return part(be.pool, i - FIRST_ELEMENT);
        Map<String, Double> solid = new LinkedHashMap<>();
        for (var p : be.pieces) for (var e : p.metal().composition().entrySet()) solid.merge(e.getKey(), e.getValue() * p.nuggets(), Double::sum);
        return part(solid, i - FIRST_UNMELTED);
    }

    /** The n-th largest part of a mix as a pair of numbers: which element (even slots) and its share in ten-thousandths (odd). */
    private static int part(Map<String, Double> mix, int slot) {
        double total = 0;
        for (double v : mix.values()) total += v;
        var largest = mix.entrySet().stream().filter(e -> KNOWN.contains(e.getKey()) && e.getValue() > 0)
                .sorted((a, b) -> Double.compare(b.getValue(), a.getValue())).skip(slot / 2).findFirst();
        if (largest.isEmpty() || total <= 0) return slot % 2 == 0 ? -1 : 0;
        return slot % 2 == 0 ? KNOWN.indexOf(largest.get().getKey()) : (int) Math.round(10000 * largest.get().getValue() / total);
    }

    public int get(int i) {
        return data.get(i);
    }

    public boolean flag(int flag) {
        return (data.get(FLAGS) & flag) != 0;
    }

    /** The pool's colour (the two halves travel apart, and a short comes back signed). */
    public int colour() {
        return (data.get(COLOUR_HIGH) & 0xFF) << 16 | data.get(COLOUR_LOW) & 0xFFFF;
    }

    /** What is molten, largest first, as shares that add up to about one. */
    public Map<String, Double> pool() {
        return mix(FIRST_ELEMENT, ELEMENTS);
    }

    /** What the unmelted charge is made of, all its pieces together, largest first. */
    public Map<String, Double> unmelted() {
        return mix(FIRST_UNMELTED, UNMELTED);
    }

    /** One line for a mix: every part that matters by name, largest first, and the rest as one. */
    public static String describe(Map<String, Double> mix) {
        StringBuilder sb = new StringBuilder();
        double named = 0;
        boolean more = false;
        for (var e : mix.entrySet()) {
            if (e.getValue() < TRACE) {
                more = true;
                continue;
            }
            double pct = 100 * e.getValue();
            named += e.getValue();
            if (sb.length() > 0) sb.append(", ");
            sb.append(pct >= 9.95 ? String.format(java.util.Locale.ROOT, "%.0f", pct) : pct >= 1.995 ? String.format(java.util.Locale.ROOT, "%.1f", pct)
                    : String.format(java.util.Locale.ROOT, "%.2f", pct)).append("% ").append(Metal.elementName(e.getKey()));
        }
        if (more || named < 0.9995) // parts too many to send count as the rest, too
            sb.append(sb.length() > 0 ? ", " : "").append("additional minor inclusions");
        return sb.toString();
    }

    private Map<String, Double> mix(int first, int count) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (int n = 0; n < count; n++) {
            int which = data.get(first + 2 * n), share = data.get(first + 2 * n + 1);
            if (which >= 0 && which < KNOWN.size() && share > 0) out.put(KNOWN.get(which), share / 10000.0);
        }
        return out;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, Forge.SMELTER.get());
    }
}
