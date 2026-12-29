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

    /** The words of the rows' lines, in groups too. */
    static List<String> texts(List<Column.Row> rows) {
        var out = new ArrayList<String>();
        for (var r : rows) {
            if (r instanceof Column.Line l) out.add(l.text());
            if (r instanceof Column.Group g) out.addAll(texts(g.rows()));
        }
        return out;
    }

    static DcsColumns.Loop loop() {
        return new DcsColumns.Loop("lic", "Drum level", "LIC-0001", "60.0", null, "%", true, "62.0", "3.40", "kg/s", "CONTROLLING", 0);
    }

    /** Nothing picked with three alarms (brief 15): one not acknowledged, one acknowledged, a program alarm acknowledged. */
    static List<FlowsheetPanel.Alarm> threeAlarms() {
        return List.of(new FlowsheetPanel.Alarm("lt", "EQ-0012", "No fuel", "a1", false, "pick:instrument:lt"),
                new FlowsheetPanel.Alarm("pt", "EQ-0014", "No power", "a2", true, "pick:instrument:pt"),
                new FlowsheetPanel.Alarm("box", "PDIC-101", "Differential pressure high", "a3", true, "pick:controller:box"));
    }

    /**
     * Brief 15: the alarms not acknowledged in the red tone, acknowledged ones in the warning tone, a program alarm picking its
     * controller; Acknowledge all on for an editor while one is not acknowledged, off for a reader and with all acknowledged; a
     * pressed key reads Pending and stays live; a picked thing's raised alarms each with Acknowledge or "Acknowledged". Inside the
     * panel, every text with its English line.
     */
    @Test
    void theAlarmsSayWhatIsNotAcknowledgedAndOfferAcknowledge() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        for (boolean editor : new boolean[]{true, false}) {
            var rows = FlowsheetPanel.nothing(threeAlarms(), List.of(), List.of(), editor, Set.of(), t);
            gate(rows, "three alarms, " + (editor ? "editor" : "reader"));
            assertEquals(List.of("pick:instrument:lt", "pick:instrument:pt", "pick:controller:box", editor ? "ack:all" : "ack:all(off)"),
                    keys(rows).subList(0, 4));
            var alarms = ((Column.Group) rows.getFirst()).rows();
            assertEquals(List.of(com.wormzjl.icheme.client.gui.common.kit.Palette.RED, com.wormzjl.icheme.client.gui.common.kit.Palette.WARN,
                    com.wormzjl.icheme.client.gui.common.kit.Palette.WARN),
                    alarms.subList(0, 3).stream().map(r -> ((Column.Choice) r).colour()).toList());
            assertEquals("PDIC-101 Differential pressure high", ((Column.Choice) alarms.get(2)).title());
        }
        var acknowledged = FlowsheetPanel.nothing(threeAlarms().subList(1, 3), List.of(), List.of(), true, Set.of(), t);
        assertTrue(keys(acknowledged).contains("ack:all(off)"), "nothing left to acknowledge");
        var pending = FlowsheetPanel.nothing(threeAlarms(), List.of(), List.of(), true, Set.of("ack:all"), t);
        var all = ((Column.Buttons) ((Column.Group) pending.getFirst()).rows().get(3)).buttons().getFirst();
        assertEquals(List.of("Waiting for application", true), List.of(all.text(), all.active()), "pending, still live");

        var raised = FlowsheetPanel.raised(threeAlarms().subList(0, 2), true, Set.of(), t);
        gate(raised, "an equipment's raised alarms");
        assertEquals(List.of("ack:a1"), keys(raised), "only the one not acknowledged has the key");
        assertTrue(texts(raised).contains("Acknowledged"));
        assertEquals(List.of("ack:a1(off)"), keys(FlowsheetPanel.raised(threeAlarms().subList(0, 1), false, Set.of(), t)), "a reader");
        assertTrue(FlowsheetPanel.raised(List.of(), true, Set.of(), t).isEmpty(), "none raised: no rows");
        var waiting = FlowsheetPanel.raised(threeAlarms().subList(0, 1), true, Set.of("ack:a1"), t);
        gate(waiting, "an Acknowledge pending");
        // The status line's words (ControlFlowsheetPage.status).
        for (var key : java.util.List.of("control.flowsheet.status.unacknowledged", "control.flowsheet.status.unacknowledged.many"))
            t.get(key, "2", "EQ-0012 No fuel");
        assertEquals(Set.of(), t.missing);
    }

    @Test
    void everyCaseHasItsLinesStaysInsideAndOffersItsKeys() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var nothing = FlowsheetPanel.nothing(List.of(new FlowsheetPanel.Alarm("lt", "LT-0107", "high: 81.0 %")),
                List.of(new FlowsheetPanel.Listed("k1", "LIC-0107", "Auto 60.0 %")), List.of("LT-0107", "TT-0102"), t);
        gate(nothing, "nothing picked");
        // Brief 15: Acknowledge all under the alarms, off for a reader.
        assertEquals(List.of("pick:instrument:lt", "ack:all(off)", "pick:controller:k1"), keys(nothing));
        gate(FlowsheetPanel.nothing(List.of(), List.of(), List.of(), t), "an empty network");

        var reader = FlowsheetPanel.instrument("LT-0107 Bottom level", "81.0", "%", "good", "High alarm above 80.0 %", "On T-101, read by LIC-0107",
                true, false, false, List.of("LIC-0107"), M, t);
        gate(reader, "an instrument, a reader");
        assertEquals(List.of("record(off)", "pick:controller:LIC-0107"), keys(reader));
        var full = FlowsheetPanel.instrument("TT-0102", "352", "°C", "good", null, null, false, true, true, List.of(), M, t);
        gate(full, "an instrument not recorded with 8 recorded");
        assertEquals(List.of("record(off)"), keys(full), "off with 8 recorded");
        assertEquals(List.of("record"), keys(FlowsheetPanel.instrument("TT-0102", "352", "°C", "good", null, null, false, false, true, List.of(), M, t)));

        // A held network's reading: its value stands, and says so in its quality and its hover.
        var held = FlowsheetPanel.instrument("PT-0011", "47.0", "bar", t.get("control.dcs.quality.held"), null, null, false, false, true, List.of(), true, M, t);
        gate(held, "an instrument of a held network");
        assertTrue(texts(held).contains(t.get("control.flowsheet.quality", t.get("control.dcs.quality.held"))), "its quality");

        var member = FlowsheetPanel.equipment("P-0011 Reflux pump", "COL-0010", 2, 3,
                List.of(new FlowsheetPanel.Reading("Flow rate", "4.20", "kg/s"), new FlowsheetPanel.Reading("Discharge", "9.60", "bar")), "Running", null, true, false, M, t);
        gate(member, "a column's member, unit 2 of 3");
        assertEquals(List.of("previous", "next", "column"), keys(member));
        var many = new ArrayList<FlowsheetPanel.Reading>();
        for (int i = 0; i < 11; i++) many.add(new FlowsheetPanel.Reading("Temperature " + i, "300", "°C"));
        var column = FlowsheetPanel.equipment("COL-0010 Crude column", null, 1, 1, many, "Running", null, true, true, M, t);
        gate(column, "a column with Open page");
        assertEquals(List.of("page"), keys(column));
        // A column's valve its column carries no reading for: said in words; past 8 readings, the rest counted.
        var valve = FlowsheetPanel.equipment("CV-0031", "COL-0010", 1, 1, List.of(FlowsheetPanel.COLUMN_NONE), null, null, true, false, M, t);
        gate(valve, "a column's valve with no reading");
        assertTrue(texts(valve).contains(t.get("control.flowsheet.readings.column_none")), "says its column carries none");
        var counted = new ArrayList<>(many.subList(0, 3));
        for (int i = 0; i < 7; i++) counted.add(FlowsheetPanel.Reading.MORE);
        assertTrue(texts(FlowsheetPanel.equipment("P-0007", null, 1, 1, counted, null, null, true, false, M, t)).contains(t.get("control.flowsheet.more", 2)),
                "10 readings, 3 sent: and 2 more");

        // Brief 14: Open page, Outputs (one held, one worked by its column, one by hand) and Add controller, for an editor and a reader.
        var outputs = List.of(new FlowsheetPanel.Output("VALVE_MASS_FLOW", "held", "k1", "FIC-0101"), new FlowsheetPanel.Output("MOVER_RUN", "column", "", ""),
                new FlowsheetPanel.Output("MOVER_FLOW", "hand", "", ""));
        var own = new FlowsheetPanel.Own(true, outputs, true);
        var edited = FlowsheetPanel.equipment("P-0007 Charge pump", null, 1, 1, many.subList(0, 2), "Running", null, true, false, own, M, t);
        gate(edited, "an equipment with Outputs, an editor");
        assertEquals(List.of("pick:controller:k1", "open_page", "add_controller"), keys(edited));
        assertTrue(texts(edited).contains(t.get("control.flowsheet.output.hand", t.get("control.flowsheet.output.mover_flow"))), "by hand, written out");
        var read = FlowsheetPanel.equipment("P-0007 Charge pump", null, 1, 1, many.subList(0, 2), "Running", null, false, false, own, M, t);
        gate(read, "an equipment with Outputs, a reader");
        assertEquals(List.of("pick:controller:k1", "open_page", "add_controller(off)"), keys(read), "a reader opens the page, adds no controller");
        var hosted = FlowsheetPanel.equipment("CV-0031", "COL-0010", 1, 1, List.of(FlowsheetPanel.COLUMN_NONE), null, loop(), true, false, own, M, t);
        assertFalse(keys(hosted).contains("add_controller"), "with its own controller: its faceplate, no Add controller");
        gate(hosted, "a member with Outputs and its faceplate");

        var face = FlowsheetPanel.controller(loop(), true, "V-0001", M, t);
        gate(face, "a controller");
        assertTrue(keys(face).containsAll(List.of("open:lic", "pick:tile:V-0001")), "the faceplate's own Open and the output's key");
        assertEquals(1, keys(face).stream().filter(k -> k.startsWith("open")).count(), "one Open");
        assertEquals(Set.of(), t.missing);
    }
}
