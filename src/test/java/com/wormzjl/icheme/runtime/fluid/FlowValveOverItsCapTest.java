package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Fault 17 of batch 2026-12-23-test-world-hydroprocessing: a flow valve asked for more than its line passes. Hydrogen at 60 bar
 * stands before a shut valve on a 25 mm line, set then to 0.403 kg/s; three more such lines on the wide pipes behind it stay shut.
 *
 * <p>Expected: at the velocity cap of 100 m/s the line passes 4.5 kg/m3 x 4.91e-4 m2 x 100 m/s = 0.22 kg/s, so the valve stands
 * open and the line carries that. The law of the open line, without the cap, gives 3.0 kg/s, over the set: read alone it reopened
 * the valve regulating, a pass with no root, and the solve's second start began with the same valve shut as the first.
 */
class FlowValveOverItsCapTest {
    private static final int Y = 66;
    private static final double BORE = .025, WIDE = .15, RUN = .047, SET = .403;

    private static FluidDeviceSpec pure(EventPathWorld w, String compound, double t, double p) {
        double[] m = new double[w.model.components().size()];
        m[w.model.components().indexOf(compound)] = 1;
        return new FluidDeviceSpec(1, t, p, m);
    }

    private static FlowControl.ControlValve shut(int number) {
        return new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 0, new UUID(17, number), 1);
    }

    @Test
    void aMakeUpValveAskedForMoreThanItsLinePassesStandsOpenAtTheCap() {
        var w = new EventPathWorld();
        w.place(0, Y, 0, Kind.GENERATOR, EAST, pure(w, "Hydrogen", 313.15, 60e5), BORE);
        w.place(1, Y, 0, Kind.PIPE, EAST, BORE);
        long valve = w.place(2, Y, 0, Kind.VALVE, EAST, shut(1), null, BORE);
        w.place(3, Y, 0, Kind.PIPE, EAST, BORE);
        for (int x = 4; x <= 7; x++) w.place(x, Y, 0, Kind.PIPE, EAST, x == 5 ? RUN : WIDE);
        w.place(8, Y, 0, Kind.VOID, EAST, pure(w, "Nitrogen", 298.15, 101325), WIDE);
        for (int x : new int[] {4, 6, 7}) {
            w.place(x, Y, 1, Kind.PIPE, NORTH, BORE);
            w.place(x, Y, 2, Kind.VALVE, NORTH, shut(x), null, BORE);
            w.place(x, Y, 3, Kind.PIPE, NORTH, BORE);
            w.place(x, Y, 4, Kind.GENERATOR, NORTH, pure(w, "Hydrogen", 313.15, 60e5), BORE);
        }
        w.runTo(100);
        assertTrue(w.held.isEmpty(), "at rest: " + w.held);
        var was = w.registry.registrations().get(valve);
        var before = (FlowControl.ControlValve) was.device().control();
        // The same revision: a control whose settings a controller moves keeps its line, and the solve starts from the point it carries.
        var after = new FlowControl.ControlValve(before.source(), before.targetPressure(), SET, before.volumeTarget(), before.sensor(), before.revision());
        boolean counted = SolverDiagnostics.ENABLED;
        SolverDiagnostics.ENABLED = true;
        try {
            long failures = SolverDiagnostics.valveFailureOpenings.sum();
            w.registry.submit(List.of(new WorldTopologyLedger.Edit(valve, new WorldTopologyLedger.Registration(was.device().withControl(after), was.spec(), was.revision() + 1))), w.ledger.nextIdentity(), null);
            w.runTo(800);
            assertTrue(w.held.isEmpty(), "the valve opened: " + w.held);
            assertEquals(0, SolverDiagnostics.valveFailureOpenings.sum() - failures, "no pass tried to regulate more than the line passes");
        } finally {
            SolverDiagnostics.ENABLED = counted;
        }
        double in = 0;
        for (var s : w.coordinator.snapshots()) {
            var result = s.lastResult().orElseThrow();
            for (var b : result.boundaries())
                if (b.kind() == ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE)
                    for (double m : b.moles()) if (m > 0) in += m * .002016 / result.advancedSeconds();
        }
        System.out.printf("OVER_ITS_CAP %.4f kg/s for a set of %.3f%n", in, SET);
        assertEquals(.22, in, .01, "the line's cap");
    }
}
