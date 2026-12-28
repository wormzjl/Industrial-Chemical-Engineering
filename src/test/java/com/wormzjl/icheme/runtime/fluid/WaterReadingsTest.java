package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.WaterReadings;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * A water is read where its state is made, once, and the number stays with the node ({@link WaterReadings}; batch
 * 2026-12-25-amine-absorption, the cures of stage A4): a sour water flows from a supply through a tank to a drain.
 */
class WaterReadingsTest {
    private static final PhysicalFluidTopology.Direction EAST = PhysicalFluidTopology.Direction.EAST;

    @AfterEach void off() { SolverDiagnostics.ENABLED = false; SolverDiagnostics.reset(); }

    private static void count() { SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true; }

    private static long solves() { return SolverDiagnostics.waterReadings.sum() + SolverDiagnostics.speciations.sum(); }

    private static double[] sour(EventPathWorld w) {
        var names = w.model.components();
        var n = new double[names.size()];
        n[names.indexOf("Water")] = .98; n[names.indexOf("Ammonia")] = .012; n[names.indexOf("HydrogenSulfide")] = .008;
        return n;
    }

    private static EventPathWorld world() { return world(1); }

    private static EventPathWorld world(int workers) {
        var w = new EventPathWorld(workers);
        w.place(0, 64, 0, Kind.GENERATOR, EAST, new FluidDeviceSpec(1, 313.15, 4e5, sour(w)), .05);
        w.place(1, 64, 0, Kind.PIPE, EAST, .05);
        w.place(2, 64, 0, Kind.RESERVOIR, EAST, new FluidDeviceSpec(1, 313.15, 3e5, sour(w)), .05);
        w.place(3, 64, 0, Kind.PIPE, EAST, .05);
        w.place(4, 64, 0, Kind.VOID, EAST, new FluidDeviceSpec(1, 298.15, 2e5, FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG).composition()), .05);
        // A branch, whose tee is a fitting that holds water.
        w.place(3, 64, 1, Kind.PIPE, PhysicalFluidTopology.Direction.SOUTH, .05);
        w.place(3, 64, 2, Kind.VOID, EAST, new FluidDeviceSpec(1, 298.15, 2e5, FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG).composition()), .05);
        return w;
    }

    private static long island(EventPathWorld w) { return w.coordinator.snapshots().getFirst().id(); }

    private static boolean wet(PassiveNetwork.Reservoir n) { var a = n.state().aqueousAmountsView(); return !n.empty() && a[a.length - 1] > 1e-6; }

    /** What the views read of every node and of both ways of every stream, as text. */
    private static String views(EventPathWorld w) {
        var axis = FluidWorldAuthority.contentsAxis(EventPathWorld.CATALOG, w.model);
        var names = w.model.components();
        var s = w.onWorld(w.coordinator.presentation(island(w)));
        var out = new StringBuilder();
        for (var n : s.graph().reservoirs()) {
            out.append(TankOutlets.contents(axis, n, names)).append('\n');
            var a = n.state();
            var rows = new double[][] {a.liquidAmountsView().clone(), a.aqueousAmountsView().clone(), a.vaporAmountsView().clone()};
            if (!n.empty()) out.append(TankOutlets.leaving(axis, n, new FluidView.Port("LIQUID", null, null, 1, rows, new double[3]), names)).append('\n');
        }
        return out.toString();
    }

    @Test void theViewsOfAnUnchangedWorldSolveNothing() {
        var idle = world(0);
        idle.runTo(5);
        assertTrue(idle.coordinator.snapshots().getFirst().graph().reservoirs().stream().allMatch(n -> Double.isNaN(n.pH())), "none before the first commit");
        assertFalse(views(idle).isEmpty());
        var w = world();
        w.runTo(1500);
        w.assertKeptUp("sour water");
        int waters = 0;
        for (var n : w.coordinator.snapshots().getFirst().graph().reservoirs()) {
            assertEquals(wet(n), !Double.isNaN(n.pH()), "a reading where there is a water: " + n.id() + " " + n.kind() + " " + n.pH());
            if (!wet(n)) continue;
            waters++;
            assertEquals(9.0, n.pH(), .5, "ammonia over sulfide");
        }
        assertTrue(waters >= 3, "the supply, the tank and a fitting: " + waters);
        count();
        String first = views(w), second = views(w);
        assertEquals(0, solves(), "a view reads the number its node keeps");
        assertEquals(first, second);
        assertTrue(first.contains("Contents["), first);
        System.out.println("A4_READINGS waters " + waters);
    }

    /** An interval solves each wet node's water once: the closure's answer is the vessel's reading, and every other wet node takes one solve. */
    @Test void anIntervalReadsEachWaterOnce() {
        var w = world();
        w.runTo(600);
        var id = island(w);
        var graph = w.coordinator.snapshot(id).graph();
        var model = w.coordinator.model(id);
        count();
        var result = new PassiveIntervalSolver(model).solve(graph, 5, PassiveIntervalSolver.Settings.defaults(), () -> {});
        long wet = graph.reservoirs().stream().filter(WaterReadingsTest::wet).count();
        long vessels = graph.reservoirs().stream().filter(n -> wet(n) && n.kind() == PassiveNetwork.NodeKind.RESERVOIR).count();
        System.out.printf(Locale.ROOT, "A4_INTERVAL wet nodes %d, vessels %d, closure solves %d, readings %d%n", wet, vessels, SolverDiagnostics.speciations.sum(), SolverDiagnostics.waterReadings.sum());
        assertEquals(wet - vessels, SolverDiagnostics.waterReadings.sum());
        for (int i = 0; i < graph.reservoirs().size(); i++) {
            var before = graph.reservoirs().get(i);
            var after = result.graph().reservoirs().get(i);
            if (wet(before)) assertEquals(WaterReadings.of(before, model), after.pH(), before.kind() == PassiveNetwork.NodeKind.RESERVOIR ? .03 : 0, "node " + before.id());
        }
    }

    /** A compile that leaves the lines as they were ({@link LineCarry}) leaves the readings too: what is drawn and attacked between it and its first interval is the same water. */
    @Test void aCompileKeepsTheReadings() {
        var w = world();
        w.runTo(600);
        long island = island(w);
        var supply = w.registry.registrations().values().stream().filter(r -> r.device().kind() == Kind.GENERATOR).findFirst().orElseThrow();
        var fed = sour(w);
        fed[w.model.components().indexOf("Methane")] = 1e-6;
        w.registry.submit(java.util.List.of(new WorldTopologyLedger.Edit(supply.device().id(), new WorldTopologyLedger.Registration(supply.device(), new FluidDeviceSpec(1, 313.15, 4e5, fed), supply.revision() + 1))), w.ledger.nextIdentity(), null);
        var before = new PassiveNetwork[1];
        var after = new PassiveNetwork[1];
        w.beforeSolves = () -> {
            if (after[0] == null && island(w) != island) after[0] = w.coordinator.observe(island(w)).graph();
        };
        for (int t = 0; t < 400 && after[0] == null; t++) {
            before[0] = w.coordinator.snapshot(island).graph();
            w.tick();
        }
        assertNotNull(after[0], "the edit replaced the island");
        int kept = 0;
        for (var was : before[0].reservoirs()) for (var is : after[0].reservoirs()) if (was.id() == is.id() && !was.fixed()) {
            assertEquals(was.pH(), is.pH(), "node " + was.id() + " " + was.kind());
            if (!Double.isNaN(is.pH())) kept++;
        }
        assertTrue(kept >= 2, "the tank and the tee: " + kept);
    }

    /** No save holds a reading. A running island makes it with its first commit, a certified one as its certificate is restored. */
    @Test void aLoadMakesTheReadingsAgain() {
        var w = world();
        w.runTo(200);
        BooleanSupplier certified = () -> w.coordinator.snapshot(island(w)).certificate().isPresent();
        for (long t = 500; t <= 20000 && !certified.getAsBoolean(); t += 100) w.runTo(t);
        assertTrue(certified.getAsBoolean(), "the line comes to rest: " + w.describe(island(w)));
        count();
        w.runTo(w.ledger.onlineTick() + 50);
        for (var n : w.coordinator.snapshot(island(w)).graph().reservoirs()) assertEquals(wet(n), !Double.isNaN(n.pH()), "a replay keeps the reading of node " + n.id());
        assertEquals(0, solves(), "a replay solves nothing");
        var loaded = new EventPathWorld(1, w.ledger.snapshot(), w.entries());
        assertTrue(loaded.coordinator.snapshot(island(loaded)).certificate().isPresent());
        SolverDiagnostics.reset();
        loaded.runTo(loaded.ledger.onlineTick() + 10);
        for (var n : loaded.coordinator.snapshot(island(loaded)).graph().reservoirs()) assertEquals(wet(n), !Double.isNaN(n.pH()), "node " + n.id());
        assertEquals(0, solves(), "the restore read them already");
    }
}
