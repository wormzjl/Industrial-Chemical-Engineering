package com.wormzjl.icheme.science.material;

import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

/** Equilibrium constants from the records' thermochemistry (CK-0 of batch 2026-11-16-solute-reaction-system). */
class ReactionEquilibriumTest {
    private static IdealGasThermo s(String id) { return IdealGasThermoTest.species(id); }
    private static double k(double kelvin, Object... pairs) {
        var species = new ArrayList<IdealGasThermo>(); var nu = new double[pairs.length / 2];
        for (int i = 0; i < pairs.length; i += 2) { species.add(s((String) pairs[i])); nu[i / 2] = ((Number) pairs[i + 1]).doubleValue(); }
        return Math.exp(ReactionEquilibrium.lnK(species, nu, kelvin));
    }
    private static final Object[] SHIFT = {"CarbonMonoxide", -1, "Water", -1, "CarbonDioxide", 1, "Hydrogen", 1};

    @Test void theGasificationConstantsAt1000K() {
        double steam = k(1000, "icheme:coke", -1, "Water", -1, "CarbonMonoxide", 1, "Hydrogen", 1);
        double boudouard = k(1000, "icheme:coke", -1, "CarbonDioxide", -1, "CarbonMonoxide", 2);
        double methanation = k(1000, "icheme:coke", -1, "Hydrogen", -2, "Methane", 1);
        System.out.printf(Locale.ROOT, "CK0_K1000 steam %.4f, Boudouard %.4f, methanation %.5f%n", steam, boudouard, methanation);
        assertEquals(2.52, steam, .05 * 2.52); assertEquals(1.76, boudouard, .05 * 1.76); assertEquals(.096, methanation, .05 * .096);
    }

    @Test void theShiftConstantIsOneNear1100K() {
        double lo = 800, hi = 1400;
        assertTrue(k(lo, SHIFT) > 1 && k(hi, SHIFT) < 1);
        for (int i = 0; i < 60; i++) { double m = (lo + hi) / 2; if (k(m, SHIFT) > 1) lo = m; else hi = m; }
        System.out.printf(Locale.ROOT, "CK0_SHIFT K = 1 at %.2f K%n", lo);
        assertTrue(lo > 1080 && lo < 1110, "K = 1 at " + lo + " K");
    }

    @Test void theReverseReactionHasTheReciprocalConstant() {
        double forward = k(1500, SHIFT), reverse = k(1500, "CarbonMonoxide", 1, "Water", 1, "CarbonDioxide", -1, "Hydrogen", -1);
        assertEquals(1, forward * reverse, 1e-12);
        assertThrows(IllegalArgumentException.class, () -> ReactionEquilibrium.lnK(List.of(s("Hydrogen")), new double[]{1, 2}, 1000));
    }
}
