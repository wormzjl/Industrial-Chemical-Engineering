package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.FurnaceFigure.CoilReading;
import com.wormzjl.icheme.client.gui.common.FurnaceFigure.Connection;
import com.wormzjl.icheme.client.gui.common.FurnaceFigure.Flow;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class FurnaceFigureTest {
    private static final Measure FONT = Measure.fixed(6);
    private static final Rect MINIMUM = new Rect(14, 100, 112, 66);
    private static final Rect STANDARD = new Rect(171, 82, 76, 98);
    private static final Rect TALL = new Rect(187, 82, 124, 400);
    private static final List<Role> ROLES = List.of(Role.CONVECTION_INLET, Role.CONVECTION_OUTLET, Role.RADIANT_INLET,
            Role.RADIANT_OUTLET, Role.FUEL, Role.FLUE_GAS);
    private static final List<Connection> CONNECTIONS = ROLES.stream()
            .map(role -> new Connection(role, Flow.UNAVAILABLE, List.of(role.name()))).toList();
    private static final CoilReading CONVECTION = new CoilReading("Convection", "0.90 MW", "24%");
    private static final CoilReading RADIANT = new CoilReading("Radiant", "2.80 MW", "76%");

    @Test
    void bothHeaterShapesKeepTheirCoilAndCombustionConnectionsAccessibleInBothLayouts() {
        var shapes = List.of(
                EquipmentShape.unit(Kind.VERTICAL_HEATER, 4, 8, EquipmentShape.Heading.NORTH, 3),
                EquipmentShape.unit(Kind.CABIN_HEATER, 6, 12, EquipmentShape.Heading.WEST, 3));
        for (var shape : shapes) {
            assertEquals(ROLES, FurnaceFigure.roles(shape));
            for (var area : List.of(MINIMUM, STANDARD, TALL)) {
                var layout = FurnaceFigure.layout(area, new FurnaceFigure.Input(shape.kind(), CONNECTIONS, CONVECTION, RADIANT), FONT);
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
                assertEquals(Set.copyOf(ROLES.stream().map(Role::name).toList()), keys);
                assertNull(layout.hit(area.x() - 1, area.y()));
                assertNull(layout.hit(area.x() + area.w() / 2, area.y() + area.h() / 2));
            }
        }
    }

    @Test
    void dutyReadoutsFitTheGlassAndStayClearOfTheConnectionHotspots() {
        var input = new FurnaceFigure.Input(Kind.CABIN_HEATER, CONNECTIONS, CONVECTION, RADIANT);
        for (var area : List.of(MINIMUM, STANDARD, TALL)) {
            var layout = FurnaceFigure.layout(area, input, FONT);
            var lines = captions(layout);
            var expected = area.equals(MINIMUM)
                    ? List.of("Convection", "0.90 MW", "24%", "Radiant", "2.80 MW", "76%")
                    : List.of("Convection", "0.90 MW  24%", "Radiant", "2.80 MW  76%");
            assertEquals(expected, lines.stream().map(Caption::text).toList());

            for (var line : lines) {
                int ink = line.text().equals("Convection") || line.text().equals("Radiant") ? Palette.MUTED : Palette.TEXT;
                assertEquals(ink, line.colour());
                var text = line.bounds();
                assertTrue(text.inside(area));
                for (int x = text.x(); x < text.right(); x++)
                    for (int y = text.y(); y < text.bottom(); y++)
                        assertNull(layout.hit(x, y), line.text());
            }

            int centerY = area.y() + area.h() / 2;
            assertTrue(lines.getFirst().bounds().y() < centerY);
            assertTrue(lines.getLast().bounds().y() > centerY);
            if (area.equals(TALL)) {
                int textCenterY = (lines.getFirst().bounds().y() + lines.getLast().bounds().y() + Measure.LINE) / 2;
                assertEquals(centerY, textCenterY, 1, "the drawing and its readouts remain centered in a tall pane");
            }
        }
    }

    @Test
    void unavailableRatioLeavesOnlyTheFormattedDutyUnderTheSectionName() {
        var input = new FurnaceFigure.Input(null, CONNECTIONS, new CoilReading("Convection", "—", ""),
                new CoilReading("Radiant", "0.00 MW", ""));
        var layout = FurnaceFigure.layout(STANDARD, input, FONT);
        assertEquals(List.of("Convection", "—", "Radiant", "0.00 MW"), captions(layout).stream().map(Caption::text).toList());
    }

    private record Caption(String text, Rect bounds, int colour) {}

    private static List<Caption> captions(FurnaceFigure.Layout layout) {
        var lines = new ArrayList<Caption>();
        FurnaceFigure.draw(new Canvas() {
            @Override
            public Measure measure() { return FONT; }

            @Override
            public void fill(int x0, int y0, int x1, int y1, int argb) {}

            @Override
            public void text(String text, int x, int y, int argb) {
                lines.add(new Caption(text, new Rect(x, y, FONT.width(text), FONT.height()), argb));
            }

            @Override
            public void text(String text, float x, float y, float scale, int argb) {
                fail("Readouts use the regular font: " + text);
            }

            @Override
            public void clip(Rect area) {}

            @Override
            public void unclip() {}
        }, layout, Role.RADIANT_OUTLET.name());
        return lines;
    }

    @Test
    void withoutAPlacedShapeOnlyTheRegisteredProcessPassesAreRepresented() {
        assertEquals(List.of(Role.CONVECTION_INLET, Role.CONVECTION_OUTLET, Role.RADIANT_INLET, Role.RADIANT_OUTLET),
                FurnaceFigure.roles(null));
    }
}
