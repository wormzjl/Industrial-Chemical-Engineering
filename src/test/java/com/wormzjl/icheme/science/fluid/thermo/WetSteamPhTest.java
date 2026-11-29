package com.wormzjl.icheme.science.fluid.thermo;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Wet steam at low pressure (batch 2026-11-24-test-world-desalter, F6): water at 10 kPa boils at about 319 K. Its PH flash
 * at 1 kJ/mol below the steam at 330 K (about 98 % vapour) returns the boiling point with both phases. The search's bracket
 * runs from a liquid at its cold end to a vapour at its hot end; the pure component's equal-fugacity search starts at the
 * bracket's middle, 591 K, and its first Newton step lands at -121 K. The step halves toward 0 K until a liquid root
 * brackets it; that state was refused before (a junction's phase check held the test world's crude unit at 23 kPa).
 */
class WetSteamPhTest {
    private static final double P = 1e4;
    private final FluidThermodynamics model = FluidTestSupport.networkModel();

    @Test
    void wetSteamAtLowPressureFlashesToItsBoilingPoint() {
        double[] n = new double[model.componentCount()];
        n[model.components().indexOf("Water")] = 1;
        var steam = model.flashTP(330, P, n, () -> {});
        assertTrue(FluidThermodynamics.holdsPhase(steam, FluidThermodynamics.GAS), "steam at 330 K");
        double h = steam.enthalpy() - 1000;
        var back = model.equilibriumPH(330, P, h, n, () -> {});
        String at = back.temperature() + " K";
        assertEquals(319, back.temperature(), 3, "the boiling point at 10 kPa: " + at);
        assertEquals(h, back.enthalpy(), 1e-9 * Math.abs(h), at);
        assertTrue(FluidThermodynamics.holdsPhase(back, FluidThermodynamics.GAS), "steam, " + at);
        assertTrue(FluidThermodynamics.holdsPhase(back, FluidThermodynamics.OIL) || FluidThermodynamics.holdsPhase(back, FluidThermodynamics.AQUEOUS), "water, " + at);
    }
}
