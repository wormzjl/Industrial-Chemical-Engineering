package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.runtime.instrument.CompositionCard;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;

/**
 * A composition sensor's page, the Analyser tab of its host's screen (batch 2026-12-01-control-system, brief 12; sheet
 * 14), with no Minecraft class: the door's four channel groups and the card's table on the glass, with its hit test. The
 * screen, the gates and the render tool place the same rows. Keys under {@code gui.icheme.} + {@link #KEY}.
 */
public final class AnalyserColumns {
    private AnalyserColumns() {
    }

    public static final String KEY = "fluid.analyser.";

    /** The door's and the glass's places under the tabs and the status: the door at the left, as wide as an Overview's readings. */
    public record Layout(Rect door, Rect glass) {
    }

    private static final int EDGE = 8, GAP = 5, DOOR = VesselOverview.READINGS_WIDTH, COMPACT_DOOR = 124, WIDE = VesselOverview.PANES + VesselOverview.FIGURE_WIDTH;

    /** The page's places in a screen {@code width} by {@code height}: the Overview's body, its readings' width at the left. */
    public static Layout layout(int width, int height) {
        int top = VesselOverview.BODY_TOP, bottom = Math.max(top, height - 51);
        int door = width < WIDE ? COMPACT_DOOR : DOOR + Math.min(16, Math.max(0, width - 464) / 8);
        var d = new Rect(EDGE, top, door, bottom - top);
        return new Layout(d, new Rect(d.right() + GAP, top, Math.max(0, width - d.right() - GAP - EDGE), bottom - top));
    }

    /** A cell of the card a channel can take: a compound in a phase, a phase's share of all, the water cut; the basis is the display keys'. */
    public record Pick(Sensor.Subject subject, Sensor.Phase phase, String compound) {
        public Sensor.Channel channel(Sensor.Basis basis) {
            return new Sensor.Channel(subject, phase, basis, compound);
        }

        public static Pick of(Sensor.Channel c) {
            return new Pick(c.subject(), c.phase(), c.compound());
        }
    }

    /**
     * What the door shows: the host's composition sensors by ID ({@code ids}, a chooser where there are two) and the one
     * shown ({@code sensor}); the draft's four slots ({@code draft}, null for not set); each slot's reading as a fraction
     * (null where it has none: not set, not applied yet, or unavailable); per slot who reads its applied channel's tag
     * ({@code readBy}) and the consoles that plot it ({@code plottedOn}); the selected cell and the display keys' basis;
     * whether this client edits and whether an edit is waiting for its reply.
     */
    public record Door(List<String> ids, int sensor, List<Sensor.Channel> draft, List<Double> reads, List<List<String>> readBy,
                       List<List<String>> plottedOn, @Nullable Pick selected, Sensor.Basis basis, boolean editor, boolean pending) {
        public Door {
            ids = List.copyOf(ids);
            draft = java.util.Collections.unmodifiableList(new ArrayList<>(draft));
            reads = java.util.Collections.unmodifiableList(new ArrayList<>(reads));
            readBy = readBy.stream().map(List::copyOf).toList();
            plottedOn = plottedOn.stream().map(List::copyOf).toList();
            if (draft.size() != Sensor.CHANNELS || reads.size() != Sensor.CHANNELS || readBy.size() != Sensor.CHANNELS || plottedOn.size() != Sensor.CHANNELS)
                throw new IllegalArgumentException("A channel slot missing");
        }
    }

    /** The door's rows: the sensor chooser where the host has two, then Channel 1 to 4, each its words, its meter and, for an editor, Use selected and Clear. */
    public static List<Column.Row> rows(Door in, Function<String, String> names, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        if (in.ids().size() > 1) {
            var keys = new ArrayList<Column.Button>();
            for (int i = 0; i < in.ids().size(); i++)
                keys.add(new Column.Button("sensor:" + i, in.ids().get(i), i != in.sensor(), t.get(KEY + "sensor.hint"), i == in.sensor()));
            rows.add(new Column.Group(t.get(KEY + "sensor"), null, List.of(new Column.Buttons(keys))));
        }
        for (int i = 0; i < Sensor.CHANNELS; i++) {
            var channel = in.draft().get(i);
            var group = new ArrayList<Column.Row>();
            group.add(new Column.Paragraph(channel == null ? t.get(KEY + "not_set") : words(channel, names, t), channel == null ? Palette.MUTED : Palette.TEXT));
            var reads = reading(in.reads().get(i));
            group.add(new Column.Reading("reads:" + i, t.get(KEY + "reads"), reads[0], reads[1], t.get(KEY + "reads.hint")));
            if (in.editor()) {
                var picked = in.selected() == null ? null : in.selected().channel(in.basis());
                boolean use = picked != null && !in.draft().contains(picked);
                String warning = warning(in.readBy().get(i), in.plottedOn().get(i), t);
                String useHint = t.get(KEY + (in.selected() == null ? "use.none" : !use ? "use.exists" : "use.hint"))
                        + (warning == null ? "" : "\n" + warning);
                String clearHint = t.get(KEY + "clear.hint") + (warning == null ? "" : "\n" + warning);
                group.add(new Column.Buttons(List.of(new Column.Button("use:" + i, t.get(KEY + "use"), use, useHint),
                        new Column.Button("clear:" + i, t.get(KEY + "clear"), channel != null, clearHint))));
            }
            rows.add(new Column.Group(t.get(KEY + "channel", i + 1), null, group));
        }
        return rows;
    }

    /**
     * The warning an edited channel's slot gives (brief 12, section 5): its applied channel is a tag its readers read and
     * its consoles plot; a changed channel is a new tag, so they lose it. Null where nothing reads it.
     */
    public static @Nullable String warning(List<String> readBy, List<String> plottedOn, HeatControlColumn.Texts t) {
        if (readBy.isEmpty() && plottedOn.isEmpty()) return null;
        var parts = new ArrayList<String>();
        if (!readBy.isEmpty()) parts.add(t.get(KEY + "read_by", String.join(", ", readBy)));
        if (!plottedOn.isEmpty()) parts.add(t.get(KEY + "plotted_on", String.join(", ", plottedOn)));
        parts.add(t.get(KEY + "new_tag"));
        return String.join("\n", parts);
    }

    /** A channel in words, a capital first: "Toluene in the oil, by volume", "Gas share of all, by mass", "Water cut, by volume". */
    public static String words(Sensor.Channel c, Function<String, String> names, HeatControlColumn.Texts t) {
        String basis = t.get(KEY + "basis." + c.basis().name().toLowerCase(Locale.ROOT));
        String words = switch (c.subject()) {
            case COMPOUND -> t.get(KEY + "words.compound", names.apply(c.compound()), t.get(KEY + "in." + c.phase().name().toLowerCase(Locale.ROOT)), basis);
            case PHASE -> t.get(KEY + "words.share", t.get(KEY + "phase." + c.phase().name().toLowerCase(Locale.ROOT)), basis);
            case WATER_CUT -> t.get(KEY + "words.cut", basis);
        };
        return words.isEmpty() ? words : Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    /** A fraction as the page writes it, value and unit: per cent, ppm below 0.1 %; "—" with no unit where there is none. */
    public static String[] reading(@Nullable Double fraction) {
        if (fraction == null || !Double.isFinite(fraction)) return new String[]{"—", ""};
        double percent = fraction * 100;
        long ppm = Math.round(fraction * 1e6);
        if (percent != 0 && Math.abs(ppm) < 1000) return new String[]{Long.toString(ppm), "ppm"};
        return new String[]{String.format(Locale.ROOT, Math.abs(percent) >= 1 || percent == 0 ? "%.1f" : "%.2f", percent), "%"};
    }

    /** A cell's text on the glass: the number, its unit only where it is ppm. */
    public static String cell(@Nullable Double fraction) {
        var r = reading(fraction);
        return r[1].equals("ppm") ? r[0] + " ppm" : r[0];
    }

    /** The status line: "AT-0003 on the sample tap. 3 of 4 channels set.", with a pending edit's words. */
    public static String status(String id, String mount, int set, boolean pending, HeatControlColumn.Texts t) {
        String where = t.get(KEY + (mount.equals(Sensor.SAMPLE_TAP) ? "mount.sample_tap" : "mount.pipe"));
        String line = t.get(KEY + "status", id.isEmpty() ? t.get(KEY + "no_id") : id, where, set, Sensor.CHANNELS);
        return pending ? line + " " + t.get(KEY + "pending") : line;
    }

    // ---- the glass ----

    /** The card's table on the glass and its columns: each phase column's right edge, from the table's left. */
    public record Card(DcsColumns.Table table, int[] rights, int column, List<Integer> firsts) {
    }

    /** The phases' column width: the widest cell a column can hold ("100.0", "999 ppm") and its header. */
    private static int number(Measure m, HeatControlColumn.Texts t) {
        int w = Math.max(m.width("100.0"), m.width("999 ppm"));
        for (var p : CompositionCard.PHASES) w = Math.max(w, m.width(t.get(KEY + "column." + p.name().toLowerCase(Locale.ROOT))));
        return w;
    }

    /**
     * The card's table, {@code width} wide, in basis {@code basis}: the header Compound, Oil, Water, Gas, ruled under; a
     * compound a row (its name wrapped in its column, its cells on its first line, right-aligned); "Share of all"; "Water
     * cut" under the Water column; then the basis's note (by volume: at the tap's conditions). A pipe without flow has NO
     * FLOW above the header, where it shows before any scroll. Where a name's word is wider than its column the name stands on its own line across the glass and its cells
     * on the next. Entries: compounds 0 to n-1, the shares n, the water cut n+1. No text is cut.
     */
    public static Card card(@Nullable CompositionCard card, Sensor.Basis basis, Function<String, String> names, int width, Measure m,
                            HeatControlColumn.Texts t) {
        int left = 3, right = width - 3, space = 8, num = number(m, t);
        int[] rights = new int[3];
        for (int p = 2; p >= 0; p--) rights[p] = (p == 2 ? right : rights[p + 1] - num - space);
        int column = rights[0] - num - space - left;
        var lines = new ArrayList<DcsColumns.Line>();
        var firsts = new ArrayList<Integer>();
        if (card != null && card.availability().equals("NO_FLOW"))
            for (var part : m.wrap(t.get(KEY + "no_flow"), right - left)) lines.add(new DcsColumns.Line(List.of(new DcsColumns.Cell(part, left, Palette.WARN)), -1, false));
        String compound = t.get(KEY + "column.compound");
        boolean stacked = column < Math.max(40, m.width(compound));
        var labels = new ArrayList<String>();
        if (card != null && !card.bases().isEmpty()) {
            for (var id : card.compounds()) labels.add(names.apply(id));
            labels.add(t.get(KEY + "share"));
            labels.add(t.get(KEY + "cut"));
            for (var label : labels) stacked |= widestWord(label, m) > column;
        }
        // Stacked, the names stand on lines of their own: the header names the phases alone.
        var header = new ArrayList<DcsColumns.Cell>();
        if (!stacked) header.add(new DcsColumns.Cell(compound, left, Palette.MUTED));
        for (int p = 0; p < 3; p++) {
            String h = t.get(KEY + "column." + CompositionCard.PHASES.get(p).name().toLowerCase(Locale.ROOT));
            header.add(new DcsColumns.Cell(h, rights[p] - m.width(h), Palette.MUTED));
        }
        lines.add(new DcsColumns.Line(header, -1, true));
        if (card != null && !card.bases().isEmpty()) {
            var table = card.bases().get(basis.ordinal());
            for (int e = 0; e < labels.size(); e++) {
                var values = new ArrayList<String>();
                for (int p = 0; p < 3; p++) {
                    Double v = e < card.compounds().size() ? table.cells().get(e).get(p) : e == card.compounds().size() ? table.shares().get(p)
                            : p == 1 ? table.waterCut() : null;
                    values.add(e == card.compounds().size() + 1 && p != 1 ? "" : cell(v));
                }
                var parts = m.wrap(labels.get(e), stacked ? right - left : column);
                if (stacked) for (var part : parts) lines.add(new DcsColumns.Line(List.of(new DcsColumns.Cell(part, left, Palette.TEXT)), e, false));
                firsts.add(lines.size());
                var cells = new ArrayList<DcsColumns.Cell>();
                if (!stacked) cells.add(new DcsColumns.Cell(parts.getFirst(), left, Palette.TEXT));
                for (int p = 0; p < 3; p++)
                    if (!values.get(p).isEmpty()) cells.add(new DcsColumns.Cell(values.get(p), rights[p] - m.width(values.get(p)), Palette.ACCENT));
                lines.add(new DcsColumns.Line(cells, e, false));
                if (!stacked) for (var part : parts.subList(1, parts.size())) lines.add(new DcsColumns.Line(List.of(new DcsColumns.Cell(part, left, Palette.TEXT)), e, false));
            }
        }
        lines.add(new DcsColumns.Line(List.of(), -1, false));
        String note = card == null || card.availability().equals("UNAVAILABLE") ? t.get(KEY + "none")
                : t.get(KEY + "note." + basis.name().toLowerCase(Locale.ROOT));
        for (var part : m.wrap(note, right - left)) lines.add(new DcsColumns.Line(List.of(new DcsColumns.Cell(part, left, Palette.MUTED)), -1, false));
        return new Card(new DcsColumns.Table(lines, stacked, width), rights, num, List.copyOf(firsts));
    }

    private static int widestWord(String text, Measure m) {
        int w = 0;
        for (var word : text.split(" ")) w = Math.max(w, m.width(word));
        return w;
    }

    /**
     * The cell at {@code (x, y)} of {@code shown} in the table's own coordinates, as a pick, or null: a phase column of a
     * compound's row or of "Share of all", the Water column of "Water cut", on the line its numbers stand on.
     */
    public static @Nullable Pick pickAt(Card shown, @Nullable CompositionCard card, int x, int y) {
        if (card == null || card.bases().isEmpty() || y < 1) return null;
        int line = (y - 1) / DialogColumns.PITCH;
        int entry = shown.table().entryAt(x, y);
        if (entry < 0 || entry >= shown.firsts().size() || shown.firsts().get(entry) != line) return null;
        int phase = -1;
        for (int p = 0; p < 3; p++) if (x > shown.rights()[p] - shown.column() - 4 && x <= shown.rights()[p] + 2) phase = p;
        if (phase < 0) return null;
        int n = card.compounds().size();
        if (entry < n) return new Pick(Sensor.Subject.COMPOUND, CompositionCard.PHASES.get(phase), card.compounds().get(entry));
        if (entry == n) return new Pick(Sensor.Subject.PHASE, CompositionCard.PHASES.get(phase), "");
        return phase == 1 ? new Pick(Sensor.Subject.WATER_CUT, Sensor.Phase.LIQUIDS, "") : null;
    }

    /** The ring around the selected cell, in the table's own coordinates, or null where the card does not show it. */
    public static @Nullable Rect ring(Card shown, @Nullable CompositionCard card, @Nullable Pick pick) {
        if (pick == null || card == null || card.bases().isEmpty()) return null;
        int n = card.compounds().size(), entry, phase;
        switch (pick.subject()) {
            case COMPOUND -> {
                entry = card.compounds().indexOf(pick.compound());
                phase = CompositionCard.PHASES.indexOf(pick.phase());
            }
            case PHASE -> {
                entry = n;
                phase = CompositionCard.PHASES.indexOf(pick.phase());
            }
            default -> {
                entry = n + 1;
                phase = 1;
            }
        }
        if (entry < 0 || phase < 0) return null;
        int line = shown.firsts().get(entry);
        return new Rect(shown.rights()[phase] - shown.column() - 3, 1 + line * DialogColumns.PITCH - 1, shown.column() + 5, DialogColumns.PITCH);
    }

    /** The three basis keys across the footer's display key tray {@code tray}, at {@code y}, {@code h} high, in a row. */
    public static List<Rect> basisKeys(Rect tray, int y, int h) {
        int gap = 4, w = (tray.w() - 2 * gap) / 3;
        return List.of(new Rect(tray.x(), y, w, h), new Rect(tray.x() + w + gap, y, w, h), new Rect(tray.x() + 2 * (w + gap), y, tray.right() - tray.x() - 2 * (w + gap), h));
    }
}
