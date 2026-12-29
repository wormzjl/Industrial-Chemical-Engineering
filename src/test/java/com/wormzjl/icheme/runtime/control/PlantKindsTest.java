package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.control.PlantOverlay;
import com.wormzjl.icheme.client.gui.flowsheet.Tiles;
import com.wormzjl.icheme.science.assembly.Blueprint;
import com.wormzjl.icheme.science.assembly.ColumnBlueprint;
import com.wormzjl.icheme.science.equipment.BatchStillOptions;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.CoolingTower;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.UnitTypes;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.flowsheet.unit.PrimeMoverUnit;
import com.wormzjl.icheme.science.machine.CentrifugalPump;
import com.wormzjl.icheme.science.machine.PrimeMover;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The built-to-sheet table's gate (batch 2026-12-01-control-system, brief 13 step 1): every port id {@link PlantKinds} gives is
 * one the type's model shows for the params the table gives (its ports less its passages' roles, plus each passage's two ends, as
 * {@code SheetLayout} shows them), and every mapped kind draws as the symbol the table names through {@code Tiles.symbol} with
 * the sizing's FIXED variant.
 */
class PlantKindsTest {
    /** A column with every row the door can hold: four draws, two steam stages, two pumparounds, a kettle and an ejector. */
    static final ColumnTrays DESIGNED = new ColumnTrays(20, 10, List.of(3, 6, 9, 12), List.of(18, 19),
            List.of(new ColumnTrays.Pumparound(4, 2), new ColumnTrays.Pumparound(8, 6)),
            new ColumnComponents(ColumnComponents.Condenser.EXCHANGER, ColumnComponents.Pump.STANDARD,
                    List.of(ColumnComponents.Pump.STANDARD, ColumnComponents.Pump.IN_LINE), true, true));

    /** The port ids a sheet shows for {@code type} with {@code params}: the model's roles, a passage's two ends in place of its roles. */
    static Set<String> shown(String type, Params params) {
        var model = UnitTypes.model(type);
        assertNotNull(model, type + " has a model");
        var out = new HashSet<String>();
        for (var port : model.ports(params)) out.add(port.id());
        for (var passage : model.passages(params)) {
            out.remove(passage.in());
            out.remove(passage.out());
            out.add(passage.a());
            out.add(passage.b());
        }
        return out;
    }

    /** The symbol {@code kind} draws as: {@code Tiles.symbol} of a unit of its type, the sizing holding its variant as FIXED. */
    static String symbol(PlantKinds.Kind kind, Params params) {
        var unit = new Flowsheet.Unit("U1", kind.type(), "", 0, 0, params, new JsonObject());
        var sizing = kind.variant() == null ? SizingFacts.NONE
                : SizingFacts.NONE.with("U1", new SizingFacts.UnitFacts(SizingFacts.Mode.FIXED, kind.variant(), null, null, new JsonObject(), new JsonObject()));
        var symbol = Tiles.symbol(unit, sizing);
        assertNotNull(symbol, kind.type() + " has a symbol");
        return symbol.name();
    }

    @Test
    void everyStructureNozzleMeetsAPortItsModelShowsAndDrawsAsItsSymbol() {
        var placeholders = new ArrayList<EquipmentShape.Kind>();
        var none = EnumSet.noneOf(EquipmentShape.Kind.class);
        for (var built : EquipmentShape.Kind.values())
            for (boolean lying : new boolean[]{false, true}) {
                var kind = PlantKinds.structure(built, lying, DESIGNED);
                if (kind == null) {
                    none.add(built);
                    continue;
                }
                if (kind.placeholder()) {
                    if (!lying) placeholders.add(built);
                    assertNull(kind.symbol(), built + ": a placeholder names no symbol");
                    continue;
                }
                var params = PlantKinds.params(built);
                var shown = shown(kind.type(), params);
                int ports = 0;
                for (var role : EquipmentShape.Role.values())
                    for (int ordinal = 1; ordinal <= 4; ordinal++) {
                        var port = PlantKinds.port(kind.type(), role, ordinal);
                        if (port == null) continue;
                        ports++;
                    if (PlantKinds.auxiliaryPortDirection(kind.type(), port) != null && !shown.contains(port)) continue;
                        assertTrue(shown.contains(port), built + " " + role + " " + ordinal + " gives " + port + ", not in " + shown);
                    }
                assertTrue(ports > 0, built + " meets at least one port");
                assertEquals(kind.symbol(), symbol(kind, params), built + (lying ? " lying" : ""));
            }
        assertEquals(EnumSet.of(EquipmentShape.Kind.MOTOR, EquipmentShape.Kind.GENERATOR, EquipmentShape.Kind.GEARBOX, EquipmentShape.Kind.SUBSTATION), none,
                "only shaft units and the substation, which stand on no process line, are no tile");
        System.out.println("PLACEHOLDER KINDS " + placeholders);
    }

    @Test
    void bothFurnaceDesignsGiveEachCoilItsOwnPhysicalNozzles() {
        for (var kind : List.of(EquipmentShape.Kind.VERTICAL_HEATER, EquipmentShape.Kind.CABIN_HEATER))
            assertEquals(Set.of("convection_a", "convection_b", "radiant_a", "radiant_b"), shown("fired_heater", PlantKinds.params(kind)));
        assertEquals("convection_a", PlantKinds.port("fired_heater", EquipmentShape.Role.CONVECTION_INLET, 1));
        assertEquals("convection_b", PlantKinds.port("fired_heater", EquipmentShape.Role.CONVECTION_OUTLET, 1));
        assertEquals("radiant_a", PlantKinds.port("fired_heater", EquipmentShape.Role.RADIANT_INLET, 1));
        assertEquals("radiant_b", PlantKinds.port("fired_heater", EquipmentShape.Role.RADIANT_OUTLET, 1));
    }

    @Test
    void theDcsShowsTheActualNozzlesOfBuiltVesselsHeatersAndCoolingTowers() {
        var heading = EquipmentShape.Heading.NORTH;
        var tank = EquipmentShape.storage(EquipmentShape.Kind.TANK, 12, 8, heading, 0);
        var drum = EquipmentShape.drum(3, 6, EquipmentShape.Orientation.VERTICAL, heading, 4,
                List.of(new EquipmentShape.Connection(1, 5, 0), new EquipmentShape.Connection(1, 6, 0)));
        var induced = EquipmentShape.unit(EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER, 8, 2, heading, 0);
        var natural = EquipmentShape.unit(EquipmentShape.Kind.NATURAL_DRAFT_COOLING_TOWER, 40, CoolingTower.naturalHeight(40), heading, 0);

        assertEquals(Set.of("in/1", "in/2", "in/3", "in/4", "out/1", "out/2", "out/3", "out/4", "overflow"), drawnPorts(tank));
        assertEquals(Set.of("in/1", "in/2", "out/1", "out/2", "overflow"), drawnPorts(EquipmentShape.storage(EquipmentShape.Kind.TANK, 4, 4, heading, 0)));
        assertTrue(drawnPorts(drum).containsAll(Set.of("side/1", "side/2")));
        var blanket = new PlantSheet.Stream("blanket", PlantSheet.End.open("Nitrogen"), new PlantSheet.End("unit", "blanket", ""), 51);
        var relief = new PlantSheet.Stream("relief", new PlantSheet.End("unit", "relief", ""), PlantSheet.End.open("Flare"), 52);
        var fitted = drawnPorts(drum, List.of(blanket, relief));
        assertTrue(fitted.containsAll(Set.of("side/1", "side/2", "blanket", "relief", "gas")));
        for (var tower : List.of(induced, natural)) {
            // The basin's makeup and blowdown nozzles since the tile has their ports (D7 of batch 2026-12-10-test-world-utilities).
            assertEquals(Set.of("in", "out", "makeup", "blowdown"), drawnPorts(tower));
            assertEquals("in", PlantKinds.port(tower, EquipmentShape.Role.HOT_WATER_INLET, 1));
            assertEquals("out", PlantKinds.port(tower, EquipmentShape.Role.COLD_WATER_OUTLET, 1));
            assertEquals("makeup", PlantKinds.port(tower, EquipmentShape.Role.WATER, 1));
            assertEquals("blowdown", PlantKinds.port(tower, EquipmentShape.Role.BLOWDOWN, 1));
        }
        for (var heater : List.of(EquipmentShape.unit(EquipmentShape.Kind.VERTICAL_HEATER, 2.5, 4, heading, 3),
                EquipmentShape.unit(EquipmentShape.Kind.CABIN_HEATER, 4, 6, heading, 3),
                EquipmentShape.unit(EquipmentShape.Kind.CABIN_HEATER, 12, 48, heading, 3)))
            assertEquals(Set.of("convection_a", "convection_b", "radiant_a", "radiant_b", "fuel"), drawnPorts(heater));
    }

    /** The direction {@code physicalPorts} gives port {@code id} of a tile of {@code type} with {@code params}. */
    private static com.wormzjl.icheme.science.flowsheet.Port.Direction direction(String type, Params params, String id) {
        var ports = PlantKinds.physicalPorts(type, params);
        assertNotNull(ports);
        return ports.stream().filter(p -> p.id().equals(id)).findFirst().orElseThrow(() -> new AssertionError(id + " not in " + ports)).direction();
    }

    @Test
    void aBuiltNozzleTakesItsDirectionFromItsRole() {
        var in = com.wormzjl.icheme.science.flowsheet.Port.Direction.IN;
        var out = com.wormzjl.icheme.science.flowsheet.Port.Direction.OUT;
        // A storage tank's inlets and outlets by their roles (batch 2026-12-25-amine-absorption).
        var tank = EquipmentShape.storage(EquipmentShape.Kind.TANK, 12, 8, EquipmentShape.Heading.NORTH, 0);
        var tankParams = PlantKinds.params(tank);
        for (int i = 1; i <= 4; i++) {
            assertEquals(in, direction("storage_tank", tankParams, "in/" + i));
            assertEquals(out, direction("storage_tank", tankParams, "out/" + i));
        }
        assertEquals(out, direction("storage_tank", tankParams, "overflow"));
        // A fired heater's coils and fuel by their roles.
        var heater = PlantKinds.params(EquipmentShape.unit(EquipmentShape.Kind.CABIN_HEATER, 4, 6, EquipmentShape.Heading.NORTH, 3));
        assertEquals(in, direction("fired_heater", heater, "convection_a"));
        assertEquals(out, direction("fired_heater", heater, "convection_b"));
        assertEquals(in, direction("fired_heater", heater, "radiant_a"));
        assertEquals(out, direction("fired_heater", heater, "radiant_b"));
        assertEquals(in, direction("fired_heater", heater, "fuel"));
        // The role table and the fixed DCS-only ports agree wherever both name a port.
        for (var built : EquipmentShape.Kind.values()) {
            var kind = PlantKinds.structure(built, false, DESIGNED);
            if (kind == null || kind.placeholder()) continue;
            for (var role : EquipmentShape.Role.values()) {
                var port = PlantKinds.port(kind.type(), role, 1);
                var fixed = port == null ? null : PlantKinds.auxiliaryPortDirection(kind.type(), port);
                if (fixed == null || role.inlet() == null) continue;
                assertEquals(Boolean.valueOf(fixed == in), role.inlet(), built + " " + role + " at " + port);
            }
        }
        // A tank's overflow, named by its shape: the fixed port and the role both say outlet.
        assertEquals("overflow", PlantKinds.port(tank, EquipmentShape.Role.OVERFLOW, 1));
        assertEquals(out, PlantKinds.auxiliaryPortDirection("storage_tank", "overflow"));
        assertEquals(Boolean.FALSE, EquipmentShape.Role.OVERFLOW.inlet());
    }

    @Test
    void everyBuiltNozzlePortItsModelDeclaresPointsTheModelsWay() {
        // D12: the sheet orients a stream by the model's ports (PlantSheet.sense), so a nozzle's role must agree with them.
        var heading = EquipmentShape.Heading.NORTH;
        var still = EquipmentShape.unit(EquipmentShape.Kind.BATCH_STILL, 500, 1, heading, 0);
        var fired = still.withStill(still.still().withHeater(BatchStillOptions.Heater.LIQUID));
        var shapes = List.of(
                EquipmentShape.drum(3, 6, EquipmentShape.Orientation.VERTICAL, heading, 4,
                        List.of(new EquipmentShape.Connection(1, 5, 0), new EquipmentShape.Connection(1, 6, 0))),
                EquipmentShape.storage(EquipmentShape.Kind.TANK, 12, 8, heading, 0),
                EquipmentShape.storage(EquipmentShape.Kind.SPHERE, 8, 1, heading, 2),
                still, fired, fired.withStill(fired.still().withCondenser(BatchStillOptions.Condenser.NONE)),
                EquipmentShape.unit(EquipmentShape.Kind.VERTICAL_HEATER, 2.5, 4, heading, 3),
                EquipmentShape.unit(EquipmentShape.Kind.CABIN_HEATER, 4, 6, heading, 3),
                PrimeMoverUnit.shape(PrimeMover.Family.GAS_TURBINE, 1, false),
                PrimeMoverUnit.shape(PrimeMover.Family.GAS_TURBINE, 1, true));
        for (var shape : shapes) {
            var kind = PlantKinds.structure(shape);
            assertNotNull(kind);
            var params = PlantKinds.used(PlantKinds.params(shape), java.util.Map.of());
            var model = UnitTypes.model(kind.type());
            assertNotNull(model);
            var declared = new java.util.HashMap<String, com.wormzjl.icheme.science.flowsheet.Port.Direction>();
            for (var port : model.ports(params)) declared.put(port.id(), port.direction());
            if (kind.type().equals("fired_heater"))
                for (var passage : model.passages(params)) {
                    declared.put(passage.a(), com.wormzjl.icheme.science.flowsheet.Port.Direction.IN);
                    declared.put(passage.b(), com.wormzjl.icheme.science.flowsheet.Port.Direction.OUT);
                }
            var ports = PlantKinds.physicalPorts(kind.type(), params);
            assertNotNull(ports);
            for (var port : ports) {
                var expected = declared.get(port.id());
                if (expected != null) assertEquals(expected, port.direction(), shape.kind() + " " + port.id());
            }
        }
        assertEquals(com.wormzjl.icheme.science.flowsheet.Port.Direction.OUT,
                direction("gas_turbine", PlantKinds.params(PrimeMoverUnit.shape(PrimeMover.Family.GAS_TURBINE, 1, true)), "steam"),
                "a gas turbine's coil sends its steam out");
    }

    @Test
    void aDrumSideNozzleUsedAsAnOutletDrawsAsAnOutlet() {
        var heading = EquipmentShape.Heading.NORTH;
        var drum = EquipmentShape.drum(3, 6, EquipmentShape.Orientation.VERTICAL, heading, 4,
                List.of(new EquipmentShape.Connection(1, 5, 0), new EquipmentShape.Connection(1, 6, 0)));
        var specs = List.of(new PlantSheet.Spec("d", "V-1", "", PlantKinds.structure(drum), PlantKinds.params(drum), List.of(1L), "", 0, 0),
                new PlantSheet.Spec("p", "P-1", "", PlantKinds.structure(EquipmentShape.Kind.PUMP, false, null), Params.none(), List.of(7L), "", 10, 0));
        // D12: side/1 feeds the pump's suction, an inlet by its role, so the stream leaves the drum there; no flow is published.
        var nodes = List.of(new PlantSheet.Node(1, "d", "side/1", ""), new PlantSheet.Node(2, "p", null, ""));
        var sheet = PlantSheet.build(specs, List.of(new PlantSheet.Island(nodes, List.of(new PlantSheet.Run(10, 0, 1, null, "in", Double.NaN)))));
        var stream = sheet.streams().getFirst();
        assertEquals("V-1", stream.from().tile());
        assertEquals("side/1", stream.from().port());
        var tile = sheet.tiles().stream().filter(t -> t.key().equals("d")).findFirst().orElseThrow();
        var out = com.wormzjl.icheme.science.flowsheet.Port.Direction.OUT;
        assertEquals(out, direction(tile.type(), tile.params(), "side/1"), "the side nozzle used as an outlet draws as one");
        assertEquals(com.wormzjl.icheme.science.flowsheet.Port.Direction.IN, direction(tile.type(), tile.params(), "side/2"),
                "an unconnected side nozzle keeps its bulk role's default, an inlet");
        // The same nozzle filled from a source draws as an inlet.
        var fed = PlantSheet.build(specs.subList(0, 1), List.of(new PlantSheet.Island(List.of(new PlantSheet.Node(1, "d", "side/1", ""),
                PlantSheet.Node.open(5, PlantSheet.SOURCE + "Feed")), List.of(new PlantSheet.Run(11, 1, 0, null, null, Double.NaN)))));
        var fedTile = fed.tiles().getFirst();
        assertEquals(com.wormzjl.icheme.science.flowsheet.Port.Direction.IN, direction(fedTile.type(), fedTile.params(), "side/1"));
        // The direction survives the sheet's wire form.
        var loaded = PlantSheet.load(sheet.save()).tiles().stream().filter(t -> t.key().equals("d")).findFirst().orElseThrow();
        assertEquals(out, direction(loaded.type(), loaded.params(), "side/1"));
    }

    @Test
    void stillWaterFuelAndVapourPortsFollowTheInstalledOptions() {
        var still = EquipmentShape.unit(EquipmentShape.Kind.BATCH_STILL, 500, 1, EquipmentShape.Heading.NORTH, 0);
        assertEquals(Set.of("charge", "residue", "cut/1", "vent", "water_a", "water_b"), drawnPorts(still));
        var liquidFired = still.withStill(still.still().withHeater(BatchStillOptions.Heater.LIQUID));
        assertEquals(Set.of("charge", "residue", "cut/1", "vent", "water_a", "water_b", "fuel"), drawnPorts(liquidFired));
        var externalCondenser = liquidFired.withStill(liquidFired.still().withCondenser(BatchStillOptions.Condenser.NONE));
        assertEquals(Set.of("charge", "residue", "vapour", "fuel"), drawnPorts(externalCondenser));
    }

    @Test
    void aGasTurbineShowsTheSteamCoilPortsOnlyWhenTheCoilIsInstalled() {
        assertEquals(Set.of("fuel"), drawnPorts(PrimeMoverUnit.shape(PrimeMover.Family.GAS_TURBINE, 1, false)));
        assertEquals(Set.of("fuel", "feedwater", "steam"), drawnPorts(PrimeMoverUnit.shape(PrimeMover.Family.GAS_TURBINE, 1, true)));
    }

    private static Set<String> drawnPorts(EquipmentShape shape) {
        return drawnPorts(shape, List.of());
    }

    private static Set<String> drawnPorts(EquipmentShape shape, List<PlantSheet.Stream> streams) {
        var kind = PlantKinds.structure(shape);
        assertNotNull(kind);
        var tile = new PlantSheet.Tile("unit", "unit", "", kind.type(), kind.variant(), PlantKinds.params(shape),
                List.of(1L), "", 0, 0, true, List.of());
        var layout = PlantOverlay.layout(new PlantSheet(List.of(tile), streams, 0), Measure.fixed(6));
        var box = layout.box("unit");
        assertNotNull(box);
        assertTrue(!box.placeholder());
        var positions = new HashSet<List<Integer>>();
        var ids = new HashSet<String>();
        for (var port : box.places()) {
            assertTrue(positions.add(List.of(port.x(), port.y())), shape.kind() + " overlaps another port at " + port.port());
            assertTrue(ids.add(port.port()));
        }
        return ids;
    }

    @Test
    void aTowerByItselfIsAPlaceholderWhosePortsAreItsNozzlesRoles() {
        assertTrue(PlantKinds.structure(EquipmentShape.Kind.COLUMN, false, null).placeholder());
        assertTrue(PlantKinds.structure(EquipmentShape.Kind.COLUMN, false, DESIGNED).placeholder());
        assertEquals("vapour_outlet", PlantKinds.placeholder(EquipmentShape.Role.VAPOUR_OUTLET));
        for (var role : EquipmentShape.Role.values()) assertNull(PlantKinds.port("column", role, 1), role + ": a tower's nozzle meets no block port");
    }

    /** 7a's door: a kettle, a water-cooled condenser, two pumparounds, two draws, a steam row and an ejector. */
    static final ColumnTrays ASSEMBLED = new ColumnTrays(20, 10, List.of(5, 9), List.of(18),
            List.of(new ColumnTrays.Pumparound(4, 2), new ColumnTrays.Pumparound(8, 6)),
            new ColumnComponents(ColumnComponents.Condenser.EXCHANGER, ColumnComponents.Pump.STANDARD,
                    List.of(ColumnComponents.Pump.STANDARD, ColumnComponents.Pump.STANDARD), true, true));

    @Test
    void everyPortARunLeavingAnAssemblyMeetsIsOneTheColumnBlockShows() {
        var door = ColumnDoor.drawn(ASSEMBLED);
        var shown = shown("column", door);
        var slots = new ArrayList<Blueprint.Slot>(List.of(ColumnBlueprint.COLUMN, ColumnBlueprint.EJECTOR, ColumnBlueprint.CONDENSER, ColumnBlueprint.TRIM_CONDENSER,
                ColumnBlueprint.RECEIVER, ColumnBlueprint.OFFGAS_VALVE, ColumnBlueprint.WATER_VALVE, ColumnBlueprint.REFLUX_PUMP, ColumnBlueprint.REFLUX_TEE,
                ColumnBlueprint.REFLUX_VALVE, ColumnBlueprint.DISTILLATE_VALVE, ColumnBlueprint.FEED_VALVE, ColumnBlueprint.REBOILER, ColumnBlueprint.BOTTOMS_VALVE, ColumnBlueprint.MOTIVE_VALVE));
        for (int i = 1; i <= 3; i++) {
            slots.add(ColumnBlueprint.steamValve(i));
            slots.add(ColumnBlueprint.drawValve(i));
            slots.add(ColumnBlueprint.pumparoundPump(i));
            slots.add(ColumnBlueprint.pumparoundCooler(i));
        }
        var given = new java.util.TreeSet<String>();
        for (var slot : slots) {
            var roles = new ArrayList<EquipmentShape.Role>(List.of(EquipmentShape.Role.values()));
            roles.add(null);
            for (var role : roles) {
                var port = PlantKinds.column(slot, role, door, ColumnComponents.Condenser.EXCHANGER);
                if (port == null) continue;
                given.add(port);
                assertTrue(shown.contains(port), slot + " " + role + " gives " + port + ", not in " + shown);
            }
        }
        assertEquals(new java.util.TreeSet<>(List.of("overhead", "water", "distillate", "feed", "bottoms", "steam/1", "draw/1", "draw/2", "condenser_a", "condenser_b",
                "reboiler_a", "reboiler_b", "pa/1/a", "pa/1/b", "pa/2/a", "pa/2/b", "motive")), given);
        // An ejector's steam line leaves the assembly at its valve.
        assertEquals("motive", PlantKinds.column(ColumnBlueprint.MOTIVE_VALVE, null, door, ColumnComponents.Condenser.EXCHANGER));
        // An air-then-water condenser's water side is its trim's; an air cooler's has none.
        assertEquals("condenser_a", PlantKinds.column(ColumnBlueprint.TRIM_CONDENSER, EquipmentShape.Role.TUBE_INLET, door, ColumnComponents.Condenser.AIR_THEN_WATER));
        assertNull(PlantKinds.column(ColumnBlueprint.CONDENSER, EquipmentShape.Role.TUBE_INLET, door, ColumnComponents.Condenser.AIR_COOLER));
    }

    @Test
    void everyDeviceWithoutAStructureDrawsAsItsSymbolAndItsEndsArePorts() {
        var controls = new ArrayList<FlowControl>();
        controls.add(null);
        controls.add(new FlowControl.Pump(1, 1, true));
        controls.add(new FlowControl.Compressor(1, 2, true, 0, 0));
        controls.add(new FlowControl.PressureValve(1e5));
        controls.add(new FlowControl.Passive());
        var types = new HashSet<String>();
        for (var device : TopologyCompiler.Kind.values())
            for (var control : controls) {
                var kind = PlantKinds.device(device, control);
                if (kind == null) {
                    assertTrue(device == TopologyCompiler.Kind.HEAT_SIDE || device == TopologyCompiler.Kind.PIPE, device + " is a tile");
                    continue;
                }
                types.add(kind.type());
                if (kind.pill()) {
                    assertEquals(kind.symbol(), Tiles.symbol(kind.type()).name());
                    continue;
                }
                var params = kind.type().equals("splitter") ? PlantKinds.diverter() : Params.none();
                assertEquals(kind.symbol(), symbol(kind, params), device + " " + control);
            }
        assertEquals(PlantKinds.device(TopologyCompiler.Kind.PIPE, new FlowControl.Pump(1, 1, true)).type(), "pump");
        assertEquals("pump", PlantKinds.device(TopologyCompiler.Kind.PIPE,
                new FlowControl.Machine(new CentrifugalPump(.01, 20, .8, 1500), 1, true)).type());
        assertEquals(PlantKinds.device(TopologyCompiler.Kind.PIPE, new FlowControl.PressureValve(1e5)).type(), "valve");
        assertNull(PlantKinds.device(TopologyCompiler.Kind.PIPE, new FlowControl.Passive()));
        types.add("mixer");
        for (var type : types) {
            if (type.equals(PlantKinds.FEED) || type.equals(PlantKinds.PRODUCT) || type.equals("drum")) continue;
            var params = type.equals("splitter") ? PlantKinds.diverter() : type.equals("mixer") ? PlantKinds.tee("mixer", 4) : Params.none();
            var shown = shown(type, params);
            int ends = type.equals("splitter") || type.equals("mixer") ? 3 : 1;
            for (int ordinal = 1; ordinal <= ends; ordinal++)
                for (boolean upstream : new boolean[]{true, false}) {
                    var port = PlantKinds.end(type, upstream, ordinal);
                    assertNotNull(port, type + " has its ends");
                    assertTrue(shown.contains(port), type + " end " + port + " in " + shown);
                }
        }
        var drum = shown("drum", Params.none());
        for (var phase : PassiveNetwork.PhasePort.values()) assertTrue(drum.contains(PlantKinds.vessel(phase)), phase + " in " + drum);
    }

    @Test
    void aTeeOfNRunsHasNMinusOneBranches() {
        assertEquals(Set.of("in/1", "in/2", "in/3", "out"), shown("mixer", PlantKinds.tee("mixer", 4)));
        assertEquals(Set.of("in", "out/1", "out/2"), shown("splitter", PlantKinds.tee("splitter", 3)));
        assertEquals(Set.of("in", "out/1", "out/2", "out/3"), shown("splitter", PlantKinds.diverter()));
    }
}
