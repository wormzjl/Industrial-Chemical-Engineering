package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.runtime.control.InventoryControl;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A boiler unit's laws (steam generation batch, plan section 3.3, WP3 step 5): the release reaches the floor and a floor at
 * the set releases nothing (the first row of the plan's table); the blowdown on the dissolved salts held settles at
 * {@code S f/(b − f)}; the scale never takes more hardness than the drum holds; the mid-wall metal of section 3.3's example.
 */
final class BoilerLawsTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics WATER = FluidThermodynamics.forNetwork(CATALOG, CATALOG.presets().network().packageId()).on(List.of());
    private static final BoilerTable TABLE = BoilerTable.of(WATER);
    /** One cycle, s: 100 ticks at the default time factor. */
    private static final double C = 20;

    /** A drum above its floor releases down to it, within the account's room; a floor at the set releases nothing, and its firing stays 0. */
    @Test
    void theReleaseReachesTheFloorAndAFloorAtTheSetReleasesNothing() {
        double volume = 10, water = 6000, delivery = 10e5, set = delivery + BoilerLaws.SET_GAP;
        double h = TABLE.vapourEnthalpy(TABLE.saturationTemperature(delivery));
        double cap = BoilerLaws.capacity(3.26e6, 1, h, TABLE.liquidEnthalpy(BoilerLaws.FEED_TEMPERATURE));
        double u = TABLE.energyAt(water, volume, set);
        double d = BoilerLaws.release(TABLE, water, u, volume, delivery, h, 0, C, cap);
        assertTrue(d > 0 && d <= 2 * C * cap, "a drum at its set over a floor at the delivery releases steam within 2 C S_cap");
        double full = BoilerLaws.release(TABLE, water, u, volume, delivery, h, 2 * C * cap, C, cap);
        assertEquals(0, full, "a full account takes no release");
        // The first row: the floor at the set. The drum at its set releases nothing, and the firing holds it there with nothing out.
        assertEquals(0, BoilerLaws.release(TABLE, water, u, volume, set, h, 0, C, cap), 1e-9, "a floor at the set releases nothing");
        assertEquals(0, BoilerLaws.firing(0, 0, u, u, 2 * C, 3.26e6), "nothing out, at the set: no firing");
        System.out.printf(Locale.ROOT, "BOILER_LAWS S_cap=%.4f kg/s release=%.3f kg (one cycle %.1f kg at S_cap)%n", cap, d, C * cap);
    }

    /** The blowdown law on the salts held settles at {@code S f/(b − f)} to 1 %: 3.8 % of the steam on 110 mg/kg feed at 3000 mg/kg. */
    @Test
    void theBlowdownSettlesAtItsSteadyState() {
        double steam = 5000 / 3600., f = 110e-6, b = BoilerLaws.TDS_DEFAULT, liquid = 6000, cap = 1.5;
        double salts = .9 * b * liquid, previous = Double.NaN, mean = 0, blow = 0;
        for (int k = 0; k < 4000; k++) {
            double c = salts / liquid;
            double flow = InventoryControl.target(salts, b * liquid, mean, previous, C, InventoryControl.horizon(C, C, 2 * C), true);
            blow = BoilerLaws.blowdown(flow, c, cap);
            previous = salts;
            double out = blow * c * C;
            salts += (steam + blow) * f * C - out;
            mean = out / C;
        }
        double expected = steam * f / (b - f);
        assertEquals(1, blow / expected, .01, "the blowdown's steady state is S f/(b − f)");
        assertEquals(b, salts / liquid, .01 * b, "the drum stands at its target");
        System.out.printf(Locale.ROOT, "BOILER_BLOWDOWN B=%.5f kg/s = %.2f %% of the steam (S f/(b-f) = %.5f)%n", blow, 100 * blow / steam, expected);
        assertEquals(0, BoilerLaws.blowdown(0, 1e-3, cap), "below the target the blowdown is 0");
        assertEquals(BoilerLaws.BLOWDOWN_BOUND * cap, BoilerLaws.blowdown(1, 1e-6, cap), "at most B_max");
    }

    /** The scale is κ of the hardness the steam leaves behind, never more than the drum holds. */
    @Test
    void theScaleNeverExceedsTheHardnessHeld() {
        assertEquals(BoilerLaws.KAPPA * 29 * 110e-6, BoilerLaws.scale(29, 110e-6 * 1000, 1000), 1e-15);
        assertEquals(1e-3, BoilerLaws.scale(1e9, 1e-3, 1), "never more than the hardness held");
        assertEquals(0, BoilerLaws.scale(29, 0, 1000));
        assertEquals(0, BoilerLaws.resistance(0, 10));
        assertEquals(5e-4, BoilerLaws.resistance(5e-4 * 2000 * 10 + 1e-9, 10), 1e-12, "R = load/(ρ_s k_s) in its steps");
        assertEquals(BoilerLaws.RESISTANCE_CAP, BoilerLaws.resistance(1e9, 1), "at most the cap");
    }

    /** A furnace tube at 10 bar: 253 °C clean, 353 °C at R 0.0005 (plan section 3.3), with the model's saturation temperature. */
    @Test
    void theMidWallMetalOfTheExample() {
        double sat = TABLE.saturationTemperature(10e5);
        double clean = BoilerLaws.midWall(sat, BoilerLaws.TUBE_FLUX, 0, BoilerLaws.TUBE_WALL, BoilerLaws.TUBE_CONDUCTIVITY);
        double scaled = BoilerLaws.midWall(sat, BoilerLaws.TUBE_FLUX, 5e-4, BoilerLaws.TUBE_WALL, BoilerLaws.TUBE_CONDUCTIVITY);
        assertEquals(253, clean - 273.15, 1.5);
        assertEquals(353, scaled - 273.15, 1.5);
        assertEquals(100, scaled - clean, 1e-9);
    }
}
