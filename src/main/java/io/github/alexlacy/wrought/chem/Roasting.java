package io.github.alexlacy.wrought.chem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Roasting: hours of steady heat applied to a sorted piece, one step at a time. Nothing here names an ore: each mineral
 * reacts by its own reaction, at the rate physics gives it for the temperature, the piece size and the air supply.
 * Minecraft-free; a port of the reference model {@code wrought/roasting/physics.py}.
 * <p>
 * A piece is its assay plus one hidden number, the roast front: the share of the piece (0 to 1) that oxygen from outside
 * has swept. Sulfides in the unswept core need the front to reach them (a shrinking core: oxygen diffuses in through the
 * roasted shell, so the more oxygen the core still needs, the slower the front moves). Everything else reacts over the
 * whole piece at its own rate. Gases leave the piece and oxygen comes from the air freely, so the piece's mass changes
 * but its metal does not. The assay is renormalised to sum to 1.
 */
public final class Roasting {
    private Roasting() {}

    /** Amounts at or under this (moles per 100 g) count as gone. */
    static final double GONE = 1e-12;
    /** A front mineral is "fast" if its own rate would react most of it within this long. */
    static final double FAST_WINDOW_HOURS = 1.0;
    /** Pascals per atmosphere. */
    private static final double ATM = 101325;

    /**
     * A piece after a roast.
     *
     * @param massFactor the piece's mass now over its mass before, so metal share × mass stays the same
     */
    public record Result(Map<String, Double> minerals, Map<String, Double> traces, double front, double massFactor) {}

    /** Whether any reaction still has a mineral to work on in this piece. A piece with none would not change. */
    public static boolean active(Map<String, Double> minerals, List<RoastReaction> reactions) {
        for (RoastReaction rx : reactions) if (minerals.getOrDefault(rx.mineral(), 0.0) > 0) return true;
        return false;
    }

    /** Applies {@code steps} heat steps one after another. */
    public static Result roast(Map<String, Double> minerals, Map<String, Double> traces, double front, double tempC, int steps,
                               List<RoastReaction> reactions, RoastConfig config) {
        Result r = new Result(minerals, traces, front, 1);
        double mass = 1;
        for (int i = 0; i < steps; i++) {
            if (!active(r.minerals(), reactions)) break;
            r = step(r.minerals(), r.traces(), r.front(), tempC, reactions, config);
            mass *= r.massFactor();
        }
        return new Result(r.minerals(), r.traces(), r.front(), mass);
    }

    /**
     * One heat step of {@link RoastConfig#stepHours()} at {@code tempC}. Reactions run in the order given (the game
     * sorts them by id), each on what the ones before it left.
     */
    public static Result step(Map<String, Double> minerals, Map<String, Double> traces, double front, double tempC,
                              List<RoastReaction> reactions, RoastConfig config) {
        double dt = config.stepHours();
        // Work in moles per 100 g of piece.
        Map<String, Double> mol = new LinkedHashMap<>();
        minerals.forEach((m, w) -> mol.put(m, w * 100 / Mineral.get(m).molarMass()));
        double vol = 0;
        for (var e : mol.entrySet()) if (e.getValue() > 0) vol += e.getValue() * Mineral.get(e.getKey()).molarMass() / Mineral.get(e.getKey()).density();

        // Front sulfides are "fast" when their own rate would finish most of them within an hour (a fixed window, so the
        // step size doesn't change which they are): only those use up the oxygen arriving at the front. Slower ones
        // react at their own rate wherever air has reached.
        List<RoastReaction> fast = new ArrayList<>();
        for (RoastReaction rx : reactions)
            if (rx.kind() == RoastReaction.Kind.FRONT && mol.getOrDefault(rx.mineral(), 0.0) > GONE && rx.share(tempC, FAST_WINDOW_HOURS, config.co2Fraction()) > 0.5)
                fast.add(rx);

        double x = front, xn = 1.0;
        if (!fast.isEmpty() && x < 1) {
            double need = 0;
            for (RoastReaction rx : fast) {
                String m = rx.mineral();
                need += mol.get(m) * rx.reactants().get(Gas.OXYGEN) / rx.reactants().get(m);
            }
            double demand = need / (vol * (1 - x)); // mol O2 per cm³ of unroasted core
            double tK = tempC + 273.15;
            double diffusivity = config.o2DiffusivityCm2s() * Math.pow(tK / (config.diffusivityRefC() + 273.15), config.diffusivityExponent());
            double o2 = config.o2Fraction() * ATM / (RoastReaction.R * tK) * 1e-6; // mol per cm³ of fire gas
            double tau = demand * config.lumpRadiusCm() * config.lumpRadiusCm() / (6 * diffusivity * o2) / 3600; // hours to sweep all
            double y = f(x) + dt / tau;
            xn = y >= 1 ? 1.0 : fInverse(y);
        }
        double swept = x < 1 ? (xn - x) / (1 - x) : 1.0;

        for (RoastReaction rx : reactions) {
            double s = rx.share(tempC, dt, config.co2Fraction());
            if (rx.kind() == RoastReaction.Kind.FRONT) s *= fast.contains(rx) ? swept : xn;
            react(mol, rx, s);
        }

        Map<String, Double> grams = new LinkedHashMap<>();
        double total = 0;
        for (var e : mol.entrySet()) {
            if (e.getValue() <= GONE) continue;
            double g = e.getValue() * Mineral.get(e.getKey()).molarMass();
            grams.put(e.getKey(), g);
            total += g;
        }
        for (double t : traces.values()) total += t * 100;
        final double sum = total;
        Map<String, Double> m = new LinkedHashMap<>();
        grams.forEach((k, g) -> m.put(k, g / sum));
        Map<String, Double> t = new LinkedHashMap<>();
        traces.forEach((k, v) -> t.put(k, v * 100 / sum));
        return new Result(Collections.unmodifiableMap(m), Collections.unmodifiableMap(t), xn, sum / 100);
    }

    private static void react(Map<String, Double> mol, RoastReaction rx, double share) {
        String mineral = rx.mineral();
        double n = mol.getOrDefault(mineral, 0.0) * share;
        if (n <= 0) return;
        double a = n / rx.reactants().get(mineral);
        rx.reactants().forEach((sp, c) -> {
            if (!Gas.known(sp)) mol.put(sp, Math.max(0, mol.getOrDefault(sp, 0.0) - a * c));
        });
        rx.products().forEach((sp, c) -> {
            if (!Gas.known(sp)) mol.merge(sp, a * c, Double::sum);
        });
    }

    /** Shrinking core with product-layer diffusion: dimensionless time to sweep share X of the piece. */
    public static double f(double x) {
        return 1 - 3 * Math.pow(1 - x, 2.0 / 3) + 2 * (1 - x);
    }

    public static double fInverse(double y) {
        double lo = 0, hi = 1;
        for (int i = 0; i < 50; i++) {
            double mid = (lo + hi) / 2;
            if (f(mid) < y) lo = mid;
            else hi = mid;
        }
        return lo;
    }
}
