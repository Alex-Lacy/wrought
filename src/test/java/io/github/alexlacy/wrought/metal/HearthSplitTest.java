package io.github.alexlacy.wrought.metal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;

class HearthSplitTest {
    @Test
    void ironStaysSolidAndCopperMelts() {
        var iron = HearthSplit.split(Map.of("Fe", 1000.0, "C", 2.0), 1250);
        assertEquals(1002, iron.solidGrams(), 1e-6);
        assertEquals(0, iron.liquidGrams(), 1e-6);
        var copper = HearthSplit.split(Map.of("Cu", 1000.0), 1250);
        assertEquals(1000, copper.liquidGrams(), 1e-6);
    }

    @Test
    void ironAndCopperTradeMetal() {
        var s = HearthSplit.split(Map.of("Fe", 1000.0, "Cu", 1000.0), 1250);
        assertEquals(2000, s.solidGrams() + s.liquidGrams(), 1e-6);
        double cuInBloom = s.solid().getOrDefault("Cu", 0.0) / s.solidGrams();
        double feInPool = s.liquid().getOrDefault("Fe", 0.0) / s.liquidGrams();
        System.out.printf("bloom Cu %.1f%%, pool Fe %.1f%%%n", 100 * cuInBloom, 100 * feInPool);
        assertTrue(cuInBloom > 0.02 && cuInBloom < 0.15, "copper soaks into the bloom: " + cuInBloom);
        assertTrue(feInPool > 0.005 && feInPool < 0.1, "the pool takes up a little iron: " + feInPool);
    }

    @Test
    void richIronMeltsAsCastIron() {
        var s = HearthSplit.split(Map.of("Fe", 1000.0, "C", 45.0), 1300); // 4.3% C melts at about 1,150 °C
        assertEquals(0, s.solidGrams(), 1e-9);
    }
}
