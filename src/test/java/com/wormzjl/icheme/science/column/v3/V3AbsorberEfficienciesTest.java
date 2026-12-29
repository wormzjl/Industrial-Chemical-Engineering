package com.wormzjl.icheme.science.column.v3;

import static com.wormzjl.icheme.science.column.v3.V3AbsorberTestInputs.CO2;
import static com.wormzjl.icheme.science.column.v3.V3AbsorberTestInputs.H2S;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.column.v3.thermo.V3AqueousProperties;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** The absorber on the rate law's own tray efficiencies (package A1.5 of batch 2026-12-25-amine-absorption), in a column of 2 m. */
class V3AbsorberEfficienciesTest {
    /**
     * The recycle gas on MDEA: hydrogen sulfide passes its proton at once and meets the reversible limit. Calculated: 0.86 where the
     * solvent is lean and 0.64 on the last tray, where the loaded solvent has the least room for it. The gas leaves as at equilibrium stages.
     */
    @Test
    void theRecycleGasOnItsOwnEfficiencies() {
        var solved = solve(V3AbsorberTestInputs.recycleGas(0));
        assertEquals(0.862, solved.used().at(1, 0), 0.01);
        assertEquals(0.642, solved.implied().at(10, 0), 0.01);
        assertEquals(2.3e-6, treated(solved, H2S), 0.3e-6);
        assertAnotherPassMoves(solved, H2S, 0.05);
    }

    /** With 3 % of carbon dioxide: 0.043 on every tray, a third of it absorbed, and the hydrogen sulfide at 6 ppm. */
    @Test
    void mdeaIsSelectiveOnItsOwnEfficiencies() {
        var solved = solve(V3AbsorberTestInputs.recycleGas(30));
        assertEquals(List.of(CO2, H2S), solved.used().componentIds());
        for (int tray = 1; tray <= 10; tray++) assertEquals(0.043, solved.implied().at(tray, 0), 0.002);
        assertEquals(0.354, 1 - left(solved, CO2) / 30, 0.01);
        assertEquals(5.9e-6, treated(solved, H2S), 0.6e-6);
        assertAnotherPassMoves(solved, CO2, 0.05);
        assertAnotherPassMoves(solved, H2S, 0.05);
    }

    /**
     * Carbon dioxide into MEA at 2 bar: 0.23 on the hot trays, 0.09 on the last, whose amine is spent. 11 % of it is left; by hand,
     * at 0.2 a tray and no pressure over the solvent, 1 % would be. The third pass moves it by 3 % and is the last; the passes would settle at 11.3 %.
     */
    @Test
    void meaOnItsOwnEfficiencies() {
        var solved = solve(V3AbsorberTestInputs.flueGas());
        assertEquals(0.227, solved.implied().at(4, 0), 0.01);
        assertEquals(0.094, solved.implied().at(20, 0), 0.01);
        assertEquals(0.112, left(solved, CO2) / 10, 0.005);
        assertAnotherPassMoves(solved, CO2, 0.05);
    }

    /**
     * What else the gas brings: ammonia meets the gas film alone (S51), so every tray takes more of it than of the hydrogen sulfide, and the
     * treated gas holds none. A second amine reacts beside the first: a tenth of the MDEA as MEA takes twice the carbon dioxide a tray.
     */
    @Test
    void ammoniaAndASecondAmine() {
        var plain = V3AbsorberTestInputs.recycleGas(30);
        var ids = new java.util.ArrayList<>(plain.componentBasis().componentIds());
        ids.addAll(List.of("Ammonia", V3AbsorberTestInputs.MEA));
        int amine = ids.indexOf(V3AbsorberTestInputs.MDEA), carbon = 0, sulfide = 1, ammonia = 2;
        double[] alone = new double[2];
        for (int second = 0; second < 2; second++) {
            double[] solvent = java.util.Arrays.copyOf(plain.feedComponentMolarFlowsMolPerSecond(), ids.size() - 1 + second), gas = java.util.Arrays.copyOf(plain.furtherFeeds().getFirst().flows(), solvent.length);
            gas[ids.size() - 2] = 0.1;
            if (second == 1) {
                solvent[ids.size() - 1] = 0.1 * solvent[amine];
                solvent[amine] *= 0.9;
            }
            var solved = solve(V3AbsorberTestInputs.absorber(new V3ComponentBasis(ids.subList(0, solvent.length)), solvent, 50, gas, 45, 10, 50, V3AbsorberTestInputs.DROP, V3Chemistry.WATER));
            assertEquals(List.of(CO2, H2S, "Ammonia"), solved.implied().componentIds());
            for (int tray = 1; tray <= 10; tray++) assertTrue(solved.implied().at(tray, ammonia) > solved.implied().at(tray, sulfide) && solved.implied().at(tray, ammonia) < 1, "tray " + tray);
            assertTrue(solved.profile().vapor()[1][ids.size() - 2] < 1e-4 * 0.1, "ammonia in the treated gas");
            alone[second] = solved.implied().at(5, carbon);
            if (second == 0) assertEquals(solve(plain).implied().at(5, carbon), alone[0], 0.002);
        }
        assertTrue(alone[1] > 1.5 * alone[0] && alone[1] < 6 * alone[0], alone[0] + ", with the second amine " + alone[1]);
    }

    /**
     * Half the DEA a sour gas needs, on six trays at 70 bar: the second solve moves the hydrogen sulfide by tens of percent and the
     * first solve goes on until a pass moves it by less than 5 %.
     */
    @Test
    void aFirstSolveRepeatsUntilTheTreatedGasStands() {
        var solved = solve(shortOfSolvent());
        assertTrue(solved.passes() > 2 && solved.passes() <= V3AbsorberEfficiencies.MAXIMUM_PASSES, () -> "passes " + solved.passes());
        assertTrue(solved.moved() < V3AbsorberEfficiencies.SETTLED);
        assertAnotherPassMoves(solved, H2S, 0.05);
    }

    /** Six trays of loaded MEA at 70 bar alternate: the fifth solve still moves the carbon dioxide by 6 %, and the notice says so. */
    @Test
    void aFirstSolveThatDoesNotSettleSaysSo() {
        double amine = 1000 / 3.0, water = amine * 61.083 * 0.7 / 0.3 / 18.0153;
        var input = V3AbsorberTestInputs.amine(V3AmineTestInputs.MEA.amine(), V3AbsorberTestInputs.flows(water, amine, 0.25 * amine, 0, 0, 0, 0), 45,
                V3AbsorberTestInputs.flows(0, 0, 100, 0, 0, 0, 900), 30, 6, 70);
        var solved = new AtomicReference<V3AbsorberEfficiencies.Solved>();
        assertInstanceOf(V3ColumnOutcome.Success.class, V3AbsorberEfficiencies.solve(input.copy().diameter(3.39).build(), V3SolveControl.UNBOUNDED, solved));
        assertEquals(V3AbsorberEfficiencies.MAXIMUM_PASSES, solved.get().passes());
        assertEquals(0.063, solved.get().moved(), 0.005);
        assertTrue(solved.get().success().result().acceptanceAudit().advisoryEvidence().getLast().endsWith("moved the treated gas's acid gas by 6 %"));
    }

    /** A running unit's next cycle is the calculator's: one solve on exactly the efficiencies its last profile implies. */
    @Test
    void theNextCycleIsTheCalculators() {
        var first = solve(V3AbsorberTestInputs.recycleGas(30));
        var next = assertInstanceOf(V3ColumnOutcome.Success.class, V3ColumnCalculator.calculateWithStrategy(
                first.profile().input().withTrayEfficiencies(first.implied()), V3SolveControl.UNBOUNDED, V3SolveStrategy.DRIFT_SPEC, first.profile(),
                V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO)).result().warmSeed().orElseThrow();
        assertEquals(first.implied(), next.input().trayEfficiencies());
        int c = next.input().componentBasis().componentIds().indexOf(H2S);
        assertEquals(left(first, H2S), next.vapor()[1][c], 0.01 * left(first, H2S));
        assertEquals(first.implied().at(5, 1), V3AbsorberEfficiencies.of(next).at(5, 1), 0.01);
    }

    /**
     * A profile the rate law refuses after an accepted solve: the solution stands with the efficiencies it was solved with and a
     * notice, after the first pass as after a later one.
     */
    @Test
    void anAcceptedSolutionOutlivesARefusalOfTheLaw() {
        var input = shortOfSolvent().copy().diameter(2).build();
        for (int refusedPass : new int[] {1, 2}) {
            var solved = new AtomicReference<V3AbsorberEfficiencies.Solved>();
            var calls = new AtomicInteger();
            var outcome = V3AbsorberEfficiencies.solve(input, V3SolveControl.UNBOUNDED, solved, profile -> {
                if (calls.incrementAndGet() == refusedPass) throw new IllegalArgumentException("gas density: must be finite and above 0, got NaN");
                return V3AbsorberEfficiencies.of(profile);
            }, V3AqueousProperties::oilFromGas);
            var success = assertInstanceOf(V3ColumnOutcome.Success.class, outcome);
            assertEquals(refusedPass, solved.get().passes());
            assertEquals(solved.get().used(), solved.get().implied());
            assertEquals(success, solved.get().success());
            assertTrue(success.result().acceptanceAudit().accepted());
            assertTrue(success.result().acceptanceAudit().advisoryEvidence().getLast().startsWith(
                    "Warning: the tray efficiencies stand as this solve took them, since its profile gives none: gas density"));
        }
    }

    /** A notice joins the audit of the result and of its diagnostics. A full one takes no plain line, and its last plain line gives way to a warning. */
    @Test
    void aNoticeStandsInTheResult() {
        var success = solve(V3AbsorberTestInputs.recycleGas(0)).success();
        var full = success.result().acceptanceAudit().advisoryEvidence();
        for (int k = 0; k < 20; k++) success = success.withNotice("notice " + k);
        var evidence = success.result().acceptanceAudit().advisoryEvidence();
        assertEquals(full, evidence);
        assertEquals(16, evidence.size());
        assertEquals(evidence, success.diagnostics().acceptanceAudit().advisoryEvidence());
        assertTrue(success.result().warmSeed().isPresent());
        for (int k = 0; k < 14; k++) success = success.withNotice("Warning: " + k);
        success = success.withNotice("Warning: " + "x".repeat(300));
        evidence = success.result().acceptanceAudit().advisoryEvidence();
        assertTrue(evidence.stream().allMatch(line -> line.startsWith("Warning: ")), evidence::toString);
        assertTrue(evidence.contains("Warning: 0") && evidence.contains("Warning: 13"), evidence::toString);
        assertEquals(256, evidence.getLast().length());
        evidence = success.withNotice("Warning: last").result().acceptanceAudit().advisoryEvidence();
        assertEquals(16, evidence.size());
        assertEquals("Warning: last", evidence.getLast());
    }

    /**
     * A solve that fails after an accepted one leaves the accepted one standing, with the efficiencies it took; a cancellation
     * ends the request, and a first solve that fails is a typed failure.
     */
    @Test
    void anAcceptedSolutionOutlivesAFailedPass() {
        var input = shortOfSolvent().copy().diameter(2).foaming(new V3Foaming(1000, 1, 0, 0, 0.9, true)).build();
        for (int failing : new int[] {2, 3}) {
            var read = new AtomicInteger();
            var solved = new AtomicReference<V3AbsorberEfficiencies.Solved>();
            var outcome = V3AbsorberEfficiencies.solve(input, () -> {
                if (read.get() == failing - 1) throw new IllegalStateException("the pass fails");
            }, solved, profile -> {
                read.incrementAndGet();
                return V3AbsorberEfficiencies.of(profile);
            }, V3AqueousProperties::oilFromGas);
            var success = assertInstanceOf(V3ColumnOutcome.Success.class, outcome, outcome::toString);
            assertEquals(success, solved.get().success());
            assertEquals(failing - 1, solved.get().passes());
            assertTrue(success.result().acceptanceAudit().advisoryEvidence().getLast().startsWith("Warning: solve " + failing + ", on what the profile of solve "
                    + (failing - 1) + " implies, failed (INTERNAL_ERROR). This is solve " + (failing - 1)), () -> success.result().acceptanceAudit().toString());
            // The first solve has no carry-over yet, and says so.
            assertEquals(failing > 2, success.result().foaming().orElseThrow().workedOut());
            assertEquals(failing > 2, success.result().foaming().orElseThrow().carriedOver() != null);
            var cancelled = new AtomicInteger();
            assertThrows(CancellationException.class, () -> V3AbsorberEfficiencies.solve(input, () -> {
                if (cancelled.get() == failing - 1) throw new CancellationException();
            }, new AtomicReference<>(), profile -> {
                cancelled.incrementAndGet();
                return V3AbsorberEfficiencies.of(profile);
            }, V3AqueousProperties::oilFromGas));
        }
        var none = new AtomicReference<V3AbsorberEfficiencies.Solved>();
        assertInstanceOf(V3ColumnOutcome.Failure.class, V3AbsorberEfficiencies.solve(input, () -> { throw new IllegalStateException("the first fails"); }, none));
        assertNull(none.get());
    }

    private static V3ColumnInput shortOfSolvent() {
        double amine = 50, water = Math.round(amine * 105.136 * 0.7 / 0.3 / 18.0153);
        return V3AbsorberTestInputs.amine(V3AmineTestInputs.DEA.amine(), V3AbsorberTestInputs.flows(water, amine, 0, 0.005 * amine, 0, 0, 0), 45,
                V3AbsorberTestInputs.flows(0, 0, 0, 30, 100, 870, 0), 30, 6, 70);
    }

    /** Every refusal is a typed failure before any solve: what the law needs, whose request it is, and what an absorber needs. */
    @Test
    void everyRefusalIsTyped() {
        var whole = V3AbsorberTestInputs.recycleGas(0).copy().diameter(2).build();
        var gas = whole.furtherFeeds().getFirst();
        double[] solvent = whole.feedComponentMolarFlowsMolPerSecond();
        assertRefused(whole.copy().diameter(0).build(), V3SolverFailureCode.INVALID_INPUT, "V3 tray efficiencies need trays that hold water and a diameter");
        assertRefused(V3AbsorberTestInputs.oil().copy().diameter(2).build(), V3SolverFailureCode.INVALID_INPUT, "V3 tray efficiencies need trays that hold water");
        assertRefused(V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, 0.45, 0, 373.15, 16, 3, 2e5, 7.5e6).copy().diameter(2).build(),
                V3SolverFailureCode.INVALID_INPUT, "V3 first solve is for an absorber");
        assertRefused(V3AbsorberTestInputs.with(whole, 0, 0.5), V3SolverFailureCode.INVALID_INPUT, "V3 first solve finds the tray efficiencies");
        assertRefused(whole.withFurtherFeeds(List.of(new V3FeedSpec(11, 323.15, solvent))), V3SolverFailureCode.INFEASIBLE_SPECIFICATION, "V3 absorber has no gas");
        assertRefused(whole.copy().feed(gas.flows(), 318.15).build(), V3SolverFailureCode.INFEASIBLE_SPECIFICATION, "V3 absorber has no solvent");
    }

    private static void assertRefused(V3ColumnInput input, V3SolverFailureCode code, String summary) {
        var solved = new AtomicReference<V3AbsorberEfficiencies.Solved>();
        var failure = assertInstanceOf(V3ColumnOutcome.Failure.class, V3AbsorberEfficiencies.solve(input, V3SolveControl.UNBOUNDED, solved));
        assertEquals(code, failure.code(), failure::toString);
        assertTrue(failure.summary().startsWith(summary), failure::summary);
        assertEquals(0, failure.diagnostics().newtonIterations());
        assertNull(solved.get());
    }

    /** What another solve, on the efficiencies the last profile implies, moves of a gas in the treated gas. */
    private static void assertAnotherPassMoves(V3AbsorberEfficiencies.Solved solved, String gas, double most) {
        var another = assertInstanceOf(V3ColumnOutcome.Success.class, V3ColumnCalculator.calculateWithStrategy(
                solved.profile().input().withTrayEfficiencies(solved.implied()), V3SolveControl.UNBOUNDED, V3SolveStrategy.DRIFT_SPEC,
                solved.profile(), V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO));
        int c = solved.profile().input().componentBasis().componentIds().indexOf(gas);
        double after = another.result().warmSeed().orElseThrow().vapor()[1][c], before = left(solved, gas);
        System.out.printf(Locale.ROOT, "A1.5: %s left %.5g mol/s, another pass %.5g%n", gas, before, after);
        assertEquals(before, after, most * before);
    }

    private static V3AbsorberEfficiencies.Solved solve(V3ColumnInput input) {
        var solved = new AtomicReference<V3AbsorberEfficiencies.Solved>();
        var outcome = V3AbsorberEfficiencies.solve(input.copy().diameter(2).build(), V3SolveControl.UNBOUNDED, solved);
        assertNotNull(solved.get(), outcome::toString);
        assertTrue(solved.get().success().result().acceptanceAudit().accepted());
        assertTrue(solved.get().success().result().trayHydraulics().orElseThrow().maximumFloodFraction() < 0.5);
        System.out.println("A1.5: " + solved.get().passes() + " passes, used " + solved.get().used().trays() + "\nA1.5: implied " + solved.get().implied().trays());
        return solved.get();
    }

    private static double left(V3AbsorberEfficiencies.Solved solved, String gas) {
        return solved.profile().vapor()[1][solved.profile().input().componentBasis().componentIds().indexOf(gas)];
    }

    private static double treated(V3AbsorberEfficiencies.Solved solved, String gas) {
        return left(solved, gas) / java.util.Arrays.stream(solved.profile().vapor()[1]).sum();
    }

    /** A water wash is on the law's trays whether or not its gas brings a trace of amine (S54). */
    @Test
    void aTraceOfAmineMovesNoWash() {
        for (double bar : new double[] {5, 50}) {
            double[] slip = new double[3];
            for (int k = 0; k < 3; k++) {
                double[] water = {3000, 0, 0, 0, 0}, gas = {0, 5, 5, 90, 0};
                water[4] = 3000 * new double[] {0, 2e-6, 1e-5}[k];
                int n = k == 0 ? 4 : 5;
                var ids = List.of("Water", CO2, H2S, "Nitrogen", V3AbsorberTestInputs.MDEA).subList(0, n);
                var answer = V3AbsorberRun.solve(V3AbsorberTestInputs.absorber(new V3ComponentBasis(ids), java.util.Arrays.copyOf(water, n), 40, java.util.Arrays.copyOf(gas, n), 40, 10, bar, V3AbsorberTestInputs.DROP, V3Chemistry.WATER)
                        .copy().diameter(2.4).build(), null, V3SolveControl.UNBOUNDED);
                assertTrue(answer.settled(), () -> answer.outcome().toString());
                double[] treated = answer.next().profile().vapor()[1];
                double carbon = treated[ids.indexOf(CO2)];
                slip[k] = treated[ids.indexOf(H2S)];
                System.out.printf(java.util.Locale.ROOT, "RATED wash at %.0f bar, %.0e of amine: %.4f mol/s of hydrogen sulfide left, %.4f of carbon dioxide%n", bar, water[4] / 3000, slip[k], carbon);
            }
            assertEquals(slip[0], slip[1], .005 * slip[0]);
            assertEquals(slip[0], slip[2], .03 * slip[0]);
        }
    }
}
