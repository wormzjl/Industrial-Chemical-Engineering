package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.control.WallColumns;
import com.wormzjl.icheme.runtime.control.WallFacts;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A display wall's Wall page (control system brief 20, step 5) on the gates of the gui-creation skill: every text it names has its
 * English line; at every width the window gives, its rows fit with nothing cut and their boxes in line, one widget a key; the glass
 * comes first after the status; an editor's keys stand latched where the draft stands and off with their reason; a reader sees the
 * groups with no key; a wall's screen has the Wall tab and a Control station's has not.
 */
class WallColumnsTest {
    private static final Measure M = Measure.fixed(6);

    private static List<WallColumns.Reading> readings(int n, boolean longNames) {
        var out = new ArrayList<WallColumns.Reading>();
        for (int i = 0; i < n; i++)
            out.add(new WallColumns.Reading(i % 4 == 3 ? DcsColumnsTest.HEAT_SIDE : String.format("LT-%04d", i + 1),
                    longNames && i % 2 == 0 ? "Pressure, overhead receiver vapour space" : "Column bottom level", i % 5 == 4 ? "—" : "71.0 %"));
        return out;
    }

    private static WallColumns.Page page(boolean editor, WallFacts.Layout layout, int n, int selected, boolean framed, HeatControlColumn.Texts t) {
        return new WallColumns.Page(editor, layout, readings(n, true), selected, n > 0 ? "CRUDE UNIT 1" : "", framed,
                WallColumns.status(false, "", 4, 2, t), WallColumns.tone(false, ""), 4, 2);
    }

    private static List<int[]> windows() {
        var out = new ArrayList<int[]>();
        for (int w = 320; w <= 1300; w += 7) out.add(new int[]{w, Math.max(240, w * 9 / 16)});
        out.add(new int[]{472, 262});
        return out;
    }

    private static Map<String, Column.Button> keys(Column column) {
        var out = new HashMap<String, Column.Button>();
        for (var p : column.rows()) {
            // A group's rows stand placed after its plate: each row once.
            if (p.row() instanceof Column.Buttons b) for (var k : b.buttons()) assertNull(out.put(k.key(), k), "one key a key: " + k.key());
        }
        return out;
    }

    @Test
    void everyTextThePageNamesHasItsEnglishLine() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        DcsColumns.tabs(3, true, texts);
        for (boolean editor : new boolean[]{true, false})
            for (var layout : WallFacts.Layout.values())
                for (int n : new int[]{0, 3, 8})
                    for (boolean framed : new boolean[]{false, true}) WallColumns.rows(page(editor, layout, n, n > 0 ? 1 : -1, framed, texts), 600, 254, M, texts);
        WallColumns.status(true, "", 2, 1, texts);
        var tags = new DcsColumns.Tags(List.of(), 0, 0, 0, 1, 0, 0, 0);
        WallColumns.picker(tags, DcsColumns.table(tags, 300, M, texts), 300, M, texts);
        for (var key : List.of("control.wall.reading.gone", "control.wall.frame.invalid", "control.wall.no_link", "control.wall.waiting",
                "control.wall.state.not_a_rectangle", "control.wall.state.too_large", "control.wall.state.too_small", "control.wall.state.two_walls_joined", "control.waiting"))
            texts.get(key);
        assertEquals(Set.of(), texts.missing);
    }

    @Test
    void theWallPageFitsEveryWidth() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var w : windows()) {
            var f = DcsColumns.frame(w[0], w[1], true, M, texts);
            var area = f.wide();
            for (boolean editor : new boolean[]{true, false})
                for (int n : new int[]{0, 8}) {
                    String at = (editor ? "editor" : "reader") + " " + n + " readings at " + area.w();
                    var p = page(editor, WallFacts.Layout.PANES, n, n > 0 ? 0 : -1, true, texts);
                    var column = Column.place(WallColumns.rows(p, area.w(), f.height(), M, texts), area.x(), area.y(), area.w(), M, Column.Metrics.COMPACT);
                    DcsColumnsTest.gate(column, at);
                    DeviceColumnTest.assertInLine(column, at);
                    assertInstanceOf(Column.Paragraph.class, column.rows().get(0).row(), at + ": the status first");
                    var glass = WallColumns.glass(column);
                    assertNotNull(glass, at);
                    assertSame(column.rows().get(1), glass, at + ": the glass under the status");
                    assertEquals(WallColumns.glassHeight(p, area.w(), f.height()), glass.rect().h(), at);
                    assertTrue(glass.rect().h() <= f.height() / 2 + 6, at + ": the picture takes at most half the page");
                    var keys = keys(column);
                    boolean title = column.rows().stream().anyMatch(r -> r.row() instanceof Column.Wide);
                    if (editor) {
                        for (int i = 0; i < 3; i++) assertTrue(keys.containsKey("wall:layout:" + i), at);
                        for (var k : List.of("wall:add", "wall:remove", "wall:up", "wall:down", "wall:view:fit", "wall:view:framed")) assertTrue(keys.containsKey(k), at + ": " + k);
                        assertTrue(title, at + ": the title's entry");
                    } else {
                        assertEquals(Map.of(), keys, at + ": a reader sees no key");
                        assertFalse(title, at + ": a reader types nothing");
                    }
                }
        }
        assertEquals(Set.of(), texts.missing);
    }

    @Test
    void theKeysStandWhereTheDraftStands() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var layout : WallFacts.Layout.values())
            for (boolean framed : new boolean[]{false, true}) {
                var column = Column.place(WallColumns.rows(page(true, layout, 3, -1, framed, t), 600, 254, M, t), 0, 0, 600, M, Column.Metrics.COMPACT);
                var keys = keys(column);
                for (var l : WallFacts.Layout.values()) assertEquals(l == layout, keys.get("wall:layout:" + l.ordinal()).latched(), layout + " latched alone");
                assertEquals(framed, keys.get("wall:view:framed").latched());
                assertEquals(!framed, keys.get("wall:view:fit").latched());
                for (var k : List.of("wall:remove", "wall:up", "wall:down")) {
                    assertFalse(keys.get(k).active(), k + ": off with no reading pressed");
                    assertEquals(t.get("control.wall.reading.none_pressed"), keys.get(k).hint());
                }
                assertTrue(keys.get("wall:add").active());
            }
        var first = keys(Column.place(WallColumns.rows(page(true, WallFacts.Layout.SHEET_READINGS, 3, 0, false, t), 600, 254, M, t), 0, 0, 600, M, Column.Metrics.COMPACT));
        assertFalse(first.get("wall:up").active(), "the first reading moves no higher");
        assertTrue(first.get("wall:down").active());
        var last = keys(Column.place(WallColumns.rows(page(true, WallFacts.Layout.SHEET_READINGS, 3, 2, false, t), 600, 254, M, t), 0, 0, 600, M, Column.Metrics.COMPACT));
        assertTrue(last.get("wall:up").active());
        assertFalse(last.get("wall:down").active(), "the last reading moves no lower");
        var full = keys(Column.place(WallColumns.rows(page(true, WallFacts.Layout.SHEET_READINGS, 8, -1, false, t), 600, 254, M, t), 0, 0, 600, M, Column.Metrics.COMPACT));
        assertFalse(full.get("wall:add").active(), "a ninth reading is refused here");
        assertEquals(t.get("control.wall.add.full", WallFacts.READINGS), full.get("wall:add").hint());
        assertEquals(Palette.WARN, WallColumns.tone(true, ""));
        assertEquals(t.get("control.pending"), WallColumns.status(true, "", 4, 2, t));
        assertEquals("CHANGED", WallColumns.status(false, "CHANGED", 4, 2, t), "the answer to a refused edit");
    }

    @Test
    void aWallsScreenHasTheWallTab() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        assertEquals(4, DcsColumns.frame(464, 254, true).tabs().size());
        assertEquals(3, DcsColumns.frame(464, 254).tabs().size(), "a Control station's screen is unchanged");
        assertEquals(List.of("tab:flowsheet", "tab:tags", "tab:trends", "tab:wall"), DcsColumns.tabs(3, true, texts).stream().map(Column.Button::key).toList());
        assertTrue(DcsColumns.tabs(3, true, texts).get(3).latched());
        for (var w : windows()) {
            var f = DcsColumns.frame(w[0], w[1], true, M, texts);
            var tabs = DcsColumns.tabs(0, true, texts);
            for (int i = 0; i < 4; i++) {
                assertTrue(M.width(tabs.get(i).text()) <= f.tabs().get(i).w() - 6, "a tab's text fits at " + w[0]);
                if (i > 0) assertTrue(f.tabs().get(i).x() >= f.tabs().get(i - 1).right(), "tabs apart at " + w[0]);
            }
        }
    }
}
