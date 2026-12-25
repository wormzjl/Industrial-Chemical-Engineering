package com.wormzjl.icheme.science.adsorption;

import com.wormzjl.icheme.science.adsorption.SwingSolid.Gas;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The isotherm against hand numbers, and what an adsorbent refuses. */
class SwingSolidTest {
    private static final double ATM = 101325, KELVIN = 300;
    /** Langmuir: 2 mol/kg at the most, 0.5 per atmosphere. */
    private static final double[] LANGMUIR = {2, 0, .5, 0, 1, 0};

    private static Gas gas(double[]... sites) {
        return new Gas(sites, 1e4, .1);
    }

    private static SwingSolid solid(Gas... gases) {
        return SwingSolid.of(500, .4, .5, 1000, .002, 850, gases);
    }

    @Test void oneSiteIsLangmuir() {
        // 2 x 0.5 x 3 / (1 + 0.5 x 3) = 1.2
        assertEquals(1.2, solid(gas(LANGMUIR)).loading(0, new double[]{3 * ATM}, KELVIN), 1e-12);
        assertEquals(0, solid(gas(LANGMUIR)).loading(0, new double[]{0}, KELVIN));
    }

    @Test void theConstantsMoveWithTheTemperature() {
        // qm = 5 - 0.01 x 300 = 2; B = 0.5 exp(600 / 300); n = 0.5 + 150 / 300 = 1; at 1 atm
        double b = .5 * Math.exp(2);
        assertEquals(2 * b / (1 + b), solid(gas(new double[]{5, -.01, .5, 600, .5, 150})).loading(0, new double[]{ATM}, KELVIN), 1e-12);
        // n = 0.5: 4 atm count as 2
        assertEquals(1, solid(gas(new double[]{2, 0, .5, 0, .5, 0})).loading(0, new double[]{4 * ATM}, KELVIN), 1e-12);
        // a capacity under zero is none
        assertEquals(0, solid(gas(new double[]{1, -.01, .5, 0, 1, 0})).loading(0, new double[]{ATM}, KELVIN));
    }

    @Test void twoSitesAdd() {
        // 1.2 on the first; 1 x 1 x 3 / (1 + 3) = 0.75 on the second
        assertEquals(1.95, solid(gas(LANGMUIR, new double[]{1, 0, 1, 0, 1, 0})).loading(0, new double[]{3 * ATM}, KELVIN), 1e-12);
    }

    @Test void gasesCompeteOnEachSite() {
        var both = solid(gas(LANGMUIR), gas(new double[]{1, 0, 1, 0, 1, 0}));
        double[] p = {3 * ATM, 2 * ATM};
        // 1 + 1.5 + 2 = 4.5
        assertEquals(2 * 1.5 / 4.5, both.loading(0, p, KELVIN), 1e-12);
        assertEquals(1 * 2 / 4.5, both.loading(1, p, KELVIN), 1e-12);
        // the second gas has no second site: it takes no room there
        var second = solid(gas(LANGMUIR, new double[]{1, 0, 1, 0, 1, 0}), gas(LANGMUIR));
        assertEquals(2 * 1.5 / 3.5 + .75, second.loading(0, p, KELVIN), 1e-12);
    }

    @Test void aGasWithoutConstantsTakesNoRoom() {
        var solid = solid(gas(LANGMUIR), null);
        double[] p = {3 * ATM, 50 * ATM};
        assertEquals(1.2, solid.loading(0, p, KELVIN), 1e-12);
        assertEquals(0, solid.loading(1, p, KELVIN));
    }

    @Test void theArraysAreCopiedIn() {
        double[] row = LANGMUIR.clone();
        var solid = solid(gas(row));
        row[0] = 100;
        assertEquals(1.2, solid.loading(0, new double[]{3 * ATM}, KELVIN), 1e-12);
    }

    @Test void theVoidHoldsThePores() {
        assertEquals(.4 + .6 * .5, solid(gas(LANGMUIR)).totalVoid, 1e-15);
    }

    private static void refused(String what, org.junit.jupiter.api.function.Executable make) {
        var e = assertThrows(IllegalArgumentException.class, make);
        assertTrue(e.getMessage().contains(what), e.getMessage());
    }

    @Test void badNumbersAreRefused() {
        Gas[] g = {gas(LANGMUIR)};
        refused("bulk density", () -> SwingSolid.of(0, .4, .5, 1000, .002, 850, g));
        refused("bed void", () -> SwingSolid.of(500, 1, .5, 1000, .002, 850, g));
        refused("pellet void", () -> SwingSolid.of(500, .4, 0, 1000, .002, 850, g));
        refused("heat capacity", () -> SwingSolid.of(500, .4, .5, -1, .002, 850, g));
        refused("pellet diameter", () -> SwingSolid.of(500, .4, .5, 1000, 0, 850, g));
        refused("pellet density", () -> SwingSolid.of(500, .4, .5, 1000, .002, Double.NaN, g));
        refused("no compound", () -> solid());
        refused("one or two rows", () -> solid(gas()));
        refused("one or two rows", () -> solid(gas(LANGMUIR, LANGMUIR, LANGMUIR)));
        refused("six constants", () -> solid(gas(new double[5])));
        refused("not finite", () -> solid(gas(new double[]{2, 0, Double.NaN, 0, 1, 0})));
        refused("heat of compound 0", () -> solid(new Gas(new double[][]{LANGMUIR}, -1, .1)));
        refused("rate of compound 0", () -> solid(new Gas(new double[][]{LANGMUIR}, 1, Double.POSITIVE_INFINITY)));
    }
}
