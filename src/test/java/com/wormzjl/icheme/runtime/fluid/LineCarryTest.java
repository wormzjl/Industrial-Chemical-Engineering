package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.EAST;
import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.SOUTH;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What the lines hold through a compile (batch 2026-12-25-amine-absorption): oil of its own sulfur through a valve a control box works, and a branch off it that stands still behind
 * a valve its box holds shut. The compile states both valves on their own page, without their boxes.
 */
class LineCarryTest {
    private static final int Y = 66;
    private final EventPathWorld w = new EventPathWorld();
    private long supply, end;

    private FluidDeviceSpec oil(double ethane) {
        var preset = FluidPresetCatalog.resolve(w.catalog).stream().filter(p -> p.id().equals("icheme:medium_crude")).findFirst().orElseThrow();
        var z = preset.moleFractions().clone();
        var rows = new TreeMap<String, Double>();
        for (int c = 0; c < z.length; c++) {
            String id = w.model.components().get(c);
            if (id.startsWith("crude_pc")) rows.put(id, 2e-7);
            else z[c] = 0;
        }
        z[w.model.components().indexOf("Ethane")] = ethane;
        return new FluidDeviceSpec(1, 350, 10e5, z).withContents(Map.of("sulfur", rows));
    }

    private static FlowControl.ControlValve page(int number) {
        return new FlowControl.ControlValve(FlowControl.ValveSource.NONE, 200000, 1, .01, null, number);
    }

    /** The control boxes: each valve of {@link #page} on its own box's order. */
    private static PassiveNetwork boxes(PassiveNetwork graph) {
        var pipes = new ArrayList<>(graph.pipes());
        for (int e = 0; e < pipes.size(); e++)
            if (pipes.get(e).control() instanceof FlowControl.ControlValve v && v.source() == FlowControl.ValveSource.NONE)
                pipes.set(e, pipes.get(e).withControl(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, v.revision() == 1 ? .5 : 0, new UUID(15, v.revision()), 1)));
        return new PassiveNetwork(graph.reservoirs(), pipes, graph.scheduledTransfers());
    }

    private void build() {
        build(Kind.PIPE);
    }

    /** {@code beside}: what stands on the line behind the valve, a pipe or a filter. */
    private void build(Kind beside) {
        w.coordinator.controls(LineCarryTest::boxes);
        supply = w.place(0, Y, 0, Kind.GENERATOR, EAST, oil(0), .05);
        for (int x : new int[]{1, 2, 4}) w.place(x, Y, 0, Kind.PIPE, EAST, .05);
        w.place(5, Y, 0, beside, EAST, .05);
        w.place(3, Y, 0, Kind.VALVE, EAST, page(1), null, .05);
        end = w.place(6, Y, 0, Kind.PIPE, EAST, .05);
        w.place(7, Y, 0, Kind.VOID, EAST, new FluidDeviceSpec(1, 350, 2e5, oil(0).composition()), .05);
        w.place(2, Y, 1, Kind.PIPE, SOUTH, .05);
        w.place(2, Y, 2, Kind.VALVE, SOUTH, page(2), null, .05);
        w.place(2, Y, 3, Kind.PIPE, SOUTH, .05);
        w.place(2, Y, 4, Kind.RESERVOIR, SOUTH, .05);
    }

    /** An island before a compile, the one after it as it was installed, and its first interval, all on the world list. */
    private record Compile(IslandCoordinator.Snapshot before, IslandCoordinator.Snapshot after, IslandCoordinator.Snapshot first) {
    }

    private Compile edited(long device, WorldTopologyLedger.Registration next) {
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(device, next)), w.ledger.nextIdentity(), null);
        long island = w.registry.owner(end);
        IslandCoordinator.Snapshot before = null;
        var after = new IslandCoordinator.Snapshot[1];
        w.beforeSolves = () -> {
            long now = w.registry.owner(end);
            if (after[0] == null && now != island) after[0] = w.onWorld(w.coordinator.observe(now));
        };
        for (int t = 0; t < 400 && after[0] == null; t++) {
            before = w.onWorld(w.coordinator.snapshot(island));
            w.tick();
        }
        w.beforeSolves = () -> {
        };
        assertNotNull(after[0], "the edit replaced the island");
        long now = after[0].id();
        for (int t = 0; t < 400 && w.coordinator.observe(now).clock().committedTick() == after[0].clock().committedTick(); t++) w.tick();
        return new Compile(before, after[0], w.onWorld(w.coordinator.observe(now)));
    }

    private Compile ethane() {
        var r = w.registry.registrations().get(supply);
        return edited(supply, new WorldTopologyLedger.Registration(r.device(), oil(.02), r.revision() + 1));
    }

    private static Map<Long, PassiveNetwork.Reservoir> fittings(IslandCoordinator.Snapshot s) {
        var out = new HashMap<Long, PassiveNetwork.Reservoir>();
        for (var n : s.graph().reservoirs()) if (n.junction()) out.put(n.id(), n);
        return out;
    }

    private static void same(PassiveNetwork.Reservoir was, PassiveNetwork.Reservoir is) {
        String name = "fitting " + was.id();
        assertArrayEquals(was.inventory().moles(), is.inventory().moles(), name + ": its moles");
        assertEquals(was.inventory().internalEnergy(), is.inventory().internalEnergy(), name + ": its energy");
        assertEquals(was.inventory().tags(), is.inventory().tags(), name + ": its tags");
        assertEquals(was.inventory().solids(), is.inventory().solids(), name + ": its solids");
        assertEquals(was.inventory().placeholder(), is.inventory().placeholder(), name + ": its mark");
        assertEquals(was.state().temperature(), is.state().temperature(), name + ": its temperature");
        assertEquals(was.state().pressure(), is.state().pressure(), name + ": its pressure");
    }

    private static List<BoundaryTransfer> mints(PassiveIntervalSolver.Result result) {
        return result.boundaries().stream().filter(b -> b.kind() == BoundaryTransfer.Kind.MINT).toList();
    }

    /** Every fitting as it was, the last interval carried, and nothing booked. */
    private static void untouched(Compile c) {
        var was = fittings(c.before());
        var is = fittings(c.after());
        assertTrue(was.size() >= 3, "the line, the branch and the drum's side have fittings: " + was.keySet());
        assertEquals(was.keySet(), is.keySet());
        was.forEach((id, node) -> same(node, is.get(id)));
        assertTrue(c.after().lastResult().isPresent(), "the last interval is carried");
        assertEquals(List.of(), mints(c.first().lastResult().orElseThrow()), "nothing was filled");
    }

    /** What the vessels and fittings of {@code s} hold, by compound, mol. */
    private static double[] held(IslandCoordinator.Snapshot s) {
        double[] sum = null;
        for (var n : s.graph().reservoirs()) {
            if (n.fixed()) continue;
            var moles = n.inventory().moles();
            if (sum == null) sum = new double[moles.length];
            for (int c = 0; c < sum.length; c++) sum[c] += moles[c];
        }
        return sum;
    }

    /** From before the compile to the end of the first interval after it, what the island holds changes by what its records say. */
    private static void closes(Compile c) {
        double[] was = held(c.before()), is = held(c.first()), booked = new double[was.length];
        for (var b : c.first().lastResult().orElseThrow().boundaries()) for (int k = 0; k < booked.length; k++) booked[k] += b.moles()[k];
        double scale = Arrays.stream(is).sum();
        for (int k = 0; k < was.length; k++) assertEquals(is[k] - was[k], booked[k], 1e-9 * scale, "compound " + k);
    }

    @Test
    void aNewCompoundLeavesEveryLineAsItWas() {
        build();
        w.runTo(150);
        assertTrue(w.held.isEmpty(), "held: " + w.held);
        var c = ethane();
        assertTrue(c.before().certificate().isEmpty(), "the line still runs");
        untouched(c);
        closes(c);
        w.runTo(w.ledger.onlineTick() + 400);
        w.assertKeptUp("the line with ethane");
    }

    /** Laid in one compile with another line before it, and then compiled alone: the compile numbers its own nodes otherwise, and the line is the line it was. */
    @Test
    void aLineCompiledAloneAfterOneWithOthersIsTheSameLine() {
        w.place(0, Y, 40, Kind.GENERATOR, EAST, oil(0), .05);
        for (int x : new int[]{1, 3, 5, 7}) w.place(x, Y, 40, Kind.PIPE, EAST, .05);
        for (int x : new int[]{4, 6}) w.place(x, Y, 40, Kind.FILTER, EAST, .05);
        w.place(2, Y, 40, Kind.VALVE, EAST, page(1), null, .05);
        w.place(8, Y, 40, Kind.VOID, EAST, new FluidDeviceSpec(1, 350, 2e5, oil(0).composition()), .05);
        build(Kind.FILTER);
        w.runTo(150);
        assertTrue(w.held.isEmpty(), "held: " + w.held);
        var c = ethane();
        var own = fittings(c.before()).keySet().stream().filter(id -> id < 0).toList();
        assertFalse(own.isEmpty(), "the compile adds nodes of its own");
        assertTrue(own.stream().anyMatch(id -> id < -own.size()), "it counted the other line's too: " + own);
        untouched(c);
        closes(c);
    }

    @Test
    void aSteadyLineKeepsWhatItHolds() {
        build();
        w.runTo(150);
        for (int t = 0; t < 20_000 && w.coordinator.observe(w.registry.owner(end)).certificate().isEmpty(); t++) w.tick();
        assertTrue(w.coordinator.observe(w.registry.owner(end)).certificate().isPresent(), "the line rests on a certificate: " + w.coordinator.observe(w.registry.owner(end)).status());
        untouched(ethane());
    }

    /** The last pipe laid anew in a wider bore: its own fitting is filled, and that fill is on the books; the fittings upstream keep what they hold. */
    @Test
    void anEditedLineFillsAndBooksItsFill() {
        build();
        w.runTo(600);
        var r = w.registry.registrations().get(end);
        var d = r.device();
        var wide = new com.wormzjl.icheme.science.fluid.network.PipeResistance.Geometry(d.geometry().length(), .1, d.geometry().roughness(), d.geometry().minorLoss());
        var c = edited(end, new WorldTopologyLedger.Registration(PhysicalFluidTopology.Device.builder(end, d.position(), Kind.PIPE, EAST, wide, new FlowControl.Passive()).build(), r.spec(), r.revision() + 1));
        var records = mints(c.first().lastResult().orElseThrow());
        assertFalse(records.isEmpty(), "the edited line's fill is booked");
        var was = fittings(c.before());
        var is = fittings(c.after());
        int kept = 0;
        for (var node : was.values()) {
            if (records.stream().anyMatch(b -> b.nodeId() == node.id())) continue;
            same(node, is.get(node.id()));
            kept++;
        }
        assertTrue(kept >= 2, "the lines nobody edited: " + kept);
        for (var b : records) {
            var now = is.get(b.nodeId());
            var then = was.get(b.nodeId());
            for (int k = 0; k < b.moles().length; k++)
                assertEquals((now == null ? 0 : now.inventory().moles()[k]) - (then == null ? 0 : then.inventory().moles()[k]), b.moles()[k], 1e-9, "fitting " + b.nodeId() + ", compound " + k);
        }
        closes(c);
        w.runTo(w.ledger.onlineTick() + 400);
        w.assertKeptUp("the edited line");
    }
}
