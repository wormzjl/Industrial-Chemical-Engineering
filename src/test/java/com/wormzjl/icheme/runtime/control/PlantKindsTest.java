package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.client.gui.flowsheet.Tiles;
import com.wormzjl.icheme.science.assembly.Blueprint;
import com.wormzjl.icheme.science.assembly.ColumnBlueprint;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.UnitTypes;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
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
                ColumnBlueprint.REFLUX_VALVE, ColumnBlueprint.DISTILLATE_VALVE, ColumnBlueprint.FEED_VALVE, ColumnBlueprint.REBOILER, ColumnBlueprint.BOTTOMS_VALVE));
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
