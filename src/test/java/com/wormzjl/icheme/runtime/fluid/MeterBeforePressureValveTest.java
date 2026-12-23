package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.EAST;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A line's flow set upstream of a valve that holds its upstream pressure (batch 2026-12-23-test-world-hydroprocessing, fault 8):
 * the meter or the set-flow mover fixes the flow and the valve the pressure of the pipe between them, both at once. Downstream of
 * the valve a meter shares that one flow with it, and the lower of the two wins as before (owner decision 2026-11-02).
 */
class MeterBeforePressureValveTest {
    private static final double SUPPLY = 60e5, SET = 54e5, BORE = .1;

    private static FlowControl.ControlValve meter(double kg, int id) {
        return new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, kg, new UUID(4, id), 1);
    }

    private static FlowControl.ControlValve holds(double pressure, int id) {
        return new FlowControl.ControlValve(FlowControl.ValveSource.PRESSURE, pressure, new UUID(4, id), 1);
    }

    /** A generator, {@code devices} with a pipe between each two, a void at 2 bar; what the line carries, kg/s, and each pipe's pressure behind a device. */
    private static double[] line(String fluid, double supply, FlowControl... devices) {
        var w = new EventPathWorld();
        double[] n = new double[w.model.components().size()];
        n[w.model.components().indexOf(fluid)] = 1;
        w.place(1, 66, 0, Kind.PIPE, EAST, BORE);
        w.place(0, 66, 0, Kind.GENERATOR, EAST, new FluidDeviceSpec(1, 313.15, supply, n), BORE);
        int x = 2;
        long[] ids = new long[devices.length];
        for (int k = 0; k < devices.length; k++) {
            var kind = devices[k] instanceof FlowControl.Pump ? Kind.PUMP : devices[k] instanceof FlowControl.Compressor ? Kind.COMPRESSOR : Kind.VALVE;
            ids[k] = w.place(x++, 66, 0, kind, EAST, devices[k], null, BORE);
            w.place(x++, 66, 0, Kind.PIPE, EAST, BORE);
        }
        long sink = w.place(x, 66, 0, Kind.VOID, EAST, new FluidDeviceSpec(1, 313.15, 2e5, n), BORE);
        w.runTo(1000);
        assertTrue(w.held.isEmpty(), () -> fluid + ": " + w.held);
        var graph = w.coordinator.presentation(w.registry.owner(sink)).graph();
        var flows = w.coordinator.presentation(w.registry.owner(sink)).lastResult().orElseThrow().averageMassFlows();
        double[] out = new double[1 + devices.length];
        for (int e = 0; e < graph.pipes().size(); e++) {
            long from = graph.reservoirs().get(graph.pipes().get(e).first()).id();
            for (int k = 0; k < ids.length; k++)
                if (from == ids[k] && graph.pipes().get(e).control().getClass() == devices[k].getClass()) {
                    out[0] = flows[e];
                    out[1 + k] = graph.reservoirs().get(graph.pipes().get(e).first()).state().pressure();
                }
        }
        System.out.printf(Locale.ROOT, "METER_PRESSURE %s %s: %s%n", fluid, List.of(devices).stream().map(d -> d.getClass().getSimpleName()).toList(), java.util.Arrays.toString(out));
        return out;
    }

    @Test
    void theMeterSetsTheFlowAndTheValveThePressureBetweenThem() {
        for (var fluid : List.of("Hydrogen", "Water", "crude_pc04"))
            for (double set : new double[]{SET, 20e5}) {
                double kg = fluid.equals("Hydrogen") ? .1 : 1;
                var got = line(fluid, SUPPLY, meter(kg, 1), holds(set, 2));
                assertEquals(kg, got[0], 1e-6 * kg, fluid + "'s flow");
                assertEquals(set, got[2], 1e-3 * set, fluid + ": the pipe between them");
            }
    }

    @Test
    void aMeterBehindTheValveStillSharesItsFlow() {
        var got = line("Hydrogen", SUPPLY, holds(SET, 1), meter(.1, 2));
        assertEquals(.1, got[0], 1e-7, "the meter's target is the lower flow");
        assertTrue(got[1] > SET, "and the valve stands open, its node above its set: " + got[1]);
    }

    @Test
    void metersOnBothSidesOfTheValve() {
        var ahead = line("Hydrogen", SUPPLY, meter(.05, 1), holds(SET, 2), meter(.1, 3));
        assertEquals(.05, ahead[0], 1e-7, "the first meter is the lower");
        assertEquals(SET, ahead[2], 1e-3 * SET, "and the valve holds the pipe behind it");
        var behind = line("Hydrogen", SUPPLY, meter(.1, 1), holds(SET, 2), meter(.05, 3));
        assertEquals(.05, behind[0], 1e-7, "the last meter is the lower");
        assertTrue(behind[2] > SET, "and the valve stands open: " + behind[2]);
    }

    /** Two valves and two meters in turn: a meter opens every pressure valve ahead of it, and only those. */
    @Test
    void aMeterOpensThePressureValvesAheadOfItAlone() {
        var first = line("Hydrogen", SUPPLY, holds(SET, 1), meter(.05, 2), holds(20e5, 3), meter(.1, 4));
        assertEquals(.05, first[0], 1e-7, "the first meter is the lower");
        assertTrue(first[1] > SET, "the valve ahead of it stands open: " + first[1]);
        assertEquals(20e5, first[3], 1e-3 * 20e5, "the valve behind it holds its node");
        var last = line("Hydrogen", SUPPLY, holds(SET, 1), meter(.1, 2), holds(20e5, 3), meter(.05, 4));
        assertEquals(.05, last[0], 1e-7, "the last meter is the lower");
        assertTrue(last[1] > SET && last[3] > 20e5, "both valves stand open: " + last[1] + ", " + last[3]);
    }

    /** More than the source gives through the line to the valve's set pressure: the meter stands open and the valve still holds. */
    @Test
    void aMeterAskedForMoreThanTheSourceGives() {
        for (var fluid : List.of("Hydrogen", "Water")) {
            var got = line(fluid, SUPPLY, meter(1000, 1), holds(SET, 2));
            assertTrue(got[0] > 0 && got[0] < 1000, fluid + ": what the line carries " + got[0]);
            assertTrue(got[2] >= SET * (1 - 1e-3), fluid + ": the valve lets its node no lower than its set " + got[2]);
        }
    }

    @Test
    void aSetFlowMoverAheadOfTheValve() {
        var gas = line("Hydrogen", 40e5, new FlowControl.Compressor(.01, 3), holds(SET, 2));
        assertTrue(gas[0] > 0, "the compressor runs");
        assertEquals(SET, gas[2], 1e-3 * SET, "the compressor's discharge");
        var water = line("Water", 10e5, new FlowControl.Pump(.002, 60e5, true), holds(SET, 2));
        assertTrue(water[0] > 0, "the pump runs");
        assertEquals(SET, water[2], 1e-3 * SET, "the pump's discharge");
    }
}
