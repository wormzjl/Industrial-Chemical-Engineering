package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.ConnectionRole;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Device;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Port;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Position;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Compiles a desalter's fitted safety outlet and oil rundown without running an island. */
class DesalterReliefConnectionTest {
    private static final double CONTROL_PRESSURE = 500_000, RELIEF_SET = 650_000;
    private static final long DESALTER = 1, RELIEF_PIPE = 2, RELIEF_RECEIVER = 3, OIL_PIPE = 4, OIL_RECEIVER = 5;
    private static final PipeResistance.Geometry PIPE = new PipeResistance.Geometry(1, .1, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);

    @Test
    void thePipedSafetyOutletHasItsOwnGuardedLineAndLeavesTheOilCircuitIntact() {
        var desalter = desalter();
        var reliefRun = device(RELIEF_PIPE, at(1, 2, 0), Kind.PIPE).build();
        var reliefReceiver = device(RELIEF_RECEIVER, at(2, 2, 0), Kind.RESERVOIR).build();
        var oilRun = device(OIL_PIPE, at(1, 0, 0), Kind.PIPE).build();
        var oilReceiver = device(OIL_RECEIVER, at(2, 0, 0), Kind.RESERVOIR).build();
        var spec = FluidDeviceSpec.nitrogen(MaterialCatalog.bundled()).withGridArea(20)
                .withDesalter(CONTROL_PRESSURE, 0, 0).withRelief(RELIEF_SET, null);
        var model = FluidTestSupport.networkModel();
        var ambient = model.initialNitrogenCharge(1, 298.15, 101_325, () -> {});
        var states = new HashMap<Long, PassiveNetwork.Reservoir>();
        states.put(RELIEF_RECEIVER, new PassiveNetwork.Reservoir(RELIEF_RECEIVER, 2, ambient));
        states.put(OIL_RECEIVER, new PassiveNetwork.Reservoir(OIL_RECEIVER, 0, ambient));
        DesalterCut.boundaries(List.of(new WorldTopologyLedger.Registration(desalter, spec, 0)), states, model);

        var law = FlowControl.ControlValve.port();
        var nozzles = Map.of(DESALTER, List.of(new PhysicalFluidTopology.OutletValve(PhasePort.BULK, 0, law, true),
                new PhysicalFluidTopology.OutletValve(PhasePort.BULK, 1, law, true),
                new PhysicalFluidTopology.OutletValve(PhasePort.BOOT_HC, law),
                new PhysicalFluidTopology.OutletValve(PhasePort.BOOT_WATER, law)));
        var valves = Map.of(DESALTER, new PhysicalFluidTopology.Relief(RELIEF_SET, null));
        var connected = PhysicalFluidTopology.compile(List.of(desalter, reliefRun, reliefReceiver, oilRun, oilReceiver),
                states, Map.of(), ambient, Set.of(), valves, Set.of(), Map.of(), nozzles);
        long reliefNode = DesalterCut.reliefPort(DESALTER);
        var reliefIsland = islandContaining(connected, reliefNode);
        var boundary = reliefIsland.reservoirs().stream().filter(node -> node.id() == reliefNode).findFirst().orElseThrow();
        assertEquals(PassiveNetwork.NodeKind.GENERATOR, boundary.kind());
        assertEquals(CONTROL_PRESSURE, boundary.state().pressure(), 1e-6);
        var pipe = reliefIsland.pipes().getFirst();
        assertEquals(1, reliefIsland.pipes().size());
        assertEquals(reliefNode, reliefIsland.reservoirs().get(pipe.first()).id());
        assertEquals(RELIEF_RECEIVER, reliefIsland.reservoirs().get(pipe.second()).id());
        assertEquals(new FlowControl.PressureValve(RELIEF_SET), pipe.control());
        assertEquals(3, pipe.forbiddenDirections());
        assertTrue(connected.pipeViews().get(RELIEF_PIPE).stream().anyMatch(view -> view.pipeId() == pipe.id()));
        assertFalse(containsNode(connected, DESALTER));

        long oilNode = DesalterCut.identity(DESALTER, DesalterCut.Nozzle.OIL, true);
        var oilIsland = islandContaining(connected, oilNode);
        assertTrue(oilIsland.reservoirs().stream().anyMatch(node -> node.id() == OIL_RECEIVER));
        assertTrue(oilIsland.reservoirs().stream().noneMatch(node -> node.id() == reliefNode));

        var unpiped = PhysicalFluidTopology.compile(List.of(desalter, reliefReceiver, oilRun, oilReceiver),
                states, Map.of(), ambient, Set.of(), valves, Set.of(), Map.of(), nozzles);
        assertFalse(containsNode(unpiped, reliefNode));
        assertTrue(islandContaining(unpiped, oilNode).reservoirs().stream().anyMatch(node -> node.id() == OIL_RECEIVER));
        assertFalse(unpiped.pipeViews().containsKey(RELIEF_PIPE));
    }

    /**
     * D7 B of the Codex GUI/runtime review: a stored set at or above the valve's set (a save from before the rule; no writer
     * stores one) is refused, not clamped below the valve's set. The unit holds no set, so its port nodes and its safety
     * outlet's boundary stand at the ambient, below the valve's least set; one at the valve's set is refused too, one below
     * it is in force.
     */
    @Test
    void aStoredSetAtOrAboveTheValvesSetIsRefusedAndTheSafetyOutletStandsAtTheAmbient() {
        var spec = FluidDeviceSpec.nitrogen(MaterialCatalog.bundled()).withGridArea(20)
                .withDesalter(RELIEF_SET + 50_000, 0, 0).withRelief(RELIEF_SET, null);
        assertEquals(0, DesalterCut.storedSet(spec), "a stored set above the valve's is refused");
        assertEquals(0, DesalterCut.storedSet(spec.withDesalter(RELIEF_SET, 0, 0)), "one at the valve's set too");
        assertEquals(CONTROL_PRESSURE, DesalterCut.storedSet(spec.withDesalter(CONTROL_PRESSURE, 0, 0)), "one below it is in force");
        var states = new HashMap<Long, PassiveNetwork.Reservoir>();
        DesalterCut.boundaries(List.of(new WorldTopologyLedger.Registration(desalter(), spec, 0)), states, FluidTestSupport.networkModel());
        var boundary = states.get(DesalterCut.reliefPort(DESALTER));
        assertEquals(PassiveNetwork.NodeKind.GENERATOR, boundary.kind());
        assertEquals(DesalterCut.NO_SET, boundary.state().pressure(), 1e-6, "the safety outlet's boundary stands at the ambient");
        assertTrue(boundary.state().pressure() < FluidDeviceSpec.MIN_RELIEF, "below every valve's least set");
        for (var nozzle : DesalterCut.Nozzle.values())
            assertEquals(DesalterCut.NO_SET, states.get(DesalterCut.identity(DESALTER, nozzle, true)).state().pressure(), 1e-6, nozzle + "'s port node too");
    }

    /** The desalter of the cases: its oil, safety outlet, two inlets and brine nozzles. */
    private static Device desalter() {
        return device(DESALTER, at(0, 0, 0), Kind.RESERVOIR)
                .ports(List.of(new Port(at(0, 0, 0), Direction.EAST, PhasePort.BOOT_HC),
                        new Port(at(0, 2, 0), Direction.EAST, PhasePort.VAPOR, ConnectionRole.RELIEF),
                        new Port(at(0, 3, 0), Direction.WEST, PhasePort.BULK),
                        new Port(at(0, 4, 0), Direction.WEST, PhasePort.BULK),
                        new Port(at(0, 5, 0), Direction.EAST, PhasePort.BOOT_WATER)))
                .build();
    }

    private static Device.Builder device(long id, Position position, Kind kind) {
        return Device.builder(id, position, kind, Direction.EAST, PIPE, new FlowControl.Passive());
    }

    private static Position at(int x, int y, int z) {
        return new Position("minecraft:overworld", x, y, z);
    }

    private static boolean containsNode(PhysicalFluidTopology.Compiled compiled, long id) {
        return compiled.islands().stream().anyMatch(island -> island.graph().reservoirs().stream().anyMatch(node -> node.id() == id));
    }

    private static PassiveNetwork islandContaining(PhysicalFluidTopology.Compiled compiled, long id) {
        return compiled.islands().stream().map(PhysicalFluidTopology.Island::graph)
                .filter(graph -> graph.reservoirs().stream().anyMatch(node -> node.id() == id)).findFirst().orElseThrow();
    }
}
