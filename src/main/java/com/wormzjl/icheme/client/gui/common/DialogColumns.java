package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.world.item.PipelineToolMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/**
 * The small dialogs on the GUI kit (batch 2026-10-28-gui-toolkit, GUI_REVIEW.md order 2, GUI_TOOLKIT_PLAN.md section
 * 15): the gauge's, the pipeline tools' and the vessel datasheet's door columns, and the datasheet's glass. Each dialog is
 * a panel door: its title at (10, 10), its column from {@link #TOP}, its push buttons on the footer. The rows with widgets
 * come first and a warning line last, so the widgets keep their places while the player types. Texts are keys under
 * {@code gui.icheme.}. No Minecraft classes.
 */
public final class DialogColumns {
    private DialogColumns() {
    }

    /** The column's top, the room the footer takes under the column (the push buttons at height - 27), and the glass's line pitch. */
    public static final int TOP = 28, FOOTER = 35, PITCH = 11;

    /** The footer's push buttons: two or more share the width from 10 to width - 10, 4 px apart; one (Done) is 80 px at the right; none, none. */
    public static List<Rect> footer(int width, int height, int count) {
        if (count == 0) return List.of();
        if (count == 1) return List.of(new Rect(width - 90, height - 27, 80, 18));
        int w = (width - 20 - 4 * (count - 1)) / count;
        var out = new ArrayList<Rect>();
        for (int i = 0; i < count; i++) out.add(new Rect(10 + i * (w + 4), height - 27, w, 18));
        return List.copyOf(out);
    }

    /** A selector's position: latched where it stands, else a key that moves it there. */
    private static Column.Button position(String key, String text, boolean current, @Nullable String hint) {
        return new Column.Button(key, text, !current, hint, current);
    }

    // ---- The gauge ----

    /** A gauge: whether it reads pressure; its kind's unit symbols and the shown one's index; gauge or absolute; whether the drafts form a range. */
    public record Gauge(boolean pressure, List<String> units, int unit, boolean relative, boolean valid) {
        public Gauge {
            units = List.copyOf(units);
            if (unit < 0 || unit >= units.size()) throw new IllegalArgumentException("No unit " + unit);
        }
    }

    /**
     * The gauge's settings: the Range (its minimum and maximum in the dial's unit, the unit's selector), a pressure
     * gauge's Reading (gauge or absolute), then the warning while the drafts form no range. Keys: the fields
     * {@code minimum} and {@code maximum}; the buttons {@code unit:<index>}, {@code reading:gauge} and
     * {@code reading:absolute}.
     */
    public static List<Column.Row> gauge(Gauge in, HeatControlColumn.Texts t) {
        String unit = in.units().get(in.unit());
        var units = new ArrayList<Column.Button>();
        for (int i = 0; i < in.units().size(); i++) units.add(position("unit:" + i, in.units().get(i), i == in.unit(), null));
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Group(t.get("gauge.range"), t.get("gauge.range.hint"), List.of(
                new Column.Field("minimum", t.get("gauge.minimum"), unit, null),
                new Column.Field("maximum", t.get("gauge.maximum"), unit, null),
                new Column.Buttons(units))));
        if (in.pressure())
            rows.add(new Column.Group(t.get("gauge.reading"), t.get("gauge.reading.hint"), List.of(new Column.Buttons(List.of(
                    position("reading:gauge", t.get("gauge.relative"), in.relative(), null),
                    position("reading:absolute", t.get("gauge.absolute"), !in.relative(), null))))));
        if (!in.valid()) rows.add(new Column.Line(t.get("gauge.invalid"), Palette.WARN));
        return rows;
    }

    // ---- The pipeline tools ----

    /** The current settings page and its draft state. */
    public record PipelineTool(PipelineToolMode mode, int channel, boolean bare, boolean valid, boolean snapToPipeRack) {
        public PipelineTool(PipelineToolMode mode, int channel, boolean bare, boolean valid) {
            this(mode, channel, bare, valid, true);
        }
    }

    /** The palette's rows under the channel selector, and a swatch's height and the gap between two (PaintSwatch). */
    public static final int SWATCH_ROWS = 2, SWATCH = 16, SWATCH_GAP = 4;

    /**
     * The Piping Multitool's line and editing modes. Pipe and Resize use the bore. Pipe and Paint use the channel
     * selector, palette, custom colour and bare steel. The bore warning comes after the widgets.
     */
    public static List<Column.Row> pipelineTool(PipelineTool in, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Buttons(List.of(mode(PipelineToolMode.PIPE, in.mode(), t), mode(PipelineToolMode.DATA, in.mode(), t),
                mode(PipelineToolMode.POWER, in.mode(), t))));
        rows.add(new Column.Buttons(List.of(mode(PipelineToolMode.RESIZE, in.mode(), t), mode(PipelineToolMode.PAINT, in.mode(), t))));
        if (in.mode().usesBore()) rows.add(new Column.Group(t.get("pipeline_tool.size"), null,
                List.of(new Column.Field("bore", t.get("pipeline_tool.bore"), "m", t.get("pipeline_tool.bore.hint")))));
        if (in.mode() == PipelineToolMode.PIPE) {
            String label = t.get("pipeline_tool.snap"), hint = t.get("pipeline_tool.snap.hint");
            rows.add(new Column.Group(t.get("pipeline_tool.routing"), null, List.of(
                    new Column.Line(label, Palette.TEXT),
                    new Column.Selector(label,
                            position("snap:off", t.get("pipeline_tool.snap.off"), !in.snapToPipeRack(), hint),
                            position("snap:on", t.get("pipeline_tool.snap.on"), in.snapToPipeRack(), hint)))));
        }
        if (in.mode().usesPaint()) {
            String paint = in.mode() == PipelineToolMode.PIPE ? "pipeline_tool.paint" : "pipeline_tool.repaint";
            rows.add(new Column.Group(t.get("pipeline_tool.paint"), t.get(paint + ".hint"), List.of(
                    new Column.Buttons(List.of(
                            position("channel:0", t.get("pipeline_tool.paint.primary"), in.channel() == 0, t.get(paint + ".primary.hint")),
                            position("channel:1", t.get("pipeline_tool.paint.secondary"), in.channel() == 1, t.get(paint + ".secondary.hint")))),
                    new Column.Gap(SWATCH_ROWS * (SWATCH + SWATCH_GAP)),
                    new Column.Field("custom", t.get("pipeline_tool.paint.custom"), "RGB", t.get("pipeline_tool.paint.custom.hint")),
                    new Column.Buttons(List.of(position("bare", t.get("pipeline_tool.paint.bare"), in.bare(), t.get(paint + ".bare.hint")))))));
        }
        if (!in.valid() && in.mode().usesBore()) rows.add(new Column.Line(t.get("pipeline_tool.invalid"), Palette.WARN));
        return rows;
    }

    private static Column.Button mode(PipelineToolMode mode, PipelineToolMode current, HeatControlColumn.Texts t) {
        String suffix = mode.name().toLowerCase(Locale.ROOT), key = "pipeline_tool.mode." + suffix;
        return position("mode:" + suffix, t.get(key), mode == current, t.get(key + ".hint"));
    }

    /** The {@code count} swatches' places in the palette's gap of {@code column}, in {@link #SWATCH_ROWS} rows across its width; none without one. */
    public static List<Rect> palette(Column column, int count) {
        var gap = column.rows().stream().filter(p -> p.row() instanceof Column.Gap).findFirst();
        if (gap.isEmpty() || count == 0) return List.of();
        var r = gap.get().rect();
        int across = (count + SWATCH_ROWS - 1) / SWATCH_ROWS, pitch = (r.w() + SWATCH_GAP) / across;
        var out = new ArrayList<Rect>();
        for (int i = 0; i < count; i++) out.add(new Rect(r.x() + i % across * pitch, r.y() + i / across * (SWATCH + SWATCH_GAP), pitch - SWATCH_GAP, SWATCH));
        return List.copyOf(out);
    }

    // ---- The vessel datasheet ----

    /** A size: its key (its label's under {@code vessel.size.}), its value and unit as shown, and whether the player chose it (an LCD entry) or the shape gives it (an LED meter). */
    public record Size(String key, String value, String unit, boolean chosen) {
    }

    /**
     * The datasheet's material line (batch 2026-11-16-fouling-corrosion, WP3; shape fields 13): the structure's material of
     * construction and its corrosion allowance in mm, the wall its design adds for loss ({@code Metallurgy#allowance}).
     */
    public static String material(com.wormzjl.icheme.science.integrity.Metallurgy material, HeatControlColumn.Texts t) {
        return t.get("vessel.material", t.get("metallurgy." + material.name().toLowerCase(java.util.Locale.ROOT)), com.wormzjl.icheme.science.equipment.UnitDesign.number(material.allowance()));
    }

    /** The datasheet's demister line (batch 2026-11-17-three-phase-separator, shape fields 14): shown only for a drum that has one. */
    public static String demister(HeatControlColumn.Texts t) {
        return t.get("vessel.demister");
    }

    /** A nozzle: what it is for, the phase it draws first, the side it faces as seen from the vessel's front. */
    public record Nozzle(String role, String port, String side) {
    }

    /** A vessel's datasheet: its sizes; its notes, its kind first; a warning (cells other blocks hold) or null; its nozzles. */
    public record Sheet(List<Size> sizes, List<String> notes, @Nullable String warning, List<Nozzle> nozzles) {
        public Sheet {
            sizes = List.copyOf(sizes);
            notes = List.copyOf(notes);
            nozzles = List.copyOf(nozzles);
        }
    }

    /**
     * The datasheet's door: the Size group (the sizes the player chose as entries, the rest as meters), and for a unit
     * with moving parts their switch, Still or Running, for every unit of the client. Keys: the sizes' keys as fields
     * (shown, not edited), {@code motion:still} and {@code motion:running}.
     */
    public static List<Column.Row> vessel(List<Size> sizes, boolean moving, boolean running, HeatControlColumn.Texts t) {
        var size = new ArrayList<Column.Row>();
        for (var s : sizes) {
            String label = t.get("vessel.size." + s.key()), hint = t.get("vessel.size." + s.key() + ".hint");
            size.add(s.chosen() ? new Column.Field(s.key(), label, s.unit(), hint) : new Column.Reading(s.key(), label, s.value(), s.unit(), hint));
        }
        var rows = new ArrayList<Column.Row>();
        if (!size.isEmpty()) rows.add(new Column.Group(t.get("vessel.size"), null, size));
        if (moving) {
            String motion = t.get("vessel.motion"), hint = t.get("vessel.motion.hint");
            rows.add(new Column.Group(motion, hint, List.of(new Column.Selector(motion,
                    position("motion:still", t.get("vessel.motion.still"), !running, hint),
                    position("motion:running", t.get("vessel.motion.running"), running, hint)))));
        }
        return rows;
    }

    /**
     * A line on the glass: one cell (a note), two (a size: its label and value), or three (a nozzle: its role, port and
     * side); the nozzles' header ruled under. {@code entry} numbers the note, size or nozzle the line belongs to, so an
     * entry's wrapped lines share its band (-1 for the blank line and the header).
     */
    public record GlassLine(List<String> cells, int palette, boolean header, int entry) {
        public GlassLine {
            cells = List.copyOf(cells);
        }
    }

    /** The glass's lines, the nozzle table's port and side columns' widths, and whether the table stacks (each role on lines of its own). */
    public record Glass(List<GlassLine> lines, int port, int side, boolean stacked) {
        public Glass {
            lines = List.copyOf(lines);
        }

        public int height() {
            return lines.size() * PITCH + 4;
        }
    }

    /**
     * The band behind every second entry on the glass (owner: "different lines needs some distinguishing"; of three ways
     * rendered, "B: bands"): white at 11 %, so a wrapped line reads as its entry's, not as an entry of its own.
     */
    public static final int BAND = 0x1CFFFFFF;

    /** Whether {@code line} lies on a band: every second entry's lines, all of them. */
    public static boolean banded(GlassLine line) {
        return line.entry() % 2 == 1;
    }

    /**
     * The datasheet on the HMI glass, {@code width} wide: the warning; the sizes where the door does not show them
     * ({@code sizes}, a drum's tab on its tank screen); the notes wrapped, the kind's muted; then, after a blank line, the
     * nozzles under their header, in three columns.
     */
    public static Glass glass(Sheet sheet, boolean sizes, int width, Measure m, HeatControlColumn.Texts t) {
        var lines = new ArrayList<GlassLine>();
        int entry = 0;
        // The warning first, where it shows unscrolled.
        if (sheet.warning() != null) note(lines, sheet.warning(), Palette.WARN, entry++, width - 6, m);
        if (sizes)
            for (var s : sheet.sizes())
                lines.add(new GlassLine(List.of(t.get("vessel.size." + s.key()), s.value() + " " + s.unit()), Palette.TEXT, false, entry++));
        for (int i = 0; i < sheet.notes().size(); i++) note(lines, sheet.notes().get(i), i == 0 ? Palette.MUTED : Palette.TEXT, entry++, width - 6, m);
        if (sheet.nozzles().isEmpty()) return new Glass(lines, 0, 0, false);
        // A blank line, then the table.
        if (!lines.isEmpty()) lines.add(new GlassLine(List.of(""), Palette.TEXT, false, -1));
        var header = List.of(t.get("vessel.nozzles.name"), t.get("vessel.nozzles.port"), t.get("vessel.nozzles.side"));
        return table(lines, header, sheet.nozzles().stream().map(n -> List.of(n.role(), n.port(), n.side())).toList(), entry, width, m);
    }

    /**
     * A table of three columns on the glass, {@code width} wide, under its header (a name, then two values right-aligned):
     * a vessel's contents (batch 2026-11-16-solute-reaction-system, WP9 P2), each row an entry from 0, banded as the
     * datasheet's nozzles. {@code last}, where not null, is a muted note after the rows.
     */
    public static Glass table(List<String> header, List<List<String>> rows, @Nullable String last, int width, Measure m) {
        var glass = table(new ArrayList<>(), header, rows, 0, width, m);
        if (last == null) return glass;
        var lines = new ArrayList<>(glass.lines());
        note(lines, last, Palette.MUTED, -1, width - 6, m);
        return new Glass(lines, glass.port(), glass.side(), glass.stacked());
    }

    private static Glass table(List<GlassLine> lines, List<String> header, List<List<String>> rows, int entry, int width, Measure m) {
        int port = m.width(header.get(1)), side = m.width(header.get(2));
        for (var r : rows) {
            port = Math.max(port, m.width(r.get(1)));
            side = Math.max(side, m.width(r.get(2)));
        }
        port += 8;
        side += 4;
        // A name wraps in its column, its two values on its first line: no name is cut. Where a name's word is wider
        // than its column, the table stacks: each name across the glass, its values on the line under it.
        int name = width - 10 - port - side;
        boolean stacked = rows.stream().flatMap(r -> java.util.Arrays.stream(r.getFirst().split(" "))).anyMatch(word -> m.width(word) > name);
        lines.add(new GlassLine(header, Palette.MUTED, true, -1));
        for (var r : rows) {
            var wrapped = m.wrap(r.getFirst(), stacked ? width - 6 : name);
            for (int i = 0; i < wrapped.size(); i++)
                lines.add(new GlassLine(i == 0 && !stacked ? List.of(wrapped.get(i), r.get(1), r.get(2)) : List.of(wrapped.get(i), "", ""), Palette.TEXT, false, entry));
            if (stacked) lines.add(new GlassLine(List.of("", r.get(1), r.get(2)), Palette.TEXT, false, entry));
            entry++;
        }
        return new Glass(lines, port, side, stacked);
    }

    private static void note(List<GlassLine> lines, String text, int palette, int entry, int width, Measure m) {
        for (var line : m.wrap(text, width)) lines.add(new GlassLine(List.of(line), palette, false, entry));
    }

    /**
     * Draws {@code glass} in {@code box} ({@link #glass}'s width wide), moved up by {@code offset}, in the screens'
     * palette: every second entry on its {@link #BAND}; a size's value and a nozzle's port and side right-aligned in the
     * accent tone. The caller clips to {@code box}.
     */
    public static void draw(Canvas c, Glass glass, Rect box, int offset) {
        var m = c.measure();
        int y = box.y() + 2 - offset, right = box.right() - 3;
        for (var line : glass.lines()) {
            if (y + PITCH > box.y() && y < box.bottom()) {
                if (banded(line)) c.fill(box.x(), y - 1, box.right(), y + PITCH - 1, BAND);
                var cells = line.cells();
                int colour = line.palette();
                switch (cells.size()) {
                    case 1 -> c.text(cells.getFirst(), box.x() + 3, y, colour);
                    case 2 -> {
                        c.text(m.cut(cells.get(0), box.w() - 9 - m.width(cells.get(1))), box.x() + 3, y, Palette.MUTED);
                        c.text(cells.get(1), right - m.width(cells.get(1)), y, Palette.ACCENT);
                    }
                    default -> {
                        int sideX = right - glass.side(), portX = sideX - glass.port();
                        c.text(cells.get(0), box.x() + 3, y, colour);
                        int tone = line.header() ? colour : Palette.ACCENT;
                        c.text(cells.get(1), portX + glass.port() - 4 - m.width(cells.get(1)), y, tone);
                        c.text(cells.get(2), right - m.width(cells.get(2)), y, tone);
                        if (line.header()) c.hLine(box.x() + 2, box.right() - 2, y + 10, Palette.LINE);
                    }
                }
            }
            y += PITCH;
        }
    }
}
