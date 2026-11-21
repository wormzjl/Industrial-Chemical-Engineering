package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.FurnaceFigure.Connection;
import com.wormzjl.icheme.client.gui.common.FurnaceFigure.Flow;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class FurnaceFigureTest {
    @Test
    void bothHeaterShapesKeepTheirCoilAndCombustionConnectionsAccessibleInBothLayouts() {
        var expected = List.of(Role.CONVECTION_INLET, Role.CONVECTION_OUTLET, Role.RADIANT_INLET,
                Role.RADIANT_OUTLET, Role.FUEL, Role.FLUE_GAS);
        var shapes = List.of(
                EquipmentShape.unit(Kind.VERTICAL_HEATER, 4, 8, EquipmentShape.Heading.NORTH, 3),
                EquipmentShape.unit(Kind.CABIN_HEATER, 6, 12, EquipmentShape.Heading.WEST, 3));
        for (var shape : shapes) {
            assertEquals(expected, FurnaceFigure.roles(shape));
            for (var area : List.of(new Rect(11, 97, 118, 70), new Rect(165, 80, 108, 113))) {
                var connections = expected.stream()
                        .map(role -> new Connection(role, Flow.UNAVAILABLE, List.of(role.name()))).toList();
                var layout = FurnaceFigure.layout(area, new FurnaceFigure.Input(shape.kind(), connections));
                var keys = new HashSet<String>();
                for (int x = area.x(); x < area.right(); x++) {
                    for (int y = area.y(); y < area.bottom(); y++) {
                        var hit = layout.hit(x, y);
                        if (hit != null) {
                            keys.add(hit);
                            assertEquals(List.of(hit), layout.tip(x, y));
                        }
                    }
                }
                assertEquals(Set.copyOf(expected.stream().map(Role::name).toList()), keys);
                assertNull(layout.hit(area.x() - 1, area.y()));
                assertNull(layout.hit(area.x() + area.w() / 2, area.y() + area.h() / 2));
            }
        }
    }

    @Test
    void withoutAPlacedShapeOnlyTheRegisteredProcessPassesAreRepresented() {
        assertEquals(List.of(Role.CONVECTION_INLET, Role.CONVECTION_OUTLET, Role.RADIANT_INLET, Role.RADIANT_OUTLET),
                FurnaceFigure.roles(null));
    }
}
