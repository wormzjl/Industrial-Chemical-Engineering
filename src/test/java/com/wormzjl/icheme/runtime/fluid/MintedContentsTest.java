package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What the fittings of a running line hold after an edit (batch 2026-12-23-test-world-hydroprocessing, fault 15): the edit
 * mints every fitting of the line anew, and each holds the sulfur of the oil that runs through it, not the default crude's.
 */
class MintedContentsTest {
    private static final int Y = 66;
    /** The sulfur of the oil, kg/kg: 0.2 ppm, a treated diesel's; and of the second supply's, 1 ppm. */
    private static final double CLEAN = 2e-7, SECOND = 1e-6;

    private static FluidDeviceSpec oil(EventPathWorld w, double sulfur) {
        var preset = FluidPresetCatalog.resolve(w.catalog).stream().filter(p -> p.id().equals("icheme:medium_crude")).findFirst().orElseThrow();
        var z = preset.moleFractions().clone();
        var rows = new TreeMap<String, Double>();
        // The contents are stated per kg of each compound; the oil is the crude's heavy cuts, all at the same.
        for (int c = 0; c < z.length; c++) {
            String id = w.model.components().get(c);
            if (id.startsWith("crude_pc")) rows.put(id, sulfur);
            else z[c] = 0;
        }
        return new FluidDeviceSpec(1, 350, 10e5, z).withContents(Map.of("sulfur", rows));
    }

    private static FlowControl.ControlValve flow(double set, int number) {
        return new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, set, new UUID(15, number), 1);
    }

    /** Sulfur over oil, kg/kg, in junction {@code node} of island {@code s}. */
    private static double sulfur(EventPathWorld w, IslandCoordinator.Snapshot s, PassiveNetwork.Reservoir node) {
        var model = w.coordinator.model(s.id());
        var tags = model.tagModel();
        var held = node.inventory();
        double oil = 0, kg = 0;
        for (int c = 0; c < held.moles().length; c++) oil += held.moles()[c] * model.molecularWeight(c);
        var contents = held.tags() == null ? tags.defaults(held.moles()) : held.tags();
        for (int t = 0; t < tags.tagCount(); t++) if (tags.tags().get(t).id().equals("sulfur")) kg = contents.total(t);
        return kg / oil;
    }

    /** Runs to the first tick that shows another island than {@code before}. */
    private static void toTheEdit(EventPathWorld w, List<Long> before) {
        long limit = w.ledger.onlineTick() + 400;
        while (islands(w).equals(before) && w.ledger.onlineTick() < limit) w.runTo(w.ledger.onlineTick() + 1);
        assertTrue(!islands(w).equals(before), "the edit replaced the island");
    }

    private static List<Long> islands(EventPathWorld w) {
        return w.coordinator.snapshots().stream().map(IslandCoordinator.Snapshot::id).sorted().toList();
    }

    private static int each(EventPathWorld w, String when, double least, double most) {
        int checked = 0;
        for (var s : w.coordinator.snapshots())
            for (var node : s.graph().reservoirs()) {
                if (!node.junction() || node.inventory().placeholder()) continue;
                double at = sulfur(w, s, node);
                assertTrue(at >= least * (1 - 1e-6) && at <= most * (1 + 1e-6), when + ": fitting " + node.id() + " holds " + at);
                checked++;
            }
        return checked;
    }

    @Test
    void anEditOnARunningLineLeavesItsFittingsTheirOil() {
        var w = new EventPathWorld();
        var clean = oil(w, CLEAN);
        w.place(0, Y, 0, Kind.GENERATOR, PhysicalFluidTopology.Direction.EAST, clean, .05);
        w.place(1, Y, 0, Kind.PIPE, PhysicalFluidTopology.Direction.EAST, .05);
        long valve = w.place(2, Y, 0, Kind.VALVE, PhysicalFluidTopology.Direction.EAST, flow(.5, 1), null, .05);
        for (int x = 3; x <= 5; x++) w.place(x, Y, 0, Kind.PIPE, PhysicalFluidTopology.Direction.EAST, .05);
        w.place(6, Y, 0, Kind.VOID, PhysicalFluidTopology.Direction.EAST, new FluidDeviceSpec(1, 350, 2e5, clean.composition()), .05);
        w.runTo(600);
        assertTrue(w.held.isEmpty(), "held: " + w.held);
        assertTrue(each(w, "running", CLEAN, CLEAN) >= 1);

        // A valve's set: its island is compiled anew.
        var before = islands(w);
        var was = w.registry.registrations().get(valve);
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(valve, new WorldTopologyLedger.Registration(was.device().withControl(flow(.7, 1)), was.spec(), was.revision() + 1))), w.ledger.nextIdentity(), null);
        toTheEdit(w, before);
        assertTrue(each(w, "after the set", CLEAN, CLEAN) >= 1);
        w.runTo(w.ledger.onlineTick() + 200);
        each(w, "running at its new set", CLEAN, CLEAN);

        // A second supply joined to the running line: its own fittings hold its oil, the shared ones a mean of the two.
        w.place(4, Y, 4, Kind.GENERATOR, PhysicalFluidTopology.Direction.NORTH, oil(w, SECOND), .05);
        w.place(4, Y, 3, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .05);
        w.place(4, Y, 2, Kind.VALVE, PhysicalFluidTopology.Direction.NORTH, flow(.3, 2), null, .05);
        w.runTo(w.ledger.onlineTick() + 200);
        before = islands(w);
        w.place(4, Y, 1, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .05);
        toTheEdit(w, before);
        assertTrue(each(w, "after the second supply", CLEAN, SECOND) >= 2);
        w.runTo(w.ledger.onlineTick() + 400);
        assertTrue(w.held.isEmpty(), "held: " + w.held);
        each(w, "running on both", CLEAN, SECOND);
        double mixed = w.coordinator.snapshots().stream().flatMap(s -> s.graph().reservoirs().stream().filter(PassiveNetwork.Reservoir::junction).map(n -> sulfur(w, s, n))).filter(v -> v > 1.01 * CLEAN && v < .99 * SECOND).findFirst().orElseThrow();
        assertEquals(.7 * CLEAN + .3 * SECOND, mixed, .01 * SECOND, "the mean of 0.7 and 0.3 kg/s");
    }
}
