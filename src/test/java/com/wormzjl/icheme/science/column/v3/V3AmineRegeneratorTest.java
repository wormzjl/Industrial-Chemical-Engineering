package com.wormzjl.icheme.science.column.v3;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/**
 * The amine regenerator on its cold start (package C4 of batch 2026-12-25-amine-absorption, the plan's check M5): 30 kg/s of
 * loaded solvent at 100 °C onto tray 3, the top at 2.0 bar, a condenser at 50 °C, all liquid returned.
 */
class V3AmineRegeneratorTest {
    private static final int WATER = 0, AMINE = 1, CARBON_DIOXIDE = 2, HYDROGEN_SULFIDE = 3;

    private record Solved(V3ColumnInput input, V3ColumnResult result, V3NeuralSeed profile, String path, int iterations) {
        V3ColumnStreamProperties stream(String id) {
            return result.streams().stream().filter(stream -> stream.streamId().equals(id)).findFirst().orElseThrow();
        }

        double loading(int gas) {
            var bottoms = stream("bottoms_liquid").moleFractions();
            return bottoms.get(gas).moleFraction() / bottoms.get(AMINE).moleFraction();
        }
    }

    /**
     * MEA of 30 wt% at loading 0.45 on 16 trays. The plan's estimate: a lean loading of about 0.25, 0.20 and 0.15 at 6, 7.5 and
     * 9 MW. Calculated: 0.232, 0.162 and 0.102, leaner than the estimate by up to 0.05.
     */
    @Test
    void aLoadedSolventIsStrippedLeanerWithMoreDuty() {
        double[] megawatts = {6, 7.5, 9}, calculated = {0.232, 0.162, 0.102};
        for (int d = 0; d < megawatts.length; d++) {
            var solved = solve(V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, 0.45, 0, 373.15, 16, 3, 2e5, megawatts[d] * 1e6));
            assertCloses(solved);
            assertEquals(calculated[d], solved.loading(CARBON_DIOXIDE), 0.01, megawatts[d] + " MW");
            assertEquals(273.15 + 124, solved.stream("bottoms_liquid").temperatureKelvin(), 2.5);
            assertEquals(0.063, solved.stream("overhead_vapor").moleFractions().get(WATER).moleFraction(), 0.003, "saturated at 50 °C and 2 bar");
        }
    }

    /** DEA of 30 wt% with hydrogen sulfide: the weaker bond strips further on the same steam. */
    @Test
    void hydrogenSulfideIsStrippedFromDea() {
        var solved = solve(V3AmineTestInputs.regenerator(V3AmineTestInputs.DEA, 30, 0.05, 0.30, 373.15, 16, 3, 2e5, 5e6));
        assertCloses(solved);
        assertEquals(0.008, solved.loading(HYDROGEN_SULFIDE), 0.002);
        assertEquals(0.021, solved.loading(CARBON_DIOXIDE), 0.003);
    }

    /** MDEA of 45 wt% with hydrogen sulfide alone, the tail gas service, at 4 and 5 MW. */
    @Test
    void hydrogenSulfideIsStrippedFromMdea() {
        double[] megawatts = {4, 5}, calculated = {0.0476, 0.0062};
        for (int d = 0; d < megawatts.length; d++) {
            var solved = solve(V3AmineTestInputs.regenerator(V3AmineTestInputs.MDEA, 30, 0, 0.30, 373.15, 16, 3, 2e5, megawatts[d] * 1e6));
            assertCloses(solved);
            assertEquals(calculated[d], solved.loading(HYDROGEN_SULFIDE), 0.05 * calculated[0], megawatts[d] + " MW");
        }
    }

    /** The reference feed at 115 °C, 4 % of it vapour on its tray: hotter feed, more overhead steam and a leaner bottom. */
    @Test
    void aFeedThatFlashesOnItsTraySolves() {
        double before = 1;
        for (double celsius : new double[] {105, 110, 115}) {
            var input = V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, 0.45, 0, 273.15 + celsius, 16, 3, 2e5, 7.5e6);
            var model = V3ColumnProperties.of(input);
            assertTrue(model.flashTP(input.feedTemperatureKelvin(), 2e5 + 1400, input.feedComponentMolarFlowsMolPerSecond(),
                    model.newWorkspace()).vaporFraction() > 0.005, "the feed flashes");
            var solved = solve(input);
            assertCloses(solved);
            assertTrue(solved.loading(CARBON_DIOXIDE) < before);
            before = solved.loading(CARBON_DIOXIDE);
        }
    }

    /** A tall stripper with a short front between two pinches: the whole request stalls, a column of fewer trays places the front. */
    @Test
    void aTallStripperIsSolvedFromAShortOne() {
        var solved = solve(V3AmineTestInputs.regenerator(V3AmineTestInputs.MDEA, 30, 0.30, 0.20, 373.15, 30, 10, 2e5, 2e6));
        assertCloses(solved);
        assertEquals("cold/aqueous/stage-continuation/fine-fd", solved.path());
    }

    /** A sixth of the heat that brings the feed to its boiling point: nothing boils, and the request is refused before any solve. */
    @Test
    void aReboilerThatCannotBoilTheSolventIsRefused() {
        var cold = V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, 0.45, 0, 323.15, 8, 3, 2e5, 1e6);
        var failure = assertInstanceOf(V3ColumnOutcome.Failure.class, V3TestInputs.calculate(cold));
        assertEquals(V3SolverFailureCode.INFEASIBLE_SPECIFICATION, failure.code(), failure::toString);
        assertEquals(V3ColumnOutcome.SUMP_BOILING_PATH, failure.diagnostics().solvePath());
        assertEquals(0, failure.diagnostics().newtonIterations());
        assertTrue(failure.summary().startsWith("The reboiler's 1.00 MW cannot boil the solvent: the feed at 50.0 °C takes "), failure::summary);
        // The bound itself: a hundredth below it is refused, a twentieth above it solves.
        double needed = V3HeatFeasibility.sumpBoiling(cold, V3ColumnProperties.of(cold)).watts();
        assertInstanceOf(V3ColumnOutcome.Failure.class, V3TestInputs.calculate(
                V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, 0.45, 0, 323.15, 8, 3, 2e5, 0.99 * needed)));
        assertCloses(solve(V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, 0.45, 0, 323.15, 8, 3, 2e5, 1.05 * needed)));
    }

    /**
     * The game's closure over trays, pressure, duty, loading and feed temperature: 144 columns, each accepted or listed with
     * its failure class. Left out of the lane ({@code tools/merge-lane/left-out.txt}); run by name when the seed or the model
     * changes.
     */
    @Test
    void theGamesColdStartSolvesTheSweep() {
        var failures = new ArrayList<String>();
        var classes = new TreeMap<String, Integer>();
        int cases = 0, continued = 0;
        for (int trays : new int[] {10, 15, 20, 25}) for (double bar : new double[] {1.8, 2.0, 2.2}) for (double factor : new double[] {0.5, 1, 1.5})
            for (double loading : new double[] {0.3, 0.45}) for (double celsius : new double[] {95, 105}) {
                cases++;
                var input = V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, loading, 0, 273.15 + celsius, trays, 3, bar * 1e5, factor * 7.5e6);
                var outcome = V3ColumnCalculator.calculateWithStrategy(input, V3SolveControl.UNBOUNDED, V3SolveStrategy.AGGRESSIVE, null,
                        V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO);
                if (outcome instanceof V3ColumnOutcome.Success success) {
                    assertTrue(success.result().acceptanceAudit().accepted());
                    if (success.diagnostics().solvePath().contains("stage-continuation")) continued++;
                } else if (outcome instanceof V3ColumnOutcome.Failure failure) {
                    classes.merge(failure.code().name(), 1, Integer::sum);
                    failures.add(trays + " trays, " + bar + " bar, duty x" + factor + ", loading " + loading + ", " + celsius + " °C: " + failure.code()
                            + " " + failure.summary());
                }
            }
        System.out.println("C4 sweep: " + (cases - failures.size()) + " of " + cases + " accepted, " + continued + " by the stage continuation, " + classes);
        assertTrue(failures.isEmpty(), () -> String.join("\n", failures));
    }

    private static Solved solve(V3ColumnInput input) {
        var profile = new AtomicReference<V3NeuralSeed>();
        var success = assertInstanceOf(V3ColumnOutcome.Success.class, 
                V3ColumnCalculator.calculateWithAcceptedProfile(input, V3SolveControl.UNBOUNDED, profile::set));
        var solved = new Solved(input, success.result(), profile.get(), success.diagnostics().solvePath(), success.diagnostics().newtonIterations());
        System.out.printf(Locale.ROOT, "C4: %s, %.1f MW: lean %.4f CO2 %.4f H2S, sump %.2f °C, condenser %.3f MW, %d Newton iterations, %s%n",
                input.chemistry().amineId(), V3ColumnCalculator.specValue(input, V3ColumnSpecification.ReboilerDuty.class) / 1e6,
                solved.loading(CARBON_DIOXIDE), solved.loading(HYDROGEN_SULFIDE), solved.stream("bottoms_liquid").temperatureKelvin() - 273.15,
                solved.result().dutyLedger().orElseThrow().condenserWatts() / 1e6, solved.iterations(), solved.path());
        return solved;
    }

    /** Accepted at the strict closure; components and energy close over the column; the sump boils; the condenser's duty is what the overhead loses. */
    private static void assertCloses(Solved solved) {
        var input = solved.input();
        var result = solved.result();
        assertTrue(result.acceptanceAudit().accepted());
        assertEquals(V3ConvergenceEvidence.MAXIMUM_LOG_FLOW_CHANGE, result.closureTolerance());
        assertTrue(result.streams().stream().noneMatch(stream -> stream.streamId().equals("distillate_liquid")));
        assertTrue(result.datasetRevision().contains("weiland-1993"), result::datasetRevision);
        var overhead = solved.stream("overhead_vapor");
        var bottoms = solved.stream("bottoms_liquid");
        double[] feed = input.feedComponentMolarFlowsMolPerSecond();
        double[] top = flows(overhead), bottom = flows(bottoms);
        for (int c = 0; c < feed.length; c++) assertEquals(feed[c], top[c] + bottom[c], 1e-6 * feed[AMINE], "component " + c);
        var ledger = result.dutyLedger().orElseThrow();
        var model = V3ColumnProperties.of(input);
        var workspace = model.newWorkspace();
        double out = overhead.molarFlowMolPerSecond() * model.molarEnthalpy(overhead.temperatureKelvin(), overhead.pressurePascal(), top, Root.VAPOR, workspace)
                + bottoms.molarFlowMolPerSecond() * model.molarEnthalpy(bottoms.temperatureKelvin(), bottoms.pressurePascal(), bottom, Root.LIQUID, workspace);
        double duty = V3ColumnCalculator.specValue(input, V3ColumnSpecification.ReboilerDuty.class);
        assertEquals(out, ledger.feedEnthalpyWatts() + duty + ledger.condenserWatts(), 1e-5 * duty, "the column's energy");
        assertEquals(V3AqueousInitializer.bubblePoint(model, bottoms.pressurePascal(), bottom, workspace), bottoms.temperatureKelvin(), 0.5, "the sump boils");
        // The top tray's vapour in, the drum's vapour and its liquid out.
        double[] rising = solved.profile().vapor()[1], vapour = solved.profile().vapor()[0], liquid = solved.profile().liquid()[0];
        double drum = input.topPressurePascal(), cold = solved.profile().temperatures()[0];
        double lost = total(vapour) * model.molarEnthalpy(cold, drum, vapour, Root.VAPOR, workspace)
                + total(liquid) * model.molarEnthalpy(cold, drum, liquid, Root.LIQUID, workspace)
                - total(rising) * model.molarEnthalpy(solved.profile().temperatures()[1], drum, rising, Root.VAPOR, workspace);
        assertEquals(lost, ledger.condenserWatts(), 1e-6 * duty, "the condenser's duty");
        assertTrue(lost < 0);
    }

    private static double[] flows(V3ColumnStreamProperties stream) {
        return stream.moleFractions().stream().mapToDouble(c -> c.moleFraction() * stream.molarFlowMolPerSecond()).toArray();
    }

    private static double total(double[] flows) { return java.util.Arrays.stream(flows).sum(); }
}
