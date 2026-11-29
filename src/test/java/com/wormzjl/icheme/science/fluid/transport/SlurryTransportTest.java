package com.wormzjl.icheme.science.fluid.transport;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SlurryTransportTest {
    @Test void noSolidsRetainsTheExactCarrierAndPackingIsNotAFlowingState() {
        double water = 0.001;
        assertEquals(water, SlurryTransport.effectiveViscosity(water, 0));
        double previous = water;
        for (double fraction : new double[]{0.01, 0.1, 0.3, 0.5, 0.6}) {
            double next = SlurryTransport.effectiveViscosity(water, fraction);
            assertTrue(next > previous);
            previous = next;
        }
        assertEquals(0.205, previous, 0.005);
        assertThrows(IllegalArgumentException.class, () -> SlurryTransport.effectiveViscosity(water, 0.62));
        assertThrows(IllegalArgumentException.class, () -> SlurryTransport.effectiveViscosity(water, 0.7));
    }

    @Test void demoParticleSpeedsMatchTheReviewedPhysicalMagnitudes() {
        // Independent rounded reference values recorded in the plan review, water at 1 mPa.s.
        assertEquals(0.0073, SlurryTransport.settlingSpeed(100e-6, 2500, 1000, 0.001), 0.0001);
        assertEquals(0.174, SlurryTransport.settlingSpeed(1e-3, 2500, 1000, 0.001), 0.001);
        assertEquals(0.073, SlurryTransport.depositionVelocity(100e-6, 2500, 1000, 0.001, 10), 0.001);
        assertTrue(SlurryTransport.settlingSpeed(100e-6, 2500, 1000, 0.01)
                < SlurryTransport.settlingSpeed(100e-6, 2500, 1000, 0.001));
    }

    @Test void NeutralAndBuoyantParticlesFollowTheDeclaredContrastRule() {
        assertEquals(0, SlurryTransport.settlingSpeed(100e-6, 1000, 1000, 0.001));
        assertEquals(SlurryTransport.settlingSpeed(100e-6, 500, 1000, 0.001),
                SlurryTransport.settlingSpeed(100e-6, 1500, 1000, 0.001));
    }

    @Test void BulkSolidMarkerNeverBecomesAZeroSettlingSpeedParticle() {
        assertThrows(IllegalArgumentException.class, () -> SlurryTransport.settlingSpeed(0, 2500, 1000, 0.001));
        assertFalse(SlurryTransport.immobile(99, 100));
        assertFalse(SlurryTransport.immobile(100, 100));
        assertTrue(SlurryTransport.immobile(Math.nextUp(100.0), 100));
        // Slurry thickening can cross 100 Pa.s without reclassifying the carrier itself.
        assertTrue(SlurryTransport.effectiveViscosity(1, 0.6) > 100);
        assertFalse(SlurryTransport.immobile(1, 100));
    }

    /** A solid lays a bed where its share of a line's liquid and solids times its deposition velocity reaches 1e-4 m/s
     * (owner 2026-11-28), the bound included; so a solid that settles slower rides at a higher share. */
    @Test void aSolidLaysABedWhereItsShareTimesItsDepositionVelocityReachesTheBedFlux() {
        assertTrue(SlurryTransport.deposits(1e-4, 1, 1));
        assertFalse(SlurryTransport.deposits(Math.nextDown(1e-4), 1, 1));
        assertTrue(SlurryTransport.deposits(.01, 1, .01), "1 % at 10 mm/s");
        assertFalse(SlurryTransport.deposits(.01, 1, Math.nextDown(.01)));
        assertFalse(SlurryTransport.deposits(.3, 1, 0), "a solid that settles at no speed");
        assertFalse(SlurryTransport.deposits(0, 0, 1), "nothing carried");
        // The least share that lays a bed: sand in water 0.7 % at 40 µm and 11 % at 10 µm; 50 µm coke in a 5 mPa.s crude 10 %.
        assertEquals(.0072, SlurryTransport.BED_FLUX / SlurryTransport.depositionVelocity(40e-6, 2650, 998, .001, 10), .0002);
        assertEquals(.112, SlurryTransport.BED_FLUX / SlurryTransport.depositionVelocity(10e-6, 2650, 998, .001, 10), .002);
        assertEquals(.105, SlurryTransport.BED_FLUX / SlurryTransport.depositionVelocity(50e-6, 1200, 850, .005, 10), .002);
    }

    /** The deposition velocity's limit at no viscosity bounds it at every viscosity and reaches it as the viscosity goes. */
    @Test void theDepositionVelocitysLimitBoundsItFromAbove() {
        for (double d : new double[]{5e-6, 50e-6, 500e-6, 5e-3}) for (double mu : new double[]{1e-4, 1e-3, 1e-1}) {
            assertTrue(SlurryTransport.depositionVelocityLimit(d, 2500, 1000, 10) > SlurryTransport.depositionVelocity(d, 2500, 1000, mu, 10), d + " m, " + mu + " Pa.s");
        }
        assertEquals(SlurryTransport.depositionVelocityLimit(5e-3, 2500, 1000, 10), SlurryTransport.depositionVelocity(5e-3, 2500, 1000, 1e-9, 10), 1e-3);
        assertEquals(0, SlurryTransport.depositionVelocityLimit(1e-4, 1000, 1000, 10));
        assertEquals(SlurryTransport.depositionVelocityLimit(1e-4, 500, 1000, 10), SlurryTransport.depositionVelocityLimit(1e-4, 1500, 1000, 10));
    }

    @Test void TraceCutoffIsStrictAndCanBeDisabledWithoutTreatingZeroAsPresent() {
        assertFalse(SlurryTransport.activeForBlockage(0, 1, 0));
        assertFalse(SlurryTransport.activeForBlockage(Math.nextDown(1e-8), 1, 1e-8));
        assertTrue(SlurryTransport.activeForBlockage(1e-8, 1, 1e-8));
        assertTrue(SlurryTransport.activeForBlockage(1e-20, 1, 0));
        assertFalse(SlurryTransport.activeForBlockage(1e-8, 2, 1e-8));
    }

    @Test void InvalidTransportInputsNeverCreateUsableProperties() {
        for (double invalid : new double[]{-1, 0, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> SlurryTransport.settlingSpeed(1e-4, invalid, 1000, 0.001));
            assertThrows(IllegalArgumentException.class, () -> SlurryTransport.effectiveViscosity(invalid, 0.1));
            assertThrows(IllegalArgumentException.class, () -> SlurryTransport.immobile(1, invalid));
        }
        assertThrows(IllegalArgumentException.class, () -> SlurryTransport.activeForBlockage(2, 1, 1e-8));
        assertThrows(IllegalArgumentException.class, () -> SlurryTransport.activeForBlockage(1, 1, Double.NaN));
    }
}