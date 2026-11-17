package com.wormzjl.icheme.science.fluid.transport;

import com.wormzjl.icheme.science.material.LiquidParticles;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The particle factor of batch 2026-11-16-solute-reaction-system, WP5v (form A): Mooney's law against the papers' stated
 * points, the default band, its antisymmetry and its cap; the bundled record.
 */
class ParticleViscosityTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final LiquidParticles LAW = CATALOG.packages().keySet().stream().sorted().map(CATALOG::liquidParticles)
            .filter(java.util.Objects::nonNull).findFirst().orElseThrow();
    private static final ParticleViscosity FACTOR = new ParticleViscosity(LAW);

    @Test void theBundledRecordHoldsTheBriefsConstants() {
        assertEquals(new LiquidParticles(List.of("asphaltenes", "asphaltene_cores"), 2.5, 15.01, 293.15, 100.4, .668, 1175, .3, 1e-4, "luo-gu-mooney-excess-r1"), LAW);
    }

    @Test void mooneyMeetsLuoAndGusStatedPoints() {
        // Luo and Gu 2007: 5.08 and 13.50 vol% at 20 C read 2.6 and 20.8, at 60 C 1.9 and 7.8; the law gives 2.62, 19.4, 2.00, 8.40.
        assertEquals(2.62, Math.exp(FACTOR.mooney(.0508, 293.15)), .01);
        assertEquals(19.4, Math.exp(FACTOR.mooney(.1350, 293.15)), .1);
        assertEquals(2.00, Math.exp(FACTOR.mooney(.0508, 333.15)), .01);
        assertEquals(8.40, Math.exp(FACTOR.mooney(.1350, 333.15)), .05);
        assertEquals(2.6, Math.exp(FACTOR.mooney(.0508, 293.15)), .05 * 2.6, "the paper's 2.6 within 5 %");
        assertEquals(20.8, Math.exp(FACTOR.mooney(.1350, 293.15)), .1 * 20.8, "the paper's 20.8 within 10 %");
    }

    @Test void mooneyMeetsStormsRowAt93C() {
        // Storm, Barresi and Sheu 1995, Table 1 at 93 C: 0.098 reads 3.1, 0.178 reads 9.9; the law gives 3.07 and 10.7.
        assertEquals(3.07, Math.exp(FACTOR.mooney(.098, 366.15)), .01);
        assertEquals(10.7, Math.exp(FACTOR.mooney(.178, 366.15)), .05);
        assertEquals(9.9, Math.exp(FACTOR.mooney(.178, 366.15)), .11 * 9.9, "within the audit's 11 %");
    }

    @Test void theDefaultBandIsExactlyTheDefault() {
        assertEquals(0, FACTOR.lnFactor(.04, .04, 870, 288.15));
        assertEquals(0, FACTOR.lnFactor(.04 * (1 + 1e-4), .04, 870, 288.15), "the band's edge");
        assertEquals(0, FACTOR.lnFactor(.04 * (1 - .99e-4), .04, 870, 288.15));
        assertNotEquals(0, FACTOR.lnFactor(.04 * (1 + 2e-4), .04, 870, 288.15), "just outside it");
        assertEquals(0, FACTOR.lnFactor(0, 0, 870, 288.15), "a liquid of no particles and no default");
    }

    @Test void theFactorIsAntisymmetricAndCapped() {
        for (double t : new double[]{288.15, 393.15, 623.15}) {
            double up = FACTOR.lnFactor(.13, .109, 950, t), down = FACTOR.lnFactor(.109, .13, 950, t);
            assertEquals(-up, down, 1e-15, "exchange of the two shares at " + t);
            assertTrue(up > 0);
        }
        double cap = FACTOR.mooney(.3, 288.15);
        assertEquals(cap, FACTOR.mooney(.6, 288.15), "phi above 0.30 reads 0.30");
        assertEquals(cap - FACTOR.mooney(.1 * 950 / 1175, 288.15), FACTOR.lnFactor(1, .1, 950, 288.15), 1e-12, "a share past the cap");
        assertEquals(0, FACTOR.mooney(0, 288.15));
    }
}
