package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A boiler drum's saturation table (steam generation batch, plan section 3.3, WP3 step 4): the network model's own water,
 * each saturated phase stated with all the water in one slot. The table stands on the model's flash at 4.5, 10 and 17 bar;
 * the closure returns the pressure a drum was built at; the pressure rises with the energy; a release takes the drum to its
 * floor.
 */
final class BoilerTableTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics WORLD = FluidThermodynamics.forNetwork(CATALOG, CATALOG.presets().network().packageId());
    private static final FluidThermodynamics WATER = WORLD.on(List.of());
    private static final BoilerTable TABLE = BoilerTable.of(WATER);
    private static final Runnable NOOP = () -> {
    };

    /** At 4.5, 10 and 17 bar the model's flash just under and over saturation is liquid and vapour at the table's enthalpies. */
    @Test
    void theTableStandsOnTheModelsFlash() {
        double mw = TABLE.molarMass();
        for (double p : new double[]{4.5e5, 10e5, 17e5}) {
            double t = TABLE.saturationTemperature(p);
            assertEquals(WATER.saturationTemperature(p), t, .01, p + " Pa: the table's saturation temperature is the model's");
            assertEquals(1, TABLE.saturationPressure(t) / p, 1e-9, p + " Pa: the inverse returns the pressure");
            double[] one = {1};
            var below = WATER.flashTP(t - .05, p, one, NOOP);
            var above = WATER.flashTP(t + .05, p, one, NOOP);
            assertTrue(below.aqueousAmountsView()[0] + below.liquidAmountsView()[0] > .999, p + " Pa: liquid under saturation");
            assertTrue(above.vaporAmountsView()[0] > .999, p + " Pa: vapour over saturation");
            double hf = TABLE.liquidEnthalpy(t), hg = TABLE.vapourEnthalpy(t);
            assertEquals(hf, below.enthalpy() / mw, 1e3, p + " Pa: the liquid's enthalpy within 1 kJ/kg (0.05 K of heat)");
            assertEquals(hg, above.enthalpy() / mw, 1e3, p + " Pa: the vapour's enthalpy within 1 kJ/kg");
            System.out.printf(Locale.ROOT, "BOILER_TABLE p=%.1f bar T=%.2f K hf=%.1f hg=%.1f hfg=%.1f kJ/kg vf=%.6f vg=%.5f m3/kg uf=%.1f ug=%.1f kJ/kg%n",
                    p / 1e5, t, hf / 1e3, hg / 1e3, (hg - hf) / 1e3, TABLE.liquidVolume(t), TABLE.vapourVolume(t), TABLE.liquidEnergy(t) / 1e3, TABLE.vapourEnergy(t) / 1e3);
        }
    }

    /** A drum built at a pressure closes at it; its pressure rises with its energy; an empty drum has no state. */
    @Test
    void theClosureReturnsThePressureItWasBuiltAtAndIsMonotone() {
        double volume = 10, water = 6000;
        for (double p : new double[]{.5e5, 4.5e5, 10e5, 17e5, 60e5, 110e5}) {
            double u = TABLE.energyAt(water, volume, p);
            var c = TABLE.closure(water, u, volume);
            assertEquals(1, c.pressure() / p, 1e-6, p + " Pa: the closure returns the pressure");
            assertTrue(c.quality() > 0 && c.quality() < 1, "a two-phase drum");
            assertEquals(water, c.liquidMass() + c.vapourMass(), 1e-9 * water);
        }
        double last = 0;
        for (double u = TABLE.energyAt(water, volume, .1e5); u < TABLE.energyAt(water, volume, 120e5); u += 2e7) {
            double p = TABLE.pressure(water, u, volume);
            assertTrue(p > last, "the pressure rises with the energy");
            last = p;
        }
        assertTrue(Double.isNaN(TABLE.pressure(0, 0, volume)), "an empty drum has no state");
    }

    /** A release at the floor's vapour enthalpy takes the drum to its floor; a drum at its floor releases nothing. */
    @Test
    void aReleaseTakesTheDrumToItsFloor() {
        double volume = 10, water = 6000, floor = 10e5;
        double u = TABLE.energyAt(water, volume, 10.2e5);
        double h = TABLE.vapourEnthalpy(TABLE.saturationTemperature(floor));
        double d = TABLE.releaseTo(water, u, volume, floor, h);
        assertTrue(d > 0, "a drum above its floor releases steam");
        assertEquals(1, TABLE.pressure(water - d, u - d * h, volume) / floor, 1e-6, "the release ends at the floor");
        assertEquals(0, TABLE.releaseTo(water - d, u - d * h, volume, floor, h), 1e-6 * water, "a drum at its floor releases nothing more");
        assertEquals(0, TABLE.releaseTo(water, u, volume, 10.2e5 + 1, h), "a floor above the drum releases nothing");
        System.out.printf(Locale.ROOT, "BOILER_RELEASE 10.2 to 10 bar on %.0f kg in %.0f m3: %.2f kg%n", water, volume, d);
    }
}
