package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * An island's compound list and its bound gas (N1 of batch 2026-12-25-amine-absorption): an island that holds an amine, an
 * acid gas and water lists the compound that binds them, on every path that makes or loads a list.
 */
class BoundGasIslandTest {
    private static final String CO2 = "CarbonDioxide", MEA = "Monoethanolamine", BOUND = MEA + CO2;

    private static FluidDeviceSpec charge(EventPathWorld world, double pascal, Object... parts) {
        var names = world.model.components(); double[] n = new double[names.size()];
        for (int k = 0; k < parts.length; k += 2) { int at = names.indexOf((String) parts[k]); assertTrue(at >= 0, (String) parts[k]); n[at] = ((Number) parts[k + 1]).doubleValue(); }
        return FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG).withCharge(313.15, pascal, n);
    }
    /** A built nitrogen drum between a feed of 30 wt% MEA and one of carbon dioxide: nothing holds the bound compound. */
    private static EventPathWorld world(int workers) {
        var world = new EventPathWorld(workers); var east = PhysicalFluidTopology.Direction.EAST;
        world.place(0, 64, 0, Kind.GENERATOR, east, charge(world, 2.5e5, "Water", 700 / 18.015, MEA, 300 / 61.08), .05);
        world.place(1, 64, 0, Kind.PIPE, east);
        var node = new PhysicalFluidTopology.Position(EventPathWorld.DIM, 2, 64, 0);
        world.placeVessel(node, List.of(new PhysicalFluidTopology.Port(node, PhysicalFluidTopology.Direction.WEST, PassiveNetwork.PhasePort.LIQUID),
                new PhysicalFluidTopology.Port(node, east, PassiveNetwork.PhasePort.VAPOR)), 1, 1);
        world.place(3, 64, 0, Kind.PIPE, east);
        world.place(4, 64, 0, Kind.GENERATOR, east, charge(world, 2.5e5, CO2, 1), .05);
        return world;
    }
    private static IslandCoordinator.Snapshot only(EventPathWorld world) { var all = world.coordinator.snapshots(); assertEquals(1, all.size()); return all.getFirst(); }
    private static double bound(EventPathWorld world) {
        var s = only(world); int at = world.coordinator.model(s.id()).components().indexOf(BOUND); double sum = 0;
        if (at >= 0) for (var node : s.graph().reservoirs()) if (node.kind() == PassiveNetwork.NodeKind.RESERVOIR) sum += node.inventory().moles()[at];
        return sum;
    }

    @Test void anAmineFromOneFeedAndTheGasFromAnotherListTheCompoundAndBind() {
        var world = world(1);
        world.runTo(5);
        assertTrue(world.coordinator.model(only(world).id()).compounds().contains(BOUND), "PhysicalRegistry's list");
        world.runTo(2_000);
        assertTrue(bound(world) > 1, "the gas binds in the drum: " + bound(world));
        world.assertKeptUp("amine");
    }

    /** The entries of a world whose island list was made before the bound compounds were in it. */
    private static List<FluidCheckpointCodec.IslandEntry> older(EventPathWorld world) {
        var out = new ArrayList<FluidCheckpointCodec.IslandEntry>();
        for (var e : world.entries()) {
            var own = e.key().on(world.model); var ids = new ArrayList<>(own.compounds());
            assertTrue(ids.remove(BOUND)); assertEquals(0, bound(world), 0);
            var narrow = world.model.on(ids, true); var s = e.snapshot();
            out.add(new FluidCheckpointCodec.IslandEntry(e.dimension(), e.packageId(), ids, true,
                    new IslandCoordinator.Snapshot(s.id(), s.revision(), IslandSets.graph(s.graph(), own, narrow), s.clock(), java.util.Optional.empty(), s.status())));
        }
        return out;
    }

    @Test void anIslandSavedOnAnOlderListAsksForTheCompoundOnce() {
        var first = world(0); first.runTo(5);
        var world = new EventPathWorld(1, first.ledger.snapshot(), older(first));
        assertFalse(world.coordinator.model(only(world).id()).compounds().contains(BOUND), "the saved list stands at the load");
        var reactions = new Reactions(world.ledger, world.registry::owner, world.coordinator, EventPathWorld.CATALOG.reactions());
        var asked = new ArrayList<WorldTopologyLedger.Edit>(); long told = Long.MIN_VALUE;
        while (world.ledger.onlineTick() < 2_000) {
            world.tick();
            var s = only(world); long end = s.clock().committedTick();
            if (s.lastResult().isPresent() && end > told) { reactions.booked(s.id(), end - 1, end, s.lastResult().get()); reactions.cadence(); told = end; }
            reactions.grow(edits -> { asked.addAll(edits); world.registry.submit(edits, world.ledger.nextIdentity(), null); });
        }
        assertEquals(1, asked.size(), "one edit, and no more once the list holds it");
        assertTrue(world.coordinator.model(only(world).id()).compounds().contains(BOUND));
        assertTrue(bound(world) > 1, "and the gas binds: " + bound(world));
        world.assertKeptUp("older list");
    }

    @Test void anIslandRebuiltFromItsFactsListsTheCompound() {
        var first = world(0); first.runTo(5); var placed = new ArrayList<FluidFacts.Placed>();
        for (var e : older(first)) {
            var bytes = FluidFacts.island(e, e.key().on(first.model).components());
            placed.add(new FluidFacts.Placed(FluidFacts.island(bytes, 0, bytes.length, "island"), e.snapshot().clock().committedTick(), false));
        }
        var world = FluidFacts.world(first.ledger.snapshot());
        var rebuilt = FluidFacts.rebuild(FluidFacts.world(world, 0, world.length), placed, first.ledger.onlineTick(), key -> key.on(first.model), EventPathWorld.CATALOG, false, "test");
        for (var e : rebuilt.checkpoint().islands()) assertTrue(e.key().on(first.model).compounds().contains(BOUND), "" + e.compounds());
    }
}
