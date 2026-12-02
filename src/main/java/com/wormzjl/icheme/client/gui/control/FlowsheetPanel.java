package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.DcsColumns;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * The DCS Flowsheet page's panel (batch 2026-12-01-control-system, brief 13 sections 5.4 and 7a), no Minecraft class: its rows with
 * nothing picked (Alarms, Controllers, Recorded), for a controller (brief 10's faceplate, Open and its output's key), for an
 * instrument (its reading, its trend's well, Record and its readers' keys) and for an equipment (its readings and state, its own
 * controller's faceplate, Open page for a column or a converter; a column's member with "Part of" and, of several units, Previous and
 * Next). Keys: {@code pick:<kind>:<key>} picks on the sheet, {@code page}, {@code record}, {@code column}, {@code
 * previous}, {@code next}, {@code back}.
 */
public final class FlowsheetPanel {
    private FlowsheetPanel() {}

    /** The panel's width ({@code SimulatorFrame.panel}) and the trend well's height inside it. */
    public static final int WIDTH = 182, TREND = 56;
    /** The most readings an equipment's panel lists before "and n more". */
    public static final int READINGS = 8;

    /** An active alarm: its instrument's key and ID, its words. */
    public record Alarm(String key, String id, String words) {}

    /** A listed controller: its key, ID, mode and target or status, as one line. */
    public record Listed(String key, String id, String line) {}

    /** A reading on an equipment: its label, value and unit (a dash with no signal). */
    public record Reading(String label, String value, String unit) {
        /** A reading past the ones sent: counted in "and n more", never drawn. */
        public static final Reading MORE = new Reading("", "", "");
    }

    /** A column's member whose column carries no reading for it: the Readings group says so in words. */
    public static final Reading COLUMN_NONE = new Reading("(its column carries none)", "", "");

    /** Nothing picked: the active alarms, the controllers, the recorded readings. */
    public static List<Column.Row> nothing(List<Alarm> alarms, List<Listed> controllers, List<String> recorded, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        var alarmRows = new ArrayList<Column.Row>();
        for (var a : alarms) alarmRows.add(new Column.Choice(a.id() + " " + a.words(), t.get("control.flowsheet.alarm.hint"), false, "pick:instrument:" + a.key()));
        if (alarmRows.isEmpty()) alarmRows.add(new Column.Line(t.get("control.flowsheet.alarms.none"), Palette.MUTED));
        rows.add(new Column.Group(t.get("control.flowsheet.alarms"), t.get("control.flowsheet.alarms.hint"), alarmRows));
        var listed = new ArrayList<Column.Row>();
        for (var c : controllers) listed.add(new Column.Choice(c.id() + "  " + c.line(), t.get("control.flowsheet.controller.hint"), false, "pick:controller:" + c.key()));
        if (listed.isEmpty()) listed.add(new Column.Line(t.get("control.flowsheet.controllers.none"), Palette.MUTED));
        rows.add(new Column.Group(t.get("control.flowsheet.controllers"), t.get("control.flowsheet.controllers.hint"), listed));
        rows.add(new Column.Group(t.get("control.flowsheet.recorded"), t.get("control.flowsheet.recorded.hint"),
                List.of(new Column.Paragraph(recorded.isEmpty() ? t.get("control.flowsheet.recorded.none") : String.join(", ", recorded), Palette.MUTED))));
        return rows;
    }

    /** A controller: brief 10's faceplate (its plate the name, its own Open {@code open:<id>}) and its output's key (where its output is drawn). */
    public static List<Column.Row> controller(DcsColumns.Face face, boolean editor, @Nullable String output, Measure m, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        rows.add(DcsColumns.face(face, editor, WIDTH - 16, DcsColumns.suffix(List.of(face), m), m, t));
        if (output != null) rows.add(new Column.Buttons(List.of(new Column.Button("pick:tile:" + output, output, true, t.get("control.flowsheet.output.hint")))));
        return rows;
    }

    /**
     * An instrument: its ID and name; Reading (Now, its quality, its high or low alarm's limit, where it sits and who reads it);
     * Trend (a well the screen draws the last 30 minutes in where the console records it, else a line saying it does not); Record or
     * Recording (off with 8 recorded) and a key to each controller that reads it.
     */
    public static List<Column.Row> instrument(String title, String now, String unit, String quality, @Nullable String alarm, @Nullable String where,
                                              boolean recorded, boolean full, boolean editor, List<String> readers, Measure m, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Line(title, Palette.TEXT));
        var reading = new ArrayList<Column.Row>();
        reading.add(new Column.Reading("now", t.get("control.flowsheet.now"), now, unit, t.get("control.flowsheet.now.hint")));
        reading.add(new Column.Line(t.get("control.flowsheet.quality", quality), Palette.MUTED));
        if (alarm != null) reading.add(new Column.Paragraph(alarm, Palette.WARN));
        if (where != null) reading.add(new Column.Paragraph(where, Palette.MUTED));
        rows.add(new Column.Group(t.get("control.flowsheet.reading"), t.get("control.flowsheet.reading.hint"), reading));
        rows.add(new Column.Group(t.get("control.flowsheet.trend"), t.get("control.flowsheet.trend.hint"),
                List.of(recorded ? new Column.Gap(TREND) : new Column.Paragraph(t.get("control.flowsheet.trend.none"), Palette.MUTED))));
        var keys = new ArrayList<Column.Button>();
        boolean canRecord = editor && (recorded || !full);
        keys.add(new Column.Button("record", t.get(recorded ? "control.flowsheet.recording" : "control.flowsheet.record"), canRecord,
                t.get(!editor ? "control.flowsheet.record.reader" : !recorded && full ? "control.flowsheet.record.full" : "control.flowsheet.record.hint"), recorded, false));
        for (var r : readers) keys.add(new Column.Button("pick:controller:" + r, r, true, t.get("control.flowsheet.reader.hint")));
        rows.addAll(DcsColumns.keyRows(keys, WIDTH - 16, m));
        return rows;
    }

    /**
     * An equipment, or a column's member: its ID and name; for a member "Part of" its column (and a key to it) and, of several units,
     * "Unit i of n" with Previous and Next; Readings (at most 8, then "and n more"); its state; its own controller's faceplate where it
     * hosts one; Open page for a column or a converter.
     */
    public static List<Column.Row> equipment(String title, @Nullable String partOf, int unit, int units, List<Reading> readings, @Nullable String state,
                                             DcsColumns.@Nullable Face face, boolean editor, boolean page, Measure m, HeatControlColumn.Texts t) {
        return equipment(title, partOf, unit, units, readings, state, face, editor, page, Own.NONE, m, t);
    }

    /**
     * A value a controller may set on the equipment (brief 14, 6.4): its {@code kind} (a {@code ControlOutput.Kind} name), who sets
     * it ({@code word}: held, column, ratio, hand), and for a held one its holder's bubble key and ID.
     */
    public record Output(String kind, String word, String holderKey, String holderId) {}

    /**
     * What brief 14 adds to the equipment view: Open page (its own page, {@code openPage}), its Outputs, and Add controller where it
     * may hold its own controller and has none ({@code addController}).
     */
    public record Own(boolean openPage, List<Output> outputs, boolean addController) {
        public static final Own NONE = new Own(false, List.of(), false);

        public Own {
            outputs = List.copyOf(outputs);
        }
    }

    /** {@link #equipment(String, String, int, int, List, String, DcsColumns.Face, boolean, boolean, Measure, HeatControlColumn.Texts)} with {@code own}'s rows. */
    public static List<Column.Row> equipment(String title, @Nullable String partOf, int unit, int units, List<Reading> readings, @Nullable String state,
                                             DcsColumns.@Nullable Face face, boolean editor, boolean page, Own own, Measure m, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Line(title, Palette.TEXT));
        if (partOf != null) {
            rows.add(new Column.Line(t.get("control.flowsheet.part_of", partOf), Palette.MUTED));
            if (units > 1) {
                rows.add(new Column.Line(t.get("control.flowsheet.unit_of", unit, units), Palette.MUTED));
                rows.add(new Column.Buttons(List.of(new Column.Button("previous", t.get("control.flowsheet.previous"), unit > 1, t.get("control.flowsheet.previous.hint"), false, true),
                        new Column.Button("next", t.get("control.flowsheet.next"), unit < units, t.get("control.flowsheet.next.hint"), false, true))));
            }
        }
        var list = new ArrayList<Column.Row>();
        boolean columnNone = readings.size() == 1 && readings.getFirst() == COLUMN_NONE;
        if (columnNone) readings = List.of();
        for (int i = 0; i < Math.min(READINGS, readings.size()); i++) {
            var r = readings.get(i);
            if (r == Reading.MORE) continue;
            list.add(new Column.Reading("reading:" + i, r.label(), r.value(), r.unit(), null));
        }
        if (readings.size() > READINGS) list.add(new Column.Line(t.get("control.flowsheet.more", readings.size() - READINGS), Palette.MUTED));
        if (list.isEmpty()) list.add(new Column.Line(t.get(columnNone ? "control.flowsheet.readings.column_none" : "control.flowsheet.readings.none"), Palette.MUTED));
        rows.add(new Column.Group(t.get("control.flowsheet.readings"), t.get("control.flowsheet.readings.hint"), list));
        if (state != null && !state.isEmpty()) rows.add(new Column.Line(state, Palette.TEAL));
        // Outputs (brief 14, 6.4): each value a controller may set, and who sets it; a held one picks its controller.
        if (!own.outputs().isEmpty()) {
            var outputs = new ArrayList<Column.Row>();
            for (var o : own.outputs()) {
                String value = t.get("control.flowsheet.output." + o.kind().toLowerCase(java.util.Locale.ROOT));
                if (o.word().equals("held"))
                    outputs.add(new Column.Choice(t.get("control.flowsheet.output.held", value, o.holderId()), t.get("control.flowsheet.output.held.hint", o.holderId()),
                            false, "pick:controller:" + o.holderKey()));
                else outputs.add(new Column.Line(t.get("control.flowsheet.output." + switch (o.word()) {
                    case "column", "ratio" -> o.word();
                    default -> "hand";
                }, value), Palette.MUTED));
            }
            rows.add(new Column.Group(t.get("control.flowsheet.outputs"), t.get("control.flowsheet.outputs.hint"), outputs));
        }
        if (face != null) rows.add(DcsColumns.face(face, editor, WIDTH - 16, DcsColumns.suffix(List.of(face), m), m, t));
        var keys = new ArrayList<Column.Button>();
        if (partOf != null) keys.add(new Column.Button("column", partOf, true, t.get("control.flowsheet.column.hint")));
        if (page) keys.add(new Column.Button("page", t.get("control.flowsheet.page"), true, t.get("control.flowsheet.page.hint")));
        // Its own page, as at the equipment (a plain push key: it shows, it does not confirm); a reader opens it too.
        if (own.openPage()) keys.add(new Column.Button("open_page", t.get("control.flowsheet.open_page"), true, t.get("control.flowsheet.open_page.hint")));
        if (own.addController() && face == null)
            keys.add(new Column.Button("add_controller", t.get("control.flowsheet.add_controller"), editor, t.get("control.flowsheet.add_controller.hint")));
        if (!keys.isEmpty()) rows.add(new Column.Buttons(keys));
        return rows;
    }

    /** The narrow window's Back key above the panel's rows (5.4: the panel shows there only while something is picked). */
    public static Column.Buttons back(HeatControlColumn.Texts t) {
        return new Column.Buttons(List.of(new Column.Button("back", t.get("control.back"), true, t.get("control.flowsheet.back.hint"))));
    }
}
