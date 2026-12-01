package com.wormzjl.icheme.runtime.instrument;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.PipeTransfer;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A composition sensor's readings off a view (batch 2026-12-01-control-system, brief 6, section 6.5): one a channel, by its
 * tag; a vessel's state, a pipe's passing contents; no flow keeps the last value; one committed state is evaluated once.
 */
class CompositionSensorReadingTest {
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();
    private static final List<String> AXIS = MODEL.components();
    private static final Sensor.Channel TOLUENE = new Sensor.Channel(Sensor.Subject.COMPOUND, Sensor.Phase.OVERALL, Sensor.Basis.VOLUME, "Toluene");
    private static final Sensor.Channel GAS = new Sensor.Channel(Sensor.Subject.PHASE, Sensor.Phase.GAS, Sensor.Basis.MASS, "");
    private static final Sensor.Channel CUT = new Sensor.Channel(Sensor.Subject.WATER_CUT, Sensor.Phase.LIQUIDS, Sensor.Basis.VOLUME, "");

    /** The brief's state: methane 2, n-hexane 3, toluene 1 and water 4 mol at 320 K and 5 bar. */
    private static FluidThermodynamics.State flashed() {
        double[] feed = new double[AXIS.size()];
        String[] ids = {"Methane", "N-hexane", "Toluene", "Water"};
        double[] amounts = {2, 3, 1, 4};
        for (int k = 0; k < ids.length; k++) feed[AXIS.indexOf(ids[k])] = amounts[k];
        return MODEL.flashTP(320, 5e5, feed, () -> {});
    }

    private static double[][] rows(FluidThermodynamics.State s) {
        return new double[][] {s.labelAmountsView(FluidThermodynamics.OIL).clone(), s.labelAmountsView(FluidThermodynamics.AQUEOUS).clone(), s.vaporAmounts()};
    }

    private static double[] volumes(FluidThermodynamics.State s) {
        return new double[] {s.labelVolume(FluidThermodynamics.OIL), s.labelVolume(FluidThermodynamics.AQUEOUS), s.vaporVolume()};
    }

    private static FluidView vessel(FluidThermodynamics.State s, long tick) {
        var state = new FluidView.State(s.pressure(), s.temperature(), s.volume(), s.mass(), volumes(s), rows(s), SolidInventory.EMPTY, 1);
        return new FluidView(5, 0, tick, tick, "READY", state, 0, List.of());
    }

    private static double expected(FluidThermodynamics.State s, Sensor.Channel c) {
        double[][] n = rows(s);
        return CompositionReading.value(c, n, volumes(s), MODEL.molecularWeights(), AXIS, r -> MODEL.partialMolarVolumes(s.temperature(), s.pressure(), n, r));
    }

    @Test
    void aVesselReadsEachChannelByItsTagAndEvaluatesOneCommittedStateOnce() {
        var s = flashed();
        var sensor = new Sensor.Installed(new Instrument.Key(5, Sensor.SAMPLE_TAP), new UUID(0x5e, 7), 2, Sensor.Kind.COMPOSITION, List.of(TOLUENE, GAS, CUT));
        Map<UUID, Sensor.Reading> samples = new HashMap<>();
        boolean enabled = SolverDiagnostics.ENABLED;
        SolverDiagnostics.ENABLED = true;
        try {
            SolverDiagnostics.compositionEvaluations.reset();
            var readings = Sensor.readComposition(sensor, vessel(s, 100), null, samples, MODEL, AXIS);
            assertEquals(3, readings.size());
            assertEquals(3, SolverDiagnostics.compositionEvaluations.sum(), "one evaluation a row, shared by the channels");
            var channels = List.of(TOLUENE, GAS, CUT);
            for (int i = 0; i < 3; i++) {
                var r = readings.get(i);
                assertEquals(channels.get(i).tag(sensor.instance()), r.instance());
                assertEquals(Sensor.Kind.COMPOSITION, r.kind());
                assertEquals(Sensor.SAMPLE_TAP, r.mount());
                assertEquals(Instrument.Availability.AVAILABLE, r.availability());
                assertEquals(1, r.span());
                assertEquals(0, r.secondary());
                assertEquals(100, r.tick());
                assertEquals(expected(s, channels.get(i)), r.value(), 0);
                assertEquals(Sensor.Unit.FRACTION, r.unit());
                samples.put(r.instance(), r);
            }
            SolverDiagnostics.compositionEvaluations.reset();
            assertEquals(readings, Sensor.readComposition(sensor, vessel(s, 100), null, samples, MODEL, AXIS), "the same tick, the same readings");
            assertEquals(0, SolverDiagnostics.compositionEvaluations.sum(), "no second evaluation of one committed state");
            var later = Sensor.readComposition(sensor, vessel(s, 200), null, samples, MODEL, AXIS);
            assertEquals(3, SolverDiagnostics.compositionEvaluations.sum());
            assertEquals(200, later.getFirst().tick());
        } finally {
            SolverDiagnostics.ENABLED = enabled;
        }
        // An empty vessel, and a sensor without channels.
        assertEquals(Instrument.Availability.UNAVAILABLE, Sensor.readComposition(sensor, new FluidView(5, 0, 300, 300, "EMPTY", null, 0, List.of()), null, Map.of(), MODEL, AXIS).getFirst().availability());
        assertEquals(List.of(), Sensor.readComposition(new Sensor.Installed(sensor.key(), sensor.instance(), 2, Sensor.Kind.COMPOSITION), vessel(s, 100), null, Map.of(), MODEL, AXIS));
    }

    @Test
    void aPipeReadsItsPassingContentsAndKeepsTheLastValueWithoutFlow() {
        var s = flashed();
        var sensor = new Sensor.Installed(new Instrument.Key(8, "pipe_north"), new UUID(0x5e, 8), 2, Sensor.Kind.COMPOSITION, List.of(TOLUENE, CUT));
        var stream = new PipeTransfer.Stream(s.mass(), rows(s), volumes(s));
        var view = new FluidView(8, 0, 100, 100, "READY", null, 0, List.of()).withPipeInfo(new FluidView.PipeInfo(stream, List.of(), false, false));
        var flowing = new FluidWorldAuthority.InstrumentReading(s.pressure(), s.temperature(), true);
        var readings = Sensor.readComposition(sensor, view, flowing, Map.of(), MODEL, AXIS);
        assertEquals(expected(s, TOLUENE), readings.get(0).value(), 0);
        assertEquals(expected(s, CUT), readings.get(1).value(), 0);
        assertEquals(Instrument.Availability.AVAILABLE, readings.get(0).availability());
        assertEquals("pipe_north", readings.get(0).mount());
        Map<UUID, Sensor.Reading> samples = new HashMap<>();
        readings.forEach(r -> samples.put(r.instance(), r));
        var later = new FluidView(8, 0, 300, 300, "READY", null, 0, List.of()).withPipeInfo(new FluidView.PipeInfo(stream, List.of(), false, false));
        var stopped = Sensor.readComposition(sensor, later, new FluidWorldAuthority.InstrumentReading(s.pressure(), s.temperature(), false), samples, MODEL, AXIS);
        for (int i = 0; i < 2; i++) {
            assertEquals(Instrument.Availability.NO_FLOW, stopped.get(i).availability());
            assertEquals(readings.get(i).value(), stopped.get(i).value(), 0);
            assertEquals(100, stopped.get(i).tick(), "the value keeps its sample's tick");
        }
        var never = Sensor.readComposition(sensor, later, null, Map.of(), MODEL, AXIS);
        assertEquals(Instrument.Availability.UNAVAILABLE, never.getFirst().availability());
        assertEquals(0, never.getFirst().value());
    }
}
