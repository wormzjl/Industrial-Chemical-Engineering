package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.DesalterPlantPorts.Id;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A desalter's four marked connections (owner, 2026-11-27: "you need markers on the inlet to make it obvious for users about
 * where to connect oil and where to connect water, as well as outlets"): the crude and the wash water in, the desalted crude
 * and the brine out, each at its nozzle's port, its first pipe outside the unit; the oil's two in one colour, the water's
 * in the other; each name in the language file.
 */
class DesalterPlantPortsTest {
    @Test
    void everyDesalterNamesItsFourConnectionsAtTheirNozzlesPorts() {
        int checked = 0;
        for (var base : ProcessUnitTest.everySize()) {
            if (base.kind() != Kind.DESALTER) continue;
            for (var heading : Heading.values()) {
                var shape = base.withFront(heading);
                var label = shape.diameter() + "x" + shape.tangentLength() + " " + heading;
                var ports = DesalterPlantPorts.of(shape);
                assertEquals(List.of(Id.values()), ports.stream().map(DesalterPlantPorts.Port::id).toList(), label);
                var layout = ShapeRasterizer.layout(shape);
                var cells = new HashSet<ShapeRasterizer.Cell>(layout.shell());
                cells.addAll(layout.interior());
                for (var port : ports) {
                    var at = NozzleFaces.of(shape, port.id().role());
                    assertNotNull(at, label + " " + port.id());
                    assertEquals(at, port.at(), label + " " + port.id() + ": its nozzle's port cell and face");
                    assertTrue(cells.contains(port.at().cell()), label + " " + port.id() + ": on the unit");
                    assertFalse(cells.contains(port.at().firstPipe()), label + " " + port.id() + ": its first pipe outside the unit");
                    assertSame(port.id(), DesalterPlantPorts.of(shape, port.id().role()), label);
                }
                checked++;
            }
        }
        assertTrue(checked >= 8, "desalter sizes checked: " + checked);
    }

    @Test
    void theInletsComeInTheOutletsGoOutAndTheOilAndTheWaterHaveTheirOwnColours() {
        assertTrue(Id.CRUDE_IN.inlet());
        assertTrue(Id.WASH_IN.inlet());
        assertFalse(Id.CRUDE_OUT.inlet());
        assertFalse(Id.BRINE_OUT.inlet());
        assertEquals(Id.CRUDE_IN.rgb(), Id.CRUDE_OUT.rgb());
        assertEquals(Id.WASH_IN.rgb(), Id.BRINE_OUT.rgb());
        assertNotEquals(Id.CRUDE_IN.rgb(), Id.WASH_IN.rgb());
        assertEquals(List.of(Role.FEED, Role.WATER, Role.LIQUID_OUTLET, Role.BOOT_DRAIN), List.of(Id.values()).stream().map(Id::role).toList());
        assertNull(DesalterPlantPorts.of(EquipmentShape.unit(Kind.EXCHANGER, 1.5, 9, Heading.NORTH, 2), Role.FEED), "another kind has none");
        assertEquals(List.of(), DesalterPlantPorts.of(EquipmentShape.unit(Kind.EXCHANGER, 1.5, 9, Heading.NORTH, 2)));
    }

    @Test
    void eachConnectionsNameIsInTheLanguageFile() throws java.io.IOException {
        try (var in = Objects.requireNonNull(DesalterPlantPortsTest.class.getResourceAsStream("/assets/icheme/lang/en_us.json"))) {
            var lang = com.google.gson.JsonParser.parseString(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            assertEquals(List.of("Crude in", "Wash water in", "Desalted crude out", "Brine out"),
                    List.of(Id.values()).stream().map(id -> lang.get(id.key()).getAsString()).toList());
        }
    }
}
