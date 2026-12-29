package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.*;

import java.util.*;
import java.util.function.BiFunction;

/** The controller and DCS share one operator form, also used by the offline renderer. */
public final class ControlColumns {
    private ControlColumns() {}

    public record Choice(String key, String label, boolean selected, String hint) {
        public Choice(String key, String label, boolean selected) {
            this(key, label, selected, null);
        }
    }

    public record SensorLocation(
            boolean available, boolean mount, int x, int y, int z, long equipment) {}

    /**
     * Sensor identity stays on the label; its physical block and attached equipment identity belong
     * to the hover.
     */
    public static String sensorHint(SensorLocation at, BiFunction<String, Object[], String> text) {
        var location =
                at.available()
                        ? text.apply(
                                at.mount()
                                        ? "control.sensor_location"
                                        : "control.sensor_host_location",
                                new Object[] {at.x(), at.y(), at.z()})
                        : text.apply("control.location_unknown", new Object[0]);
        return at.equipment() > 0
                ? location
                        + "\n"
                        + text.apply(
                                "control.sensor_equipment",
                                new Object[] {String.format(Locale.ROOT, "#%04d", at.equipment())})
                : location;
    }

    public record Layout(
            int width, int height, boolean split, Rect chooser, List<Rect> areas, int bar) {}

    /**
     * Uses the GUI dimensions Minecraft supplies at the player's chosen scale. Overflow scrolls
     * inside the panel.
     */
    public static Layout layout(int guiWidth, int guiHeight, boolean dcs) {
        boolean split = dcs && guiWidth >= 472;
        int width = Math.min(split ? 464 : 246, Math.max(20, guiWidth - 8)),
                height = Math.min(390, Math.max(80, guiHeight - 8));
        var chooser = dcs && !split ? new Rect(10, DialogColumns.TOP, width - 20, 18) : null;
        int top = DialogColumns.TOP + (chooser == null ? 0 : 24),
                view = Math.max(0, height - top - DialogColumns.FOOTER);
        var areas =
                split
                        ? List.of(
                                new Rect(10, top, 194, view), new Rect(218, top, width - 242, view))
                        : List.of(new Rect(10, top, width - 20, view));
        return new Layout(width, height, split, chooser, areas, width - 14);
    }

    /** The row Back to console takes above a built-in controller's footer (control system brief 14, 6.3). */
    public static final int BACK_ROOM = 20;

    /** {@code layout} with its door areas {@link #BACK_ROOM} shorter, the row above the footer left for Back to console. */
    public static Layout backRoom(Layout layout) {
        var areas = new java.util.ArrayList<Rect>();
        for (var a : layout.areas()) areas.add(new Rect(a.x(), a.y(), a.w(), Math.max(0, a.h() - BACK_ROOM)));
        return new Layout(layout.width(), layout.height(), layout.split(), layout.chooser(), List.copyOf(areas), layout.bar());
    }

    public enum Variable {
        UNKNOWN,
        LEVEL,
        PRESSURE,
        FLOW,
        TEMPERATURE,
        SPEED,
        ALARM,
        /** A pollution monitor's index (WP10); the names follow {@code Sensor.Kind}, which the screen reads by name. */
        ANALYSER,
        /** A machine's power (control system, brief 2). */
        POWER,
        /** A composition sensor's channel (control system, brief 6): listed, and refused by the simple form as a power. */
        COMPOSITION
    }

    /** What the loop's page shows. {@code across}: check valves stand between its sensor and its output; {@code lacking}: the output passes less than a level loop asks for. */
    public record View(
            boolean enabled,
            String unit,
            String secondUnit,
            boolean secondary,
            String input,
            String value,
            String output,
            String status,
            boolean outlet,
            Variable variable,
            boolean across,
            boolean lacking) {
        public View(boolean enabled, String unit, String secondUnit, boolean secondary, String input, String value, String output, String status,
                    boolean outlet, Variable variable) {
            this(enabled, unit, secondUnit, secondary, input, value, output, status, outlet, variable, false, false);
        }
    }

    /**
     * A loop's manual output in Hand (control system brief 15), for an editor where its handle is known: {@code unit} the
     * output's unit (the client's), {@code positions} the two positions' words of a state handle (null: a number), {@code
     * position} the position it holds or stands at (0 or 1), {@code held} whether a hand value is held.
     */
    public record Manual(String unit, @org.jetbrains.annotations.Nullable List<String> positions, int position, boolean held) {
        public Manual {
            if (positions != null) {
                positions = List.copyOf(positions);
                if (positions.size() != 2) throw new IllegalArgumentException("A state handle has two positions");
            }
        }
    }

    /**
     * The Output rows in Hand (brief 15), keys of controller {@code id}: an entry ({@code out:<id>}, label {@code label}, in
     * {@code m}'s unit), or for a state handle a two-position selector ({@code out0:<id>}, {@code out1:<id>}; a press sends its
     * position); then, while a hand value is held, Release ({@code release:<id>}) on its own row. {@code text} gives a key's
     * English line.
     */
    public static List<Column.Row> manual(String id, Manual m, String label, java.util.function.Function<String, String> text) {
        var rows = new ArrayList<Column.Row>();
        if (m.positions() != null) {
            String hint = text.apply("control.dcs.output.position.hint");
            rows.add(new Column.Selector(label,
                    new Column.Button("out0:" + id, m.positions().get(0), m.position() != 0, hint, m.position() == 0),
                    new Column.Button("out1:" + id, m.positions().get(1), m.position() == 0, hint, m.position() != 0)));
        } else rows.add(new Column.Field("out:" + id, label, m.unit(), text.apply("control.dcs.output.entry.hint")));
        if (m.held())
            rows.add(new Column.Buttons(List.of(new Column.Button("release:" + id, text.apply("control.release"), true, text.apply("control.release.hint")))));
        return rows;
    }

    /** The two positions' words of a state handle of kind {@code kind} (by name), or null for a handle that takes a number. */
    public static @org.jetbrains.annotations.Nullable List<String> positions(String kind, java.util.function.Function<String, String> text) {
        return switch (kind) {
            case "VALVE_SWITCH" -> List.of(text.apply("control.position.closed"), text.apply("control.position.open"));
            case "DIVERTER_OUTLET" -> List.of(text.apply("control.position.straight"), text.apply("control.position.side"));
            case "DRIVE_RUN", "GENERATOR_RUN", "MOVER_RUN", "ADSORBER_RUN" -> List.of(text.apply("control.position.stop"), text.apply("control.position.run"));
            default -> null;
        };
    }

    public static List<Column.Row> navigation(
            int page, int pages, String key, BiFunction<String, Object[], String> text) {
        return navigation(page, page, pages, key, text);
    }

    public static List<Column.Row> navigation(
            int page, int requested, int pages, String key, BiFunction<String, Object[], String> text) {
        if (pages <= 1) return List.of();
        int pendingPage = Math.clamp(requested, 0, pages - 1);
        return List.of(
                new Column.Line((page + 1) + " / " + pages, Palette.TEXT),
                new Column.Buttons(
                        List.of(
                                new Column.Button(
                                        key + ":prev",
                                        text.apply("control.previous", new Object[0]),
                                        pendingPage > 0,
                                        null,
                                        false,
                                        false),
                                new Column.Button(
                                        key + ":next",
                                        text.apply("control.next", new Object[0]),
                                        pendingPage + 1 < pages,
                                        null,
                                        false,
                                        false))));
    }

    private static Column.Button button(String key, String label, boolean selected) {
        return new Column.Button(key, label, true, null, selected, false);
    }

    public static List<Column.Row> controllers(
            List<Choice> choices, BiFunction<String, Object[], String> text) {
        var rows = new ArrayList<Column.Row>();
        for (var choice : choices)
            rows.add(
                    new Column.Choice(
                            choice.label(), choice.hint(), choice.selected(), choice.key()));
        if (rows.isEmpty())
            rows.add(
                    new Column.Paragraph(
                            text.apply("control.no_controllers", new Object[0]), Palette.TEXT));
        return List.of(
                new Column.Group(text.apply("control.controllers", new Object[0]), null, rows));
    }

    /**
     * A raised alarm as the panel lists it: the equipment channel's label and the alarm's status word; a program alarm's (brief
     * 15) {@code text} in place of the word; whether it is acknowledged.
     */
    public record Alarm(String label, String alarm, String hint, @org.jetbrains.annotations.Nullable String text, boolean acknowledged) {
        public Alarm(String label, String alarm, String hint) {
            this(label, alarm, hint, null, false);
        }
    }

    /**
     * The alarms group (batch 2026-11-09-furnace-fuel-power): each raised alarm of the equipment on the panel's data bus, and
     * (brief 15) of the box's own program, red while not acknowledged, else in the warning tone, its place on hover; "No alarms"
     * when none. The group's texts follow the plant, so it is a column's last group.
     */
    public static List<Column.Row> alarms(List<Alarm> alarms, BiFunction<String, Object[], String> text) {
        var rows = new ArrayList<Column.Row>();
        for (var a : alarms)
            rows.add(new Column.Paragraph(text.apply("control.alarm_line", new Object[] {a.label(),
                    a.text() != null ? a.text() : text.apply("control.alarm." + a.alarm().toLowerCase(java.util.Locale.ROOT), new Object[0])}),
                    a.acknowledged() ? Palette.WARN : Palette.RED, a.hint()));
        if (rows.isEmpty()) rows.add(new Column.Paragraph(text.apply("control.no_alarms", new Object[0]), Palette.TEXT));
        return List.of(new Column.Group(text.apply("control.alarms", new Object[0]), null, rows));
    }

    public static List<Column.Row> choices(
            String title, List<Choice> choices, BiFunction<String, Object[], String> text) {
        var rows = new ArrayList<Column.Row>();
        for (var choice : choices)
            rows.add(
                    new Column.Choice(
                            choice.label(), choice.hint(), choice.selected(), choice.key()));
        if (rows.isEmpty())
            rows.add(
                    new Column.Paragraph(
                            text.apply("control.no_devices", new Object[0]), Palette.TEXT));
        rows.add(
                new Column.Buttons(
                        List.of(button("back", text.apply("control.back", new Object[0]), false))));
        return List.of(new Column.Group(title, null, rows));
    }

    public static List<Column.Row> loop(View v, BiFunction<String, Object[], String> text) {
        return loop(v, null, text);
    }

    public static List<Column.Row> loop(
            View v, String sensorHint, BiFunction<String, Object[], String> text) {
        return loop(v, sensorHint, true, text);
    }

    public static List<Column.Row> loop(
            View v, String sensorHint, boolean canEdit, BiFunction<String, Object[], String> text) {
        return loop(v, sensorHint, canEdit, null, null, text);
    }

    /**
     * The loop's page; in Hand (brief 15), for an editor with {@code manual} (null: no handle known), the Output group holds
     * {@link #manual} for controller {@code id}. The switch reads Hand and Auto (its keys stay {@code off} and {@code on}).
     */
    public static List<Column.Row> loop(
            View v, String sensorHint, boolean canEdit, @org.jetbrains.annotations.Nullable String id, @org.jetbrains.annotations.Nullable Manual manual,
            BiFunction<String, Object[], String> text) {
        java.util.function.Function<String, String> t =
                k -> text.apply("control." + k, new Object[0]);
        var input = new ArrayList<Column.Row>();
        input.add(new Column.Buttons(List.of(button("input", t.apply("choose_input"), false))));
        input.add(new Column.Paragraph(v.input(), Palette.TEXT, sensorHint));
        input.add(
                new Column.Reading(
                        "pv",
                        t.apply("reading"),
                        v.value(),
                        v.secondary() ? v.secondUnit() : v.unit(),
                        sensorHint));
        if (!v.secondUnit().isEmpty())
            input.add(
                    new Column.Buttons(
                            List.of(
                                    new Column.Button(
                                            "primary", v.unit(), true, null, !v.secondary(), true),
                                    new Column.Button(
                                            "secondary",
                                            v.secondUnit(),
                                            true,
                                            null,
                                            v.secondary(),
                                            true))));
        var settings =
                new Column.Group(
                        t.apply("settings"),
                        null,
                        List.of(
                                new Column.Line(t.apply("name"), Palette.TEXT),
                                new Column.Wide("name", t.apply("name")),
                                new Column.Selector(t.apply("settings"),
                                        new Column.Button("off", t.apply("dcs.hand"), canEdit && v.enabled(), t.apply("dcs.hand.hint"), !v.enabled()),
                                        new Column.Button("on", t.apply("dcs.auto"), canEdit && !v.enabled(), t.apply("dcs.auto.hint"), v.enabled())),
                                new Column.Field(
                                        "target",
                                        t.apply("target"),
                                        v.secondary() ? v.secondUnit() : v.unit(),
                                        v.variable() == Variable.LEVEL
                                                ? t.apply("level_target_hint")
                                                : null)));
        var outputRows = new ArrayList<Column.Row>(List.of(
                new Column.Buttons(List.of(button("output", t.apply("choose_output"), false))),
                new Column.Paragraph(v.output(), Palette.TEXT)));
        if (canEdit && !v.enabled() && manual != null && id != null)
            outputRows.addAll(manual(id, manual, t.apply("dcs.output"), k -> text.apply(k, new Object[0])));
        var output = new Column.Group(t.apply("output"), null, outputRows);
        var rows =
                new ArrayList<Column.Row>(
                        List.of(
                                settings,
                                new Column.Group(t.apply("input"), sensorHint, input),
                                output));
        if (v.variable() == Variable.LEVEL || v.variable() == Variable.PRESSURE)
            rows.add(
                    new Column.Group(
                            t.apply("action"),
                            t.apply("valve_location_hint"),
                            List.of(
                                    new Column.Buttons(
                                            List.of(
                                                    button("inlet", t.apply("inlet"), !v.outlet()),
                                                    button(
                                                            "outlet",
                                                            t.apply("outlet"),
                                                            v.outlet()))),
                                    new Column.Paragraph(
                                            t.apply(
                                                    v.variable() == Variable.LEVEL
                                                            ? (v.outlet()
                                                                    ? "level_outlet"
                                                                    : "level_inlet")
                                                            : v.outlet() ? "pressure_outlet" : "pressure_inlet"),
                                            Palette.TEXT))));
        var status = new ArrayList<Column.Row>(List.of(new Column.Paragraph(v.status(), Palette.TEXT)));
        // The engine's word for it (ProgramRun.TOO_MANY_BOUNDARIES), said in full.
        if (v.status().contains("TOO MANY UNIT BOUNDARIES")) status.add(new Column.Paragraph(t.apply("too_many_boundaries"), Palette.TEXT));
        else if (v.across()) status.add(new Column.Paragraph(t.apply("across_check_valve"), Palette.TEXT));
        if (v.lacking()) status.add(new Column.Paragraph(t.apply("passes_less"), Palette.TEXT));
        rows.add(new Column.Group(t.apply("status"), null, status));
        return List.copyOf(rows);
    }
}
