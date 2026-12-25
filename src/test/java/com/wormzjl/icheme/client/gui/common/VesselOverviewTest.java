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

    /** At the design size, its bar shown, the readings pane holds "temperature" beside its box, so a temperature's label never stands over it. */
    @Test
    void aTemperaturesLabelStandsBesideItsBoxAtTheDesignSize() {
        var readings = List.<Column.Row>of(new Column.Reading("a", "Temperature", "35.0", "°C", null), new Column.Reading("b", "Outlet temperature", "35.0", "°C", null));
        for (var pane : List.of(VesselOverview.layout(464, 254).readings(), VesselOverview.boiler(464, 254).readings(), AnalyserColumns.layout(464, 254).door())) {
            var column = Column.place(VesselOverview.alignedUnits(List.of(new Column.Group("Readings", null, readings))), 0, 0, pane.w() - ScrollView.BAR - 4,
                    Measure.fixed(6), Column.Metrics.COMPACT);
            for (var p : column.rows()) if (p.row() instanceof Column.Reading) assertEquals(p.rect().y(), p.slots().values().iterator().next().y(), p.texts().toString());
        }
    }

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
                assertTrue(layout.composition().w() >= VesselOverview.COMPOSITION_LEAST, "its numbers stand whole at " + width);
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
                            assertTrue(box.right() + 3 + placed.unitWidth(m) <= placed.rect().right(), placed.row().toString());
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

    /**
     * A desalter's pane (owner, 2026-12-01: "Remove the desalting section", the controls and the readings "shouldn't be put
     * together", "put corrosion section to the bottom"): its set points lead under Controls with no reading among them, the
     * interface it reads stands under Readings, its field's Power and the separation follow, Corrosion closes it, and no
     * Desalting group. Boxes stand in line at every width the pane takes, and no widget moves while the readings change.
     */
    @Test
    void aDesaltersSetPointsLeadApartFromItsReadingsAndCorrosionClosesThePane() {
        var view = new FluidView(1, 1, 1, 1, "OPERATING", null, 0, List.of())
                .withTank(new FluidView.Tank(2, false, 0, 0, 3, 1_420_000.0, 1_440_000.0,
                        VesselGeometry.prism(3, 2), new FluidView.CarryOver(.02, .03, null)))
                .withIntegrity(new FluidView.Integrity(.12, .08, "", null, "steel"), null);
        var data = new DeviceMeters.Data(TopologyCompiler.Kind.RESERVOIR, view, List.of("Water"), List.of(.018),
                true, null, false, List.of());
        var texts = new HeatControlColumnTest.Recording();
        var m = Measure.fixed(6);
        var meters = new DeviceMeters(data, null, DeviceMeters.PhaseRatioBasis.VOLUME, TemperatureUnit.CELSIUS,
                PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE, false, texts);
        var wall = new DeviceColumn.Wall("88", "0.08", "90", "—", "Steel");
        var power = new DeviceColumn.Power("22.9", "1145");
        for (boolean edit : new boolean[]{true, false}) {
            String what = edit ? "editor" : "reader";
            var controls = DeviceColumn.desalterControls(new DeviceColumn.DesalterControls("1421", "0.455", "167", "5"), edit, "kPa", texts);
            java.util.function.Function<String, List<Column.Row>> pane = level -> VesselOverview.desalter(meters, controls, level,
                    VesselOverview.accessories(edit, null, 1_600_000.0, null, PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE, texts),
                    power, wall, texts);
            var rows = pane.apply("0.452");
            var groups = rows.stream().map(Column.Group.class::cast).toList();
            assertEquals(List.of(texts.get("device_group.desalter_controls"), texts.get("device_group.readings"),
                    texts.get("accessory.relief.group"), texts.get("device_group.power"), texts.get("device_group.oil_water"),
                    texts.get("overview.corrosion")), groups.stream().map(Column.Group::title).toList(), what);
            var setPoints = groups.getFirst().rows();
            assertEquals(4, setPoints.size(), what + ": the four set points alone");
            if (edit) assertEquals(List.of("desalter_pressure", "interface_height", "feed_rate", "wash_ratio"),
                    setPoints.stream().map(r -> assertInstanceOf(Column.Field.class, r).key()).toList());
            else assertTrue(setPoints.stream().allMatch(r -> r instanceof Column.Reading reading && !reading.key().equals("reading:interface")), what);
            var interfaceReading = groups.get(1).rows().stream().map(Column.Reading.class::cast)
                    .filter(r -> r.key().equals("reading:interface")).findFirst().orElseThrow();
            assertEquals("0.452", interfaceReading.value());
            assertEquals("m", interfaceReading.unit());
            for (int width = 300; width <= 790; width += 7) {
                int available = VesselOverview.layout(width, 254).readings().w() - ScrollView.BAR - 4;
                var column = Column.place(rows, 0, 0, available, m, Column.Metrics.COMPACT);
                Integer x = null;
                for (var placed : column.rows()) {
                    if (!(placed.row() instanceof Column.Reading || placed.row() instanceof Column.Field)) continue;
                    for (var t : placed.texts()) assertTrue(m.width(t) <= placed.rect().w(), what + " a text cut at " + width + ": " + t);
                    var box = placed.slots().values().iterator().next();
                    if (x == null) x = box.x();
                    assertEquals(x, box.x(), what + " a box out of line at " + width + ": " + placed.row());
                }
                var waiting = Column.place(pane.apply("—"), 0, 0, available, m, Column.Metrics.COMPACT);
                for (int i = 0; i < column.rows().size(); i++)
                    if (column.rows().get(i).row() instanceof Column.Field)
                        assertEquals(column.rows().get(i).slots(), waiting.rows().get(i).slots(), what + ": a widget moved at " + width);
            }
        }
        assertTrue(texts.missing.isEmpty(), texts.missing.toString());
    }

    /**
     * Brief 17, step 6: a desalter's set point a controller holds shows "Controller: <value> <unit>" under its entry or its
     * meter, at the saved value too; no plan shows none; the boxes stay in line either way.
     */
    @Test
    void aDesaltersHeldSetPointShowsItsLineAndNoPlanShowsNone() {
        var texts = new HeatControlColumnTest.Recording();
        var m = Measure.fixed(6);
        for (boolean edit : new boolean[]{true, false}) {
            String what = edit ? "editor" : "reader";
            var free = DeviceColumn.desalterControls(new DeviceColumn.DesalterControls("1421", "0.455", "167", "5"), edit, "kPa", texts);
            assertTrue(((Column.Group) free.getFirst()).rows().stream().noneMatch(Column.Paragraph.class::isInstance), what + ": no plan, no line");
            var held = DeviceColumn.desalterControls(new DeviceColumn.DesalterControls("1421", "0.455", "167", "5", "1421", null, null, "4.5"), edit, "kPa", texts);
            var rows = ((Column.Group) held.getFirst()).rows();
            assertEquals(6, rows.size(), what);
            assertEquals("Controller: 1421 kPa", assertInstanceOf(Column.Paragraph.class, rows.get(1)).text(), what + ": held at the saved value, the line stands");
            assertEquals(Palette.ACCENT, ((Column.Paragraph) rows.get(1)).colour());
            assertEquals("Controller: 4.5 %", assertInstanceOf(Column.Paragraph.class, rows.get(5)).text(), what);
            for (int width = 300; width <= 790; width += 7) {
                int available = VesselOverview.layout(width, 254).readings().w() - ScrollView.BAR - 4;
                for (var pane : List.of(free, held)) {
                    var column = Column.place(pane, 0, 0, available, m, Column.Metrics.COMPACT);
                    for (var placed : column.rows()) for (var t : placed.texts()) assertTrue(m.width(t) <= placed.rect().w(), what + " a text cut at " + width + ": " + t);
                    DeviceColumnTest.assertInLine(column, what + " brief 17 at " + width);
                }
            }
        }
        assertTrue(texts.missing.isEmpty(), texts.missing.toString());
    }
}
