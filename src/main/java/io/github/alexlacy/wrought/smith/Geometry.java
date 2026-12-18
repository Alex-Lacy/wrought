package io.github.alexlacy.wrought.smith;

import io.github.alexlacy.wrought.smith.rule.ForgeRule;
import io.github.alexlacy.wrought.smith.rule.Grid;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * Where the grid sits in the world. The grid is 12 by 8 cells of 1 pixel, centred on the block, so a margin of one
 * cell of bare anvil lies all round it on the stone anvil's 14 by 10 top. Grid x runs along the long axis.
 * <ul>
 * <li>axis X: grid +x is world +X and grid +y is world +Z.</li>
 * <li>axis Z: grid +x is world +Z and grid +y is world -X.</li>
 * </ul>
 * One unit of height is half a pixel.
 */
public final class Geometry {
    private Geometry() {}

    public static final int GRID_W = Grid.W, GRID_H = Grid.H;
    public static final double PIXEL = 1 / 16.0;
    /** The stone anvil's top face, above the block's base. */
    public static final double ANVIL_TOP = 10 * PIXEL;
    /** Pixels from the block's edge to the grid's first cell, along and across. */
    public static final int X0 = (16 - Grid.W) / 2, Y0 = (16 - Grid.H) / 2;
    /** Block height of one unit of metal. */
    public static final double UNIT = PIXEL / 2;

    /**
     * How tall a cell is drawn, in units: its metal, and on top of it the slag it still holds. A bloom stands taller
     * than its iron and sinks as the slag is driven out. The rule knows nothing of this: it is the look, and what the
     * aim's ray meets.
     */
    public static int drawnHeight(Grid g, int x, int y) {
        int h = g.h(x, y);
        return h <= 0 ? 0 : h + g.slag(x, y);
    }

    /** The most slag a cell holds, in units. */
    public static final int SLAG_MAX = 3;
    /** The tallest a piece can be drawn, in pixels above the face it lies on: the tallest cell under the most slag. */
    public static final double MAX_DRAWN_PIXELS = (Grid.HMAX + SLAG_MAX) / 2.0;

    /** Block-local x of a grid point (in cells, fractions allowed). */
    public static double localX(Direction.Axis axis, double gx, double gy) {
        return axis == Direction.Axis.X ? (X0 + gx) * PIXEL : 1 - (Y0 + gy) * PIXEL;
    }

    /** Block-local z of a grid point. */
    public static double localZ(Direction.Axis axis, double gx, double gy) {
        return axis == Direction.Axis.X ? (Y0 + gy) * PIXEL : (X0 + gx) * PIXEL;
    }

    /** Grid x (in cells) of a block-local point. */
    public static double gridX(Direction.Axis axis, double x, double z) {
        return (axis == Direction.Axis.X ? x : z) * 16 - X0;
    }

    /** Grid y (in cells) of a block-local point. */
    public static double gridY(Direction.Axis axis, double x, double z) {
        return (axis == Direction.Axis.X ? z : 1 - x) * 16 - Y0;
    }

    /** A world direction's x part along the grid, per block of travel (so 16 cells). */
    public static double gridDx(Direction.Axis axis, double dx, double dz) {
        return (axis == Direction.Axis.X ? dx : dz) * 16;
    }

    public static double gridDy(Direction.Axis axis, double dx, double dz) {
        return (axis == Direction.Axis.X ? dz : -dx) * 16;
    }

    /** A horizontal facing as a grid direction: the player's forward for a blow. */
    public static ForgeRule.Dir forward(Direction.Axis axis, Direction facing) {
        int dx = facing.getStepX(), dz = facing.getStepZ();
        return axis == Direction.Axis.X ? new ForgeRule.Dir(dx, dz) : new ForgeRule.Dir(dz, -dx);
    }

    /** The world point at the middle of a cell, {@code up} blocks above the base the piece lies on. */
    public static Vec3 cell(BlockPos pos, Direction.Axis axis, double base, int cx, int cy, double up) {
        return new Vec3(pos.getX() + localX(axis, cx + 0.5, cy + 0.5), pos.getY() + base + up, pos.getZ() + localZ(axis, cx + 0.5, cy + 0.5));
    }

    /** The axis that puts the long side left to right as someone facing {@code facing} sees it. */
    public static Direction.Axis axisFor(Direction facing) {
        return facing.getAxis() == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
    }
}
