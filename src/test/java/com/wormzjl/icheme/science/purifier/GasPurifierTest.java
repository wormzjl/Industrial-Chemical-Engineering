package com.wormzjl.icheme.science.purifier;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The placeholder gas purifier's law (batch 2026-12-23-test-world-hydroprocessing, PG). */
final class GasPurifierTest {
    @Test
    void ninetyNinePercentOfTheHydrogenAndAThousandthOfTheRestIsProduct() {
        double[] feed = {900, 20, 3, 0};
        // 28 J/(mol K) of each: both outlets take 5e6 J at 923 mol x 28.
        GasPurifier.Energy energy = (moles, kelvin) -> 28 * kelvin * (moles[0] + moles[1] + moles[2]);
        var split = GasPurifier.split(feed, 28. * 923 * 325, 0, 318, energy, energy);
        assertEquals(891, split.product()[0], 1e-9);
        assertEquals(.02, split.product()[1], 1e-12);
        assertEquals(.003, split.product()[2], 1e-12);
        for (int i = 0; i < feed.length; i++) assertEquals(feed[i], split.product()[i] + split.offGas()[i], 1e-12, "compound " + i);
        assertEquals(325, split.temperature(), 1e-3);
        assertEquals(28 * split.temperature() * (891 + .02 + .003), split.productEnergy(), 1e-6);
        assertEquals(28. * 923 * 325, split.productEnergy() + split.offGasEnergy(), 1e-8);
    }

    /** A step in the energy, as where a pure compound boils: the temperature stands at the step and the off gas takes what is left. */
    @Test
    void theEnergyClosesOnAStep() {
        GasPurifier.Energy boils = (moles, kelvin) -> moles[0] * (30 * kelvin + (kelvin > 373 ? 4e4 : 0));
        double energy = 30. * 373 * 100 + 50 * 4e4;
        var split = GasPurifier.split(new double[]{100}, energy, -1, 300, boils, boils);
        assertEquals(373, split.temperature(), 1e-6);
        assertEquals(energy, split.productEnergy() + split.offGasEnergy(), 1e-8);
    }

    @Test
    void aGasWithNoHydrogenLeavesAsOffGasButTheSlip() {
        for (int hydrogen : new int[]{0, -1}) {
            GasPurifier.Energy energy = (moles, kelvin) -> 30 * kelvin * moles[1];
            var split = GasPurifier.split(new double[]{0, 10}, 1e5, hydrogen, 300, energy, energy);
            assertEquals(1e5 / 300, split.temperature(), 1e-3);
            assertEquals(.01, split.product()[1], 1e-12);
            assertEquals(9.99, split.offGas()[1], 1e-12);
            assertEquals(0, split.product()[0] + split.offGas()[0]);
        }
    }
}
