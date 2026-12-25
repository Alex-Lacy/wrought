package wrought.smith;

import wrought.smith.rule.Heat;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The forge: an open brick hearth with a fuel count, a fire and one fire slot (spec section 6).
 * <ul>
 * <li>charcoal adds {@link ForgeBlockEntity#FUEL_PER_CHARCOAL} seconds of gentle burning, up to
 * {@link ForgeBlockEntity#MAX_CHARCOAL} charcoal;</li>
 * <li>a torch, flint and steel or a fire charge lights it, if it has fuel (the torch is used up);</li>
 * <li>tongs or a workpiece put a piece in the fire or take it out ({@link Handling#useHolder});</li>
 * <li>an empty hand with no piece to take reads its status.</li>
 * </ul>
 * The fire is out, gentle (850 °C) or blown (1,500 °C, while a powered bellows faces it, burning fuel 3 times as fast).
 */
public class ForgeBlock extends BaseEntityBlock {
    public enum Fire implements StringRepresentable {
        OUT(0, 0, 0), GENTLE(Heat.FIRE_GENTLE_C, 1, 10), BLOWN(Heat.FIRE_BLOWN_C, 3, 15);

        /** The fire's temperature (°C); 0 when out. */
        public final double tempC;
        /** Fuel burnt each second, in seconds of gentle burning. */
        public final int fuelUse;
        public final int light;

        Fire(double tempC, int fuelUse, int light) {
            this.tempC = tempC;
            this.fuelUse = fuelUse;
            this.light = light;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final EnumProperty<Fire> FIRE = EnumProperty.create("fire", Fire.class);
    /** A lit fire with under a quarter of its charcoal left: the bed dims (spec 18.4). The fire is as hot as before. */
    public static final BooleanProperty LOW = BooleanProperty.create("low");
    /** The light of a low fire. */
    public static final int LOW_LIGHT = 6;

    // A brick basin: a base 10 pixels tall and a rim 2 pixels thick up to 14.
    private static final VoxelShape SHAPE = Shapes.or(Block.box(0, 0, 0, 16, 10, 16), Block.box(0, 10, 0, 16, 14, 2), Block.box(0, 10, 14, 16, 14, 16),
            Block.box(0, 10, 2, 2, 14, 14), Block.box(14, 10, 2, 16, 14, 14));

    public ForgeBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FIRE, Fire.OUT).setValue(LOW, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FIRE, LOW);
    }

    public static int light(BlockState state) {
        return state.getValue(LOW) ? Math.min(LOW_LIGHT, state.getValue(FIRE).light) : state.getValue(FIRE).light;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ForgeBlockEntity(pos, state);
    }

    /** Only a lit forge ticks on the server, once a second for fuel and burning. On the client it ticks for the piece's sparks. */
    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide()) return createTickerHelper(type, SmithContent.FORGE_BE.get(), (l, p, s, be) -> be.clientTick());
        if (state.getValue(FIRE) == Fire.OUT) return null;
        return createTickerHelper(type, SmithContent.FORGE_BE.get(), (l, p, s, be) -> be.serverTick((ServerLevel) l));
    }

    /** A bellows set down, taken away, or switched beside it changes the fire at once. */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation, boolean movedByPiston) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof ForgeBlockEntity be) be.refreshFire();
    }

    /** Pick-block gives a plain forge, never the piece. */
    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData, Player player) {
        return new ItemStack(asItem());
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof ForgeBlockEntity be)) return InteractionResult.PASS;
        // Flint and steel is the forge's own in either hand: left to pass, it would set a real fire beside the forge.
        if (hand != InteractionHand.MAIN_HAND && !stack.is(Items.FLINT_AND_STEEL)) return InteractionResult.PASS;
        if (stack.is(Items.CHARCOAL)) {
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            if (!be.addCharcoal()) {
                Handling.say(player, "forge.full");
                return InteractionResult.CONSUME;
            }
            stack.consume(1, player);
            // Charcoal always answers when it is added (spec 18.4).
            Handling.say(player, "forge.charcoal", be.charcoal(), ForgeBlockEntity.MAX_CHARCOAL);
            level.playSound(null, pos, wrought.bloomery.BloomeryContent.CHARCOAL_ADDED.get(), SoundSource.BLOCKS, 0.8f, 0.9f);
            return InteractionResult.SUCCESS;
        }
        if (stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.TORCH) || stack.is(Items.SOUL_TORCH) || stack.is(Items.FIRE_CHARGE)) {
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            if (be.lit()) {
                Handling.say(player, "forge.already_lit");
                return InteractionResult.CONSUME;
            }
            if (!be.light()) {
                Handling.say(player, "forge.no_fuel");
                return InteractionResult.CONSUME;
            }
            level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1f, 0.9f + level.getRandom().nextFloat() * 0.2f);
            // A torch or a fire charge is used up; flint and steel wears.
            if (stack.is(Items.FLINT_AND_STEEL)) stack.hurtAndBreak(1, player, hand.asEquipmentSlot());
            else stack.consume(1, player);
            return InteractionResult.SUCCESS;
        }
        boolean held = be.hasPiece();
        InteractionResult moved = Handling.useHolder(be, stack, level, pos, player, hand);
        // The fire speaks when a piece is put into it (spec 21.3): out or low, it says so and what to do.
        if (!level.isClientSide() && !held && be.hasPiece()) {
            if (!be.lit()) Handling.say(player, be.charcoal() > 0 ? "forge.put.unlit" : "forge.put.out");
            else if (be.fuel() < ForgeBlockEntity.LOW_FUEL) Handling.say(player, "forge.low");
        }
        if (moved != InteractionResult.PASS) return moved;
        if (!stack.isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide()) player.sendOverlayMessage(be.status());
        return InteractionResult.SUCCESS;
    }

    /** Flames and smoke over a lit fire: a few when gentle, more when blown. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        Fire fire = state.getValue(FIRE);
        if (fire == Fire.OUT) return;
        int n = fire == Fire.BLOWN ? 3 : 1;
        // A low fire throws half the flames.
        if (state.getValue(LOW) && random.nextBoolean()) return;
        for (int i = 0; i < n; i++) {
            double x = pos.getX() + 0.25 + random.nextDouble() * 0.5, z = pos.getZ() + 0.25 + random.nextDouble() * 0.5;
            if (random.nextInt(3) == 0) level.addParticle(ParticleTypes.FLAME, x, pos.getY() + 0.72, z, 0, 0.01 * n, 0);
            if (random.nextInt(4) == 0) level.addParticle(ParticleTypes.SMOKE, x, pos.getY() + 0.9, z, 0, 0.03, 0);
        }
        if (random.nextInt(fire == Fire.BLOWN ? 12 : 30) == 0)
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.7, pos.getZ() + 0.5, SoundEvents.FIRE_AMBIENT, SoundSource.BLOCKS, 0.5f + 0.3f * n, 1f, false);
    }
}
