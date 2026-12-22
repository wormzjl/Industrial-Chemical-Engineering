package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.client.PortColours;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.control.PlantOverlay;
import com.wormzjl.icheme.client.gui.flowsheet.SheetLayout;
import com.wormzjl.icheme.science.assembly.AssemblyReport;
import com.wormzjl.icheme.science.assembly.AssemblyReport.SlotReport;
import com.wormzjl.icheme.science.assembly.AssemblyReport.State;
import com.wormzjl.icheme.science.assembly.Blueprint;
import com.wormzjl.icheme.science.assembly.ColumnBlueprint;
import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.fluid.BoilerCut;
import com.wormzjl.icheme.runtime.fluid.DesalterCut;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.ConnectionRole;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Contact;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Device;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Port;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Position;
import com.wormzjl.icheme.science.equipment.BatchStillOptions;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.TurbineExhaustLayout;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.machine.SteamEjector;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.LongFunction;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * What a COMPLETE column's tile is made of (batch 2026-12-01-control-system, brief 13 section 7a), without a world: which slots
 * are fittings, the parts with a fitting's device and label, and a mover's state word.
 */
class PlantSourcesTest {
    private static final Position ORIGIN = new Position("minecraft:overworld", 0, 0, 0);
    private static final PipeResistance.Geometry PASSAGE = new PipeResistance.Geometry(1, .05, .000045, 0);

    /** A report: the tower at origin 100 and a receiver at 200 (units, in its members), a distillate valve at position 300 (a fitting). */
    static AssemblyReport report() {
        var slots = List.of(new SlotReport(ColumnBlueprint.COLUMN, State.OK, 100, AssemblyReport.NONE, ""),
                new SlotReport(new Blueprint.Slot("receiver", 0), State.OK, 200, AssemblyReport.NONE, ""),
                new SlotReport(ColumnBlueprint.DISTILLATE_VALVE, State.OK, 300, AssemblyReport.NONE, ""),
                new SlotReport(ColumnBlueprint.FEED_VALVE, State.MISSING, AssemblyReport.NONE, AssemblyReport.NONE, ""));
        return new AssemblyReport(slots, List.of(), Set.of(), List.of(100L, 200L));
    }

    @Test
    void aSlotWhoseMemberIsNoUnitIsAFitting() {
        var fittings = PlantSources.fittings(report());
        assertEquals(java.util.Map.of(300L, ColumnBlueprint.DISTILLATE_VALVE), fittings);
    }

    @Test
    void aDistillateValveIsAPartWithItsDeviceAndLabel() {
        var slotOf = new HashMap<Long, Blueprint.Slot>();
        slotOf.put(10L, ColumnBlueprint.COLUMN);
        slotOf.put(20L, new Blueprint.Slot("receiver", 0));
        // The valve registered at the fitting's position, device 31.
        slotOf.put(31L, ColumnBlueprint.DISTILLATE_VALVE);
        var parts = PlantSources.parts(report(), slotOf, id -> id == 31 ? "CV-0031" : id == 20 ? "RESERVOIR #20" : "COL-0010 / SHELL");
        var valve = parts.stream().filter(p -> p.part().equals("distillate_valve")).findFirst().orElseThrow();
        assertEquals(List.of(31L), valve.devices());
        assertEquals(List.of("CV-0031"), valve.labels());
        assertEquals(List.of("COL-0010"), parts.get(0).labels(), "a label's stem");
        assertFalse(parts.stream().anyMatch(p -> p.part().equals("feed_valve")), "an empty slot is no part");
    }

    @Test
    void aMoversWordComesFromItsPageBeforeItsSwitch() {
        assertEquals("on", PlantSources.word(true, 1, "", ""));
        assertEquals("off", PlantSources.word(false, Double.NaN, "", ""));
        assertEquals("failed", PlantSources.word(true, 0, "", ""), "a failed pump is not on");
        assertEquals("no_power", PlantSources.word(true, .8, "NO POWER", ""));
        assertEquals("no_driver", PlantSources.word(true, .8, "", "NO DRIVER"));
    }

    @Test
    void aFittedFilterUsesBothPortsWithoutShowingItsInternalPipe() {
        var filter = Device.builder(41, ORIGIN, Kind.PIPE, Direction.EAST, PASSAGE, new FlowControl.Passive()).inlineFilter(true).build();
        var kind = PlantSources.inlineTileKind(filter);
        assertEquals("filter", kind.type());
        var pipe = new PassiveNetwork.Pipe(PhysicalFluidTopology.filterIdentity(41), 0, 1, PASSAGE);
        var nodes = new ArrayList<>(List.of(PlantSheet.Node.fold(41), PlantSheet.Node.fold(-1)));
        var placed = new PlantSources.Placed("filter", "F-41", "", kind, Params.none(), null, ORIGIN, 0, 0, "");
        assertTrue(PlantSources.fittingPassage(nodes, pipe, Map.of("filter", placed), Map.of(41L, "filter"), Map.of(41L, filter)::get));
        assertEquals(new PlantSheet.Node(41, "filter", "a", ""), nodes.getFirst());
        assertEquals(new PlantSheet.Node(-1, "filter", "b", ""), nodes.getLast());
        assertTrue(PlantSources.fittingPassage(nodes, pipe, Map.of(), Map.of(), Map.of(41L, filter)::get));
        assertEquals(List.of(PlantSheet.Node.open(41, ""), PlantSheet.Node.open(-1, "")), nodes);
        assertFalse(PlantSources.fittingPassage(nodes, new PassiveNetwork.Pipe(41, 0, 1, PASSAGE), Map.of(), Map.of(), Map.of(41L, filter)::get));

        var column = new PlantSources.Placed("column", "T-1", "", PlantKinds.COLUMN, Params.none(), null, ORIGIN, 0, 0, "");
        column.report = report();
        column.footprint = Set.of(PlantSources.position(ORIGIN));
        assertFalse(PlantSources.fittingPassage(nodes, pipe, Map.of("column", column), Map.of(), Map.of(41L, filter)::get));
        assertEquals(List.of(new PlantSheet.Node(41, "column", null, ""), new PlantSheet.Node(-1, "column", null, "")), nodes);
    }

    @Test
    void anEjectorUsesThreeExternalPortsWithoutShowingItsInternalJunction() {
        var control = new FlowControl.Ejector(new SteamEjector(.05));
        var ejector = Device.builder(42, ORIGIN, Kind.EJECTOR, Direction.EAST, PASSAGE, control).ports(List.of(
                new Port(ORIGIN, Direction.WEST, PhasePort.BULK, ConnectionRole.SUCTION),
                new Port(ORIGIN, Direction.EAST, PhasePort.BULK, ConnectionRole.DISCHARGE),
                new Port(new Position(ORIGIN.dimension(), 0, 1, 0), Direction.UP, PhasePort.BULK, ConnectionRole.INLET))).build();
        var placed = new PlantSources.Placed("ejector", "EJ-42", "", PlantSources.inlineTileKind(ejector), Params.none(), null, ORIGIN, 0, 0, "");
        var body = new PassiveNetwork.Pipe(PhysicalFluidTopology.ejectorIdentity(42), 0, 1, PASSAGE);
        var motive = new PassiveNetwork.Pipe(PhysicalFluidTopology.motiveIdentity(42), 2, 1, PASSAGE);
        var nodes = new ArrayList<>(List.of(PlantSheet.Node.fold(42), PlantSheet.Node.fold(-1), PlantSheet.Node.fold(-2)));
        for (var pipe : List.of(body, motive))
            assertTrue(PlantSources.fittingPassage(nodes, pipe, Map.of("ejector", placed), Map.of(42L, "ejector"), Map.of(42L, ejector)::get));
        assertEquals(List.of(new PlantSheet.Node(42, "ejector", "suction", ""), new PlantSheet.Node(-1, "ejector", "discharge", ""),
                new PlantSheet.Node(-2, "ejector", "motive", "")), nodes);
        for (var pipe : List.of(body, motive))
            assertTrue(PlantSources.fittingPassage(nodes, pipe, Map.of(), Map.of(), Map.of(42L, ejector)::get));
        assertEquals(List.of(PlantSheet.Node.open(42, ""), PlantSheet.Node.open(-1, ""), PlantSheet.Node.open(-2, "")), nodes);
    }

    @Test
    void gasTurbineRecoveryAndStillWaterUseTheirRegisteredNozzles() {
        var turbine = EquipmentShape.unit(EquipmentShape.Kind.GAS_TURBINE, UnitDesign.of(EquipmentShape.Kind.GAS_TURBINE).sizes().getFirst(),
                TurbineExhaustLayout.PACKAGE_RECOVERY, EquipmentShape.Heading.NORTH, 0);
        var still = EquipmentShape.unit(EquipmentShape.Kind.BATCH_STILL, 500, 1, EquipmentShape.Heading.NORTH, 0)
                .withStill(new BatchStillOptions(BatchStillOptions.Heater.ELECTRIC, BatchStillOptions.Condenser.BUILT_IN, 0));
        assertHeatPorts(turbine, new HeatUnit(HeatSides.Unit.PRIME_MOVER, HeatSides.Side.EXHAUST, 1, 0),
                EquipmentShape.Role.FEEDWATER, EquipmentShape.Role.STEAM, "feedwater", "steam");
        assertHeatPorts(still, new HeatUnit(HeatSides.Unit.STILL, HeatSides.Side.WATER, 1, 0),
                EquipmentShape.Role.WATER_INLET, EquipmentShape.Role.WATER_OUTLET, "water_a", "water_b");
    }

    @Test
    void aBufferedBurnerKeepsItsRealFuelInletAndOmitsItsFireboxPassage() {
        var kind = EquipmentShape.Kind.CABIN_HEATER;
        var design = UnitDesign.of(kind);
        double width = design.minSize();
        int length = design.defaultLength(width);
        var shape = EquipmentShape.unit(kind, width, length, EquipmentShape.Heading.NORTH, design.minSupport(width, length));
        var fuel = registeredPort(shape, EquipmentShape.Role.FUEL, ConnectionRole.VESSEL);
        var receiver = Device.builder(52, ORIGIN, Kind.RESERVOIR, Direction.EAST, PASSAGE, FlowControl.ControlValve.burner())
                .ports(List.of(fuel)).heat(new HeatUnit(HeatSides.Unit.FIRED_HEATER, HeatSides.Side.BURNER, 1, 51)).build();
        var placed = new PlantSources.Placed("heater", "H-52", "", PlantKinds.structure(shape), PlantKinds.params(shape), shape, ORIGIN, 0, 0, "");
        assertEquals("fuel", PlantSources.tilePort(placed, 52, new Contact(fuel.cell(), fuel.face()), receiver));
        assertTrue(PlantSources.combustionPassage(receiver, PhysicalFluidTopology.burnerSinkIdentity(52)));
        assertFalse(PlantSources.combustionPassage(receiver, 53));
        assertFalse(PlantSources.combustionPassage(receiver, PhysicalFluidTopology.burnerSinkIdentity(53)));
    }

    private static void assertHeatPorts(EquipmentShape shape, HeatUnit heat, EquipmentShape.Role inRole, EquipmentShape.Role outRole,
                                        String inlet, String outlet) {
        var in = registeredPort(shape, inRole, ConnectionRole.INLET);
        var out = registeredPort(shape, outRole, ConnectionRole.OUTLET);
        var device = Device.builder(48, in.cell(), Kind.HEAT_SIDE, in.face(), PASSAGE, new FlowControl.Passive())
                .ports(List.of(in, out)).heat(heat).build();
        var placed = new PlantSources.Placed("unit", "UNIT-48", "", PlantKinds.structure(shape), PlantKinds.params(shape), shape, ORIGIN, 0, 0, "");
        assertEquals(inlet, PlantSources.heatPort(placed, device, ConnectionRole.INLET));
        assertEquals(outlet, PlantSources.heatPort(placed, device, ConnectionRole.OUTLET));
    }

    private static Port registeredPort(EquipmentShape shape, EquipmentShape.Role role, ConnectionRole end) {
        var nozzles = shape.nozzles();
        var port = ShapeRasterizer.ports(shape).stream().filter(p -> nozzles.get(p.nozzle()).role() == role).findFirst().orElseThrow();
        var cell = new Position(ORIGIN.dimension(), port.cell().x(), port.cell().y(), port.cell().z());
        var face = net.minecraft.core.Direction.fromDelta(port.dx(), port.dy(), port.dz());
        return new Port(cell, Direction.valueOf(face.name()), PhasePort.BULK, end);
    }

    /**
     * The plant sheet's GameTest plant from the real compiler: a drum (1), an in-line pump (3), an in-line valve (5) and a sink
     * (7), each pair joined by one pipe (2, 4, 6), along east. The compiler keeps the drum's contact only; every end of the three
     * streams at the pump and the valve is found from the node's own faces and the compiled pipes' devices, so none is dropped
     * (the defect: hand fixtures gave every node a contact, and in the world the pump's and the valve's ends were null).
     */
    @Test
    void everyStreamEndAtAPumpOrAValveNodeIsFoundFromTheCompiledIsland() {
        var model = FluidTestSupport.networkModel();
        var east = PhysicalFluidTopology.Direction.EAST;
        var geometry = new PipeResistance.Geometry(1, .05, .000045, 0);
        var devices = new java.util.ArrayList<PhysicalFluidTopology.Device>();
        Object[][] line = {{1L, Kind.RESERVOIR, new FlowControl.Passive()}, {2L, Kind.PIPE, new FlowControl.Passive()},
                {3L, Kind.PIPE, new FlowControl.Pump(.001, 300_000)}, {4L, Kind.PIPE, new FlowControl.Passive()},
                {5L, Kind.PIPE, FlowControl.ControlValve.unconfigured()}, {6L, Kind.PIPE, new FlowControl.Passive()},
                {7L, Kind.VOID, new FlowControl.Passive()}};
        var at = new HashMap<Position, Device>();
        for (int i = 0; i < line.length; i++) {
            var position = new PhysicalFluidTopology.Position("minecraft:overworld", i, 0, 0);
            var device = Device.builder((long) line[i][0], position, (Kind) line[i][1], east, geometry, (FlowControl) line[i][2]).build();
            devices.add(device);
            at.put(position, device);
        }
        var boundaries = new HashMap<Long, PassiveNetwork.Reservoir>();
        boundaries.put(1L, new PassiveNetwork.Reservoir(1, 0, model.initialNitrogenCharge(1, 298.15, 101_325, () -> {})));
        boundaries.put(7L, new PassiveNetwork.Reservoir(7, 0, model.initialNitrogenCharge(1, 298.15, 101_325, () -> {}), PassiveNetwork.NodeKind.VOID));
        var compiled = PhysicalFluidTopology.compile(devices, boundaries);
        assertEquals(1, compiled.islands().size());
        var graph = compiled.islands().getFirst().graph();
        var nodes = graph.reservoirs().stream().map(PassiveNetwork.Reservoir::id).toList();
        assertEquals(List.of(1L, 3L, 5L, 7L), nodes.stream().sorted().toList(), "the drum, the pump, the valve and the sink are the island's nodes");
        assertEquals(3, graph.pipes().size(), "three streams: drum to pump, pump to valve, valve to sink");
        assertNull(compiled.tankContacts().get(3L), "the compiler keeps no contact at the pump");
        assertNull(compiled.tankContacts().get(5L), "nor at the valve");
        java.util.function.LongFunction<List<Long>> pipeIds = id -> compiled.pipeViews().getOrDefault(id, List.of()).stream().map(PhysicalFluidTopology.View::pipeId).toList();
        var byId = new HashMap<Long, PhysicalFluidTopology.Device>();
        for (var d : devices) byId.put(d.id(), d);
        int found = 0;
        for (var pipe : graph.pipes()) {
            long a = nodes.get(pipe.first()), b = nodes.get(pipe.second());
            for (long[] end : new long[][]{{a, b}, {b, a}}) {
                long node = end[0], other = end[1];
                if (node == 7) continue;
                if (node == 1) {
                    assertNotNull(compiled.tankContacts().get(1L).get(pipe.id()), "the drum's end is the compiler's");
                    continue;
                }
                var device = byId.get(node);
                var contact = PlantSources.nodeContact(device, pipe.id(), other,
                        endContact -> PhysicalFluidTopology.connectedDevice(at::get, Function.identity(), device, endContact), pipeIds);
                assertNotNull(contact, "stream " + pipe.id() + " found no end at node " + node);
                // The pump's and the valve's upstream end faces west (towards the drum), the downstream end east.
                var expected = other < node ? PhysicalFluidTopology.Direction.WEST : east;
                assertEquals(expected, contact.direction(), "stream " + pipe.id() + " at node " + node);
                assertTrue(contact.cell().equals(byId.get(node).position()));
                found++;
            }
        }
        assertEquals(4, found, "two ends at the pump and two at the valve");
    }

    @Test
    void aNearbyPipeFaceDoesNotStealTheRunFromTheConnectedRackLane() {
        var at = new Position("minecraft:overworld", 0, 0, 0);
        var geometry = new PipeResistance.Geometry(1, .05, .000045, 0);
        var transition = Device.builder(1, at, Kind.PIPE, Direction.EAST, geometry, new FlowControl.Passive())
                .joints(1 << Direction.WEST.ordinal() | 1 << Direction.EAST.ordinal()).build();
        var nearby = Device.builder(2, new Position(at.dimension(), -1, 0, 0), Kind.PIPE, Direction.NORTH, geometry, new FlowControl.Passive())
                .joints(1 << Direction.NORTH.ordinal() | 1 << Direction.SOUTH.ordinal()).build();
        var rack = Device.builder(3, new Position(at.dimension(), 1, 0, 0, 1), Kind.PIPE, Direction.EAST, geometry, new FlowControl.Passive())
                .joints(1 << Direction.WEST.ordinal() | 1 << Direction.EAST.ordinal()).slots(1).build();
        var byCell = Map.of(nearby.position(), nearby, rack.position(), rack);
        var contact = PlantSources.nodeContact(transition, 44, 8,
                face -> PhysicalFluidTopology.connectedDevice(byCell::get, Function.identity(), transition, face), id -> List.of(44L));
        assertEquals(new Contact(at, Direction.EAST), contact);
    }

    @Test
    void aVesselUsesTheRealFaceAndKeepsSafetyPortsSeparate() {
        var origin = new Position("minecraft:overworld", 0, 0, 0);
        var geometry = new PipeResistance.Geometry(1, .05, .000045, 0);
        var kind = PlantKinds.device(Kind.RESERVOIR, null);
        var bare = Device.builder(1, origin, Kind.RESERVOIR, Direction.EAST, geometry, new FlowControl.Passive()).build();
        var plain = new PlantSources.Placed("a", "V-1", "", kind, Params.none(), null, null, 0, 0, "");
        assertEquals("gas", PlantSources.tilePort(plain, 1, new Contact(origin, Direction.UP), bare));
        assertEquals("in", PlantSources.tilePort(plain, 1, new Contact(origin, Direction.NORTH), bare));
        assertEquals("oil", PlantSources.tilePort(plain, 1, new Contact(origin, Direction.DOWN), bare));

        var crown = new Position(origin.dimension(), 0, 10, 0);
        var fitted = Device.builder(1, origin, Kind.RESERVOIR, Direction.EAST, geometry, new FlowControl.Passive())
                .ports(List.of(new PhysicalFluidTopology.Port(crown, Direction.NORTH, PhasePort.VAPOR, ConnectionRole.BLANKET),
                        new PhysicalFluidTopology.Port(crown, Direction.SOUTH, PhasePort.VAPOR, ConnectionRole.RELIEF),
                        new PhysicalFluidTopology.Port(crown, Direction.UP, PhasePort.VAPOR))).build();
        var shape = EquipmentShape.drum(2, 6, EquipmentShape.Orientation.VERTICAL, EquipmentShape.Heading.NORTH, 0);
        var constructed = new PlantSources.Placed("a", "V-1", "", kind, Params.none(), shape, origin, 0, 0, "");
        for (var vessel : List.of(plain, constructed)) {
            assertEquals("blanket", PlantSources.tilePort(vessel, 1, new Contact(crown, Direction.NORTH), fitted));
            assertEquals("relief", PlantSources.tilePort(vessel, 1, new Contact(crown, Direction.SOUTH), fitted));
        }
        assertEquals("gas", PlantSources.tilePort(plain, 1, new Contact(crown, Direction.UP), fitted));
    }

    /** A desalter's port node {@code id} as the sheet places it on its tile ({@code tileOf}), null for a node no unit's. */
    private static PlantSheet.@Nullable Node desalterNode(long id, Map<Long, String> tileOf) {
        return unitNode(id, tileOf, false, "desalter");
    }

    /** A cut unit's port node {@code id} on its tile of type {@code type} ({@code boiler}: a boiler's), null for a node no unit's. */
    private static PlantSheet.@Nullable Node unitNode(long id, Map<Long, String> tileOf, boolean boiler, String type) {
        var port = PlantSources.unitPort(id, unit -> boiler, hidden -> null);
        return port == null ? null : PlantSources.unitNode(id, port, tileOf, (key, role) -> PlantKinds.port(type, role, 1));
    }

    /**
     * The owner's report of 2026-12-12 ("steam generator not showing on dcs correctly ... not connected"; batch
     * 2026-12-12-dcs-boiler-lines): each of a shell boiler's port nodes meets its tile at its nozzle's port, feedwater in at
     * {@code feed}, fuel in at {@code fuel}, steam and blowdown out at {@code steam} and {@code blowdown}, a fitted safety
     * valve's outlet at {@code relief}; once it met the tile at no port and every line ended open.
     */
    @Test
    void aShellBoilersCutLinesMeetTheirOwnPorts() {
        var kind = PlantKinds.structure(EquipmentShape.Kind.SHELL_BOILER, true, null);
        var boiler = new PlantSheet.Spec("b", "B-0001", "", kind, Params.none(), List.of(1L), "", 0, 0);
        var ports = Map.of(BoilerCut.Nozzle.FEEDWATER, "feed", BoilerCut.Nozzle.STEAM, "steam", BoilerCut.Nozzle.BLOWDOWN, "blowdown",
                BoilerCut.Nozzle.FUEL, "fuel", BoilerCut.Nozzle.RELIEF, "relief");
        var islands = new ArrayList<PlantSheet.Island>();
        int k = 0;
        for (var nozzle : BoilerCut.Nozzle.values()) {
            long id = BoilerCut.identity(1, nozzle, true);
            var endpoint = unitNode(id, Map.of(1L, "b"), true, "shell_boiler");
            assertEquals(new PlantSheet.Node(id, "b", ports.get(nozzle), ""), endpoint, nozzle.name());
            assertEquals(PlantSheet.Node.open(id, ""), unitNode(id, Map.of(), true, "shell_boiler"), "no tile holds the boiler");
            var boundary = PlantSheet.Node.open(10 + k, "");
            islands.add(new PlantSheet.Island(List.of(endpoint, boundary), List.of(new PlantSheet.Run(100 + k, 0, 1, null, null, Double.NaN))));
            k++;
        }
        var sheet = PlantSheet.build(List.of(boiler), islands);
        assertEquals(5, sheet.streams().size(), "every line is drawn");
        for (var nozzle : BoilerCut.Nozzle.values()) {
            boolean in = nozzle == BoilerCut.Nozzle.FEEDWATER || nozzle == BoilerCut.Nozzle.FUEL;
            assertTrue(sheet.streams().stream().anyMatch(s -> (in ? s.to() : s.from()).equals(new PlantSheet.End("B-0001", ports.get(nozzle), ""))
                    && (in ? s.from() : s.to()).isOpen()), nozzle + " " + (in ? "into" : "out of") + " its port: " + sheet.streams());
        }
    }

    /**
     * A cooling tower's hidden ports (batch 2026-12-12-dcs-boiler-lines): the makeup void and the blowdown generator on the
     * player's lines meet the tower's tile at {@code makeup} and {@code blowdown}; the two inner ports, on the basin's island,
     * at no port, so the run between them and the basin lies inside the tile. Once they were plain voids and generators: their
     * lines ended open and the tower's tile had none.
     */
    @Test
    void aCoolingTowersHiddenPortsMeetItsTile() {
        long basin = 5, makeupIn = 6, give = 7, take = 8, blowdownOut = 9;
        LongFunction<PlantSources.UnitPort> hidden = id -> id >= makeupIn && id <= blowdownOut
                ? new PlantSources.UnitPort(basin, PlantSources.towerRole(id, makeupIn, blowdownOut)) : null;
        String type = com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit.INDUCED;
        Function<Long, PlantSheet.Node> node = id -> {
            var port = PlantSources.unitPort(id, unit -> false, hidden);
            return port == null ? null : PlantSources.unitNode(id, port, Map.of(basin, "t"), (key, role) -> PlantKinds.port(type, role, 1));
        };
        assertEquals(new PlantSheet.Node(makeupIn, "t", "makeup", ""), node.apply(makeupIn));
        assertEquals(new PlantSheet.Node(blowdownOut, "t", "blowdown", ""), node.apply(blowdownOut));
        assertEquals(new PlantSheet.Node(give, "t", null, ""), node.apply(give));
        assertEquals(new PlantSheet.Node(take, "t", null, ""), node.apply(take));
        assertNull(node.apply(basin), "the basin is no hidden port");

        var tower = new PlantSheet.Spec("t", "CT-0005", "", PlantKinds.structure(EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER, false, null),
                Params.none(), List.of(basin), "", 0, 0);
        var makeup = new PlantSheet.Island(List.of(PlantSheet.Node.open(20, ""), node.apply(makeupIn)),
                List.of(new PlantSheet.Run(200, 0, 1, null, null, Double.NaN)));
        var inner = new PlantSheet.Island(List.of(new PlantSheet.Node(basin, "t", null, ""), node.apply(give), node.apply(take)),
                List.of(new PlantSheet.Run(201, 1, 0, null, null, Double.NaN), new PlantSheet.Run(202, 0, 2, null, null, Double.NaN)));
        var blowdown = new PlantSheet.Island(List.of(node.apply(blowdownOut), PlantSheet.Node.open(21, "")),
                List.of(new PlantSheet.Run(203, 0, 1, null, null, Double.NaN)));
        var sheet = PlantSheet.build(List.of(tower), List.of(makeup, inner, blowdown));
        assertEquals(2, sheet.streams().size(), "the makeup and the blowdown; the inner runs are inside the tile: " + sheet.streams());
        assertTrue(sheet.streams().stream().anyMatch(s -> s.to().equals(new PlantSheet.End("CT-0005", "makeup", "")) && s.from().isOpen()), sheet.streams().toString());
        assertTrue(sheet.streams().stream().anyMatch(s -> s.from().equals(new PlantSheet.End("CT-0005", "blowdown", "")) && s.to().isOpen()), sheet.streams().toString());
    }

    @Test
    void aDesaltersFourCutLinesMeetTheirOwnNozzles() {
        var kind = PlantKinds.structure(EquipmentShape.Kind.DESALTER, true, null);
        var vessel = new PlantSheet.Spec("a", "D-1", "", kind, Params.none(), List.of(1L), "", 0, 0);
        var ports = List.of("in", "wash", "oil", "brine");
        var islands = new ArrayList<PlantSheet.Island>();
        for (var nozzle : DesalterCut.Nozzle.values()) {
            long id = DesalterCut.identity(1, nozzle, true);
            var endpoint = desalterNode(id, Map.of(1L, "a"));
            assertNotNull(endpoint);
            assertEquals(ports.get(nozzle.ordinal()), endpoint.port());
            assertEquals(PlantSheet.Node.open(id, ""), desalterNode(id, Map.of()));
            assertNull(desalterNode(DesalterCut.identity(1, nozzle, false), Map.of(1L, "a")));
            var boundary = PlantSheet.Node.open(10 + nozzle.ordinal(), nozzle.inlet() ? PlantSheet.SOURCE : PlantSheet.SINK);
            islands.add(new PlantSheet.Island(List.of(endpoint, boundary),
                    List.of(new PlantSheet.Run(100 + nozzle.ordinal(), 0, 1, null, null, Double.NaN))));
        }
        var sheet = PlantSheet.build(List.of(vessel), islands);
        assertEquals(4, sheet.streams().size());
        for (int i = 0; i < ports.size(); i++) {
            var stream = sheet.streams().get(i);
            var onVessel = i < 2 ? stream.to() : stream.from();
            assertEquals("D-1", onVessel.tile());
            assertEquals(ports.get(i), onVessel.port());
            assertTrue((i < 2 ? stream.from() : stream.to()).isOpen());
        }
    }

    @Test
    void aDesaltersSeparateReliefNodeDrawsFromItsSafetyValveToTheFlare() {
        long reliefId = DesalterCut.reliefPort(1);
        var reliefNode = desalterNode(reliefId, Map.of(1L, "desalter"));
        assertEquals(new PlantSheet.Node(reliefId, "desalter", "relief", ""), reliefNode);
        assertEquals(PlantSheet.Node.open(reliefId, ""), desalterNode(reliefId, Map.of()));

        var vessel = new PlantSheet.Spec("desalter", "D-1", "", PlantKinds.structure(EquipmentShape.Kind.DESALTER, true, null),
                Params.none(), List.of(1L), "", 0, 0);
        var flare = new PlantSheet.Spec("flare", "FL-1", "", PlantKinds.structure(EquipmentShape.Kind.FLARE_STACK, false, null),
                Params.none(), List.of(2L), "", 18, 0);
        var island = new PlantSheet.Island(List.of(PlantSheet.Node.fold(-99), reliefNode, new PlantSheet.Node(2, "flare", "in", "")),
                List.of(new PlantSheet.Run(100, 1, 0, null, null, Double.NaN),
                        new PlantSheet.Run(101, 0, 2, null, null, Double.NaN)));
        var plant = PlantSheet.build(List.of(vessel, flare), List.of(island));
        assertEquals(1, plant.streams().size());
        var stream = plant.streams().getFirst();
        assertEquals(new PlantSheet.End("D-1", "relief", ""), stream.from());
        assertEquals(new PlantSheet.End("FL-1", "in", ""), stream.to());

        var layout = PlantOverlay.layout(plant, Measure.fixed(6));
        var relief = layout.place("D-1", "relief");
        var oil = layout.place("D-1", "oil");
        assertNotNull(relief);
        assertNotNull(oil);
        assertTrue(relief.held());
        assertEquals(PortColours.VAPOUR, relief.rgb());
        assertEquals(SheetLayout.Side.TOP, relief.side());
        assertTrue(relief.x() > oil.x());
        assertArrayEquals(new int[]{relief.x(), relief.y()}, layout.line(stream.id()).at(true));
        var uncabled = PlantOverlay.layout(PlantSheet.build(List.of(vessel), List.of()), Measure.fixed(6));
        assertNull(uncabled.place("D-1", "relief"));
        assertNull(SheetLayout.of(layout.sheet(), Measure.fixed(6)).place("D-1", "relief"));
    }

    @Test
    void aDesaltersCompiledOilOutletConnectsToTheThirdPumparoundTubeInlet() {
        var dim = "minecraft:overworld";
        var east = Direction.EAST;
        var west = Direction.WEST;
        var geometry = new PipeResistance.Geometry(1, .05, .000045, 0);
        var passive = new FlowControl.Passive();
        var desalterAt = new Position(dim, 0, 0, 0);
        var tubeIn = new Position(dim, 2, 0, 0);
        var tubeOut = new Position(dim, 3, 0, 0);
        long vessel = 1, cooler = 3, sink = 5;
        long oil = DesalterCut.identity(vessel, DesalterCut.Nozzle.OIL, true);
        var devices = List.of(
                Device.builder(vessel, desalterAt, Kind.RESERVOIR, east, geometry, passive)
                        .ports(List.of(new PhysicalFluidTopology.Port(desalterAt, east, PhasePort.BOOT_HC))).build(),
                Device.builder(2, new Position(dim, 1, 0, 0), Kind.PIPE, east, geometry, passive).build(),
                Device.builder(cooler, tubeIn, Kind.HEAT_SIDE, east, HeatSides.tubePassage(.5, 2), passive)
                        .ports(List.of(new PhysicalFluidTopology.Port(tubeIn, west, PhasePort.BULK, ConnectionRole.INLET),
                                new PhysicalFluidTopology.Port(tubeOut, east, PhasePort.BULK, ConnectionRole.OUTLET)))
                        .heat(new HeatUnit(HeatSides.Unit.EXCHANGER, HeatSides.Side.TUBE, 450, 0)).build(),
                Device.builder(4, new Position(dim, 4, 0, 0), Kind.PIPE, east, geometry, passive).build(),
                Device.builder(sink, new Position(dim, 5, 0, 0), Kind.VOID, east, geometry, passive).build());
        var model = FluidTestSupport.networkModel();
        var ambient = model.initialNitrogenCharge(1, 298.15, 101_325, () -> {});
        var boundaries = Map.of(oil, new PassiveNetwork.Reservoir(oil, 0, ambient, PassiveNetwork.NodeKind.GENERATOR),
                sink, new PassiveNetwork.Reservoir(sink, 0, ambient, PassiveNetwork.NodeKind.VOID));
        var valve = FlowControl.ControlValve.port();
        var cut = Map.of(vessel, List.of(new PhysicalFluidTopology.OutletValve(PhasePort.BULK, 0, valve, true),
                new PhysicalFluidTopology.OutletValve(PhasePort.BULK, 1, valve, true),
                new PhysicalFluidTopology.OutletValve(PhasePort.BOOT_HC, valve),
                new PhysicalFluidTopology.OutletValve(PhasePort.BOOT_WATER, valve)));
        var compiled = PhysicalFluidTopology.compile(devices, boundaries, Map.of(), ambient, Set.of(), Map.of(), Set.of(), Map.of(), cut);
        assertEquals(1, compiled.islands().size());
        var graph = compiled.islands().getFirst().graph();
        assertTrue(graph.reservoirs().stream().anyMatch(node -> node.id() == oil));
        assertTrue(graph.reservoirs().stream().noneMatch(node -> node.id() == vessel));

        var pump = ColumnComponents.Pump.STANDARD;
        var condenser = ColumnComponents.Condenser.EXCHANGER;
        var trays = new ColumnTrays(20, 10, List.of(), List.of(),
                List.of(new ColumnTrays.Pumparound(6, 4), new ColumnTrays.Pumparound(11, 9), new ColumnTrays.Pumparound(16, 14)),
                new ColumnComponents(condenser, pump, List.of(pump, pump, pump), false, false));
        var params = ColumnDoor.drawn(trays);
        var slot = ColumnBlueprint.pumparoundCooler(3);
        var inlet = PlantKinds.column(slot, EquipmentShape.Role.TUBE_INLET, params, condenser);
        var outlet = PlantKinds.column(slot, EquipmentShape.Role.TUBE_OUTLET, params, condenser);
        assertEquals("pa/3/a", inlet);
        assertEquals("pa/3/b", outlet);
        var nodes = new ArrayList<PlantSheet.Node>();
        for (var reservoir : graph.reservoirs()) {
            long id = reservoir.id();
            if (id == sink) nodes.add(PlantSheet.Node.open(id, PlantSheet.SINK + "Rundown"));
            else if (id == oil) nodes.add(desalterNode(id, Map.of(vessel, "desalter")));
            else nodes.add(PlantSheet.Node.fold(id));
        }
        var runs = new ArrayList<PlantSheet.Run>();
        for (var pipe : graph.pipes()) {
            if (pipe.id() == PhysicalFluidTopology.sideIdentity(cooler)) {
                nodes.set(pipe.first(), new PlantSheet.Node(nodes.get(pipe.first()).id(), "tower", inlet, ""));
                nodes.set(pipe.second(), new PlantSheet.Node(nodes.get(pipe.second()).id(), "tower", outlet, ""));
            } else {
                runs.add(new PlantSheet.Run(pipe.id(), pipe.first(), pipe.second(), null, null, Double.NaN));
            }
        }
        var desalter = new PlantSheet.Spec("desalter", "D-1", "", PlantKinds.structure(EquipmentShape.Kind.DESALTER, true, null),
                Params.none(), List.of(vessel), "", 0, 0);
        var column = new PlantSheet.Spec("tower", "T-1", "", PlantKinds.COLUMN, params, List.of(cooler), "", 20, 0);
        var sheet = PlantSheet.build(List.of(desalter, column), List.of(new PlantSheet.Island(nodes, runs)));
        var feeds = sheet.streams().stream().filter(stream -> stream.to().equals(new PlantSheet.End("T-1", "pa/3/a", ""))).toList();
        assertEquals(1, feeds.size(), "one line reaches the cooler inlet");
        assertEquals(new PlantSheet.End("D-1", "oil", ""), feeds.getFirst().from(), "the feed comes from the desalter nozzle");
    }

    @Test
    void aCompiledPipeTurnsThroughTheDivertersSelectedOutlet() {
        var origin = new Position("minecraft:overworld", 0, 0, 0);
        String dim = origin.dimension();
        var geometry = new PipeResistance.Geometry(1, .05, .000045, 0);
        var passive = new FlowControl.Passive();
        var inlet = Direction.WEST;
        var devices = List.of(
                Device.builder(1, origin, Kind.RESERVOIR, Direction.EAST, geometry, passive).build(),
                Device.builder(2, new Position(dim, 1, 0, 0), Kind.PIPE, Direction.EAST, geometry, passive).build(),
                Device.builder(3, new Position(dim, 2, 0, 0), Kind.DIVERTER_VALVE, inlet, geometry, passive)
                        .joints(PhysicalFluidTopology.diverterJoints(inlet, 2)).build(),
                Device.builder(4, new Position(dim, 2, 0, -1), Kind.PIPE, Direction.NORTH, geometry, passive).build(),
                Device.builder(5, new Position(dim, 2, 0, -2), Kind.RESERVOIR, Direction.NORTH, geometry, passive).build());
        var model = FluidTestSupport.networkModel();
        var charge = model.initialNitrogenCharge(1, 298.15, 101_325, () -> {});
        var compiled = PhysicalFluidTopology.compile(devices, Map.of(1L, new PassiveNetwork.Reservoir(1, 0, charge),
                5L, new PassiveNetwork.Reservoir(5, 0, charge)));
        var island = compiled.islands().getFirst();
        var pipe = island.graph().pipes().getFirst();
        assertEquals(1, island.graph().pipes().size(), "the graph still has one physical pipe");
        var waypoints = island.pipeDiverters().get(pipe.id());
        assertNotNull(waypoints);
        assertEquals(1, waypoints.size());
        assertEquals(3, waypoints.getFirst().device());
        assertEquals(2, waypoints.getFirst().outlet());
        assertEquals(island.graph().reservoirs().get(pipe.first()).id() == 1, waypoints.getFirst().firstFacesInlet());

        var drum = PlantKinds.device(Kind.RESERVOIR, null);
        var diverter = PlantKinds.device(Kind.DIVERTER_VALVE, null);
        var specs = List.of(new PlantSheet.Spec("feed", "V-1", "", drum, Params.none(), List.of(1L), "", 0, 0),
                new PlantSheet.Spec("product", "V-5", "", drum, Params.none(), List.of(5L), "", 2, -2),
                new PlantSheet.Spec("valve", "XV-3", "", diverter, PlantKinds.diverter(), List.of(3L), "", 2, 0));
        var nodes = new ArrayList<>(island.graph().reservoirs().stream()
                .map(node -> new PlantSheet.Node(node.id(), node.id() == 1 ? "feed" : "product", node.id() == 1 ? "oil" : "in", ""))
                .toList());
        var runs = new ArrayList<PlantSheet.Run>();
        var run = new PlantSheet.Run(pipe.id(), pipe.first(), pipe.second(), null, null, Double.NaN);
        PlantSources.addDiverterLegs(nodes, runs, run, waypoints, Map.of(3L, "valve"));
        var sheet = PlantSheet.build(specs, List.of(new PlantSheet.Island(nodes, runs)));
        assertEquals(2, sheet.streams().size());
        assertEquals(2, sheet.streams().stream().map(PlantSheet.Stream::id).distinct().count());
        assertTrue(sheet.streams().stream().allMatch(stream -> stream.pipe() == pipe.id()));
        assertTrue(sheet.streams().stream().anyMatch(stream -> stream.from().tile().equals("V-1")
                && stream.to().equals(new PlantSheet.End("XV-3", "in", ""))));
        assertTrue(sheet.streams().stream().anyMatch(stream -> stream.from().equals(new PlantSheet.End("XV-3", "out/3", ""))
                && stream.to().tile().equals("V-5")));
    }

    /**
     * A COMPLETE column's tile holds devices that are no members: a fitting the compiler keeps as a node (a product valve) and
     * any device of its tile no slot names. A stream's end at a fitting is its slot's block port; at a device with no slot, or a
     * member with no shape and no registered device, no port is named; none throws (the second lane's NullPointerException in
     * the column-dcs batches, 2026-12-03).
     */
    @Test
    void aColumnsFittingNodeEndsAtItsSlotsBlockPortAndNoMissingMemberThrows() {
        var origin = new PhysicalFluidTopology.Position("minecraft:overworld", 0, 0, 0);
        var placed = new PlantSources.Placed("0,0,0", "COL-0010", "", PlantKinds.COLUMN, com.wormzjl.icheme.science.flowsheet.Params.none(), null, origin, 0, 0, "");
        placed.report = report();
        placed.members.put(10L, new PlantSources.Member(ColumnBlueprint.COLUMN, null, origin));
        placed.slotOf.put(10L, ColumnBlueprint.COLUMN);
        placed.slotOf.put(31L, ColumnBlueprint.DISTILLATE_VALVE);
        var east = PhysicalFluidTopology.Direction.EAST;
        var contact = new PhysicalFluidTopology.Contact(new PhysicalFluidTopology.Position("minecraft:overworld", 3, 0, 0), east);
        var valve = PhysicalFluidTopology.Device.builder(31, contact.cell(), Kind.PIPE, east, new PipeResistance.Geometry(1, .05, .000045, 0),
                FlowControl.ControlValve.unconfigured()).build();
        assertEquals("distillate", PlantSources.tilePort(placed, 31, contact, valve), "the distillate valve's end is the column's distillate port");
        assertEquals("distillate", PlantSources.tilePort(placed, 31, new PhysicalFluidTopology.Contact(contact.cell(), PhysicalFluidTopology.Direction.WEST), valve),
                "both its ends, as a fitting pipe's");
        assertNull(PlantSources.tilePort(placed, 32, contact, null), "a device of the tile no slot names: no port");
        assertNull(PlantSources.tilePort(placed, 10, contact, null), "a member with no shape and no registered device: no port");
        assertNull(PlantSources.tilePort(placed, 10, new PhysicalFluidTopology.Contact(contact.cell(), PhysicalFluidTopology.Direction.NORTH), valve),
                "a member with no shape, its device's contact across its facing: no port");
    }
}
