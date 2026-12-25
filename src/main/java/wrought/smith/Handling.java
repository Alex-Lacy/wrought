package wrought.smith;

import wrought.smith.rule.AnvilRule;
import wrought.smith.rule.Finish;
import wrought.smith.rule.Pattern;
import wrought.smith.rule.Heat;
import wrought.smith.rule.HeatState;
import wrought.smith.rule.Piece;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.neoforged.neoforge.network.PacketDistributor;
import wrought.Wrought;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.TriState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;

/**
 * Moving pieces by hand and by tongs (spec section 5). Every refusal says why on the action bar. "Too hot" always
 * means {@link Heat#TOO_HOT_C} or hotter.
 */
public final class Handling {
    private Handling() {}

    /** Any line on the action bar is this many characters at most (spec 18.2). */
    public static final int LINE_MAX = 80;

    /** A quenched piece comes out at this temperature (°C). */
    public static final double QUENCHED_C = 40;

    /** Shows a refusal or a result on the player's action bar. */
    public static void say(Player player, String key, Object... args) {
        if (player.level().isClientSide()) return;
        Component line = Component.translatable("smith.wrought." + key, args);
        SAID.put(player, line);
        SAID_AT.put(player, player.level().getGameTime());
        ON_BAR.put(player, line);
        player.sendOverlayMessage(line);
    }

    /** How far a block's own line carries: one with no player behind it, such as a fire dying or a bellows switched by a signal. */
    public static final double NEAR = 8;
    /** Scripted players, who are in no level's list, to be told with those near. For tests. */
    static final java.util.Set<Player> SCRIPTED = Collections.newSetFromMap(Collections.synchronizedMap(new WeakHashMap<>()));

    /** How long a hint, or a line that must not be missed, stays on the action bar (ticks). A plain line fades after about 3 seconds. */
    public static final int HOLD_TICKS = 160;
    private static final Map<Player, Object[]> HELD = Collections.synchronizedMap(new WeakHashMap<>());

    /** Keeps what the action bar shows now up for {@link #HOLD_TICKS}, unless something else is shown meanwhile. */
    public static void hold(Player player) {
        Component line = ON_BAR.get(player);
        if (line != null && !player.level().isClientSide()) HELD.put(player, new Object[] {line, player.level().getGameTime() + HOLD_TICKS});
    }

    /** Shows a held line again, so it does not fade; called a few times a second for each player. */
    static void tickHeld(Player player) {
        Object[] held = HELD.get(player);
        if (held == null) return;
        if (ON_BAR.get(player) != held[0] || player.level().getGameTime() >= (Long) held[1]) HELD.remove(player);
        else player.sendOverlayMessage((Component) held[0]);
    }

    /** Whether a line is being held on this player's action bar. For tests. */
    static boolean holding(Player player) {
        return HELD.containsKey(player);
    }

    /** {@link #sayNear}, and the line stays up as long as a hint does. */
    public static void sayNearHeld(Level level, BlockPos pos, String key) {
        for (Player player : sayNear(level, pos, key)) hold(player);
    }

    /** Says a line to every player within {@link #NEAR} blocks of a block. Returns who was told. */
    public static List<Player> sayNear(Level level, BlockPos pos, String key, Object... args) {
        List<Player> told = new ArrayList<>();
        if (level.isClientSide()) return told;
        List<Player> all = new ArrayList<>(level.players());
        synchronized (SCRIPTED) {
            for (Player p : SCRIPTED) if (p.level() == level && !all.contains(p)) all.add(p);
        }
        for (Player player : all)
            if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= NEAR * NEAR) {
                say(player, key, args);
                told.add(player);
            }
        return told;
    }

    /** The last line said to this player and not yet read by a test, or null. Compared by identity to tell whether something new was said. */
    static Component said(Player player) {
        return SAID.get(player);
    }

    /** The game time of the last line {@link #say} or {@link #sayLine} showed this player; far in the past if none. */
    public static long saidAt(Player player) {
        Long at = SAID_AT.get(player);
        return at == null ? Long.MIN_VALUE / 2 : at;
    }

    /**
     * Shows a hint on the player's action bar. A hint is not a line: it never counts as the last thing said, so a
     * refusal or a result is not hidden behind it, and it waits for a line to clear.
     */
    public static void hint(Player player, Component line) {
        if (player.level().isClientSide()) return;
        HINTED.put(player, line);
        ON_BAR.put(player, line);
        player.sendOverlayMessage(line);
    }

    /**
     * A hint that has gone from the bar without anything being sent: a line was said over it, and the line stays. The
     * hint is no longer what the bar shows.
     */
    public static void hintGone(Player player) {
        HINTED.remove(player);
    }

    /** The last thing sent to this player's action bar, line or hint, as text; empty if it was cleared. For tests. */
    public static String onBar(Player player) {
        Component line = ON_BAR.get(player);
        return line == null ? "" : line.getString();
    }

    /** Forgets when this player was last told a line, so a hint need not wait for it. For tests, which cannot wait. */
    public static void forgetSaidAt(Player player) {
        SAID_AT.remove(player);
    }

    /** The hint on this player's action bar, as text; empty if none, or if it has been cleared. For tests. */
    public static String lastHint(Player player) {
        Component line = HINTED.get(player);
        return line == null ? "" : line.getString();
    }

    /** Shows a line that is already put together, such as a furnace's count of its charge. */
    public static void sayLine(Player player, Component line) {
        if (player.level().isClientSide()) return;
        SAID.put(player, line);
        SAID_AT.put(player, player.level().getGameTime());
        ON_BAR.put(player, line);
        player.sendOverlayMessage(line);
    }

    /**
     * The lines that tell a smith how this metal forges, as keys: that it crumbles if struck at some heats, and that
     * it is too stiff to move at some. Worked out from the makeup; most metal has neither.
     */
    public static List<String> metalLines(MetalRecord metal) {
        return MetalText.behaviourKeys(metal.makeup());
    }

    /**
     * The first time a piece is set down on an anvil, the smith is told how it forges, in one line. The piece is
     * marked so it is said once.
     */
    static void tellMetal(Player player, ItemStack piece) {
        if (player.level().isClientSide() || piece.has(SmithContent.TOLD.get())) return;
        List<String> keys = metalLines(Pieces.metal(piece));
        if (keys.isEmpty()) return;
        piece.set(SmithContent.TOLD.get(), Unit.INSTANCE);
        MutableComponent all = Component.empty();
        for (int i = 0; i < keys.size(); i++) all.append(i > 0 ? " " : "").append(Component.translatable(keys.get(i)));
        SAID.put(player, all);
        if (player instanceof ServerPlayer smith) PacketDistributor.sendToPlayer(smith, new MetalLinesPayload(keys));
    }

    /** The lines to show a smith who has just set a piece on the anvil, each for {@link #METAL_LINE_TICKS}. */
    public record MetalLinesPayload(List<String> keys) implements CustomPacketPayload {
        public static final Type<MetalLinesPayload> TYPE = new Type<>(Wrought.id("metal_lines"));
        public static final StreamCodec<ByteBuf, MetalLinesPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(256).apply(ByteBufCodecs.list(8)), MetalLinesPayload::keys, MetalLinesPayload::new);

        @Override
        public Type<MetalLinesPayload> type() {
            return TYPE;
        }
    }

    /** How long each of the metal's lines stays on the action bar. */
    public static final int METAL_LINE_TICKS = 80;

    /** The last line said to each player. The game tests read it: a scripted player has no screen. */
    private static final Map<Player, Component> SAID = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Player, Long> SAID_AT = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Player, Component> HINTED = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Player, Component> ON_BAR = Collections.synchronizedMap(new WeakHashMap<>());

    /** The last line {@link #say} put on this player's action bar, as text; empty if none. Reading it forgets it. */
    public static String lastSaid(Player player) {
        Component line = SAID.remove(player);
        return line == null ? "" : line.getString();
    }

    /**
     * The finish is named when the piece becomes a head, never before and never as a loss. A head forged in few
     * enough heats is still black from the fire, so it is told as thin scale that will grind bright; a plain or
     * fire-scaled one says nothing. Returns whether it spoke.
     */
    static boolean sayFinish(Player player, ItemStack head) {
        Piece p = Pieces.view(head);
        if (p == null || Finish.of(p) != Finish.BRIGHT) return false;
        if (p.heats == 1) say(player, "finish.thin_scale.one");
        else say(player, "finish.thin_scale.many", p.heats);
        return true;
    }

    /** {@link Pieces#finish} for a piece a player is taking: if that makes it a head, its finish is named. */
    static ItemStack finished(Player player, ItemStack piece) {
        ItemStack out = Pieces.finish(piece);
        if (Pieces.isHead(out) && !Pieces.isHead(piece)) sayFinish(player, out);
        return out;
    }

    static void tooHot(Level level, BlockPos pos, Player player) {
        say(player, "too_hot");
        level.playSound(null, pos, SoundEvents.GENERIC_BURN, SoundSource.PLAYERS, 0.35f, 1.6f);
    }

    /**
     * Right-click on a forge, anvil or resting piece with the main hand: tongs take or put a piece, a piece in the hand
     * is put in, and an empty hand takes a piece that is not too hot. Returns PASS for anything else, so the block can
     * go on to its own actions.
     */
    public static InteractionResult useHolder(PieceHolder holder, ItemStack stack, Level level, BlockPos pos, Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        boolean tongs = stack.is(SmithContent.TONGS.get());
        if (!tongs && !stack.isEmpty() && !Pieces.isPiece(stack)) return InteractionResult.PASS;
        if (stack.isEmpty() && !holder.hasPiece()) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        long now = level.getGameTime();
        ItemStack carried = tongs ? TongsItem.held(stack) : stack;
        if (carried.isEmpty()) {
            if (!holder.hasPiece()) {
                say(player, "nothing_to_take");
                return InteractionResult.CONSUME;
            }
            if (!tongs && holder.pieceTemp(now) >= Heat.TOO_HOT_C) {
                tooHot(level, pos, player);
                return InteractionResult.CONSUME;
            }
            ItemStack piece = holder.take(now);
            // One piece laid alone stays the stock it was until its first heat or blow: the tongs carry it as it lies, and
            // an empty hand takes the bar or offcut it still is.
            if (!tongs && Stocks.isLaid(piece)) piece = Stocks.item(Stocks.pile(piece).get(0));
            if (tongs) TongsItem.setHeld(stack, piece);
            else player.setItemInHand(hand, finished(player, piece));
            level.playSound(null, pos, SoundEvents.LANTERN_PLACE, SoundSource.BLOCKS, 0.5f, 1.3f);
            return InteractionResult.SUCCESS;
        }
        if (holder.hasPiece()) {
            say(player, holder.fullKey());
            return InteractionResult.CONSUME;
        }
        String no = holder.refuses(carried);
        if (no != null) {
            say(player, no);
            return InteractionResult.CONSUME;
        }
        ItemStack down = carried.copyWithCount(1);
        if (level.getBlockState(pos).getBlock() instanceof StoneAnvilBlock) tellMetal(player, down);
        holder.put(down, now);
        if (tongs) TongsItem.setHeld(stack, ItemStack.EMPTY);
        else player.setItemInHand(hand, ItemStack.EMPTY);
        level.playSound(null, pos, SoundEvents.LANTERN_PLACE, SoundSource.BLOCKS, 0.5f, 0.9f);
        return InteractionResult.SUCCESS;
    }

    /** Whether a piece can be set down on this face: the top of a block that is sturdy on top, with air above. */
    public static boolean canRest(Level level, BlockPos pos, Direction face) {
        return face == Direction.UP && level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP) && level.getBlockState(pos.above()).isAir();
    }

    /** Sets the piece down as a resting piece on top of {@code pos}. Returns false, and places nothing, if it cannot lie there. */
    public static boolean rest(Level level, BlockPos pos, Direction face, Player player, ItemStack piece) {
        if (!Pieces.isPiece(piece) || !canRest(level, pos, face)) return false;
        BlockPos at = pos.above();
        BlockState state = SmithContent.RESTING_PIECE.get().defaultBlockState().setValue(PieceHolderBlock.AXIS, Geometry.axisFor(player.getDirection()));
        if (!level.setBlock(at, state, 3)) return false;
        if (!(level.getBlockEntity(at) instanceof PieceBlockEntity be)) {
            level.removeBlock(at, false);
            return false;
        }
        be.put(piece.copyWithCount(1), level.getGameTime());
        level.playSound(null, at, SoundEvents.LANTERN_PLACE, SoundSource.BLOCKS, 0.5f, 0.8f);
        return true;
    }

    /** A water source, a waterlogged block or a filled water cauldron. */
    public static boolean holdsWater(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.is(Blocks.WATER_CAULDRON)) return true;
        var fluid = state.getFluidState();
        return fluid.is(FluidTags.WATER) && fluid.isSource();
    }

    /**
     * Quench: a piece that is too hot to touch drops to {@link #QUENCHED_C}. Red or hotter hisses and throws 12 steam
     * puffs; below Red it gives a short fizz and 3. A cauldron loses a level if the piece was Orange or hotter. Bloomery
     * iron is otherwise unchanged: water does not harden it. The piece stays in the tongs, and becomes a rough head if
     * it meets its pattern.
     */
    public static InteractionResult quench(Level level, BlockPos water, Vec3 at, Player player, ItemStack tongs, ItemStack piece) {
        long now = level.getGameTime();
        double temp = Pieces.temp(piece, now);
        if (temp < Heat.TOO_HOT_C) {
            // Bar stock that has gone cold on the anvil can still be dipped: the water is what arms the break.
            Piece cold = Pieces.isWorkpiece(piece) ? Pieces.view(piece) : null;
            if (cold != null && cold.pattern == Pattern.BARS && !cold.quenched && !Stocks.isLoose(piece)) {
                markQuenched(piece);
                TongsItem.setHeld(tongs, piece);
                sayQuenched(player, piece);
                level.playSound(null, water, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.25f, 2.0f);
                return InteractionResult.SUCCESS;
            }
            say(player, "already_cool");
            return InteractionResult.CONSUME;
        }
        HeatState state = HeatState.of(temp);
        Pieces.setTemp(piece, QUENCHED_C, now);
        markQuenched(piece);
        ItemStack cooled = Pieces.finish(piece);
        TongsItem.setHeld(tongs, cooled);
        // The quench says what the piece now is (spec 18.5). A head's finish stays on its tooltip, and the client's
        // standing hint says how to take it for as long as the tongs hold it.
        if (Pieces.isHead(cooled) && !Pieces.isHead(piece)) {
            Piece head = Pieces.view(cooled);
            // "Rough pick head, Sound." A head graded Rough says the word once.
            say(player, head.grade == wrought.smith.rule.Grade.ROUGH ? "quench.head.rough" : "quench.head", Component.translatable("smith.wrought.head." + head.pattern.name()),
                    Component.translatable("smith.wrought.grade." + head.grade.id()));
        } else sayQuenched(player, cooled);
        boolean loud = state.atLeast(HeatState.RED);
        level.playSound(null, water, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, loud ? 0.8f : 0.25f, loud ? 1.0f : 2.0f);
        if (level instanceof ServerLevel server)
            server.sendParticles(ParticleTypes.CLOUD, at.x, Math.max(at.y, water.getY() + 0.9), at.z, loud ? 12 : 3, 0.12, 0.05, 0.12, 0.02);
        BlockState cauldron = level.getBlockState(water);
        if (state.atLeast(HeatState.ORANGE) && cauldron.is(Blocks.WATER_CAULDRON)) LayeredCauldronBlock.lowerFillLevel(cauldron, level, water);
        return InteractionResult.SUCCESS;
    }

    /**
     * What a quenched workpiece that is not a head now is (spec 18.5): under a tool pattern how far it is from one,
     * "Not a pick head yet: 26 of 32. Rough from 28. Heat it and go on."; under the bar pattern what the break will
     * give. A piece with no pattern, and a loose pile, get no line.
     */
    private static void sayQuenched(Player player, ItemStack piece) {
        if (!Pieces.isWorkpiece(piece) || Stocks.isLoose(piece)) return;
        Piece p = Pieces.view(piece);
        if (p == null || p.pattern == null) return;
        if (p.pattern == Pattern.BARS) {
            int bars = AnvilRule.barLine(p.g)[0];
            say(player, "quench.bars." + (bars == 0 ? "none" : bars == 1 ? "one" : "many"), bars);
        } else say(player, "quench.not_yet", Component.translatable("smith.wrought.head.a." + p.pattern.name()), BlowFeedback.countStanding(p));
    }

    /** Marks a workpiece as quenched ({@link AnvilRule#quench}). A loose pile is only a cold pile again. */
    private static void markQuenched(ItemStack piece) {
        if (!Pieces.isWorkpiece(piece) || Stocks.isLoose(piece)) return;
        Piece p = Pieces.read(piece);
        AnvilRule.quench(p);
        Pieces.write(piece, p);
    }

    /** Sneak-right-click with loaded tongs: a piece that is not too hot moves to the inventory, or drops at the feet if that is full. */
    public static InteractionResult stow(Level level, Player player, ItemStack tongs, ItemStack piece) {
        if (Pieces.tooHot(piece, level.getGameTime())) {
            say(player, "too_hot_to_stow");
            return InteractionResult.CONSUME;
        }
        TongsItem.setHeld(tongs, ItemStack.EMPTY);
        ItemStack out = finished(player, piece);
        // A creative inventory swallows what it has no room for, so a full one is checked first.
        if (player.getInventory().getFreeSlot() < 0 || !player.getInventory().add(out)) player.drop(out, false, net.minecraft.util.Prediction.SERVER_ONLY);
        return InteractionResult.SUCCESS;
    }

    /**
     * Dropped pieces: a player cannot pick up a dropped piece that is too hot; it lies there until it cools. With empty
     * tongs in the main hand, walking over it picks it up into the tongs. (Hoppers and containers are not gated.)
     */
    static void onPickup(ItemEntityPickupEvent.Pre event) {
        Player player = event.getPlayer();
        ItemEntity entity = event.getItemEntity();
        ItemStack stack = entity.getItem();
        Level level = player.level();
        if (level.isClientSide() || !Pieces.tooHot(stack, level.getGameTime())) return;
        event.setCanPickup(TriState.FALSE);
        ItemStack main = player.getMainHandItem();
        if (entity.hasPickUpDelay() || !main.is(SmithContent.TONGS.get()) || !TongsItem.held(main).isEmpty()) return;
        TongsItem.setHeld(main, stack.split(1));
        player.take(entity, 1);
        if (stack.isEmpty()) entity.discard();
        else entity.setItem(stack);
    }

    /** No player can break a resting piece, in any game mode: it is picked up, not mined. */
    static void onBreak(BreakBlockEvent event) {
        if (event.getState().getBlock() instanceof RestingPieceBlock) event.setCanceled(true);
    }
}
