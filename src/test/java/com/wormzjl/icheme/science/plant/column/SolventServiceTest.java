package com.wormzjl.icheme.science.plant.column;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Amine solvent between the network's true compounds and a column's apparent ones (package C6 of batch 2026-12-25-amine-absorption). */
class SolventServiceTest {
    private static final List<String> AXIS = List.of("Methane", "CarbonDioxide", "HydrogenSulfide", "Monoethanolamine", "MonoethanolamineCarbonDioxide",
            "MonoethanolamineHydrogenSulfide", "Diethanolamine", "Water");
    private static final int CO2 = 1, H2S = 2, AMINE = 3, AMINE_CO2 = 4, AMINE_H2S = 5;

    @Test
    void theApparentAndTheTrueAmountsHoldTheSameAmineGasAndMass() {
        var service = new SolventService("Monoethanolamine", AXIS);
        var whole = FluidThermodynamics.forNetwork(MaterialCatalog.bundled(), "icheme:refinery");
        double[] weights = AXIS.stream().mapToDouble(id -> whole.molecularWeight(whole.components().indexOf(id))).toArray();
        var random = new Random(20261225);
        for (int n = 0; n < 200; n++) {
            double amine = 100 + 50 * random.nextDouble();
            double[] apparent = {random.nextDouble(), amine * random.nextDouble() * .5, amine * random.nextDouble() * .4, amine, 0, 0, 0, 1000};
            double[] moles = service.network(apparent, 300 + 100 * random.nextDouble(), .05 * random.nextDouble());
            for (double v : moles) assertTrue(v >= 0);
            assertTrue(moles[AMINE_CO2] > 0 && moles[AMINE_H2S] > 0, "the amine binds both gases");
            double[] back = service.apparent(moles);
            double mass = 0, was = 0;
            for (int c = 0; c < apparent.length; c++) {
                assertEquals(apparent[c], back[c], 1e-12 * Math.max(1, apparent[c]), AXIS.get(c));
                mass += moles[c] * weights[c];
                was += apparent[c] * weights[c];
            }
            assertEquals(was, mass, 1e-12 * was, "the bound compounds weigh what their parts do");
        }
    }

    @Test
    void theBoundGasNeverExceedsTheAmine() {
        var service = new SolventService("Monoethanolamine", AXIS);
        double[] moles = {0, 90, 60, 100, 0, 0, 0, 1000};
        service.bind(moles, 1, 1);
        assertEquals(0, moles[AMINE], 1e-12);
        assertEquals(60, moles[AMINE_CO2], 1e-9);
        assertEquals(40, moles[AMINE_H2S], 1e-9);
        assertEquals(30, moles[CO2], 1e-9);
        assertEquals(20, moles[H2S], 1e-9);
    }

    @Test
    void aFeedThatIsNoSolventIsRefusedInWords() {
        assertEquals("Monoethanolamine", SolventService.amineOf(AXIS, new double[] {0, 0, 0, 20, 80, 0, .05, 1000}));
        assertRefused("holds no amine", new double[] {10, 0, 0, 0, 0, 0, 0, 1000});
        assertRefused("holds no water", new double[] {0, 0, 0, 10, 0, 0, 0, 0});
        assertRefused("holds no water", new double[] {0, 0, 0, 10, 0, 0, 0, .005});
        assertRefused("two amines, Monoethanolamine and Diethanolamine", new double[] {0, 0, 0, 20, 80, 0, .2, 1000});
    }

    /** A column in hydrocarbon service says so where its feed holds a solvent, free or bound. */
    @Test
    void aHydrocarbonColumnKnowsAFeedOfAmine() {
        assertTrue(SolventService.holdsAmine(AXIS, new double[] {0, 0, 0, 1, 1, 0, 0, 900}));
        assertFalse(SolventService.holdsAmine(AXIS, new double[] {900, 0, 0, .3, .3, 0, 0, 1}));
    }

    private static void assertRefused(String text, double[] feed) {
        var refused = assertThrows(IllegalArgumentException.class, () -> SolventService.amineOf(AXIS, feed));
        assertTrue(refused.getMessage().contains(text), refused::getMessage);
    }
}
