package com.wormzjl.icheme.science.column.v3;

import static com.wormzjl.icheme.science.column.v3.V3AbsorberTestInputs.CO2;
import static com.wormzjl.icheme.science.column.v3.V3AbsorberTestInputs.H2S;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** The absorber on the rate law's own tray efficiencies (package A1.5 of batch 2026-12-25-amine-absorption), in a column of 2 m. */
class V3AbsorberEfficienciesTest {
    /**
     * The recycle gas on MDEA: plan D6 gives hydrogen sulfide 0.87 on a tray with a tenth of its amine loaded. Calculated: 0.90
     * where the solvent is lean and 0.83 on the last tray, where the gas is richest. The gas leaves as at equilibrium stages.
     */
    @Test
    void theRecycleGasOnItsOwnEfficiencies() {
        var solved = solve(V3AbsorberTestInputs.recycleGas(0));
        assertEquals(0.897, solved.used().at(1, 0), 0.01);
        assertEquals(0.826, solved.implied().at(10, 0), 0.01);
        assertEquals(2.3e-6, treated(solved, H2S), 0.3e-6);
        assertThirdPassMoves(solved, H2S, 0.05);
    }

    /** With 3 % of carbon dioxide: 0.043 on every tray, a third of it absorbed, and the hydrogen sulfide at 6 ppm. */
    @Test
    void mdeaIsSelectiveOnItsOwnEfficiencies() {
        var solved = solve(V3AbsorberTestInputs.recycleGas(30));
        assertEquals(List.of(CO2, H2S), solved.used().componentIds());
        for (int tray = 1; tray <= 10; tray++) assertEquals(0.043, solved.implied().at(tray, 0), 0.002);
        assertEquals(0.354, 1 - left(solved, CO2) / 30, 0.01);
        assertEquals(5.9e-6, treated(solved, H2S), 0.6e-6);
        assertThirdPassMoves(solved, CO2, 0.05);
        assertThirdPassMoves(solved, H2S, 0.05);
    }

    /**
     * Carbon dioxide into MEA at 2 bar: 0.23 on the hot trays, 0.09 on the last, whose amine is spent. 11 % of it is left; by hand,
     * at 0.2 a tray and no pressure over the solvent, 1 % would be. The third pass moves it by 3 %, and the passes settle at 11.3 %.
     */
    @Test
    void meaOnItsOwnEfficiencies() {
        var solved = solve(V3AbsorberTestInputs.flueGas());
        assertEquals(0.227, solved.implied().at(4, 0), 0.01);
        assertEquals(0.094, solved.implied().at(20, 0), 0.01);
        assertEquals(0.109, left(solved, CO2) / 10, 0.005);
        assertThirdPassMoves(solved, CO2, 0.05);
    }

    /** The trays' geometry and the flows are the column's: no diameter, no efficiencies; and the law is of the amines. */
    @Test
    void theLawNeedsADiameterAndAnAmine() {
        assertThrows(IllegalArgumentException.class, () -> V3AbsorberEfficiencies.solve(V3AbsorberTestInputs.recycleGas(0), V3SolveControl.UNBOUNDED, new AtomicReference<>()));
        assertThrows(IllegalArgumentException.class, () -> V3AbsorberEfficiencies.solve(V3AbsorberTestInputs.oil().copy().diameter(2).build(),
                V3SolveControl.UNBOUNDED, new AtomicReference<>()));
    }

    /** What a third solve, on the efficiencies the second's profile implies, moves of a gas in the treated gas. */
    private static void assertThirdPassMoves(V3AbsorberEfficiencies.Solved solved, String gas, double most) {
        var third = assertInstanceOf(V3ColumnOutcome.Success.class, V3ColumnCalculator.calculateWithStrategy(
                solved.profile().input().withTrayEfficiencies(solved.implied()), V3SolveControl.UNBOUNDED, V3SolveStrategy.DRIFT_SPEC,
                solved.profile(), V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO));
        int c = solved.profile().input().componentBasis().componentIds().indexOf(gas);
        double after = third.result().warmSeed().orElseThrow().vapor()[1][c], before = left(solved, gas);
        System.out.printf(Locale.ROOT, "A1.5: %s left %.5g mol/s, a third pass %.5g%n", gas, before, after);
        assertEquals(before, after, most * before);
    }

    private static V3AbsorberEfficiencies.Solved solve(V3ColumnInput input) {
        var solved = new AtomicReference<V3AbsorberEfficiencies.Solved>();
        var outcome = V3AbsorberEfficiencies.solve(input.copy().diameter(2).build(), V3SolveControl.UNBOUNDED, solved);
        assertNotNull(solved.get(), outcome::toString);
        assertTrue(solved.get().success().result().acceptanceAudit().accepted());
        assertTrue(solved.get().success().result().trayHydraulics().orElseThrow().maximumFloodFraction() < 0.5);
        System.out.println("A1.5: used " + solved.get().used().trays() + "\nA1.5: implied " + solved.get().implied().trays());
        return solved.get();
    }

    private static double left(V3AbsorberEfficiencies.Solved solved, String gas) {
        return solved.profile().vapor()[1][solved.profile().input().componentBasis().componentIds().indexOf(gas)];
    }

    private static double treated(V3AbsorberEfficiencies.Solved solved, String gas) {
        return left(solved, gas) / java.util.Arrays.stream(solved.profile().vapor()[1]).sum();
    }
}
