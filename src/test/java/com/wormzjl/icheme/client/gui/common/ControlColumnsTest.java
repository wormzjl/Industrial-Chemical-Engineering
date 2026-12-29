package com.wormzjl.icheme.client.gui.common;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.client.gui.common.kit.*;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

class ControlColumnsTest {
    @Test
    void panelsFitTheSuppliedGuiDimensionsWithNoScaleOverride() {
        for (int width = 320; width <= 1280; width += 7)
            for (int height = 240; height <= 800; height += 53)
                for (boolean dcs : new boolean[] {false, true}) {
                    var frame = ControlColumns.layout(width, height, dcs);
                    var panel = new Rect(0, 0, frame.width(), frame.height());
                    assertTrue(frame.width() <= width - 8 && frame.height() <= height - 8);
                    for (var area : frame.areas()) assertTrue(area.inside(panel));
                    for (var footer : DialogColumns.footer(frame.width(), frame.height(), 2)) {
                        assertTrue(footer.inside(panel));
                        assertTrue(frame.areas().getFirst().bottom() <= footer.y());
                    }
                    if (frame.chooser() != null)
                        assertTrue(
                                frame.chooser().inside(panel)
                                        && frame.chooser().bottom() < frame.areas().getFirst().y());
                }
        assertFalse(ControlColumns.layout(320, 240, true).split());
        assertNotNull(ControlColumns.layout(320, 240, true).chooser());
        assertTrue(ControlColumns.layout(640, 360, true).split());
    }

    /** The page's last lines say when a loop across a check valve acts, and why a level moves away from its set; they fit, and no widget moves for them. */
    @Test
    void theStatusSaysWhenALoopActsAndWhatItsOutputLacks() {
        var text = new HeatControlColumnTest.Recording("gui.icheme.");
        var measure = Measure.fixed(6);
        for (int width : new int[] {210, 214, 222, 226}) {
            var plain = Column.place(ControlColumns.loop(level(false, false), text::get), 10, 30, width, measure, Column.Metrics.COMPACT);
            var refused = Column.place(ControlColumns.loop(new ControlColumns.View(true, "bar", "", false, "PT-0012 / PRESSURE", "5.0", "P-0021", "TOO MANY UNIT BOUNDARIES · LAST SETPOINT", true, ControlColumns.Variable.PRESSURE, true, false), text::get), 10, 30, width, measure, Column.Metrics.COMPACT);
            assertTrue(String.join(" ", refused.rows().getLast().texts()).contains("more than two unit boundaries"), "the refusal in full words");
            for (boolean lacking : new boolean[] {false, true}) {
                var column = Column.place(ControlColumns.loop(level(!lacking, lacking), text::get), 10, 30, width, measure, Column.Metrics.COMPACT);
                assertEquals(plain.slots(), column.slots());
                assertEquals(plain.rows().size() + 1, column.rows().size());
                var last = column.rows().getLast();
                assertTrue(String.join(" ", last.texts()).contains(lacking ? "passes less flow" : "every 5 seconds"), last.texts().toString());
                for (var line : last.texts()) assertTrue(measure.width(line) <= last.rect().w(), line + " at " + width);
            }
        }
        assertEquals(Set.of(), text.missing);
    }

    private static ControlColumns.View level(boolean across, boolean lacking) {
        return new ControlColumns.View(true, "%", "", false, "LT-0012 / LEVEL", "37.0", "CV-0021", "CONTROLLING", true, ControlColumns.Variable.LEVEL, across, lacking);
    }

    @Test
    void levelSetupNamesTheValveLocationAndFitsBothPanels() {
        var text = new HeatControlColumnTest.Recording("gui.icheme.");
        var measure = Measure.fixed(6);
        for (var variable : ControlColumns.Variable.values())
            for (boolean outlet : new boolean[] {false, true})
                for (int width : new int[] {210, 214, 222, 226}) {
                    var rows =
                            ControlColumns.loop(
                                    new ControlColumns.View(
                                            true,
                                            "m",
                                            "%",
                                            true,
                                            "LT-0012 / LEVEL",
                                            "37.0",
                                            "CV-0021",
                                            "CONTROLLING",
                                            outlet,
                                            variable),
                                    text::get);
                    var column = Column.place(rows, 10, 30, width, measure, Column.Metrics.COMPACT);
                    for (var p : column.rows()) {
                        assertTrue(
                                p.rect().x() >= column.bounds().x()
                                        && p.rect().right() <= column.bounds().right());
                        for (var line : p.texts())
                            assertTrue(measure.width(line) <= p.rect().w(), line + " at " + width);
                        for (var slot : p.slots().values())
                            assertTrue(slot.inside(p.rect()) && slot.w() >= 40, slot.toString());
                        if (p.row() instanceof Column.Group) assertEquals(1, p.texts().size());
                    }
                    var slots = column.slots();
                    assertTrue(slots.containsKey("on"));
                    assertFalse(slots.containsKey("off"));
                    var selector = column.rows().stream().map(Column.Placed::row)
                            .filter(Column.Selector.class::isInstance).map(Column.Selector.class::cast)
                            .findFirst().orElseThrow();
                    assertTrue(selector.on().latched());
                    assertEquals("off", selector.target().key());
                    assertTrue(selector.target().active());
                    assertEquals(
                            variable == ControlColumns.Variable.LEVEL
                                    || variable == ControlColumns.Variable.PRESSURE,
                            slots.containsKey("outlet"));
                    DeviceColumnTest.assertInLine(column, "controller " + width);
                }
        var reader = new ControlColumns.View(false, "%", "", false, "LT-0012 / LEVEL", "37.0",
                "CV-0021", "OFF", true, ControlColumns.Variable.LEVEL);
        var readerRows = ControlColumns.loop(reader, null, false, text::get);
        var placed = Column.place(readerRows, 10, 30, 210, measure, Column.Metrics.COMPACT);
        var selector = placed.rows().stream().map(Column.Placed::row)
                .filter(Column.Selector.class::isInstance).map(Column.Selector.class::cast)
                .findFirst().orElseThrow();
        assertTrue(selector.off().latched());
        assertEquals("on", selector.target().key());
        assertFalse(selector.target().active());
        assertEquals(Set.of(), text.missing);
    }

    /**
     * The own page in Hand (brief 15): the switch reads Hand and Auto; for an editor the Output group holds the entry (a number
     * handle) or the positions (a state handle) and Release while a value is held; in Auto, for a reader and with no handle known
     * it holds none. Both panel widths fit, boxes in line, every text with its English line.
     */
    @Test
    void theOwnPageTakesTheOutputByHand() {
        var text = new HeatControlColumnTest.Recording("gui.icheme.");
        var measure = Measure.fixed(6);
        java.util.function.Function<String, String> words = text::get;
        var number = new ControlColumns.Manual("kg/s", null, 1, true);
        var state = new ControlColumns.Manual("", ControlColumns.positions("DIVERTER_OUTLET", words), 1, false);
        for (boolean enabled : new boolean[] {false, true})
            for (boolean canEdit : new boolean[] {true, false})
                for (var manual : java.util.Arrays.asList(number, state, null))
                    for (int width : new int[] {210, 226}) {
                        String at = (enabled ? "Auto" : "Hand") + (canEdit ? " editor " : " reader ") + manual + " at " + width;
                        var view = new ControlColumns.View(enabled, "kg/s", "", false, "FT-0012 / MASS FLOW", "3.42", "FV-0021",
                                enabled ? "CONTROLLING" : "HAND", true, ControlColumns.Variable.FLOW);
                        var column = Column.place(ControlColumns.loop(view, null, canEdit, "x", manual, text::get), 10, 30, width, measure,
                                Column.Metrics.COMPACT);
                        for (var p : column.rows()) {
                            for (var line : p.texts()) assertTrue(measure.width(line) <= p.rect().w(), line + ", " + at);
                            for (var slot : p.slots().values()) assertTrue(slot.inside(p.rect()) && slot.w() >= 40, slot + ", " + at);
                        }
                        DeviceColumnTest.assertInLine(column, at);
                        var slots = column.slots();
                        boolean shows = !enabled && canEdit && manual != null;
                        assertEquals(shows && manual == number, slots.containsKey("out:x"), at);
                        assertEquals(shows && manual == state, slots.containsKey("out1:x"), at);
                        assertEquals(shows && manual.held(), slots.containsKey("release:x"), at);
                        var switches = column.rows().stream().map(Column.Placed::row).filter(Column.Selector.class::isInstance)
                                .map(Column.Selector.class::cast).filter(s -> s.key().equals("on")).findFirst().orElseThrow();
                        assertEquals(List.of("Hand", "Auto"), List.of(switches.off().text(), switches.on().text()), at);
                    }
        assertEquals(List.of("Straight", "Side"), ControlColumns.positions("DIVERTER_OUTLET", words));
        assertNull(ControlColumns.positions("VALVE_MASS_FLOW", words), "a number handle has no positions");
        assertThrows(IllegalArgumentException.class, () -> new ControlColumns.Manual("", List.of("Closed"), 0, false));
        assertEquals(Set.of(), text.missing);
    }

    @Test
    void accessoryIdsAreVisibleWithoutAProcessReading() {
        var text = new HeatControlColumnTest.Recording();
        assertTrue(DeviceColumn.instrumentIds(List.of(), text).isEmpty());
        var column =
                Column.place(
                        DeviceColumn.instrumentIds(List.of("LT-0012", "PT-0013", "CV-0021"), text),
                        10,
                        30,
                        140,
                        Measure.fixed(6),
                        Column.Metrics.COMPACT);
        var lines = column.rows().stream().flatMap(p -> p.texts().stream()).toList();
        assertTrue(lines.containsAll(List.of("LT-0012", "PT-0013", "CV-0021")));
        assertEquals(Set.of(), text.missing);
    }

    @Test
    void sensorHoversShowCoordinatesAndEquipmentIdWithoutChangingSelectionLabels() {
        var text = new HeatControlColumnTest.Recording("gui.icheme.");
        var hint =
                ControlColumns.sensorHint(
                        new ControlColumns.SensorLocation(true, true, 12, 64, -30, 7), text::get);
        assertTrue(hint.contains("12, 64, -30"));
        assertTrue(hint.contains("#0007"));
        assertFalse(hint.contains("Dimension"));
        var rows =
                ControlColumns.choices(
                        "Input",
                        List.of(
                                new ControlColumns.Choice(
                                        "sensor:id", "LT-0012 / LEVEL", true, hint)),
                        text::get);
        var list = Column.place(rows, 10, 30, 210, Measure.fixed(6), Column.Metrics.COMPACT);
        var choice =
                list.rows().stream()
                        .filter(p -> p.row() instanceof Column.Choice)
                        .findFirst()
                        .orElseThrow();
        assertEquals(hint, list.hover(choice.rect().x() + 5, choice.rect().y() + 3));
        assertTrue(choice.texts().contains("LT-0012 / LEVEL"));
        var loop =
                Column.place(
                        ControlColumns.loop(
                                new ControlColumns.View(
                                        true,
                                        "m",
                                        "%",
                                        true,
                                        "LT-0012 / LEVEL",
                                        "25.0",
                                        "CV-0013",
                                        "CONTROLLING",
                                        true,
                                        ControlColumns.Variable.LEVEL),
                                hint,
                                text::get),
                        10,
                        30,
                        210,
                        Measure.fixed(6),
                        Column.Metrics.COMPACT);
        var label =
                loop.rows().stream()
                        .filter(
                                p ->
                                        p.row() instanceof Column.Paragraph para
                                                && para.text().equals("LT-0012 / LEVEL"))
                        .findFirst()
                        .orElseThrow();
        assertEquals(hint, loop.hover(label.rect().x() + 5, label.rect().y() + 3));
        var pipe =
                ControlColumns.sensorHint(
                        new ControlColumns.SensorLocation(true, false, 1, 2, 3, 0), text::get);
        assertFalse(pipe.contains("Equipment:"));
        assertEquals(Set.of(), text.missing);
    }
}
