package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.ConnectionRole;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Port;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Position;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort;
import com.wormzjl.icheme.science.fluid.network.VesselGeometry;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.HashMap;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DesalterReliefRestoreTest {
    @Test
    void anOlderFittedOutletRebuildsOnceAndKeepsTheFourProcessAccounts() {
        var before = new EventPathWorld(0);
        var outlet = new Position(EventPathWorld.DIM, 0, 65, 0);
        var node = new Position(EventPathWorld.DIM, 0, 64, 0);
        long desalter = before.placeDesalter(node, List.of(
                new Port(node, Direction.WEST, PhasePort.BULK),
                new Port(node, Direction.SOUTH, PhasePort.BULK),
                new Port(node, Direction.NORTH, PhasePort.BOOT_HC),
                new Port(node, Direction.DOWN, PhasePort.BOOT_WATER),
                new Port(outlet, Direction.EAST, PhasePort.VAPOR, ConnectionRole.RELIEF)), VesselGeometry.prism(8, 2), 1, 300_000);
        long outletPipe = before.place(1, 65, 0, Kind.PIPE, Direction.EAST);
        before.place(2, 65, 0, Kind.VOID, Direction.EAST);
        long otherTank = before.place(10, 64, 0, Kind.RESERVOIR, Direction.EAST);
        before.registry.applyPending();

        long outletBoundary = DesalterCut.reliefPort(desalter);
        assertNull(DesalterCut.port(outletBoundary), "the relief opening is separate from the process accounts");
        assertNull(before.registry.portOwner(outletBoundary));
        var accounts = DesalterUnit.empty(desalter, before.model.components().size());
        before.ledger.desalter(accounts);
        var otherOwner = before.registry.owner(otherTank);
        assertNotNull(otherOwner);

        // The former runtime saved a fitted relief in the registry but left the outlet out of the hydraulic checkpoint.
        var saved = before.ledger.snapshot();
        var registrations = new HashMap<>(saved.active());
        var record = registrations.get(desalter);
        var fitted = new WorldTopologyLedger.Registration(record.device(), record.spec().withRelief(420_000, null), record.revision() + 1);
        registrations.put(desalter, fitted);
        var old = new WorldTopologyLedger.Snapshot(saved.onlineTick(), saved.nextIdentity(), registrations, saved.events(),
                saved.constructed(), saved.destroyed(), saved.basis(), saved.recoveries(), saved.restated(), saved.columns(),
                saved.shafts(), saved.stores(), saved.health(), saved.builds(), saved.stills(), saved.converters(), saved.integrity(), saved.desalters());

        var restored = new EventPathWorld(0, old, before.entries());
        assertEquals(1, restored.ledger.events().size());
        assertEquals(fitted, restored.ledger.active().get(desalter));
        assertNull(restored.registry.portOwner(outletBoundary), "restoring binds the old graph before the queued edit");
        restored.registry.applyPending();

        var owner = restored.registry.portOwner(outletBoundary);
        assertNotNull(owner);
        assertEquals(owner, restored.registry.owner(outletPipe));
        assertEquals(otherOwner, restored.registry.owner(otherTank));
        assertEquals(accounts, restored.ledger.desalter(desalter));
        assertEquals(4, restored.ledger.desalter(desalter).accounts().size());
        assertEquals(0, restored.requests);
        var graph = restored.coordinator.observe(owner).graph();
        assertTrue(graph.pipes().stream().anyMatch(pipe -> graph.reservoirs().get(pipe.first()).id() == outletBoundary
                && pipe.control() instanceof FlowControl.PressureValve valve && valve.targetPressure() == 420_000
                && pipe.forbiddenDirections() == 3));

        var again = new EventPathWorld(0, restored.ledger.snapshot(), restored.entries());
        assertEquals(owner, again.registry.portOwner(outletBoundary));
        assertTrue(again.ledger.events().isEmpty(), "a saved corrected outlet needs no second rebuild");
    }
}
