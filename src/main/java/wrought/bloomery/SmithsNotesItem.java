package wrought.bloomery;

import io.netty.buffer.ByteBuf;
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
 * The Smith's Notes: one book of fixed pages, three on the furnace and then the nine on the anvil. Using it tells the
 * reader's client to build the book and open the vanilla book screen.
 */
public class SmithsNotesItem extends Item {
    /** The pages: three on the furnace, then the nine on the anvil. */
    public static final int FURNACE_PAGES = 3, FIXED_PAGES = 12;

    public SmithsNotesItem(Properties properties) {
        super(properties);
    }

    /** Opens the book on the reader's client. */
    public record OpenPayload() implements CustomPacketPayload {
        public static final Type<OpenPayload> TYPE = new Type<>(Wrought.id("smiths_notes"));
        public static final StreamCodec<ByteBuf, OpenPayload> STREAM_CODEC = StreamCodec.unit(new OpenPayload());

        @Override
        public Type<OpenPayload> type() {
            return TYPE;
        }
    }

    static void registerPayloads(RegisterPayloadHandlersEvent event) {
        // The client's handler is registered by the client.
        event.registrar("3").playToClient(OpenPayload.TYPE, OpenPayload.STREAM_CODEC);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer reader) PacketDistributor.sendToPlayer(reader, new OpenPayload());
        return InteractionResult.SUCCESS;
    }
}
