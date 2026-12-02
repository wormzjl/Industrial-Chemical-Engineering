package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.runtime.control.DcsView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The DCS console's pages (batch 2026-12-01-control-system, brief 10) on the gates of the gui-creation skill: every text
 * they name has its English line; the frame follows the window in whole faceplate columns; at every width the window gives,
 * for an editor and a reader, the faceplates and the Tags rows fit their areas with nothing cut, their boxes and units in
 * line and one widget a key; the grid's rows stand in line; no widget moves while the readings and statuses change; the
 * Tags table cuts and overlaps nothing, wide or stacked.
 */
class DcsColumnsTest {
    private static final Measure M = Measure.fixed(6);

    /** Eight controllers as sheet 10 draws them: loops of several units, a program, one with no data link. */
    private static List<DcsColumns.Face> faces(String reads, String status) {
        return List.of(
                new DcsColumns.Loop("a", "TIC-101", "TIC-101", "Temperature, shell outlet", "At 10, 64, -3", "°C", true, reads, "42.0", "%", status,
                        DcsColumns.tone(status, false)),
                new DcsColumns.Loop("b", "PIC-102 Overhead drum pressure controller", "PIC-102", "Pressure", null, "kPa", true, "180", "12.5", "kg/s",
                        "CONTROLLING", Palette.TEAL),
                new DcsColumns.Loop("c", "FIC-103", "FIC-103", "Mass flow", null, "kg/s", false, "3.42", "—", "kg/s", "OFF", Palette.MUTED),
                new DcsColumns.Loop("d", "LIC-104", "LIC-104", "Level", null, "%", true, "55.0", "8.0", "m³/h", "HELD BY TRIP", Palette.WARN),
                new DcsColumns.Loop("e", "P-0001", "P-0001", "Speed", null, "rpm", true, "1450", "1450", "rpm", "OUTPUT RESERVED", Palette.WARN),
                new DcsColumns.Program("f", "Startup sequence", "CTL-0006", "Feed rate", "2.50", "kmol/min", "Start", "CONTROLLING", Palette.TEAL),
                new DcsColumns.Loop("g", "TIC-107", "TIC-107", "No measurement", null, "°C", true, "—", "—", "", "NO DATA LINK", Palette.RED),
                new DcsColumns.Program("h", "Empty program", "CTL-0008", null, "", "", null, "WAITING", Palette.MUTED));
    }

    private static List<DcsColumns.Face> faces() {
        return faces("120.5", "CONTROLLING");
    }

    /**
     * The IDs a console lists, in their real forms: a sensor's {@code SensorId.label} (two letters and four digits) and an
     * equipment channel's host label, the longest {@code ControlPublication.label} gives a heat side.
     */
    private static final String[] IDS = {"PT-%04d", "TT-%04d", "FT-%04d", "LT-%04d", "ST-%04d", "AT-%04d", "XA-%04d", "JT-%04d"};
    static final String HEAT_SIDE = "HX-0104 / SHELL";

    private static String id(int i) {
        return i % 9 == 8 ? HEAT_SIDE : String.format(Locale.ROOT, IDS[i % IDS.length], i + 1);
    }

    private static DcsColumns.Tags tags(int count, boolean longNames) {
        var list = new ArrayList<DcsColumns.Tag>();
        for (int i = 0; i < count; i++)
            list.add(new DcsColumns.Tag(id(i),
                    longNames && i % 3 == 0 ? "Pressure, overhead receiver vapour space" : "Pressure",
                    i % 5 == 4 ? "—" : "101.3 kPa", i % 5 == 4 ? "No signal" : "Good", i % 5 != 4, i % 4 == 0 ? "pipe" : "V-0002",
                    i % 2 == 0 ? "PIC-102, Startup sequence" : "—"));
        return new DcsColumns.Tags(list, 1, 0, 0, 3, count, 150, 12);
    }

    /** The windows swept: the smallest GUI window to beyond the widest console, in steps of 7; heights with them. */
    private static List<int[]> windows() {
        var out = new ArrayList<int[]>();
        for (int w = 320; w <= 1300; w += 7) out.add(new int[]{w, Math.max(240, w * 9 / 16)});
        out.add(new int[]{472, 262});
        out.add(new int[]{952, 532});
        return out;
    }

    @Test
    void everyTextThePagesNameHasItsEnglishLine() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        DcsColumns.tabs(0, texts);
        var frame = DcsColumns.frame(472, 262);
        DcsColumns.loops(faces(), true, frame.faces(), frame.face(), 0, 0, 2, M, texts);
        DcsColumns.loops(List.of(), true, frame.faces(), frame.face(), 0, 0, 1, M, texts);
        DcsColumns.back(texts);
        for (var page : List.of(tags(10, false), tags(0, false), new DcsColumns.Tags(List.of(), 0, 0, 0, 1, 0, 0, 0))) {
            var table = DcsColumns.table(page, 300, M, texts);
            DcsColumns.tags(page, table, 300, M, texts);
        }
        // The words the screen puts into the rows: the On column's pipe, the quality words, a state channel's value.
        for (var key : List.of("control.dcs.pipe", "control.dcs.quality.available", "control.dcs.quality.no_flow", "control.dcs.quality.unavailable",
                "control.dcs.raised", "control.dcs.clear", "control.pending", "control.waiting", "control.dcs.choose_unit",
                "control.dcs.equipment.back.hint", "control.on", "control.off", "control.none", "control.disconnected", "control.back"))
            texts.get(key);
        assertEquals(Set.of(), texts.missing);
    }

    @Test
    void theTabsAndKindsFollowTheViewsOrder() {
        assertEquals(DcsView.Tab.values().length, DcsColumns.TABS.size());
        for (var tab : DcsView.Tab.values()) assertEquals(tab.name().toLowerCase(Locale.ROOT), DcsColumns.TABS.get(tab.ordinal()));
        assertEquals(DcsView.TagKind.values().length, DcsColumns.KINDS.size());
        for (var kind : DcsView.TagKind.values()) assertEquals(kind.name().toLowerCase(Locale.ROOT), DcsColumns.KINDS.get(kind.ordinal()));
    }

    /** 464 wide at the design size with two faceplate columns, one at the smallest window, four in the wide sheet's window. */
    @Test
    void theConsoleFollowsTheWindowInWholeFaceplateColumns() {
        var design = DcsColumns.frame(472, 262);
        assertEquals(464, design.width());
        assertEquals(254, design.height());
        assertEquals(2, design.faces());
        assertEquals(1, DcsColumns.frame(320, 240).faces());
        var wide = DcsColumns.frame(952, 532);
        assertEquals(944, wide.width());
        assertEquals(4, wide.faces());
        for (var w : windows()) {
            var f = DcsColumns.frame(w[0], w[1]);
            String at = "window " + w[0] + "x" + w[1];
            assertTrue(f.width() <= Math.max(300, w[0] - 8) && f.height() <= Math.max(120, w[1] - 8), at);
            assertTrue(f.face() >= DcsColumns.FACE || f.faces() == 1, at + ": a faceplate " + f.face());
            // One more column would not hold FACE each: the console's columns are whole.
            int inner = f.width() - 10 - DcsColumns.RIGHT;
            assertTrue(f.faces() == DcsColumns.MOST || (f.faces() + 1) * DcsColumns.FACE + f.faces() * DcsColumns.GAP > inner, at);
            var areas = f.loops();
            assertEquals(f.faces(), areas.size());
            for (int i = 0; i < areas.size(); i++) {
                assertTrue(areas.get(i).x() >= 10 && areas.get(i).right() <= f.bar() - 2, at + ": a faceplate column over the bar " + areas.get(i));
                if (i > 0) assertEquals(DcsColumns.GAP, areas.get(i).x() - areas.get(i - 1).right(), at);
            }
            assertTrue(f.wide().right() <= f.bar() - 2, at);
            for (var a : f.equipment()) assertTrue(a.right() <= f.bar() - 2 && a.w() >= Column.FIELD_TAIL + 20, at);
            var texts = new HeatControlColumnTest.Recording("gui.icheme.");
            var tabs = DcsColumns.tabs(1, texts);
            // The tabs as the screen lays them, fitted to their texts where an equal share would cut one (five at 320 by 240).
            var fitted = DcsColumns.frame(w[0], w[1], M, texts);
            assertEquals(f.top(), fitted.top(), at);
            for (int i = 0; i < tabs.size(); i++) {
                var r = fitted.tabs().get(i);
                if (i > 0) assertTrue(r.x() > fitted.tabs().get(i - 1).right(), at + ": tabs apart");
                assertTrue(r.right() <= f.width() - 10 && r.w() >= 40, at + ": a tab " + r);
                assertTrue(M.width(tabs.get(i).text()) <= r.w() - 6, at + ": a tab's text cut: " + tabs.get(i).text());
                assertEquals(i == 1, tabs.get(i).latched(), at);
                assertTrue(tabs.get(i).active(), at + ": a tab acts");
            }
            assertTrue(f.top() >= DialogColumns.TOP + DcsColumns.TAB, at + ": the pages under the tabs");
        }
    }

    /** The gates on one placed column: rows inside, nothing cut, widgets 40 px inside their rows, plates in one line, units whole, boxes and units in line. */
    private static void gate(Column column, String at) {
        var bounds = column.bounds();
        var boxes = new HashSet<List<Integer>>();
        for (var p : column.rows()) {
            assertTrue(p.rect().x() >= bounds.x() && p.rect().right() <= bounds.right(), at);
            for (var t : p.texts()) assertTrue(M.width(t) <= p.rect().w(), at + ": a text cut: " + t);
            for (var s : p.slots().values()) assertTrue(s.inside(p.rect()) && s.w() >= 40, at + ": a widget " + s);
            if (p.row() instanceof Column.Group g) assertEquals(1, p.texts().size(), at + ": a plate in one line: " + g.title());
            if (p.row() instanceof Column.Field f) assertTrue(f.unit().isEmpty() || p.texts().contains(f.unit()), at + ": a unit whole: " + f.unit());
            if (p.row() instanceof Column.Reading r) assertTrue(r.unit().isEmpty() || p.texts().contains(r.unit()), at + ": a unit whole: " + r.unit());
            if (p.row() instanceof Column.Field || p.row() instanceof Column.Reading) {
                var box = p.slots().values().iterator().next();
                boxes.add(List.of(box.x(), box.w()));
                var unit = p.unitSlot();
                if (unit != null) assertTrue(p.unitWidth(M) <= unit.w(), at + ": a unit wider than its place: " + p.texts().getLast());
            }
        }
        assertTrue(boxes.size() <= 1, at + ": boxes out of line " + boxes);
        column.slots();
    }

    private static List<Column> placeLoops(DcsColumns.Frame f, List<List<Column.Row>> rows) {
        var areas = f.loops();
        var out = new ArrayList<Column>();
        for (int i = 0; i < areas.size(); i++)
            out.add(Column.place(rows.get(i), areas.get(i).x(), areas.get(i).y(), areas.get(i).w(), M, Column.Metrics.COMPACT));
        return out;
    }

    private static Map<String, Rect> widgets(List<Column> columns) {
        var out = new LinkedHashMap<String, Rect>();
        for (var c : columns)
            for (var p : c.rows())
                if (p.row() instanceof Column.Field || p.row() instanceof Column.Buttons || p.row() instanceof Column.Wide)
                    for (var e : p.slots().entrySet()) assertNull(out.put(e.getKey(), e.getValue()), "one widget a key: " + e.getKey());
        return out;
    }

    @Test
    void theFaceplatesFitEveryWidthWithTheirBoxesInLineAndTheGridsRowsInLine() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var w : windows())
            for (boolean editor : new boolean[]{true, false})
                for (int pages : new int[]{1, 3}) {
                    var f = DcsColumns.frame(w[0], w[1]);
                    String at = (editor ? "editor" : "reader") + " at " + f.width() + " (" + f.faces() + " columns), " + pages + " pages";
                    var columns = placeLoops(f, DcsColumns.loops(faces(), editor, f.faces(), f.face(), 0, 0, pages, M, texts));
                    for (var c : columns) gate(c, at);
                    var keys = widgets(columns);
                    for (var id : List.of("a", "b", "c", "d", "e", "g")) {
                        assertTrue(keys.containsKey("hold:" + id) && keys.containsKey("hand:" + id) && keys.containsKey("auto:" + id), at + " " + id);
                        assertTrue(keys.containsKey("open:" + id), at);
                    }
                    assertTrue(keys.containsKey("press:f") && keys.containsKey("open:f") && keys.containsKey("open:h") && !keys.containsKey("press:h"), at);
                    assertEquals(pages > 1, keys.containsKey("controllers:next"), at);
                    // The grid's rows: the faceplates of one row start at one height and are as tall.
                    var groups = new ArrayList<List<Rect>>();
                    for (var c : columns)
                        groups.add(c.rows().stream().filter(p -> p.row() instanceof Column.Group).map(Column.Placed::rect).toList());
                    for (int row = 0; row < groups.getFirst().size(); row++)
                        for (var col : groups)
                            if (row < col.size()) {
                                assertEquals(groups.getFirst().get(row).y(), col.get(row).y(), at + ": grid row " + row + " out of line");
                                assertEquals(groups.getFirst().get(row).h(), col.get(row).h(), at + ": grid row " + row + " uneven");
                            }
                }
    }

    /** Hand and Auto latched by the controller's state, the other one a key for an editor; for a reader neither acts; Open always acts. */
    @Test
    void anEditorSwitchesAndAReaderOnlyLooks() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (boolean editor : new boolean[]{true, false}) {
            var buttons = new LinkedHashMap<String, Column.Button>();
            for (var face : faces())
                for (var row : DcsColumns.face(face, editor, 211, Column.UNIT, M, texts).rows())
                    if (row instanceof Column.Buttons b) for (var button : b.buttons()) buttons.put(button.key(), button);
            // a is on (Auto), c is off (Hand).
            assertTrue(buttons.get("auto:a").latched() && !buttons.get("hand:a").latched());
            assertTrue(buttons.get("hand:c").latched() && !buttons.get("auto:c").latched());
            assertEquals(editor, buttons.get("hand:a").active());
            assertFalse(buttons.get("auto:a").active(), "the position it stands in is no key");
            assertEquals(editor, buttons.get("auto:c").active());
            assertEquals(editor, buttons.get("press:f").active());
            assertEquals("Start", buttons.get("press:f").text());
            for (var id : List.of("a", "c", "f", "h")) assertTrue(buttons.get("open:" + id).active());
        }
        var back = DcsColumns.back(texts).buttons().getFirst();
        assertEquals("loops:back", back.key());
        assertTrue(back.active());
    }

    /** What the plant reads and the controllers answer (meters, statuses within two lines) moves no widget. */
    @Test
    void aWidgetKeepsItsSlotWhileTheReadingsAndStatusesChange() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (int width : new int[]{328, 472, 952}) {
            var f = DcsColumns.frame(width, 300);
            var before = widgets(placeLoops(f, DcsColumns.loops(faces("120.5", "CONTROLLING"), true, f.faces(), f.face(), 0, 0, 2, M, texts)));
            var after = widgets(placeLoops(f, DcsColumns.loops(faces("—", "BYPASS CONTROL UNAVAILABLE"), true, f.faces(), f.face(), 0, 0, 2, M, texts)));
            assertEquals(before, after, "at " + width);
        }
    }

    /** A name wider than the plate's line stands whole on the faceplate's first line, its tag on the plate. */
    @Test
    void aNameTooLongForThePlateStandsUnderItsTag() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        var named = DcsColumns.face(faces().get(1), true, 211, Column.UNIT, M, texts);
        assertEquals("PIC-102", named.title());
        assertEquals("PIC-102 Overhead drum pressure controller", ((Column.Paragraph) named.rows().getFirst()).text());
        assertEquals("TIC-101", DcsColumns.face(faces().getFirst(), true, 211, Column.UNIT, M, texts).title());
    }

    /** One browse a burst: the find text goes once it stood FIND_SETTLE ticks, and only where it differs from the text sent, as the server takes it. */
    @Test
    void theFindTextGoesOnceItSettles() {
        assertFalse(DcsColumns.sendFind("dru", 1, ""), "a letter just typed waits");
        assertFalse(DcsColumns.sendFind("drum", DcsColumns.FIND_SETTLE - 1, ""));
        assertTrue(DcsColumns.sendFind("drum", DcsColumns.FIND_SETTLE, ""), "it stood unchanged");
        assertFalse(DcsColumns.sendFind("drum", 40, "drum"), "sent already");
        assertFalse(DcsColumns.sendFind(" drum ", 40, "drum"), "the same text as the server takes it");
        assertTrue(DcsColumns.sendFind("", 40, "drum"), "cleared");
        for (var text : new String[]{null, "", "  pt-0001 ", "x".repeat(40)})
            assertEquals(DcsView.find(text), DcsColumns.findText(text), "the server's form of " + text);
        assertEquals(DcsView.FIND_LIMIT, DcsColumns.FIND_LIMIT);
    }

    /** A view's list is taken only where it was built for the kind and find text last sent. */
    @Test
    void aViewBuiltForAnotherFilterIsNotTaken() {
        assertTrue(DcsColumns.current(2, "drum", 2, "drum"));
        assertTrue(DcsColumns.current(2, "drum", 2, " drum "), "the text as the server took it");
        assertFalse(DcsColumns.current(0, "drum", 2, "drum"), "an older kind");
        assertFalse(DcsColumns.current(2, "dru", 2, "drum"), "an older find text");
        assertFalse(DcsColumns.current(2, "", 2, "drum"), "a view from before the browse");
    }

    @Test
    void statusTones() {
        assertEquals(Palette.TEAL, DcsColumns.tone("CONTROLLING", false));
        assertEquals(Palette.TEXT, DcsColumns.tone("CONTROLLING", true));
        assertEquals(Palette.MUTED, DcsColumns.tone("WAITING", false));
        assertEquals(Palette.WARN, DcsColumns.tone("HELD BY TRIP", false));
        assertEquals(Palette.RED, DcsColumns.tone("NO DATA LINK", false));
    }

    /** The Tags rows fit every width; the kind keys stand whole, the shown one latched; the table's gap is the table's height and the last row. */
    @Test
    void theTagsPageFitsEveryWidth() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var w : windows())
            for (var page : List.of(tags(64, true), tags(64, false), tags(0, false))) {
                var f = DcsColumns.frame(w[0], w[1]);
                var area = f.wide();
                String at = "tags (" + page.tags().size() + ") at " + area.w();
                var table = DcsColumns.table(page, DcsColumns.tableWidth(area.w()), M, texts);
                var rows = DcsColumns.tags(page, table, area.w(), M, texts);
                var column = Column.place(rows, area.x(), area.y(), area.w(), M, Column.Metrics.COMPACT);
                gate(column, at);
                var keys = widgets(List.of(column));
                assertTrue(keys.containsKey("find"), at);
                for (var kind : DcsColumns.KINDS) assertTrue(keys.containsKey("kind:" + kind), at + " " + kind);
                assertTrue(keys.containsKey("tags:next"), at);
                var gap = DcsColumns.tableGap(column);
                assertNotNull(gap, at);
                assertEquals(table.height() + DcsColumns.WELL_H, gap.rect().h(), at);
                // The page keys under the table, as on Loops; every other widget above it.
                for (var e : keys.entrySet())
                    assertEquals(e.getKey().startsWith("tags:"), e.getValue().y() >= gap.rect().bottom(), at + ": " + e.getKey());
                var kinds = new ArrayList<Column.Button>();
                for (var p : column.rows())
                    if (p.row() instanceof Column.Buttons b) for (var k : b.buttons()) if (k.key().startsWith("kind:")) kinds.add(k);
                for (var k : kinds) {
                    assertEquals(k.key().equals("kind:pressure"), k.latched(), at);
                    assertTrue(k.soft() && k.active(), at + ": a display key that acts");
                }
            }
    }

    /** Every cell inside the glass and clear of its neighbour; the header first; no cut text, wide or stacked; the notes for no match and none. */
    @Test
    void theTagsTableCutsAndOverlapsNothing() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        boolean sawWide = false, sawStacked = false;
        for (int width = 260; width <= 1260; width += 7)
            for (var page : List.of(tags(64, true), tags(64, false))) {
                var table = DcsColumns.table(page, width, M, texts);
                sawWide |= !table.stacked();
                sawStacked |= table.stacked();
                assertTrue(table.lines().getFirst().header(), "the header first");
                var entries = new HashSet<Integer>();
                for (var line : table.lines()) {
                    int end = 0;
                    for (var cell : line.cells()) {
                        assertTrue(cell.x() >= end, width + ": cells overlap at " + cell.text());
                        end = cell.x() + M.width(cell.text()) + 2;
                        assertTrue(cell.x() >= 3 && cell.x() + M.width(cell.text()) <= width - 3, width + ": a cell outside the glass: " + cell.text());
                    }
                    if (line.entry() >= 0) entries.add(line.entry());
                }
                assertEquals(page.tags().size(), entries.size(), width + ": every tag listed");
                // No word of a name lost: every name's words are on the glass.
                var all = new StringBuilder();
                for (var line : table.lines()) for (var cell : line.cells()) all.append(' ').append(cell.text());
                assertTrue(all.toString().contains("HX-0104") && all.toString().contains("SHELL") && all.toString().contains("JT-0064") && (page.tags().getFirst().name().length() < 10 || all.toString().contains("receiver")), "at " + width);
            }
        assertTrue(sawWide && sawStacked, "the sweep covers both forms");
        var silent = DcsColumns.table(tags(5, false), 900, M, texts);
        assertEquals(Palette.WARN, silent.lines().get(5).cells().getFirst().colour(), "a tag without a signal in the warning tone");
        var none = DcsColumns.table(new DcsColumns.Tags(List.of(), 0, 0, 0, 1, 0, 40, 0), 400, M, texts);
        assertEquals(texts.get("control.dcs.tags.no_match"), none.lines().getLast().cells().getFirst().text());
        var empty = DcsColumns.table(new DcsColumns.Tags(List.of(), 0, 0, 0, 1, 0, 0, 0), 400, M, texts);
        assertEquals(texts.get("control.dcs.tags.none"), empty.lines().getLast().cells().getFirst().text());
    }

    /** The ID column is as wide as the widest sensor ID form, whatever the page holds: a heat side's label wraps in it, words whole, and moves no column. */
    @Test
    void theIdColumnTakesTheSensorIdFormAndALongerIdWraps() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var kind : com.wormzjl.icheme.runtime.instrument.Sensor.Kind.values()) {
            var label = new com.wormzjl.icheme.runtime.control.SensorId(new java.util.UUID(0, 1), 1, kind).label();
            assertTrue(DcsColumns.SENSOR_IDS.contains(label.substring(0, 3) + "0000"), "a form for " + label);
        }
        var sensors = new DcsColumns.Tags(List.of(new DcsColumns.Tag("PT-0021", "Pressure", "1.81 bar", "Good", true, "V-0002", "PIC-0102")), 0, 0, 0, 1, 1, 1, 0);
        var withHeat = new DcsColumns.Tags(List.of(new DcsColumns.Tag("PT-0021", "Pressure", "1.81 bar", "Good", true, "V-0002", "PIC-0102"),
                new DcsColumns.Tag(HEAT_SIDE, "Shell outlet temperature", "88.5 °C", "Good", true, "HX-0104", "TIC-0101")), 0, 0, 0, 1, 2, 2, 0);
        for (int width : new int[]{456, 900}) {
            var a = DcsColumns.table(sensors, width, M, texts);
            var b = DcsColumns.table(withHeat, width, M, texts);
            assertFalse(a.stacked() || b.stacked(), "at " + width);
            assertEquals(a.lines().getFirst().cells().get(1).x(), b.lines().getFirst().cells().get(1).x(), "the Name column stays at " + width);
            assertEquals(M.width("PT-0000") + 3 + 8, b.lines().getFirst().cells().get(1).x(), "seven characters and the gap");
            // The heat side's ID on lines of its own in its column: "HX-0104", "/", "SHELL" (or joined where two fit).
            var ids = b.lines().stream().filter(l -> l.entry() == 1).map(l -> l.cells().getFirst()).filter(c -> c.x() == 3).map(DcsColumns.Cell::text).toList();
            assertEquals(HEAT_SIDE, String.join(" ", ids), "at " + width);
        }
    }

    /** Kind keys stand as many a row as fit whole; one key a row at the narrowest. */
    @Test
    void theKindKeysWrapIntoRows() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        var keys = new ArrayList<Column.Button>();
        for (var kind : DcsColumns.KINDS) keys.add(new Column.Button("kind:" + kind, texts.get("control.dcs.kind." + kind), true, null, false, true));
        assertEquals(1, DcsColumns.keyRows(keys, 900, M).size(), "one row where all fit");
        assertTrue(DcsColumns.keyRows(keys, 270, M).size() > 1);
        int total = 0;
        for (var row : DcsColumns.keyRows(keys, 270, M)) total += ((Column.Buttons) row).buttons().size();
        assertEquals(keys.size(), total);
        // Shared evenly: no row holds two keys more or fewer than another.
        var sizes = DcsColumns.keyRows(keys, 270, M).stream().mapToInt(row -> ((Column.Buttons) row).buttons().size()).toArray();
        assertTrue(java.util.Arrays.stream(sizes).max().getAsInt() - java.util.Arrays.stream(sizes).min().getAsInt() <= 1, java.util.Arrays.toString(sizes));
    }
}
