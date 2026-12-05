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
 * The DCS console's pages (batch 2026-12-01-control-system, briefs 10, 11 and 13) on the gates of the gui-creation skill: every
 * text they name has its English line; the frame follows the window; the faceplates fit the Flowsheet page's panel for an editor
 * and a reader with nothing cut, their boxes and units in line and one widget a key; no widget moves while the readings and
 * statuses change; at every width the window gives the Tags rows fit; the Tags table cuts and overlaps nothing, wide or stacked.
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
        for (var face : faces()) DcsColumns.face(face, true, PANEL, DcsColumns.suffix(faces(), M), M, texts);
        DcsColumns.back(texts);
        for (var page : List.of(tags(10, false), tags(0, false), new DcsColumns.Tags(List.of(), 0, 0, 0, 1, 0, 0, 0))) {
            var table = DcsColumns.table(page, 300, M, texts);
            DcsColumns.tags(page, table, 300, M, texts);
        }
        // The words the screen puts into the rows: the On column's pipe, the quality words, a state channel's value.
        for (var key : List.of("control.dcs.pipe", "control.dcs.quality.available", "control.dcs.quality.no_flow", "control.dcs.quality.unavailable",
                "control.dcs.raised", "control.dcs.clear", "control.pending", "control.waiting",
                "control.dcs.equipment.back.hint", "control.on", "control.off", "control.none", "control.disconnected", "control.back"))
            texts.get(key);
        assertEquals(Set.of(), texts.missing);
    }

    @Test
    void theTabsAndKindsFollowTheViewsOrder() {
        var consoleTabs = List.of(DcsView.Tab.FLOWSHEET, DcsView.Tab.TAGS, DcsView.Tab.TRENDS);
        assertEquals(consoleTabs.stream().map(tab -> tab.name().toLowerCase(Locale.ROOT)).toList(), DcsColumns.TABS);
        assertTrue(DcsColumns.wallSettings(472, 262).tabs().isEmpty(), "wall settings use their own screen");
        assertEquals(DcsView.Tab.FLOWSHEET, DcsView.Tab.of(0), "a console opens on the Flowsheet page");
        assertEquals(DcsView.TagKind.values().length, DcsColumns.KINDS.size());
        for (var kind : DcsView.TagKind.values()) assertEquals(kind.name().toLowerCase(Locale.ROOT), DcsColumns.KINDS.get(kind.ordinal()));
    }

    /** 464 wide at the design size, 944 in the wide sheet's window: the console follows the window. */
    @Test
    void theConsoleFollowsTheWindow() {
        var design = DcsColumns.frame(472, 262);
        assertEquals(464, design.width());
        assertEquals(254, design.height());
        var wide = DcsColumns.frame(952, 532);
        assertEquals(944, wide.width());
        for (var w : windows()) {
            var f = DcsColumns.frame(w[0], w[1]);
            String at = "window " + w[0] + "x" + w[1];
            assertTrue(f.width() <= Math.max(300, w[0] - 8) && f.height() <= Math.max(120, w[1] - 8), at);
            assertTrue(f.wide().right() <= f.bar() - 2, at);
            var texts = new HeatControlColumnTest.Recording("gui.icheme.");
            var tabs = DcsColumns.tabs(1, texts);
            // The tabs as the screen lays them, fitted to their texts where an equal share would cut one.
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
    static void gate(Column column, String at) {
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

    private static Map<String, Rect> widgets(List<Column> columns) {
        var out = new LinkedHashMap<String, Rect>();
        for (var c : columns)
            for (var p : c.rows())
                if (p.row() instanceof Column.Field || p.row() instanceof Column.Buttons || p.row() instanceof Column.Wide)
                    for (var e : p.slots().entrySet()) assertNull(out.put(e.getKey(), e.getValue()), "one widget a key: " + e.getKey());
        return out;
    }

    /** The Flowsheet page's panel's door width (brief 13): a faceplate stands there alone. */
    private static final int PANEL = com.wormzjl.icheme.client.gui.control.FlowsheetPanel.WIDTH - 16;

    /** Each faceplate alone in the panel, as the Flowsheet page shows a picked controller. */
    private static List<Column> placeFaces(List<DcsColumns.Face> faces, boolean editor, HeatControlColumnTest.Recording texts) {
        var out = new ArrayList<Column>();
        for (var face : faces)
            out.add(Column.place(List.of(DcsColumns.face(face, editor, PANEL, DcsColumns.suffix(List.of(face), M), M, texts)), 0, 0, PANEL, M, Column.Metrics.COMPACT));
        return out;
    }

    @Test
    void theFaceplatesFitThePanelWithTheirBoxesInLine() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (boolean editor : new boolean[]{true, false}) {
            String at = (editor ? "editor" : "reader") + " in the panel";
            var columns = placeFaces(faces(), editor, texts);
            for (var c : columns) gate(c, at);
            var keys = widgets(columns);
            for (var id : List.of("a", "b", "c", "d", "e", "g")) {
                assertTrue(keys.containsKey("hold:" + id) && keys.containsKey("hand:" + id) && keys.containsKey("auto:" + id), at + " " + id);
                assertTrue(keys.containsKey("open:" + id), at);
            }
            assertTrue(keys.containsKey("press:f") && keys.containsKey("open:f") && keys.containsKey("open:h") && !keys.containsKey("press:h"), at);
        }
        assertEquals(Set.of(), texts.missing);
    }

    /** Hand and Auto latched by the controller's state, the other one a key for an editor; for a reader neither acts; Open always acts. */
    @Test
    void anEditorSwitchesAndAReaderOnlyLooks() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (boolean editor : new boolean[]{true, false}) {
            var buttons = new LinkedHashMap<String, Column.Button>();
            for (var face : faces())
                for (var row : DcsColumns.face(face, editor, PANEL, Column.UNIT, M, texts).rows())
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
        for (int i = 0; i < faces().size(); i++) {
            var before = widgets(placeFaces(List.of(faces("120.5", "CONTROLLING").get(i)), true, texts));
            var after = widgets(placeFaces(List.of(faces("—", "BYPASS CONTROL UNAVAILABLE").get(i)), true, texts));
            assertEquals(before, after, "faceplate " + i);
        }
    }

    /** A name wider than the plate's line stands whole on the faceplate's first line, its tag on the plate. */
    @Test
    void aNameTooLongForThePlateStandsUnderItsTag() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        var named = DcsColumns.face(faces().get(1), true, PANEL, Column.UNIT, M, texts);
        assertEquals("PIC-102", named.title());
        assertEquals("PIC-102 Overhead drum pressure controller", ((Column.Paragraph) named.rows().getFirst()).text());
        assertEquals("TIC-101", DcsColumns.face(faces().getFirst(), true, PANEL, Column.UNIT, M, texts).title());
    }

    /** Loops in Hand (brief 15): a flow valve held at a value, one not yet held, a shutoff valve open, a drive stopped; one in Auto. */
    private static List<DcsColumns.Face> handFaces(boolean held, HeatControlColumnTest.Recording texts) {
        var valve = ControlColumns.positions("VALVE_SWITCH", texts::get);
        var drive = ControlColumns.positions("DRIVE_RUN", texts::get);
        return List.of(
                new DcsColumns.Loop("m", "FIC-201", "FIC-201", "Mass flow", null, "kg/s", false, "3.42", "4.00", "kg/s", "HAND", Palette.WARN,
                        new ControlColumns.Manual("kg/s", null, 1, held)),
                new DcsColumns.Loop("n", "FIC-202", "FIC-202", "Mass flow", null, "kg/s", false, "3.42", "4.00", "kg/s", "HAND", Palette.WARN,
                        new ControlColumns.Manual("kg/s", null, 1, false)),
                new DcsColumns.Loop("s", "XV-203", "XV-203", "Pressure", null, "kPa", false, "180", "On", "", "HAND", Palette.WARN,
                        new ControlColumns.Manual("", valve, 1, held)),
                new DcsColumns.Loop("r", "P-0204", "P-0204", "Speed", null, "rpm", false, "0", "Off", "", "HAND", Palette.WARN,
                        new ControlColumns.Manual("", drive, 0, held)),
                new DcsColumns.Loop("u", "FIC-205", "FIC-205", "Mass flow", null, "kg/s", true, "3.42", "4.00", "kg/s", "CONTROLLING", Palette.TEAL,
                        new ControlColumns.Manual("kg/s", null, 1, held)));
    }

    /**
     * In Hand an editor sets the output on the faceplate (brief 15): a number handle's Output entry in its unit, a state handle's
     * two positions with the one it holds latched and the other a key, Release while a value is held; a reader and a loop in Auto
     * keep the Output meter. Everything fits the panel, the boxes in line, every text with its English line, and no widget above
     * Release moves when a value comes to be held.
     */
    @Test
    void aLoopInHandTakesItsOutputOnTheFaceplate() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        assertEquals(Palette.WARN, DcsColumns.tone("HAND", false));
        for (boolean editor : new boolean[]{true, false})
            for (boolean held : new boolean[]{true, false}) {
                String at = (editor ? "editor" : "reader") + (held ? ", held" : ", not held");
                var faces = handFaces(held, texts);
                var columns = placeFaces(faces, editor, texts);
                // gate: the boxes in line and every unit within the faceplate's own unit place (DcsColumns.suffix).
                for (var c : columns) gate(c, at);
                var rows = new LinkedHashMap<String, Column.Row>();
                var buttons = new LinkedHashMap<String, Column.Button>();
                for (var face : faces)
                    for (var row : DcsColumns.face(face, editor, PANEL, Column.UNIT, M, texts).rows()) {
                        if (row instanceof Column.Field f) rows.put(f.key(), f);
                        if (row instanceof Column.Reading r) rows.put(r.key(), r);
                        if (row instanceof Column.Selector s) rows.put(s.key(), s);
                        if (row instanceof Column.Buttons b) for (var button : b.buttons()) buttons.put(button.key(), button);
                    }
                assertEquals(editor, rows.get("out:m") instanceof Column.Field f && f.unit().equals("kg/s"), at + ": the entry in its unit");
                assertEquals(!editor, rows.containsKey("output:m"), at + ": a reader keeps the meter");
                assertTrue(rows.containsKey("output:u") && !rows.containsKey("out:u") && !buttons.containsKey("release:u"), at + ": Auto keeps the meter");
                assertEquals(editor && held, buttons.containsKey("release:m"), at + ": Release while held");
                assertFalse(buttons.containsKey("release:n"), at + ": nothing held, nothing to release");
                if (editor) {
                    var valve = (Column.Selector) rows.get("out1:s");
                    assertEquals(List.of("Closed", "Open"), List.of(valve.off().text(), valve.on().text()));
                    assertTrue(valve.on().latched() && !valve.off().latched(), at);
                    assertEquals("out0:s", valve.target().key(), at + ": the other position is the key");
                    assertTrue(valve.target().active(), at);
                    var drive = (Column.Selector) rows.get("out1:r");
                    assertEquals(List.of("Stop", "Run"), List.of(drive.off().text(), drive.on().text()));
                    assertTrue(drive.off().latched() && drive.target().key().equals("out1:r"), at);
                    if (held) assertTrue(buttons.get("release:m").active(), at);
                } else assertTrue(rows.keySet().stream().noneMatch(k -> k.startsWith("out:") || k.startsWith("out1:")), at);
            }
        // A value coming to be held adds Release under Output: nothing above it moves.
        var before = placeFaces(handFaces(false, texts), true, texts);
        var after = placeFaces(handFaces(true, texts), true, texts);
        for (int i = 0; i < before.size(); i++) {
            var b = before.get(i).slots();
            var a = after.get(i).slots();
            for (var e : b.entrySet()) assertEquals(e.getValue(), a.get(e.getKey()), "faceplate " + i + ": " + e.getKey());
        }
        for (var key : List.of("control.position.closed", "control.position.open", "control.position.straight", "control.position.side",
                "control.position.stop", "control.position.run"))
            texts.get(key);
        assertEquals(Set.of(), texts.missing);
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
    // ---- The Trends page (brief 11 step 4) ----

    private static final String[] TREND_IDS = {"TT-0012", "FT-0031", "LT-0007", "PT-0021", HEAT_SIDE, "AT-0003", "JT-0002", "ST-0009"};

    /** {@code n} plotted readings, 180 points each, a gap in the first, a long name in the second when {@code longNames}. */
    private static List<DcsColumns.Pen> pens(int n, boolean longNames) {
        var out = new ArrayList<DcsColumns.Pen>();
        for (int i = 0; i < n; i++) {
            var at = new ArrayList<String>();
            for (int k = 0; k < 180; k++) at.add(i == 0 && k < 30 ? null : String.format(Locale.ROOT, "%.1f kg/s", -12.5 + k * 0.137 * (i + 1)));
            out.add(new DcsColumns.Pen(TREND_IDS[i], longNames && i == 1 ? "Pressure, overhead receiver vapour space" : "Mix temperature", "64.6 °C", i != 3,
                    at, "58.0", "68.0", i % 2 == 0 ? "pipe" : "FV-0004"));
        }
        return out;
    }

    /** Every cell inside the glass and clear of its neighbour, wide or stacked; a row in its line's colour; the cursor moves no column. */
    @Test
    void theTrendsTableCutsAndOverlapsNothingAndTheCursorMovesNoColumn() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        boolean sawWide = false, sawStacked = false;
        for (int width = 280; width <= 1260; width += 7)
            for (var pens : List.of(pens(8, true), pens(4, false), pens(1, false))) {
                var table = DcsColumns.trendTable(pens, 100, "empty", width, M, texts);
                sawWide |= !table.stacked();
                sawStacked |= table.stacked();
                var entries = new HashSet<Integer>();
                for (var line : table.lines()) {
                    int end = 0;
                    for (var cell : line.cells()) {
                        assertTrue(cell.x() >= end, width + ": cells overlap at " + cell.text());
                        end = cell.x() + M.width(cell.text()) + 2;
                        assertTrue(cell.x() >= 3 && cell.x() + M.width(cell.text()) <= width - 3, width + ": a cell outside the glass: " + cell.text());
                        if (line.entry() >= 0 && !cell.text().equals("64.6 °C"))
                            assertEquals(DcsColumns.TREND_COLOURS.get(line.entry()).intValue(), cell.colour(), width + ": a row in its line's colour");
                    }
                    if (line.entry() >= 0) entries.add(line.entry());
                }
                assertEquals(pens.size(), entries.size(), width + ": every reading listed");
                // Another cursor, or none: the same lines, every cell but At the cursor at the same place.
                for (int cursor : new int[]{0, 179, -1}) {
                    var moved = DcsColumns.trendTable(pens, cursor, "empty", width, M, texts);
                    assertEquals(table.lines().size(), moved.lines().size(), width + ": the cursor changes no line count");
                    for (int l = 0; l < table.lines().size(); l++) {
                        var a = table.lines().get(l).cells().stream().filter(c -> !c.text().contains("kg/s") && !c.text().equals("—")).map(DcsColumns.Cell::x).toList();
                        var b = moved.lines().get(l).cells().stream().filter(c -> !c.text().contains("kg/s") && !c.text().equals("—")).map(DcsColumns.Cell::x).toList();
                        assertEquals(a, b, width + ": line " + l);
                    }
                }
            }
        assertTrue(sawWide && sawStacked, "the sweep covers both forms");
        var four = DcsColumns.trendTable(pens(4, false), 10, "empty", 600, M, texts);
        assertFalse(four.stacked());
        var header = four.lines().getFirst();
        assertTrue(header.header());
        assertEquals(List.of("ID", "Name", "Now", "At the cursor", "Least", "Most", "On"), header.cells().stream().map(DcsColumns.Cell::text).toList());
        assertTrue(four.lines().get(1).cells().stream().anyMatch(c -> c.text().equals("—")), "a gap at the cursor reads as a dash");
        assertEquals(Palette.WARN, four.lines().get(4).cells().stream().filter(c -> c.text().equals("64.6 °C")).findFirst().orElseThrow().colour(),
                "a reading without a signal now: its Now in the warning tone");
        var none = DcsColumns.trendTable(List.of(), -1, texts.get("control.dcs.trends.empty.editor"), 400, M, texts);
        assertEquals(texts.get("control.dcs.trends.empty.editor"), none.lines().getLast().cells().getFirst().text());
        assertEquals(Set.of(), texts.missing);
    }

    /** The row at a point, in the table's own coordinates: a wrapped or stacked reading counted whole; the header and off the table none. */
    @Test
    void bothTablesGiveTheRowAtAPoint() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var table : List.of(DcsColumns.trendTable(pens(8, true), 0, "", 300, M, texts), DcsColumns.trendTable(pens(8, false), 0, "", 900, M, texts),
                DcsColumns.table(tags(64, true), 300, M, texts), DcsColumns.table(tags(64, false), 900, M, texts))) {
            int width = table.width();
            for (int l = 0; l < table.lines().size(); l++) {
                int y = 2 + l * DialogColumns.PITCH + 4;
                assertEquals(table.lines().get(l).entry(), table.entryAt(width / 2, y), "line " + l + " stacked " + table.stacked());
            }
            assertEquals(-1, table.entryAt(width / 2, 4), "the header");
            assertEquals(-1, table.entryAt(-1, 20), "left of the table");
            assertEquals(-1, table.entryAt(width, 20), "right of the table");
            assertEquals(-1, table.entryAt(width / 2, table.height() + 40), "under the table");
        }
        // A stacked reading's lines are one row.
        var stacked = DcsColumns.trendTable(pens(2, false), 0, "", 300, M, texts);
        assertTrue(stacked.stacked());
        int first = -1, last = -1;
        for (int l = 0; l < stacked.lines().size(); l++) if (stacked.lines().get(l).entry() == 1) { if (first < 0) first = l; last = l; }
        assertTrue(last > first, "a stacked reading on more than one line");
        assertEquals(1, stacked.entryAt(10, 2 + last * DialogColumns.PITCH + 3));
    }

    /** The Trends rows at every width: the span keys latched in turn, Add and Remove for an editor only, Add off at 8 with its reason, the plot's gap then the table's. */
    @Test
    void theTrendsPageFitsEveryWidth() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var w : windows())
            for (int plotted : new int[]{0, 4, 8}) {
                var f = DcsColumns.frame(w[0], w[1], M, texts);
                var area = f.wide();
                String at = plotted + " plotted at " + area.w();
                var table = DcsColumns.trendTable(pens(plotted, plotted == 8), -1, "empty", DcsColumns.tableWidth(area.w()), M, texts);
                for (boolean editor : new boolean[]{true, false}) {
                    int plot = DcsColumns.plotHeight(f.height());
                    var rows = DcsColumns.trends(DcsColumns.trendStatus(plotted, 1, texts), Palette.MUTED, 1, plotted, plotted > 0, editor, table, plot, area.w(), M, texts);
                    assertEquals(DcsColumns.trendStatus(plotted, 1, texts), ((Column.Paragraph) rows.getFirst()).text(), at + ": the status first");
                    var column = Column.place(rows, area.x(), area.y(), area.w(), M, Column.Metrics.COMPACT);
                    gate(column, at);
                    var keys = widgets(List.of(column));
                    for (int s = 0; s < 3; s++) assertTrue(keys.containsKey("trends:span:" + s), at);
                    assertEquals(editor, keys.containsKey("trends:add"), at + ": Add for an editor only");
                    assertEquals(editor, keys.containsKey("trends:remove"), at + ": Remove for an editor only");
                    var gaps = DcsColumns.gaps(column);
                    assertEquals(2, gaps.size(), at);
                    assertEquals(plot + DcsColumns.WELL_H, gaps.get(0).rect().h(), at);
                    assertEquals(table.height() + DcsColumns.WELL_H, gaps.get(1).rect().h(), at);
                    for (var p : column.rows())
                        if (p.row() instanceof Column.Buttons b)
                            for (var k : b.buttons()) {
                                if (k.key().startsWith("trends:span:")) {
                                    assertEquals(k.key().equals("trends:span:1"), k.latched(), at);
                                    assertTrue(k.soft() && k.active(), at + ": a display key that acts");
                                }
                                if (k.key().equals("trends:add")) {
                                    assertEquals(plotted < 8, k.active(), at);
                                    assertEquals(texts.get(plotted < 8 ? "control.dcs.trends.add.hint" : "control.dcs.trends.add.full", 8), k.hint(), at);
                                }
                            }
                }
            }
        assertEquals(96, DcsColumns.plotHeight(254), "96 high at the design size");
        assertEquals(89, DcsColumns.plotHeight(240));
        for (int h = 120; h <= 600; h++) assertTrue(DcsColumns.plotHeight(h) >= 80, "never under 80");
        assertEquals("4 readings on the plot. The last 30 minutes of play time, one point every 10 seconds.", DcsColumns.trendStatus(4, 1, texts));
        assertEquals("1 reading on the plot. The last 5 minutes of play time, one point every 5 seconds.", DcsColumns.trendStatus(1, 0, texts));
        assertEquals("No readings on the plot. The plot shows the last 2 hours of play time.", DcsColumns.trendStatus(0, 2, texts));
        assertEquals(Set.of(), texts.missing);
    }

    /** The picker is the Tags page's rows under its line and Back; a plotted reading stands muted. */
    @Test
    void thePickerIsTheTagsRowsWithAPlottedReadingMuted() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        var list = new ArrayList<>(tags(5, false).tags());
        var t = list.get(2);
        list.set(2, new DcsColumns.Tag(t.id(), t.name(), t.now(), t.quality(), t.signal(), t.on(), t.readBy(), true));
        var page = new DcsColumns.Tags(list, 0, 0, 0, 1, 5, 5, 0);
        var table = DcsColumns.table(page, 600, M, texts);
        for (var line : table.lines()) if (line.entry() == 2) for (var c : line.cells()) assertEquals(Palette.MUTED, c.colour(), "muted: " + c.text());
        var rows = DcsColumns.picker(page, table, 608, M, texts);
        assertEquals(texts.get("control.dcs.trends.pick"), ((Column.Paragraph) rows.get(0)).text());
        assertEquals("trends:back", ((Column.Buttons) rows.get(1)).buttons().getFirst().key());
        assertEquals(DcsColumns.tags(page, table, 608, M, texts), rows.subList(2, rows.size()));
        assertEquals(Set.of(), texts.missing);
    }

    /** The plot's times written out, the span's thirds in minutes and seconds. */
    @Test
    void thePlotsTimesAreWrittenOut() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        assertEquals(List.of("30 minutes ago", "20 min", "10 min", "now"), com.wormzjl.icheme.client.gui.control.TrendPlot.marks(1800, texts));
        assertEquals(List.of("5 minutes ago", "3 min 20 s", "1 min 40 s", "now"), com.wormzjl.icheme.client.gui.control.TrendPlot.marks(300, texts));
        assertEquals(List.of("2 hours ago", "80 min", "40 min", "now"), com.wormzjl.icheme.client.gui.control.TrendPlot.marks(7200, texts));
        assertEquals("now", com.wormzjl.icheme.client.gui.control.TrendPlot.ago(0, texts));
        assertEquals("40 seconds ago", com.wormzjl.icheme.client.gui.control.TrendPlot.ago(40, texts));
        assertEquals("1 minute 1 second ago", com.wormzjl.icheme.client.gui.control.TrendPlot.ago(61, texts));
        assertEquals("12 minutes ago", com.wormzjl.icheme.client.gui.control.TrendPlot.ago(720, texts));
        assertEquals("1 hour 20 minutes ago", com.wormzjl.icheme.client.gui.control.TrendPlot.ago(4800, texts));
        assertEquals("11 min 50 s ago", com.wormzjl.icheme.client.gui.control.TrendPlot.compactAgo(710, texts));
        assertEquals(Set.of(), texts.missing);
    }
}
