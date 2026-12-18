package io.github.alexlacy.wrought.smith;

import io.github.alexlacy.wrought.smith.rule.Grade;
import io.github.alexlacy.wrought.smith.rule.Grid;
import io.github.alexlacy.wrought.smith.rule.Piece;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * The block entity of a stone anvil and of a resting piece: one slot holding one piece, which it draws. Hoppers and
 * other item transport cannot see into it. If the block goes, by any cause, the piece drops as an item.
 */
public class PieceBlockEntity extends BlockEntity implements PieceHolder {
    private ItemStack piece = ItemStack.EMPTY;
    /** Client only: counts up each time the piece changes, so the renderer rebuilds its boxes only then. */
    public int revision;
    /** Client only: the game time at which the piece here last became Fine, for the outline's one flash. */
    public long fineAt = Long.MIN_VALUE / 2;
    /** Client only: the cells whose last slag left at game time {@link #cleanedAt}, for their flash. */
    public boolean[] cleaned = new boolean[Grid.CELLS];
    public long cleanedAt = Long.MIN_VALUE / 2;

    public PieceBlockEntity(BlockPos pos, BlockState state) {
        super(SmithContent.PIECE_BE.get(), pos, state);
    }

    /** The piece lying here, for reading; empty if none. */
    public ItemStack piece() {
        return piece;
    }

    @Override
    public boolean hasPiece() {
        return !piece.isEmpty();
    }

    @Override
    public double pieceTemp(long now) {
        return Pieces.temp(piece, now);
    }

    @Override
    public String refuses(ItemStack stack) {
        return Pieces.isPiece(stack) ? null : "not_a_piece";
    }

    @Override
    public String fullKey() {
        return getBlockState().getBlock() instanceof StoneAnvilBlock ? "anvil_full" : "resting_full";
    }

    @Override
    public void put(ItemStack stack, long now) {
        piece = stack;
        changed();
    }

    @Override
    public ItemStack take(long now) {
        ItemStack out = piece;
        piece = ItemStack.EMPTY;
        if (level != null && getBlockState().getBlock() instanceof RestingPieceBlock) level.removeBlock(worldPosition, false);
        else changed();
        return out;
    }

    /** Replaces the piece in place after a blow or a pattern changed it. */
    public void update(ItemStack stack) {
        piece = stack;
        changed();
    }

    /** Saves, works the glow out again and tells the clients. */
    private void changed() {
        setChanged();
        if (level instanceof ServerLevel server) {
            PieceHolderBlock.refresh(server, worldPosition, false);
            BlockState state = getBlockState();
            server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level != null && !piece.isEmpty()) {
            ItemStack out = piece;
            piece = ItemStack.EMPTY;
            Block.popResource(level, pos, out);
        }
    }

    /** On load the glow tick is scheduled only if none is waiting. */
    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server && !piece.isEmpty()) PieceHolderBlock.scheduleIfNone(server, worldPosition, this);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        ItemStack was = piece;
        piece = in.read("piece", ItemStack.CODEC).orElse(ItemStack.EMPTY);
        revision++;
        if (level != null && level.isClientSide() && Pieces.isWorkpiece(was) && Pieces.isWorkpiece(piece)) {
            Piece before = Pieces.view(was), after = Pieces.view(piece);
            if (after.grade == Grade.FINE && before.grade != Grade.FINE) fineAt = level.getGameTime();
            boolean[] clean = new boolean[Grid.CELLS];
            boolean any = false;
            for (int y = 0; y < Grid.H; y++)
                for (int x = 0; x < Grid.W; x++)
                    if (before.g.slag(x, y) > 0 && after.g.slag(x, y) == 0 && after.g.h(x, y) > 0) any = clean[y * Grid.W + x] = true;
            if (any) {
                cleaned = clean;
                cleanedAt = level.getGameTime();
            }
        }
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        if (!piece.isEmpty()) out.store("piece", ItemStack.CODEC, piece);
    }

    /** Pick-block never copies the piece. */
    @Override
    public void removeComponentsFromTag(ValueOutput out) {
        out.discard("piece");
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
