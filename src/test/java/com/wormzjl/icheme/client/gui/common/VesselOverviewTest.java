package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.fluid.network.VesselGeometry;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VesselOverviewTest {
    private static final HeatControlColumn.Texts KEYS = (key, args) -> key;

    @Test
    void compositionGetsTheLargestPaneAndCompactControlsDoNotCoverIt() {
        for (int width = 300; width <= 790; width++) {
            for (int height : new int[]{180, 224, 254, 540}) {
                var layout = VesselOverview.layout(width, height);
                var frame = new Rect(0, 0, width, height);
                assertTrue(layout.readings().inside(frame));
                assertTrue(layout.figure().inside(frame));
                assertTrue(layout.composition().inside(frame));
                assertTrue(layout.composition().x() > layout.figure().right());
                assertTrue(layout.composition().w() > layout.figure().w());
                assertTrue(layout.composition().w() > layout.readings().w());
                assertEquals(height - 51, layout.composition().bottom());
                if (layout.compact()) {
                    assertEquals(layout.readings(), layout.figure());
                    assertTrue(layout.vesselTab().bottom() < layout.readings().y());
                    assertTrue(layout.readingsTab().right() < layout.composition().x());
                } else assertTrue(layout.readings().right() < layout.figure().x());
            }
        }
    }

    @Test
    void leftPaneAlignsValuesAndKeepsUnitsBesideThemWithOrWithoutScrollRoom() {
        var view = new FluidView(1, 1, 1, 1, "OPERATING", null, 0, List.of())
                .withTank(new FluidView.Tank(2, false, 0, 0, 3, 250_000.0, 260_000.0,
                        VesselGeometry.prism(3, 2), new FluidView.CarryOver(.02, .03, .04)))
                .withIntegrity(new FluidView.Integrity(.12, .08, "", null, "steel"), null);
        var data = new DeviceMeters.Data(TopologyCompiler.Kind.RESERVOIR, view, List.of("Water"), List.of(.018),
                true, null, false, List.of());
        var texts = new HeatControlColumnTest.Recording();
        var m = Measure.fixed(6);
        for (var pressure : PressureUnit.values()) for (var time : FlowRateUnit.values()) {
            var meters = new DeviceMeters(data, null, DeviceMeters.PhaseRatioBasis.VOLUME,
                    TemperatureUnit.CELSIUS, pressure, time, false, texts);
            for (boolean editable : new boolean[]{false, true}) {
                var settings = VesselOverview.accessories(editable, 250_000.0, 400_000.0,
                        new FluidView.Relief(.01, true), pressure, time, texts);
                var rows = VesselOverview.rows(meters, settings, new DeviceColumn.Wall("88", "0.08", "90", "—", "Steel"), texts);
                for (int width : new int[]{300, 464, 640}) {
                    int pane = VesselOverview.layout(width, 254).readings().w();
                    for (int available : new int[]{pane, pane - ScrollView.BAR - 4}) {
                        var column = Column.place(rows, 0, 0, available, m, Column.Metrics.COMPACT);
                        int alignedX = column.rows().stream().filter(p -> p.row() instanceof Column.Reading)
                                .findFirst().orElseThrow().slots().values().iterator().next().x();
                        for (var placed : column.rows()) {
                            String unit = switch (placed.row()) {
                                case Column.Field f -> f.unit();
                                case Column.Reading r -> r.unit();
                                default -> null;
                            };
                            if (unit == null) continue;
                            var box = placed.slots().values().iterator().next();
                            assertEquals(alignedX, box.x(), placed.row().toString());
                            assertEquals(unit, placed.texts().getLast(), placed.row().toString());
                            assertTrue(box.right() + 3 + Math.ceil(m.width(unit) * placed.unitScale()) <= placed.rect().right(), placed.row().toString());
                        }
                        var metersByKey = column.rows().stream().map(Column.Placed::row)
                                .filter(Column.Reading.class::isInstance).map(Column.Reading.class::cast).toList();
                        assertTrue(metersByKey.stream().anyMatch(r -> r.key().equals("wall:rate") && r.unit().equals("mm/y")));
                        assertTrue(metersByKey.stream().anyMatch(r -> r.key().equals("wall:used") && r.label().equals("Corrosion")));
                        assertTrue(metersByKey.stream().anyMatch(r -> r.key().equals("wall:life") && r.label().equals("Time to failure")));
                        assertTrue(metersByKey.stream().anyMatch(r -> r.key().equals("meter:relief_flow") && r.unit().equals(time.unit("kg"))));
                        assertTrue(metersByKey.stream().anyMatch(r -> r.key().equals("carried:carried_liquid") && r.unit().equals("%")));
                        var plate = column.rows().stream().filter(p -> p.row() instanceof Column.Group group
                                && group.title().equals("Gas–liquid separation")).findFirst().orElseThrow();
                        assertEquals("Gas–liquid separation", String.join(" ", plate.texts()));
                        var issues = column.rows().stream().filter(p -> p.row() instanceof Column.Paragraph line
                                && line.colour() == Palette.WARN).toList();
                        assertEquals(3, issues.size());
                        for (var issue : issues) {
                            assertEquals(((Column.Paragraph) issue.row()).text(), String.join(" ", issue.texts()));
                            for (var line : issue.texts()) assertTrue(m.width(line) <= issue.rect().w(), line);
                        }
                    }
                }
            }
        }
        assertTrue(texts.missing.isEmpty(), texts.missing.toString());
    }

    @Test
    void onlyFittedAccessoriesFollowTheVesselPressureReadingsAndPrecedeCorrosion() {
        var view = new FluidView(1, 1, 1, 1, "OPERATING", null, 0, List.of())
                .withIntegrity(new FluidView.Integrity(.12, .08, "", null, "steel"), null);
        var data = new DeviceMeters.Data(TopologyCompiler.Kind.RESERVOIR, view, List.of("Water"), List.of(.018),
                true, null, false, List.of());
        var meters = new DeviceMeters(data, null, DeviceMeters.PhaseRatioBasis.VOLUME, TemperatureUnit.CELSIUS,
                PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE, false, KEYS);
        var accessories = VesselOverview.accessories(true, 250_000.0, 400_000.0, null,
                PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE, KEYS);
        var wall = meters.wall(KEYS);
        var rows = VesselOverview.rows(meters, accessories, wall, KEYS);
        var groups = rows.stream().filter(Column.Group.class::isInstance).map(Column.Group.class::cast).toList();
        assertEquals(List.of("device_group.readings", "accessory.blanket.group", "accessory.relief.group", "overview.corrosion"),
                groups.stream().map(Column.Group::title).toList());
        assertEquals(3, groups.getFirst().rows().size());
        assertEquals("blanket", assertInstanceOf(Column.Field.class, groups.get(1).rows().getFirst()).key());
        assertEquals("relief", assertInstanceOf(Column.Field.class, groups.get(2).rows().getFirst()).key());
        assertTrue(groups.get(2).rows().stream().noneMatch(row -> row instanceof Column.Reading r && r.key().contains("pressure")));
        assertTrue(VesselOverview.accessories(false, null, null, null,
                PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE, KEYS).isEmpty());
    }
}
