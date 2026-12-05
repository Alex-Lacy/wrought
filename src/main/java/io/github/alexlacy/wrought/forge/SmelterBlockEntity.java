package io.github.alexlacy.wrought.forge;

import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;

/**
 * The smelter: a shaft furnace built of fire bricks, two blocks square. This block is its base corner, with the taps on
 * its front and a tuyere for a bellows in its side; the rest of the base and one to five layers of shaft above it are
 * fire bricks. Ore and charcoal are tossed in at the top, the fuel burns in the shaft itself, and a bellows drives it.
 *
 * <ul>
 *   <li>Each layer of shaft holds 16 ingots and makes it run hotter: about 1,100 C at full blast with one layer,
 *       1,200 with two, 1,400 with four and 1,550 with five. Without a bellows it only idles (700 to 900 C).</li>
 *   <li>Raw ore gives all its metal here (a crucible traps two thirds of it in the dross), and the draft carries the
 *       ore's sulfur off as fumes. With no open sky above the top the fumes gather and poison whoever is near.</li>
 *   <li>The metal sits in the fuel, so iron takes up all the carbon it can hold and runs out as cast iron, to be fined
 *       down to steel in a crucible.</li>
 *   <li>Two taps, each with a clay plug: the upper runs the slag off onto the ground, the lower runs the metal into the
 *       crucible or mould in front of it. Slag not tapped off first partly follows the metal. With nothing in front the
 *       metal runs out on the ground.</li>
 * </ul>
 */
public class SmelterBlockEntity extends MeltBlockEntity {
    public static final int MAX_HEIGHT = 5;
    /** Nuggets of metal and slag one layer of shaft holds (16 ingots). */
    public static final int LAYER = 144;
    /** Pieces of charcoal one layer of shaft holds. */
    public static final int FUEL_LAYER = 16;
    /** Temperature at full blast by shaft height (C). */
    private static final double[] FULL_BLAST = {0, 1100, 1200, 1300, 1400, 1550};
    /** Nuggets through an open tap per quarter second: fast enough to fill a big mould before the first of it sets. */
    private static final int FLOW = 6;

    int height;
    /** Which side of this block the rest of the shaft stands on (clockwise or anticlockwise of its facing), once found. */
    private Direction side;
    boolean lit;
    double blast;
    boolean open;
    /** The upper tap, and the slag that has run out of it since it was opened. */
    boolean slagOpen;
    private int slagRun;
    private int tick;
    private boolean dirty;
    /** Slag carried along by the running metal, and metal run out on the ground, not yet a whole piece. */
    private double slagCarry;
    /** How far the lining has burned away (0 sound, 1 breached), and metal that has leaked through it. */
    double wear;
    /** Fumes hanging in the room the top opens into, when it has no way out; the room's air blocks, found now and then. */
    double fumes;
    private long[] room = new long[0];
    boolean vented = true;
    private boolean roomKnown;
    /** Air blocks a room can have and still hold the fumes in; anything bigger counts as the open air. */
    static final int ROOM_CAP = 600;
    /** The most fumes a room holds, per air block: twice what already poisons at the stronger level, so a room clears in under a minute once the fire is out. */
    static final double FUMES_CAP = 2;
    /** Metal burnt into the slag by overheating, not yet a whole nugget. */
    private double burnt;
    private int spilled;
    private Metal spilledMetal;

    public SmelterBlockEntity(BlockPos pos, BlockState state) {
        super(Forge.SMELTER_BE.get(), pos, state);
    }

    @Override
    public int capacity() {
        return LAYER * height;
    }

    @Override
    boolean carbonIsFuel() {
        return true;
    }

    @Override
    double maxCarbon() {
        return FUEL_LAYER * height;
    }

    @Override
    public Optional<MetalSources.Charge> chargeOf(ItemStack s) {
        return MetalSources.smelted(s);
    }

    @Override
    void changed() {
        dirty = true;
        setChanged();
    }

    // ----- the shaft -----

    /** Finds the shaft: the three fire bricks completing this block's square, and the layers of four above. */
    void survey() {
        Direction facing = getBlockState().getValue(SmelterBlock.FACING);
        int best = 0;
        Direction bestSide = null;
        for (Direction s : new Direction[]{facing.getClockWise(), facing.getCounterClockWise()}) {
            int h = shaft(s, facing.getOpposite());
            if (h > best) {
                best = h;
                bestSide = s;
            }
        }
        if (best != height || bestSide != side) {
            if (side != null && bestSide != side) brickUp(side); // the stack that stood there is no longer this smelter's
            height = best;
            side = bestSide;
            changed();
        }
        hollow();
    }

    /** The four blocks of a layer {@code up} above this one, each with its two outer sides. */
    private Object[][] layer(int up, Direction s) {
        Direction facing = getBlockState().getValue(SmelterBlock.FACING), back = facing.getOpposite();
        BlockPos p = worldPosition.above(up);
        return new Object[][]{{p, facing, s.getOpposite()}, {p.relative(s), facing, s}, {p.relative(back), back, s.getOpposite()}, {p.relative(s).relative(back), back, s}};
    }

    /** Opens the finished shaft into a hollow stack (see {@link SmelterShaftBlock}), bottom up, and bricks up any left hollow above it. */
    private void hollow() {
        if (side == null) return;
        for (int up = 1; up <= MAX_HEIGHT + 1; up++) {
            for (Object[] c : layer(up, side)) {
                BlockPos q = (BlockPos) c[0];
                BlockState now = level.getBlockState(q);
                if (up <= height) {
                    BlockState want = SmelterShaftBlock.corner((Direction) c[1], (Direction) c[2]);
                    if (up == surfaceLayer()) want = want.setValue(SmelterShaftBlock.SURFACE, surface()).setValue(SmelterShaftBlock.LEVEL, surfaceLevel());
                    if (up == height) want = want.setValue(SmelterShaftBlock.HEAT, Heat.level(temperature)); // the mouth glows with the heat
                    if (now != want) level.setBlock(q, want, 2 | 16); // no shape updates: the layer isn't whole until all four are set
                } else if (now.is(Forge.SMELTER_SHAFT.get())) level.setBlock(q, Forge.FIRE_BRICKS.get().defaultBlockState(), 2 | 16);
            }
        }
    }

    // ----- what shows down the bore -----

    /** What lies on top of everything in the shaft: unmelted pieces, else slag, else the pool, else a bare fire. */
    public SmelterShaftBlock.Surface surface() {
        if (height == 0) return SmelterShaftBlock.Surface.NONE;
        if (solidNuggets() > 0) return SmelterShaftBlock.Surface.CHARGE;
        if (dross > 0) return SmelterShaftBlock.Surface.SLAG;
        if (poolNuggets() > 0) return SmelterShaftBlock.Surface.METAL;
        return lit ? SmelterShaftBlock.Surface.FIRE : SmelterShaftBlock.Surface.NONE;
    }

    /** Layers of shaft the metal and slag fill. */
    private double filled() {
        return Math.min(height, (metalNuggets() + dross) / (double) LAYER);
    }

    /** The layer of shaft (1 is the lowest) that holds the top of the contents, or 0 when nothing shows. */
    public int surfaceLayer() {
        return switch (surface()) {
            case NONE -> 0;
            case FIRE -> 1;
            default -> Math.max(1, (int) Math.ceil(filled() - 1e-9));
        };
    }

    /** How high the contents stand in that layer, in quarters (1 to 4). */
    public int surfaceLevel() {
        if (surface() == SmelterShaftBlock.Surface.NONE || surface() == SmelterShaftBlock.Surface.FIRE) return 1;
        return Math.max(1, Math.min(4, (int) Math.ceil((filled() - (surfaceLayer() - 1)) * 4 - 1e-9)));
    }

    /** What the shaft last showed, and the colour and heat last sent to clients, so both are redone only on a change. */
    private int shown = -1, sentColour = -1, sentHeat = Integer.MIN_VALUE, sentLook;

    /** Keeps the shaft's blocks and the clients' picture of the pool in step with the contents. */
    void show() {
        int now = Heat.level(temperature) << 12 | surface().ordinal() << 8 | surfaceLayer() << 4 | surfaceLevel();
        if (now != shown) {
            shown = now;
            hollow();
        }
        int colour = pool.isEmpty() ? 0x808080 : poolMetal().colour(), heat = (int) Math.floor(temperature / 25);
        int look = java.util.Objects.hash(pieces.size(), pieces.isEmpty() ? 0 : pieces.getLast().nuggets(), poolNuggets() / 9, dross / 9, (int) Math.ceil(carbon), open);
        if (colour != sentColour || heat != sentHeat || look != sentLook) { // the shaft's tint and the renderer read these from this block on the client
            sentColour = colour;
            sentHeat = heat;
            sentLook = look;
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        }
    }

    /** Unmelted metal in the whole charge, as last sent to this client (which is sent only the top pieces). */
    private int clientSolid;

    /** Unmelted nuggets, on a client as the server last said. */
    public int shownSolid() {
        return level != null && level.isClientSide() ? clientSolid : solidNuggets();
    }

    /** The side of the base the shaft stands on (towards the second column), or null with no shaft. */
    public @org.jspecify.annotations.Nullable Direction side() {
        return side;
    }

    public int height() {
        return height;
    }

    public boolean tapOpen() {
        return open;
    }

    /** Pieces of the charge a client is sent to draw: the top of it. */
    public static final int SHOWN_PIECES = 9;

    /**
     * Clients need only what they draw: the pool's colour and amount, the heat, the height and which way the shaft
     * stands, the top of the charge (its last pieces, as their items), the dross and the fuel, and the taps.
     */
    @Override
    public net.minecraft.nbt.CompoundTag getUpdateTag(net.minecraft.core.HolderLookup.Provider registries) {
        var out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, registries);
        out.putInt("colour", pool.isEmpty() ? 0x808080 : poolMetal().colour());
        out.store("temperature", com.mojang.serialization.Codec.DOUBLE, temperature);
        out.putInt("height", height);
        if (side != null) out.putInt("side", side.get3DDataValue());
        out.store("pieces", com.mojang.serialization.Codec.list(Piece.CODEC), java.util.List.copyOf(pieces.subList(Math.max(0, pieces.size() - SHOWN_PIECES), pieces.size())));
        out.putInt("solid", solidNuggets());
        out.store("pool", com.mojang.serialization.Codec.unboundedMap(com.mojang.serialization.Codec.STRING, com.mojang.serialization.Codec.DOUBLE), java.util.Map.copyOf(pool));
        out.putInt("dross", dross);
        out.store("carbon", com.mojang.serialization.Codec.DOUBLE, carbon);
        out.putBoolean("open", open);
        return out.buildResult();
    }

    /** The pool's colour as last sent to this client. */
    public int clientColour() {
        return clientColour;
    }

    /**
     * The smelter a shaft block stands over, or null: down the stack to the base, where the smelter is one of the
     * four blocks of the square this corner belongs to.
     */
    public static SmelterBlockEntity under(net.minecraft.world.level.BlockGetter level, BlockPos shaft) {
        BlockState state = level.getBlockState(shaft);
        if (!state.is(Forge.SMELTER_SHAFT.get())) return null;
        Direction f = state.getValue(SmelterShaftBlock.FACING), in = f.getOpposite(), across = f.getCounterClockWise();
        BlockPos p = shaft.below();
        for (int i = 0; i < MAX_HEIGHT && level.getBlockState(p).is(Forge.SMELTER_SHAFT.get()); i++) p = p.below();
        for (BlockPos q : new BlockPos[]{p, p.relative(in), p.relative(across), p.relative(in).relative(across)})
            if (level.getBlockEntity(q) instanceof SmelterBlockEntity be) return be;
        return null;
    }

    /**
     * Turns every hollow quarter over the base on that side back into fire bricks. A quarter only notices its own
     * layer and the block under it, so without this the second layer and up would stay hollow over a broken base.
     */
    private void brickUp(Direction s) {
        if (level == null) return;
        for (int up = 1; up <= MAX_HEIGHT + 1; up++) {
            for (Object[] c : layer(up, s)) {
                BlockPos q = (BlockPos) c[0];
                if (level.getBlockState(q).is(Forge.SMELTER_SHAFT.get())) level.setBlock(q, Forge.FIRE_BRICKS.get().defaultBlockState(), 2 | 16);
            }
        }
    }

    /** The side of the base corner the tuyere faces out of (away from the shaft), or null before there is a shaft. */
    public @org.jspecify.annotations.Nullable Direction tuyere() {
        return side == null ? null : side.getOpposite();
    }

    /** Whether this block is one of the four of the smelter's base. */
    public boolean base(BlockPos pos) {
        if (height == 0 || side == null) return false;
        for (Object[] c : layer(0, side)) if (c[0].equals(pos)) return true;
        return false;
    }

    private int shaft(Direction s, Direction back) {
        BlockPos p = worldPosition;
        if (!brick(p.relative(s)) || !brick(p.relative(back)) || !brick(p.relative(s).relative(back))) return 0;
        int h = 0;
        while (h < MAX_HEIGHT) {
            BlockPos q = p.above(h + 1);
            if (!brick(q) || !brick(q.relative(s)) || !brick(q.relative(back)) || !brick(q.relative(s).relative(back))) break;
            h++;
        }
        return h;
    }

    private boolean brick(BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.is(Forge.FIRE_BRICKS.get()) || s.is(Forge.SMELTER_SHAFT.get());
    }

    /** The middle of the shaft's open top. */
    private double[] top() {
        Direction back = getBlockState().getValue(SmelterBlock.FACING).getOpposite();
        Direction s = side == null ? back.getClockWise() : side;
        return new double[]{worldPosition.getX() + 0.5 + 0.5 * (s.getStepX() + back.getStepX()), worldPosition.getY() + height + 1,
                worldPosition.getZ() + 0.5 + 0.5 * (s.getStepZ() + back.getStepZ())};
    }

    // ----- running it -----

    public boolean light() {
        if (lit || carbon <= 0 || height == 0) return false;
        lit = true;
        roomKnown = false;
        changed();
        return true;
    }

    /** One stroke of a bellows at the tuyere. */
    public void pump() {
        blast = Math.min(1, blast + 0.3);
    }

    /** Pieces of charcoal burned per second: more for a bigger shaft and a harder blast. */
    double burnRate() {
        return (1 + 2 * blast) * (0.5 + 0.5 * height) / 80;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, SmelterBlockEntity be) {
        if (++be.tick % 5 != 0) return;
        ServerLevel sl = (ServerLevel) level;
        double dt = 0.25;
        if (be.tick % 20 == 0 || be.tick == 5) be.survey();
        be.blast *= Math.exp(-dt / 4);
        if (be.blast < 0.01) be.blast = 0;
        double target = Heat.AIR;
        if (be.lit) {
            double burn = Math.min(be.carbon, dt * be.burnRate());
            if (be.carbon > 0) be.carbonSulfur *= (be.carbon - burn) / be.carbon; // its sulfur goes up the shaft with the smoke
            be.carbon -= burn;
            if (be.carbon <= 1e-6 || be.height == 0) {
                if (be.carbon <= 1e-6) be.carbon = 0;
                be.lit = false;
                level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5f, 0.7f);
            } else {
                double idle = 650 + 50 * be.height;
                target = idle + (FULL_BLAST[be.height] - idle) * be.blast;
            }
            be.setChanged();
        }
        // a big furnace is slow to come up to heat and, full of brick, slow to lose it
        double tau = target > be.temperature ? 12 + 4 * be.height : 90;
        be.temperature = target + (be.temperature - target) * Math.exp(-dt / tau);
        if (be.meltStep() > 0) level.playSound(null, pos, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 0.6f, 0.8f);
        if (be.tick % 10 == 0 && be.height > 0) be.absorbTossed(sl);
        if (be.tick % 20 == 0) be.chemistry(level, pos);
        if (be.slagOpen) be.runSlag(sl, state);
        if (be.open) be.run(sl, state);
        if (be.lit) be.effects(sl);
        if (be.tick % 20 == 0) {
            be.wearLining(sl, state);
            be.overheat();
            if (be.lit || be.fumes > 0) be.fume(sl);
        }
        if (be.tick % 10 == 0 && be.height > 0) be.drawFromHoppers(sl);
        BlockState next = state.setValue(SmelterBlock.LIT, be.lit).setValue(SmelterBlock.OPEN, be.open).setValue(SmelterBlock.SLAG, be.slagOpen).setValue(SmelterBlock.HEAT, Heat.level(be.temperature));
        if (next != state) level.setBlock(pos, next, 3);
        be.show();
        if (be.dirty) {
            be.dirty = false;
            be.setChanged();
        }
    }

    /** Pulls in what has been tossed onto the top of the shaft. */
    private void absorbTossed(ServerLevel level) {
        double[] t = top();
        AABB mouth = new AABB(t[0] - 1, worldPosition.getY() + 1, t[2] - 1, t[0] + 1, t[1] + 0.6, t[2] + 1); // the whole bore, and the rim
        if (lit) { // whatever falls down a burning shaft burns
            AABB bore = new AABB(t[0] - 0.7, worldPosition.getY() + 1, t[2] - 0.7, t[0] + 0.7, t[1], t[2] + 0.7);
            for (net.minecraft.world.entity.LivingEntity e : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, bore)) {
                e.igniteForSeconds(6);
                e.hurtServer(level, level.damageSources().inFire(), 3);
            }
        }
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, mouth)) {
            ItemStack s = e.getItem();
            boolean took = false;
            while (!s.isEmpty()) {
                var charge = chargeOf(s);
                if (charge.isEmpty() || !accept(charge.get(), s)) break;
                s.shrink(1);
                took = true;
            }
            if (took) {
                level.playSound(null, e.blockPosition(), lit ? SoundEvents.LAVA_EXTINGUISH : SoundEvents.STONE_HIT, SoundSource.BLOCKS, 0.4f, 1.1f);
                if (lit) level.sendParticles(ParticleTypes.LAVA, e.getX(), t[1] + 0.1, e.getZ(), 2, 0.1, 0, 0.1, 0);
            }
            if (s.isEmpty()) e.discard();
            else e.setItem(s);
        }
    }

    /** The tap is open: molten metal runs out of it, into whatever is in front. */
    private void run(ServerLevel level, BlockState state) {
        if (poolState() != PoolState.MOLTEN) {
            finishSpill(level, state);
            return;
        }
        Direction facing = state.getValue(SmelterBlock.FACING);
        BlockPos front = worldPosition.relative(facing);
        MeltBlockEntity pot = null;
        MouldBlockEntity mould = null;
        for (BlockPos p : new BlockPos[]{front, front.below()}) {
            if (pot == null && mould == null && level.getBlockEntity(p) instanceof MeltBlockEntity m && m != this) pot = m;
            if (pot == null && mould == null && level.getBlockEntity(p) instanceof MouldBlockEntity m) mould = m;
        }
        int room = pot != null ? pot.space() : mould != null ? mould.space() : FLOW;
        if (room <= 0) { // full: the metal backs up to the tap, and the plug goes back in
            setTap(false);
            return;
        }
        int n = Math.min(Math.min(FLOW, poolNuggets()), room);
        // slag still in the furnace partly follows the metal out
        double carried = dross <= 0 ? 0 : 0.5 * n * dross / (poolNuggets() + dross);
        float inclusions = poolInclusions;
        double x = front.getX() + 0.5 - 0.35 * facing.getStepX(), z = front.getZ() + 0.5 - 0.35 * facing.getStepZ();
        Metal metal = takePool(n);
        slagCarry += carried;
        int slag = Math.min((int) slagCarry, dross);
        slagCarry -= slag;
        dross -= slag;
        if (pot != null) {
            pot.receiveMolten(metal.composition(), n, temperature, inclusions);
            pot.dross += Math.min(slag, pot.space());
            pot.changed();
        } else if (mould != null) {
            mould.receive(metal.composition(), n, temperature, (float) (inclusions + DROSS_INCLUSION * slag / n));
        } else {
            spilled += n;
            spilledMetal = metal.withInclusions((float) (inclusions + DROSS_INCLUSION * slag / n));
            if (spilled >= 9) finishSpill(level, state);
        }
        level.sendParticles(ParticleTypes.LAVA, x, worldPosition.getY() + 0.3, z, 2, 0.05, 0.05, 0.05, 0);
        level.sendParticles(ParticleTypes.FALLING_LAVA, x, worldPosition.getY() + 0.25, z, 3, 0.03, 0.05, 0.03, 0);
        if (tick % 20 == 0) level.playSound(null, front, SoundEvents.LAVA_AMBIENT, SoundSource.BLOCKS, 0.7f, 1.3f);
        if (poolNuggets() == 0) finishSpill(level, state);
    }

    /** Drops what has run out on the ground as a cake. */
    private void finishSpill(ServerLevel level, BlockState state) {
        if (spilled <= 0 || spilledMetal == null) return;
        BlockPos front = worldPosition.relative(state.getValue(SmelterBlock.FACING));
        Containers.dropItemStack(level, front.getX() + 0.5, front.getY() + 0.2, front.getZ() + 0.5, Forge.cake(spilledMetal, spilled, temperature, level.getGameTime()));
        level.playSound(null, front, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.5f, 0.9f);
        spilled = 0;
        spilledMetal = null;
    }

    /** Opens the tap or puts the clay plug back. */
    void setTap(boolean nowOpen) {
        if (open == nowOpen) return;
        open = nowOpen;
        if (!open && level instanceof ServerLevel sl) finishSpill(sl, getBlockState());
        if (level != null) level.playSound(null, worldPosition, open ? SoundEvents.DECORATED_POT_INSERT_FAIL : SoundEvents.MUD_PLACE, SoundSource.BLOCKS, 0.9f, open ? 0.7f : 0.9f);
        changed();
    }

    /** Opens the slag tap or plugs it again. */
    void setSlagTap(boolean nowOpen) {
        if (slagOpen == nowOpen) return;
        slagOpen = nowOpen;
        if (!slagOpen) dropSlag();
        if (level != null) level.playSound(null, worldPosition, slagOpen ? SoundEvents.DECORATED_POT_INSERT_FAIL : SoundEvents.MUD_PLACE, SoundSource.BLOCKS, 0.9f, slagOpen ? 0.9f : 1.1f);
        changed();
    }

    /** The slag tap is open: slag runs out of it, and it is plugged again once the slag is gone. */
    private void runSlag(ServerLevel level, BlockState state) {
        int n = Math.min(FLOW, dross);
        dross -= n;
        slagRun += n;
        if (n > 0) {
            Direction facing = state.getValue(SmelterBlock.FACING);
            level.sendParticles(ParticleTypes.FALLING_LAVA, worldPosition.getX() + 0.5 + 0.55 * facing.getStepX(), worldPosition.getY() + 0.75,
                    worldPosition.getZ() + 0.5 + 0.55 * facing.getStepZ(), 2, 0.05, 0.02, 0.05, 0);
            changed();
        }
        if (dross == 0) setSlagTap(false);
    }

    /** What has run out of the slag tap cools into slag on the ground in front. */
    private void dropSlag() {
        if (slagRun <= 0 || level == null) return;
        BlockPos front = worldPosition.relative(getBlockState().getValue(SmelterBlock.FACING));
        for (ItemStack s : slagFrom(slagRun)) Containers.dropItemStack(level, front.getX() + 0.5, front.getY() + 0.2, front.getZ() + 0.5, s);
        level.playSound(null, front, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.4f, 0.7f);
        slagRun = 0;
    }

    /** Fire and smoke out of the top; fumes, where they can't get away. */
    private void effects(ServerLevel level) {
        double[] t = top();
        var rnd = level.getRandom();
        if (rnd.nextInt(2) == 0) level.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, t[0], t[1] + 0.2, t[2], 0, (rnd.nextDouble() - 0.5) * 0.02, 1, (rnd.nextDouble() - 0.5) * 0.02, 0.06 + 0.04 * blast);
        if (carbon > 0 && CoalSmoke.share(carbon, carbonSulfur / MetalSources.SMELTER_SULFUR) >= CoalSmoke.SHOWS && rnd.nextInt(2) == 0) CoalSmoke.puff(level, t[0], t[1] + 0.3, t[2], 2, 0.4);
        if (blast > 0.15) level.sendParticles(ParticleTypes.FLAME, t[0], t[1] + 0.1, t[2], 2 + (int) (6 * blast), 0.3, 0.15, 0.3, 0.02);
        if (blast > 0.5 && rnd.nextInt(3) == 0) level.sendParticles(ParticleTypes.LAVA, t[0], t[1] + 0.1, t[2], 1, 0.3, 0, 0.3, 0);
        if (tick % 40 == 0) level.playSound(null, worldPosition, SoundEvents.BLASTFURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 0.7f + 0.6f * (float) blast, 0.6f + 0.3f * (float) blast);
    }

    /** The four air blocks over the shaft's top. */
    private BlockPos[] mouth() {
        Direction back = getBlockState().getValue(SmelterBlock.FACING).getOpposite();
        Direction sd = side == null ? back.getClockWise() : side;
        BlockPos p = worldPosition.above(height + 1);
        return new BlockPos[]{p, p.relative(sd), p.relative(back), p.relative(sd).relative(back)};
    }

    /**
     * Where the smoke goes. Under the open sky, or into a space too big to fill, it disperses. Otherwise it fills the
     * room the top opens into (every air block reachable from it), thickening as the fire burns, and poisons whoever
     * stands in it: slowly in a big hall, in seconds in a closet. It thins again once there is a way out.
     */
    private void fume(ServerLevel level) {
        if (lit && (tick % 100 == 0 || !roomKnown)) findRoom(level);
        if (!lit || vented) fumes *= vented ? 0.5 : 0.97;
        else fumes = Math.min(fumes + 80 * burnRate(), FUMES_CAP * Math.max(1, room.length)); // as thick as it gets: it must also clear again
        if (fumes < 0.05) {
            fumes = 0;
            return;
        }
        if (room.length == 0) return;
        double thick = fumes / room.length;
        var rnd = level.getRandom();
        for (int i = 0; i < Math.min(24, 1 + (int) (thick * 30)); i++) {
            BlockPos p = BlockPos.of(room[rnd.nextInt(room.length)]);
            level.sendParticles(thick > 0.3 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE, p.getX() + rnd.nextDouble(), p.getY() + rnd.nextDouble(), p.getZ() + rnd.nextDouble(), 1, 0, 0, 0, 0.005);
        }
        if (thick < 0.15) return;
        var cells = new it.unimi.dsi.fastutil.longs.LongOpenHashSet(room);
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, new AABB(worldPosition).inflate(18))) {
            if (p.isCreative() || p.isSpectator()) continue;
            if (!cells.contains(BlockPos.containing(p.getEyePosition()).asLong()) && !cells.contains(p.blockPosition().asLong())) continue;
            if (thick >= 0.3) p.addEffect(new MobEffectInstance(MobEffects.POISON, 100, thick >= 1 ? 1 : 0));
            Forge.say(p, Component.literal(thick >= 0.3 ? "The smelter's fumes are choking you: get out, or open the room to the sky"
                    : "The smelter's fumes are gathering: they have no way out"), true);
        }
    }

    /** Flood-fills the air from the top of the shaft: a way to the sky, or more air than {@link #ROOM_CAP}, means the smoke gets away. */
    private void findRoom(ServerLevel level) {
        var seen = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        var queue = new java.util.ArrayDeque<BlockPos>();
        for (BlockPos p : mouth()) if (open(level, p) && seen.add(p.asLong())) queue.add(p);
        // a top that is covered over has nowhere to send its smoke: it comes back out around the base
        if (seen.isEmpty()) for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos p = worldPosition.relative(d);
            if (open(level, p) && seen.add(p.asLong())) queue.add(p);
        }
        boolean out = false;
        while (!queue.isEmpty() && !out) {
            BlockPos p = queue.poll();
            // nothing solid overhead (by the height map, which unlike sky light is right the moment a roof goes on or comes off)
            if (level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ()) <= p.getY() || seen.size() > ROOM_CAP) {
                out = true;
                break;
            }
            for (Direction d : Direction.values()) {
                BlockPos q = p.relative(d);
                if (!seen.contains(q.asLong()) && level.isLoaded(q) && open(level, q)) {
                    seen.add(q.asLong());
                    queue.add(q);
                }
            }
        }
        roomKnown = true;
        vented = out;
        room = out ? new long[0] : seen.toLongArray();
    }

    private static boolean open(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.getCollisionShape(level, p).isEmpty() && s.getFluidState().isEmpty();
    }

    /** Takes a charge from each hopper standing over the top of the shaft and pointing down into it. */
    private void drawFromHoppers(ServerLevel level) {
        for (BlockPos p : mouth()) {
            BlockState s = level.getBlockState(p);
            if (!(level.getBlockEntity(p) instanceof net.minecraft.world.level.block.entity.HopperBlockEntity hopper)) continue;
            if (s.getValue(net.minecraft.world.level.block.HopperBlock.FACING) != Direction.DOWN || !s.getValue(net.minecraft.world.level.block.HopperBlock.ENABLED)) continue;
            for (int i = 0; i < hopper.getContainerSize(); i++) {
                ItemStack stack = hopper.getItem(i);
                if (stack.isEmpty()) continue;
                var charge = chargeOf(stack);
                if (charge.isEmpty() || !accept(charge.get(), stack)) continue;
                hopper.removeItem(i, 1);
                break;
            }
        }
    }

    /**
     * The lining burns away while the furnace is hot, faster the hotter it runs (about two hours at copper heat, half an
     * hour at full iron heat). A clay ball patches a tenth of it. Once it is breached, molten metal leaks out at the base.
     */
    private void wearLining(ServerLevel level, BlockState state) {
        if (temperature > 1000) {
            wear = Math.min(1, wear + (1 + Math.max(0, (temperature - 1300) / 100)) / 7200);
            setChanged();
        }
        if (wear > 0.7 && lit && level.getRandom().nextInt(3) == 0)
            level.sendParticles(ParticleTypes.SMOKE, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, 3, 0.55, 0.3, 0.55, 0.005);
        if (wear >= 1 && poolState() == PoolState.MOLTEN) {
            int n = Math.min(2, poolNuggets());
            float inclusions = poolInclusions;
            spilledMetal = takePool(n).withInclusions(inclusions);
            spilled += n;
            level.sendParticles(ParticleTypes.LAVA, worldPosition.getX() + 0.5, worldPosition.getY() + 0.2, worldPosition.getZ() + 0.5, 3, 0.5, 0.1, 0.5, 0);
            if (spilled >= 9 || poolNuggets() == 0) finishSpill(level, state);
        }
    }

    /** How far past a comfortable pouring heat (150 C over the pool's melting point) the furnace is running, in C; 0 if not. */
    double overheated() {
        if (poolState() != PoolState.MOLTEN) return 0;
        return Math.max(0, temperature - (poolRange()[1] + 150));
    }

    /**
     * Once a second: what running hotter than the charge needs costs. Metal burns into the slag (about 5% a minute at
     * 300 C over), and iron above 1,400 C takes up silicon from the lining and the rock (up to 3%), which makes it
     * brittle. Fuel and lining go faster too, by their own rules.
     */
    private void overheat() {
        double over = overheated();
        if (over <= 0) return;
        burnt += poolNuggets() * 0.0003 * over / 100;
        if (burnt >= 1 && poolNuggets() > 1) {
            int n = (int) burnt;
            burnt -= n;
            takePool(Math.min(n, poolNuggets() - 1));
            dross += n;
        }
        if (temperature > 1400 && poolMetal().share("fe") > 0) { // iron picks silicon out of the lining, as much as there is iron
            double si = poolMetal().share("si"), iron = poolMetal().share("fe");
            if (si < 0.03 * iron) addToPool("si", (si + 0.00005 * iron * (temperature - 1400) / 100));
        }
        changed();
    }

    /** Patches the lining with clay; false if it needs none. */
    boolean patch() {
        if (wear < 0.02) return false;
        wear = Math.max(0, wear - 0.1);
        if (level != null) level.playSound(null, worldPosition, SoundEvents.MUD_PLACE, SoundSource.BLOCKS, 0.9f, 0.8f);
        changed();
        return true;
    }

    // ----- what the player reads and gets back -----

    /** Whether its fumes are gathering in a room with no way out. */
    boolean fumesTrapped() {
        return fumes > 0 && room.length > 0;
    }

    /** Why an open tap runs nothing: the plain fact, with the heat it would take. */
    String notRunning() {
        String why = stalled("smelter", temperature);
        if (poolNuggets() == 0) return "Tap open, nothing runs. " + (why != null ? why : "Nothing has melted yet");
        return String.format(Locale.ROOT, "Tap open, nothing runs. Fully molten at %,.0f C, the smelter is at %,.0f C", poolRange()[1], temperature);
    }

    public Component status() {
        if (height == 0) return Component.literal("Smelter: not built yet. It is one corner of a two-by-two base of fire bricks (taps facing out), with one to five "
                + "two-by-two layers of fire bricks on top");
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.ROOT, "Smelter, %d high, %.0f C (%s), ", height, temperature, Heat.describe(temperature)));
        sb.append(lit ? (blast > 0.6 ? "roaring" : blast > 0.15 ? "blown up" : "at idle heat") : carbon > 0 ? "not lit" : "out of fuel");
        sb.append(String.format(Locale.ROOT, ". Fuel: %.1f of %d charcoal", carbon, FUEL_LAYER * height));
        if (lit) sb.append(String.format(Locale.ROOT, " (about %.0f min at this rate)", carbon / burnRate() / 60));
        int metal = metalNuggets();
        sb.append(String.format(Locale.ROOT, ". Charge: %s of %d ingots", metal == 0 ? "none" : CrucibleBlockEntity.ingots(metal), capacity() / 9));
        if (poolNuggets() > 0) {
            double[] r = poolRange();
            sb.append(". ").append(switch (poolState()) {
                case MOLTEN -> "Molten";
                case MUSHY -> String.format(Locale.ROOT, "Mushy, fully molten at %.0f C", r[1]);
                case FROZEN -> String.format(Locale.ROOT, "Set solid, melts from %.0f C", r[0]);
                case EMPTY -> "";
            }).append(": ").append(poolMetal().describe());
        }
        if (!pieces.isEmpty()) sb.append(String.format(Locale.ROOT, ". %d piece%s not melted yet", pieces.size(), pieces.size() == 1 ? "" : "s"));
        if (dross > 0) sb.append(String.format(Locale.ROOT, ". Slag: %d (tap it off before the metal)", dross));
        if (overheated() > 50) sb.append(". Running hotter than this charge needs: metal is burning into the slag");
        if (wear >= 1) sb.append(". Lining breached: molten metal leaks out (patch it with clay)");
        else if (wear > 0.7) sb.append(String.format(Locale.ROOT, ". Lining cracked, %.0f%% gone (patch it with clay)", wear * 100));
        else if (wear > 0.3) sb.append(String.format(Locale.ROOT, ". Lining worn, %.0f%% gone", wear * 100));
        if (fumes > 0 && room.length > 0) sb.append(". Its fumes have no way out");
        sb.append(slagOpen ? ". Slag tap open" : ". Slag tap plugged").append(open ? ", metal tap open" : ", metal tap plugged")
                .append(" (sneak-use the upper or lower half to open or plug)");
        return Component.literal(sb.toString());
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level == null) return;
        if (side != null) brickUp(side);
        dropSlag();
        finishSpill((ServerLevel) level, state);
        for (ItemStack s : contentsAsItems()) Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, s);
        if (!lit && carbon >= 1) Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                new ItemStack(Items.CHARCOAL, (int) Math.min(64, Math.floor(carbon)))); // coal comes back coked, never the other way
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        height = in.getIntOr("height", 0);
        lit = in.getBooleanOr("lit", false);
        open = in.getBooleanOr("open", false);
        slagOpen = in.getBooleanOr("slag_open", false);
        slagRun = in.getIntOr("slag_run", 0);
        wear = in.read("wear", com.mojang.serialization.Codec.DOUBLE).orElse(0.0);
        fumes = in.read("fumes", com.mojang.serialization.Codec.DOUBLE).orElse(0.0);
        blast = in.read("blast", com.mojang.serialization.Codec.DOUBLE).orElse(0.0);
        if (level != null && level.isClientSide()) {
            side = in.getInt("side").map(Direction::from3DDataValue).orElse(null);
            clientSolid = in.getIntOr("solid", solidNuggets());
        }
        if (level != null && level.isClientSide()) { // the shaft's tint is baked into its chunk: redraw it when the colour or heat changes
            for (int up = 1; up <= MAX_HEIGHT; up++) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos q = worldPosition.offset(dx, up, dz);
                BlockState s = level.getBlockState(q);
                if (s.is(Forge.SMELTER_SHAFT.get()) && s.getValue(SmelterShaftBlock.SURFACE) != SmelterShaftBlock.Surface.NONE) level.sendBlockUpdated(q, s, s, 8);
            }
        }
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("height", height);
        out.putBoolean("lit", lit);
        out.putBoolean("open", open);
        out.putBoolean("slag_open", slagOpen);
        out.putInt("slag_run", slagRun);
        out.store("wear", com.mojang.serialization.Codec.DOUBLE, wear);
        out.store("fumes", com.mojang.serialization.Codec.DOUBLE, fumes);
        out.store("blast", com.mojang.serialization.Codec.DOUBLE, blast);
    }
}
