package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.control.WallColumns;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WallColumnsTest {
    private static final Measure M = Measure.fixed(6);
    private static final WallColumns.Source FIRST = new WallColumns.Source(new UUID(0, 1), "Overhead process units control station", "20, 64, -20", false, true);
    private static final WallColumns.Source SECOND = new WallColumns.Source(new UUID(0, 2), "Control station", "-2, 64, -17", false, true);
    private static final WallColumns.Source DISCONNECTED = new WallColumns.Source(new UUID(0, 3), "Current station", "-7, 64, 31", true, false);

    private static List<int[]> windows() {
        var out = new ArrayList<int[]>();
        for (int w = 320; w <= 1300; w += 7) out.add(new int[]{w, Math.max(240, w * 9 / 16)});
        out.add(new int[]{472, 262});
        return out;
    }

    private static Map<String, Column.Button> keys(Column column) {
        var out = new HashMap<String, Column.Button>();
        for (var p : column.rows()) {
            if (p.row() instanceof Column.Buttons b) for (var k : b.buttons()) assertNull(out.put(k.key(), k), "one widget per key");
        }
        return out;
    }

    private static Column column(WallColumns.Sources sources, DcsColumns.Frame f, HeatControlColumn.Texts t) {
        var area = f.wide();
        return Column.place(WallColumns.sources(sources, area.w(), M, t), area.x(), area.y(), area.w(), M, Column.Metrics.COMPACT);
    }

    @Test
    void wallSettingsFitWithoutStationTabs() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var w : windows()) {
            var f = DcsColumns.wallSettings(w[0], w[1]);
            assertTrue(f.tabs().isEmpty());
            assertEquals(List.of("tab:flowsheet", "tab:tags", "tab:trends"), DcsColumns.tabs(0, t).stream().map(Column.Button::key).toList());
            for (boolean editor : new boolean[]{true, false}) {
                var shown = column(new WallColumns.Sources(editor, true, List.of(DISCONNECTED, FIRST, SECOND), 0, 2, Set.of(FIRST.id()), false, true), f, t);
                DcsColumnsTest.gate(shown, "wall sources at " + f.width());
                var keys = keys(shown);
                assertEquals(editor, keys.containsKey("wall:unlink"));
                if (editor) {
                    assertTrue(keys.get("wall:unlink").active());
                    assertFalse(keys.get("wall:link:" + FIRST.id()).active());
                    assertTrue(keys.get("wall:link:" + SECOND.id()).active());
                    assertFalse(keys.containsKey("wall:link:" + DISCONNECTED.id()));
                }
                assertFalse(keys.get("wall:previous").active());
                assertTrue(keys.get("wall:next").active());
            }
        }
        assertEquals(Set.of(), t.missing);
    }

    @Test
    void theWallCanUnlinkItsSourceEvenAfterTheTerminalIsGone() {
        var f = DcsColumns.wallSettings(320, 240);
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var missing = column(new WallColumns.Sources(true, true, List.of(), 0, 1, Set.of(), false, false), f, t);
        assertEquals(Set.of("wall:unlink"), keys(missing).keySet());
        assertTrue(keys(missing).get("wall:unlink").active());
        assertNotNull(ScreenTours.wallLink(missing));
        var unpaired = column(new WallColumns.Sources(true, false, List.of(), 0, 1, Set.of(), false, false), f, t);
        assertTrue(keys(unpaired).isEmpty());
        assertEquals(Set.of(), t.missing);
    }
}
