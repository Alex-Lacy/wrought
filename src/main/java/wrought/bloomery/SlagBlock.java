package wrought.bloomery;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.PushReaction;
import wrought.bloomery.rule.Outcome;
import wrought.ore.OrePieces;

/**
 * The slag of a smelt, frozen in the pit (spec section 8). Its kind says what the slag was like and its two marks say
 * where iron was lost: beads where iron melted and ran, lumps where ore came through unreduced. It glows for a minute
 * after the smelt and then goes dark. Mined with any pickaxe it drops itself with its kind and marks, and placed again
 * it is dark.
 */
public class SlagBlock extends Block {
    public enum Kind implements StringRepresentable {
        SULFIDE, PALE, BLACK, STONY, BLISTERED, SINTER;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Kind of(Outcome.SlagKind k) {
            return values()[k.ordinal()];
        }
    }

    public static final EnumProperty<Kind> KIND = EnumProperty.create("kind", Kind.class);
    public static final BooleanProperty BEADS = BooleanProperty.create("beads"), LUMPS = BooleanProperty.create("lumps"), GLOW = BooleanProperty.create("glow");

    public SlagBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(KIND, Kind.STONY).setValue(BEADS, false).setValue(LUMPS, false).setValue(GLOW, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(KIND, BEADS, LUMPS, GLOW);
    }

    public static BlockState state(Outcome.SlagKind kind, boolean beads, boolean lumps, boolean glow) {
        return BloomeryContent.SLAG.get().defaultBlockState().setValue(KIND, Kind.of(kind)).setValue(BEADS, beads).setValue(LUMPS, lumps).setValue(GLOW, glow);
    }

    public static int light(BlockState state) {
        return state.getValue(GLOW) ? 7 : 0;
    }

    /** A glowing block goes dark when its glow has run out. */
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!level.isClientSide() && state.getValue(GLOW)) level.scheduleTick(pos, this, Math.max(1, OrePieces.numbers().slagGlowSeconds * 20));
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(GLOW)) level.setBlock(pos, state.setValue(GLOW, false), Block.UPDATE_ALL);
    }

    /** Black and pale slag are glass; the rest is stone. */
    @Override
    protected SoundType getSoundType(BlockState state) {
        Kind k = state.getValue(KIND);
        return k == Kind.BLACK || k == Kind.PALE ? SoundType.GLASS : SoundType.STONE;
    }

    /** Pistons cannot move a glowing slag block. */
    @Override
    public PushReaction getPistonPushReaction(BlockState state) {
        return state.getValue(GLOW) ? PushReaction.IMMOVEABLE : PushReaction.PUSH_PULL;
    }
}
