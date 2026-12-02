package io.github.alexlacy.wrought.forge;

import com.mojang.serialization.MapCodec;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The block crucible (see {@link CrucibleBlockEntity}). Set it on a heat source (fire, a lit campfire, lava), toss
 * metal in or use it on the pot (main hand only), read it with an empty hand or by sneaking with anything but a shovel,
 * skim the dross with a shovel, and sneak-use with an empty hand to tip it towards its spout into the mould in front.
 */
public class CrucibleBlock extends BaseEntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty FILL = IntegerProperty.create("fill", 0, 9);
    public static final EnumProperty<Content> CONTENT = EnumProperty.create("content", Content.class);
    public static final IntegerProperty HEAT = IntegerProperty.create("heat", 0, 7);

    private static final VoxelShape SHAPE = Shapes.join(Block.column(12, 0, 12), Block.column(8, 2, 12), net.minecraft.world.phys.shapes.BooleanOp.ONLY_FIRST);

    public enum Content implements StringRepresentable {
        EMPTY, SOLID, MOLTEN;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public CrucibleBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(FILL, 0).setValue(CONTENT, Content.EMPTY).setValue(HEAT, 0));
    }


    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, FILL, CONTENT, HEAT);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CrucibleBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, Forge.CRUCIBLE_BE.get(), CrucibleBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof CrucibleBlockEntity be)) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS; // only what is in the main hand goes in
        if (stack.is(ItemTags.SHOVELS)) {
            if (level instanceof ServerLevel sl) skim(sl, pos, be, player, stack, hand);
            return InteractionResult.SUCCESS;
        }
        var charge = be.chargeOf(stack);
        if (charge.isPresent()) {
            if (!level.isClientSide()) {
                if (be.accept(charge.get())) {
                    if (!player.getAbilities().instabuild) stack.shrink(1);
                    level.playSound(null, pos, SoundEvents.STONE_HIT, SoundSource.BLOCKS, 0.5f, 1.4f);
                } else Forge.say(player, Component.literal(be.dross > 0 ? "That won't fit: metal and dross share the pot. Skim it with a shovel"
                        : "That won't fit: it holds " + be.capacity() / 9 + " ingots"), true);
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof CrucibleBlockEntity be)) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (player.isShiftKeyDown()) pour((ServerLevel) level, pos, state, be, player);
        else Forge.say(player, be.status(), false);
        return InteractionResult.SUCCESS;
    }

    /**
     * Sneaking at a crucible never adds to it: with an empty main hand it pours (whatever the off hand holds), with a
     * shovel it skims, and with anything else it reads.
     */
    public static void onRightClickBlock(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (!player.isShiftKeyDown()) return;
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof CrucibleBlock) || !(level.getBlockEntity(pos) instanceof CrucibleBlockEntity be)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (event.getHand() != InteractionHand.MAIN_HAND || !(level instanceof ServerLevel sl)) return;
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) pour(sl, pos, state, be, player);
        else if (held.is(ItemTags.SHOVELS)) skim(sl, pos, be, player, held, InteractionHand.MAIN_HAND);
        else Forge.say(player, be.status(), false);
    }

    /** Skims the dross crust into slag, which takes a little metal with it (a nugget per 9 dross). */
    static void skim(ServerLevel level, BlockPos pos, CrucibleBlockEntity be, Player player, ItemStack shovel, InteractionHand hand) {
        if (be.dross <= 0) {
            Forge.say(player, Component.literal("Nothing to skim"), true);
            return;
        }
        for (ItemStack slag : be.skim()) Forge.give(player, slag);
        shovel.hurtAndBreak(1, player, hand.asEquipmentSlot());
        level.playSound(null, pos, SoundEvents.SHOVEL_FLATTEN.value(), SoundSource.BLOCKS, 0.8f, 0.8f);
    }

    /** Tips the crucible: fills the mould in front as far as the pool and the mould allow. */
    static void pour(ServerLevel level, BlockPos pos, BlockState state, CrucibleBlockEntity be, Player player) {
        switch (be.poolState()) {
            case EMPTY -> {
                String why = be.stalled("crucible", be.temperature);
                Forge.say(player, Component.literal(be.pieces.isEmpty() ? "The crucible is empty" : why != null ? why : "Nothing has melted yet"), true);
                return;
            }
            case FROZEN -> {
                Forge.say(player, Component.literal(String.format(Locale.ROOT, "Too cool to pour: it melts from %,.0f C, the crucible is at %,.0f C", be.poolRange()[0], be.temperature)), true);
                return;
            }
            case MUSHY, MOLTEN -> {
            }
        }
        MouldBlockEntity mould = be.mouldInFront(state.getValue(FACING));
        if (mould == null) {
            Forge.say(player, Component.literal("Nothing to pour into: set a mould in front of the spout"), true);
            return;
        }
        if (mould.space() <= 0) {
            Forge.say(player, Component.literal("The mould is full"), true);
            return;
        }
        int n = Math.min(be.poolNuggets(), mould.space());
        // a mushy pour is sluggish: it laps and traps gas, so the casting comes out porous
        double[] r = be.poolRange();
        double mush = be.poolState() == CrucibleBlockEntity.PoolState.MUSHY ? Math.max(0, Math.min(1, (r[1] - be.temperature) / Math.max(1, r[1] - r[0]))) : 0;
        float inclusions = (float) (be.pourInclusions() + 0.12 * mush);
        if (mush > 0) Forge.say(player, Component.literal(String.format(Locale.ROOT, "Partly solid (%.0f%%): the casting is porous", mush * 100)), true);
        Metal poured = be.takePool(n);
        mould.receive(poured.composition(), n, be.temperature, inclusions);
        level.playSound(null, mould.getBlockPos(), SoundEvents.BUCKET_EMPTY_LAVA, SoundSource.BLOCKS, 0.8f, 1.2f);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.LAVA, mould.getBlockPos().getX() + 0.5, mould.getBlockPos().getY() + 0.3,
                mould.getBlockPos().getZ() + 0.5, 6, 0.2, 0.05, 0.2, 0);
    }
}
