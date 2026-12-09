package io.github.alexlacy.wrought.metal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** Carbon in the phase solver: the Fe–C basics and the spec's alloying checks. */
class CarbonSolverTest {
    /** Weight % to mole fractions, solved at T °C. */
    static List<PhaseSolver.Phase> solve(Map<String, Double> wt, double tempC) {
        Map<String, Double> x = new LinkedHashMap<>();
        wt.forEach((k, v) -> x.put(k, v / AlloyData.INSTANCE.atomicMass.get(k)));
        var phases = new PhaseSolver(List.copyOf(new TreeSet<>(wt.keySet()))).solve(x, tempC + 273.15);
        System.out.println(wt + " at " + tempC + ": " + phases);
        return phases;
    }

    static long liquids(List<PhaseSolver.Phase> ps) {
        return ps.stream().filter(p -> p.name().equals("LIQUID")).count();
    }

    static double share(List<PhaseSolver.Phase> ps, String name) {
        return ps.stream().filter(p -> p.name().equals(name)).mapToDouble(PhaseSolver.Phase::frac).sum();
    }

    @Test
    void castIronMeltsAndSteelDoesNot() {
        assertEquals(1.0, share(solve(Map.of("FE", 95.7, "C", 4.3), 1200), "LIQUID"), 0.02, "eutectic cast iron is liquid at 1,200 °C");
        assertEquals(0.0, share(solve(Map.of("FE", 99.5, "C", 0.5), 1250), "LIQUID"), 0.02, "0.5% C steel is solid at 1,250 °C");
        var cold = solve(Map.of("FE", 96.0, "C", 4.0), 1100);
        assertEquals(0.0, share(cold, "LIQUID"), 0.02, "cast iron is solid below the eutectic");
        assertTrue(share(cold, "GRAPHITE") > 0.05, "and carbon past austenite's limit is graphite");
    }

    @Test
    void ironCopperCarbonSplitsIntoTwoLiquids() {
        assertEquals(2, liquids(solve(Map.of("FE", 76.0, "C", 4.0, "CU", 20.0), 1300)));
    }

    @Test
    void goldMixesWithCopperAndSilver() {
        for (var m : List.of(Map.of("CU", 50.0, "AU", 50.0), Map.of("AU", 50.0, "AG", 50.0)))
            for (double t : new double[] {800, 1200}) assertEquals(1, solve(m, t).size(), m + " at " + t);
    }

    @Test
    void softIronHoldsFivePercentCopper() {
        var ps = solve(Map.of("FE", 95.0, "CU", 5.0), 1250);
        assertEquals(1, ps.size());
        assertEquals(0, liquids(ps));
    }
}
