package com.wormzjl.icheme.science.column.v3;

import static com.wormzjl.icheme.science.column.v3.V3AbsorberTestInputs.CO2;
import static com.wormzjl.icheme.science.column.v3.V3AbsorberTestInputs.H2S;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** The absorber of a running unit (plan A2 of batch 2026-12-25-amine-absorption): one solve a call, on the last profile's own values. */
class V3AbsorberRunTest {
    private static final V3Foaming CLEAN = new V3Foaming(0, 0, 0, 0, 0.90, true), DIRTY = new V3Foaming(600, 0.6, 0.3, 100, 0.90, true);

    /** Without a profile it is the first solve, bit for bit. */
    @Test
    void theFirstCallIsTheFirstSolve() {
        var input = recycleGas(1, 1, CLEAN);
        var answer = solved(input, null);
        var direct = new AtomicReference<V3AbsorberEfficiencies.Solved>();
        V3AbsorberEfficiencies.solve(input, V3SolveControl.UNBOUNDED, direct);
        assertArrayEquals(direct.get().profile().vapor(), answer.next().profile().vapor());
        assertArrayEquals(direct.get().profile().temperatures(), answer.next().profile().temperatures());
        assertEquals(direct.get().implied(), answer.next().efficiencies());
        assertEquals(direct.get().foaming(), answer.next().foaming());
        assertEquals(direct.get().passes(), answer.passes());
        assertTrue(answer.settled() && answer.passes() > 1);
    }

    /**
     * A running absorber loses a quarter of its solvent while its gas grows a fifth more sour and its solvent dirty: 5 ppm of hydrogen
     * sulfide become 0.17 %. One pass stands on the old state's efficiencies, under seven tenths of it; the call goes on to what a
     * first solve of the new state finds, the treated gas, the flood and the carried solvent within the passes' own 5 %.
     */
    @Test
    void oneCallReachesTheFirstSolvesAnswer() {
        var before = solved(recycleGas(1, 1, CLEAN), null);
        var input = recycleGas(0.75, 1.2, DIRTY);
        var whole = solved(input, null);
        var foaming = DIRTY.with(before.next().foaming().condensingOil(), before.next().foaming().carriedOverMolPerSecond());
        var one = onePass(input.withFoaming(foaming), before.next());
        assertTrue(one.profile().vapor()[1][input.componentBasis().componentIds().indexOf(H2S)] < 0.7 * treated(whole, H2S), "one pass lags");
        assertFalse(one.settled());
        var answer = solved(input, before.next());
        assertTrue(answer.settled() && answer.passes() > 1, "passes " + answer.passes());
        for (String gas : List.of(CO2, H2S)) {
            assertEquals(treated(whole, gas), treated(answer, gas), 0.05 * treated(whole, gas), gas);
        }
        assertEquals(0.0053, treated(before, H2S), 0.0003);
        assertEquals(1.678, treated(whole, H2S), 0.04);
        assertEquals(result(whole).trayHydraulics().orElseThrow().maximumFloodFraction(), result(answer).trayHydraulics().orElseThrow().maximumFloodFraction(), 0.01);
        double carried = whole.next().foaming().carriedOverMolPerSecond();
        assertEquals(carried, answer.next().foaming().carriedOverMolPerSecond(), 0.05 * carried);
        assertFalse(result(answer).acceptanceAudit().advisoryEvidence().stream().anyMatch(line -> line.contains("not settled")));
        // The state stands: one more call moves nothing and says so.
        var again = solved(input, answer.next());
        assertTrue(again.settled());
        assertEquals(treated(answer, H2S), treated(again, H2S), 0.05 * treated(answer, H2S));
    }

    /**
     * The recycle gas of a residue hydrotreater, 990 mol/s with 2 % of hydrogen sulfide at 145 bar, on 17.8 kg/s of MDEA: 0.9 ppm is left
     * and the solvent leaves at 0.305. Over the model's 200 bar, if by the sump alone, the request is refused by type, and once: no first
     * solve would change it.
     */
    @Test
    void theLoopOfAResidueHydrotreater() {
        var answer = solved(residueLoop(145), null);
        double left = treated(answer, H2S) / Arrays.stream(answer.next().profile().vapor()[1]).sum();
        assertEquals(0.9e-6, left, 0.15e-6);
        double[] rich = answer.next().profile().liquid()[15];
        var ids = answer.next().profile().input().componentBasis().componentIds();
        assertEquals(0.305, rich[ids.indexOf(H2S)] / rich[ids.indexOf(V3AbsorberTestInputs.MDEA)], 0.003);
        assertEquals(0.38, result(answer).trayHydraulics().orElseThrow().maximumFloodFraction(), 0.01);
        for (var last : Arrays.asList(null, answer.next())) {
            var over = V3AbsorberRun.solve(residueLoop(205), last, V3SolveControl.UNBOUNDED);
            var failure = assertInstanceOf(V3ColumnOutcome.Failure.class, over.outcome());
            assertEquals(V3SolverFailureCode.PROPERTY_OUT_OF_RANGE, failure.code());
            assertEquals("The column's 205.1 bar is over its water model's 200 bar", failure.summary());
            assertEquals(1, over.passes());
        }
        var sump = assertInstanceOf(V3ColumnOutcome.Failure.class, V3AbsorberRun.solve(residueLoop(200), null, V3SolveControl.UNBOUNDED).outcome());
        assertTrue(sump.summary().matches("The column's 200\\.\\d+ bar is over its water model's 200 bar"), sump.summary());
    }

    /** Carbon dioxide comes into a gas that had none: the treated gas has moved by all of it, whatever the hydrogen sulfide did. */
    @Test
    void aGasThatAppearsHasMoved() {
        var input = recycleGas(1, 1, null);
        var gas = input.furtherFeeds().getFirst();
        double[] without = gas.flows();
        without[input.componentBasis().componentIds().indexOf(CO2)] = 0;
        var before = solved(input.copy().furtherFeeds(List.of(new V3FeedSpec(gas.stageNumber(), gas.temperatureKelvin(), without))).build(), null).next();
        var solved = onePass(input, before);
        assertEquals(0, before.profile().vapor()[1][input.componentBasis().componentIds().indexOf(CO2)]);
        assertTrue(solved.moved() >= 1 && !solved.settled(), "moved " + solved.moved());
    }

    /**
     * A quarter more solvent on the efficiencies of the state before leaves a treated gas within 5 % of the last one, 5 µmol/s of carbon dioxide; on
     * its own ones a seventh of that is left. One pass says that it does not stand, and a call goes on to the end.
     */
    @Test
    void aTreatedGasThatStaysDoesNotSettleOnOldEfficiencies() {
        var before = solved(treater(0.8), null);
        var input = treater(1);
        var solved = onePass(input.withFoaming(CLEAN.with(before.next().foaming().condensingOil(), before.next().foaming().carriedOverMolPerSecond())), before.next());
        assertTrue(solved.moved() < V3AbsorberEfficiencies.SETTLED, "moved " + solved.moved());
        assertFalse(solved.settled());
        var answer = solved(input, before.next());
        assertTrue(answer.settled(), "passes " + answer.passes());
        var whole = solved(input, null);
        for (String gas : List.of(CO2, H2S)) assertEquals(treated(whole, gas), treated(answer, gas), 0.05 * treated(whole, gas), gas);
        double lagging = solved.profile().vapor()[1][input.componentBasis().componentIds().indexOf(CO2)];
        assertTrue(lagging > 5 * treated(whole, CO2), "carbon dioxide " + lagging + " and at its end " + treated(whole, CO2));
    }

    /** 1,000 mol/s with 4 % of carbon dioxide and 2 % of hydrogen sulfide at 70 bar on DEA, ten trays, its solvent by a factor. */
    private static V3ColumnInput treater(double solvent) {
        double amine = 182 * solvent;
        return V3AbsorberTestInputs.amine("Diethanolamine", V3AbsorberTestInputs.flows(13.6 * amine, amine, 0.002 * amine, 0.005 * amine, 0, 0, 0), 45,
                V3AbsorberTestInputs.flows(0, 0, 40, 20, 900, 40, 0), 40, 10, 70).copy().diameter(1.6).foaming(CLEAN).build();
    }

    /** A solve whose profile the rate law refuses keeps the efficiencies it took and does not stand: they are of a state gone by. */
    @Test
    void aProfileTheRateLawRefusesDoesNotSettle() {
        var input = recycleGas(1, 1, null);
        var last = solved(input, null).next();
        var solved = new AtomicReference<V3AbsorberEfficiencies.Solved>();
        assertInstanceOf(V3ColumnOutcome.Success.class, V3AbsorberEfficiencies.solveOn(input, last.profile(), last.efficiencies(), V3SolveControl.UNBOUNDED, solved,
                profile -> { throw new IllegalArgumentException("gas density"); }, V3AbsorberEfficiencies.MAXIMUM_PASSES));
        assertFalse(solved.get().settled());
        assertEquals(last.efficiencies(), solved.get().implied());
        assertTrue(solved.get().success().result().acceptanceAudit().advisoryEvidence().stream().anyMatch(line -> line.contains("gas density")));
    }

    private static V3ColumnInput residueLoop(double bar) {
        double amine = 67.2;
        return V3AbsorberTestInputs.amine(V3AbsorberTestInputs.MDEA, V3AbsorberTestInputs.flows(8.085 * amine, amine, 0, 0.005 * amine, 0, 0, 0), 50,
                V3AbsorberTestInputs.flows(1.1, 0, 0, 20.17, 9, 960, 0), 45, 15, bar).copy().diameter(1.5).foaming(CLEAN).build();
    }

    /** Values of another column are no start: more trays, or one gas less on the axis, ask a first solve. */
    @Test
    void anotherColumnsValuesAreNoStart() {
        var last = solved(recycleGas(1, 1, null), null).next();
        assertNull(last.foaming());
        var taller = V3AbsorberTestInputs.amine(V3AbsorberTestInputs.MDEA, V3AbsorberTestInputs.flows(824, 102, 0, 0.51, 0, 0, 0), 50,
                V3AbsorberTestInputs.flows(0, 0, 30, 30, 100, 870, 0), 45, 12, 50).copy().diameter(1.4).build();
        assertEquals(last.profile().input().componentBasis(), taller.componentBasis());
        assertTrue(solved(taller, last).passes() > 1);
        assertTrue(solved(V3AbsorberTestInputs.recycleGas(0).copy().diameter(1.4).build(), last).passes() > 1);
        assertTrue(solved(recycleGas(1, 1, CLEAN), last).passes() > 1, "a solvent that foams needs a profile that says of its foam");
    }

    /**
     * More solvent carried over than is fed is no start; more than runs down the top tray is one on which the request fails. Either gives way
     * to a first solve, whose answer stands.
     */
    @Test
    void aStartThatFailsGivesWay() {
        var input = recycleGas(1, 1, CLEAN);
        var first = solved(input, null);
        for (double carried : new double[] {5000, 1200}) {
            var answer = solved(input, new V3AbsorberRun.Lagged(first.next().profile(), first.next().efficiencies(),
                    first.next().foaming().with(first.next().foaming().condensingOil(), carried)));
            assertEquals((carried == 5000 ? 0 : 1) + first.passes(), answer.passes());
            assertEquals(treated(first, H2S), treated(answer, H2S));
        }
    }

    /** An absorber of oil lags nothing: every call is one solve. Whatever cannot be solved is a typed failure that leaves no values. */
    @Test
    void withoutChemistryEveryCallIsOneSolve() {
        var first = solved(V3AbsorberTestInputs.oil(), null);
        var next = solved(V3AbsorberTestInputs.oil(), first.next());
        for (var answer : List.of(first, next)) {
            assertEquals(1, answer.passes());
            assertTrue(answer.settled());
            assertNull(answer.next().efficiencies());
        }
        assertEquals(result(first).streams().getFirst().molarFlowMolPerSecond(), result(next).streams().getFirst().molarFlowMolPerSecond(), 1e-6);
        var noDiameter = V3AbsorberRun.solve(V3AbsorberTestInputs.recycleGas(0), null, V3SolveControl.UNBOUNDED);
        assertEquals(V3SolverFailureCode.INVALID_INPUT, assertInstanceOf(V3ColumnOutcome.Failure.class, noDiameter.outcome()).code());
        assertNull(noDiameter.next());
        assertFalse(noDiameter.settled());
    }

    /** The recycle gas with 3 % of carbon dioxide in a column of 1.4 m, its solvent and its hydrogen sulfide by a factor. */
    private static V3ColumnInput recycleGas(double solvent, double sulfide, V3Foaming foaming) {
        var input = V3AbsorberTestInputs.recycleGas(30);
        var gas = input.furtherFeeds().getFirst();
        double[] lean = input.feedComponentMolarFlowsMolPerSecond(), sour = gas.flows();
        for (int c = 0; c < lean.length; c++) lean[c] *= solvent;
        sour[input.componentBasis().componentIds().indexOf(H2S)] *= sulfide;
        return input.copy().diameter(1.4).feed(lean, input.feedTemperatureKelvin())
                .furtherFeeds(List.of(new V3FeedSpec(gas.stageNumber(), gas.temperatureKelvin(), sour))).foaming(foaming).build();
    }

    /** The first pass alone of {@code input} on {@code last}: the trays of the state before. */
    private static V3AbsorberEfficiencies.Solved onePass(V3ColumnInput input, V3AbsorberRun.Lagged last) {
        var solved = new AtomicReference<V3AbsorberEfficiencies.Solved>();
        assertInstanceOf(V3ColumnOutcome.Success.class, V3AbsorberEfficiencies.solveOn(input, last.profile(), last.efficiencies(), V3SolveControl.UNBOUNDED, solved,
                V3AbsorberEfficiencies::of, 1));
        return solved.get();
    }

    private static V3AbsorberRun.Answer solved(V3ColumnInput input, V3AbsorberRun.Lagged last) {
        var answer = V3AbsorberRun.solve(input, last, V3SolveControl.UNBOUNDED);
        assertInstanceOf(V3ColumnOutcome.Success.class, answer.outcome(), () -> answer.outcome().toString());
        return answer;
    }

    private static V3ColumnResult result(V3AbsorberRun.Answer answer) {
        return ((V3ColumnOutcome.Success) answer.outcome()).result();
    }

    private static double treated(V3AbsorberRun.Answer answer, String gas) {
        var profile = answer.next().profile();
        return profile.vapor()[1][profile.input().componentBasis().componentIds().indexOf(gas)];
    }
}
