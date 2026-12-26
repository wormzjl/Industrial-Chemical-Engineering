package com.wormzjl.icheme.science.solute;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * The pH the walls, the readings and the soil read (batch 2026-11-16-solute-reaction-system, WP5): a strong acid, a base and caustic netted, with the
 * water's hardness. What a water really holds is the water chemistry's ({@code AqueousLawTest}).
 */
final class SpeciationTest {
    // ---------------- the pH on the law's acid side (WP5) ----------------

    @Test void theAcidSidePhOfTheBriefsStocks() {
        double kw = Speciation.waterProduct(298.15);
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

    // ---------------- the closed bicarbonate law (batch 2026-12-04-steam-generation, plan 3.1a) ----------------

    /** Hardness {@code mg} per kg of water as bicarbonate alkalinity, eq per kg: 2 per mole of calcium carbonate. */
    private static double alkalinity(double mg) {
        return Speciation.ALKALINITY_PER_HARDNESS * mg * 1e-6 / .10009;
    }

    /**
     * Plan 3.1a's table, against its reference script (steam-research calc/ph2.py: PHREEQC's analytic K1 and K2, the mod's
     * one-slope Kw): 110, 3000 and 1 mg/kg of hardness read 8.32, 8.34 and 7.80 at 25 C; 110 mg/kg 7.99 at 80 C and 7.45 at
     * 180 C; with 110 mg/kg, 50 and 100 mg/kg of hydrogen chloride read 6.13 and 3.26, 10 mg/kg of sodium hydroxide 9.39.
     */
    @Test void theClosedBicarbonateLawReadsThePlansTable() {
        assertEquals(6.3519, -Math.log10(Speciation.carbonicK1(298.15)), 1e-4, "pK1 at 25 C");
        assertEquals(10.3289, -Math.log10(Speciation.carbonicK2(298.15)), 1e-4, "pK2 at 25 C");
        assertEquals(7.035, -Math.log10(Speciation.carbonicK1(453.15)), 1e-3, "pK1 at 180 C, where one slope would give 5.81");
        double[][] table = {{110, 0, 0, 298.15, 8.319904}, {3000, 0, 0, 298.15, 8.339574}, {1, 0, 0, 298.15, 7.804293}, {110, 0, 0, 353.15, 7.987539},
                {110, 0, 0, 453.15, 7.445245}, {110, 50e-6 / .036461, 0, 298.15, 6.132604}, {110, 100e-6 / .036461, 0, 298.15, 3.262471},
                {110, 0, 10e-6 / .039997, 298.15, 9.391039}};
        for (var c : table) {
            double ph = Speciation.acidSidePh(c[1], 0, c[2], alkalinity(c[0]), 1, Speciation.waterProduct(c[3]), c[3]);
            System.out.printf(Locale.ROOT, "WP1_PH hardness %.0f mg/kg acid %.3e caustic %.3e mol at %.2f K: pH %.4f (script %.4f)%n", c[0], c[1], c[2], c[3], ph, c[4]);
            assertEquals(c[4], ph, 1e-4, "hardness " + c[0] + " acid " + c[1] + " caustic " + c[2] + " at " + c[3]);
        }
        // The ammonia nets against the acid before the carbonate, as today: 100 mg/kg of hydrogen chloride with half its moles of
        // ammonia reads as 50 mg/kg of hydrogen chloride alone.
        double acid = 100e-6 / .036461;
        assertEquals(Speciation.acidSidePh(acid / 2, 0, 0, alkalinity(110), 1, 1e-14, 298.15), Speciation.acidSidePh(acid, acid / 2, 0, alkalinity(110), 1, 1e-14, 298.15), 1e-12);
        // Per kg of water: twice the water and twice every amount read the same.
        assertEquals(Speciation.acidSidePh(acid, 0, 0, alkalinity(110), 1, 1e-14, 298.15), Speciation.acidSidePh(2 * acid, 0, 0, 2 * alkalinity(110), 2, 1e-14, 298.15), 1e-9);
        assertTrue(Double.isNaN(Speciation.acidSidePh(0, 0, 0, alkalinity(110), 1, 1e-14, Double.NaN)), "a hard water without its temperature: no pH");
        assertTrue(Double.isNaN(Speciation.acidSidePh(0, 0, 0, alkalinity(110), 0, 1e-14, 298.15)), "no water: no pH");
    }

    /** Zero alkalinity keeps today's closed form bit for bit, at every temperature and whatever the temperature argument holds. */
    @Test void zeroAlkalinityIsTodaysLawBitForBit() {
        double[][] stocks = {{.00274, 0, 0, 1}, {.00274, .00137, 0, 1}, {.00274, 0, .00274, 1}, {0, 0, .001, 1}, {0, 0, 0, 1}, {14e-6 / .036461, 0, 0, .03}, {-.01, -.01, 0, 1}, {.01, 0, 0, 0}};
        for (double kelvin : new double[]{298.15, 353.15, 453.15})
            for (var s : stocks) {
                double kw = Speciation.waterProduct(kelvin), today = Speciation.acidSidePh(s[0], s[1], s[2], s[3], kw);
                for (double alkalinity : new double[]{0, -1, Double.NaN})
                    for (double t : new double[]{kelvin, Double.NaN})
                        assertEquals(Double.doubleToRawLongBits(today), Double.doubleToRawLongBits(Speciation.acidSidePh(s[0], s[1], s[2], alkalinity, s[3], kw, t)),
                                "alkalinity " + alkalinity + " at " + t + ": today's bits");
            }
    }

    /** Batch 2026-12-04-steam-generation, Q7 B: the strong acid after the caustic and the base, acidSidePh's netting. */
    @Test
    void theNetStrongAcidIsTheAcidLessTheCausticThenTheBase() {
        assertEquals(.3, Speciation.netStrongAcid(1, .5, .2), 1e-15, "1 less 0.2 of caustic less 0.5 of base");
        assertEquals(0, Speciation.netStrongAcid(1, 2, 0), 0, "the base takes it all");
        assertEquals(0, Speciation.netStrongAcid(1, 0, 3), 0, "the caustic takes it all");
        assertEquals(0, Speciation.netStrongAcid(0, 0, 0), 0, "neutral");
        assertEquals(1, Speciation.netStrongAcid(1, -1, Double.NaN), 0, "a debt and NaN count as 0");
    }
}
