package com.wormzjl.icheme.science.column.v3;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;

/** A boiled column on the rate law's trays (S54 of batch 2026-12-25-amine-absorption): what a stripper's trays do, how the passes end, and what stands where one fails. */
final class V3RatedTraysTest {
    private static V3ColumnOutcome pass(V3ColumnInput input, V3NeuralSeed from) {
        return V3ColumnCalculator.calculateWithStrategy(input, V3SolveControl.UNBOUNDED, V3SolveStrategy.AGGRESSIVE, from, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO);
    }

    private static V3ColumnOutcome solve(V3ColumnInput input, V3NeuralSeed warm, BiFunction<V3ColumnInput, V3NeuralSeed, V3ColumnOutcome> pass) {
        return MaterialRuntime.pinned(input.packageId(), () -> V3RatedTrays.solve(input, warm, pass));
    }

    private static V3NeuralSeed profile(V3ColumnOutcome outcome) {
        return assertInstanceOf(V3ColumnOutcome.Success.class, outcome, outcome::toString).result().warmSeed().orElseThrow();
    }

    /** mg of the component at {@code c} per kg of the sump's water. */
    private static double left(V3NeuralSeed profile, int c, double molarMass) {
        double[] sump = profile.liquid()[profile.liquid().length - 1];
        return sump[c] / (sump[V3SourWaterTestInputs.WATER] * V3SourWaterTestInputs.WATER_KG_PER_MOL) * molarMass * 1e3;
    }

    /**
     * The reference stripper. Its ammonia meets the gas film. Its hydrogen sulfide passes its proton at once, but its ions must cross the liquid film, and the
     * thin water carries few: four to six tenths of the way to equilibrium a tray. Carbon dioxide is held back in the liquid, for it reacts slowly. Both hold ammonia with them.
     */
    @Test
    void aStrippersGasesAreFilmLimited() {
        double[][] left = new double[2][];
        for (int k = 0; k < 2; k++) {
            var request = (k == 0 ? V3SourWaterTestInputs.reference(3) : V3SourWaterTestInputs.stripper(V3SourWaterTestInputs.moles(.3, .1, .1, 0), 95, 10, 1.6, 3, V3Chemistry.WATER)).copy().diameter(1.2).build();
            var equal = profile(pass(request, null));
            var passes = new ArrayList<V3ColumnInput>();
            var rated = profile(solve(request, null, (input, from) -> {
                passes.add(input);
                return pass(input, from);
            }));
            var trays = rated.input().trayEfficiencies();
            left[k] = new double[] {left(equal, V3SourWaterTestInputs.AMMONIA, 17.031), left(rated, V3SourWaterTestInputs.AMMONIA, 17.031)};
            System.out.printf(Locale.ROOT, "RATED stripper %d: ammonia %.1f mg/kg on equilibrium trays, %.1f on rated, after %d passes; tray 5: %s %s%n", k, left[k][0], left[k][1], passes.size(), trays.componentIds(), trays.trays().get(4));
            assertNull(passes.getFirst().trayEfficiencies(), "without a profile the first is on equilibrium trays");
            assertTrue(passes.size() <= 4, passes.size() + " passes");
            assertTrue(V3AbsorberEfficiencies.apart(trays, V3AbsorberEfficiencies.of(rated)) < V3AbsorberEfficiencies.SETTLED_EFFICIENCY);
            for (int tray = 2; tray <= 10; tray++) {
                assertEquals(.95, trays.at(tray, trays.componentIds().indexOf("Ammonia")), .01);
                assertEquals(.52, trays.at(tray, trays.componentIds().indexOf("HydrogenSulfide")), .12);
                assertTrue(trays.at(tray, trays.componentIds().indexOf("CarbonDioxide")) < .15);
            }
            assertEquals(k == 0 ? .416 : .494, trays.at(2, trays.componentIds().indexOf("HydrogenSulfide")), .01);
            assertEquals(k == 0 ? .550 : .618, trays.at(5, trays.componentIds().indexOf("HydrogenSulfide")), .01);
            // The next solve of a running column starts on what its last profile implies, and is one pass.
            var again = new ArrayList<V3ColumnInput>();
            solve(request, rated, (input, from) -> {
                again.add(input);
                return pass(input, from);
            });
            assertEquals(1, again.size());
        }
        assertEquals(1.52, left[0][1] / left[0][0], .03);
        assertEquals(2.3, left[1][1] / left[1][0], .15);
    }

    /** Without a diameter there is no tray to read, and an oil's trays are equilibrium trays: one pass, as asked, to the bit. */
    @Test
    void whatTheLawDoesNotReadIsOnePass() {
        for (var request : List.of(V3SourWaterTestInputs.reference(3), V3TestInputs.mediumCrudeDry().copy().diameter(7).build())) {
            var asked = new ArrayList<V3ColumnInput>();
            var rated = profile(solve(request, null, (input, from) -> {
                asked.add(input);
                return pass(input, from);
            }));
            assertEquals(1, asked.size(), request.packageId());
            assertSame(request, asked.getFirst());
            var alone = profile(MaterialRuntime.pinned(request.packageId(), () -> pass(request, null)));
            assertNull(rated.input().trayEfficiencies());
            assertArrayEquals(alone.temperatures(), rated.temperatures(), 0);
            for (int node = 0; node < alone.liquid().length; node++) {
                assertArrayEquals(alone.liquid()[node], rated.liquid()[node], 0, "node " + node);
                assertArrayEquals(alone.vapor()[node], rated.vapor()[node], 0, "node " + node);
            }
        }
    }

    /** A pass that fails leaves the one before, with a word; a warm start that fails gives way to equilibrium trays; a failure there is the request's. */
    @Test
    void anAcceptedPassOutlivesAFailedOne() {
        var request = V3SourWaterTestInputs.reference(3).copy().diameter(1.2).build();
        var failure = V3SolveReport.terminalFailure(V3SolverFailureCode.NONCONVERGENCE, "not this time", "test", List.of());
        var kept = assertInstanceOf(V3ColumnOutcome.Success.class, solve(request, null, (input, from) -> input.trayEfficiencies() == null ? pass(input, from) : failure));
        assertNull(kept.result().warmSeed().orElseThrow().input().trayEfficiencies());
        assertTrue(kept.toString().contains("have not settled: solve 2"), "the notice");
        var rated = profile(solve(request, null, V3RatedTraysTest::pass));
        int[] asked = {0};
        profile(solve(request, rated, (input, from) -> asked[0]++ == 0 ? failure : pass(input, from)));
        assertTrue(asked[0] > 2);
        assertSame(failure, solve(request, null, (input, from) -> failure));
        // The rise in pressure answers null where it does not reach its request.
        assertNull(solve(request, null, (input, from) -> null));
        assertNull(solve(request, rated, (input, from) -> null));
        assertInstanceOf(V3ColumnOutcome.Success.class, solve(request, null, (input, from) -> input.trayEfficiencies() == null ? pass(input, from) : null));
    }
}
