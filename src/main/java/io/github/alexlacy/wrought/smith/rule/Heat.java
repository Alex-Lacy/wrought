package io.github.alexlacy.wrought.smith.rule;

/**
 * How a piece heats and cools (spec section 4). A piece's heat is "a temperature at a game time", worked out on read,
 * so nothing ticks. Times are in game ticks.
 * <ul>
 * <li>Out of the fire it cools toward {@link #AIR_C}: a time constant of {@link #COOL_GLOWING_TICKS} while it is at
 * {@link #GLOW_C} or hotter, {@link #COOL_DARK_TICKS} below that. The two stages join exactly at {@link #GLOW_C}.</li>
 * <li>In a lit fire it heats toward the fire's temperature with a time constant of {@link #FIRE_TICKS}. A piece hotter
 * than the fire cools toward the fire's temperature with its own time constant, {@link #COOL_IN_FIRE_TICKS}: a fire
 * does not chill iron, and a burning piece does not linger once the bellows stop.</li>
 * </ul>
 */
public final class Heat {
    private Heat() {}

    public static final double AIR_C = 20;
    /** The cooling law changes pace here: the bottom of Red. */
    public static final double GLOW_C = 550;
    /** The two cooling paces are the same for now. They stay two numbers so that they can be told apart again. */
    public static final double COOL_GLOWING_TICKS = 120 * 20;
    public static final double COOL_DARK_TICKS = 120 * 20;
    /** A piece hotter than the fire it lies in cools toward the fire at this pace. */
    public static final double COOL_IN_FIRE_TICKS = 60 * 20;
    public static final double FIRE_TICKS = 8 * 20;
    /** Too hot to touch at this temperature or hotter (°C). */
    public static final double TOO_HOT_C = 150;
    public static final double FIRE_GENTLE_C = 850;
    public static final double FIRE_BLOWN_C = 1500;
    /** The fading cue starts this long before a cooling piece drops a state. */
    public static final int FADE_TICKS = 3 * 20;

    /** A piece at {@code t0} °C, {@code dt} ticks later, in open air. */
    public static double cool(double t0, double dt) {
        if (dt <= 0 || t0 <= AIR_C) return t0;
        if (t0 >= GLOW_C) {
            double toGlow = COOL_GLOWING_TICKS * Math.log((t0 - AIR_C) / (GLOW_C - AIR_C));
            if (dt <= toGlow) return AIR_C + (t0 - AIR_C) * Math.exp(-dt / COOL_GLOWING_TICKS);
            return AIR_C + (GLOW_C - AIR_C) * Math.exp(-(dt - toGlow) / COOL_DARK_TICKS);
        }
        return AIR_C + (t0 - AIR_C) * Math.exp(-dt / COOL_DARK_TICKS);
    }

    /** The time constant of a piece at {@code t0} °C in a fire at {@code fireC}: quick to heat, slow to cool. */
    private static double fireTicks(double t0, double fireC) {
        return t0 > fireC ? COOL_IN_FIRE_TICKS : FIRE_TICKS;
    }

    /** A piece at {@code t0} °C, {@code dt} ticks later, in a fire at {@code fireC}. */
    public static double inFire(double t0, double fireC, double dt) {
        if (dt <= 0) return t0;
        return fireC + (t0 - fireC) * Math.exp(-dt / fireTicks(t0, fireC));
    }

    /** Ticks for a piece cooling in open air from {@code t0} to reach {@code target} °C; 0 if it is already there, infinite if it never is. */
    public static double ticksToCool(double t0, double target) {
        if (t0 <= target) return 0;
        if (target <= AIR_C) return Double.POSITIVE_INFINITY;
        if (t0 >= GLOW_C) {
            if (target >= GLOW_C) return COOL_GLOWING_TICKS * Math.log((t0 - AIR_C) / (target - AIR_C));
            return COOL_GLOWING_TICKS * Math.log((t0 - AIR_C) / (GLOW_C - AIR_C)) + COOL_DARK_TICKS * Math.log((GLOW_C - AIR_C) / (target - AIR_C));
        }
        return COOL_DARK_TICKS * Math.log((t0 - AIR_C) / (target - AIR_C));
    }

    /** Ticks for a piece in a fire at {@code fireC} to go from {@code t0} to {@code target} °C; infinite if the fire never takes it there. */
    public static double ticksInFire(double t0, double fireC, double target) {
        if (t0 == target) return 0;
        boolean onTheWay = t0 < fireC ? (target > t0 && target < fireC) : (target < t0 && target > fireC);
        if (!onTheWay) return Double.POSITIVE_INFINITY;
        return fireTicks(t0, fireC) * Math.log((t0 - fireC) / (target - fireC));
    }

    /** Ticks until a piece cooling in open air from {@code t0} drops out of its heat state; infinite for a Dark piece. */
    public static double ticksToDropState(double t0) {
        HeatState s = HeatState.of(t0);
        if (s == HeatState.DARK) return Double.POSITIVE_INFINITY;
        // Just under the threshold, so the piece reads as the lower state when the time is up.
        return ticksToCool(t0, s.fromC - 1e-6);
    }

    /**
     * Ticks until a piece at {@code t0} lying in a fire at {@code fireC} drops out of its heat state; infinite if it is
     * Dark, if the fire is heating it, or if the fire is hot enough to hold it in its state.
     */
    public static double ticksToDropStateInFire(double t0, double fireC) {
        HeatState s = HeatState.of(t0);
        if (s == HeatState.DARK || t0 <= fireC) return Double.POSITIVE_INFINITY;
        return ticksInFire(t0, fireC, s.fromC - 1e-6);
    }
}
