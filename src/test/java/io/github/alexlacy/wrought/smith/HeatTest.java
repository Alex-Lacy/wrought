package io.github.alexlacy.wrought.smith;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.alexlacy.wrought.smith.rule.Heat;
import io.github.alexlacy.wrought.smith.rule.HeatState;
import org.junit.jupiter.api.Test;

/** The heat law (spec section 4; test 4): the reference times hold within 1 second, and cooling joins smoothly at 550 °C. */
public class HeatTest {
    /** Seconds for a piece from {@code t0} in a fire at {@code fire} to first read as {@code target} °C or hotter, stepping whole ticks. */
    static double secondsInFire(double t0, double fire, double target) {
        for (int t = 0; t < 20 * 600; t++) if (Heat.inFire(t0, fire, t) >= target) return t / 20.0;
        return Double.POSITIVE_INFINITY;
    }

    /** Seconds a cooling piece from {@code t0} stays at {@code target} °C or hotter. */
    static double secondsAbove(double t0, double target) {
        for (int t = 0; t < 20 * 600; t++) if (Heat.cool(t0, t) < target) return t / 20.0;
        return Double.POSITIVE_INFINITY;
    }

    /** Seconds a piece from {@code t0}, hotter than its fire at {@code fire}, stays at {@code target} °C or hotter. */
    static double secondsInFireBelow(double t0, double fire, double target) {
        for (int t = 0; t < 20 * 600; t++) if (Heat.inFire(t0, fire, t) < target) return t / 20.0;
        return Double.POSITIVE_INFINITY;
    }

    static void near(double want, double got, String what) {
        assertEquals(want, got, 1.0, what);
    }

    @Test
    void aColdPieceInABlownFire() {
        near(3.5, secondsInFire(20, Heat.FIRE_BLOWN_C, HeatState.RED.fromC), "red");
        near(6, secondsInFire(20, Heat.FIRE_BLOWN_C, HeatState.ORANGE.fromC), "orange");
        near(11.5, secondsInFire(20, Heat.FIRE_BLOWN_C, HeatState.YELLOW.fromC), "yellow");
        near(16, secondsInFire(20, Heat.FIRE_BLOWN_C, HeatState.WHITE.fromC), "white");
        near(21.5, secondsInFire(20, Heat.FIRE_BLOWN_C, 1400), "first sparks");
        near(27, secondsInFire(20, Heat.FIRE_BLOWN_C, 1450), "burning");
    }

    @Test
    void anOrangePieceBackInABlownFire() {
        near(5.5, secondsInFire(800, Heat.FIRE_BLOWN_C, HeatState.YELLOW.fromC), "yellow");
        near(10, secondsInFire(800, Heat.FIRE_BLOWN_C, HeatState.WHITE.fromC), "white");
    }

    @Test
    void aPieceTakenOutAt1350() {
        near(4.5, secondsAbove(1350, HeatState.WHITE.fromC), "white");
        near(19.5, secondsAbove(1350, HeatState.YELLOW.fromC), "yellow or hotter");
        near(64, secondsAbove(1350, HeatState.ORANGE.fromC), "orange or hotter");
        near(110, secondsAbove(1350, HeatState.RED.fromC), "red or hotter");
    }

    @Test
    void aPieceJustGoneDarkIsSafeToTouchAboutTwoMinutesFiftyLater() {
        near(169, secondsAbove(550, Heat.TOO_HOT_C), "safe to touch");
        near(110 + 169, secondsAbove(1350, Heat.TOO_HOT_C), "from 1,350 °C");
    }

    @Test
    void aPieceHotterThanTheFireCoolsAtTheOpenAirPace() {
        // Switching the bellows off under a white piece: it fades toward the gentle fire over a minute, not a second.
        assertTrue(Heat.inFire(1400, Heat.FIRE_GENTLE_C, 20) > 1390, "one second later it has hardly cooled");
        near(12, secondsInFireBelow(1400, Heat.FIRE_GENTLE_C, HeatState.WHITE.fromC), "leaves white");
        near(36.5, secondsInFireBelow(1400, Heat.FIRE_GENTLE_C, HeatState.YELLOW.fromC), "leaves yellow");
        assertTrue(Heat.inFire(1400, Heat.FIRE_GENTLE_C, 20 * 3600) >= Heat.FIRE_GENTLE_C, "and never falls below the fire");
        assertEquals(Heat.COOL_IN_FIRE_TICKS * Math.log(550.0 / 450), Heat.ticksInFire(1400, 850, 1300), 1e-9);
        // Heating is unchanged.
        assertEquals(1500 + (20 - 1500) * Math.exp(-1.0 / 8), Heat.inFire(20, 1500, 20), 1e-9);
    }

    @Test
    void aGentleFireNeverReachesYellow() {
        near(8, secondsInFire(20, Heat.FIRE_GENTLE_C, HeatState.RED.fromC), "red");
        near(22.5, secondsInFire(20, Heat.FIRE_GENTLE_C, HeatState.ORANGE.fromC), "orange");
        assertTrue(Double.isInfinite(secondsInFire(20, Heat.FIRE_GENTLE_C, HeatState.YELLOW.fromC)), "a gentle fire never gives yellow");
        assertTrue(Heat.inFire(20, Heat.FIRE_GENTLE_C, 20 * 3600) < HeatState.YELLOW.fromC);
    }

    @Test
    void coolingJoinsSmoothlyAt550() {
        // No jump in temperature where the two stages meet, from any starting heat.
        for (double t0 : new double[] {1350, 1150, 800, 551, 550}) {
            double at = Heat.ticksToCool(t0, Heat.GLOW_C);
            assertEquals(Heat.GLOW_C, Heat.cool(t0, at), 1e-6, "reaches 550 at the join");
            assertEquals(Heat.cool(t0, at - 1e-3), Heat.cool(t0, at + 1e-3), 0.01, "no jump at the join");
            double prev = t0;
            for (int t = 1; t < 20 * 300; t++) {
                double now = Heat.cool(t0, t);
                assertTrue(now <= prev && prev - now < 2.0, "cooling is monotone and never steps more than 2 °C a tick");
                prev = now;
            }
        }
        // Splitting a cooling into two parts gives the same answer as one go, across the join.
        assertEquals(Heat.cool(1350, 2400), Heat.cool(Heat.cool(1350, 1000), 1400), 1e-6);
        assertEquals(Heat.cool(1350, 700), Heat.cool(Heat.cool(1350, 300), 400), 1e-6);
    }

    @Test
    void timesToAStateMatchTheLaw() {
        for (double t0 : new double[] {1350, 1200, 900, 600}) {
            double ticks = Heat.ticksToDropState(t0);
            HeatState s = HeatState.of(t0);
            assertEquals(s, HeatState.of(Heat.cool(t0, Math.floor(ticks) - 1)), "still in its state just before");
            assertEquals(s.below(), HeatState.of(Heat.cool(t0, Math.ceil(ticks) + 1)), "the next state down just after");
        }
        assertEquals(Heat.ticksInFire(20, 1500, 1300), 8 * 20 * Math.log(1480.0 / 200), 1e-9);
        assertTrue(Double.isInfinite(Heat.ticksInFire(20, 850, 1150)));
        assertTrue(Double.isInfinite(Heat.ticksToDropState(300)));
    }

    @Test
    void aPieceHotterThanTheFireFadesTowardTheFiresHeat() {
        // White and Yellow in a gentle fire (850) drop a state; the times match the law in the fire.
        for (double t0 : new double[] {1350, 1200}) {
            double ticks = Heat.ticksToDropStateInFire(t0, Heat.FIRE_GENTLE_C);
            HeatState s = HeatState.of(t0);
            assertEquals(s, HeatState.of(Heat.inFire(t0, Heat.FIRE_GENTLE_C, Math.floor(ticks) - 1)), "still in its state just before");
            assertEquals(s.below(), HeatState.of(Heat.inFire(t0, Heat.FIRE_GENTLE_C, Math.ceil(ticks) + 1)), "the next state down just after");
            assertTrue(ticks > Heat.ticksToDropState(t0), "slower than in open air: the fire holds it up");
        }
        // Orange settles at the fire's heat and never drops; a piece the fire is heating never drops; nor does a Dark one.
        assertTrue(Double.isInfinite(Heat.ticksToDropStateInFire(1000, Heat.FIRE_GENTLE_C)));
        assertTrue(Double.isInfinite(Heat.ticksToDropStateInFire(600, Heat.FIRE_GENTLE_C)));
        assertTrue(Double.isInfinite(Heat.ticksToDropStateInFire(1350, Heat.FIRE_BLOWN_C)));
        assertTrue(Double.isInfinite(Heat.ticksToDropStateInFire(300, Heat.FIRE_GENTLE_C)));
    }
}
