package wrought.bloomery;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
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
import wrought.bloomery.rule.Burn;
import wrought.bloomery.rule.BurnNumbers;
import wrought.bloomery.rule.OreTable;
import wrought.ore.OrePieces;
import wrought.smith.BellowsBlock;
import wrought.smith.Geometry;
import wrought.smith.Handling;
import wrought.smith.MetalRecord;
import wrought.smith.MetalText;
import wrought.smith.PieceBlockEntity;
import wrought.smith.PieceHolderBlock;
import wrought.smith.Pieces;
import wrought.smith.SmithContent;
import wrought.smith.TongsItem;
import wrought.smith.rule.MetalWorth;
import wrought.smith.rule.Piece;

/**
 * Everything the furnace knows (burn feel-check spec, sections 2 to 5 and 8). The hearth is the furnace's only block
 * entity: it holds the live burn ({@link Burn}), whether the bellows blow, the hints in play and what its players have
 * been shown.
 * <p>
 * <b>The burn.</b> It takes one step every {@link BurnNumbers#stepTicks} ticks while the chunk is loaded and a bellows
 * blows it. Feeding, tapping and pulling also work while the bellows are off. The whole burn is saved, number for
 * number, so a chunk unload or a server stop at any moment loses nothing.
 * <p>
 * <b>What the client gets.</b> Only what it draws ({@link Look}), and only when that changes. Kicks, the tap and the
 * lift are block events. All particles are made on the client and the three signs are drawn by the renderer: the
 * block states say only which way the arch faces and whether the fire is alight, for the light it gives.
 */
public class HearthBlockEntity extends BlockEntity implements BellowsBlock.Blown {
    /** Lines, warnings and hints reach the players this near the hearth (blocks). */
    public static final int NEAR_BLOCKS = 6;
    /** A warning is said again this often while it lasts (ticks). */
    public static final int WARN_TICKS = 100;
    /** A line has the action bar to itself this long, before a second sentence or a hint (ticks). */
    public static final int LINE_TICKS = 60;
    /** The line that says what a pull made holds this long, ahead of the tongs' heat readout. */
    public static final int PULL_LINE_TICKS = 100;
    /** A hint that is still in play is put up again this often, so it never fades (ticks). */
    public static final int HINT_TICKS = 40;

    /** The block events: what the client shows of a click. */
    public static final int EVENT_CHARCOAL = 1, EVENT_PIECE = 2, EVENT_TAP = 3, EVENT_LIFT = 4, EVENT_SINK = 5, EVENT_BREATH = 6;
    /** Client only: how long each of those shows (ticks). */
    public static final int KICK_TICKS = 12, DIP_TICKS = 16, TAP_TICKS = 40, LIFT_TICKS = 40, BREATH_TICKS = 8;
    /** How far the flame jumps at a breath of the bellows (pixels). */
    public static final float BREATH_HIGH = 3f;

    /**
     * What a furnace shows, as its clients are told: the flame's look, the fire's richness in steps of 0.05, the
     * bloom's units and spark level, whether it shimmers and drips, the slag pool in whole grams, and whether the fire
     * is drowned, dying, waiting for its bellows, or out with something to lift. {@code cold} is the charcoal loaded
     * before lighting.
     */
    public record Look(int flame, int richness, int units, int sparks, boolean rising, boolean drips, int poolG, boolean drowned, boolean dying,
                       boolean bellowsOff, boolean out, int cold) {
        public static final Look NONE = new Look(0, 0, 0, 0, false, false, 0, false, false, false, false, 0);

        /** The richness as the rule counts it. */
        public double c() {
            return richness * 0.05;
        }

        int[] ints() {
            return new int[] {flame, richness, units, sparks, rising ? 1 : 0, drips ? 1 : 0, poolG, drowned ? 1 : 0, dying ? 1 : 0, bellowsOff ? 1 : 0,
                    out ? 1 : 0, cold};
        }

        static Look of(int[] v) {
            if (v.length < 12) return NONE;
            return new Look(v[0], v[1], v[2], v[3], v[4] != 0, v[5] != 0, v[6], v[7] != 0, v[8] != 0, v[9] != 0, v[10] != 0, v[11]);
        }
    }

    /** A second sentence, waiting for the first to have had its time. */
    /**
     * A line to say later. With {@code ifSaidAt} set it is said only if that player has been told nothing since that
     * time: a line shown again to keep it up must not come back over a newer one.
     */
    private record Later(Player player, String key, Object[] args, long at, long ifSaidAt) {
        static final long ALWAYS = Long.MIN_VALUE;
    }

    /** The hint a player has on their action bar from this furnace, and when it was last put up. */
    private record Shown(@Nullable Hint hint, long at) {}

    /** The burn, or null in a furnace that is cold and empty. */
    private @Nullable Burn burn;
    /** A saved burn that waits for the ore table before it can go on. */
    private @Nullable CompoundTag waiting;
    private boolean blowing;
    /** Ticks blown since the last step. */
    private int sinceStep;
    /** The ore every piece fed to this burn came from, or {@link MetalRecord#MIXED}; empty before the first. */
    private String source = "";

    // The hints in play: which have fired in this burn, which are up, and in what order they came.
    private int hintsFired, hintsUp, hintCount;
    private final int[] hintOrder = new int[Hint.values().length];
    private int oresFed, charcoalSinceOre;
    private boolean wasSmelting;
    private long tipsAt;
    /** The warning that stands (0 none, 1 drowned, 2 dying, 3 slag keeps the carbon out) and when it was last said. */
    private int warning;
    private long warnedAt = Long.MIN_VALUE / 2;
    /**
     * When the last warning's cause ended. A hint waits until the warning would have been due again
     * ({@link #WARN_TICKS}): a cause that goes and is back within seconds, such as a fire fed one charcoal at the
     * edge of dying, must not let a hint and the warning take turns on the bar.
     */
    private long calmFrom = Long.MIN_VALUE / 2;

    /** Blooms of a stage 1 furnace, dropped when it first ticks. */
    private List<ItemStack> legacy = List.of();
    private boolean checked;

    // Not saved.
    private Look sent = Look.NONE;
    private final Map<UUID, Shown> shown = new HashMap<>();
    private final Map<Hint, Set<UUID>> shownTo = new EnumMap<>(Hint.class);
    /**
     * Players who have pulled their first bloom here and still carry it: each is told where it is and how to set it
     * down, until it leaves their tongs. The value is when they were last shown the hint.
     */
    private final Map<Player, Long> carrying = new java.util.LinkedHashMap<>();
    private final List<Later> later = new ArrayList<>();
    /** For tests: the worth of every charcoal fed, in place of the draw. */
    public @Nullable Double fixedWorth;
    /** For tests: scripted players, who are not on the server's list, hear the furnace's lines as players near it do. */
    public final List<Player> watchers = new ArrayList<>();
    /** For tests: the bellows blow but the burn takes no step by itself, so a test can step it by hand. */
    public boolean held;

    // Client only.
    private Look look = Look.NONE;
    private double shownC;
    private float shimmer;
    private long kickAt = Long.MIN_VALUE / 2, dipAt = Long.MIN_VALUE / 2, tapAt = Long.MIN_VALUE / 2, liftAt = Long.MIN_VALUE / 2, breathAt = Long.MIN_VALUE / 2;
    private int liftSparks;
    private float kickHigh;

    public HearthBlockEntity(BlockPos pos, BlockState state) {
        super(BloomeryContent.HEARTH_BE.get(), pos, state);
    }

    // ---- reading it ----

    /** The burn, or null in a furnace that is cold and empty. Server only. */
    public @Nullable Burn burn() {
        return burn;
    }

    public boolean blowing() {
        return blowing;
    }

    /** Whether the fire is alight. */
    public boolean burning() {
        return burn != null && burn.burning();
    }

    /** Whether the fire is out with a bloom, or the nuggets of one, still under the arch. */
    public boolean out() {
        return burn != null && burn.dead;
    }

    /** What a dead furnace answers to anything but tongs: what is under its arch to take out. */
    public String outLine() {
        return burn != null && burn.result().units() < 1 ? "bloomery.fire_out.nuggets" : "bloomery.fire_out";
    }

    /** The warning that stands: 0 none, 1 drowned, 2 dying, 3 slag is keeping the carbon out. */
    public int warning() {
        return warning;
    }

    public boolean hintUp(Hint hint) {
        return (hintsUp & hint.bit()) != 0;
    }

    public boolean hasShaft() {
        return level != null && level.getBlockState(worldPosition.above()).getBlock() instanceof ShaftBlock;
    }

    private Direction facing() {
        return getBlockState().getValue(HearthBlock.FACING);
    }

    private boolean near(Player player) {
        return player.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) <= NEAR_BLOCKS * NEAR_BLOCKS;
    }

    private List<Player> nearby() {
        List<Player> out = new ArrayList<>();
        if (level instanceof ServerLevel server) for (ServerPlayer p : server.players()) if (near(p)) out.add(p);
        watchers.removeIf(Player::isRemoved);
        for (Player p : watchers) if (near(p) && !out.contains(p)) out.add(p);
        return out;
    }

    /** What an item is to the furnace. */
    public enum Fed {
        CHARCOAL, ORE, SCRAP
    }

    public static @Nullable Fed fed(ItemStack stack) {
        if (stack.is(Items.CHARCOAL)) return Fed.CHARCOAL;
        if (OrePieces.isPiece(stack)) return Fed.ORE;
        if (Pieces.isPiece(stack)) return Fed.SCRAP;
        return null;
    }

    // ---- the clicks: each returns the refusal's message key, or null when the furnace took it ----

    /** The burn to feed, made when the first charcoal goes into a cold furnace; null while the table is not ready. */
    private @Nullable Burn burnToFeed() {
        if (burn != null) return burn;
        OreTable table = BurnTables.table();
        if (table == null) return null;
        newBurn(new Burn(OrePieces.burn(), table));
        return burn;
    }

    private void newBurn(@Nullable Burn b) {
        burn = b;
        waiting = null;
        sinceStep = 0;
        source = "";
        hintsFired = hintsUp = hintCount = 0;
        oresFed = charcoalSinceOre = 0;
        wasSmelting = false;
        warning = 0;
        shownTo.clear();
    }

    /** One piece from the stack: charcoal, ore, or a cold bloom or head. The caller has checked that it is one of those. */
    public @Nullable String feed(ItemStack stack, Player player) {
        if (!(level instanceof ServerLevel server)) return "";
        if (waiting != null) return "bloomery.not_ready";
        if (out()) return outLine();
        if (!hasShaft()) return "bloomery.light.no_shaft";
        Fed kind = fed(stack);
        if (kind == null) return "";
        long now = server.getGameTime();
        if (kind == Fed.ORE && !BurnTables.ORE.equals(OrePieces.oreId(stack))) return "bloomery.hematite_only";
        Piece scrap = kind == Fed.SCRAP ? Pieces.view(stack) : null;
        if (kind == Fed.SCRAP && (scrap == null || scrap.g.metal() < 1)) return "";
        if (kind == Fed.SCRAP && Pieces.tooHot(stack, now)) return "too_hot";
        boolean cold = burn == null || !burn.lit;
        if (cold && (kind != Fed.CHARCOAL || (burn != null && burn.cold.size() >= burn.k.lightCharcoal))) return "bloomery.cold";
        Burn b = burnToFeed();
        if (b == null) return "bloomery.not_ready";
        if (b.choked) return "bloomery.warn.drowned";
        String noRoom = blowing ? "bloomery.no_room" : "bloomery.bellows_off";
        switch (kind) {
            case CHARCOAL -> {
                double worth = fixedWorth != null ? fixedWorth
                        : Math.round((1.0 + b.k.charcoalSpread * (2.0 * server.getRandom().nextDouble() - 1.0)) * 1000.0) / 1000.0;
                if (!b.feedCharcoal(worth)) return noRoom;
                if (oresFed > 0) charcoalSinceOre++;
                endHint(Hint.STALL, true);
                server.blockEvent(worldPosition, getBlockState().getBlock(), EVENT_CHARCOAL, (int) Math.round((worth - 0.5) * 200.0));
            }
            case ORE -> {
                if (b.room < 1) return noRoom;
                if (!b.feedOre()) return "bloomery.ore_full";
                oresFed++;
                charcoalSinceOre = 0;
                note(BurnTables.ORE);
                endHint(Hint.SHORT, true);
                server.blockEvent(worldPosition, getBlockState().getBlock(), EVENT_PIECE, 0);
            }
            case SCRAP -> {
                if (b.room < 1) return noRoom;
                MetalRecord metal = Pieces.metal(stack);
                if (!b.feedScrap(scrap.g.metal(), metal.carbon(), scrap.g.slagTotal())) return "bloomery.scrap_full";
                note(metal.source());
                server.blockEvent(worldPosition, getBlockState().getBlock(), EVENT_PIECE, 0);
            }
        }
        stack.consume(1, player);
        sound(BloomeryContent.PIECE_LANDS.get(), 0.8f, kind == Fed.CHARCOAL ? 0.7f : 0.5f);
        wasSmelting = !b.smelting.isEmpty();
        update(server);
        return null;
    }

    private void note(String from) {
        if (from == null || from.isEmpty()) from = MetalRecord.MIXED;
        source = source.isEmpty() || source.equals(from) ? from : MetalRecord.MIXED;
    }

    /** A torch, flint and steel or a fire charge. */
    public @Nullable String light(Player by) {
        if (!(level instanceof ServerLevel server)) return "";
        if (waiting != null) return "bloomery.not_ready";
        if (out()) return outLine();
        if (burn != null && burn.lit) return "";
        if (!hasShaft()) return "bloomery.light.no_shaft";
        if (!BellowsBlock.touches(server, worldPosition, facing())) return "bloomery.light.no_bellows";
        if (burn == null || !burn.light()) return "bloomery.light.charcoal";
        blowing = BellowsBlock.blowing(server, worldPosition, facing());
        sinceStep = 0;
        startHint(Hint.LIGHT, server.getGameTime());
        refreshLit();
        update(server);
        return null;
    }

    /** Sneak and right-click on the arch: the slag runs out. */
    public @Nullable String tap(Player by) {
        if (!(level instanceof ServerLevel server)) return "";
        if (waiting != null) return "bloomery.not_ready";
        if (out()) return outLine();
        if (burn == null || !burn.tap()) return "bloomery.tap.nothing";
        endHint(Hint.SLAG, true);
        server.blockEvent(worldPosition, getBlockState().getBlock(), EVENT_TAP, 0);
        sound(BloomeryContent.SLAG_RUNS.get(), 0.9f, 0.8f);
        update(server);
        return null;
    }

    /**
     * Tongs on the arch: the door opens, the burn ends as it stands and the bloom is lifted out on the tongs at the
     * furnace's heat, in one click, whether the fire is alive or dead. Nuggets of melted iron drop in front of the
     * arch. With no bloom and no nuggets the burn goes on.
     */
    public @Nullable String pull(ItemStack tongs, Player by) {
        if (!(level instanceof ServerLevel server)) return "";
        if (waiting != null) return "bloomery.not_ready";
        if (burn == null || !burn.lit) return "bloomery.no_bloom";
        Burn.Result r = burn.result();
        if (r.units() < 1 && r.nuggets() == 0) return "bloomery.no_bloom";
        if (r.units() >= 1 && !TongsItem.held(tongs).isEmpty()) return "bloomery.tongs_full";
        int sparks = burn.sparks();
        burn.pull();
        r = burn.result();
        for (Hint h : Hint.values()) endHint(h, h.endsOnPull);
        long now = server.getGameTime();
        if (r.units() >= 1) {
            ItemStack bloom = bloom(r);
            Pieces.setTemp(bloom, OrePieces.numbers().bloomC, now);
            TongsItem.setHeld(tongs, bloom);
            if (!Hint.TONGS.finishedBy(by)) carrying.put(by, Long.MIN_VALUE / 2);
            double carbon = r.carbonHundredths() / 100.0;
            boolean small = r.units() < burn.k.pickLeast;
            Object[] made = {MetalText.capital(MetalText.label(r.carbonHundredths())), MetalText.carbon(r.carbonHundredths()),
                    MetalText.level(MetalWorth.miningLevel(carbon, burn.k)), MetalWorth.usesFine(carbon, burn.k)};
            // A bloom too small for a pick head is promised no uses: its line stops after the mining level.
            String line = small ? "bloomery.pulled.small" : "bloomery.pulled";
            Handling.say(by, line, made);
            // The one line that says what was made holds for 5 seconds. The bar keeps a line for 3, so it is shown
            // again after 2, unless the player has been told something newer.
            later.add(new Later(by, line, made, now + HINT_TICKS, now));
            // One more sentence, the first that fits.
            String second = null;
            Object[] args = {};
            if (small) second = "bloomery.pulled.too_little";
            else if (r.ranUnits() >= burn.k.ranToldUnits) {
                second = r.nuggets() == 0 ? "bloomery.pulled.ran" : r.nuggets() == 1 ? "bloomery.pulled.ran.nugget" : "bloomery.pulled.ran.nuggets";
                args = new Object[] {r.nuggets()};
            } else if (MetalWorth.label(carbon, burn.k) == MetalWorth.Label.BRITTLE_STEEL) second = "bloomery.pulled.brittle";
            else if (r.lean()) second = "bloomery.pulled.lean";
            else if (r.slaggy()) second = "bloomery.pulled.slaggy";
            // Two ticks short of the line's time: the client puts its own heat readout back on the bar when that
            // time is up, and the second sentence must be there before it, not a tick after.
            if (second != null) later.add(new Later(by, second, args, now + PULL_LINE_TICKS - 2, Later.ALWAYS));
        } else {
            Handling.say(by, r.nuggets() == 1 ? "bloomery.melted_away.nugget" : "bloomery.melted_away.nuggets", r.nuggets());
        }
        dropNuggets(server, r.nuggets());
        server.blockEvent(worldPosition, getBlockState().getBlock(), EVENT_LIFT, sparks);
        newBurn(null);
        refreshLit();
        update(server);
        return null;
    }

    private ItemStack bloom(Burn.Result r) {
        return Pieces.bloom(r.units(), r.slagUnits(), MetalRecord.iron(r.carbonHundredths(), source.isEmpty() ? BurnTables.ORE : source), r.slaggy());
    }

    private void dropNuggets(ServerLevel server, int nuggets) {
        if (nuggets > 0) Block.popResource(server, worldPosition.relative(facing()), new ItemStack(Items.IRON_NUGGET, nuggets));
    }

    private void sound(SoundEvent sound, float volume, float pitch) {
        if (level != null) level.playSound(null, worldPosition, sound, SoundSource.BLOCKS, volume, pitch);
    }

    /** The dull knock of a refused piece. */
    public void knock() {
        sound(BloomeryContent.FURNACE_KNOCKS.get(), 0.6f, 0.6f);
    }

    // ---- the burn ----

    @Override
    public void bellowsChanged() {
        if (!(level instanceof ServerLevel server)) return;
        boolean now = BellowsBlock.blowing(server, worldPosition, facing());
        if (now == blowing) return;
        blowing = now;
        update(server);
    }

    /** While its fire is alight the furnace works its own bellows: one stroke at each breath. */
    @Override
    public boolean strokes() {
        return burning();
    }

    /** With no burn the bellows keep the furnace's own breath, and do not speed up. */
    @Override
    public int breathTicks() {
        BurnNumbers k = OrePieces.burn();
        return k.breathSteps * k.stepTicks;
    }

    void serverTick(ServerLevel server) {
        if (!checked) firstTick(server);
        long now = server.getGameTime();
        if (waiting != null) {
            OreTable table = BurnTables.table();
            if (table == null) return;
            burn = BurnTag.read(waiting, OrePieces.burn(), table);
            waiting = null;
            wasSmelting = !burn.smelting.isEmpty();
            update(server);
        }
        if (!later.isEmpty()) sayLater(server, now);
        if (!carrying.isEmpty()) tongsHint(now);
        if (burn == null) {
            if (!shown.isEmpty()) showHints(server, now);
            return;
        }
        if (burn.burning() && blowing && !held && ++sinceStep >= burn.k.stepTicks) {
            sinceStep = 0;
            step(server);
        }
        if (burn == null) return;
        warn(server, now);
        // The white-tips hint has its 5 seconds on the bar, not behind a warning: its clock waits while no hint can show.
        if (hintUp(Hint.TIPS) && (warning != 0 || now - calmFrom < WARN_TICKS)) tipsAt = now;
        if (hintUp(Hint.TIPS) && now - tipsAt >= Hint.TIPS_TICKS) endHint(Hint.TIPS, true);
        showHints(server, now);
    }

    private void firstTick(ServerLevel server) {
        checked = true;
        blowing = BellowsBlock.blowing(server, worldPosition, facing());
        for (ItemStack bloom : legacy) Block.popResource(server, worldPosition.relative(facing()), bloom);
        if (!legacy.isEmpty()) setChanged();
        legacy = List.of();
        refreshLit();
    }

    /** One step of the burn, and everything that follows from it. */
    private void step(ServerLevel server) {
        Burn b = burn;
        b.step();
        if (b.burning() && b.litSteps % b.k.breathSteps == 0) {
            // A breath is seen as well as heard: the bellows squeeze and the flame jumps.
            BellowsBlock.stroke(server, worldPosition, facing());
            server.blockEvent(worldPosition, getBlockState().getBlock(), EVENT_BREATH, 0);
        }
        if (b.dead) died(server);
        // The burn is saved with the chunk; clients hear of it only when what they draw changes.
        server.getChunkAt(worldPosition).markUnsaved();
        update(server);
    }

    /** The fire has burnt out or drowned. The bloom stays as it stands until tongs lift it. */
    private void died(ServerLevel server) {
        Burn b = burn;
        Burn.Result r = b.result();
        boolean bloom = r.units() >= 1;
        String key = (b.whyDead == Burn.Ended.DROWNED ? "bloomery.dead.drowned" : "bloomery.dead.burnt_out") + (bloom ? ".bloom" : r.nuggets() > 0 ? ".nuggets" : "");
        for (Player p : nearby()) Handling.say(p, key);
        for (Hint h : Hint.values()) endHint(h, false);
        warning = 0;
        server.blockEvent(worldPosition, getBlockState().getBlock(), EVENT_SINK, 0);
        sound(BloomeryContent.FIRE_SINKS.get(), 1.2f, 0.6f);
        // With nothing under the arch the furnace is cold at once, and ready again.
        if (!bloom && r.nuggets() == 0) newBurn(null);
        refreshLit();
    }

    /** Works out the hints and what the clients are shown again, after anything that changed the burn. */
    private void update(ServerLevel server) {
        setChanged();
        hints(server.getGameTime());
        Look now = look();
        if (!now.equals(sent)) {
            sent = now;
            BlockState s = getBlockState();
            server.sendBlockUpdated(worldPosition, s, s, Block.UPDATE_CLIENTS);
        }
    }

    /** What the furnace shows now. */
    public Look look() {
        Burn b = burn;
        if (b == null) return Look.NONE;
        if (!b.lit) return new Look(0, 0, 0, 0, false, false, 0, false, false, false, false, b.cold.size());
        if (b.dead) return new Look(0, 0, b.units(), 0, false, false, (int) b.poolG, false, false, false, true, 0);
        return new Look(b.flame().ordinal(), (int) Math.floor(b.c / 0.05 + 1e-9), b.units(), b.sparks(), b.rising(), b.dripping(), (int) b.poolG, b.choked,
                b.dying(), !blowing, false, 0);
    }

    /** The hearth's and the shaft's block states follow the fire: alight or not, for the light they give. */
    private void refreshLit() {
        if (level == null || level.isClientSide()) return;
        boolean lit = burning();
        BlockState s = getBlockState();
        if (s.getBlock() instanceof HearthBlock && s.getValue(HearthBlock.LIT) != lit) level.setBlock(worldPosition, s.setValue(HearthBlock.LIT, lit), Block.UPDATE_ALL);
        BlockPos up = worldPosition.above();
        BlockState shaft = level.getBlockState(up);
        if (shaft.getBlock() instanceof ShaftBlock && shaft.getValue(ShaftBlock.LIT) != lit) level.setBlock(up, shaft.setValue(ShaftBlock.LIT, lit), Block.UPDATE_ALL);
    }

    // ---- lines, warnings and hints ----

    private void sayLater(ServerLevel server, long now) {
        for (int i = later.size() - 1; i >= 0; i--) {
            Later l = later.get(i);
            if (now < l.at) continue;
            later.remove(i);
            if (!l.player.isRemoved() && (l.ifSaidAt == Later.ALWAYS || Handling.saidAt(l.player) == l.ifSaidAt)) Handling.say(l.player, l.key, l.args);
        }
    }

    /**
     * The warning that applies now: a drowned fire before a dying one before slag that holds the carbon back. Nothing
     * here is remembered from one burn to the next or from one showing to the next: a warning shows in every burn it
     * applies to, for as long as it applies.
     */
    private int warningNow() {
        Burn b = burn;
        if (b == null || !b.burning()) return 0;
        if (b.choked) return 1;
        if (b.dying()) return 2;
        if (b.flame().ordinal() >= Burn.Flame.STEEL.ordinal() && b.units() >= b.k.sparkMinUnits && b.poolG >= b.k.slagWarnG) return 3;
        return 0;
    }

    private static final String[] WARNINGS = {"", "bloomery.warn.drowned", "bloomery.warn.dying", "bloomery.warn.slag"};

    /** A warning is said when it starts and every 5 seconds while it lasts. */
    private void warn(ServerLevel server, long now) {
        int w = warningNow();
        if (w != warning) {
            if (w == 0) calmFrom = now;
            warning = w;
            warnedAt = Long.MIN_VALUE / 2;
        }
        if (w == 0 || now - warnedAt < WARN_TICKS) return;
        warnedAt = now;
        for (Player p : nearby()) Handling.say(p, WARNINGS[w]);
    }

    /** Whether any tongs this player carries hold a piece. */
    private static boolean carriesPiece(Player player) {
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(SmithContent.TONGS.get()) && !TongsItem.held(s).isEmpty()) return true;
        }
        return false;
    }

    /**
     * The hint at a player's first pull: where the bloom is and how to set it down. It waits for the pull's own lines,
     * stays until the bloom has left the tongs, and stands in front of the burn's hints for that player meanwhile.
     */
    private void tongsHint(long now) {
        for (var it = carrying.entrySet().iterator(); it.hasNext();) {
            var e = it.next();
            Player p = e.getKey();
            if (p.isRemoved() || p.level() != level) {
                it.remove();
                continue;
            }
            if (!carriesPiece(p)) {
                Hint.TONGS.finish(p);
                if (e.getValue() > Handling.saidAt(p)) Handling.hint(p, Component.empty());
                else Handling.hintGone(p);
                it.remove();
                continue;
            }
            // Two ticks early, so the heat readout does not flash on the bar between the line and the hint.
            if (now - Handling.saidAt(p) < LINE_TICKS - 2 && now >= Handling.saidAt(p)) continue;
            if (now - e.getValue() >= HINT_TICKS) {
                Handling.hint(p, Hint.TONGS.line());
                e.setValue(now);
            }
        }
    }

    private void startHint(Hint h, long now) {
        if (hintUp(h) || (!h.everyTime() && (hintsFired & h.bit()) != 0)) return;
        hintsFired |= h.bit();
        hintsUp |= h.bit();
        hintOrder[h.ordinal()] = ++hintCount;
        if (h == Hint.TIPS) tipsAt = now;
    }

    /**
     * Takes a hint down. If the player did what it says, or its moment passed as the spec means it to, every player
     * near the furnace who was shown it has finished it and is never shown it again.
     */
    private void endHint(Hint h, boolean done) {
        if (!hintUp(h)) return;
        hintsUp &= ~h.bit();
        Set<UUID> seen = shownTo.remove(h);
        if (done && seen != null) for (Player p : nearby()) if (seen.contains(p.getUUID())) h.finish(p);
    }

    /** Starts and ends the hints that follow from the burn as it stands. Hints that follow from a click are ended there. */
    private void hints(long now) {
        Burn b = burn;
        if (b == null || !b.burning()) return;
        BurnNumbers k = b.k;
        int flame = b.flame().ordinal(), units = b.units(), sparks = b.sparks();
        boolean blue = flame >= Burn.Flame.IRON.ordinal(), tips = flame >= Burn.Flame.STEEL.ordinal(), drips = b.dripping();
        if (blue) {
            endHint(Hint.LIGHT, true);
            startHint(Hint.BLUE, now);
        }
        if (oresFed > 0 && charcoalSinceOre >= 2) endHint(Hint.BLUE, true);
        if (b.poolG >= k.slagHalfG) startHint(Hint.SLAG, now);
        boolean smelting = !b.smelting.isEmpty();
        if (wasSmelting && !smelting && units >= k.sparkMinUnits) startHint(units < k.pickMark ? Hint.SHORT : Hint.FULL, now);
        wasSmelting = smelting;
        if (tips) {
            endHint(Hint.FULL, true);
            if (units >= k.sparkMinUnits && b.poolG < k.slagHalfG) startHint(Hint.TIPS, now);
        }
        if (b.stalled()) startHint(Hint.STALL, now);
        if (sparks >= 2) startHint(Hint.STEADY, now);
        if (flame >= Burn.Flame.TOO_RICH.ordinal()) endHint(Hint.STEADY, true);
        if (sparks >= 3) startHint(Hint.BURST, now);
        if (drips) {
            endHint(Hint.BURST, true);
            startHint(Hint.DRIPS, now);
        } else {
            endHint(Hint.DRIPS, true);
        }
    }

    /**
     * Each player near the furnace sees the newest hint that is up and that they have not finished. A warning outranks
     * every hint, and a hint waits for a line to have had its time. A hint that is done is cleared from the bar at once.
     */
    private void showHints(ServerLevel server, long now) {
        // A lit furnace whose bellows are off says so in place of any hint, until they are on.
        boolean off = burning() && !blowing;
        if (shown.isEmpty() && hintsUp == 0 && !off) return;
        Set<UUID> here = new HashSet<>();
        for (Player p : nearby()) {
            UUID id = p.getUUID();
            here.add(id);
            if (carrying.containsKey(p) && carriesPiece(p)) {
                // The burn's own hints stand behind that one. Nothing is sent: the pull's line is on the bar.
                if (shown.remove(id) != null) Handling.hintGone(p);
                continue;
            }
            Hint best = null;
            if (!off && warning == 0 && now - calmFrom >= WARN_TICKS && burning())
                for (Hint h : Hint.values())
                    if (hintUp(h) && !h.finishedBy(p) && (best == null || hintOrder[h.ordinal()] > hintOrder[best.ordinal()])) best = h;
            Shown s = shown.get(id);
            if (best == null && !off) {
                if (s != null) {
                    shown.remove(id);
                    // A line said in the same tick as the hint was last shown came after it (a click is handled after
                    // the furnace's tick, and no hint is shown over a fresh line): the line stays.
                    if (s.at > Handling.saidAt(p)) Handling.hint(p, Component.empty());
                    else Handling.hintGone(p);
                }
                continue;
            }
            if (now - Handling.saidAt(p) < LINE_TICKS && now >= Handling.saidAt(p)) continue;
            if (s == null || s.hint != best || now - s.at >= HINT_TICKS) {
                Handling.hint(p, best == null ? Component.translatable("smith.wrought.bloomery.bellows_off") : best.line());
                shown.put(id, new Shown(best, now));
                if (best != null) shownTo.computeIfAbsent(best, h -> new HashSet<>()).add(id);
            }
        }
        shown.keySet().retainAll(here);
    }

    // ---- breaking ----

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
     * The furnace is broken, hearth or shaft, by any cause. A cold one gives its charcoal back. A lit one ends its burn
     * as a pull: the bloom is set down hot on the nearest free solid top within 2 blocks, or drops as an item at its
     * heat if there is none, and the nuggets drop with it. What had not smelted yet is lost.
     */
    private void spill(ServerLevel server, BlockPos pos, Direction facing) {
        if (burn == null && waiting != null) burn = BurnTag.read(waiting, OrePieces.burn(), null);
        waiting = null;
        Burn b = burn;
        if (b == null) return;
        if (!b.lit) {
            if (!b.cold.isEmpty()) Block.popResource(server, pos, new ItemStack(Items.CHARCOAL, b.cold.size()));
        } else {
            b.pull();
            Burn.Result r = b.result();
            long now = server.getGameTime();
            if (r.units() >= 1) {
                ItemStack bloom = bloom(r);
                Pieces.setTemp(bloom, OrePieces.numbers().bloomC, now);
                boolean placed = false;
                for (BlockPos spot : restSpots(pos, facing)) {
                    if (!Handling.canRest(server, spot.below(), Direction.UP)) continue;
                    BlockState rest = SmithContent.RESTING_PIECE.get().defaultBlockState().setValue(PieceHolderBlock.AXIS, Geometry.axisFor(facing));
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
            if (r.nuggets() > 0) Block.popResource(server, pos.relative(facing), new ItemStack(Items.IRON_NUGGET, r.nuggets()));
            sound(BloomeryContent.FIRE_SINKS.get(), 1.0f, 0.7f);
        }
        for (Hint h : Hint.values()) endHint(h, false);
        newBurn(null);
    }

    /** The shaft above was broken or taken away, by any cause. */
    void shaftGone() {
        if (!(level instanceof ServerLevel server)) return;
        spill(server, worldPosition, facing());
        refreshLit();
        update(server);
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState old) {
        if (!(level instanceof ServerLevel server)) return;
        spill(server, pos, old.getValue(HearthBlock.FACING));
        for (ItemStack bloom : legacy) Block.popResource(server, pos, bloom);
        legacy = List.of();
        BlockPos up = pos.above();
        BlockState shaft = server.getBlockState(up);
        if (shaft.getBlock() instanceof ShaftBlock && shaft.getValue(ShaftBlock.LIT)) server.setBlock(up, shaft.setValue(ShaftBlock.LIT, false), Block.UPDATE_ALL);
    }

    // ---- saving and sending ----

    private static final String[] SAVED = {"burn", "blowing", "since_step", "source", "hints_fired", "hints_up", "hint_count", "hint_order", "ores_fed",
            "charcoal_since_ore", "was_smelting", "tips_at", "blooms"};
    /** What a stage 1 furnace saved. Read once for its blooms, never written. */
    private static final String[] STAGE_1 = {"state", "charge", "smelt", "lighter", "revision", "clock", "topped_up", "drips", "applied", "burnt_out",
            "opened", "open_temp", "empty"};

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        int[] seen = in.getIntArray("look").orElse(null);
        if (seen != null) {
            // The client's copy: only what it draws.
            look = Look.of(seen);
            return;
        }
        burn = null;
        waiting = in.read("burn", CompoundTag.CODEC).orElse(null);
        blowing = in.getBooleanOr("blowing", false);
        sinceStep = in.getIntOr("since_step", 0);
        source = in.getStringOr("source", "");
        hintsFired = in.getIntOr("hints_fired", 0);
        hintsUp = in.getIntOr("hints_up", 0);
        hintCount = in.getIntOr("hint_count", 0);
        int[] order = in.getIntArray("hint_order").orElse(new int[0]);
        for (int i = 0; i < hintOrder.length; i++) hintOrder[i] = i < order.length ? order[i] : 0;
        oresFed = in.getIntOr("ores_fed", 0);
        charcoalSinceOre = in.getIntOr("charcoal_since_ore", 0);
        wasSmelting = in.getBooleanOr("was_smelting", false);
        tipsAt = in.getLongOr("tips_at", 0);
        // A stage 1 furnace: its blooms come out, and it is cold.
        legacy = new ArrayList<>(in.read("blooms", ItemStack.CODEC.listOf()).orElse(List.of()));
        warning = 0;
        checked = false;
        shown.clear();
        shownTo.clear();
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        CompoundTag saved = burn != null ? BurnTag.write(burn) : waiting;
        if (saved != null) out.store("burn", CompoundTag.CODEC, saved);
        out.putBoolean("blowing", blowing);
        out.putInt("since_step", sinceStep);
        out.putString("source", source);
        out.putInt("hints_fired", hintsFired);
        out.putInt("hints_up", hintsUp);
        out.putInt("hint_count", hintCount);
        out.putIntArray("hint_order", hintOrder.clone());
        out.putInt("ores_fed", oresFed);
        out.putInt("charcoal_since_ore", charcoalSinceOre);
        out.putBoolean("was_smelting", wasSmelting);
        out.putLong("tips_at", tipsAt);
        if (!legacy.isEmpty()) out.store("blooms", ItemStack.CODEC.listOf(), legacy);
    }

    /** Pick-block never copies what is inside. */
    @Override
    public void removeComponentsFromTag(ValueOutput out) {
        for (String key : SAVED) out.discard(key);
        for (String key : STAGE_1) out.discard(key);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        // Clients get what they draw. The burn itself, the stall and the hints stay on the server.
        CompoundTag tag = new CompoundTag();
        tag.putIntArray("look", look().ints());
        return tag;
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    // ---- the client: particles, sounds and what the renderer reads ----

    /** What the client was last told. */
    public Look seen() {
        return look;
    }

    /** The richness the flame stands at, eased toward what was last sent. */
    public double shownC() {
        return shownC;
    }

    /** The shimmer, faded in and out over a second: 0 none, 1 full. */
    public float shimmer() {
        return shimmer;
    }

    /** How far through its time something that began at {@code at} is, 0 to 1; 1 once it is over. */
    private static float through(long now, long at, int ticks) {
        long d = now - at;
        return d < 0 || d >= ticks ? 1f : d / (float) ticks;
    }

    /** The dip of the flame after ore went in: 0 none, 1 deepest. */
    public float dip(long now) {
        return 1f - through(now, dipAt, DIP_TICKS);
    }

    /** How far the flame stands above its height now (pixels): the leap of a fed charcoal, or the jump of a breath. */
    public float leap(long now) {
        float kick = (1f - through(now, kickAt, KICK_TICKS)) * kickHigh;
        float breath = (1f - through(now, breathAt, BREATH_TICKS)) * BREATH_HIGH;
        return Math.max(kick, breath);
    }

    /** The stream of a tap: 0 none, 1 just tapped. */
    public float stream(long now) {
        return 1f - through(now, tapAt, TAP_TICKS);
    }

    @Override
    public boolean triggerEvent(int id, int param) {
        if (level == null || !level.isClientSide()) return id >= EVENT_CHARCOAL && id <= EVENT_BREATH || super.triggerEvent(id, param);
        long now = level.getGameTime();
        var random = level.getRandom();
        double x = worldPosition.getX() + 0.5, z = worldPosition.getZ() + 0.5, top = worldPosition.getY() + 2.05;
        switch (id) {
            case EVENT_CHARCOAL -> {
                // The kick: the flame leaps, higher for a big piece. No sparks or embers: only the bloom throws those.
                kickAt = now;
                double worth = 0.5 + param / 200.0;
                kickHigh = (float) (3.0 + (worth - 0.75) / 0.5 * 5.0);
            }
            case EVENT_BREATH -> breathAt = now;
            case EVENT_PIECE -> {
                // Ore or scrap: a dark puff, and the flame dips.
                dipAt = now;
                for (int i = 0; i < 10; i++)
                    level.addParticle(ParticleTypes.LARGE_SMOKE, x + (random.nextDouble() - 0.5) * 0.4, top + random.nextDouble() * 0.3,
                            z + (random.nextDouble() - 0.5) * 0.4, 0, 0.04, 0);
            }
            case EVENT_TAP -> tapAt = now;
            case EVENT_LIFT -> {
                liftAt = now;
                liftSparks = param;
            }
            case EVENT_SINK -> {
                for (int i = 0; i < 12; i++)
                    level.addParticle(i < 6 ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.LARGE_SMOKE, x + (random.nextDouble() - 0.5) * 0.3, top,
                            z + (random.nextDouble() - 0.5) * 0.3, 0, 0.03 + random.nextDouble() * 0.03, 0);
            }
            default -> {
                return super.triggerEvent(id, param);
            }
        }
        return true;
    }

    /** Sparks off a bloom: a few, steady or bursting, by its carbon. */
    private void throwSparks(int sparks, long now, double x, double y, double z) {
        if (sparks <= 0 || level == null) return;
        var random = level.getRandom();
        // Three levels that cannot be mistaken for each other, in a still as well as in motion (a spark lives two or
        // three ticks): single sparks with gaps between them, a thin unbroken stream straight up, and a wide shower
        // that never stops and bursts every half second.
        // The drawn sparks on the hearth's face carry the level; these few loose ones only add movement, so they are
        // kept thin enough not to hide the drawing.
        int n = sparks == 1 ? 0 : sparks == 2 ? (now % 4 == 0 ? 1 : 0) : now % 10 == 0 ? 6 : 0;
        double across = sparks >= 3 ? 0.9 : sparks == 2 ? 0.06 : 0.1, up = sparks >= 3 ? 0.55 : sparks == 2 ? 0.3 : 0.15;
        for (int i = 0; i < n; i++)
            level.addParticle(ParticleTypes.ELECTRIC_SPARK, x + (random.nextDouble() - 0.5) * 0.2, y, z + (random.nextDouble() - 0.5) * 0.2,
                    (random.nextDouble() - 0.5) * across, up * (0.6 + 0.4 * random.nextDouble()), (random.nextDouble() - 0.5) * across);
    }

    void clientTick() {
        if (level == null) return;
        long now = level.getGameTime();
        Look l = look;
        shownC += (l.c() - shownC) * 0.15;
        shimmer = Math.max(0f, Math.min(1f, shimmer + (l.rising() ? 0.05f : -0.05f)));
        var random = level.getRandom();
        Direction f = facing();
        double x = worldPosition.getX() + 0.5, z = worldPosition.getZ() + 0.5, top = worldPosition.getY() + 2.05;
        // The mouth of the arch, and the ground in front of it.
        double ax = x + 0.42 * f.getStepX(), az = z + 0.42 * f.getStepZ(), ay = worldPosition.getY() + 0.45;
        if (now - liftAt >= 0 && now - liftAt < LIFT_TICKS) throwSparks(liftSparks, now, ax + 0.3 * f.getStepX(), ay + 0.2, az + 0.3 * f.getStepZ());
        if (l.flame() == 0) return;
        if (l.bellowsOff()) {
            // The fire waits: a flicker and thin smoke.
            if (now % 20 == 0) level.addParticle(ParticleTypes.SMOKE, x, top, z, 0, 0.02, 0);
            return;
        }
        double jx = (random.nextDouble() - 0.5) * 0.3, jz = (random.nextDouble() - 0.5) * 0.3;
        Burn.Flame flame = Burn.Flame.values()[Math.max(0, Math.min(Burn.Flame.values().length - 1, l.flame()))];
        switch (flame) {
            case STARVED -> {
                if (random.nextDouble() < (l.dying() ? 0.6 : 0.35)) level.addParticle(ParticleTypes.SMOKE, x + jx, top + 0.2, z + jz, 0, 0.03, 0);
            }
            case TOO_RICH -> {
                // The roar is heard, and seen in the flame itself. It throws no sparks: only the bloom does.
                if (now % 12 == 0) level.playLocalSound(x, top, z, net.minecraft.sounds.SoundEvents.BLASTFURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 1.0f, 0.6f, false);
            }
            default -> { }
        }
        if (l.drowned() && random.nextDouble() < 0.5) level.addParticle(ParticleTypes.LARGE_SMOKE, x + jx, top, z + jz, 0, 0.02, 0);
        throwSparks(l.sparks(), now, ax, ay, az);
        if (l.drips()) {
            if (now % 3 == 0) {
                double side = (random.nextDouble() - 0.5) * 0.35;
                level.addParticle(ParticleTypes.END_ROD, ax + 0.1 * f.getStepX() - side * f.getStepZ(), ay + 0.1, az + 0.1 * f.getStepZ() + side * f.getStepX(), 0, -0.07, 0);
            }
            if (now % 15 == 0) level.playLocalSound(ax, ay, az, BloomeryContent.IRON_DRIPS.get(), SoundSource.BLOCKS, 0.7f, 1.2f, false);
        }
        if (now % 40 == 0) level.playLocalSound(x, ay, z, net.minecraft.sounds.SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 0.5f, 0.8f, false);
    }

    // ---- for tests ----

    /** Takes {@code steps} steps of the burn at once, as if the bellows had blown that long. */
    public void run(int steps) {
        if (!(level instanceof ServerLevel server)) return;
        for (int i = 0; i < steps && burn != null && burn.burning(); i++) step(server);
        if (burn != null) warn(server, server.getGameTime());
        showHints(server, server.getGameTime());
    }

    /** The saved burn of a furnace that has just loaded, if it still waits for its table. */
    public boolean waiting() {
        return waiting != null;
    }

    /** The whole furnace as it is saved, and the same read back: what a chunk unload and reload does to it. */
    public void reload(HolderLookup.Provider registries) {
        CompoundTag tag = saveCustomOnly(registries);
        loadCustomOnly(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, registries, tag));
    }
}
