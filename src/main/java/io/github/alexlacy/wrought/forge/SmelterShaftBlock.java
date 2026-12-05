package io.github.alexlacy.wrought.forge;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A quarter of a smelter's shaft: what fire bricks become once the shaft above a smelter's base is complete. Each is
 * one corner of the chimney, with a wall on its two outer sides and nothing inside, so the four of a layer make a
 * hollow stack: what is tossed in at the top falls down the bore to the fire. Its facing is one outer side; the other
 * is clockwise of it. It is fire bricks again the moment the stack around or under it is broken, and drops as them.
 */
public class SmelterShaftBlock extends Block {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    /**
     * What lies in this block, seen down the bore: only the layer holding the top of the smelter's contents shows
     * one, and all four of its corners show the same.
     */
    public static final EnumProperty<Surface> SURFACE = EnumProperty.create("surface", Surface.class);
    /** How high that surface stands in this block, in quarters. A bare fire is always 1. */
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty LEVEL =
            net.minecraft.world.level.block.state.properties.IntegerProperty.create("level", 1, 4);

    /** The heat glowing out of the open top: set on the top layer only (0 to 7, as {@link Heat#level}), and it lights the mouth. */
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty HEAT =
            net.minecraft.world.level.block.state.properties.IntegerProperty.create("heat", 0, 7);

    public enum Surface implements net.minecraft.util.StringRepresentable {
        /** Nothing in this block. */
        NONE,
        /** The burning fuel bed with nothing over it. */
        FIRE,
        /** Unmelted pieces. */
        CHARGE,
        /** The pool's surface. */
        METAL,
        /** Slag floating on the pool. */
        SLAG;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Wall thickness, in sixteenths. */
    public static final int WALL = 4;
    private static final VoxelShape[] SHAPES = new VoxelShape[4];

    static {
        for (Direction f : Direction.Plane.HORIZONTAL) SHAPES[f.get2DDataValue()] = Shapes.or(wall(f), wall(f.getClockWise()));
    }

    private static VoxelShape wall(Direction side) {
        return switch (side) {
            case NORTH -> Block.box(0, 0, 0, 16, 16, WALL);
            case SOUTH -> Block.box(0, 0, 16 - WALL, 16, 16, 16);
            case WEST -> Block.box(0, 0, 0, WALL, 16, 16);
            default -> Block.box(16 - WALL, 0, 0, 16, 16, 16);
        };
    }

    public SmelterShaftBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SURFACE, Surface.NONE).setValue(LEVEL, 1).setValue(HEAT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, SURFACE, LEVEL, HEAT);
    }

    /** The corner whose outer sides are these two (which must be at right angles). */
    public static BlockState corner(Direction a, Direction b) {
        return Forge.SMELTER_SHAFT.get().defaultBlockState().setValue(FACING, a.getClockWise() == b ? a : b);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).get2DDataValue()];
    }

    /** Still part of a stack: something of the smelter under it, and its two neighbours in the layer beside it. */
    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighbourPos,
                                     BlockState neighbour, RandomSource random) {
        Direction f = state.getValue(FACING);
        boolean inner = direction == f.getOpposite() || direction == f.getCounterClockWise();
        if (inner && !neighbour.is(this)) return Forge.FIRE_BRICKS.get().defaultBlockState();
        if (direction == Direction.DOWN && !neighbour.is(this) && !neighbour.is(Forge.FIRE_BRICKS.get()) && !neighbour.is(Forge.SMELTER.get()))
            return Forge.FIRE_BRICKS.get().defaultBlockState();
        return state;
    }

    /**
     * Raking: a shovel used on the top of the shaft rakes out one piece that hasn't melted, given back as it went in.
     */
    @Override
    protected net.minecraft.world.InteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state, net.minecraft.world.level.Level level, BlockPos pos,
                                                               net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand,
                                                               net.minecraft.world.phys.BlockHitResult hit) {
        if (!shovel(stack)) return net.minecraft.world.InteractionResult.TRY_WITH_EMPTY_HAND;
        SmelterBlockEntity be = SmelterBlockEntity.under(level, pos);
        if (be == null) return net.minecraft.world.InteractionResult.TRY_WITH_EMPTY_HAND;
        if (level.isClientSide()) return net.minecraft.world.InteractionResult.SUCCESS;
        var raked = be.rake();
        if (raked.isEmpty()) Forge.say(player, net.minecraft.network.chat.Component.literal("Nothing unmelted to rake out"), true);
        else {
            level.playSound(null, pos, net.minecraft.sounds.SoundEvents.SHOVEL_FLATTEN.value(), net.minecraft.sounds.SoundSource.BLOCKS, 0.8f, 0.9f);
            player.getInventory().placeItemBackInInventory(raked, net.minecraft.util.Prediction.SERVER_ONLY);
        }
        return net.minecraft.world.InteractionResult.SUCCESS;
    }

    /** A shovel: vanilla's, or a forged tool that digs as one. */
    static boolean shovel(net.minecraft.world.item.ItemStack stack) {
        if (stack.is(net.minecraft.tags.ItemTags.SHOVELS)) return true;
        return stack.getItem() instanceof ForgedToolItem t && (t.type().mines == net.minecraft.tags.BlockTags.MINEABLE_WITH_SHOVEL || t.type().alsoMines == net.minecraft.tags.BlockTags.MINEABLE_WITH_SHOVEL);
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state) {
        return true;
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData, net.minecraft.world.entity.player.Player player) {
        return new ItemStack(Forge.FIRE_BRICKS_ITEM.get());
    }
}
