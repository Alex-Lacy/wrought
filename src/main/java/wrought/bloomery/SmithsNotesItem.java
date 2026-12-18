package wrought.bloomery;

import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import wrought.Wrought;

/**
 * The Smith's Notes (spec section 12): one book, the 15 fixed pages and then the reader's own smelts. Using it sends
 * the reader their smelt list, and the client builds the book from it and opens the vanilla book screen.
 */
public class SmithsNotesItem extends Item {
    /** The fixed pages: six on the smelt, then the nine on the anvil. */
    public static final int FIXED_PAGES = 15;

    public SmithsNotesItem(Properties properties) {
        super(properties);
    }

    /**
     * The reader's smelts as JSON texts, newest first.
     *
     * @param atNewest a smelt was written since the reader last opened the book: it opens at that smelt, not at page 1
     */
    public record OpenPayload(List<String> smelts, boolean atNewest) implements CustomPacketPayload {
        public static final Type<OpenPayload> TYPE = new Type<>(Wrought.id("smiths_notes"));
        public static final StreamCodec<ByteBuf, OpenPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(1 << 16).apply(ByteBufCodecs.list(SmeltLog.MOST_KEPT)), OpenPayload::smelts,
                ByteBufCodecs.BOOL, OpenPayload::atNewest, OpenPayload::new);

        @Override
        public Type<OpenPayload> type() {
            return TYPE;
        }
    }

    static void registerPayloads(RegisterPayloadHandlersEvent event) {
        // The client's handler is registered by the client.
        event.registrar("2").playToClient(OpenPayload.TYPE, OpenPayload.STREAM_CODEC);
    }

    /** The payload that opens this player's book. Making it counts as opening the book. */
    public static OpenPayload payload(ServerPlayer player) {
        SmeltLog log = SmeltLog.get(player.level().getServer());
        return new OpenPayload(log.entries(player.getUUID()).stream().map(LogEntry::toJson).toList(), log.takeUnread(player.getUUID()));
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer reader) PacketDistributor.sendToPlayer(reader, payload(reader));
        return InteractionResult.SUCCESS;
    }
}
