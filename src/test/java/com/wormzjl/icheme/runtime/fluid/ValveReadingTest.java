package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A valve without a flowmeter reads what it passes, and the pressure before it, whichever end of its line was built first. */
class ValveReadingTest {
    private static final int Y = 66;

    @Test
    void aValveIsReadAtItsOwnInlet() {
        for (int order = 0; order < 3; order++) {
            var w = new EventPathWorld();
            var preset = FluidPresetCatalog.resolve(w.catalog).stream().filter(p -> p.id().equals("icheme:medium_crude")).findFirst().orElseThrow();
            var from = new FluidDeviceSpec(1, 350, 10e5, preset.moleFractions());
            var to = new FluidDeviceSpec(1, 350, 2e5, preset.moleFractions());
            long valve = 0;
            for (int part = 0; part < 3; part++)
                switch ((part + order) % 3) {
                    case 0 -> w.place(5, Y, 0, Kind.VOID, PhysicalFluidTopology.Direction.EAST, to, .05);
                    case 1 -> w.place(0, Y, 0, Kind.GENERATOR, PhysicalFluidTopology.Direction.EAST, from, .05);
                    default -> valve = w.place(2, Y, 0, Kind.VALVE, PhysicalFluidTopology.Direction.EAST,
                            new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, .5, new UUID(16, 1), 1), null, .05);
                }
            for (int x : new int[] {4, 3, 1}) w.place(x, Y, 0, Kind.PIPE, PhysicalFluidTopology.Direction.EAST, .05);
            w.runTo(400);
            assertTrue(w.held.isEmpty(), "held: " + w.held);
            FluidWorldAuthority.InstrumentReading read = null;
            for (var s : w.coordinator.snapshots())
                if (s.lastResult().isPresent() && read == null) read = FluidWorldAuthority.atInlet(s.lastResult().get(), valve);
            assertNotNull(read, "order " + order);
            assertEquals(.5, read.massFlow(), 1e-6, "order " + order);
            assertTrue(read.pressure() > 9.5e5, "order " + order + ": the pressure before it, " + read.pressure());
            assertEquals(read.massFlow() / read.density(), read.volumeFlow(), 1e-12);
        }
    }
}
