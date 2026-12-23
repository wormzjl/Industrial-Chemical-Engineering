package com.wormzjl.icheme.science.fluid.thermo;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A hydrotreated oil and water far above their first bubble (fault 10 of batch 2026-12-23-test-world-hydroprocessing). The stability test's gas
 * trial, repeated on the vapour root, goes round between dense compositions and gases there, and the answer was refused: 65 of 1,782 points
 * between 300 and 460 K and 1 and 54 bar. Near the bubble, where a gas is close, the trial converges.
 */
class HeldGasTrialTest {
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();
    private static final Map<String, Double> FEED = Map.ofEntries(Map.entry("Methane", .0022), Map.entry("Ethane", .0099), Map.entry("Propane", .0441), Map.entry("Isobutane", .0326), Map.entry("N-butane", .0824),
            Map.entry("Isopentane", .0944), Map.entry("N-pentane", .1333), Map.entry("crude_pc01", .6156), Map.entry("crude_pc02", 2.7405), Map.entry("crude_pc03", 8.5797), Map.entry("crude_pc04", 68.7763),
            Map.entry("crude_pc05", 50.9385), Map.entry("crude_pc06", .0059), Map.entry("HydrogenSulfide", 2.6089), Map.entry("Ammonia", .0549), Map.entry("Water", 100.));

    private static FluidThermodynamics.State at(double kelvin, double bar) {
        var n = new double[MODEL.componentCount()];
        FEED.forEach((id, moles) -> n[MODEL.components().indexOf(id)] = moles);
        return MODEL.equilibriumTP(kelvin, bar * 1e5, n, () -> { }, null);
    }

    private static double gas(FluidThermodynamics.State s) {
        return Arrays.stream(s.vaporAmountsView()).sum();
    }

    /** Points that were refused, each between two that were answered. */
    @ParameterizedTest
    @CsvSource({"380, 29, 30, 31", "400, 32, 35, 37", "420, 36, 40, 42", "435, 40, 43, 47", "445, 43, 46, 48", "455, 48, 53, 54"})
    void oilAndWaterFarAboveTheirBubbleAreAnswered(double kelvin, double below, double bar, double above) {
        var s = at(kelvin, bar);
        assertEquals(0, gas(s), "no gas at " + bar + " bar");
        assertTrue(Arrays.stream(s.liquidAmountsView()).sum() > 0 && Arrays.stream(s.aqueousAmountsView()).sum() > 0, "oil and water");
        double low = at(kelvin, below).volume(), high = at(kelvin, above).volume();
        assertEquals(low + (high - low) * (bar - below) / (above - below), s.volume(), 2e-5 * s.volume(), "on the line between its neighbours");
    }

    /** The first bubble still shows: a gas on one side of it and none on the other. */
    @Test
    void theFirstBubbleIsFound() {
        for (double[] p : List.of(new double[]{380, 2.4, 2.8}, new double[]{420, 6.2, 6.8}, new double[]{460, 14.6, 15.2})) {
            assertTrue(gas(at(p[0], p[1])) > 0, "a gas at " + p[0] + " K and " + p[1] + " bar");
            assertEquals(0, gas(at(p[0], p[2])), "none at " + p[0] + " K and " + p[2] + " bar");
        }
    }
}
