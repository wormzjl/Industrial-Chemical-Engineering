package com.wormzjl.icheme.science.thermo.phase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.material.DerivedPairs;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The dry end of an amine solution (batch 2026-12-25-amine-absorption, H1): steam with a trace of an involatile compound that takes
 * up water leaves a little strong solution. The reseeded slot of that liquid was lost to the substitution at every start and the flash
 * refused the feed; it now starts by descent ({@link ThreeSlotFlash}).
 */
class DryEndTest {
    private static final String PACKAGE = "icheme:refinery", WATER = "Water";

    private static final class Mixture {
        final FluidTpEquilibrium engine;
        final PengRobinsonKernel kernel;
        final List<String> basis;

        Mixture(String... compounds) {
            var catalog = MaterialCatalog.bundled().restrict(PACKAGE, List.of(compounds)).withWater(PACKAGE);
            engine = PackageBinding.derivedEquilibrium(catalog, PACKAGE);
            basis = engine.contract().components();
            kernel = DerivedPairs.derive(catalog, PACKAGE, basis).kernel(1.0, 3000.0, 1.0e-6, 1.0e9);
        }

        double[] feed(Object... pairs) {
            double[] n = new double[basis.size()];
            for (int k = 0; k < pairs.length; k += 2) n[basis.indexOf((String) pairs[k])] = ((Number) pairs[k + 1]).doubleValue();
            return n;
        }

        /** The answer of the feed, its compounds conserved and each one's fugacity equal in every phase. */
        List<PhaseAmounts> settled(double celsius, double bar, double[] feed) {
            double t = celsius + 273.15, p = bar * 1e5;
            var result = engine.tp(EquilibriumRequest.tp(t, p, basis, feed, PhaseCompetition.FLUID_ONLY));
            assertTrue(result.converged(), result.detail());
            var phases = result.phases();
            for (int i = 0; i < feed.length; i++) {
                double sum = 0, first = Double.NaN;
                for (var q : phases) sum += q.amount(i);
                assertEquals(feed[i], sum, 1e-14 * feed[i], basis.get(i) + " is conserved");
                if (feed[i] == 0) continue;
                for (var q : phases) {
                    double f = Math.log(q.amount(i) / q.total()) + logPhi(t, p, q)[i];
                    if (Double.isNaN(first)) first = f;
                    assertEquals(first, f, 1e-9, basis.get(i) + "'s fugacity in " + q.kind());
                }
            }
            return phases;
        }

        private double[] logPhi(double t, double p, PhaseAmounts q) {
            double[] x = new double[basis.size()];
            for (int i = 0; i < x.length; i++) x[i] = q.amount(i) / q.total();
            var out = kernel.newEvaluation();
            kernel.evaluate(t, p, x, q.kind() == PhaseKind.LIQUID ? Root.LIQUID : Root.VAPOR, kernel.newWorkspace(), out);
            return out.logFugacityCoefficients();
        }

        double water(PhaseAmounts q) { return q.amount(basis.indexOf(WATER)) / q.total(); }
    }

    /** One vapour and one liquid; the liquid. */
    private static PhaseAmounts liquidUnderSteam(List<PhaseAmounts> phases) {
        assertEquals(2, phases.size(), phases.toString());
        assertEquals(1, phases.stream().filter(q -> q.kind() == PhaseKind.VAPOR).count(), phases.toString());
        return phases.stream().filter(q -> q.kind() == PhaseKind.LIQUID).findFirst().orElseThrow();
    }

    /** 1e-6 of the compound in steam at 110 C and 1 bar: the kernel's water balance puts 87 % of water in MEA's liquid, 8e-6 of the feed. */
    @Test void steamWithATraceOfBoundGasLeavesAStrongSolution() {
        var m = new Mixture("MonoethanolamineCarbonDioxide");
        var liquid = liquidUnderSteam(m.settled(110, 1, m.feed(WATER, 1, "MonoethanolamineCarbonDioxide", 1e-6)));
        assertTrue(m.water(liquid) > 0.87 && m.water(liquid) < 0.88, "water in the liquid " + m.water(liquid));
        assertEquals(1e-6 / (1 - m.water(liquid)), liquid.total(), 1e-8, "all of the compound is in it");
        for (String amine : List.of("Diethanolamine", "Methyldiethanolamine")) {
            var other = new Mixture(amine + "CarbonDioxide");
            double water = other.water(liquidUnderSteam(other.settled(104, 1, other.feed(WATER, 1, amine + "CarbonDioxide", 1e-6))));
            assertTrue(water > 0.75 && water < 0.98, amine + ": water in the liquid " + water);
        }
    }

    /** A phase of 1e-11 of the feed: near the answer its Newton steps lower the Gibbs energy by less than the sum rounds. */
    @Test void aPhaseBelowTheGibbsSumsRoundingSettles() {
        var m = new Mixture("MonoethanolamineCarbonDioxide");
        for (double celsius = 104; celsius <= 109; celsius += 0.5) {
            var liquid = liquidUnderSteam(m.settled(celsius, 1, m.feed(WATER, 1, "MonoethanolamineCarbonDioxide", 1e-10)));
            assertTrue(liquid.total() < 1e-8, "a trace of liquid at " + celsius + " C: " + liquid.total());
        }
    }

    /** Oil and steam already stand there: the new slot took the steam's place, and the phases were still two. */
    @Test void aThirdPhaseStartsBesideOilAndSteam() {
        var m = new Mixture("crude_pc06", "MonoethanolamineCarbonDioxide");
        for (double[] state : new double[][] {{120, 1.5, 1e-4}, {130, 2.5, 1e-5}}) {
            var phases = m.settled(state[0], state[1], m.feed("crude_pc06", 1, WATER, 0.05, "MonoethanolamineCarbonDioxide", state[2]));
            assertEquals(3, phases.size(), phases.toString());
            assertEquals(1, phases.stream().filter(q -> q.kind() != PhaseKind.VAPOR && m.water(q) > 0.5).count(), "one of them the solution: " + phases);
        }
    }
}
