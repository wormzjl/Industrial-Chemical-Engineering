package com.wormzjl.icheme.science.reaction;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * The salt's pure law (batch 2026-11-16-solute-reaction-system, plan 7.5, WP4d-1): ammonium chloride's deposition
 * temperatures of a crude overhead and a hydrotreater effluent, and the gas each pressure gives to the salt above K.
 */
class SaltEquilibriumTest {
    private static final Reaction.Equilibrium LAW = (Reaction.Equilibrium) MaterialCatalog.bundled().reaction("ammonium_chloride").orElseThrow().law();

    @Test void theTwoDepositionTemperaturesOfThePlansTable() {
        // A crude overhead at 1.5 bar, 50 ppm of hydrogen chloride and 100 ppm of ammonia; a hydrotreater effluent at 60 bar, 2 ppm and 0.2 %.
        double overhead = SaltEquilibrium.depositionKelvin(1.5 * 50e-6, 1.5 * 100e-6, LAW), effluent = SaltEquilibrium.depositionKelvin(60 * 2e-6, 60 * 2e-3, LAW);
        System.out.printf(Locale.ROOT, "WP4D1_DEPOSITION overhead %.3f K (%.2e bar2), effluent %.3f K (%.2e bar2)%n", overhead, 1.5 * 50e-6 * 1.5 * 100e-6, effluent, 60 * 2e-6 * 60 * 2e-3);
        assertEquals(403.0, overhead, .2);
        assertEquals(466.4, effluent, .2);
        assertEquals(1.5 * 50e-6 * 1.5 * 100e-6, LAW.constant(overhead), 1e-12 * LAW.constant(overhead), "the product is K there");
    }

    @Test void whatReactsLeavesTheProductAtK() {
        double k = LAW.constant(380);
        for (double[] p : new double[][]{{1e-4, 2e-4}, {3e-4, 3e-4}, {5e-3, 1e-4}, {2e-4, 7e-4}}) {
            double delta = SaltEquilibrium.reacted(p[0], p[1], k);
            assertTrue(delta > 0 && delta <= Math.min(p[0], p[1]));
            assertEquals(k, (p[0] - delta) * (p[1] - delta), 1e-12 * k, "pa " + p[0] + ", pb " + p[1]);
        }
    }

    @Test void nothingReactsAtOrBelowK() {
        double k = 1e-8;
        assertEquals(0, SaltEquilibrium.reacted(1e-4, 1e-4, k), "at K");
        assertEquals(0, SaltEquilibrium.reacted(1e-5, 1e-4, k));
        assertEquals(0, SaltEquilibrium.reacted(0, 1, k));
    }

    @Test void equalPressuresGiveThePressureLessTheRootOfK() {
        double k = 1e-8, p = 3e-4;
        assertEquals(p - Math.sqrt(k), SaltEquilibrium.reacted(p, p, k), 1e-12 * p);
    }

    @Test void oneGasInGreatExcessGivesTheSmallerLessKOverTheLarger() {
        double k = 1e-8, small = 1e-4;
        double previous = Double.NaN;
        for (double large : new double[]{1e-1, 1, 10}) {
            double delta = SaltEquilibrium.reacted(small, large, k), limit = small - k / large, error = Math.abs(delta - limit) / limit;
            // The next term of the expansion is K small / large^2: the error falls as 1 / large^2.
            assertTrue(error <= 2 * k / (large * large), "large " + large + ": " + delta + " against " + limit + ", error " + error);
            if (!Double.isNaN(previous)) assertTrue(error <= previous, "it tends to the limit");
            previous = error;
        }
    }
}
