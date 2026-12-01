package com.wormzjl.icheme.runtime.instrument;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;

/**
 * A composition sensor's readings (batch 2026-12-01-control-system, brief 6, section 6.3): the mole, mass and volume shares
 * of committed contents, a compound's volume by rule B. The real state is the brief's: methane 2, n-hexane 3, toluene 1 and
 * water 4 mol flashed at 320 K and 5 bar on the network package.
 */
class CompositionReadingTest {
    private static final String[] IDS = {"Methane", "N-hexane", "Toluene", "Water"};

    /** The flashed state's rows as a vessel's view gives them (FluidView.State.from): oil, aqueous, gas. */
    private record Contents(FluidThermodynamics model, double t, double p, double[][] moles, double[] volumes, List<String> axis) {
        IntFunction<double[]> vbar(AtomicInteger asked) {
            return r -> {
                asked.incrementAndGet();
                return model.partialMolarVolumes(t, p, moles, r);
            };
        }
    }

    private static Contents contents() {
        var model = FluidTestSupport.networkModel();
        var axis = model.components();
        double[] feed = new double[axis.size()];
        double[] amounts = {2, 3, 1, 4};
        for (int k = 0; k < IDS.length; k++) feed[axis.indexOf(IDS[k])] = amounts[k];
        var state = model.flashTP(320, 5e5, feed, () -> {});
        double[][] moles = {state.labelAmountsView(FluidThermodynamics.OIL).clone(), state.labelAmountsView(FluidThermodynamics.AQUEOUS).clone(), state.vaporAmounts()};
        double[] volumes = {state.labelVolume(FluidThermodynamics.OIL), state.labelVolume(FluidThermodynamics.AQUEOUS), state.vaporVolume()};
        return new Contents(model, state.temperature(), state.pressure(), moles, volumes, axis);
    }

    private static Sensor.Channel compound(String id, Sensor.Phase phase, Sensor.Basis basis) {
        return new Sensor.Channel(Sensor.Subject.COMPOUND, phase, basis, id);
    }

    private static double read(Contents c, Sensor.Channel channel, AtomicInteger asked) {
        return CompositionReading.value(channel, c.moles(), c.volumes(), c.model().molecularWeights(), c.axis(), c.vbar(asked));
    }

    /** Section 6.3's table: each row's volume, and each compound's mole and volume share of the row. */
    @Test
    void theTablesOfTheBriefOnTheRealState() {
        var c = contents();
        double[] volume = {4.931100695e-4, 7.183905453e-5, 1.136102636e-2};
        double[][] mole = {{0.017253, 0.727641, 0.253300, 0.001806}, {0.000088, 0.000003, 0.000049, 0.999860}, {0.890069, 0.080114, 0.007384, 0.022433}};
        double[][] share = {{0.008777, 0.773526, 0.217122, 0.000575}, {0.000185, 0.000022, 0.000300, 0.999493}, {0.899194, 0.072688, 0.006688, 0.021430}};
        var phases = new Sensor.Phase[] {Sensor.Phase.OIL, Sensor.Phase.AQUEOUS, Sensor.Phase.GAS};
        var asked = new AtomicInteger();
        for (int r = 0; r < 3; r++) {
            assertEquals(volume[r], c.volumes()[r], 1e-5 * volume[r], "row " + r + " volume");
            for (int k = 0; k < IDS.length; k++) {
                assertEquals(mole[r][k], read(c, compound(IDS[k], phases[r], Sensor.Basis.MOLE), asked), 1e-5, phases[r] + " " + IDS[k] + " mol");
                assertEquals(share[r][k], read(c, compound(IDS[k], phases[r], Sensor.Basis.VOLUME), asked), 1e-5, phases[r] + " " + IDS[k] + " vol");
            }
        }
        double oil = read(c, new Sensor.Channel(Sensor.Subject.PHASE, Sensor.Phase.OIL, Sensor.Basis.VOLUME, ""), asked);
        double aqueous = read(c, new Sensor.Channel(Sensor.Subject.PHASE, Sensor.Phase.AQUEOUS, Sensor.Basis.VOLUME, ""), asked);
        double gas = read(c, new Sensor.Channel(Sensor.Subject.PHASE, Sensor.Phase.GAS, Sensor.Basis.VOLUME, ""), asked);
        double cut = read(c, new Sensor.Channel(Sensor.Subject.WATER_CUT, Sensor.Phase.LIQUIDS, Sensor.Basis.VOLUME, ""), asked);
        assertEquals(0.041348, oil, 1e-5);
        assertEquals(0.006024, aqueous, 1e-5);
        assertEquals(0.952629, gas, 1e-5);
        assertEquals(0.127160, cut, 1e-5);
        System.out.printf("composition: phase volume shares oil %.6f aqueous %.6f gas %.6f, water cut %.6f%n", oil, aqueous, gas, cut);
    }

    /** A compound's volume shares of one row sum to 1; every channel's value is in [0, 1]. */
    @Test
    void sharesOfARowSumToOneAndEveryValueIsAFraction() {
        var c = contents();
        var asked = new AtomicInteger();
        for (var phase : Sensor.Phase.values()) {
            double sum = 0;
            for (var id : IDS) sum += read(c, compound(id, phase, Sensor.Basis.VOLUME), asked);
            assertEquals(1, sum, 1e-12, phase + ": volume shares");
            for (var basis : Sensor.Basis.values()) {
                double moles = 0;
                for (var id : c.axis()) {
                    double value = read(c, compound(id, phase, basis), asked);
                    assertTrue(value >= 0 && value <= 1, phase + " " + basis + " " + id + " " + value);
                    moles += value;
                }
                assertEquals(1, moles, 1e-12, phase + " " + basis + ": every compound's share");
            }
        }
        for (var basis : Sensor.Basis.values()) {
            double all = 0;
            for (var phase : new Sensor.Phase[] {Sensor.Phase.OIL, Sensor.Phase.AQUEOUS, Sensor.Phase.GAS})
                all += read(c, new Sensor.Channel(Sensor.Subject.PHASE, phase, basis, ""), asked);
            assertEquals(1, all, 1e-12, basis + ": the phases' shares");
            double cut = read(c, new Sensor.Channel(Sensor.Subject.WATER_CUT, Sensor.Phase.LIQUIDS, basis, ""), asked);
            assertTrue(cut > 0 && cut < 1, basis + " water cut " + cut);
        }
        assertTrue(Double.isNaN(read(c, compound("Unobtainium", Sensor.Phase.OIL, Sensor.Basis.MOLE), asked)), "a compound the list does not hold");
    }

    /** Mole and mass channels never evaluate; a volume channel on a compound evaluates once a row it reads. */
    @Test
    void onlyAVolumeChannelEvaluatesOnceARow() {
        var c = contents();
        boolean enabled = SolverDiagnostics.ENABLED;
        SolverDiagnostics.ENABLED = true;
        try {
            SolverDiagnostics.compositionEvaluations.reset();
            long tangents = SolverDiagnostics.jacobianTangentsBuilt.sum();
            var asked = new AtomicInteger();
            for (var basis : new Sensor.Basis[] {Sensor.Basis.MOLE, Sensor.Basis.MASS}) {
                read(c, compound("Toluene", Sensor.Phase.OVERALL, basis), asked);
                read(c, new Sensor.Channel(Sensor.Subject.PHASE, Sensor.Phase.GAS, basis, ""), asked);
                read(c, new Sensor.Channel(Sensor.Subject.WATER_CUT, Sensor.Phase.LIQUIDS, basis, ""), asked);
            }
            read(c, new Sensor.Channel(Sensor.Subject.PHASE, Sensor.Phase.GAS, Sensor.Basis.VOLUME, ""), asked);
            assertEquals(0, asked.get());
            assertEquals(0, SolverDiagnostics.compositionEvaluations.sum());
            read(c, compound("Toluene", Sensor.Phase.OVERALL, Sensor.Basis.VOLUME), asked);
            assertEquals(3, asked.get(), "one a row");
            assertEquals(3, SolverDiagnostics.compositionEvaluations.sum());
            read(c, compound("Water", Sensor.Phase.AQUEOUS, Sensor.Basis.VOLUME), asked);
            assertEquals(4, asked.get());
            assertEquals(4, SolverDiagnostics.compositionEvaluations.sum());
            assertEquals(tangents, SolverDiagnostics.jacobianTangentsBuilt.sum(), "no solver counter moves");
        } finally {
            SolverDiagnostics.ENABLED = enabled;
        }
    }

    /** Rule B's steps on made rows: water the rest; no water; water's rest below 0; no partial volumes. */
    @Test
    void ruleBOnMadeRows() {
        // Step 2: water takes the rest of the row's volume.
        assertArrayEquals(new double[] {1e-4, 1e-4, 3e-4}, CompositionReading.rowVolumes(new double[] {1, 1, 1}, 5e-4, new double[] {1e-4, 1e-4, 0}, 2), 1e-18);
        // Step 3: a row without water, or a list without water, shares its volume in proportion to n vbar.
        assertArrayEquals(new double[] {2e-4, 8e-4, 0}, CompositionReading.rowVolumes(new double[] {1, 2, 0}, 1e-3, new double[] {1e-4, 2e-4, 5e-5}, 2), 1e-18);
        assertArrayEquals(new double[] {2e-4, 8e-4}, CompositionReading.rowVolumes(new double[] {1, 2}, 1e-3, new double[] {1e-4, 2e-4}, -1), 1e-18);
        // Step 4: water's rest below 0: water is 0, the others take the row's volume.
        assertArrayEquals(new double[] {2.5e-4, 2.5e-4, 0}, CompositionReading.rowVolumes(new double[] {1, 1, 1}, 5e-4, new double[] {3e-4, 3e-4, 1e-5}, 2), 1e-18);
        // Step 5: no tangent: a volume channel is unavailable, a mole channel is not.
        double[][] moles = {{1, 1, 1}, {0, 0, 0}, {0, 0, 0}};
        double[] volumes = {5e-4, 0, 0};
        var axis = List.of("Methane", "Toluene", "Water");
        double[] weights = {.016, .092, .018};
        var water = new Sensor.Channel(Sensor.Subject.COMPOUND, Sensor.Phase.OIL, Sensor.Basis.VOLUME, "Water");
        assertTrue(Double.isNaN(CompositionReading.value(water, moles, volumes, weights, axis, r -> null)));
        assertEquals(.6, CompositionReading.value(water, moles, volumes, weights, axis, r -> new double[] {1e-4, 1e-4, 0}), 1e-15);
        assertEquals(1 / 3.0, CompositionReading.value(new Sensor.Channel(Sensor.Subject.COMPOUND, Sensor.Phase.OIL, Sensor.Basis.MOLE, "Water"), moles, volumes, weights, axis, r -> null), 1e-15);
        // An empty phase has no share.
        assertTrue(Double.isNaN(CompositionReading.value(new Sensor.Channel(Sensor.Subject.COMPOUND, Sensor.Phase.GAS, Sensor.Basis.MOLE, "Water"), moles, volumes, weights, axis, r -> null)));
        assertTrue(Double.isNaN(CompositionReading.value(new Sensor.Channel(Sensor.Subject.PHASE, Sensor.Phase.GAS, Sensor.Basis.MOLE, ""), new double[3][3], new double[3], weights, axis, r -> null)));
    }
}
