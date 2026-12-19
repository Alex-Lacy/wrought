package wrought.bloomery;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;
import wrought.bloomery.rule.Numbers;
import wrought.bloomery.rule.OrePiece;
import wrought.bloomery.rule.Outcome;
import wrought.bloomery.rule.Smelt;
import wrought.ore.OrePieces;
import wrought.smith.BellowsBlock;
import wrought.smith.Geometry;
import wrought.smith.Handling;
import wrought.smith.MetalRecord;
import wrought.smith.PieceBlockEntity;
import wrought.smith.PieceHolderBlock;
import wrought.smith.Pieces;
import wrought.smith.SmithContent;
import wrought.smith.rule.Heat;
import wrought.smith.rule.HeatState;
import wrought.smith.rule.Piece;

/**
 * Everything the furnace knows (spec sections 5 to 8 and 16). The hearth is the furnace's only block entity: it holds
 * the state, the smelt's id and revision, the ordered charge, who lit it, the burn clock and the blooms with their heat.
 * <p>
 * <b>The smelt.</b> A smelt gets an id when it is lit, and its charge a revision that rises with every top-up. The
 * result is worked out off the server thread ({@link SmeltWorker}) for the charge as it stands: once when lit, and
 * again 2 seconds after the last top-up. The drips read that answer. At burn-out the hearth is Burnt out at once; if
 * the answer for the final revision is there it is applied in the same tick, and if not the hearth is settling until it
 * comes. A hearth that loads while burning or settling holds no answer and asks again, so a server stop or a chunk
 * unload at any moment loses nothing.
 * <p>
 * <b>The clock.</b> It counts the ticks the hearth spent burning with a bellows blowing it, in a loaded chunk. The
 * client is sent the clock only when something changes and counts on from there by itself.
 */
public class HearthBlockEntity extends BlockEntity implements BellowsBlock.Blown {
    public enum State {
        COLD, BURNING, BURNT_OUT, OPEN
    }

    /** What an item counts as in the shaft. */
    public enum Measure {
        CHARCOAL, ORE, SCRAP
    }

    /** "Nothing but slag." stands for this long after the door opens on no bloom (ticks). */
    public static final int EMPTY_LINE_TICKS = 100;
    /** The puff of smoke at burn-out stands for this long (ticks). */
    public static final int PUFF_TICKS = 100;

    private State state = State.COLD;
    /** Everything charged in this smelt, in the order it went in, one item each. */
    private final List<ItemStack> charge = new ArrayList<>();
    private @Nullable UUID smelt, lighter;
    private int revision;
    /** Ticks burnt with the bellows on. */
    private int burnTicks;
    private boolean blowing;
    /** Game time of the last top-up; the charge is worked out again 2 seconds after it. */
    private long toppedUpAt = Long.MIN_VALUE / 2;
    /** Whether iron is melting: the answer for the charge as it stands, shown from the 60-second mark. */
    private boolean drips;
    /** Burnt out, and the result has been applied. Until then the hearth is settling. */
    private boolean applied;
    /** The blooms inside, largest first, without a heat of their own: their heat follows from the times below. */
    private final List<ItemStack> blooms = new ArrayList<>();
    /** Game times of burn-out and of the door opening, and the blooms' temperature when it opened. */
    private long burntOutAt, openedAt;
    private double openTemp = Heat.AIR_C;
    /** Game time the door opened on no bloom. */
    private long emptyAt = Long.MIN_VALUE / 2;

    /** An answer that has not come this long after it was asked for is asked for again (ticks). */
    public static final int ASK_AGAIN_TICKS = 100;

    /** Not saved: the revision a smelt is queued for, when it was queued, and the newest answer. */
    private int askedRevision = -1;
    private long askedAt;
    private SmeltWorker.@Nullable Answer answer;
    /** Client only: the game time the clock was received at, or unset. */
    private long clockAt = Long.MIN_VALUE;

    public HearthBlockEntity(BlockPos pos, BlockState state) {
        super(BloomeryContent.HEARTH_BE.get(), pos, state);
    }

    // ---- reading it ----

    public State state() {
        return state;
    }

    /** Burnt out with the result still being worked out. */
    public boolean settling() {
        return state == State.BURNT_OUT && !applied;
    }

    public List<ItemStack> charge() {
        return charge;
    }

    public List<ItemStack> blooms() {
        return blooms;
    }

    public boolean drips() {
        return drips;
    }

    public boolean blowing() {
        return blowing;
    }

    public @Nullable UUID smelt() {
        return smelt;
    }

    public int revision() {
        return revision;
    }

    public static @Nullable Measure measure(ItemStack stack) {
        if (stack.is(Items.CHARCOAL)) return Measure.CHARCOAL;
        if (OrePieces.isPiece(stack)) return Measure.ORE;
        if (Pieces.isPiece(stack)) return Measure.SCRAP;
        return null;
    }

    public int count(Measure kind) {
        int n = 0;
        for (ItemStack s : charge) if (measure(s) == kind) n++;
        return n;
    }

    /** Charcoal per piece over everything charged, scrap counted by its weight: the ratio the smelt itself uses. */
    public double charcoalPerOre() {
        Numbers k = OrePieces.numbers();
        Map<String, Double> scrap = scrapMoles();
        return count(Measure.CHARCOAL) / Math.max(count(Measure.ORE) + (scrap.isEmpty() ? 0.0 : OrePiece.grams(scrap) / k.scrapPieceG), 1.0);
    }

    /** The metal of every piece of scrap in the charge, as element moles. */
    private Map<String, Double> scrapMoles() {
        Numbers k = OrePieces.numbers();
        Map<String, Double> scrap = new LinkedHashMap<>();
        for (ItemStack s : charge) {
            if (measure(s) != Measure.SCRAP) continue;
            Piece p = Pieces.view(s);
            if (p != null) Pieces.metal(s).moles(p.g.metal(), k.unitG).forEach((el, mol) -> scrap.merge(el, mol, Double::sum));
        }
        return scrap;
    }

    public Outcome.Flame flame() {
        return Outcome.Flame.of(charcoalPerOre(), OrePieces.numbers());
    }

    /** Whether any piece charged still holds enough sulfur to fume. */
    public boolean fume() {
        Numbers k = OrePieces.numbers();
        for (ItemStack s : charge) {
            OrePiece p = OrePieces.of(s);
            if (p != null && p.sulfurous(k)) return true;
        }
        return false;
    }

    private static int heatTicks(Numbers k) {
        return k.heatSeconds * 20;
    }

    private static int measureTicks(Numbers k) {
        return Math.max(1, k.measureSeconds * 20);
    }

    /** How long this smelt burns: the time to come to heat, then a step for each measure. */
    public int burnLength() {
        Numbers k = OrePieces.numbers();
        return heatTicks(k) + measureTicks(k) * charge.size();
    }

    /** The clock at game time {@code now}. The client counts on from the clock it was last sent. */
    public int clock(long now) {
        int t = burnTicks;
        if (level != null && level.isClientSide() && state == State.BURNING && blowing && clockAt != Long.MIN_VALUE) t += (int) Math.max(0, now - clockAt);
        return Math.min(t, burnLength());
    }

    /** Measures still standing in the shaft when the clock reads {@code ticks}: the stack sinks one step at a time from the 60-second mark. */
    public int inShaft(int ticks) {
        if (state != State.BURNING) return state == State.COLD ? charge.size() : 0;
        Numbers k = OrePieces.numbers();
        int gone = Math.max(0, (ticks - heatTicks(k)) / measureTicks(k));
        return Math.max(0, charge.size() - gone);
    }

    /** How many more measures fit now: the shaft's room, and the smelt's limit. */
    public int room(int ticks) {
        Numbers k = OrePieces.numbers();
        return Math.max(0, Math.min(k.shaftRoom - inShaft(ticks), k.smeltLimit - charge.size()));
    }

    public boolean hasShaft() {
        return level != null && level.getBlockState(worldPosition.above()).getBlock() instanceof ShaftBlock;
    }

    public boolean packed() {
        return getBlockState().getValue(HearthBlock.PACKED);
    }

    private Direction facing() {
        return getBlockState().getValue(HearthBlock.FACING);
    }

    /** The temperature behind the door at {@code now}: the blooms', and the furnace's own for a bare hand on the door. */
    public double insideTemp(long now) {
        if (state == State.BURNING) return OrePieces.numbers().bloomC;
        if (state == State.BURNT_OUT) return closedTemp(now);
        if (state == State.OPEN) return Heat.cool(openTemp, Math.max(0, now - openedAt));
        return Heat.AIR_C;
    }

    private double closedTemp(long now) {
        Numbers k = OrePieces.numbers();
        double tau = Math.max(1, k.doorCoolingSeconds * 20);
        return Heat.AIR_C + (k.bloomC - Heat.AIR_C) * Math.exp(-Math.max(0, now - burntOutAt) / tau);
    }

    private Component counts() {
        int ore = count(Measure.ORE), scrap = count(Measure.SCRAP), coal = count(Measure.CHARCOAL);
        return scrap > 0 ? Component.translatable("smith.wrought.bloomery.counts.scrap", ore, scrap, coal) : Component.translatable("smith.wrought.bloomery.counts", ore, coal);
    }

    /** The one line shown while the furnace is looked at. It counts what was put in and never judges it. */
    public Component reading(long now) {
        switch (state) {
            case BURNING:
                if (!blowing) return Component.translatable("smith.wrought.bloomery.read.sinking");
                return Component.translatable("smith.wrought.bloomery.read.burning", counts(), room(clock(now)));
            case BURNT_OUT:
                return Component.translatable("smith.wrought.bloomery.read.burnt_out");
            case OPEN:
                return blooms.size() == 1 ? Component.translatable("smith.wrought.bloomery.read.bloom") : Component.translatable("smith.wrought.bloomery.read.blooms", blooms.size());
            default:
                if (now - emptyAt >= 0 && now - emptyAt < EMPTY_LINE_TICKS) return Component.translatable("smith.wrought.bloomery.read.nothing");
                if (charge.isEmpty()) return Component.translatable(packed() ? "smith.wrought.bloomery.read.empty_packed" : "smith.wrought.bloomery.read.empty");
                return Component.translatable("smith.wrought.bloomery.read.charge", counts());
        }
    }

    // ---- charging ----

    /**
     * Puts up to {@code want} of the stack into the shaft. Returns the refusal's message key, or null when at least
     * one went in. The caller has checked that the item is a measure.
     */
    public @Nullable String charge(ItemStack stack, Player player, int want) {
        if (level == null) return "bloomery.shaft_full";
        if (state != State.COLD && state != State.BURNING) return "";
        Numbers k = OrePieces.numbers();
        long now = level.getGameTime();
        if (charge.size() >= k.smeltLimit) return "bloomery.smelt_full";
        int fit = Math.min(Math.min(want, stack.getCount()), room(clock(now)));
        if (fit <= 0) return "bloomery.shaft_full";
        for (int i = 0; i < fit; i++) charge.add(stack.copyWithCount(1));
        stack.consume(fit, player);
        if (state == State.BURNING) {
            revision++;
            toppedUpAt = now;
        }
        changed();
        return null;
    }

    /** Takes the last item back out of a cold furnace; empty if there is none or it is lit. */
    public ItemStack takeBack() {
        if (state != State.COLD || charge.isEmpty()) return ItemStack.EMPTY;
        ItemStack out = charge.remove(charge.size() - 1);
        changed();
        return out;
    }

    // ---- lighting and the burn ----

    /** Lights the furnace for {@code by}. Returns the message key of what is missing, or null when it lit. */
    public @Nullable String light(@Nullable Player by) {
        if (level == null || state != State.COLD) return "";
        if (!hasShaft()) return "bloomery.light.no_shaft";
        if (!packed()) return "bloomery.light.no_packing";
        if (!BellowsBlock.touches(level, worldPosition, facing())) return "bloomery.light.no_bellows";
        int ore = count(Measure.ORE);
        if (ore == 0 && count(Measure.SCRAP) > 0) return "bloomery.light.scrap_alone";
        if (ore == 0 || count(Measure.CHARCOAL) == 0) return "bloomery.light.nothing";
        state = State.BURNING;
        smelt = UUID.randomUUID();
        lighter = by == null ? null : by.getUUID();
        revision = 0;
        burnTicks = 0;
        drips = false;
        applied = false;
        answer = null;
        askedRevision = -1;
        emptyAt = Long.MIN_VALUE / 2;
        blowing = BellowsBlock.blowing(level, worldPosition, facing());
        ask();
        changed();
        refreshLook();
        return null;
    }

    @Override
    public void bellowsChanged() {
        if (level == null || level.isClientSide()) return;
        boolean now = BellowsBlock.blowing(level, worldPosition, facing());
        if (now == blowing) return;
        blowing = now;
        changed();
    }

    /** The charge as the worker gets it: an immutable snapshot, in a fixed order. */
    public Smelt.Charge snapshot() {
        return new Smelt.Charge(orePieces(), count(Measure.CHARCOAL), scrapMoles());
    }

    private List<OrePiece> orePieces() {
        List<OrePiece> pieces = new ArrayList<>();
        for (ItemStack s : charge) {
            OrePiece p = OrePieces.of(s);
            if (p != null) pieces.add(p);
        }
        return pieces;
    }

    private void ask() {
        if (level == null || smelt == null) return;
        if (SmeltWorker.ask(level.dimension(), worldPosition, smelt, revision, snapshot(), OrePieces.numbers())) {
            askedRevision = revision;
            askedAt = level.getGameTime();
        }
    }

    /** An answer from the worker. One for another smelt or an older charge is dropped. */
    void answer(SmeltWorker.Answer a) {
        if (smelt == null || !smelt.equals(a.smelt()) || a.revision() != revision) return;
        if (state == State.BURNING) {
            answer = a;
            refreshDrips();
        } else if (settling()) {
            answer = a;
            apply();
        }
    }

    private void refreshDrips() {
        Numbers k = OrePieces.numbers();
        boolean now = state == State.BURNING && answer != null && answer.revision() == revision && answer.chem() != null
                && burnTicks >= heatTicks(k) && Outcome.drips(answer.chem(), answer.k());
        if (now == drips) return;
        drips = now;
        changed();
    }

    void serverTick(ServerLevel level) {
        if (state == State.BURNING) {
            Numbers k = OrePieces.numbers();
            long now = level.getGameTime();
            if (askedRevision != revision && (revision == 0 || now - toppedUpAt >= k.settleSeconds * 20L || now < toppedUpAt)) ask();
            else if (askedRevision == revision && !answered() && overdue(now)) ask();
            if (!blowing) return;
            burnTicks++;
            // The clock is saved with the chunk; nothing else needs to hear of it every tick.
            level.getChunkAt(worldPosition).markUnsaved();
            if (burnTicks == heatTicks(k)) refreshDrips();
            if (burnTicks >= burnLength()) burnOut(level);
        } else if (settling() && (askedRevision != revision || overdue(level.getGameTime()))) {
            ask();
        }
    }

    /** Whether the answer for the charge as it stands is here. */
    private boolean answered() {
        return answer != null && answer.revision() == revision;
    }

    /**
     * Whether the answer asked for has been too long in coming. An answer is dropped when it arrives while the hearth's
     * chunk is not loaded, and a hearth that kept waiting for it would settle for good.
     */
    private boolean overdue(long now) {
        return now - askedAt >= ASK_AGAIN_TICKS || now < askedAt;
    }

    private void burnOut(ServerLevel level) {
        if (!hasShaft()) {
            // The shaft went without the hearth hearing of it (a /fill tells no neighbour): the smelt is lost.
            ruin(level);
            changed();
            refreshLook();
            return;
        }
        state = State.BURNT_OUT;
        applied = false;
        drips = false;
        burntOutAt = level.getGameTime();
        double x = worldPosition.getX() + 0.5, y = worldPosition.getY() + 2.1, z = worldPosition.getZ() + 0.5;
        // Heard to 24 blocks: a sound carries 16 blocks for each whole point of volume.
        level.playSound(null, worldPosition, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1.5f, 0.6f);
        level.playSound(null, worldPosition, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 1.5f, 0.5f);
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, x, y, z, 8, 0.15, 0.1, 0.15, 0.002);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, x, y - 0.1, z, 10, 0.15, 0.1, 0.15, 0.01);
        if (answer != null && answer.revision() == revision) apply();
        else if (askedRevision != revision) ask();
        changed();
        refreshLook();
    }

    /** Whether slag can run into this space: packing, air, a fluid, or anything a placed block would replace. */
    static boolean pitFree(net.minecraft.world.level.Level level, BlockPos pit) {
        if (level.isOutsideBuildHeight(pit)) return false;
        BlockState s = level.getBlockState(pit);
        return s.is(BloomeryContent.PACKING.get()) || s.canBeReplaced();
    }

    /** Applies the answer, in one step on the server thread: check the pit, place the slag, set the blooms, write the log. */
    private void apply() {
        if (!(level instanceof ServerLevel server) || answer == null || smelt == null) return;
        Numbers k = answer.k();
        BlockPos pit = worldPosition.below();
        boolean free = pitFree(server, pit);
        List<OrePiece> pieces = orePieces();
        int scrap = count(Measure.SCRAP), charcoal = count(Measure.CHARCOAL);
        LogEntry entry;
        blooms.clear();
        if (answer.chem() == null) {
            if (free) server.setBlock(pit, SlagBlock.state(Outcome.SlagKind.SINTER, false, false, true), Block.UPDATE_ALL);
            entry = LogEntry.lost(smelt.toString(), pieces, scrap, scrapIron(), charcoal, charcoalPerOre(), fume(), flame().key(), Outcome.Why.SINTERED.key());
        } else {
            Outcome o = Outcome.of(answer.chem(), k, !free);
            if (free) server.setBlock(pit, SlagBlock.state(o.slag(), o.beads(), o.lumps(), true), Block.UPDATE_ALL);
            entry = LogEntry.of(smelt.toString(), pieces, scrap, charcoal, answer.chem().c(), o);
            if (o.kind() != null && !o.blooms().isEmpty()) {
                String source = pieces.isEmpty() ? MetalRecord.MIXED : pieces.get(0).ore();
                for (OrePiece p : pieces) if (!p.ore().equals(source)) source = MetalRecord.MIXED;
                int number = lighter == null ? 0 : SmeltLog.get(server.getServer()).numberFor(lighter, smelt.toString());
                Map<String, Double> metal = new LinkedHashMap<>();
                o.metalPct().entrySet().stream().sorted((a, b) -> Double.compare(b.getValue(), a.getValue())).forEach(e -> metal.put(e.getKey(), e.getValue()));
                MetalRecord record = new MetalRecord((int) Math.round(metal.getOrDefault("c", 0.0) * 100), o.traits(), metal, source, number);
                for (Outcome.Bloom b : o.blooms()) blooms.add(Pieces.bloom(b.metal(), b.slag(), record));
            }
        }
        if (lighter != null) SmeltLog.get(server.getServer()).write(lighter, entry);
        lastEntry = entry;
        charge.clear();
        applied = true;
        answer = null;
        changed();
        refreshLook();
    }

    /** The entry of the last smelt this hearth applied or lost. Not saved; the game tests read it. */
    public @Nullable LogEntry lastEntry;

    private int scrapIron() {
        Numbers k = OrePieces.numbers();
        double g = 0;
        for (ItemStack s : charge) {
            if (measure(s) != Measure.SCRAP) continue;
            Piece p = Pieces.view(s);
            if (p != null) g += Pieces.metal(s).moles(p.g.metal(), k.unitG).getOrDefault("FE", 0.0) * wrought.hearth.Thermo.am("FE");
        }
        return (int) (g / k.unitG);
    }

    /**
     * The smelt is lost: the furnace was broken while it burned or settled. The charge is gone, a sinter is left in the
     * pit if the pit space is free, and the log says the charge clinkered.
     */
    private void ruin(ServerLevel server) {
        BlockPos pit = worldPosition.below();
        if (pitFree(server, pit)) server.setBlock(pit, SlagBlock.state(Outcome.SlagKind.SINTER, false, false, true), Block.UPDATE_ALL);
        if (smelt != null) {
            LogEntry entry = LogEntry.lost(smelt.toString(), orePieces(), count(Measure.SCRAP), scrapIron(), count(Measure.CHARCOAL), charcoalPerOre(), fume(), flame().key(), LogEntry.BROKEN);
            if (lighter != null) SmeltLog.get(server.getServer()).write(lighter, entry);
            lastEntry = entry;
        }
        charge.clear();
        blooms.clear();
        state = State.COLD;
        applied = false;
        drips = false;
        answer = null;
        smelt = null;
        // Heard and told: a broken furnace does not lose its smelt in silence.
        server.playSound(null, worldPosition, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1.0f, 0.7f);
        server.playSound(null, worldPosition, SoundEvents.ANVIL_BREAK, SoundSource.BLOCKS, 0.6f, 0.6f);
        tellBroken(server.players(), worldPosition);
    }

    /** Players this near a furnace broken while it burned are told the smelt is lost (blocks). */
    public static final int BROKEN_LINE_BLOCKS = 16;

    /** Tells those of the players who are near enough to the hearth at {@code at} that its smelt is lost. */
    static void tellBroken(Iterable<? extends Player> players, BlockPos at) {
        double reach = BROKEN_LINE_BLOCKS * BROKEN_LINE_BLOCKS;
        for (Player player : players)
            if (player.distanceToSqr(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5) <= reach) Handling.say(player, "bloomery.broken");
    }

    // ---- opening ----

    /**
     * Opens the door of a burnt-out furnace. Returns the refusal's message key, or null when it opened. With no bloom
     * inside the furnace is cold again at once.
     */
    public @Nullable String open(boolean tongs) {
        if (level == null || state != State.BURNT_OUT) return "";
        if (!applied) return "bloomery.settling";
        long now = level.getGameTime();
        double temp = closedTemp(now);
        if (!tongs && temp >= Heat.TOO_HOT_C) return "bloomery.door_hot";
        openTemp = temp;
        openedAt = now;
        if (blooms.isEmpty()) {
            state = State.COLD;
            emptyAt = now;
            smelt = null;
        } else {
            state = State.OPEN;
        }
        level.playSound(null, worldPosition, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.7f, 0.7f);
        changed();
        refreshLook();
        return null;
    }

    /** Lifts the largest bloom out of the open hearth, carrying its heat. With the last one out the furnace is cold. */
    public ItemStack takeBloom() {
        if (level == null || state != State.OPEN || blooms.isEmpty()) return ItemStack.EMPTY;
        long now = level.getGameTime();
        ItemStack out = blooms.remove(0);
        Pieces.setTemp(out, insideTemp(now), now);
        if (blooms.isEmpty()) {
            state = State.COLD;
            smelt = null;
        }
        changed();
        refreshLook();
        return out;
    }

    // ---- how it looks ----

    private void changed() {
        setChanged();
        if (level instanceof ServerLevel server) {
            BlockState s = getBlockState();
            server.sendBlockUpdated(worldPosition, s, s, Block.UPDATE_CLIENTS);
        }
    }

    /** Sets the hearth's and the shaft's block states from the furnace's state: lit, the door, and the glow of the hottest bloom. */
    public void refreshLook() {
        if (level == null || level.isClientSide()) return;
        BlockState s = getBlockState();
        if (!(s.getBlock() instanceof HearthBlock)) return;
        long now = level.getGameTime();
        int glow = blooms.isEmpty() || (state != State.BURNT_OUT && state != State.OPEN) ? 0 : HeatState.of(insideTemp(now)).ordinal();
        BlockState want = s.setValue(HearthBlock.LIT, state == State.BURNING).setValue(HearthBlock.OPEN, state == State.COLD || state == State.OPEN)
                .setValue(HearthBlock.GLOW, glow);
        if (want != s) level.setBlock(worldPosition, want, Block.UPDATE_ALL);
        if (glow > 0 && !level.getBlockTicks().hasScheduledTick(worldPosition, s.getBlock())) level.scheduleTick(worldPosition, s.getBlock(), HearthBlock.GLOW_CHECK_TICKS);
        BlockPos up = worldPosition.above();
        BlockState shaft = level.getBlockState(up);
        if (shaft.getBlock() instanceof ShaftBlock && shaft.getValue(ShaftBlock.LIT) != (state == State.BURNING))
            level.setBlock(up, shaft.setValue(ShaftBlock.LIT, state == State.BURNING), Block.UPDATE_ALL);
    }

    /** The flame, the fume, the drips and the furnace's sounds, drawn from the synced state. */
    void clientTick() {
        if (level == null) return;
        long now = level.getGameTime();
        if (clockAt == Long.MIN_VALUE) clockAt = now;
        if (state != State.BURNING) return;
        Numbers k = OrePieces.numbers();
        var random = level.getRandom();
        Direction f = facing();
        double x = worldPosition.getX() + 0.5, z = worldPosition.getZ() + 0.5, top = worldPosition.getY() + 2.0;
        double ax = x + 0.45 * f.getStepX(), az = z + 0.45 * f.getStepZ(), ay = worldPosition.getY() + 0.3;
        if (!blowing) {
            // Lit, bellows off: a flicker in the arch slit and thin smoke.
            if (now % 6 == 0) level.addParticle(ParticleTypes.SMALL_FLAME, ax, ay, az, 0, 0.005, 0);
            if (now % 20 == 0) level.addParticle(ParticleTypes.SMOKE, x, top, z, 0, 0.02, 0);
            if (now % 50 == 0) level.playLocalSound(x, ay, z, SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 0.3f, 1f, false);
            return;
        }
        int clock = clock(now), length = burnLength();
        // The flame grows from nothing while the furnace comes to heat, and halves in its last 10 seconds.
        double size = Math.min(1.0, clock / (double) Math.max(1, heatTicks(k)));
        if (length - clock <= 200) size *= 0.5;
        Outcome.Flame flame = flame();
        double jx = (random.nextDouble() - 0.5) * 0.25, jz = (random.nextDouble() - 0.5) * 0.25;
        switch (flame) {
            case STARVED -> {
                if (random.nextDouble() < 0.5 * size) level.addParticle(ParticleTypes.FLAME, x + jx, top, z + jz, 0, 0.005, 0);
                if (random.nextDouble() < 0.3) level.addParticle(ParticleTypes.SMOKE, x + jx, top + 0.1, z + jz, 0, 0.03, 0);
            }
            case REDUCING -> {
                if (random.nextDouble() < 0.9 * size) level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, x + jx, top, z + jz, 0, 0.012 * size, 0);
            }
            case RICH -> {
                for (int i = 0; i < 2; i++) if (random.nextDouble() < size)
                    level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, x + (random.nextDouble() - 0.5) * 0.25, top, z + (random.nextDouble() - 0.5) * 0.25, 0, 0.035 * size, 0);
                // White tips: orange is the starved fire's colour and must not show on a rich one.
                if (random.nextDouble() < 0.6 * size) level.addParticle(ParticleTypes.ELECTRIC_SPARK, x + jx * 0.6, top + 0.55 * size, z + jz * 0.6, 0, 0.02, 0);
                if (random.nextDouble() < 0.15 * size) level.addParticle(ParticleTypes.END_ROD, x + jx * 0.4, top + 0.7 * size, z + jz * 0.4, 0, 0.03, 0);
            }
        }
        if (fume() && random.nextDouble() < 0.8) level.addParticle(ParticleTypes.CLOUD, x + jx, top + 0.1, z + jz, (random.nextDouble() - 0.5) * 0.03, 0.03, (random.nextDouble() - 0.5) * 0.03);
        if (drips) {
            if (now % 5 == 0) {
                double side = (random.nextDouble() - 0.5) * 0.3;
                level.addParticle(ParticleTypes.END_ROD, ax - side * f.getStepZ(), ay + 0.25, az + side * f.getStepX(), 0, -0.06, 0);
            }
            if (now % 60 == 0) level.playLocalSound(ax, ay, az, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 0.35f, 1.2f, false);
        }
        if (now % 30 == 0) level.playLocalSound(x, ay, z, SoundEvents.BLASTFURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, (float) (0.4 + 0.6 * size), 0.8f, false);
    }

    // ---- breaking ----

    /** Every charged piece comes back as an item, cold. */
    private void dropCharge(BlockPos at) {
        if (level == null) return;
        for (ItemStack s : charge) Block.popResource(level, at, s);
        charge.clear();
    }

    /** The shaft above was broken or taken away, by any cause. */
    void shaftGone() {
        if (!(level instanceof ServerLevel server)) return;
        if (state == State.COLD) {
            if (charge.isEmpty()) return;
            dropCharge(worldPosition.above());
        } else if (state == State.BURNING || settling()) {
            ruin(server);
            refreshLook();
        } else {
            return;
        }
        changed();
    }

    /** The places a bloom is set down when the hearth goes, nearest first: in front of the arch, then ring by ring clockwise at the hearth's level, then the same one level down. */
    static List<BlockPos> restSpots(BlockPos hearth, Direction facing) {
        List<BlockPos> out = new ArrayList<>();
        Direction right = facing.getClockWise();
        for (int dy = 0; dy >= -1; dy--) {
            for (int r = 1; r <= 2; r++) {
                List<int[]> ring = new ArrayList<>();
                for (int s = 0; s <= r; s++) ring.add(new int[] {r, s});
                for (int fw = r - 1; fw >= -r; fw--) ring.add(new int[] {fw, r});
                for (int s = r - 1; s >= -r; s--) ring.add(new int[] {-r, s});
                for (int fw = -r + 1; fw <= r; fw++) ring.add(new int[] {fw, -r});
                for (int s = -r + 1; s <= -1; s++) ring.add(new int[] {r, s});
                for (int[] c : ring) out.add(hearth.relative(facing, c[0]).relative(right, c[1]).above(dy));
            }
        }
        return out;
    }

    /**
     * The hearth is going, by any cause. Cold: the charge comes back. Burning or settling: the smelt is lost and a
     * sinter is left in the pit. Burnt out or open: each bloom is set down on the nearest free solid top within 2
     * blocks, hot as it was, or drops as an item at its heat if there is none.
     */
    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState old) {
        if (!(level instanceof ServerLevel server)) return;
        if (state == State.COLD) {
            dropCharge(pos);
        } else if (state == State.BURNING || settling()) {
            ruin(server);
        } else {
            long now = server.getGameTime();
            double temp = insideTemp(now);
            List<BlockPos> spots = restSpots(pos, old.getValue(HearthBlock.FACING));
            for (ItemStack bloom : blooms) {
                Pieces.setTemp(bloom, temp, now);
                boolean placed = false;
                for (BlockPos spot : spots) {
                    if (!Handling.canRest(server, spot.below(), Direction.UP)) continue;
                    BlockState rest = SmithContent.RESTING_PIECE.get().defaultBlockState().setValue(PieceHolderBlock.AXIS, Geometry.axisFor(old.getValue(HearthBlock.FACING)));
                    if (!server.setBlock(spot, rest, Block.UPDATE_ALL)) continue;
                    if (server.getBlockEntity(spot) instanceof PieceBlockEntity be) {
                        be.put(bloom, now);
                        placed = true;
                        break;
                    }
                    server.removeBlock(spot, false);
                }
                if (!placed) Block.popResource(server, pos, bloom);
            }
            blooms.clear();
        }
        BlockPos up = pos.above();
        BlockState shaft = server.getBlockState(up);
        if (shaft.getBlock() instanceof ShaftBlock && shaft.getValue(ShaftBlock.LIT)) server.setBlock(up, shaft.setValue(ShaftBlock.LIT, false), Block.UPDATE_ALL);
    }

    // ---- saving and sending ----

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        state = State.values()[Math.max(0, Math.min(State.values().length - 1, in.getIntOr("state", 0)))];
        charge.clear();
        charge.addAll(in.read("charge", ItemStack.CODEC.listOf()).orElse(List.of()));
        blooms.clear();
        blooms.addAll(in.read("blooms", ItemStack.CODEC.listOf()).orElse(List.of()));
        smelt = in.read("smelt", UUIDUtil.CODEC).orElse(null);
        lighter = in.read("lighter", UUIDUtil.CODEC).orElse(null);
        revision = in.getIntOr("revision", 0);
        burnTicks = in.getIntOr("clock", 0);
        blowing = in.getBooleanOr("blowing", false);
        toppedUpAt = in.getLongOr("topped_up", Long.MIN_VALUE / 2);
        drips = in.getBooleanOr("drips", false);
        applied = in.getBooleanOr("applied", false);
        burntOutAt = in.getLongOr("burnt_out", 0);
        openedAt = in.getLongOr("opened", 0);
        openTemp = in.getDoubleOr("open_temp", Heat.AIR_C);
        emptyAt = in.getLongOr("empty", Long.MIN_VALUE / 2);
        clockAt = level != null ? level.getGameTime() : Long.MIN_VALUE;
        askedRevision = -1;
        answer = null;
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("state", state.ordinal());
        if (!charge.isEmpty()) out.store("charge", ItemStack.CODEC.listOf(), charge);
        if (!blooms.isEmpty()) out.store("blooms", ItemStack.CODEC.listOf(), blooms);
        if (smelt != null) out.store("smelt", UUIDUtil.CODEC, smelt);
        if (lighter != null) out.store("lighter", UUIDUtil.CODEC, lighter);
        out.putInt("revision", revision);
        out.putInt("clock", burnTicks);
        out.putBoolean("blowing", blowing);
        out.putLong("topped_up", toppedUpAt);
        out.putBoolean("drips", drips);
        out.putBoolean("applied", applied);
        out.putLong("burnt_out", burntOutAt);
        out.putLong("opened", openedAt);
        out.putDouble("open_temp", openTemp);
        out.putLong("empty", emptyAt);
    }

    /** Pick-block never copies what is inside. */
    @Override
    public void removeComponentsFromTag(ValueOutput out) {
        for (String key : new String[] {"state", "charge", "blooms", "smelt", "lighter", "revision", "clock", "blowing", "topped_up", "drips", "applied",
                "burnt_out", "opened", "open_temp", "empty"}) out.discard(key);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        // Clients get what they draw and read out. What is behind a shut door, who lit it and whether the result is
        // in yet are the server's.
        CompoundTag tag = saveCustomOnly(registries);
        tag.remove("applied");
        tag.remove("lighter");
        if (state != State.OPEN) tag.remove("blooms");
        return tag;
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    // ---- for tests ----

    /** Moves the clock on by {@code ticks}, as if the furnace had burnt that long with the bellows on. */
    public void skip(int ticks) {
        burnTicks = Math.max(0, Math.min(burnLength() - 1, burnTicks + ticks));
        if (burnTicks >= heatTicks(OrePieces.numbers())) refreshDrips();
        changed();
    }

    /** Moves burn-out and the door's opening back in time, as if the blooms had waited {@code ticks} longer. */
    public void age(long ticks) {
        burntOutAt -= ticks;
        openedAt -= ticks;
        changed();
        refreshLook();
    }
}
