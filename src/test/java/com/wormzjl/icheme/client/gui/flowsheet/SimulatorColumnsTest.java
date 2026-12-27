package com.wormzjl.icheme.client.gui.flowsheet;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.client.gui.common.CalculatorColumn;
import com.wormzjl.icheme.client.gui.common.InformationDetail;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetEngine;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.FlowsheetSolver;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Every door and panel's rows (W6_SCREEN_PLAN.md section 8), solved and not, at every width from 300 to 790 in steps of 7: inside their area, plates in one line, nothing cut, boxes in line. The texts they
 * ask for, and every key the flowsheet's sources name, stand in the language file.
 */
class SimulatorColumnsTest {
    private static final Flowsheet SHEET = sheet();
    private static final FlowsheetRun RUN = com.wormzjl.icheme.science.flowsheet.FlowsheetRuns.run(SHEET, SheetFixture.CATALOG, () -> {
    });

    /** One of every lit type a door draws, in a line that runs. */
    private static Flowsheet sheet() {
        var names = List.of("pump", "valve", "exchanger", "fired_heater", "cooler", "drum", "mixer", "splitter", "filter", "storage_tank", "kettle", "compressor", "steam_turbine", "desalter",
                // The steam generation batch's doors (WP9): the shell boiler and the induced tower's water treatment.
                "shell_boiler", com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit.INDUCED,
                // The trickle bed's plain door (batch 2026-12-11-catalyst-trickle-bed, S1.7), its zone's catalyst in the library below.
                com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit.TYPE, com.wormzjl.icheme.science.flowsheet.unit.PurifierUnit.TYPE);
        var units = new ArrayList<Flowsheet.Unit>();
        int x = 40;
        for (var type : names) {
            units.add(new Flowsheet.Unit("u-" + type, type, type.toUpperCase(java.util.Locale.ROOT), x, 60, SheetEditor.defaults(type, SheetFixture::column)));
            x += 100;
        }
        // A kettle in steam service: its drum's rows below its exchanger rows.
        var steam = SheetEditor.defaults("kettle", SheetFixture::column).json().deepCopy();
        steam.addProperty("service", "steam");
        units.add(new Flowsheet.Unit("u-kettle-steam", "kettle", "KETTLE-STEAM", x, 60, new com.wormzjl.icheme.science.flowsheet.Params(steam)));
        // The reactor designer's every row (S2): three zones, a plain distributor and a quench, three thermowells.
        units.add(new Flowsheet.Unit("u-trickle-full", com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit.TYPE, "TRICKLE-FULL", x + 100, 60, TrickleBedDoorTest.threeZones()));
        var streams = new ArrayList<Flowsheet.Stream>();
        streams.add(new Flowsheet.Stream("feed", "FEED", null, new Flowsheet.End("u-pump", "in"), SheetFixture.water(100), List.of(new Flowsheet.Point(10, 70)), new JsonObject()));
        streams.add(new Flowsheet.Stream("a", "A", new Flowsheet.End("u-pump", "out"), new Flowsheet.End("u-valve", "a"), null, List.of(), new JsonObject()));
        streams.add(new Flowsheet.Stream("b", "B", new Flowsheet.End("u-valve", "b"), null, null, List.of(new Flowsheet.Point(300, 300)), new JsonObject()));
        return SheetEditor.withReference(new Flowsheet(SheetFixture.basis(), units, streams, FlowsheetSolver.Settings.DEFAULT), com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit.TYPE);
    }

    private static SheetContext context(SheetFixture.Texts texts, boolean solved) {
        var editor = SheetFixture.editor(SHEET);
        return new SheetContext(editor, new SheetState(editor.sheet(), solved ? SHEET : null, solved ? RUN : null, 1.2, null), SheetUnits.DEFAULT, texts, texts.measure, SheetFixture.FLUIDS, SimulatorHost.NONE, java.util.List.of());
    }

    private static List<Door> doors(SheetContext x) {
        var doors = new ArrayList<Door>();
        for (var unit : x.editor().sheet().units()) {
            // The trickle bed's designer has five pages (S2), its Catalyst page also with Copy from item's refusal on its last row.
            boolean reactor = unit.type().equals(com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit.TYPE);
            for (int tab = 0; tab < (reactor ? TrickleBedDoor.Page.values().length : 2); tab++) {
                var view = new Door.View();
                view.tab = tab;
                view.zone = 1;
                view.well = 1;
                doors.add(UnitDoors.door(x, unit.id(), view));
            }
            if (reactor) {
                var view = new Door.View();
                view.tab = TrickleBedDoor.Page.CATALYST.ordinal();
                view.refusal = "door.reactor.name_taken";
                doors.add(UnitDoors.door(x, unit.id(), view));
            }
        }
        for (var id : List.of("feed", "a", "b"))
            for (int tab = 0; tab < 3; tab++) {
                var view = new Door.View();
                view.tab = tab;
                doors.add(StreamDoors.door(x, id, view));
            }
        return doors;
    }

    /** A column T-101 fed by a stream, not run. */
    private static SheetContext columnContext(SheetFixture.Texts texts) {
        var units = List.of(new Flowsheet.Unit("t", "column", "T-101", 300, 40, SheetFixture.column()));
        var streams = List.of(new Flowsheet.Stream("feed", "FEED", null, new Flowsheet.End("t", "feed"), SheetFixture.water(100), List.of(new Flowsheet.Point(100, 200)), new JsonObject()));
        var editor = SheetFixture.editor(new Flowsheet(SheetFixture.basis(), units, streams, FlowsheetSolver.Settings.DEFAULT));
        return new SheetContext(editor, new SheetState(editor.sheet(), null, null, 0, null), SheetUnits.DEFAULT, texts, texts.measure, SheetFixture.FLUIDS, SimulatorHost.NONE, java.util.List.of());
    }

    private static List<Door> columnDoors(SheetFixture.Texts texts) {
        var x = columnContext(texts);
        var doors = new ArrayList<Door>();
        for (int tab = 0; tab < 4; tab++)
            for (var connection : CalculatorColumn.Connection.values()) {
                var view = new Door.View();
                view.tab = tab;
                view.connection = connection;
                doors.add(ColumnDoors.door(x, "t", view));
            }
        return doors;
    }

    static void assertFits(Measure m, Column column, Rect area, String what) {
        for (var p : column.rows()) {
            assertTrue(p.rect().x() >= area.x() && p.rect().right() <= area.right(), what + ": a row inside its area");
            for (var t : p.texts()) assertTrue(m.width(t) <= p.rect().w(), what + ": a text cut: " + t);
            for (var e : p.slots().entrySet()) assertTrue(e.getValue().inside(p.rect()), what + ": " + e.getKey() + " " + e.getValue() + " inside its row " + p.rect());
            if (p.row() instanceof Column.Group g) assertEquals(1, p.texts().size(), what + ": a plate in one line: " + g.title());
        }
        var boxes = new java.util.HashSet<List<Integer>>();
        var keys = new java.util.HashSet<String>();
        for (var p : column.rows()) {
            for (var e : p.slots().entrySet()) {
                assertTrue(keys.add(e.getKey()), what + ": one widget a key: " + e.getKey());
                boolean stepper = p.row() instanceof Column.Setting setting && !e.getKey().equals(setting.key());
                if (!stepper) assertTrue(e.getValue().w() >= 40, what + ": a widget too narrow: " + e.getKey() + " " + e.getValue());
            }
            if (p.row() instanceof Column.Field || p.row() instanceof Column.Reading || p.row() instanceof Column.Setting) {
                var box = p.slots().values().iterator().next();
                boxes.add(List.of(box.x(), box.w()));
                // A unit whole after its box, or broken at its slash there; one too wide for that goes under its label.
                for (var line : p.unitLines()) assertTrue(m.width(line) <= p.unitSlot().w(), what + ": a unit wider than its place: " + line);
            }
        }
        assertTrue(boxes.size() <= 1, what + ": boxes out of line " + boxes);
    }

    /** A column of fixed width, as it stands and less the bar a long one takes. */
    static void assertFixedFits(Measure m, List<? extends Column.Row> rows, int width, String what) {
        for (int w : new int[]{width, width - ScrollView.BAR - 4}) assertFits(m, Column.place(rows, 0, 0, w, m, Column.Metrics.COMPACT), new Rect(0, 0, w, 400), what + " at " + w);
    }

    static void assertDoorFits(Measure m, Door door, String what) {
        for (int width = 300; width <= 790; width += 7) {
            var areas = DoorFrame.areas(door, width, SimulatorFrame.DOOR_H);
            var columns = DoorFrame.columns(door, width);
            assertEquals(columns.size(), areas.size(), what + " at " + width);
            for (int i = 0; i < areas.size(); i++) {
                var area = areas.get(i);
                assertFits(m, Column.place(columns.get(i), area.x(), area.y(), area.w(), m, Column.Metrics.COMPACT), area, what + " at " + width);
            }
        }
    }

    /**
     * A unit's Design glass at the least window (464 by 254, the screen's door {@code imageHeight(254)} = 238 high) and on a
     * 254-high door: the sketch, and no stream table under it, where there is no room for one (the glass threw a negative
     * Rect there, batch 2026-11-16-solute-reaction-system, WP6 P5a). The door the screen opens at 790 by 524 still shows its table.
     */
    @Test
    void aUnitsDesignGlassAtTheLeastWindowDrawsTheSketchWithoutItsTable() {
        var texts = new SheetFixture.Texts();
        var x = context(texts, true);
        String label = x.text("label.temperature", x.units().temperature().symbol());
        for (var id : List.of("u-drum", "u-desalter"))
            for (int h : new int[]{com.wormzjl.icheme.client.gui.common.FluidGuiLayout.imageHeight(SimulatorFrame.LEAST_H), SimulatorFrame.LEAST_H, SimulatorFrame.DOOR_H}) {
                int w = h == SimulatorFrame.DOOR_H ? SimulatorFrame.DOOR_W : com.wormzjl.icheme.client.gui.common.FluidGuiLayout.imageWidth(SimulatorFrame.LEAST_W);
                var door = UnitDoors.door(x, id, new Door.View());
                var drawn = new ArrayList<String>();
                var canvas = new com.wormzjl.icheme.client.gui.common.kit.Canvas() {
                    @Override public Measure measure() {
                        return texts.measure;
                    }

                    @Override public void fill(int x0, int y0, int x1, int y1, int argb) {
                    }

                    @Override public void text(String text, int tx, int ty, int argb) {
                        drawn.add(text);
                    }

                    @Override public void text(String text, float tx, float ty, float scale, int argb) {
                        drawn.add(text);
                    }

                    @Override public void clip(Rect area) {
                    }

                    @Override public void unclip() {
                    }
                };
                var box = com.wormzjl.icheme.client.gui.common.kit.PanelSkin.LIGHT.well(canvas, DoorFrame.glass(door, w, h));
                door.glass().draw(canvas, com.wormzjl.icheme.client.gui.common.kit.PanelSkin.LIGHT, box);
                assertEquals(h == SimulatorFrame.DOOR_H, drawn.contains(label), id + " at " + w + " by " + h + ": the stream table under the sketch only where it has room");
                assertTrue(drawn.contains(x.editor().unit(id).name()), id + " at " + w + " by " + h + ": the sketch drew its tag");
            }
    }

    @Test
    void everyDoorFitsAtEveryWidth() {
        assertDoorsFit(new SheetFixture.Texts());
    }

    /**
     * The placeholder gas purifier's door and panel, its product's pressure from the feed and set (batch 2026-12-23-test-world-hydroprocessing, PG), in
     * English: its lines have no Chinese before the batch's translation commit, which moves its type into {@link #sheet}'s list.
     */
    @Test
    void thePurifiersDoorFits() {
        var texts = new SheetFixture.Texts();
        for (String mode : List.of("inlet", "set")) {
            var params = SheetEditor.defaults("adsorber", SheetFixture::column).json().deepCopy();
            params.addProperty("pressure_mode", mode);
            var sheet = new Flowsheet(SheetFixture.basis(), List.of(new Flowsheet.Unit("X", "adsorber", "X-101", 40, 60, new com.wormzjl.icheme.science.flowsheet.Params(params))), List.of(), FlowsheetSolver.Settings.DEFAULT);
            var editor = SheetFixture.editor(sheet);
            var x = new SheetContext(editor, new SheetState(editor.sheet(), null, null, 1.2, null), SheetUnits.DEFAULT, texts, texts.measure, SheetFixture.FLUIDS, SimulatorHost.NONE, java.util.List.of());
            assertDoorFits(texts.measure, UnitDoors.door(x, "X", new Door.View()), mode);
            assertFixedFits(texts.measure, SelectionColumn.of(x, new SheetGestures.Selection(true, "X")).rows(), SimulatorFrame.PANEL - 18, mode);
        }
        assertEveryLineThere(texts);
    }

    /**
     * The adsorber set's door and panel (batch 2026-12-25-pressure-swing-adsorption, S1): its product's pressure from the feed and set, its
     * steps ended by time and by feed, before a run and after one, in English: its lines have no Chinese before the batch's
     * translation commit, which moves its type into {@link #sheet}'s list.
     */
    @Test
    void theAdsorbersDoorFits() {
        var texts = new SheetFixture.Texts();
        for (String mode : List.of("inlet", "set")) for (String step : List.of("time", "feed")) {
            var params = SheetEditor.defaults(com.wormzjl.icheme.science.flowsheet.unit.AdsorberUnit.TYPE, SheetFixture::column).json().deepCopy();
            params.addProperty("pressure_mode", mode);
            params.addProperty("step_mode", step);
            params.addProperty("adsorbent", "carbon_molecular_sieve");
            var x = adsorber(params, texts);
            assertDoorFits(texts.measure, UnitDoors.door(x, "X", new Door.View()), mode + " " + step);
            assertFixedFits(texts.measure, SelectionColumn.of(x, new SheetGestures.Selection(true, "X")).rows(), SimulatorFrame.PANEL - 18, mode);
        }
        assertEveryLineThere(texts);
    }

    private static SheetContext adsorber(com.google.gson.JsonObject params, SheetFixture.Texts texts) {
        var sheet = new Flowsheet(SheetFixture.basis(), List.of(new Flowsheet.Unit("X", com.wormzjl.icheme.science.flowsheet.unit.AdsorberUnit.TYPE, "X-101", 40, 60, new com.wormzjl.icheme.science.flowsheet.Params(params))), List.of(), FlowsheetSolver.Settings.DEFAULT);
        var editor = SheetFixture.editor(sheet);
        return new SheetContext(editor, new SheetState(editor.sheet(), null, null, 1.2, null), SheetUnits.DEFAULT, texts, texts.measure, SheetFixture.FLUIDS, SimulatorHost.NONE, java.util.List.of());
    }

    /** The door's keys write the set's settings: an adsorbent, beds with no more equalizations than they have, a diameter the constructor builds. */
    @Test
    void theAdsorbersDoorWritesItsSet() {
        var x = adsorber(SheetEditor.defaults(com.wormzjl.icheme.science.flowsheet.unit.AdsorberUnit.TYPE, SheetFixture::column).json().deepCopy(), new SheetFixture.Texts());
        java.util.function.Supplier<com.wormzjl.icheme.science.flowsheet.Params> params = () -> x.editor().unit("X").params();
        java.util.function.Consumer<String> press = key -> UnitDoors.door(x, "X", new Door.View()).actions().button(key);
        assertEquals("", params.get().text("adsorbent", ""), "a new set has no adsorbent: the player picks one");
        press.accept("set/adsorbent/zeolite_13x");
        assertEquals("zeolite_13x", params.get().text("adsorbent", ""));
        press.accept("beds/4");
        assertEquals(4, params.get().integer("beds", 0));
        press.accept("equalizations+");
        assertEquals(2, params.get().integer("equalizations", 0), "four beds have two at most");
        press.accept("beds/3");
        assertEquals(1, params.get().integer("equalizations", 1), "three beds have one at most");
        press.accept("equalizations-");
        assertEquals(0, params.get().integer("equalizations", 1));
        UnitDoors.door(x, "X", new Door.View()).actions().entry("diameter", "2.63");
        assertEquals(2.6, params.get().number("diameter"));
        UnitDoors.door(x, "X", new Door.View()).actions().entry("charge", "80");
        assertEquals(.8, params.get().number("charge"), 1e-12);
        UnitDoors.door(x, "X", new Door.View()).actions().entry("adsorption_time", "120");
        assertEquals(120, params.get().number("adsorption_time"));
    }

    @Test
    void everyDoorFitsAtEveryWidthInChinese() {
        assertDoorsFit(SheetFixture.Texts.chinese());
    }

    private static void assertDoorsFit(SheetFixture.Texts texts) {
        for (boolean solved : new boolean[]{false, true})
            for (var door : doors(context(texts, solved))) assertDoorFits(texts.measure, door, door.title() + (solved ? ", solved" : ""));
        for (var door : columnDoors(texts)) assertDoorFits(texts.measure, door, door.title() + " tab " + door.tab());
        assertEveryLineThere(texts);
    }

    /** The batch's own lines have a place in every language; a door borrows older lines, which the game draws in English where a language lacks them. */
    private static void assertEveryLineThere(SheetFixture.Texts texts) {
        assertEquals(Set.of(), texts.missing);
        assertEquals(List.of(), texts.inEnglish.stream().filter(key -> key.startsWith("gui.icheme.flowsheet.")).toList());
    }

    @Test
    void everyPanelAndPageColumnFits() {
        assertPanelsFit(new SheetFixture.Texts());
    }

    @Test
    void everyPanelAndPageColumnFitsInChinese() {
        assertPanelsFit(SheetFixture.Texts.chinese());
    }

    private static void assertPanelsFit(SheetFixture.Texts texts) {
        var m = texts.measure;
        for (boolean solved : new boolean[]{false, true}) {
            var x = context(texts, solved);
            int panel = SimulatorFrame.PANEL - 18;
            for (var unit : x.editor().sheet().units()) assertFixedFits(m, SelectionColumn.of(x, new SheetGestures.Selection(true, unit.id())).rows(), panel, unit.id());
            for (var id : List.of("feed", "a", "b")) assertFixedFits(m, SelectionColumn.of(x, new SheetGestures.Selection(false, id)).rows(), panel, id);
            var state = new ResultsPage.State();
            for (var view : ResultsPage.View.values()) {
                state.view = view;
                var door = new Rect(10, SimulatorFrame.DOOR_TOP, SimulatorFrame.RESULT_DOOR - 10, 400);
                assertFits(m, SimulatorFrame.doorColumn(ResultsPage.rows(x, state), SimulatorFrame.RESULT_DOOR, m), door, "results " + view);
                ResultsPage.status(x, state);
            }
            var basis = new Rect(10, SimulatorFrame.DOOR_TOP, SimulatorFrame.BASIS_DOOR - 10, 400);
            var normal = BasisPage.rows(x);
            var detailedContext = new SheetContext(x.editor(), x.state(), x.units(), x.t(), x.m(), x.fluids(), x.host(),
                    x.differing(), InformationDetail.DETAILED);
            var detailed = BasisPage.rows(detailedContext);
            assertFits(m, SimulatorFrame.doorColumn(normal, SimulatorFrame.BASIS_DOOR, m), basis, "basis in normal mode");
            assertFits(m, SimulatorFrame.doorColumn(detailed, SimulatorFrame.BASIS_DOOR, m), basis, "basis in detailed mode");
            assertEquals(List.of(x.text("basis.package"), x.text("basis.solver")),
                    normal.stream().map(row -> assertInstanceOf(Column.Group.class, row).title()).toList());
            assertEquals(List.of("tolerance", "passes"), SimulatorPage.keys(normal));
            assertEquals(normal, detailed.subList(0, normal.size()), "detail keeps package and solver rows in their existing places");
            var model = assertInstanceOf(Column.Group.class, detailed.getLast());
            assertEquals(x.text("basis.model"), model.title());
            assertEquals(List.of(x.text("basis.eos"), x.text("basis.water"), x.fluids().pack().revision()),
                    model.rows().stream().map(row -> assertInstanceOf(Column.Line.class, row).text()).toList());
            assertEquals(normal.size() + 1, detailed.size());
        }
        assertEveryLineThere(texts);
    }

    /** A canvas that records each text's place and the clip it falls in. */
    private static final class Placing implements com.wormzjl.icheme.client.gui.common.kit.Canvas {
        final List<Rect> places = new ArrayList<>();
        final List<String> texts = new ArrayList<>();
        private final Measure m;

        Placing(Measure m) {
            this.m = m;
        }

        @Override public Measure measure() {
            return m;
        }

        @Override public void fill(int x0, int y0, int x1, int y1, int argb) {
        }

        @Override public void text(String text, int x, int y, int argb) {
            texts.add(text);
            places.add(new Rect(x, y, m.width(text), 9));
        }

        @Override public void text(String text, float x, float y, float scale, int argb) {
            text(text, (int) x, (int) y, argb);
        }

        @Override public void clip(Rect area) {
        }

        @Override public void unclip() {
        }
    }

    /**
     * D44 (batch 2026-11-03-rotating-machinery): the column door's Equipment glass, rated and not, at every door width and at the least and the
     * simulator's door height. No text is wider than the glass, or than the room beside its bar where it scrolls; its whole content is reachable by
     * its own view: the pumps' first line inside the glass at the top, the connection points' last line inside it at the end. Scrolling keeps the
     * widgets: the glass has none.
     */
    @Test
    void theEquipmentGlassScrollsToItsWholeContentAndCutsNoText() {
        var texts = new SheetFixture.Texts();
        var m = texts.measure;
        var x = columnContext(texts);
        var unit = x.editor().unit("t");
        var column = com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor.of(unit.params());
        var rated = List.of(new CalculatorColumn.PumpDuty("Reflux pump", 60, 55, 29.6e3, 1.7, 37e3), new CalculatorColumn.PumpDuty("Pumparound 1 pump", 250, 45, 99e3, 3.3, 132e3),
                CalculatorColumn.PumpDuty.unknown("Pumparound 2 pump"));
        boolean scrolled = false;
        for (var pumps : List.of(ColumnDoors.duties(x, "t", column), rated))
            for (int height : new int[]{SimulatorFrame.LEAST_H, SimulatorFrame.DOOR_H})
                for (int width = 300; width <= 790; width += 7) {
                    String what = pumps.size() + " pumps" + (pumps == rated ? ", rated" : "") + " at " + width + " by " + height;
                    var view = new Door.View();
                    view.tab = CalculatorColumn.Page.EQUIPMENT.ordinal();
                    var door = ColumnDoors.door(x, "t", view);
                    var glass = ColumnGlass.connections(x, unit, column, pumps, view);
                    var box = SimulatorFrame.inner(DoorFrame.glass(door, width, height));
                    assertSame(view.glass, door.glass().scroll(), what + ": the page's glass scrolls in the view");
                    assertEquals(List.of(), door.glass().slots(box), what + ": no widget on the glass");
                    var top = new Placing(m);
                    glass.draw(top, com.wormzjl.icheme.client.gui.common.kit.Skin.PLAIN, box);
                    var content = ColumnGlass.equipment(x, unit, column, pumps, box, m);
                    var scroll = view.glass;
                    assertEquals(content.height(), scroll.content(), what + ": the view laid out for the content");
                    assertTrue(content.height() <= box.h() + scroll.max(), what + ": content " + content.height() + " px past the view's " + box.h() + " + " + scroll.max());
                    int right = scroll.max() > 0 ? box.right() - ScrollView.BAR - 2 : box.right();
                    assertEquals(right - box.x(), content.width(), what + ": the content beside the bar only where it scrolls");
                    for (var place : top.places) assertTrue(place.x() >= box.x() && place.right() <= right, what + ": a text past the glass " + place);
                    var first = top.places.getFirst();
                    assertTrue(first.y() >= box.y() && first.bottom() <= box.bottom(), what + ": the first line " + top.texts.getFirst() + " inside the glass at the top");
                    while (scroll.offset() < scroll.max()) assertTrue(scroll.wheel(box.x() + 4, box.y() + 4, -1), what + ": the wheel scrolls the glass");
                    scrolled |= scroll.max() > 0;
                    var end = new Placing(m);
                    glass.draw(end, com.wormzjl.icheme.client.gui.common.kit.Skin.PLAIN, box);
                    var last = end.places.getLast();
                    assertTrue(last.y() >= box.y() && last.bottom() <= box.bottom(), what + ": the last line " + end.texts.getLast() + " at " + last + " inside the glass " + box + " at the end");
                    for (var place : end.places) assertTrue(place.x() >= box.x() && place.right() <= right, what + ": a text past the glass at the end " + place);
                    view.press("tab/0");
                    assertEquals(0, view.glass.offset(), what + ": a change of tab takes the glass back to the top");
                }
        assertTrue(scrolled, "a short door's Equipment glass scrolls");
    }

    /** What each kind sets, by its widgets' keys, in the door's first tab. */
    @Test
    void eachKindHasItsSetPoints() {
        var kinds = new java.util.LinkedHashMap<String, List<String>>();
        kinds.put("valve", List.of("set/target/outlet", "set/target/drop", "drop"));
        kinds.put("exchanger", List.of("set/target/outlet", "set/target/area", "set/side/tube", "set/side/shell", "tube_drop", "shell_drop"));
        kinds.put("mixer", List.of("inlets", "inlets-", "inlets+"));
        kinds.put("splitter", List.of("set/mode/shares", "set/mode/flows", "add_outlet"));
        var x = context(new SheetFixture.Texts(), false);
        kinds.forEach((type, keys) -> {
            var door = UnitDoors.door(x, "u-" + type, new Door.View());
            var slots = Column.place(door.columns().getFirst(), 10, 74, 180, SheetFixture.M, Column.Metrics.COMPACT).slots().keySet();
            for (var key : keys) assertTrue(slots.contains(key), type + " sets " + key + ": " + slots);
        });
    }

    /** Plan section 3.11: a port's hover gives its full name and what happens if it stays free. */
    @Test
    void aPortsHoverNamesItAndSaysWhatFreeMeans() {
        var texts = new SheetFixture.Texts();
        var kinds = new java.util.LinkedHashMap<String, String>();
        kinds.put("pump in", "cannot run");
        kinds.put("pump out", "leaves the sheet");
        kinds.put("mixer in/1", "nothing enters");
        kinds.put("exchanger tube_a", "a utility");
        kinds.put("column condenser_a", "a utility");
        kinds.put("column feed", "cannot run");
        for (var tile : Tiles.all()) {
            if (!tile.lit() || tile.type().equals(Tiles.FEED) || tile.type().equals(Tiles.PRODUCT)) continue;
            var units = List.of(new Flowsheet.Unit("u", tile.type(), "U-101", 100, 60, SheetEditor.defaults(tile.type(), SheetFixture::column)));
            var editor = SheetFixture.editor(new Flowsheet(SheetFixture.basis(), units, List.of(), FlowsheetSolver.Settings.DEFAULT));
            var x = new SheetContext(editor, new SheetState(editor.sheet(), null, null, 0, null), SheetUnits.DEFAULT, texts, SheetFixture.M, SheetFixture.FLUIDS, SimulatorHost.NONE, java.util.List.of());
            for (var place : editor.layout().box("u").places()) {
                var lines = SimulatorPage.portHover(x, place).split("\n");
                assertEquals(2, lines.length, tile.type() + " " + place.port());
                assertTrue(lines[0].startsWith("U-101, "), lines[0]);
                var want = kinds.remove(tile.type() + " " + place.port());
                if (want != null) assertTrue(lines[1].contains(want), tile.type() + " " + place.port() + ": " + lines[1]);
            }
        }
        assertEquals(Map.of(), kinds, "every case met");
        assertEquals(Set.of(), texts.missing);
        var editor = SheetFixture.editor(SheetFixture.line());
        var x = new SheetContext(editor, new SheetState(editor.sheet(), null, null, 0, null), SheetUnits.DEFAULT, texts, SheetFixture.M, SheetFixture.FLUIDS, SimulatorHost.NONE, java.util.List.of());
        assertTrue(SimulatorPage.portHover(x, editor.layout().place("p", "out")).contains("Holds S-1."));
    }

    @Test
    void livePortHoversNameThePhysicalConnectionEvenWhenItFlowsBackward() {
        var fixture = SheetFixture.line();
        var reverse = new Flowsheet.Stream("s", "Return oil", new Flowsheet.End("q", "out"),
                new Flowsheet.End("p", "out"), null);
        var unnamed = new Flowsheet.Stream("f", "", null, new Flowsheet.End("q", "in"), null);
        var sheet = new Flowsheet(fixture.basis(), fixture.units(), List.of(reverse, unnamed), fixture.settings());
        var layout = SheetLayout.forPlant(sheet, SheetFixture.M);
        var texts = new SheetFixture.Texts();

        assertEquals("P-101, Outlet\nHolds Return oil.", PortHover.plant(layout, layout.place("p", "out"), texts));
        assertEquals("P-102, Inlet\nConnected stream", PortHover.plant(layout, layout.place("q", "in"), texts));
        assertEquals("P-101, Inlet\nUnconnected", PortHover.plant(layout, layout.place("p", "in"), texts));
        assertEquals(Set.of(), texts.missing);
    }

    @Test
    void everyTileAndCategoryHasItsName() {
        var texts = new SheetFixture.Texts();
        for (var category : Tiles.CATEGORIES) {
            texts.get(category.name());
            for (var tile : category.tiles()) texts.get(tile.name());
        }
        assertEquals(Set.of(), texts.missing);
    }

    private static void scan(Path dir, List<Pattern> patterns, Set<String> keys) throws IOException {
        try (var files = Files.walk(dir)) {
            for (var file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file);
                for (var pattern : patterns) {
                    var m = pattern.matcher(source);
                    while (m.find()) keys.add(m.group(1));
                }
            }
        }
    }

    /** What the builders and the science name by a literal key, on paths no door above walks. */
    @Test
    void everyKeyTheSourcesNameIsInTheLanguageFile() throws IOException {
        var keys = new TreeSet<String>();
        var root = Path.of("src/main/java/com/wormzjl/icheme");
        scan(root.resolve("client/gui/flowsheet"), List.of(Pattern.compile("x\\.text\\(\\s*\"([a-z0-9_.]+)\""), Pattern.compile("(?:\\? |: )\"((?:door|hint|results|basis|file)\\.[a-z0-9_.]+)\"")), keys);
        var full = new TreeSet<String>();
        scan(root.resolve("client/gui/flowsheet"), List.of(Pattern.compile("\"(flowsheet\\.[a-z0-9_.]+)\"")), full);
        scan(root.resolve("science/flowsheet"), List.of(Pattern.compile("new FlowsheetFailure\\(\\s*\"([a-z_.]+)\""), Pattern.compile("Note\\.(?:info|warning|error)\\([^,]+,\\s*\"([a-z_.]+)\""), Pattern.compile("\\bfail\\(\\s*\"([a-z_.]+)\"")), keys);
        assertTrue(keys.size() > 100, "the patterns still find the sources: " + keys.size());
        var missing = new TreeSet<String>();
        for (var key : keys) if (!key.endsWith(".") && !key.endsWith("_") && !SheetFixture.Texts.has("gui.icheme.flowsheet." + key)) missing.add(key);
        for (var key : full) if (!key.endsWith(".") && !key.endsWith("_") && !SheetFixture.Texts.has("gui.icheme." + key)) missing.add(key);
        assertEquals(Set.of(), missing);
    }
}
