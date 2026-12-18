package io.github.alexlacy.wrought.smith;

import io.github.alexlacy.wrought.Wrought;
import io.github.alexlacy.wrought.smith.rule.BlowEvent;
import io.github.alexlacy.wrought.smith.rule.ForgeRule;
import io.github.alexlacy.wrought.smith.rule.Grade;
import io.github.alexlacy.wrought.smith.rule.HeatState;
import io.github.alexlacy.wrought.smith.rule.Pattern;
import io.github.alexlacy.wrought.smith.rule.Piece;
import io.github.alexlacy.wrought.smith.rule.Worth;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.core.BlockPos;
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
    private static final String LAST_STRIKE = "wrought_last_strike", TOLD_NOTHING_MOVED = "wrought_told_nothing_moved";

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
                .playToClient(StruckPayload.TYPE, StruckPayload.STREAM_CODEC);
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
        Piece p = Pieces.read(stack);
        HeatState heat = Pieces.state(stack, now);
        boolean punchHeld = player.getOffhandItem().is(SmithContent.PUNCH.get());
        ForgeRule.Dir forward = ForgeRule.Dir.byIndex(fwd);
        BlowFeedback.Before before = BlowFeedback.Before.of(p, ForgeRule.aim(p, cx, cy, forward, punchHeld, sneak));
        List<BlowEvent> events = ForgeRule.blow(p, peen ? ForgeRule.Kind.PEEN : ForgeRule.Kind.FACE, cx, cy, forward, heat, punchHeld, sneak,
                Pieces.table(stack));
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
        if (BlowFeedback.movedNothing(events)) {
            CompoundTag data = player.getPersistentData();
            firstDeadBlow = !data.getBooleanOr(TOLD_NOTHING_MOVED, false);
            data.putBoolean(TOLD_NOTHING_MOVED, true);
        }
        BlowFeedback.play(level, pos, axis, player, before, p, cx, cy, heat, events, firstDeadBlow);
        return new Outcome(Result.STRUCK, events);
    }

    /** Whether the piece has a pattern it can no longer meet: too little metal is left. */
    static boolean runningShort(Piece p) {
        return p.pattern != null && p.g.metal() < p.pattern.minMetal();
    }

    /**
     * Right-click with the pattern on a bloom or billet lying on the anvil: the workpiece takes the pattern and keeps
     * it. The pattern item is not used up.
     */
    public static boolean layPattern(Level level, BlockPos pos, PieceBlockEntity be, Player player) {
        ItemStack stack = be.piece();
        if (!Pieces.isWorkpiece(stack)) {
            Handling.say(player, stack.isEmpty() ? "pattern.no_piece" : "pattern.finished");
            return false;
        }
        Piece p = Pieces.read(stack);
        Pattern pattern = Pattern.PICK_HEAD;
        if (p.pattern == pattern) {
            Handling.say(player, "pattern.already");
            return false;
        }
        Grade was = p.grade;
        List<BlowEvent> events = ForgeRule.setPattern(p, pattern);
        ItemStack next = stack.copy();
        Pieces.write(next, p);
        be.update(next);
        level.playSound(null, pos, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.6f, 1.4f);
        if (runningShort(p)) Handling.say(player, "blow.short");
        else if (Worth.lowIron(p)) Handling.say(player, "blow.low_iron");
        else if (level instanceof ServerLevel server) BlowFeedback.grade(server, pos, player, was, events, p, true);
        return true;
    }
}
