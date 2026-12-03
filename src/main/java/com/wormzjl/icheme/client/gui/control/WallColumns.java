package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.DcsColumns;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.runtime.control.WallFacts;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A display wall's own page, the console screen's Wall tab (control system brief 20, section 4.5), no Minecraft class: its status
 * line, the glass where the screen draws the wall as it shows now, and the groups Layout, Readings, Title and Sheet view. An
 * editor's keys: {@code wall:layout:<ordinal>}, {@code wall:reading:<index>} (a chosen reading's line: the one Remove, Up and
 * Down take), {@code wall:add}, {@code wall:remove}, {@code wall:up}, {@code wall:down}, the entry {@code wall:title},
 * {@code wall:view:fit} and {@code wall:view:framed}. A reader sees the same groups with no keys.
 */
public final class WallColumns {
    private WallColumns() {}

    /** The layouts' text keys, in the order of {@link WallFacts.Layout}. */
    public static final List<String> LAYOUTS = List.of("sheet_readings", "sheet_callouts", "panes");

    /** A chosen reading as the page lists it: its tag ID, name and value with its unit, in the client's units. */
    public record Reading(String id, String name, String value) {
        public Reading {
            Objects.requireNonNull(id);
            Objects.requireNonNull(name);
            Objects.requireNonNull(value);
        }
    }

    /**
     * The page's state: whether the player may edit; the layout, readings, title and sheet view as the draft holds them; the
     * reading line pressed last (−1: none); the status line and its tone; the wall's size in panels.
     */
    public record Page(boolean editor, WallFacts.Layout layout, List<Reading> readings, int selected, String title, boolean framed,
                       String status, int tone, int cols, int rows) {
        public Page {
            Objects.requireNonNull(layout);
            readings = List.copyOf(readings);
            Objects.requireNonNull(title);
            Objects.requireNonNull(status);
        }
    }

    /** The glass's height for the wall's picture in a page {@code width} wide and {@code height} high: its share of the width, at most half the height. */
    public static int glassHeight(Page p, int width, int height) {
        double scale = scale(p.cols(), p.rows(), width - 8, Math.max(48, height / 2));
        return (int) Math.ceil(p.rows() * WallPainter.CELL * scale) + 5;
    }

    /** The scale that fits a wall of {@code cols} by {@code rows} panels in {@code w} by {@code h} px, never over 1. */
    public static double scale(int cols, int rows, int w, int h) {
        return Math.min(1, Math.min((double) w / (cols * WallPainter.CELL), (double) h / (rows * WallPainter.CELL)));
    }

    /** The page's rows, {@code width} wide, in a page {@code height} high. */
    public static List<Column.Row> rows(Page p, int width, int height, Measure m, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Paragraph(p.status(), p.tone(), null));
        rows.add(new Column.Gap(glassHeight(p, width, height)));
        int inner = width - 2 * Column.INSET;

        var layout = new ArrayList<Column.Row>();
        if (p.editor()) {
            var keys = new ArrayList<Column.Button>();
            for (var l : WallFacts.Layout.values()) {
                String name = LAYOUTS.get(l.ordinal());
                keys.add(new Column.Button("wall:layout:" + l.ordinal(), t.get("control.wall.layout." + name), true,
                        t.get("control.wall.layout." + name + ".hint"), l == p.layout()));
            }
            layout.addAll(DcsColumns.keyRows(keys, inner, m));
        } else layout.add(new Column.Line(t.get("control.wall.layout." + LAYOUTS.get(p.layout().ordinal())), Palette.TEXT));
        rows.add(new Column.Group(t.get("control.wall.layout"), t.get("control.wall.layout.group.hint"), layout));

        var readings = new ArrayList<Column.Row>();
        if (p.readings().isEmpty())
            readings.add(new Column.Paragraph(t.get(p.editor() ? "control.wall.readings.none.editor" : "control.wall.readings.none"), Palette.MUTED));
        for (int i = 0; i < p.readings().size(); i++) {
            var r = p.readings().get(i);
            String line = (r.id() + "  " + r.name() + "  " + r.value()).strip();
            if (p.editor()) readings.add(new Column.Choice(line, t.get("control.wall.reading.hint"), i == p.selected(), "wall:reading:" + i));
            else readings.add(new Column.Line(line, Palette.TEXT));
        }
        if (p.editor()) {
            boolean full = p.readings().size() >= WallFacts.READINGS, chosen = p.selected() >= 0 && p.selected() < p.readings().size();
            var keys = new ArrayList<Column.Button>();
            keys.add(new Column.Button("wall:add", t.get("control.dcs.trends.add"), !full,
                    t.get(full ? "control.wall.add.full" : "control.wall.add.hint", WallFacts.READINGS)));
            keys.add(new Column.Button("wall:remove", t.get("control.dcs.trends.remove"), chosen,
                    t.get(chosen ? "control.wall.remove.hint" : "control.wall.reading.none_pressed")));
            keys.add(new Column.Button("wall:up", t.get("control.wall.up"), chosen && p.selected() > 0,
                    t.get(chosen ? "control.wall.up.hint" : "control.wall.reading.none_pressed")));
            keys.add(new Column.Button("wall:down", t.get("control.wall.down"), chosen && p.selected() + 1 < p.readings().size(),
                    t.get(chosen ? "control.wall.down.hint" : "control.wall.reading.none_pressed")));
            readings.addAll(DcsColumns.keyRows(keys, inner, m));
        }
        rows.add(new Column.Group(t.get("control.wall.readings"), t.get("control.wall.readings.group.hint", WallFacts.READINGS), readings));

        rows.add(new Column.Group(t.get("control.wall.title"), t.get("control.wall.title.group.hint", WallFacts.TITLE),
                List.of(p.editor() ? new Column.Wide("wall:title", t.get("control.wall.title.hint", WallFacts.TITLE))
                        : new Column.Line(p.title().isEmpty() ? t.get("control.wall.title.none") : p.title(), Palette.TEXT))));

        var view = new ArrayList<Column.Row>();
        if (p.editor()) {
            view.addAll(DcsColumns.keyRows(List.of(
                    new Column.Button("wall:view:fit", t.get("control.wall.view.fit"), true, t.get("control.wall.view.fit.hint"), !p.framed()),
                    new Column.Button("wall:view:framed", t.get("control.wall.view.framed"), true, t.get("control.wall.view.framed.hint"), p.framed())), inner, m));
            if (p.framed()) view.add(new Column.Paragraph(t.get("control.wall.view.drag"), Palette.MUTED));
        } else view.add(new Column.Line(t.get(p.framed() ? "control.wall.view.framed" : "control.wall.view.fit"), Palette.TEXT));
        rows.add(new Column.Group(t.get("control.wall.view"), t.get("control.wall.view.group.hint"), view));
        return List.copyOf(rows);
    }

    /**
     * The page's reading picker: the line "Press a reading to show it on the wall", the Back key ({@code trends:back}), then the
     * Tags page's rows as the Tags tab builds them; a press on a table row adds that reading.
     */
    public static List<Column.Row> picker(DcsColumns.Tags page, DcsColumns.Table table, int width, Measure m, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Paragraph(t.get("control.wall.pick"), Palette.TEXT, null));
        rows.add(new Column.Buttons(List.of(new Column.Button("trends:back", t.get("control.back"), true, t.get("control.wall.back.hint")))));
        rows.addAll(DcsColumns.tags(page, table, width, m, t));
        return List.copyOf(rows);
    }

    /** The page's status: pending, the answer to the last refused edit, else what the wall is. */
    public static String status(boolean pending, String reply, int cols, int rows, HeatControlColumn.Texts t) {
        if (pending) return t.get("control.pending");
        if (!reply.isBlank()) return reply;
        return t.get("control.wall.status", cols, rows);
    }

    /** The status line's tone: amber while pending or after a refusal, else muted. */
    public static int tone(boolean pending, String reply) {
        return pending || !reply.isBlank() ? Palette.WARN : Palette.MUTED;
    }

    /** The glass's gap among the page's rows: the first gap. */
    public static Column.@org.jetbrains.annotations.Nullable Placed glass(Column column) {
        for (var p : column.rows()) if (p.row() instanceof Column.Gap) return p;
        return null;
    }

}
