package wrought.smith;

import wrought.Wrought;
import wrought.smith.rule.AnvilRule;
import wrought.smith.rule.BlowEvent;
import wrought.smith.rule.Makeup;
import wrought.smith.rule.WorkingTable;
import net.minecraft.world.entity.item.ItemEntity;
import wrought.smith.rule.ForgeRule;
import wrought.smith.rule.HeatState;
import wrought.smith.rule.Pattern;
import wrought.smith.rule.Piece;
import wrought.smith.rule.Worth;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * Hammer blows on the stone anvil. The server owns the piece: a click is one small message from the client (the anvil,
 * the aimed cell, face or peen, forward, and whether the smith is sneaking) and the server decides the rest, applies
 * {@link ForgeRule#blow} and plays the blow's sounds and sparks from its events ({@link BlowFeedback}). The server
 * never casts its own ray: it strikes the cell the client aimed at, so the landing marks the smith saw are what happens.
 * {@link #strike} is the whole handler and can be called directly, without a connection.
 * <p>
 * Every strike message is answered with a {@link StruckPayload}, sent after the piece's new state, so the client knows
 * when the piece it holds is the one the server holds and can show the landing marks again.
 */
public final class Striking {
    private Striking() {}

    /** Ticks after any click on the anvil, a miss included, before the hammer strikes again. The client shows it as the cooldown sweep. */
    public static final int COOLDOWN_TICKS = 6;
    /** The server lets a blow through this many ticks after the last, so that two clicks a full cooldown apart are never lost to a late or early packet. */
    public static final int SERVER_GAP_TICKS = 4;
    /** A cell that is neither on the grid nor on the margin round it: the click was on the anvil but not on its top. */
    public static final int OFF = -100;
    /** Where a player's last strike is kept. The game tests clear it to strike again in the same tick. */
    static final String LAST_STRIKE = "wrought_last_strike";

    /** What a strike message came to. */
    public enum Result {
        /** Not a blow at all: out of reach, no hammer, not an anvil, or the hammer is still on cooldown. */
        IGNORED,
        /** A click on an anvil with no workpiece on it. */
        NO_WORKPIECE,
        /** The rule ran; see the events. */
        STRUCK
    }

    public record Outcome(Result result, List<BlowEvent> events) {
        static final Outcome IGNORED = new Outcome(Result.IGNORED, List.of());
        static final Outcome NO_WORKPIECE = new Outcome(Result.NO_WORKPIECE, List.of());
    }

    /**
     * One click on an anvil. {@code cx, cy} is the aimed cell (it may be on the margin, or {@link #OFF}); {@code fwd} is
     * a {@link ForgeRule.Dir} index; {@code sneak} is whether the smith was sneaking, which with the punch in the other
     * hand punches a hole anywhere.
     */
    public record StrikePayload(BlockPos pos, int cx, int cy, boolean peen, int fwd, boolean sneak) implements CustomPacketPayload {
        public static final Type<StrikePayload> TYPE = new Type<>(Wrought.id("strike"));
        public static final StreamCodec<ByteBuf, StrikePayload> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, StrikePayload::pos,
                ByteBufCodecs.VAR_INT, StrikePayload::cx,
                ByteBufCodecs.VAR_INT, StrikePayload::cy,
                ByteBufCodecs.BOOL, StrikePayload::peen,
                ByteBufCodecs.VAR_INT, StrikePayload::fwd,
                ByteBufCodecs.BOOL, StrikePayload::sneak,
                StrikePayload::new);

        @Override
        public Type<StrikePayload> type() {
            return TYPE;
        }
    }

    /** The server's answer to a strike message, whatever came of it: the client's copy of the piece at {@code pos} is now current. */
    public record StruckPayload(BlockPos pos) implements CustomPacketPayload {
        public static final Type<StruckPayload> TYPE = new Type<>(Wrought.id("struck"));
        public static final StreamCodec<ByteBuf, StruckPayload> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, StruckPayload::pos, StruckPayload::new);

        @Override
        public Type<StruckPayload> type() {
            return TYPE;
        }
    }

    static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("2")
                .playToServer(StrikePayload.TYPE, StrikePayload.STREAM_CODEC, (payload, ctx) -> {
                    Outcome out = strike(ctx.player(), payload.pos(), payload.cx(), payload.cy(), payload.peen(), payload.fwd(), payload.sneak());
                    if (ctx.player() instanceof ServerPlayer striker) answer(striker, payload.pos(), out);
                })
                // The client's handler is registered by the client.
                .playToClient(StruckPayload.TYPE, StruckPayload.STREAM_CODEC)
                .playToClient(Handling.MetalLinesPayload.TYPE, Handling.MetalLinesPayload.STREAM_CODEC);
    }

    /**
     * Tells the striker the blow is settled. A block entity's change normally goes out at the end of the tick; the
     * striker gets it here first, so the answer always arrives after the piece it speaks of.
     */
    private static void answer(ServerPlayer striker, BlockPos pos, Outcome out) {
        if (out.result() == Result.STRUCK && striker.level().isLoaded(pos) && striker.level().getBlockEntity(pos) instanceof PieceBlockEntity be) {
            var update = be.getUpdatePacket();
            if (update != null) striker.connection.send(update);
        }
        PacketDistributor.sendToPlayer(striker, new StruckPayload(pos));
    }

    /** Whether this player's hammer may strike at game time {@code now}. */
    public static boolean ready(Player player, long now) {
        long last = player.getPersistentData().getLongOr(LAST_STRIKE, Long.MIN_VALUE / 2);
        return now - last >= SERVER_GAP_TICKS || now < last;
    }

    /**
     * A player's click on the anvil at {@code pos} with the hammer. Checks reach, the held items, the hammer's cooldown
     * and that the anvil holds a workpiece, then applies the blow. Blows from two smiths are applied in the order they
     * arrive.
     */
    public static Outcome strike(Player player, BlockPos pos, int cx, int cy, boolean peen, int fwd, boolean sneak) {
        if (!(player.level() instanceof ServerLevel level) || !level.isLoaded(pos)) return Outcome.IGNORED;
        ItemStack hammer = player.getMainHandItem();
        if (!(hammer.getItem() instanceof HammerItem) || fwd < 0 || fwd > 3) return Outcome.IGNORED;
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof StoneAnvilBlock) || !(level.getBlockEntity(pos) instanceof PieceBlockEntity be)) return Outcome.IGNORED;
        if (!player.isWithinBlockInteractionRange(pos, 1.0)) return Outcome.IGNORED;
        long now = level.getGameTime();
        if (!ready(player, now)) return Outcome.IGNORED;
        player.getPersistentData().putLong(LAST_STRIKE, now);
        // Others see the arm swing; the striker's own client swung at the click.
        player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);

        Direction.Axis axis = state.getValue(PieceHolderBlock.AXIS);
        ItemStack stack = be.piece();
        if (!Pieces.isWorkpiece(stack)) {
            BlowFeedback.tap(level, pos);
            return Outcome.NO_WORKPIECE;
        }
        // The margin is one cell round the grid; anything further is a miss wherever it was.
        if (cx < -1 || cx > Geometry.GRID_W || cy < -1 || cy > Geometry.GRID_H) cx = cy = OFF;
        // A loose pile takes no blow but the weld.
        if (Stocks.isLoose(stack)) return weld(level, pos, axis, be, player, stack, cx, now);
        // One piece laid alone is a billet: the first blow that counts makes it one.
        stack = Stocks.billet(stack);
        Piece p = Pieces.read(stack);
        HeatState heat = Pieces.state(stack, now);
        boolean punchHeld = player.getOffhandItem().is(SmithContent.PUNCH.get());
        ForgeRule.Dir forward = ForgeRule.Dir.byIndex(fwd);
        WorkingTable table = Pieces.table(stack);
        BlowFeedback.Before before = BlowFeedback.Before.of(p, ForgeRule.aim(p, cx, cy, forward, punchHeld, sneak));
        String[] slagWas = p.g.slagRows();
        int[] tallyBefore = BlowFeedback.tally(p);
        List<BlowEvent> events = AnvilRule.blow(p, peen ? ForgeRule.Kind.PEEN : ForgeRule.Kind.FACE, cx, cy, forward, heat, punchHeld, sneak, table, null);
        for (BlowEvent e : events) if (e.kind() == BlowEvent.Kind.BREAK) return breakStock(level, pos, be, player, stack, e, now);
        boolean slagSlid = !java.util.Arrays.equals(slagWas, p.g.slagRows());
        if (!ForgeRule.uncounted(events)) {
            if (p.g.metal() <= 0) {
                be.take(now);
            } else {
                ItemStack next = stack.copy();
                Pieces.write(next, p);
                be.update(next);
            }
        }
        boolean firstDeadBlow = false;
        boolean stiff = table.stiff(heat) && !before.bloom();
        // A blow that moves nothing says so every time (spec 19.2).
        // A bloom's line is about slag while slag is left (spec 22.1): with no pattern, at a slag heat, a blow that moved
        // nothing leaves the word to the slag line, which says no slag lay under it.
        boolean slagTalk = before.bloom() && p.pattern == null && table.slagRuns(heat) && p.g.slagTotal() > 0;
        if (BlowFeedback.movedNothing(events) && !slagSlid && !stiff && !slagTalk) firstDeadBlow = true;
        Component saidBefore = Handling.said(player);
        boolean coldSlag = !table.slagRuns(heat) && cx >= 0 && cx < Geometry.GRID_W && cy >= 0 && cy < Geometry.GRID_H && p.g.slag(cx, cy) > 0;
        BlowFeedback.play(level, pos, axis, player, before, p, cx, cy, heat, events, firstDeadBlow, peen, slagSlid, stiff, coldSlag);
        // Under a pattern every blow that counts ends with its line (the bar line, or a tool pattern's count line),
        // unless the blow had words of its own: the two together run off the screen and the warning is the part that
        // is lost (spec 18.2). The line shows on the next blow that has none.
        // The line carries what the blow changed (spec 19.2), and on a bloom the slag left (spec 19.3).
        Component after = !ForgeRule.uncounted(events) && p.g.metal() > 0 && Handling.said(player) == saidBefore ? BlowFeedback.afterLine(p, tallyBefore,
                new BlowFeedback.SlagBlow(BlowFeedback.amount(events, BlowEvent.Kind.SLAG), slagSlid, table.slagRuns(heat))) : null;
        if (after != null) Handling.sayLine(player, after);
        // The first blow on a bloom brings the one hint about slag.
        if (before.bloom() && !ForgeRule.uncounted(events)) SmithHint.SLAG.show(player);
        return new Outcome(Result.STRUCK, events);
    }

    /**
     * The first blow on a loose pile. At or above the weld heat of the piece that welds hottest, which is when every
     * piece glistens, it is one billet of the averaged makeup with its heats at 1. It is never too hot to weld: past
     * a piece's burn heat the fire has already taken its toll. Any cooler blow does nothing but say so: nothing is
     * lost, it is not a cold blow, and the pile stays loose.
     */
    private static Outcome weld(ServerLevel level, BlockPos pos, Direction.Axis axis, PieceBlockEntity be, Player player, ItemStack stack, int cx, long now) {
        if (cx == OFF) {
            BlowFeedback.tap(level, pos);
            return new Outcome(Result.STRUCK, List.of(BlowEvent.of(BlowEvent.Kind.MISS)));
        }
        List<AnvilRule.Stock> pile = Stocks.pile(stack);
        if (!AnvilRule.welds(pile, Pieces.temp(stack, now))) {
            level.playSound(null, pos, SoundEvents.NETHERITE_BLOCK_HIT, SoundSource.BLOCKS, 0.6f, 0.6f);
            Handling.say(player, "weld.too_cold");
            return new Outcome(Result.STRUCK, List.of());
        }
        be.update(Stocks.welded(stack));
        BlowFeedback.welded(level, pos, axis);
        Handling.say(player, "weld.done");
        return new Outcome(Result.STRUCK, List.of());
    }

    /**
     * The blow that breaks quenched bar stock: one bar for each full square, lying on the anvil to be picked up, and
     * one offcut holding all the rest, which lies on the anvil as a piece laid alone. No metal is lost and no crack is
     * carried over.
     */
    private static Outcome breakStock(ServerLevel level, BlockPos pos, PieceBlockEntity be, Player player, ItemStack stack, BlowEvent broke, long now) {
        Makeup makeup = Pieces.metal(stack).makeup();
        int bars = broke.amount(), offcut = broke.offcut();
        if (offcut > 0) be.update(Stocks.pileStack(List.of(new AnvilRule.Stock(offcut, makeup))));
        else be.take(now);
        ItemEntity lying = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, Stocks.bar(makeup, bars), 0, 0.12, 0);
        lying.setDefaultPickUpDelay();
        level.addFreshEntity(lying);
        BlowFeedback.broke(level, pos, makeup);
        String key = "bars.broke." + (bars == 1 ? "one" : "many") + (offcut > 0 ? "" : ".clean");
        Handling.say(player, key, bars, offcut, AnvilRule.BAR_UNITS);
        return new Outcome(Result.STRUCK, List.of(broke));
    }

    /**
     * Too little metal for the tool pattern, with how much and what to do (spec 18.3): "Not enough metal for this
     * shape: 32 of 66." The need is the shape's Fine need. A bar or offcut is told to pile more on.
     */
    static void sayShort(Player player, Piece p, boolean stock) {
        Handling.say(player, stock ? "blow.short.stock" : "blow.short", p.g.metal(), p.pattern.fineMetal(p.g));
    }

    /** Whether the piece has a pattern it can no longer meet: too little metal is left. */
    static boolean runningShort(Piece p) {
        return p.pattern != null && p.g.metal() < p.pattern.minMetal();
    }

    /**
     * Right-click with a pattern on a bloom or billet lying on the anvil: the workpiece takes the pattern and keeps
     * it. The pattern item is not used up. A loose pile takes none until it is welded, and one piece laid alone becomes
     * the billet it is.
     */
    public static boolean layPattern(Level level, BlockPos pos, PieceBlockEntity be, Player player, Pattern pattern) {
        ItemStack stack = be.piece();
        if (!Pieces.isWorkpiece(stack)) {
            Handling.say(player, stack.isEmpty() ? "pattern.no_piece" : "pattern.finished");
            return false;
        }
        if (Stocks.isLoose(stack)) {
            Handling.say(player, "pattern.loose_pile");
            return false;
        }
        // A piece laid alone keeps being the bar or offcut it was under a pattern: only a heat or a blow makes it a billet.
        Piece p = Pieces.read(stack);
        if (p.pattern == pattern) {
            Handling.say(player, "pattern.already");
            return false;
        }
        BlowFeedback.Before was = BlowFeedback.Before.of(p, null);
        List<BlowEvent> events = ForgeRule.setPattern(p, pattern);
        ItemStack next = stack.copy();
        Pieces.write(next, p);
        be.update(next);
        level.playSound(null, pos, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.6f, 1.4f);
        if (pattern == Pattern.BARS) {
            // The hint the first time; after that the line the smith will read after every blow.
            if (!SmithHint.BARS.show(player)) Handling.sayLine(player, BlowFeedback.barLine(p));
            return true;
        }
        Component saidBefore = Handling.said(player);
        if (runningShort(p)) sayShort(player, p, Stocks.isLaid(stack));
        else if (p.g.metal() >= pattern.fineMetal(p.g) + TOO_MUCH_IRON) {
            // The line names the loss (spec 20.2): what the bar road would leave over, the bars the piece promises less
            // the bars the shape takes. With none over it claims no bar.
            int bars = AnvilRule.barsPromised(p.g.metal()) - barsTaken(pattern);
            Handling.say(player, bars <= 0 ? "pattern.too_much_iron.none" : bars == 1 ? "pattern.too_much_iron.one" : "pattern.too_much_iron.many", bars);
        }
        else if (Worth.lowIron(p)) Handling.say(player, "blow.low_iron");
        else if (level instanceof ServerLevel server) BlowFeedback.grade(server, pos, player, was, events, p, true);
        // With nothing else to say, the pattern's count line, as after a blow.
        if (Handling.said(player) == saidBefore) Handling.sayLine(player, BlowFeedback.afterLine(p, null));
        return true;
    }

    /** The bars a shape takes by the bar road: 3 for the pick and the axe, 2 for the blade. */
    static int barsTaken(Pattern pattern) {
        return pattern == Pattern.BLADE ? 2 : 3;
    }

    /** A tool pattern laid on a piece that holds this much more than its Fine head needs brings the warning, each time (spec 4.7). */
    public static final int TOO_MUCH_IRON = 70;
}
