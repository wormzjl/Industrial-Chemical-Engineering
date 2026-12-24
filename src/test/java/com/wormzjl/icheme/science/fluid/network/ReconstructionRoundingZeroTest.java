package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

/**
 * The transport reconstruction reads the solve's rounding of a zero as zero (batch 2026-11-30-trace-floor, WP2). Coking
 * random seed 441, island 31 from tick 6,028 (REMAINING_HOLDS_REVIEW.md): junction id 3 held none of component 20, no flow of
 * it reached the junction (through-flow 9.6e-21 kg/s), and the solve stated its end fraction as -3.5e-150 at a 4 s step and
 * -6.0e-172 at 7.6e-6 s; the reconstruction refused all 20 attempts. The traced state is not kept as literals (the probe
 * printed that junction's fractions and flows, not its neighbours' states), so this test covers the reading on the traced
 * values. A fraction below the bound is not built by a graph: the reconstruction's matrix is diagonally dominant, so its
 * exact solution is never negative, and only rounding gives one. Roundings of -6.6e-24 to -2.6e-23 were met later, beside a
 * largest fraction of 6e-7 to 8e-7 (batch 2026-12-23-test-world-hydroprocessing, fault 97).
 */
class ReconstructionRoundingZeroTest {
    @Test void theTracedRoundingNegativesAreReadAsZero() {
        double[] w={-3.5e-150,-6.0e-172,-Double.MIN_VALUE,-PassiveIntervalSolver.TRACE_FLUSH_FRACTION};
        ConservativeTransport.readRoundingZeros(w);
        for(double v:w)assertEquals(0,Double.compare(v,0.0),"a rounding of zero reads as +0: "+v);
    }
    @Test void aFractionFurtherBelowZeroOrNotFiniteIsLeftForTheBookingsToRefuse() {
        double below=-Math.nextUp(PassiveIntervalSolver.TRACE_FLUSH_FRACTION);
        double[] w={-1e-20,below,Double.NaN,Double.NEGATIVE_INFINITY};
        ConservativeTransport.readRoundingZeros(w);
        assertEquals(-1e-20,w[0]);
        assertEquals(below,w[1]);
        assertTrue(Double.isNaN(w[2]));
        assertEquals(Double.NEGATIVE_INFINITY,w[3]);
    }
    @Test void zeroAndPositiveFractionsAreUnchangedToTheBit() {
        double[] w={0,8.4341e-3,1e-300,Double.MIN_VALUE,1};
        double[] before=w.clone();
        ConservativeTransport.readRoundingZeros(w);
        assertArrayEquals(before,w);
    }
    @Test void theLastDigitOfTheComponentsLargestFractionIsAZero() {
        // U-500's reactor network, methane: drum 185 holds none of it, the first reactor's loop 8.3e-7.
        double[] w={8.3040038797123e-7,-6.617444900424222e-24,-2.6469779601696886e-23,0,4.1e-9};
        ConservativeTransport.readRoundingZeros(w);
        assertArrayEquals(new double[]{8.3040038797123e-7,0,0,0,4.1e-9},w);
        double[] real={6.0e-7,-Math.nextUp(Math.ulp(6.0e-7)),Double.POSITIVE_INFINITY};
        double[] before=real.clone();
        ConservativeTransport.readRoundingZeros(real);
        assertArrayEquals(before,real,"further below zero than a rounding");
    }
    @Test void theBoundIsTheFlushFraction() {
        assertEquals(1e-24,PassiveIntervalSolver.TRACE_FLUSH_FRACTION);
    }
}
