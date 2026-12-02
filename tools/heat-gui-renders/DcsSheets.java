import com.wormzjl.icheme.client.gui.common.DcsColumns;
import com.wormzjl.icheme.client.gui.common.DialogColumns;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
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
    static final HeatControlColumn.Texts T = ControlPageSheets.TEXTS;

    static void render(Path out) throws Exception {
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
        DcsColumns.draw(d.c, table, d.skin.well(d.c, gap.rect()), 0);
        d.c.unclip();
    }
}
