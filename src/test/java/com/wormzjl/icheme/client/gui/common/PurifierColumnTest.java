package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A gas purifier's pane (batch 2026-12-23-test-world-hydroprocessing, PG): its set leads, an entry for an editor and a meter for a reader;
 * every text has its English line; nothing is cut or out of line at any width; no widget moves at the first publication.
 */
class PurifierColumnTest {
    private static final Measure M = Measure.fixed(6);

    /** The residue unit's purifier at its rate ({@code reading}), or before its first cycle. */
    static FluidView.Purifier page(boolean reading) {
        return reading ? new FluidView.Purifier(145.5e5, 2.664, 1.916, .748, 868.5, 9.6, 317.8, .020792, 21.5e-6, 4, null, null, null, null, List.of())
                : new FluidView.Purifier(145.5e5, null, null, null, null, null, null, null, null, 4, null, null, null, null, List.of());
    }

    private static List<Column.Row> rows(boolean reading, boolean edit, HeatControlColumn.Texts texts) {
        return VesselOverview.alignedUnits(PurifierColumn.rows(page(reading), edit, BoilerColumnTest.UNITS, texts));
    }

    @Test
    void theProductPressureLeadsAndTheReadingsFollow() {
        var texts = new HeatControlColumnTest.Recording();
        var set = ((Column.Group) PurifierColumn.rows(page(true), true, BoilerColumnTest.UNITS, texts).getFirst()).rows();
        assertEquals(PurifierColumn.SET, assertInstanceOf(Column.Field.class, set.getFirst()).key());
        assertEquals(BoilerColumnTest.UNITS.pressure(145.5e5), assertInstanceOf(Column.Reading.class, ((Column.Group) PurifierColumn.rows(page(true), false, BoilerColumnTest.UNITS, texts).getFirst()).rows().getFirst()).value());
        for (boolean edit : new boolean[]{true, false}) {
            var controls = ((Column.Group) PurifierColumn.rows(page(true), edit, BoilerColumnTest.UNITS, texts).getFirst()).rows();
            var key = assertInstanceOf(Column.Buttons.class, controls.getLast()).buttons().getFirst();
            assertEquals(PurifierColumn.OPEN_CHARGE, key.key());
            assertEquals(edit, key.active(), "the adsorbent's menu is an editor's");
        }
        var sulfide = ((Column.Group) PurifierColumn.rows(page(true), true, BoilerColumnTest.UNITS, texts).getLast()).rows();
        assertEquals("21.5", assertInstanceOf(Column.Reading.class, sulfide.getLast()).value(), "ppm in the product");
        for (var group : PurifierColumn.rows(page(false), true, BoilerColumnTest.UNITS, texts).subList(1, 4))
            for (var row : ((Column.Group) group).rows()) assertEquals("—", ((Column.Reading) row).value(), "before the first cycle");
        assertNull(PurifierColumn.status(page(true), texts));
        assertEquals(texts.get("purifier.no_set"), PurifierColumn.status(new FluidView.Purifier(0, null, null, null, null, null, null, null, null, 4, null, null, null, null, List.of()), texts));
        assertTrue(texts.missing.isEmpty(), texts.missing.toString());
    }

    @Test
    void thePaneFitsAndKeepsItsWidgetsAtEveryWidth() {
        var texts = new HeatControlColumnTest.Recording();
        for (boolean edit : new boolean[]{true, false})
            for (int width = 300; width <= 790; width += 7) {
                int available = VesselOverview.layout(width, 254).readings().w() - ScrollView.BAR - 4;
                var column = Column.place(rows(true, edit, texts), 0, 0, available, M, Column.Metrics.COMPACT);
                var waiting = Column.place(rows(false, edit, texts), 0, 0, available, M, Column.Metrics.COMPACT);
                DeviceColumnTest.assertInLine(column, "purifier at " + width);
                assertEquals(column.rows().size(), waiting.rows().size());
                for (int i = 0; i < column.rows().size(); i++) {
                    var placed = column.rows().get(i);
                    for (var text : placed.texts()) assertTrue(M.width(text) <= placed.rect().w(), "cut at " + width + ": " + text);
                    assertEquals(placed.slots(), waiting.rows().get(i).slots(), "a widget moved at " + width);
                }
            }
        assertTrue(texts.missing.isEmpty(), texts.missing.toString());
    }
}
