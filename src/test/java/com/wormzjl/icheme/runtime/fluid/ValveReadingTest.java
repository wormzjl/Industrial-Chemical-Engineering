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

    /**
     * A pipe joined to a running line compiles its network anew, which has no result until it has solved: until then its
     * pipes and its valve read the last sample, as a transmitter holds it, so no permissive on them trips (batch
     * 2026-12-23-test-world-hydroprocessing, fault 77: a reading of the rebuilt network was none, a bad signal for one scan).
     */
    @Test
    void aPipeJoinedToARunningLineBlanksNoReading() {
        var w = new EventPathWorld();
        var preset = FluidPresetCatalog.resolve(w.catalog).stream().filter(p -> p.id().equals("icheme:medium_crude")).findFirst().orElseThrow();
        w.place(0, Y, 0, Kind.GENERATOR, PhysicalFluidTopology.Direction.EAST, new FluidDeviceSpec(1, 350, 10e5, preset.moleFractions()), .05);
        w.place(5, Y, 0, Kind.VOID, PhysicalFluidTopology.Direction.EAST, new FluidDeviceSpec(1, 350, 2e5, preset.moleFractions()), .05);
        long valve = w.place(2, Y, 0, Kind.VALVE, PhysicalFluidTopology.Direction.EAST,
                new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, .5, new UUID(16, 1), 1), null, .05);
        long[] pipes = new long[3];
        for (int k = 0; k < 3; k++) pipes[k] = w.place(new int[] {1, 3, 4}[k], Y, 0, Kind.PIPE, PhysicalFluidTopology.Direction.EAST, .05);
        w.runTo(400);
        assertTrue(w.held.isEmpty(), "held: " + w.held);
        long line = w.registry.owner(valve);
        var ids = new long[] {valve, pipes[0], pipes[1], pipes[2]};
        var before = new FluidWorldAuthority.InstrumentReading[ids.length];
        for (int k = 0; k < ids.length; k++) before[k] = w.registry.pipeReading(ids[k]);
        assertEquals(.5, Math.abs(before[2].massFlow()), 1e-6);

        // A vessel on a branch of the running line: another network, with nothing solved yet.
        w.place(3, Y, 1, Kind.PIPE, PhysicalFluidTopology.Direction.SOUTH, .05);
        w.place(3, Y, 2, Kind.VOID, PhysicalFluidTopology.Direction.SOUTH, new FluidDeviceSpec(1, 350, 2e5, preset.moleFractions()), .05);
        var rebuilt = new boolean[1];
        w.beforeSolves = () -> {
            Long now = w.registry.owner(valve);
            if (now == null || now == line || w.coordinator.lastResult(now).isPresent()) return;
            rebuilt[0] = true;
            for (int k = 0; k < ids.length; k++) {
                var held = w.registry.pipeReading(ids[k]);
                assertNotNull(held, "device " + ids[k] + " reads nothing");
                assertEquals(before[k].massFlow(), held.massFlow(), 1e-3 * .5, "device " + ids[k]);
                assertEquals(before[k].pressure(), held.pressure(), 1e-3 * before[k].pressure(), "device " + ids[k]);
            }
        };
        w.runTo(900);
        assertTrue(rebuilt[0], "the line was compiled anew");
        long now = w.registry.owner(valve);
        assertTrue(w.coordinator.lastResult(now).isPresent());
        assertTrue(w.coordinator.before(now).isEmpty(), "the old samples go with the first result");
        assertTrue(w.held.isEmpty(), "held: " + w.held);
    }
}
