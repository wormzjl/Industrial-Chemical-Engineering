package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.UtilityPlantPorts.Id;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The utility units' marked connections (batch 2026-12-11-minor-tasks, item 2; owner, 2026-12-11: "Port indicator for boiler
 * and water cooler"): a shell boiler's feedwater, steam and blowdown, and its fuel on a fuel-fired one; a cooling tower's warm
 * water, cold water, makeup and blowdown, of either draught; each at its nozzle's port with its first pipe outside the unit,
 * each name in the language file.
 */
class UtilityPlantPortsTest {
    /** The smallest and largest shell boilers on each heater, the smallest and largest towers of each draught, a banked tower. */
    private static List<EquipmentShape> utilities() {
        var out = new ArrayList<EquipmentShape>();
        for (var kind : List.of(Kind.SHELL_BOILER, Kind.INDUCED_DRAFT_COOLING_TOWER, Kind.NATURAL_DRAFT_COOLING_TOWER)) {
            var design = UnitDesign.of(kind);
            for (double size : new double[] {design.minSize(), design.maxSize()}) {
                int length = design.defaultLength(size);
                var base = EquipmentShape.unit(kind, size, length, Heading.NORTH, ProcessUnit.minSupport(kind, size, length));
                if (kind != Kind.SHELL_BOILER) out.add(base);
                else for (var heater : EquipmentShape.BoilerHeater.values()) out.add(base.withBoilerHeater(heater));
            }
        }
        // The test world's tower: three 12 m cells in one row, one warm water inlet and one basin outlet set for the bank.
        out.add(EquipmentShape.unit(Kind.INDUCED_DRAFT_COOLING_TOWER, 12, 2, Heading.NORTH, 0).withTowerBank(new TowerBank(3, 1)));
        return out;
    }

    @Test
    void everyUtilityUnitNamesItsConnectionsAtTheirNozzlesPorts() {
        int checked = 0;
        for (var base : utilities())
            for (var heading : Heading.values()) {
                var shape = base.withFront(heading);
                var label = shape + " " + heading;
                var unit = UtilityPlantPorts.unit(shape);
                assertNotNull(unit, label);
                var expected = new ArrayList<Id>();
                for (var id : Id.values())
                    if (id.unit() == unit && (id != Id.FUEL_IN || shape.boilerHeater() == EquipmentShape.BoilerHeater.FUEL)) expected.add(id);
                var ports = UtilityPlantPorts.of(shape);
                assertEquals(expected, ports.stream().map(UtilityPlantPorts.Port::id).toList(), label);
                var layout = ShapeRasterizer.layout(shape);
                var cells = new HashSet<ShapeRasterizer.Cell>(layout.shell());
                cells.addAll(layout.interior());
                for (var port : ports) {
                    assertEquals(NozzleFaces.of(shape, port.id().role()), port.at(), label + " " + port.id() + ": its nozzle's port cell and face");
                    assertTrue(cells.contains(port.at().cell()), label + " " + port.id() + ": on the unit");
                    assertFalse(cells.contains(port.at().firstPipe()), label + " " + port.id() + ": its first pipe outside the unit");
                    assertSame(port.id(), UtilityPlantPorts.of(shape, port.id().role()), label);
                }
                checked++;
            }
        assertTrue(checked >= 44, "utility shapes checked: " + checked);
    }

    @Test
    void theInletsComeInTheOutletsGoOutAndEachStreamKeepsItsColour() {
        for (var id : Id.values()) assertEquals(id.name().endsWith("_IN"), id.inlet(), id.name());
        assertEquals(Id.FEEDWATER_IN.rgb(), Id.MAKEUP_IN.rgb(), "water");
        assertEquals(Id.MAKEUP_IN.rgb(), Id.COLD_WATER_OUT.rgb(), "the tower's cold water is water");
        assertEquals(Id.BOILER_BLOWDOWN_OUT.rgb(), Id.TOWER_BLOWDOWN_OUT.rgb(), "blowdown");
        assertEquals(Id.BOILER_BLOWDOWN_OUT.key(), Id.TOWER_BLOWDOWN_OUT.key(), "one name for both blowdowns");
        assertEquals(5, new HashSet<>(List.of(Id.values()).stream().map(Id::rgb).toList()).size(), "water, steam, warm water, fuel and blowdown");
        assertNull(UtilityPlantPorts.of(EquipmentShape.unit(Kind.EXCHANGER, 1.5, 9, Heading.NORTH, 2), Role.WATER), "another kind has none");
        assertEquals(List.of(), UtilityPlantPorts.of(EquipmentShape.unit(Kind.EXCHANGER, 1.5, 9, Heading.NORTH, 2)));
    }

    @Test
    void eachConnectionsNameIsInTheLanguageFile() throws java.io.IOException {
        try (var in = Objects.requireNonNull(UtilityPlantPortsTest.class.getResourceAsStream("/assets/icheme/lang/en_us.json"))) {
            var lang = com.google.gson.JsonParser.parseString(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            assertEquals(List.of("Feedwater in", "Steam out", "Blowdown out", "Fuel in", "Warm water in", "Cold water out", "Makeup water in", "Blowdown out"),
                    List.of(Id.values()).stream().map(id -> lang.get(id.key()).getAsString()).toList());
        }
    }
}
