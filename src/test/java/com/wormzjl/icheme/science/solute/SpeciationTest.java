package com.wormzjl.icheme.science.solute;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * The speciation function (batch 2026-11-16-solute-reaction-system, plan 7.4, WP4b-1) on the bundled ionisation records,
 * against the reference script of the laws audit (tmp/laws-audit/speciation.mjs): the acid's activity and own pressure, the
 * plan's pH table, the column top water of audit F5, the constants away from 25 C, and the limits.
 */
final class SpeciationTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final Reaction.Ionisation ACID = law("hydrogen_chloride_ionisation"), BASE = law("ammonia_ionisation"), WATER = law("water_ionisation");
    private static final double ATM = Speciation.ATMOSPHERE;
    /** The molecular acid's fugacity per mole in 1 kg of water at the pair's 0.1 atm (mole-fraction basis), Pa/mol; ammonia's at its solubility. */
    private static final double F_ACID = .1 * ATM / 55.51, F_BASE = ATM / 59.8;

    private static Reaction.Ionisation law(String id) {
        return (Reaction.Ionisation) CATALOG.reaction(id).orElseThrow().law();
    }

    private static Speciation.Result water(double acid, double base, double caustic) {
        return Speciation.solve(List.of(new Speciation.Species(ACID, acid, F_ACID), new Speciation.Species(BASE, base, F_BASE)), WATER, 1, caustic, 298.15);
    }

    @Test void theAcidsActivityAndOwnPressure() {
        double[] ionic = {.003, .1, 1, 6}, gamma = {.9426, .7991, .8150, 3.2040}, pressure = {3.94e-12, 3.15e-9, 3.27e-7, 1.82e-4};
        for (int i = 0; i < ionic.length; i++) {
            double g = Speciation.gamma(.1433, ionic[i]), f = g * g * ionic[i] * ionic[i] / ACID.constant(298.15);
            System.out.printf(Locale.ROOT, "WP4B1_GAMMA I %.3f: gamma %.4f (script %.4f), own pressure %.3e atm (script %.2e)%n", ionic[i], g, gamma[i], f, pressure[i]);
            assertEquals(gamma[i], g, 1e-4, "gamma at I " + ionic[i]);
            assertEquals(pressure[i], f, .01 * pressure[i], "own pressure at " + ionic[i] + " mol/kg");
        }
        assertEquals(1, Speciation.gamma(.1433, 0));
    }

    @Test void thePlansPhTable() {
        double[][] cases = {{.00274, 0, 0, 2.56}, {.00274, .00137, 0, 2.86}, {.00274, .00274, 0, 5.90}, {.00274, .00548, 0, 9.24}, {.00274, 0, .00274, 7.00}};
        for (var c : cases) {
            var r = water(c[0], c[1], c[2]);
            System.out.printf(Locale.ROOT, "WP4B1_PH acid %.5f, ammonia %.5f, caustic %.5f: pH %.3f (plan %.2f), chloride %.4f %%, ammonium %.2f %%%n",
                    c[0], c[1], c[2], r.pH(), c[3], 100 * r.ions()[0] / c[0], c[1] > 0 ? 100 * r.ions()[1] / c[1] : 0);
            assertEquals(c[3], r.pH(), .01, "pH of acid " + c[0] + ", ammonia " + c[1] + ", caustic " + c[2]);
        }
        var r = water(.00274, .00548, 0);
        assertEquals(.503, r.ions()[1] / .00548, .001, "ammonium 50.3 % of the ammonia at pH 9.24");
    }

    @Test void theColumnTopWaterOfAuditF5() {
        // 14 mg (and 2.1 mg) of hydrogen chloride in 0.03 kg (and 0.003 kg) of water at 93 C, the pair's 0.1 atm stand-in.
        double[][] cases = {{14, .03, 1.89}, {14, .003, .90}, {2.1, .03, 2.72}, {2.1, .003, 1.72}};
        for (var c : cases) {
            double n = c[0] * 1e-3 / 36.46;
            var r = Speciation.solve(List.of(new Speciation.Species(ACID, n, .1 * ATM / (c[1] * 55.51))), WATER, c[1], 0, 366.15);
            System.out.printf(Locale.ROOT, "WP4B1_F5 %.1f mg in %.3f kg at 366.15 K: pH %.3f (script %.2f)%n", c[0], c[1], r.pH(), c[2]);
            assertEquals(c[2], r.pH(), .01, c[0] + " mg in " + c[1] + " kg");
        }
    }

    @Test void theConstantsAwayFrom25C() {
        double[] kelvin = {323.15, 373.15}, pkw = {13.24, 12.04}, pka = {8.54, 7.40};
        for (int i = 0; i < kelvin.length; i++) {
            double t = kelvin[i], kw = -Math.log10(WATER.constant(t)), solubility = 59.8 * Math.exp(4200 * (1 / t - 1 / 298.15)), ka = Math.log10(BASE.constant(t) / solubility);
            System.out.printf(Locale.ROOT, "WP4B1_T %.2f K: pKw %.3f (script %.2f), ammonium pKa %.3f (script %.2f)%n", t, kw, pkw[i], ka, pka[i]);
            assertEquals(pkw[i], kw, .01, "pKw at " + t);
            assertEquals(pka[i], ka, .01, "ammonium pKa at " + t);
        }
    }

    @Test void theLimits() {
        var none = Speciation.solve(List.of(new Speciation.Species(ACID, .001, F_ACID)), WATER, 0, 0, 298.15);
        assertTrue(Double.isNaN(none.pH()), "no free water: no pH");
        assertArrayEquals(new double[]{0}, none.ions(), "no free water: no ions");
        var neutral = Speciation.solve(List.of(), WATER, 1, 0, 298.15);
        assertEquals(-Math.log10(WATER.constant(298.15)) / 2, neutral.pH(), 1e-9, "nothing dissolved: pKw/2");
        var dissolvedNothing = water(0, 0, 0);
        assertEquals(7, dissolvedNothing.pH(), 1e-9);
        assertArrayEquals(new double[]{0, 0}, dissolvedNothing.ions());
        var caustic = Speciation.solve(List.of(), WATER, 1, .001, 298.15);
        assertEquals(11.00, caustic.pH(), .01, "0.001 mol/kg of caustic alone");
        for (double[] c : new double[][]{{.00274, 0, 0}, {.00274, .00137, 0}, {.00274, .00548, 0}, {.00274, 0, .00274}, {1, .5, 0}, {1e-9, 2, 0}}) {
            var r = water(c[0], c[1], c[2]);
            double h = Math.pow(10, -r.pH()), kw = WATER.constant(298.15), cation = r.ions()[1] + c[2], anion = r.ions()[0];
            double largest = Math.max(Math.max(h, kw / h), Math.max(cation, anion));
            assertTrue(Math.abs(h - kw / h + cation - anion) < 1e-9 * largest, "the charge balance holds at " + java.util.Arrays.toString(c));
            assertTrue(r.ions()[0] >= 0 && r.ions()[0] <= c[0] && r.ions()[1] >= 0 && r.ions()[1] <= c[1], "ions within the totals " + java.util.Arrays.toString(c));
            var again = water(c[0], c[1], c[2]);
            assertEquals(r.pH(), again.pH(), 0, "the same doubles");
            assertArrayEquals(r.ions(), again.ions(), 0);
            assertEquals(r.ionicStrength(), again.ionicStrength(), 0);
        }
    }

    // ---------------- the pH on the law's acid side (WP5) ----------------

    @Test void theAcidSidePhOfTheBriefsStocks() {
        double kw = WATER.constant(298.15);
        assertEquals(1e-14, kw, 1e-20, "water's product at 25 C");
        double hcl = .036461, perKg = 14e-6 / hcl, desalted = 2.1e-6 / hcl;
        double[][] cases = {{perKg, 0, 0, .03, 1.89}, {perKg, 0, 0, .003, .89}, {desalted, 0, 0, .03, 2.72}, {desalted, 0, 0, .003, 1.72},
                {.00274, 0, 0, 1, 2.56}, {.00274, .00137, 0, 1, 2.86}, {.00274, 0, .00274, 1, 7.00}, {.00274, .00274, 0, 1, 7.00}};
        for (var c : cases) {
            double ph = Speciation.acidSidePh(c[0], c[1], c[2], c[3], kw);
            System.out.printf(Locale.ROOT, "WP5_PH acid %.4e base %.4e caustic %.4e mol in %.3f kg: pH %.3f (brief %.2f)%n", c[0], c[1], c[2], c[3], ph, c[4]);
            assertEquals(c[4], ph, .01, "pH of acid " + c[0] + " base " + c[1] + " caustic " + c[2] + " in " + c[3] + " kg");
        }
        assertEquals(.0128, perKg / .03, 1e-4, "14 mg/kg in 3 % water");
        assertTrue(Double.isNaN(Speciation.acidSidePh(.01, 0, 0, 0, kw)), "no water: no pH");
        assertTrue(Double.isNaN(Speciation.acidSidePh(.01, 0, 0, -1, kw)));
        assertTrue(Speciation.acidSidePh(.001, 0, .002, 1, kw) > 7, "excess caustic: above 7");
        assertEquals(11, Speciation.acidSidePh(0, 0, .001, 1, kw), .01, "1e-3 mol/kg of caustic alone: pH 11");
        assertEquals(Speciation.acidSidePh(0, 0, 0, 1, kw), Speciation.acidSidePh(-.01, -.01, 0, 1, kw), "a debt counts as 0");
    }
}
