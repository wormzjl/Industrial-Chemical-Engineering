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
     * sulfide become 0.09 %. The first call stands on the old state's efficiencies, a third short of it; the next ones reach what a
     * first solve of the new state finds, the treated gas, the flood and the carried solvent within the passes' own 5 %.
     */
    @Test
    void singleSolvesReachTheFirstSolvesAnswer() {
        var before = solved(recycleGas(1, 1, CLEAN), null);
        var input = recycleGas(0.75, 1.2, DIRTY);
        var whole = solved(input, null);
        var answer = before;
        int calls = 0;
        do {
            answer = solved(input, answer.next());
            assertEquals(1, answer.passes());
            if (++calls == 1) assertTrue(treated(answer, H2S) < 0.7 * treated(whole, H2S), "the first call lags");
        } while (!answer.settled() && calls < V3AbsorberEfficiencies.MAXIMUM_PASSES);
        assertTrue(answer.settled() && calls > 1, "calls " + calls);
        for (String gas : List.of(CO2, H2S)) {
            assertEquals(treated(whole, gas), treated(answer, gas), 0.05 * treated(whole, gas), gas);
        }
        assertEquals(0.0053, treated(before, H2S), 0.0003);
        assertEquals(0.822, treated(whole, H2S), 0.02);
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
     * and the solvent leaves at 0.305. Over the model's 200 bar the request is refused by type.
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
        var over = V3AbsorberRun.solve(residueLoop(205), null, V3SolveControl.UNBOUNDED);
        assertEquals(V3SolverFailureCode.PROPERTY_OUT_OF_RANGE, assertInstanceOf(V3ColumnOutcome.Failure.class, over.outcome()).code());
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

    /** Values on which the request fails give way to a first solve, whose answer stands: more solvent carried over than is fed, and than runs down the top tray. */
    @Test
    void aStartThatFailsGivesWay() {
        var input = recycleGas(1, 1, CLEAN);
        var first = solved(input, null);
        for (double carried : new double[] {5000, 1200}) {
            var answer = solved(input, new V3AbsorberRun.Lagged(first.next().profile(), first.next().efficiencies(),
                    first.next().foaming().with(first.next().foaming().condensingOil(), carried)));
            assertEquals(1 + first.passes(), answer.passes());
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
