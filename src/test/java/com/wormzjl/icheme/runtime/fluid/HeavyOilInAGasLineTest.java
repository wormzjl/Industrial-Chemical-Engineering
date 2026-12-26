package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * T3 of {@code ABSORBER_EQUIPMENT_REVIEW.md} (batch 2026-12-25-amine-absorption): a trace of the heaviest cut in a gas at 45 °C stops the
 * gas's whole line. A source, a pipe, a valve set to 0.6 kg/s and a void 5 bar lower: hydrogen alone, then with 10 mg/kg and more of a cut.
 */
class HeavyOilInAGasLineTest {
    private static final double SET = .6;

    /** The flow of the line after half a minute, kg/s; {@code share} kg of {@code cut} per kg of hydrogen. */
    private static double flow(String cut, double share) {
        var world = new EventPathWorld();
        var axis = world.model.components();
        double[] gas = new double[axis.size()];
        int hydrogen = axis.indexOf("Hydrogen"), oil = axis.indexOf(cut);
        gas[hydrogen] = 1;
        gas[oil] = share * world.model.molecularWeight(hydrogen) / world.model.molecularWeight(oil);
        var spec = new FluidDeviceSpec(1, 318.15, 52e5, gas);
        var state = world.model.flashTP(318.15, 52e5, gas.clone(), () -> {});
        long source = world.place(0, 64, 0, Kind.GENERATOR, Direction.EAST, spec, .2);
        world.place(1, 64, 0, Kind.PIPE, Direction.EAST, spec, .2);
        world.place(2, 64, 0, Kind.VALVE, Direction.EAST, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, SET, new UUID(5, 1), 1), spec, .2);
        world.place(3, 64, 0, Kind.PIPE, Direction.EAST, spec, .2); // a valve joins no void without a pipe between
        world.place(4, 64, 0, Kind.VOID, Direction.EAST, new FluidDeviceSpec(1, 318.15, 47e5, gas), .2);
        world.runTo(600);
        long line = world.registry.owner(source);
        var snapshot = world.entries().stream().map(e -> e.snapshot()).filter(s -> s.id() == line).findFirst().orElseThrow();
        double kilograms = snapshot.lastResult().orElseThrow().averageMassFlows()[0];
        System.out.printf(Locale.ROOT, "HEAVY_OIL %s, %.0f mg/kg: %.4f kg/s, liquid %.1e of the volume; %s%n", cut, 1e6 * share, kilograms, state.condensedVolume() / state.volume(), snapshot.status());
        return kilograms;
    }

    @Test
    void aTraceOfHeavyOilLetsTheGasPass() {
        var stopped = new ArrayList<String>();
        for (String cut : List.of("crude_pc10", "crude_pc11", "crude_pc12")) for (double share : new double[] {0, 10e-6, 2e-3, .02}) {
            double kilograms = flow(cut, share);
            if (Math.abs(kilograms - SET) > .01 * SET) stopped.add(String.format(Locale.ROOT, "%s, %.0f mg/kg: %.4f kg/s", cut, 1e6 * share, kilograms));
        }
        assertEquals(List.of(), stopped, "the gas passes its set flow");
    }
}
