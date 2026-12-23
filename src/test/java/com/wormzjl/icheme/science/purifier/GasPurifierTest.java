package com.wormzjl.icheme.science.purifier;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The placeholder gas purifier's law (batch 2026-12-23-test-world-hydroprocessing, PG). */
final class GasPurifierTest {
    @Test
    void ninetyNinePercentOfTheHydrogenAndAThousandthOfTheRestIsProduct() {
        double[] feed = {900, 20, 3, 0};
        var split = GasPurifier.split(feed, 5e6, 0, moles -> 7e3 * moles[0]);
        assertEquals(891, split.product()[0], 1e-9);
        assertEquals(.02, split.product()[1], 1e-12);
        assertEquals(.003, split.product()[2], 1e-12);
        for (int i = 0; i < feed.length; i++) assertEquals(feed[i], split.product()[i] + split.offGas()[i], 1e-12, "compound " + i);
        assertEquals(7e3 * 891, split.productEnergy(), 1e-6);
        assertEquals(5e6, split.productEnergy() + split.offGasEnergy(), 1e-6);
    }

    @Test
    void aGasWithNoHydrogenLeavesAsOffGasButTheSlip() {
        for (int hydrogen : new int[]{0, -1}) {
            var split = GasPurifier.split(new double[]{0, 10}, 1e5, hydrogen, moles -> 1e4 * moles[1]);
            assertEquals(.01, split.product()[1], 1e-12);
            assertEquals(9.99, split.offGas()[1], 1e-12);
            assertEquals(0, split.product()[0] + split.offGas()[0]);
        }
    }
}
