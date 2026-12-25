package wrought.smith;

import wrought.smith.ForgeBlock.Fire;
import wrought.smith.rule.AnvilRule;
import wrought.smith.rule.BlowEvent;
import wrought.smith.rule.WorthRule;
import java.util.ArrayList;
import wrought.smith.rule.ForgeRule;
import wrought.smith.rule.Heat;
import wrought.smith.rule.HeatState;
import wrought.smith.rule.Piece;
import wrought.smith.rule.WorkingTable;
import java.util.List;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * The forge's block entity: fuel, whether it is lit, and one piece in the fire. The piece's heat is stored as
 * (temperature, time, fire temperature) and worked out on read; it is written afresh at every change of the fire, so
 * the fire can change temperature at once. The piece carries no {@code wrought:hot} component while it is in the fire
 * and gets it back when it is taken out. While lit, the forge acts once a second: it burns fuel, and a piece above its
 * burn point loses 1 unit of metal for each full second it spends there.
 */
public class ForgeBlockEntity extends BlockEntity implements PieceHolder, BellowsBlock.Blown {
    /** Seconds of gentle burning one charcoal gives. */
    public static final int FUEL_PER_CHARCOAL = 80;
    public static final int MAX_CHARCOAL = 16;

    /** Fuel left, in seconds of gentle burning. */
    private int fuel;
    private boolean lit;
    private ItemStack piece = ItemStack.EMPTY;
    /** The piece was at {@link #temp0} °C at game time {@link #time0}, in a fire at {@link #fire0} °C (0 for no fire). */
    private double temp0 = Heat.AIR_C, fire0;
    private long time0;
    /** Ticks since the forge last acted; it acts every 20. */
    private int sinceSecond;
    /** Whether the piece was above its burn point when the forge last acted. */
    private boolean wasBurning;
    /** Whether those near have been told that this piece burns, in this heat. */
    private boolean toldBurning;

    public ForgeBlockEntity(BlockPos pos, BlockState state) {
        super(SmithContent.FORGE_BE.get(), pos, state);
    }

    public boolean lit() {
        return lit;
    }

    public int fuel() {
        return fuel;
    }

    /** The piece in the fire, for reading; empty if none. */
    public ItemStack piece() {
        return piece;
    }

    public Fire fire() {
        return getBlockState().getValue(ForgeBlock.FIRE);
    }

    @Override
    public boolean hasPiece() {
        return !piece.isEmpty();
    }

    @Override
    public double pieceTemp(long now) {
        if (piece.isEmpty()) return Heat.AIR_C;
        long dt = Math.max(0, now - time0);
        return fire0 > 0 ? Heat.inFire(temp0, fire0, dt) : Heat.cool(temp0, dt);
    }

    /**
     * Ticks until the piece in the forge drops a heat state, for the fading cue: at the open-air pace when the fire is
     * out, toward the fire's own heat when the fire is cooler than the piece, and never while the fire is heating it.
     */
    public double pieceTicksToDropState(long now) {
        if (piece.isEmpty()) return Double.POSITIVE_INFINITY;
        double temp = pieceTemp(now);
        return fire0 > 0 ? Heat.ticksToDropStateInFire(temp, fire0) : Heat.ticksToDropState(temp);
    }

    /** Only workpieces go in the fire. A finished head is refused. */
    @Override
    public String refuses(ItemStack stack) {
        if (Pieces.isWorkpiece(stack)) return null;
        return Pieces.isHead(stack) ? "forge.finished" : "not_a_piece";
    }

    @Override
    public String fullKey() {
        return "forge.holds_piece";
    }

    @Override
    public void put(ItemStack stack, long now) {
        temp0 = Pieces.temp(stack, now);
        time0 = now;
        fire0 = fire().tempC;
        stack.remove(SmithContent.HOT.get());
        piece = stack;
        wasBurning = false;
        toldBurning = false;
        changed();
    }

    /**
     * Taking a piece out of a lit fire at Red or hotter starts a new heat: its heat count rises by 1 and it owes scale.
     * A forge that is unlit or burnt out is only a place to lie: nothing is counted, however hot the piece still is.
     */
    @Override
    public ItemStack take(long now) {
        ItemStack out = piece;
        double temp = pieceTemp(now);
        piece = ItemStack.EMPTY;
        Piece p = Pieces.read(out);
        // A loose pile takes no scale and counts no heats until it is welded.
        if (p != null && lit && !Stocks.isLoose(out)) {
            int heats = p.heats;
            ForgeRule.leaveFire(p, HeatState.of(temp));
            // Its first heat makes a bar or offcut laid alone a billet for good.
            if (p.heats > heats) out = Stocks.billet(out);
            Pieces.write(out, p);
        }
        Pieces.setTemp(out, temp, now);
        changed();
        return out;
    }

    /** Adds one charcoal's worth of fuel; false if the forge already holds {@link #MAX_CHARCOAL}. */
    public boolean addCharcoal() {
        if (fuel + FUEL_PER_CHARCOAL > MAX_CHARCOAL * FUEL_PER_CHARCOAL) return false;
        fuel += FUEL_PER_CHARCOAL;
        refreshFire();
        changed();
        return true;
    }

    /** The charcoal in the forge, a piece that is part burnt counting as one: "Charcoal: 5 of 8." */
    public int charcoal() {
        return (fuel + FUEL_PER_CHARCOAL - 1) / FUEL_PER_CHARCOAL;
    }

    /** A lit fire is low under a quarter of the charcoal the forge holds. */
    public static final int LOW_FUEL = MAX_CHARCOAL * FUEL_PER_CHARCOAL / 4;

    /** Says a line to every player near the forge: the fire has no one player behind it. */
    private void tellNear(String key) {
        if (level != null) Handling.sayNear(level, worldPosition, key);
    }

    /** Fills the fuel to {@code charcoal} pieces' worth, for the kit and tests. */
    public void setCharcoal(int charcoal) {
        fuel = Math.max(0, Math.min(MAX_CHARCOAL, charcoal)) * FUEL_PER_CHARCOAL;
        if (fuel == 0) lit = false;
        refreshFire();
        changed();
    }

    /** Lights the fire; false if there is no fuel. */
    public boolean light() {
        if (fuel <= 0) return false;
        lit = true;
        sinceSecond = 0;
        refreshFire();
        changed();
        return true;
    }

    /** Whether a working bellows faces this forge. */
    private boolean blown() {
        return level != null && BellowsBlock.blowing(level, worldPosition, null);
    }

    @Override
    public void bellowsChanged() {
        refreshFire();
    }

    /**
     * Works the fire's state out again (out, gentle or blown) and, if it changed, writes the piece's heat afresh under
     * the new fire and sets the block's look and light.
     */
    public void refreshFire() {
        if (level == null || level.isClientSide()) return;
        Fire now = !lit || fuel <= 0 ? Fire.OUT : blown() ? Fire.BLOWN : Fire.GENTLE;
        boolean low = now != Fire.OUT && fuel < LOW_FUEL;
        BlockState state = getBlockState();
        boolean wasLow = state.getValue(ForgeBlock.LOW);
        if (state.getValue(ForgeBlock.FIRE) == now && wasLow == low) return;
        long time = level.getGameTime();
        if (!piece.isEmpty() && state.getValue(ForgeBlock.FIRE) != now) {
            temp0 = pieceTemp(time);
            time0 = time;
            fire0 = now.tempC;
        }
        level.setBlock(worldPosition, state.setValue(ForgeBlock.FIRE, now).setValue(ForgeBlock.LOW, low), Block.UPDATE_ALL);
        // A fire that runs low shows it and says it once (spec 18.4): the bed has just dimmed.
        if (low && !wasLow) tellNear("forge.low");
        changed();
    }

    void serverTick(ServerLevel level) {
        if (!lit) return;
        if (++sinceSecond < 20) return;
        sinceSecond = 0;
        Fire fire = fire();
        fuel = Math.max(0, fuel - fire.fuelUse);
        boolean burning = false;
        if (!piece.isEmpty()) {
            burning = pieceTemp(level.getGameTime()) >= burnC(piece);
            if (burning && wasBurning) {
                burn(level);
                // A loss is never silent (spec 20.5): those near are told once in the heat that it burns.
                if (!toldBurning) {
                    toldBurning = true;
                    Handling.sayNear(level, worldPosition, "forge.burning");
                }
            }
        }
        wasBurning = burning;
        if (fuel <= 0) {
            lit = false;
            refreshFire();
            level.playSound(null, worldPosition, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.4f, 1.2f);
            // A fire that dies is not left for the smith to notice by the colour of the bed.
            // It stays on screen as long as a hint does (spec 19.6).
            Handling.sayNearHeld(level, worldPosition, "forge.burnt_out");
        } else refreshFire();
        setChanged();
    }

    /** A full second above the burn point: 1 unit off the tallest cell. A piece burnt down to nothing is gone, with one last burst of sparks. */
    private void burn(ServerLevel level) {
        Piece p = Pieces.read(piece);
        if (p == null) return;
        // One piece laid alone burns as the billet it is; only a loose pile burns piece by piece.
        List<AnvilRule.Stock> pile = Stocks.isLoose(piece) ? Stocks.pile(piece) : null;
        if (pile == null) piece = Stocks.billet(piece);
        List<BlowEvent> ev;
        if (pile != null) {
            // Each piece of a pile burns by its own makeup: a unit a second from every piece at or above its burn heat.
            pile = new ArrayList<>(pile);
            int lost = AnvilRule.burnSecond(pile, pieceTemp(level.getGameTime()));
            ev = lost > 0 ? List.of(BlowEvent.of(BlowEvent.Kind.BURN, lost)) : List.of();
            if (!pile.isEmpty()) {
                Stocks.writePile(piece, pile);
                p = Pieces.read(piece);
            } else p = new Piece(new wrought.smith.rule.Grid(), 0);
        } else ev = ForgeRule.burn(p);
        if (p.g.metal() <= 0) {
            piece = ItemStack.EMPTY;
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, worldPosition.getX() + 0.5, worldPosition.getY() + 0.8, worldPosition.getZ() + 0.5, 16, 0.15, 0.1, 0.15, 0.3);
            level.playSound(null, worldPosition, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.6f, 1.6f);
        } else if (pile == null) {
            Pieces.write(piece, p);
        }
        if (!ev.isEmpty()) changed();
    }

    /** Sparks drawn from the piece's heat: one white spark each half second from the warning point, a shower once it burns. */
    void clientTick() {
        if (level == null || piece.isEmpty() || fire0 <= 0) return;
        long now = level.getGameTime();
        double temp = pieceTemp(now);
        var random = level.getRandom();
        double x = worldPosition.getX() + 0.5, y = worldPosition.getY() + 0.8, z = worldPosition.getZ() + 0.5;
        // The glisten, one level under the sparks: a stand-in until the drawn sign is made. One glint each half
        // second for every piece that is at its own welding heat.
        int glistening = glistening(piece, temp);
        if (glistening > 0 && now % 10 == 0)
            for (int i = 0; i < glistening; i++)
                level.addParticle(ParticleTypes.WAX_OFF, x + (random.nextDouble() - 0.5) * 0.3, y - 0.05, z + (random.nextDouble() - 0.5) * 0.3, 0, 0.02, 0);
        if (temp < sparksC(piece)) return;
        if (temp >= burnC(piece)) {
            for (int i = 0; i < 3; i++)
                level.addParticle(ParticleTypes.ELECTRIC_SPARK, x + (random.nextDouble() - 0.5) * 0.3, y, z + (random.nextDouble() - 0.5) * 0.3,
                        (random.nextDouble() - 0.5) * 0.6, 0.3 + random.nextDouble() * 0.5, (random.nextDouble() - 0.5) * 0.6);
            if (now % 4 == 0) level.playLocalSound(x, y, z, wrought.bloomery.BloomeryContent.IRON_SPARKS.get(), SoundSource.BLOCKS, 1.0f, 1.6f, false);
        } else if (now % 10 == 0) {
            level.addParticle(ParticleTypes.ELECTRIC_SPARK, x + (random.nextDouble() - 0.5) * 0.2, y, z + (random.nextDouble() - 0.5) * 0.2,
                    (random.nextDouble() - 0.5) * 0.3, 0.4, (random.nextDouble() - 0.5) * 0.3);
            // The warning has to carry over a blown fire.
            level.playLocalSound(x, y, z, wrought.bloomery.BloomeryContent.IRON_SPARKS.get(), SoundSource.BLOCKS, 1.0f, 1.8f, false);
        }
    }

    /** The heat at which the piece, or the first piece of a pile, burns. */
    public static double burnC(ItemStack piece) {
        List<AnvilRule.Stock> pile = Stocks.pile(piece);
        return pile != null ? AnvilRule.weldWindow(pile)[1] : Pieces.table(piece).burnC();
    }

    /** The heat from which the piece, or the first piece of a pile, throws warning sparks. */
    public static double sparksC(ItemStack piece) {
        return burnC(piece) - WorthRule.SPARKS_UNDER;
    }

    /** How many pieces glisten at this heat: each by its own makeup. A bloom does not glisten. */
    static int glistening(ItemStack piece, double tempC) {
        List<AnvilRule.Stock> pile = Stocks.pile(piece);
        if (pile == null) {
            Piece p = Pieces.view(piece);
            if (p == null || p.isBloom() || !Pieces.isWorkpiece(piece)) return 0;
            return AnvilRule.surface(Pieces.metal(piece).makeup(), tempC) != AnvilRule.Surface.DRY ? 1 : 0;
        }
        int n = 0;
        for (AnvilRule.Stock q : pile) if (AnvilRule.surface(q.makeup(), tempC) != AnvilRule.Surface.DRY) n++;
        return n;
    }

    /** The action bar status: the fire's state and how long the fuel lasts at this rate. */
    public Component status() {
        Fire fire = fire();
        if (fire == Fire.OUT) return Component.translatable(fuel > 0 ? "smith.wrought.forge.status.unlit" : "smith.wrought.forge.status.empty", fuel / FUEL_PER_CHARCOAL);
        int seconds = fuel / fire.fuelUse;
        Component left = seconds >= 60 ? Component.translatable("smith.wrought.forge.minutes", seconds / 60) : Component.translatable("smith.wrought.forge.seconds", seconds);
        return Component.translatable("smith.wrought.forge.status." + fire.getSerializedName(), left);
    }

    private void changed() {
        setChanged();
        if (level instanceof ServerLevel server) {
            BlockState state = getBlockState();
            server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    /** Breaking the forge drops its piece, with its heat, and its unburnt charcoal. */
    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level == null) return;
        if (!piece.isEmpty()) {
            ItemStack out = piece;
            Pieces.setTemp(out, pieceTemp(level.getGameTime()), level.getGameTime());
            piece = ItemStack.EMPTY;
            Block.popResource(level, pos, out);
        }
        int charcoal = fuel / FUEL_PER_CHARCOAL;
        fuel = 0;
        if (charcoal > 0) Block.popResource(level, pos, new ItemStack(Items.CHARCOAL, charcoal));
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        fuel = in.getIntOr("fuel", 0);
        lit = in.getBooleanOr("lit", false);
        piece = in.read("piece", ItemStack.CODEC).orElse(ItemStack.EMPTY);
        temp0 = in.getDoubleOr("temp", Heat.AIR_C);
        time0 = in.getLongOr("time", 0);
        fire0 = in.getDoubleOr("fire", 0);
        wasBurning = in.getBooleanOr("burning", false);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("fuel", fuel);
        out.putBoolean("lit", lit);
        if (!piece.isEmpty()) {
            out.store("piece", ItemStack.CODEC, piece);
            out.putDouble("temp", temp0);
            out.putLong("time", time0);
            out.putDouble("fire", fire0);
            out.putBoolean("burning", wasBurning);
        }
    }

    /** Pick-block never copies the piece or the fuel. */
    @Override
    public void removeComponentsFromTag(ValueOutput out) {
        for (String key : new String[] {"piece", "temp", "time", "fire", "burning", "fuel", "lit"}) out.discard(key);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
