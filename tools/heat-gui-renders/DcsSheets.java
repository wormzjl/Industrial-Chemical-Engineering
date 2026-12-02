import com.wormzjl.icheme.client.gui.common.DcsColumns;
import com.wormzjl.icheme.client.gui.common.DialogColumns;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.control.TrendPlot;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The DCS console's pages as shipped (batch 2026-12-01-control-system, brief 10 step 4): Loops (eight controllers, one a
 * program, one with no data link) and Tags (a full page, a find text, no match), drawn through {@code DcsColumns} (the frame,
 * the tabs, the faceplates' grid, the Tags rows and table) at 464 by 254, 320 by 240 and 944 by 524, light and dark, at the
 * page's top and scrolled to its end. The widgets the screen makes of the rows are drawn as the kit's skin draws them; the
 * names and values are illustrative. Run with {@code -Donly=dcs} through {@code ControlPrototypes}.
 */
final class DcsSheets {
    private DcsSheets() {}

    static final int[][] SIZES = {{464, 254}, {320, 240}, {944, 524}};
    /** The Trends page's sizes (brief 11): the design size, the smallest window, and sheet 13's. */
    static final int[][] TREND_SIZES = {{464, 254}, {320, 240}, {624, 344}};
    static final HeatControlColumn.Texts T = ControlPageSheets.TEXTS;

    static void render(Path out) throws Exception {
        for (var size : TREND_SIZES) {
            String px = size[0] + "x" + size[1];
            var f = DcsColumns.frame(size[0] + 8, size[1] + 8);
            for (var which : List.of("four", "empty", "reader", "none", "picker"))
                for (boolean end : which.equals("four") ? new boolean[]{false, true} : new boolean[]{false}) {
                    String at = end ? "-end" : "";
                    SimulatorPrototypes.both(out, "13-shipped-trends-" + which + "-" + px + at, f.width(), f.height(), (d, s) -> trends(d, f, which, end),
                            "Sheet 13, shipped: Trends at " + px + ", " + switch (which) {
                                case "four" -> "four readings over 30 minutes, the cursor 11 minutes 50 seconds back, a gap in line 2";
                                case "empty" -> "two readings just chosen: no history yet";
                                case "reader" -> "four readings for a player who may not build here";
                                case "none" -> "no reading chosen";
                                default -> "Add a reading: the Tags rows as the picker, line 1's reading muted";
                            } + (end ? ", scrolled to its end" : ""), List.of(
                                    "Each line on its own scale, its number at its oldest point; the table under the plot in the lines' colours; Remove takes the row pressed last (row 3 here)."));
                }
        }
        for (var size : SIZES) {
            String px = size[0] + "x" + size[1];
            var f = DcsColumns.frame(size[0] + 8, size[1] + 8);
            for (boolean end : new boolean[]{false, true}) {
                String at = end ? "-end" : "";
                SimulatorPrototypes.both(out, "10-shipped-loops-" + px + at, f.width(), f.height(), (d, s) -> loops(d, f, end, true),
                        "Sheet 10, shipped: Loops at " + px + (end ? ", scrolled to its end" : ""), List.of(
                                "Eight controllers in " + f.faces() + " faceplate column" + (f.faces() == 1 ? "" : "s") + " of " + f.face()
                                        + " px. FIC-103 is in Hand; Startup sequence is a program (its entry read only, its push key); TIC-107 lost its data link."));
            }
            SimulatorPrototypes.both(out, "10-shipped-reader-" + px, f.width(), f.height(), (d, s) -> loops(d, f, false, false),
                    "Sheet 10, shipped: Loops at " + px + " for a player who may not build here", List.of(
                            "Hand, Auto, the push key and Apply are off; Open still shows the controller's pages."));
            for (var page : List.of("full", "find", "none")) {
                for (boolean end : page.equals("full") ? new boolean[]{false, true} : new boolean[]{false}) {
                    String at = end ? "-end" : "";
                    SimulatorPrototypes.both(out, "11-shipped-tags-" + page + "-" + px + at, f.width(), f.height(), (d, s) -> tags(d, f, page, end),
                            "Sheet 11, shipped: Tags at " + px + ", " + switch (page) {
                                case "full" -> "a full page of 64 (page 1 of 3)";
                                case "find" -> "the find text V-0002";
                                default -> "a find text with no match";
                            } + (end ? ", scrolled to its end" : ""), List.of(
                                    "The find entry and the kind keys stand above the table; a tag without a signal in the warning tone; a long name wraps, or the table stacks."));
                }
            }
        }
    }

    // ---- The frame ----

    static void frame(GuiPrototypes.Door d, DcsColumns.Frame f, int tab, boolean editor) {
        d.skin.title(d.c, 10, 10, "DCS console");
        var tabs = DcsColumns.tabs(tab, T);
        // The tabs fitted to their texts in the game font, as the screen lays them.
        var fitted = DcsColumns.frame(f.width() + 8, f.height() + 8, d.m, T).tabs();
        for (int i = 0; i < tabs.size(); i++)
            d.skin.button(d.c, fitted.get(i), tabs.get(i).text(), tabs.get(i).latched() ? Skin.Press.CURRENT : Skin.Press.REST, false);
        var footer = DialogColumns.footer(f.width(), f.height(), 2);
        d.skin.button(d.c, footer.get(0), T.get("control.close"), Skin.Press.REST, false);
        d.skin.button(d.c, footer.get(1), T.get("control.apply"), tab == 0 && editor ? Skin.Press.PRIMARY : Skin.Press.OFF, false);
    }

    /** Columns side by side in their areas, one view and one bar at {@code f.bar()}; scrolled to the end where {@code end}. */
    static List<Column> door(GuiPrototypes.Door d, DcsColumns.Frame f, List<Rect> areas, List<List<Column.Row>> rows, Map<String, String> values, boolean end) {
        int tall = 0;
        for (int i = 0; i < areas.size(); i++) {
            var a = areas.get(i);
            tall = Math.max(tall, Column.place(rows.get(i), a.x(), a.y(), a.w(), d.m, Column.Metrics.COMPACT).bounds().h());
        }
        int view = areas.getFirst().h(), offset = end ? Math.max(0, tall - view) : 0;
        var out = new ArrayList<Column>();
        var first = areas.getFirst();
        var viewport = new Rect(first.x() - 2, first.y(), areas.getLast().right() - first.x() + 4, view);
        d.c.clip(viewport);
        for (int i = 0; i < areas.size(); i++) {
            var a = areas.get(i);
            out.add(column(d, rows.get(i), a.x(), a.y() - offset, a.w(), values));
        }
        d.c.unclip();
        if (tall > view) {
            var bar = new ScrollView();
            bar.layout(viewport, f.bar(), tall);
            bar.scrollTo(offset);
            bar.drawBar(d.c, d.skin);
        }
        return out;
    }

    /** A column as the screen draws it: the kit's rows, its entries and keys as SkinField and SkinButton draw them. */
    static Column column(GuiPrototypes.Door d, List<Column.Row> rows, int x, int y, int width, Map<String, String> values) {
        var column = Column.place(rows, x, y, width, d.m, Column.Metrics.COMPACT);
        column.draw(d.c, 0, d.skin);
        for (var p : column.rows()) {
            if (p.row() instanceof Column.Field f) d.skin.field(d.c, p.slots().get(f.key()), values.getOrDefault(f.key(), ""), "", false);
            else if (p.row() instanceof Column.Wide w) d.skin.field(d.c, p.slots().get(w.key()), values.getOrDefault(w.key(), ""), values.getOrDefault(w.key() + ".hint", ""), false);
            else if (p.row() instanceof Column.Buttons b)
                for (var spec : b.buttons()) {
                    var r = p.slots().get(spec.key());
                    if (spec.soft() && !spec.latched()) d.skin.softKey(d.c, r, spec.text(), false);
                    else d.skin.button(d.c, r, spec.text(), spec.latched() ? Skin.Press.CURRENT : !spec.active() ? Skin.Press.OFF : Skin.Press.REST, false);
                }
        }
        return column;
    }

    // ---- Loops ----

    /** Sheet 10's eight controllers, as the screen builds their faces from the view (client units: °C, bar, per second). */
    static List<DcsColumns.Face> faces() {
        return List.of(
                new DcsColumns.Loop("1", "TIC-0101", "TIC-0101", "T-0003 Mix temperature", null, "°C", true, "64.6", "41.3", "%", "CONTROLLING", Palette.TEAL),
                new DcsColumns.Loop("2", "PIC-0102 Overhead drum pressure", "PIC-0102", "P-0021 Drum vapour space", null, "bar", true, "1.81", "0.420", "kg/s",
                        "CONTROLLING", Palette.TEAL),
                new DcsColumns.Loop("3", "FIC-0103", "FIC-0103", "F-0009 Hot feed", null, "kg/s", false, "3.42", "—", "", "OFF", Palette.MUTED),
                new DcsColumns.Loop("4", "LIC-0104", "LIC-0104", "L-0007 Hot tank level", null, "%", true, "55.0", "0.00800", "m³/s", "CONTROLLING", Palette.TEAL),
                new DcsColumns.Loop("5", "Pump P-0001", "PIC-0105", "P-0022 Filter A out", null, "bar", true, "4.95", "1450", "rpm", "OUTPUT RESERVED", Palette.WARN),
                new DcsColumns.Program("6", "Startup sequence", "XC-0006", "Feed rate", "2.50", "kg/s", "Start", "CONTROLLING", Palette.TEAL),
                new DcsColumns.Loop("7", "TIC-0107", "TIC-0107", "T-0011 Reboiler outlet", null, "°C", true, "—", "—", "", "NO DATA LINK", Palette.RED),
                new DcsColumns.Loop("8", "LIC-0108", "LIC-0108", "L-0012 Boot level", null, "%", true, "38.2", "0.150", "kg/s", "HELD BY TRIP", Palette.WARN));
    }

    static void loops(GuiPrototypes.Door d, DcsColumns.Frame f, boolean end, boolean editor) {
        frame(d, f, 0, editor);
        var rows = DcsColumns.loops(faces(), editor, f.faces(), f.face(), 0, 0, 2, d.m, T);
        var values = new HashMap<String, String>();
        String[] holds = {"65.0", "1.80", "3.40", "50.0", "5.00", "", "70.0", "40.0"};
        for (int i = 0; i < holds.length; i++) values.put("hold:" + (i + 1), holds[i]);
        door(d, f, f.loops(), rows, values, end);
    }

    // ---- Tags ----

    static final String[][] TAGS = {
            {"AT-0004", "Water in oil, overhead receiver", "0.0120", "Good", "V-0002", "AIC-0004"},
            {"FT-0009", "Mass flow", "3.42 kg/s", "Good", "pipe", "FIC-0103, Startup sequence"},
            {"FT-0010", "Volume flow", "—", "No flow", "pipe", "—"},
            {"HX-0104 / SHELL", "Shell outlet temperature", "88.5 °C", "Good", "HX-0104", "TIC-0101"},
            {"LT-0007", "Level", "55.0 %", "Good", "T-0001", "LIC-0104"},
            {"LT-0012", "Level, boot", "38.2 %", "Good", "V-0002", "LIC-0108"},
            {"P-0001", "Speed", "1450 rpm", "Good", "P-0001", "—"},
            {"PT-0021", "Pressure, drum vapour space", "1.81 bar", "Good", "V-0002", "PIC-0102"},
            {"PT-0022", "Pressure", "4.95 bar", "Good", "P-0001", "Pump P-0001"},
            {"TT-0003", "Temperature", "64.6 °C", "Good", "E-0003", "TIC-0101"},
            {"TT-0011", "Temperature", "—", "No signal", "E-0004", "TIC-0107"},
            {"XA-0002", "High level alarm", "Clear", "Good", "V-0002", "—"},
    };

    static DcsColumns.Tags page(String which) {
        var list = new ArrayList<DcsColumns.Tag>();
        if (which.equals("full"))
            for (int i = 0; i < 64; i++) {
                var t = TAGS[i % TAGS.length];
                // A sensor's ID numbered down the page; an equipment channel keeps its host's label.
                String id = t[0].contains("/") || !t[0].contains("T-") && !t[0].startsWith("XA") ? t[0] : t[0].substring(0, 2) + String.format(Locale.ROOT, "-%04d", i + 1);
                list.add(new DcsColumns.Tag(id, t[1], t[2], t[3], !t[2].equals("—"), t[4], t[5]));
            }
        else if (which.equals("find"))
            for (var t : TAGS)
                if (t[4].equals("V-0002"))
                    list.add(new DcsColumns.Tag(t[0], t[1], t[2], t[3], !t[2].equals("—"), t[4], t[5]));
        return switch (which) {
            case "full" -> new DcsColumns.Tags(list, 0, 0, 0, 3, 150, 150, 14);
            case "find" -> new DcsColumns.Tags(list, 0, 0, 0, 1, list.size(), 150, 14);
            default -> new DcsColumns.Tags(list, 1, 0, 0, 1, 0, 150, 14);
        };
    }

    static void tags(GuiPrototypes.Door d, DcsColumns.Frame f, String which, boolean end) {
        frame(d, f, 1, true);
        var area = f.wide();
        var page = page(which);
        var table = DcsColumns.table(page, DcsColumns.tableWidth(area.w()), d.m, T);
        var rows = DcsColumns.tags(page, table, area.w(), d.m, T);
        var values = new HashMap<String, String>();
        values.put("find", switch (which) { case "find" -> "V-0002"; case "none" -> "compressor"; default -> ""; });
        values.put("find.hint", T.get("control.dcs.find.hint"));
        var column = door(d, f, List.of(area), List.of(rows), values, end).getFirst();
        var gap = DcsColumns.tableGap(column);
        d.c.clip(new Rect(area.x() - 2, area.y(), area.w() + 4, area.h()));
        // The gap as placed scrolled: the door drew the column at its offset.
        var box = d.skin.well(d.c, gap.rect());
        edges("tags " + which + " " + f.width() + "x" + f.height(), table, box, d);
        DcsColumns.draw(d.c, table, box, 0);
        d.c.unclip();
    }
    // ---- Trends (brief 11) ----

    /** Sheet 13's readings over 30 minutes (180 points of 10 s), in SI as the view gives them, and as the client writes them. */
    record Sample(String id, String name, String on, String unit, java.util.function.DoubleUnaryOperator si, java.util.function.DoubleUnaryOperator shown, int gapFrom, int gapTo) {}

    static final List<Sample> SAMPLES = List.of(
            new Sample("TT-0012", "Mix temperature", "pipe", "°C", t -> 273.15 + (t < .4 ? 58.4 : 64.6 - 6.2 * Math.exp(-(t - .4) * 14) * Math.cos((t - .4) * 30)), v -> v - 273.15, -1, -1),
            new Sample("FT-0031", "Hot valve flow", "FV-0004", "kg/s", t -> t < .4 ? 3.80 : 5.14 - 1.34 * Math.exp(-(t - .4) * 22), v -> v, 100, 116),
            new Sample("LT-0007", "Hot tank level", "V-101", "m", t -> t < .4 ? 5.2 - .8 * t : 4.88 - 2.43 * (t - .4), v -> v, -1, -1),
            new Sample("PT-0021", "Filter inlet", "pipe", "bar", t -> 1e5 * (4.74 + .08 * t + .015 * Math.sin(t * 40)), v -> v / 1e5, -1, -1));

    static String number(double v) {
        double a = Math.abs(v);
        return String.format(Locale.ROOT, a >= 100 ? "%.1f" : a >= 10 ? "%.1f" : "%.2f", v);
    }

    static void trends(GuiPrototypes.Door d, DcsColumns.Frame f, String which, boolean end) {
        boolean editor = !which.equals("reader");
        frame(d, f, 3, editor);
        var area = f.wide();
        int count = which.equals("none") ? 0 : which.equals("empty") ? 2 : 4, n = 180;
        var lines = new ArrayList<TrendPlot.Line>();
        var pens = new ArrayList<DcsColumns.Pen>();
        for (int i = 0; i < count; i++) {
            var sample = SAMPLES.get(i);
            var points = new float[n];
            var at = new ArrayList<String>();
            for (int k = 0; k < n; k++) {
                boolean gap = which.equals("empty") || k >= sample.gapFrom() && k < sample.gapTo();
                points[k] = gap ? Float.NaN : (float) sample.si().applyAsDouble(k / (double) (n - 1));
                at.add(gap ? null : number(sample.shown().applyAsDouble(points[k])) + " " + sample.unit());
            }
            var range = TrendPlot.range(points);
            double now = sample.shown().applyAsDouble(sample.si().applyAsDouble(1));
            pens.add(new DcsColumns.Pen(sample.id(), sample.name(), number(now) + " " + sample.unit(), true, at,
                    range == null ? "—" : number(sample.shown().applyAsDouble(range[0])), range == null ? "—" : number(sample.shown().applyAsDouble(range[1])), sample.on()));
            lines.add(new TrendPlot.Line(points, DcsColumns.TREND_COLOURS.get(i)));
        }
        if (which.equals("picker")) {
            var list = new ArrayList<>(page("full").tags());
            var first = list.getFirst();
            list.set(0, new DcsColumns.Tag(first.id(), first.name(), first.now(), first.quality(), first.signal(), first.on(), first.readBy(), true));
            var full = page("full");
            var tags = new DcsColumns.Tags(list, full.kind(), full.page(), full.requested(), full.pages(), full.count(), full.total(), full.silent());
            var table = DcsColumns.table(tags, DcsColumns.tableWidth(area.w()), d.m, T);
            var values = new HashMap<String, String>();
            values.put("find.hint", T.get("control.dcs.find.hint"));
            var column = door(d, f, List.of(area), List.of(DcsColumns.picker(tags, table, area.w(), d.m, T)), values, end).getFirst();
            var gap = DcsColumns.tableGap(column);
            d.c.clip(new Rect(area.x() - 2, area.y(), area.w() + 4, area.h()));
            var box = d.skin.well(d.c, gap.rect());
            edges("picker " + f.width() + "x" + f.height(), table, box, d);
            DcsColumns.draw(d.c, table, box, 0);
            d.c.unclip();
            return;
        }
        int cursor = count == 4 ? 108 : -1, selected = count == 4 && editor ? 2 : -1;
        var table = DcsColumns.trendTable(pens, cursor, T.get(editor ? "control.dcs.trends.empty.editor" : "control.dcs.trends.empty.reader"),
                DcsColumns.tableWidth(area.w()), d.m, T);
        var rows = DcsColumns.trends(DcsColumns.trendStatus(count, 1, T), Palette.MUTED, 1, count, selected >= 0, editor, table,
                DcsColumns.plotHeight(f.height()), area.w(), d.m, T);
        var column = door(d, f, List.of(area), List.of(rows), new HashMap<>(), end).getFirst();
        var gaps = DcsColumns.gaps(column);
        d.c.clip(new Rect(area.x() - 2, area.y(), area.w() + 4, area.h()));
        var plot = d.skin.well(d.c, gaps.get(0).rect());
        TrendPlot.draw(d.c, plot, lines, TrendPlot.marks(1800, T), cursor, cursor < 0 ? "" : TrendPlot.ago(TrendPlot.age(cursor, n, 1800), T), d.m);
        var box = d.skin.well(d.c, gaps.get(1).rect());
        edges("trends " + which + " " + f.width() + "x" + f.height(), table, box, d);
        DcsColumns.draw(d.c, table, box, 0, selected);
        d.c.unclip();
    }

    /** With {@code -Dedges}: the last text pixel of a table against its glass's inner edge, both in GUI px from the door's left. */
    static void edges(String what, DcsColumns.Table table, Rect box, GuiPrototypes.Door d) {
        if (System.getProperty("edges") == null) return;
        int last = Integer.MIN_VALUE;
        for (var line : table.lines()) for (var cell : line.cells()) last = Math.max(last, box.x() + cell.x() + d.m.width(cell.text()) - 1);
        System.out.println("EDGE " + what + ": last text pixel x " + last + ", glass inner edge x " + (box.right() - 1) + ", " + (box.right() - 1 - last) + " px clear");
        // Down: the last line's text (the font's 8 px glyphs, drawn from the line's top) against the glass's inner bottom.
        int bottom = box.y() + 2 + (table.lines().size() - 1) * DialogColumns.PITCH + 7;
        System.out.println("EDGE " + what + ": last line's bottom y " + bottom + ", glass inner bottom y " + (box.bottom() - 1) + ", "
                + (box.bottom() - 1 - bottom) + " px clear");
    }
}
