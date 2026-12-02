package com.wormzjl.icheme.client.gui.common;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.control.FlowsheetPanel;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The DCS Flowsheet page's panel (batch 2026-12-01-control-system, brief 13 step 5): every text has its English line; at the
 * panel's width the rows stay inside it, no text wider than its row, boxes in line; each case's keys, for an editor and a reader.
 */
class FlowsheetPanelTest {
    static final Measure M = Measure.fixed(6);

    static void gate(List<Column.Row> rows, String what) {
        var column = Column.place(rows, 0, 0, FlowsheetPanel.WIDTH - 16, M, Column.Metrics.COMPACT);
        assertTrue(column.bounds().w() <= FlowsheetPanel.WIDTH - 16, what + ": inside the panel");
        // Brief 10's faceplate gate: its units stand in the face's own unit place, wider than Column.UNIT for kg/s.
        DcsColumnsTest.gate(column, what);
    }

    static List<String> keys(List<Column.Row> rows) {
        var out = new ArrayList<String>();
        for (var r : rows) {
            if (r instanceof Column.Buttons b) for (var k : b.buttons()) out.add(k.key() + (k.active() ? "" : "(off)"));
            if (r instanceof Column.Group g) out.addAll(keys(g.rows()));
            if (r instanceof Column.Choice c && c.action() != null) out.add(c.action());
        }
        return out;
    }

    static DcsColumns.Loop loop() {
        return new DcsColumns.Loop("lic", "Drum level", "LIC-0001", "60.0", null, "%", true, "62.0", "3.40", "kg/s", "CONTROLLING", 0);
    }

    @Test
    void everyCaseHasItsLinesStaysInsideAndOffersItsKeys() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var nothing = FlowsheetPanel.nothing(List.of(new FlowsheetPanel.Alarm("lt", "LT-0107", "high: 81.0 %")),
                List.of(new FlowsheetPanel.Listed("k1", "LIC-0107", "Auto 60.0 %")), List.of("LT-0107", "TT-0102"), t);
        gate(nothing, "nothing picked");
        assertEquals(List.of("pick:instrument:lt", "pick:controller:k1"), keys(nothing));
        gate(FlowsheetPanel.nothing(List.of(), List.of(), List.of(), t), "an empty network");

        var reader = FlowsheetPanel.instrument("LT-0107 Bottom level", "81.0", "%", "good", "High alarm above 80.0 %", "On T-101, read by LIC-0107",
                true, false, false, List.of("LIC-0107"), M, t);
        gate(reader, "an instrument, a reader");
        assertEquals(List.of("record(off)", "pick:controller:LIC-0107"), keys(reader));
        var full = FlowsheetPanel.instrument("TT-0102", "352", "°C", "good", null, null, false, true, true, List.of(), M, t);
        gate(full, "an instrument not recorded with 8 recorded");
        assertEquals(List.of("record(off)"), keys(full), "off with 8 recorded");
        assertEquals(List.of("record"), keys(FlowsheetPanel.instrument("TT-0102", "352", "°C", "good", null, null, false, false, true, List.of(), M, t)));

        var member = FlowsheetPanel.equipment("P-0011 Reflux pump", "COL-0010", 2, 3,
                List.of(new FlowsheetPanel.Reading("Flow rate", "4.20", "kg/s"), new FlowsheetPanel.Reading("Discharge", "9.60", "bar")), "Running", null, true, false, M, t);
        gate(member, "a column's member, unit 2 of 3");
        assertEquals(List.of("previous", "next", "column"), keys(member));
        var many = new ArrayList<FlowsheetPanel.Reading>();
        for (int i = 0; i < 11; i++) many.add(new FlowsheetPanel.Reading("Temperature " + i, "300", "°C"));
        var column = FlowsheetPanel.equipment("COL-0010 Crude column", null, 1, 1, many, "Running", null, true, true, M, t);
        gate(column, "a column with Open page");
        assertEquals(List.of("page"), keys(column));

        var face = FlowsheetPanel.controller("LIC-0001 Drum level", loop(), true, "V-0001", M, t);
        gate(face, "a controller");
        assertTrue(keys(face).containsAll(List.of("open:lic", "pick:tile:V-0001")), "the faceplate's own Open and the output's key");
        assertEquals(1, keys(face).stream().filter(k -> k.startsWith("open")).count(), "one Open");
        assertEquals(Set.of(), t.missing);
    }
}
