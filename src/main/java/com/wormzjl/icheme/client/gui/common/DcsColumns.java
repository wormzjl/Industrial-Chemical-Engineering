package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/**
 * A DCS console's pages (batch 2026-12-01-control-system, brief 10): the frame with its tabs, the Loops page's grid of
 * faceplates and the Tags page's rows and table on the glass. The console's width follows the window in whole faceplate
 * columns. Texts are keys under {@code gui.icheme.}. No Minecraft classes: the screen, the gates and the render tool place
 * the same rows.
 */
public final class DcsColumns {
    private DcsColumns() {
    }

    /** A faceplate's least width, the gap between two faceplate columns, the most faceplate columns, and the console's largest size. */
    public static final int FACE = 208, GAP = 8, MOST = 5, MAX_WIDTH = 1280, MAX_HEIGHT = 600;
    /** The tabs' height, and the room from the tabs' top to the pages' top. */
    public static final int TAB = 18, TAB_ROOM = TAB + 6;
    /** The room right of the pages: the scroll bar's (at width - 14) and the frame's. */
    public static final int RIGHT = 24;
    /** The tabs' keys in their order (the order of {@code DcsView.Tab}): Loops first. */
    public static final List<String> TABS = List.of("loops", "tags", "alarms", "trends", "equipment", "flowsheet");
    /** The Tags page's kind keys in their order (the order of {@code DcsView.TagKind}). */
    public static final List<String> KINDS = List.of("all", "pressure", "temperature", "flow", "level", "speed", "analysis", "power", "state");
    /** The lines a faceplate keeps for its status, so a faceplate keeps its height while its status changes. */
    public static final int STATUS_LINES = 2;

    // ---- The frame ----

    /**
     * The console's frame: its size; the faceplate columns and their width; the tabs' places; the pages' top and height;
     * the scroll bar's x.
     */
    public record Frame(int width, int height, int faces, int face, List<Rect> tabs, int top, int view, int bar) {
        public Frame {
            tabs = List.copyOf(tabs);
        }

        /** The Loops page's areas: one a faceplate column, side by side. */
        public List<Rect> loops() {
            var out = new ArrayList<Rect>();
            for (int i = 0; i < faces; i++) out.add(new Rect(10 + i * (face + GAP), top, face, view));
            return List.copyOf(out);
        }

        /** One area across the page (Tags, Alarms; Equipment in a narrow window). */
        public Rect wide() {
            return new Rect(10, top, width - 10 - RIGHT, view);
        }

        /** The Equipment page's areas: its chooser beside the chosen unit's page where the console is 464 wide or wider, else one area. */
        public List<Rect> equipment() {
            return width >= 464 ? List.of(new Rect(10, top, 194, view), new Rect(218, top, width - 218 - RIGHT, view)) : List.of(wide());
        }
    }

    /**
     * The frame for a window {@code guiWidth} by {@code guiHeight} at the player's GUI scale: the console as wide as the
     * window less 8 (no wider than {@link #MAX_WIDTH}), as many faceplate columns as hold {@link #FACE} each, the faceplates
     * sharing the width; the tabs under the title strip.
     */
    public static Frame frame(int guiWidth, int guiHeight) {
        int width = Math.clamp(guiWidth - 8, 300, MAX_WIDTH), height = Math.clamp(guiHeight - 8, 120, MAX_HEIGHT);
        int inner = width - 10 - RIGHT;
        int faces = Math.clamp((inner + GAP) / (FACE + GAP), 1, MOST);
        int face = (inner - (faces - 1) * GAP) / faces;
        var tabs = new ArrayList<Rect>();
        for (var slot : FluidGuiLayout.tabs(width, TABS.size())) tabs.add(new Rect(slot.x(), DialogColumns.TOP, slot.width(), TAB));
        int top = DialogColumns.TOP + TAB_ROOM;
        return new Frame(width, height, faces, face, tabs, top, Math.max(0, height - top - DialogColumns.FOOTER), width - 14);
    }

    /**
     * The frame as {@link #frame(int, int)}, its tabs fitted to their texts ({@code m}, {@code t}): where a tab's text would not
     * fit an equal share of the row (five tabs at the smallest window), each tab takes its text and 8, the rest shared evenly,
     * 6 apart (2 where 6 does not fit).
     */
    public static Frame frame(int guiWidth, int guiHeight, Measure m, HeatControlColumn.Texts t) {
        var f = frame(guiWidth, guiHeight);
        var keys = tabs(0, t);
        int n = keys.size(), sum = 0;
        boolean fit = true;
        var need = new int[n];
        for (int i = 0; i < n; i++) {
            int w = m.width(keys.get(i).text());
            fit &= w <= f.tabs().get(i).w() - 6;
            need[i] = Math.max(40, w + 8);
            sum += need[i];
        }
        if (fit) return f;
        int total = f.width() - 20, gap = sum + 6 * (n - 1) <= total ? 6 : 2;
        if (sum + gap * (n - 1) > total) return f;
        int extra = total - sum - gap * (n - 1), x = 10;
        var tabs = new ArrayList<Rect>();
        for (int i = 0; i < n; i++) {
            int w = need[i] + extra / n + (i < extra % n ? 1 : 0);
            tabs.add(new Rect(x, DialogColumns.TOP, w, TAB));
            x += w + gap;
        }
        return new Frame(f.width(), f.height(), f.faces(), f.face(), tabs, f.top(), f.view(), f.bar());
    }

    /** The tabs as keys: the current one latched (it still acts: a press shows its page again from its top). Keys {@code tab:<name>}. */
    public static List<Column.Button> tabs(int current, HeatControlColumn.Texts t) {
        var out = new ArrayList<Column.Button>();
        for (int i = 0; i < TABS.size(); i++) {
            String name = TABS.get(i);
            out.add(new Column.Button("tab:" + name, t.get("control.dcs.tab." + name), true, t.get("control.dcs.tab." + name + ".hint"), i == current));
        }
        return List.copyOf(out);
    }

    // ---- The Loops page ----

    /** A faceplate: a loop's or a program's. */
    public sealed interface Face permits Loop, Program {
        /** The controller's ID (its keys' suffix). */
        String id();

        /** The controller's name, else its ID; a built-in controller's host label. */
        String name();

        /** The controller's ID (its tag): the plate where the name does not fit on one line. */
        String tag();
    }

    /**
     * A loop's faceplate: its name and tag; its reading's name and hover; the unit of its reading and of its Hold at entry (the client's);
     * whether it is on (Auto); the meters' values (Reads in {@code unit}, Output in {@code outputUnit}); its status text and tone.
     */
    public record Loop(String id, String name, String tag, String reading, @Nullable String readingHint, String unit, boolean enabled, String reads,
                       String output, String outputUnit, String status, int tone) implements Face {
    }

    /**
     * A program's faceplate: its name and tag; its first Entry block's name, value and unit (null name: none); its first push block's name
     * (null: none); its status text and tone.
     */
    public record Program(String id, String name, String tag, @Nullable String entry, String value, String unit, @Nullable String push, String status,
                          int tone) implements Face {
    }

    /**
     * A status's tone: pending in the text tone; controlling (or a valve standing open or closed) in teal; waiting or off
     * muted; held in the warning tone; anything else (a fault the player must clear) red.
     */
    public static int tone(String status, boolean pending) {
        if (pending) return Palette.TEXT;
        var s = status.toUpperCase(Locale.ROOT);
        if (s.isBlank() || s.equals("WAITING") || s.equals("OFF")) return Palette.MUTED;
        if (s.equals("CONTROLLING") || s.equals("OPEN") || s.equals("CLOSED")) return Palette.TEAL;
        if (s.startsWith("HELD") || s.equals("OUTPUT RESERVED")) return Palette.WARN;
        return Palette.RED;
    }

    /**
     * A faceplate's group, {@code width} wide, for an editor ({@code editor}: Hand, Auto and a program's push key act) or a
     * reader. A loop: its reading's name, Hold at (key {@code hold:<id>}), the keys Hand, Auto (latched by its state) and
     * Open ({@code hand:<id>}, {@code auto:<id>}, {@code open:<id>}), the meters Reads and Output, its status. A program: its
     * entry's meter, its push key ({@code press:<id>}) and Open, its status. The plate is its name, else (a name wider than
     * the plate's line) its tag, the name whole on the first line. Units sit in {@code suffix} px after their boxes,
     * one width for the whole grid so boxes stand in line. The status keeps {@link #STATUS_LINES} lines.
     */
    public static Column.Group face(Face face, boolean editor, int width, int suffix, Measure m, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        // The plate holds one line: a name too long for it (a player's, up to 48 characters) stands whole as the first line
        // under its tag.
        boolean plate = m.width(face.name()) <= width - 2 * Column.INSET - 8;
        if (!plate) rows.add(new Column.Paragraph(face.name(), Palette.TEXT, null));
        String status;
        int tone;
        switch (face) {
            case Loop l -> {
                rows.add(new Column.Paragraph(l.reading(), Palette.TEXT, l.readingHint()));
                rows.add(new Column.Field("hold:" + l.id(), t.get("control.dcs.hold_at"), l.unit(), t.get("control.dcs.hold_at.hint")));
                rows.add(new Column.Buttons(List.of(
                        new Column.Button("hand:" + l.id(), t.get("control.dcs.hand"), editor && l.enabled(), t.get("control.dcs.hand.hint"), !l.enabled()),
                        new Column.Button("auto:" + l.id(), t.get("control.dcs.auto"), editor && !l.enabled(), t.get("control.dcs.auto.hint"), l.enabled()),
                        new Column.Button("open:" + l.id(), t.get("control.dcs.open"), true, t.get("control.dcs.open.hint")))));
                rows.add(new Column.Reading("reads:" + l.id(), t.get("control.dcs.reads"), l.reads(), l.unit(), l.readingHint()));
                rows.add(new Column.Reading("output:" + l.id(), t.get("control.dcs.output"), l.output(), l.outputUnit(), t.get("control.dcs.output.hint")));
                status = l.status();
                tone = l.tone();
            }
            case Program p -> {
                if (p.entry() != null)
                    rows.add(new Column.Reading("entry:" + p.id(), p.entry(), p.value(), p.unit(), t.get("control.dcs.entry.hint")));
                else rows.add(new Column.Paragraph(t.get("control.dcs.no_entry"), Palette.MUTED));
                var keys = new ArrayList<Column.Button>();
                if (p.push() != null) keys.add(new Column.Button("press:" + p.id(), p.push(), editor, t.get("control.dcs.press.hint")));
                keys.add(new Column.Button("open:" + p.id(), t.get("control.dcs.open"), true, t.get("control.dcs.open.program.hint")));
                rows.add(new Column.Buttons(keys));
                status = p.status();
                tone = p.tone();
            }
        }
        rows.add(new Column.Paragraph(status, tone, null));
        int lines = m.wrap(status, width - 2 * Column.INSET).size();
        if (lines < STATUS_LINES) rows.add(new Column.Gap((STATUS_LINES - lines) * Measure.LINE));
        return new Column.Group(plate ? face.name() : face.tag(), null, rows, suffix);
    }

    /** The unit room the grid's faceplates share: the widest unit of any of them, at least {@link Column#UNIT}. */
    public static int suffix(List<? extends Face> faces, Measure m) {
        int widest = Column.UNIT;
        for (var f : faces)
            switch (f) {
                case Loop l -> widest = Math.max(widest, Math.max(m.width(l.unit()), m.width(l.outputUnit())) + 2);
                case Program p -> widest = Math.max(widest, m.width(p.unit()) + 2);
            }
        return widest;
    }

    /**
     * The Loops page: the faceplates dealt to {@code columns} columns of {@code width} px, left to right, each grid row's
     * faceplates made as tall as its tallest (a gap at the foot of the shorter frames), so the grid's rows stand in line;
     * "No controllers" in a Loops group without one; the page line and its keys ({@code controllers:prev},
     * {@code controllers:next}) under the first column where the console reaches more than one page.
     */
    public static List<List<Column.Row>> loops(List<? extends Face> faces, boolean editor, int columns, int width, int page, int requested, int pages,
                                               Measure m, HeatControlColumn.Texts t) {
        var out = new ArrayList<List<Column.Row>>();
        for (int i = 0; i < columns; i++) out.add(new ArrayList<>());
        if (faces.isEmpty())
            out.getFirst().add(new Column.Group(t.get("control.dcs.tab.loops"), null,
                    List.of(new Column.Paragraph(t.get("control.no_controllers"), Palette.TEXT))));
        int suffix = suffix(faces, m);
        for (int start = 0; start < faces.size(); start += columns) {
            var row = new ArrayList<Column.Group>();
            for (int i = start; i < Math.min(faces.size(), start + columns); i++) row.add(face(faces.get(i), editor, width, suffix, m, t));
            int tallest = 0;
            for (var g : row) tallest = Math.max(tallest, height(g, width, m));
            for (int i = 0; i < row.size(); i++) out.get(i).add(pad(row.get(i), tallest, width, m));
        }
        out.getFirst().addAll(ControlColumns.navigation(page, requested, pages, "controllers", (k, a) -> t.get(k, a)));
        var result = new ArrayList<List<Column.Row>>();
        for (var c : out) result.add(List.copyOf(c));
        return List.copyOf(result);
    }

    private static int height(Column.Group g, int width, Measure m) {
        return Column.place(List.of(g), 0, 0, width, m, Column.Metrics.COMPACT).bounds().h();
    }

    /** {@code g} made {@code tall} px tall in a column {@code width} wide: a gap at its foot, its height measured as placed. */
    private static Column.Group pad(Column.Group g, int tall, int width, Measure m) {
        int missing = tall - height(g, width, m);
        if (missing <= 0) return g;
        var padded = g;
        // A gap row may bring the rows' spacing with it: measure, and correct the gap by what is still missing.
        for (int attempt = 0, gap = missing; attempt < 3; attempt++) {
            var rows = new ArrayList<>(g.rows());
            rows.add(new Column.Gap(Math.max(1, gap)));
            padded = new Column.Group(g.title(), g.hint(), rows, g.suffixWidth(), g.wrapUnits());
            int still = tall - height(padded, width, m);
            if (still == 0) break;
            gap += still;
        }
        return padded;
    }

    /** The key back from a controller's own pages to the Loops page ({@code loops:back}). */
    public static Column.Buttons back(HeatControlColumn.Texts t) {
        return new Column.Buttons(List.of(new Column.Button("loops:back", t.get("control.dcs.back"), true, t.get("control.dcs.back.hint"))));
    }

    // ---- The Tags page ----

    /**
     * A tag as the Tags table lists it: its ID, its name (what it reads), its value now with its unit (or "—"), its
     * quality's word, whether it has a signal (else its line stands in the warning tone), the equipment it is on (or
     * "pipe") and who reads it.
     */
    public record Tag(String id, String name, String now, String quality, boolean signal, String on, String readBy, boolean muted) {
        public Tag(String id, String name, String now, String quality, boolean signal, String on, String readBy) {
            this(id, name, now, quality, signal, on, readBy, false);
        }
    }

    /**
     * The Tags page as the view gives it: its tags (a page of them), the kind key shown, the page shown, the page the
     * player asked for, the pages, the tags shown, all of them and those without a signal.
     */
    public record Tags(List<Tag> tags, int kind, int page, int requested, int pages, int count, int total, int silent) {
        public Tags {
            tags = List.copyOf(tags);
        }
    }

    /** A cell on the glass: its text and its x from the glass's left (left-aligned at x), its colour. */
    public record Cell(String text, int x, int colour) {
    }

    /** A line on the glass: its cells; the entry it belongs to (bands; -1 for the header and notes); whether it is the header (ruled under). */
    public record Line(List<Cell> cells, int entry, boolean header) {
        public Line {
            cells = List.copyOf(cells);
        }
    }

    /** A table on the glass: its lines, whether it stacks (an entry's long cells on lines of their own), the width it was built for. */
    public record Table(List<Line> lines, boolean stacked, int width) {
        public Table {
            lines = List.copyOf(lines);
        }

        public int height() {
            return lines.size() * DialogColumns.PITCH + 4;
        }

        /**
         * The entry at {@code (x, y)} in the table's own coordinates (from its top left, as {@link #draw} places it at offset 0):
         * every line of an entry, a stacked one's too, counts for it; -1 on the header, a note, or off the table.
         */
        public int entryAt(int x, int y) {
            if (x < 0 || x >= width || y < 1) return -1;
            int line = (y - 1) / DialogColumns.PITCH;
            return line < lines.size() ? lines.get(line).entry() : -1;
        }
    }

    /** The band of the row pressed last (the Trends table's, for Remove): the accent, faint. */
    public static final int SELECTED = 0x3379D6CE;

    /**
     * The well the screen draws around the table ({@code Skin.well}): the room it takes across (its inside is 12 px narrower
     * than its gap: a bezel and the glass's margin of 6 a side) and down (13 px shorter: a table's last line, a plot's foot, stand inside).
     */
    public static final int WELL_W = 12, WELL_H = 13;

    /** The table's width in a gap {@code width} wide: inside its well. */
    public static int tableWidth(int width) {
        return width - WELL_W;
    }

    /**
     * The forms of a sensor's ID ({@code SensorId.label}: two letters, a dash, four digits), one a prefix: the ID column is
     * as wide as the widest, and a longer ID (an equipment channel's host label) wraps in it.
     */
    public static final List<String> SENSOR_IDS = List.of("PT-0000", "TT-0000", "FT-0000", "LT-0000", "ST-0000", "XA-0000", "AT-0000", "JT-0000");

    /** The least width of the Name and Read by columns side by side; narrower, the table stacks. */
    public static final int NAME_MIN = 60;

    /**
     * The Tags table on the glass, {@code width} wide: the header ID, Name, Now, Quality, On, Read by, ruled under; a tag a
     * line, its ID, name and readers wrapped in their columns (the ID column as wide as the widest sensor ID form,
     * {@link #SENSOR_IDS}), its other cells on its first line; a tag without a signal in the
     * warning tone. Where a name's or a reader's word is wider than its column (or the two columns would be narrower than
     * {@link #NAME_MIN}), the table stacks: a tag's ID, Now, Quality and On on its first line, its name, then "Read by" and
     * its readers, across the glass. No text is cut.
     */
    public static Table table(Tags page, int width, Measure m, HeatControlColumn.Texts t) {
        String hId = t.get("control.dcs.column.id"), hName = t.get("control.dcs.column.name"), hNow = t.get("control.dcs.column.now"),
                hQuality = t.get("control.dcs.column.quality"), hOn = t.get("control.dcs.column.on"), hRead = t.get("control.dcs.column.read_by");
        int id = m.width(hId), now = m.width(hNow), quality = m.width(hQuality), on = m.width(hOn);
        for (var form : SENSOR_IDS) id = Math.max(id, m.width(form));
        for (var tag : page.tags()) {
            now = Math.max(now, m.width(tag.now()));
            quality = Math.max(quality, m.width(tag.quality()));
            on = Math.max(on, m.width(tag.on()));
        }
        int left = 3, right = width - 3, space = 8;
        int rest = right - left - id - now - quality - on - 5 * space;
        int name = rest * 11 / 20, read = rest - name;
        int idWidth = id;
        boolean idsFit = page.tags().stream().allMatch(tag -> widestWord(tag.id(), m) <= idWidth);
        boolean stacked = name < NAME_MIN || read < NAME_MIN || !idsFit || page.tags().stream()
                .anyMatch(tag -> widestWord(tag.name(), m) > name || widestWord(tag.readBy(), m) > read);
        var lines = new ArrayList<Line>();
        if (!stacked) {
            int xName = left + id + space, xNow = xName + name + space, xQuality = xNow + now + space, xOn = xQuality + quality + space,
                    xRead = xOn + on + space;
            lines.add(new Line(List.of(new Cell(hId, left, Palette.MUTED), new Cell(hName, xName, Palette.MUTED),
                    new Cell(hNow, xNow + now - m.width(hNow), Palette.MUTED), new Cell(hQuality, xQuality, Palette.MUTED),
                    new Cell(hOn, xOn, Palette.MUTED), new Cell(hRead, xRead, Palette.MUTED)), -1, true));
            for (int e = 0; e < page.tags().size(); e++) {
                var tag = page.tags().get(e);
                int text = tone(tag, Palette.TEXT), value = tone(tag, Palette.ACCENT);
                var ids = m.wrap(tag.id(), id);
                var names = m.wrap(tag.name(), name);
                var readers = m.wrap(tag.readBy(), read);
                for (int i = 0; i < Math.max(ids.size(), Math.max(names.size(), readers.size())); i++) {
                    var cells = new ArrayList<Cell>();
                    if (i < ids.size()) cells.add(new Cell(ids.get(i), left, value));
                    if (i < names.size()) cells.add(new Cell(names.get(i), xName, text));
                    if (i == 0) {
                        cells.add(new Cell(tag.now(), xNow + now - m.width(tag.now()), value));
                        cells.add(new Cell(tag.quality(), xQuality, text));
                        cells.add(new Cell(tag.on(), xOn, tone(tag, Palette.MUTED)));
                    }
                    if (i < readers.size()) cells.add(new Cell(readers.get(i), xRead, text));
                    lines.add(new Line(cells, e, false));
                }
            }
        } else {
            // Stacked: the short cells on the tag's first line, its name and its readers across the glass under it.
            int xNow = left + id + space, xQuality = xNow + now + space, xOn = xQuality + quality + space;
            boolean fits = xOn + on <= right && idsFit;
            lines.add(new Line(fits ? List.of(new Cell(hId, left, Palette.MUTED), new Cell(hNow, xNow + now - m.width(hNow), Palette.MUTED),
                    new Cell(hQuality, xQuality, Palette.MUTED), new Cell(hOn, xOn, Palette.MUTED)) : List.of(new Cell(hId, left, Palette.MUTED)), -1, true));
            for (int e = 0; e < page.tags().size(); e++) {
                var tag = page.tags().get(e);
                int text = tone(tag, Palette.TEXT), value = tone(tag, Palette.ACCENT);
                if (fits) {
                    var ids = m.wrap(tag.id(), id);
                    lines.add(new Line(List.of(new Cell(ids.getFirst(), left, value), new Cell(tag.now(), xNow + now - m.width(tag.now()), value),
                            new Cell(tag.quality(), xQuality, text), new Cell(tag.on(), xOn, tone(tag, Palette.MUTED))), e, false));
                    for (var part : ids.subList(1, ids.size())) lines.add(new Line(List.of(new Cell(part, left, value)), e, false));
                } else
                    for (var part : m.wrap(String.join("  ", tag.id(), tag.now(), tag.quality(), tag.on()), right - left))
                        lines.add(new Line(List.of(new Cell(part, left, value)), e, false));
                for (var part : m.wrap(tag.name(), right - left)) lines.add(new Line(List.of(new Cell(part, left, text)), e, false));
                for (var part : m.wrap(hRead + ": " + tag.readBy(), right - left))
                    lines.add(new Line(List.of(new Cell(part, left, Palette.MUTED)), e, false));
            }
        }
        if (page.tags().isEmpty())
            for (var part : m.wrap(t.get(page.total() == 0 ? "control.dcs.tags.none" : "control.dcs.tags.no_match"), right - left))
                lines.add(new Line(List.of(new Cell(part, left, Palette.MUTED)), -1, false));
        return new Table(lines, stacked, width);
    }

    /** A tag's tone where it would be {@code tone}: muted where it is (the picker's plotted reading), the warning tone without a signal. */
    private static int tone(Tag tag, int tone) {
        return tag.muted() ? Palette.MUTED : tag.signal() ? tone : Palette.WARN;
    }

    // ---- The Trends page (brief 11) ----

    /** The lines' colours, in order: line 1 teal, 2 yellow, 3 blue, 4 lilac, then lime, pale yellow, tan, periwinkle; never red. */
    public static final List<Integer> TREND_COLOURS = List.of(Palette.TEAL, Palette.YELLOW, 0xFF5AA9E6, 0xFFC792EA, 0xFFA6E22E, 0xFFF2E36B,
            0xFFC4A07A, 0xFF9DB4FF);

    /**
     * A plotted reading as the Trends table shows it, its texts in the display units: its ID, name, value now, whether it has
     * a signal now, its value at each point ({@code at}, null for a gap), its least and most over the span, and its equipment.
     */
    public record Pen(String id, String name, String now, boolean signal, List<String> at, String least, String most, String on) {
        public Pen {
            at = java.util.Collections.unmodifiableList(new ArrayList<>(at));
        }
    }

    /**
     * The Trends table on the glass, {@code width} wide: the header (the line's number), ID, Name, Now, At the cursor, Least,
     * Most, On, ruled under; a reading a line in its line's colour ({@link #TREND_COLOURS}), its ID and name wrapped in their
     * columns, its other cells on its first line, the numbers right-aligned, At the cursor its value at point {@code cursor}
     * (empty where the cursor is off the plot, -1). The columns take the widest text of every point, so the cursor moves no
     * column. Where a name's word or an ID's is wider than its column, or the name narrower than {@link #NAME_MIN}, the table
     * stacks: number, ID and name on a reading's first line, the numbers and On on the next, under a second header line. No text
     * is cut. With no reading, {@code empty} on the glass.
     */
    public static Table trendTable(List<Pen> pens, int cursor, String empty, int width, Measure m, HeatControlColumn.Texts t) {
        String hId = t.get("control.dcs.column.id"), hName = t.get("control.dcs.column.name"), hNow = t.get("control.dcs.column.now"),
                hAt = t.get("control.dcs.column.cursor"), hLeast = t.get("control.dcs.column.least"), hMost = t.get("control.dcs.column.most"),
                hOn = t.get("control.dcs.column.on");
        int num = m.width(String.valueOf(Math.max(1, pens.size()))), id = m.width(hId), now = m.width(hNow), at = m.width(hAt),
                least = m.width(hLeast), most = m.width(hMost), on = m.width(hOn);
        for (var form : SENSOR_IDS) id = Math.max(id, m.width(form));
        for (var p : pens) {
            now = Math.max(now, m.width(p.now()));
            for (var a : p.at()) if (a != null) at = Math.max(at, m.width(a));
            least = Math.max(least, m.width(p.least()));
            most = Math.max(most, m.width(p.most()));
            on = Math.max(on, m.width(p.on()));
        }
        int left = 3, right = width - 3, space = 8;
        int name = right - left - num - id - now - at - least - most - on - 7 * space;
        int idWidth = id, nameWidth = name;
        boolean idsFit = pens.stream().allMatch(p -> widestWord(p.id(), m) <= idWidth);
        boolean stacked = name < NAME_MIN || !idsFit || pens.stream().anyMatch(p -> widestWord(p.name(), m) > nameWidth);
        var lines = new ArrayList<Line>();
        int xId = left + num + space, xName = xId + id + space;
        if (!stacked) {
            int xNow = xName + name + space, xAt = xNow + now + space, xLeast = xAt + at + space, xMost = xLeast + least + space,
                    xOn = xMost + most + space;
            lines.add(new Line(List.of(new Cell(hId, xId, Palette.MUTED), new Cell(hName, xName, Palette.MUTED),
                    right(hNow, xNow, now, Palette.MUTED, m), right(hAt, xAt, at, Palette.MUTED, m), right(hLeast, xLeast, least, Palette.MUTED, m),
                    right(hMost, xMost, most, Palette.MUTED, m), new Cell(hOn, xOn, Palette.MUTED)), -1, true));
            for (int e = 0; e < pens.size(); e++) {
                var p = pens.get(e);
                int colour = TREND_COLOURS.get(e % TREND_COLOURS.size());
                var ids = m.wrap(p.id(), id);
                var names = m.wrap(p.name(), name);
                for (int i = 0; i < Math.max(ids.size(), names.size()); i++) {
                    var cells = new ArrayList<Cell>();
                    if (i == 0) cells.add(new Cell(String.valueOf(e + 1), left, colour));
                    if (i < ids.size()) cells.add(new Cell(ids.get(i), xId, colour));
                    if (i < names.size()) cells.add(new Cell(names.get(i), xName, colour));
                    if (i == 0) {
                        cells.add(right(p.now(), xNow, now, p.signal() ? colour : Palette.WARN, m));
                        String a = cursorText(p, cursor);
                        if (!a.isEmpty()) cells.add(right(a, xAt, at, colour, m));
                        cells.add(right(p.least(), xLeast, least, colour, m));
                        cells.add(right(p.most(), xMost, most, colour, m));
                        cells.add(new Cell(p.on(), xOn, colour));
                    }
                    lines.add(new Line(cells, e, false));
                }
            }
        } else {
            // Stacked: number, ID and name on the first line; the numbers and On under them, from the ID's place.
            int xNow = xId, xAt = xNow + now + space, xLeast = xAt + at + space, xMost = xLeast + least + space, xOn = xMost + most + space;
            boolean fits = xOn + on <= right && idsFit;
            int nameRoom = Math.max(1, right - xName);
            lines.add(new Line(List.of(new Cell(hId, xId, Palette.MUTED), new Cell(hName, idsFit ? xName : xId, Palette.MUTED)), -1, false));
            lines.add(new Line(fits ? List.of(right(hNow, xNow, now, Palette.MUTED, m), right(hAt, xAt, at, Palette.MUTED, m),
                    right(hLeast, xLeast, least, Palette.MUTED, m), right(hMost, xMost, most, Palette.MUTED, m), new Cell(hOn, xOn, Palette.MUTED))
                    : List.of(), -1, true));
            for (int e = 0; e < pens.size(); e++) {
                var p = pens.get(e);
                int colour = TREND_COLOURS.get(e % TREND_COLOURS.size());
                if (idsFit) {
                    var ids = m.wrap(p.id(), id);
                    var names = m.wrap(p.name(), nameRoom);
                    for (int i = 0; i < Math.max(ids.size(), names.size()); i++) {
                        var cells = new ArrayList<Cell>();
                        if (i == 0) cells.add(new Cell(String.valueOf(e + 1), left, colour));
                        if (i < ids.size()) cells.add(new Cell(ids.get(i), xId, colour));
                        if (i < names.size()) cells.add(new Cell(names.get(i), xName, colour));
                        lines.add(new Line(cells, e, false));
                    }
                } else {
                    var parts = m.wrap(p.id() + "  " + p.name(), right - xId);
                    for (int i = 0; i < parts.size(); i++) {
                        var cells = new ArrayList<Cell>();
                        if (i == 0) cells.add(new Cell(String.valueOf(e + 1), left, colour));
                        cells.add(new Cell(parts.get(i), xId, colour));
                        lines.add(new Line(cells, e, false));
                    }
                }
                String a = cursorText(p, cursor);
                if (fits) {
                    var cells = new ArrayList<Cell>();
                    cells.add(right(p.now(), xNow, now, p.signal() ? colour : Palette.WARN, m));
                    if (!a.isEmpty()) cells.add(right(a, xAt, at, colour, m));
                    cells.add(right(p.least(), xLeast, least, colour, m));
                    cells.add(right(p.most(), xMost, most, colour, m));
                    cells.add(new Cell(p.on(), xOn, colour));
                    lines.add(new Line(cells, e, false));
                } else {
                    // Too narrow for the columns: each value after its header, wrapped across the glass, the cursor's line kept.
                    var text = String.join("  ", hNow + " " + p.now(), hAt + " " + (a.isEmpty() ? "—" : a), hLeast + " " + p.least(),
                            hMost + " " + p.most(), hOn + " " + p.on());
                    for (var part : m.wrap(text, right - xId)) lines.add(new Line(List.of(new Cell(part, xId, colour)), e, false));
                }
            }
        }
        if (pens.isEmpty())
            for (var part : m.wrap(empty, right - left)) lines.add(new Line(List.of(new Cell(part, left, Palette.MUTED)), -1, false));
        return new Table(lines, stacked, width);
    }

    private static Cell right(String text, int x, int column, int colour, Measure m) {
        return new Cell(text, x + column - m.width(text), colour);
    }

    private static String cursorText(Pen p, int cursor) {
        if (cursor < 0 || cursor >= p.at().size()) return "";
        var a = p.at().get(cursor);
        return a == null ? "—" : a;
    }

    /**
     * The Trends page's rows, {@code width} wide: its status ({@code status}, in {@code tone}: how many readings it plots over
     * which span, or the answer to the last edit), the span keys ({@code trends:span:<ordinal>}, display keys, the shown one
     * latched) and, for an editor, "Add a reading" ({@code trends:add}, off with its reason at {@code plotted} = 8) and
     * "Remove" ({@code trends:remove}, on where a row is pressed, {@code selected}); then a gap {@code plotHeight} high where the
     * screen draws the plot on the glass, and a gap where it draws the table ({@code table} built {@link #tableWidth} wide).
     */
    public static List<Column.Row> trends(String status, int tone, int span, int plotted, boolean selected, boolean editor, Table table, int plotHeight,
                                          int width, Measure m, HeatControlColumn.Texts t) {
        var keys = new ArrayList<Column.Button>();
        for (int i = 0; i < SPAN_SECONDS.size(); i++) {
            String text = com.wormzjl.icheme.client.gui.control.TrendPlot.duration(SPAN_SECONDS.get(i), t);
            keys.add(new Column.Button("trends:span:" + i, text, true, t.get("control.dcs.trends.span.hint", text), i == span, true));
        }
        if (editor) {
            boolean full = plotted >= TRENDS;
            keys.add(new Column.Button("trends:add", t.get("control.dcs.trends.add"), !full,
                    t.get(full ? "control.dcs.trends.add.full" : "control.dcs.trends.add.hint", TRENDS)));
            keys.add(new Column.Button("trends:remove", t.get("control.dcs.trends.remove"), selected,
                    t.get(selected ? "control.dcs.trends.remove.hint" : "control.dcs.trends.remove.none")));
        }
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Paragraph(status, tone, null));
        rows.addAll(keyRows(keys, width, m));
        rows.add(new Column.Gap(plotHeight + WELL_H));
        rows.add(new Column.Gap(table.height() + WELL_H));
        return List.copyOf(rows);
    }

    /** The most readings a console plots (the server's {@code ControlFacts.Panel.TRENDS}). */
    public static final int TRENDS = 8;
    /** The spans' lengths in seconds of play, in the order of {@code DcsView.Span}: 5 minutes, 30 minutes, 2 hours. */
    public static final List<Integer> SPAN_SECONDS = List.of(300, 1800, 7200);
    /** The seconds of play a point stands for, per span: 5, 10 and 30 (one cadence's sample, the mean of 2, of 6). */
    public static final List<Integer> POINT_SECONDS = List.of(5, 10, 30);

    /** The plot's height in a console {@code height} high: 96 at the design height 254, half of what is more, never under 80 nor over 200. */
    public static int plotHeight(int height) {
        return Math.clamp(com.wormzjl.icheme.client.gui.control.TrendPlot.HEIGHT + (height - 254) / 2,
                com.wormzjl.icheme.client.gui.control.TrendPlot.MIN_HEIGHT, 200);
    }

    /**
     * The Trends page's reading picker (brief 11): the line "Press a reading to plot it", the Back key ({@code trends:back}),
     * then the Tags page's rows ({@link #tags}) as the Tags tab builds them; a press on a table row plots that reading.
     */
    public static List<Column.Row> picker(Tags page, Table table, int width, Measure m, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Paragraph(t.get("control.dcs.trends.pick"), Palette.TEXT, null));
        rows.add(new Column.Buttons(List.of(new Column.Button("trends:back", t.get("control.back"), true, t.get("control.dcs.trends.back.hint")))));
        rows.addAll(tags(page, table, width, m, t));
        return List.copyOf(rows);
    }

    /** The status line of the Trends page: how many readings it plots, over which span, a point every how many seconds. */
    public static String trendStatus(int plotted, int span, HeatControlColumn.Texts t) {
        String last = com.wormzjl.icheme.client.gui.control.TrendPlot.duration(SPAN_SECONDS.get(span), t);
        if (plotted == 0) return t.get("control.dcs.trends.status.none", last);
        return t.get(plotted == 1 ? "control.dcs.trends.status.one" : "control.dcs.trends.status", plotted, last, POINT_SECONDS.get(span));
    }

    private static int widestWord(String text, Measure m) {
        int widest = 0;
        for (var word : text.split(" ")) widest = Math.max(widest, m.width(word));
        return widest;
    }

    /**
     * The Tags page's rows, {@code width} wide: the Find group (its entry, key {@code find}, and under it the kind keys,
     * {@code kind:<name>}, display keys, the shown one latched, as many a row as fit side by side), the count line with the page,
     * then a gap where the screen draws the table in its well on the glass ({@code table} built {@link #tableWidth} wide), then
     * the page keys ({@code tags:prev}, {@code tags:next}) where there is more than one page, as Loops has them. The page keys
     * move with the table's height: the screen rebuilds when it changes.
     */
    public static List<Column.Row> tags(Tags page, Table table, int width, Measure m, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        var find = new ArrayList<Column.Row>();
        find.add(new Column.Wide("find", t.get("control.dcs.find.hint")));
        var keys = new ArrayList<Column.Button>();
        for (int i = 0; i < KINDS.size(); i++) {
            String kind = KINDS.get(i);
            keys.add(new Column.Button("kind:" + kind, t.get("control.dcs.kind." + kind), true, t.get("control.dcs.kind." + kind + ".hint"), i == page.kind(), true));
        }
        find.addAll(keyRows(keys, width - 2 * Column.INSET, m));
        rows.add(new Column.Group(t.get("control.dcs.find"), t.get("control.dcs.find.group.hint"), find));
        String count = t.get("control.dcs.tags.count", page.count(), page.total(), page.silent());
        if (page.pages() > 1) count = t.get("control.dcs.tags.paged", count, page.page() + 1, page.pages());
        rows.add(new Column.Line(count, Palette.MUTED));
        rows.add(new Column.Gap(table.height() + WELL_H));
        if (page.pages() > 1) {
            int requested = Math.clamp(page.requested(), 0, page.pages() - 1);
            rows.add(new Column.Buttons(List.of(
                    new Column.Button("tags:prev", t.get("control.previous"), requested > 0, null),
                    new Column.Button("tags:next", t.get("control.next"), requested + 1 < page.pages(), null))));
        }
        return List.copyOf(rows);
    }

    /** The Tags rows' gap, where the screen draws the table; null where the rows have none. */
    public static Column.@Nullable Placed tableGap(Column column) {
        for (var p : column.rows()) if (p.row() instanceof Column.Gap) return p;
        return null;
    }

    /** The rows' gaps in order: the Trends page's plot, then its table. */
    public static List<Column.Placed> gaps(Column column) {
        var gaps = new ArrayList<Column.Placed>();
        for (var p : column.rows()) if (p.row() instanceof Column.Gap) gaps.add(p);
        return List.copyOf(gaps);
    }

    // ---- The find text and the list it gives ----

    /** The client ticks a find text stands unchanged before the screen sends it: one browse a burst of typing. */
    public static final int FIND_SETTLE = 5;
    /** The find text's bound, characters (the server's {@code DcsView.FIND_LIMIT}). */
    public static final int FIND_LIMIT = 32;

    /** {@code find} as the server takes it ({@code DcsView.find}): trimmed, cut to {@link #FIND_LIMIT}. */
    public static String findText(@Nullable String find) {
        if (find == null) return "";
        var t = find.strip();
        return t.length() > FIND_LIMIT ? t.substring(0, FIND_LIMIT) : t;
    }

    /**
     * Whether the screen sends the find text {@code text} now: it has stood {@link #FIND_SETTLE} ticks unchanged
     * ({@code ticks} since the last change) and differs, as the server takes it, from the text last sent ({@code sent}).
     */
    public static boolean sendFind(String text, int ticks, String sent) {
        return ticks >= FIND_SETTLE && !findText(text).equals(findText(sent));
    }

    /**
     * Whether a view's Tags list is the one the screen last asked for: built for the kind ({@code viewKind}) and find text
     * ({@code viewFind}) last sent ({@code sentKind}, {@code sentFind}). A view built before the server took the last browse
     * is not, and the list shown stays.
     */
    public static boolean current(int viewKind, String viewFind, int sentKind, String sentFind) {
        return viewKind == sentKind && viewFind.equals(findText(sentFind));
    }

    /**
     * {@code keys} in rows of {@code width}, in order, each key's text whole and 40 px wide at least: as few rows as filling
     * each row with as many keys as fit needs, the keys shared evenly over them where the even rows fit too (no key left alone
     * on a last row).
     */
    public static List<Column.Row> keyRows(List<Column.Button> keys, int width, Measure m) {
        var rows = new ArrayList<Column.Row>();
        int at = 0;
        while (at < keys.size()) {
            int n = keys.size() - at;
            while (n > 1 && !fit(keys.subList(at, at + n), width, m)) n--;
            rows.add(new Column.Buttons(keys.subList(at, at + n)));
            at += n;
        }
        int per = (keys.size() + rows.size() - 1) / rows.size();
        var even = new ArrayList<Column.Row>();
        for (int i = 0; i < keys.size(); i += per) {
            var chunk = keys.subList(i, Math.min(keys.size(), i + per));
            if (!fit(chunk, width, m)) return List.copyOf(rows);
            even.add(new Column.Buttons(chunk));
        }
        return even.size() == rows.size() ? List.copyOf(even) : List.copyOf(rows);
    }

    private static boolean fit(List<Column.Button> keys, int width, Measure m) {
        int bw = (width - (keys.size() - 1) * Column.BUTTON_GAP) / keys.size();
        return bw >= 40 && keys.stream().allMatch(k -> m.width(k.text()) <= bw - 6);
    }

    /**
     * Draws {@code table} in {@code box} (the width it was built for), moved up by {@code offset}: every second tag on the
     * glass's band, the header ruled under. The caller clips to {@code box}.
     */
    public static void draw(Canvas c, Table table, Rect box, int offset) {
        draw(c, table, box, offset, -1);
    }

    /** As {@link #draw(Canvas, Table, Rect, int)}, entry {@code selected}'s lines on the accent's band (the row pressed last). */
    public static void draw(Canvas c, Table table, Rect box, int offset, int selected) {
        int y = box.y() + 2 - offset;
        for (var line : table.lines()) {
            if (y + DialogColumns.PITCH > box.y() && y < box.bottom()) {
                if (line.entry() >= 0 && line.entry() == selected) c.fill(box.x(), y - 1, box.right(), y + DialogColumns.PITCH - 1, SELECTED);
                else if (line.entry() % 2 == 1) c.fill(box.x(), y - 1, box.right(), y + DialogColumns.PITCH - 1, DialogColumns.BAND);
                for (var cell : line.cells()) c.text(cell.text(), box.x() + cell.x(), y, cell.colour());
                if (line.header()) c.hLine(box.x() + 2, box.right() - 2, y + 10, Palette.LINE);
            }
            y += DialogColumns.PITCH;
        }
    }
}
