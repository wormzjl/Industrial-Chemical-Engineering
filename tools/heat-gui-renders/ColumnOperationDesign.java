import com.wormzjl.icheme.client.gui.common.AssemblyColumn;
import com.wormzjl.icheme.client.gui.common.DialogColumns;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.OperationColumn;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Design review for the placed column's Operation page. Readouts and settings are illustrative. */
final class ColumnOperationDesign {
    private ColumnOperationDesign() {}

    private enum Readout { PORTS, HYDRAULICS, INTEGRITY, SOLVER }
    private enum Switch { OFF, ON, PENDING }

    private record Port(String name, double actual, double molarMass, String temperature, String pressure, String fill,
                        boolean expected) {}
    private record Field(String name, String value, String unit) {}

    private static final List<Port> PORTS = List.of(
            new Port("Feed", 42.6, 165, "364.0", "250.0", "109", false),
            new Port("Steam", 19.8, 18.015, "256.2", "250.0", "107", false),
            new Port("Off-gas", 3.0, 30, "59.0", "250.0", "68", true),
            new Port("Sour water", 19.6, 18.015, "59.0", "250.0", "68", true),
            new Port("Distillate", 6.5, 90, "59.0", "250.0", "68", true),
            new Port("Draw 1", 8.6, 120, "153.6", "250.0", "68", false),
            new Port("Draw 2", 7.9, 155, "230.6", "250.0", "68", false),
            new Port("Draw 3", 3.1, 230, "281.6", "250.0", "68", false),
            new Port("Bottoms", 13.7, 247.31, "301.0", "250.0", "68", true));

    static void render(Path out) throws Exception {
        sheet(out, "ports-mass", 624, 344, Readout.PORTS, false, true, Switch.ON, true);
        sheet(out, "ports-mole", 464, 254, Readout.PORTS, false, false, Switch.ON, true);
        sheet(out, "hydraulics", 464, 254, Readout.HYDRAULICS, false, true, Switch.ON, false);
        sheet(out, "integrity", 464, 254, Readout.INTEGRITY, false, true, Switch.OFF, false);
        sheet(out, "solver", 464, 254, Readout.SOLVER, false, true, Switch.PENDING, false);
        sheet(out, "narrow-readings", 304, 224, Readout.PORTS, false, true, Switch.ON, true);
        sheet(out, "narrow-settings", 304, 224, Readout.PORTS, true, true, Switch.ON, true);
        switchOptions(out);
    }

    private static void sheet(Path out, String name, int w, int h, Readout readout,
                              boolean showSettings, boolean mass, Switch position, boolean scroll) throws Exception {
        var prototype = new GuiPrototypes.Prototype(name, w, h,
                (door, skin) -> door(door, readout, showSettings, mass, position));
        var titles = new ArrayList<>(List.of("Light panel", "Dark panel"));
        var views = new ArrayList<BufferedImage>();
        views.add(GuiPrototypes.render(prototype, PanelSkin.LIGHT, false));
        views.add(GuiPrototypes.render(prototype, PanelSkin.DARK, false));
        if (scroll) {
            titles.addAll(List.of("Light panel · scrolled", "Dark panel · scrolled"));
            views.add(GuiPrototypes.render(prototype, PanelSkin.LIGHT, true));
            views.add(GuiPrototypes.render(prototype, PanelSkin.DARK, true));
        }
        HeatDiagramRender.grid(out.resolve("column-operation-design-" + name + ".png"), titles, views);
    }

    private static void door(GuiPrototypes.Door d, Readout readout, boolean showSettings,
                             boolean mass, Switch position) {
        d.title("Distillation column");
        d.name("C-101", false);
        boolean narrow = d.w < 420;
        if (narrow) {
            buttons(d, new Rect(9, 29, d.w - 105, 18), showSettings ? 2 : 1, "Structure", "Operation", "Settings");
            selector(d, new Rect(d.w - 95, 24, 85, 29), position, false);
        } else {
            var mainTabs = AssemblyColumn.tabSlots(d.w);
            button(d, mainTabs.get(0), "Structure", false);
            button(d, mainTabs.get(1), "Operation", true);
        }
        d.status(switch (position) {
            case OFF -> "Stopped";
            case ON -> "Limited · cooling";
            case PENDING -> "Start requested";
        }, position == Switch.OFF ? Palette.MUTED : Palette.WARN);

        if (narrow) {
            var body = new Rect(7, AssemblyColumn.TOP, d.w - 14, d.h - AssemblyColumn.TOP - AssemblyColumn.FOOT);
            if (showSettings) settings(d, body, true);
            else readings(d, body, readout, mass, position);
        } else {
            int panelWidth = 188;
            var area = new Rect(d.w - 10 - panelWidth, AssemblyColumn.TOP,
                    panelWidth, d.h - AssemblyColumn.TOP - AssemblyColumn.FOOT);
            selector(d, new Rect(area.x() + (area.w() - 85) / 2, 24, 85, 29), position, false);
            settings(d, area, d.w < 500);
            readings(d, new Rect(5, area.y() - 3, area.x() - 11, area.h() + 3), readout, mass, position);
        }

        d.skin.hDivider(d.c, 8, d.w - 8, d.h - 35);
        var footer = FluidGuiLayout.footer(d.w);
        d.skin.softKeys(d.c, FluidGuiLayout.softKeys(d.w, d.h));
        d.skin.button(d.c, slot(footer.get(0), d.h - 27), "Close", Skin.Press.REST, false);
        d.skin.button(d.c, slot(footer.get(1), d.h - 27), "Apply", Skin.Press.PRIMARY, false);
        var keys = List.of(mass ? "Mass" : "Mole", "°C", "kPa", "/min");
        for (int i = 0; i < keys.size(); i++) {
            d.skin.softKey(d.c, slot(footer.get(i + 2), d.h - 27), keys.get(i), false);
        }
    }

    private static Rect slot(FluidGuiLayout.Slot slot, int y) {
        return new Rect(slot.x(), y, slot.width(), 18);
    }

    private static void button(GuiPrototypes.Door d, Rect rect, String text, boolean selected) {
        if (d.m.width(text) + 6 > rect.w()) throw new IllegalArgumentException("Button too narrow: " + text);
        d.skin.button(d.c, rect, text, selected ? Skin.Press.CURRENT : Skin.Press.REST, false);
    }

    private static void buttons(GuiPrototypes.Door d, Rect r, int selected, String... labels) {
        int[] widths = new int[labels.length];
        int free = r.w() - 4 * (labels.length - 1);
        for (int i = 0; i < labels.length; i++) {
            widths[i] = Math.max(40, d.m.width(labels[i]) + 8);
            free -= widths[i];
        }
        if (free < 0) throw new IllegalArgumentException("Tab strip too narrow at " + d.w);
        int x = r.x();
        for (int i = 0; i < labels.length; i++) {
            int extra = free / (labels.length - i);
            int width = widths[i] + extra;
            button(d, new Rect(x, r.y(), width, r.h()), labels[i], i == selected);
            x += width + 4;
            free -= extra;
        }
    }

    private static void switchOptions(Path out) throws Exception {
        var sample = new GuiPrototypes.Prototype("switch-options", 327, 201, (d, skin) -> {
            d.skin.title(d.c, 10, 10, "Run selector");
            d.skin.group(d.c, new Rect(9, 31, 309, 75), List.of("A  Panel-mounted selector"));
            d.skin.group(d.c, new Rect(9, 113, 309, 75), List.of("B  Engraved mounting plate"));
            for (var state : Switch.values()) {
                int x = 13 + 101 * state.ordinal();
                selector(d, new Rect(x, 49, 99, 31), state, false);
                selector(d, new Rect(x, 131, 99, 31), state, true);
                String caption = switch (state) {
                    case OFF -> "Stopped";
                    case ON -> "Running";
                    case PENDING -> "Start queued";
                };
                Skin.centred(d.c, new Rect(x, 82, 99, 18), caption, d.skin.tone(Palette.MUTED));
                Skin.centred(d.c, new Rect(x, 164, 99, 18), caption, d.skin.tone(Palette.MUTED));
            }
        });
        HeatDiagramRender.grid(out.resolve("column-operation-design-switch-options.png"),
                List.of("Light panel", "Dark panel"), List.of(GuiPrototypes.render(sample, PanelSkin.LIGHT, false),
                        GuiPrototypes.render(sample, PanelSkin.DARK, false)));
    }

    /** A black 90-degree maintained selector with a steel mounting collar and a single white position mark. */
    private static void selector(GuiPrototypes.Door d, Rect r, Switch position, boolean plate) {
        int x = r.x() + r.w() / 2;
        int y = r.y() + r.h() / 2;
        int direction = position == Switch.ON ? 1 : -1;
        var c = d.c;
        c.batch(() -> {
            if (plate) {
                c.fill(x - 42, y - 13, x + 43, y + 14, 0xFF61696C);
                c.fill(x - 41, y - 12, x + 42, y + 13, 0xFF32383B);
                c.hLine(x - 41, x + 41, y - 12, 0xFF737B7C);
                c.hLine(x - 41, x + 41, y + 12, 0xFF1E2326);
                for (int edge : new int[]{x - 38, x + 38}) {
                    c.fill(edge - 1, y + 8, edge + 2, y + 11, 0xFF929897);
                    c.hLine(edge - 1, edge + 1, y + 9, 0xFF424849);
                }
            }
            disc(c, x + 1, y + 1, 12, 0xFF282D2D, 0xFF1A1E1E);
            disc(c, x, y, 12, 0xFF777D7D, 0xFF4C5152);
            disc(c, x, y - 1, 11, plate ? 0xFFAEB4B3 : 0xFFC8CCCA, 0xFF73797A);
            disc(c, x, y - 1, 9, 0xFF202528, 0xFF121719);
            disc(c, x, y - 1, 8, 0xFF353A3C, 0xFF24292A);
            handle(c, x, y - 1, direction);
            if (position == Switch.PENDING) {
                disc(c, x + 25, y + 8, 3, 0xFF908B79, 0xFF4C473D);
                disc(c, x + 25, y + 8, 2, 0xFFFFDC8F, 0xFFD99D45);
            }
        });
        int legend = plate ? 0xFFD9DED9 : d.skin.tone(Palette.TEXT);
        c.text("OFF", x - 17 - d.m.width("OFF"), y - 9, legend);
        c.text("ON", x + 17, y - 9, legend);
        int ticks = plate ? 0xFF9DA5A5 : d.skin.tone(Palette.MUTED);
        c.fill(x - 16, y - 8, x - 14, y - 7, ticks);
        c.fill(x + 14, y - 8, x + 16, y - 7, ticks);
    }

    private static void disc(Canvas c, int x, int y, int radius, int top, int bottom) {
        for (int row = -radius; row <= radius; row++) {
            int half = (int) Math.sqrt(radius * radius - row * row);
            int color = shade(top, bottom, (row + radius) / (2.0 * radius));
            c.fill(x - half, y + row, x + half + 1, y + row + 1, color);
        }
    }

    /** Two faces of the short molded handle, plus the registration line on its tip. */
    private static void handle(Canvas c, int x, int y, int direction) {
        double diagonal = Math.sqrt(.5);
        for (int row = -11; row <= 11; row++) {
            int face = shade(0xFF656A69, 0xFF34393A, (row + 11) / 22.0);
            for (int col = -11; col <= 11; col++) {
                double along = (direction * col - row) * diagonal;
                double across = (col + direction * row) * diagonal;
                if (along < -6 || along > 11 || Math.abs(across) > (along > 8 ? 3 : 3.8)) continue;
                boolean lip = along > 9 || Math.abs(across) > 2.6;
                int color = lip ? 0xFF151A1D : face;
                if (along >= 4 && along <= 9.5 && Math.abs(across) < 1.1) color = 0xFFE8E9DD;
                c.fill(x + col, y + row + 1, x + col + 1, y + row + 2, color);
            }
        }
    }

    private static int shade(int top, int bottom, double share) {
        int color = 0xFF000000;
        for (int shift = 0; shift < 24; shift += 8) {
            int a = top >> shift & 255;
            int b = bottom >> shift & 255;
            color |= (int) Math.round(a + (b - a) * share) << shift;
        }
        return color;
    }

    private static List<Field> fields(boolean maximum) {
        var fields = new ArrayList<>(List.of(new Field("Feed target", "45.00", "kmol/min"),
                new Field("Steam 1", "0.465", "mol/mol")));
        if (maximum) fields.add(new Field("Steam 2", "0.081", "mol/mol"));
        fields.add(new Field("Condenser", "59.0", "°C"));
        fields.add(new Field("Reflux ratio", "2.500", "mol/mol"));
        if (maximum) fields.add(new Field("Reboiler", "1.80", "kJ/mol"));
        fields.addAll(List.of(new Field("PA duty 1", "−1.68", "kJ/mol"), new Field("PA duty 2", "−2.44", "kJ/mol"),
                new Field("PA duty 3", "−3.16", "kJ/mol")));
        if (maximum) fields.add(new Field("PA duty 4", "−3.42", "kJ/mol"));
        fields.addAll(List.of(new Field("Draw 1", "0.202", "mol/mol"), new Field("Draw 2", "0.185", "mol/mol"),
                new Field("Draw 3", "0.073", "mol/mol")));
        if (maximum) fields.add(new Field("Draw 4", "0.026", "mol/mol"));
        return fields;
    }

    private static void settings(GuiPrototypes.Door d, Rect r, boolean maximum) {
        d.skin.group(d.c, r, List.of("Setpoints"));
        var fields = fields(maximum);
        var viewport = new Rect(r.x() + 5, r.y() + 18, r.w() - 10, r.h() - 23);
        int pitch = 17;
        var scroll = scroll(d, viewport, fields.size() * pitch);
        int label = viewport.x() + 3;
        int scrollbar = scroll.max() == 0 ? 0 : ScrollView.BAR + 3;
        int suffix = viewport.right() - scrollbar - 47;
        int value = suffix - 49;
        d.c.clip(viewport);
        for (int i = 0; i < fields.size(); i++) {
            var f = fields.get(i);
            int y = viewport.y() + i * pitch - scroll.offset();
            if (y + pitch <= viewport.y() || y >= viewport.bottom()) continue;
            if (d.m.width(f.unit()) > 46 || d.m.width(f.name()) + 2 > value - label) {
                throw new IllegalArgumentException("Setting too wide: " + f.name() + " at " + d.w);
            }
            d.skin.text(d.c, f.name(), label, y + 4, Palette.TEXT);
            d.skin.field(d.c, new Rect(value, y, 45, 15), f.value(), "", false);
            d.skin.text(d.c, f.unit(), suffix, y + 4, Palette.MUTED);
        }
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
    }

    private static void readings(GuiPrototypes.Door d, Rect r, Readout readout, boolean mass, Switch position) {
        var glass = d.well(r);
        var tabs = new Rect(glass.x() + 2, glass.y() + 2, glass.w() - 4, 18);
        buttons(d, tabs, readout.ordinal(), "Ports", "Hydraulics", "Integrity", "Solver");
        var view = new Rect(glass.x() + 2, tabs.bottom() + 3, glass.w() - 4, glass.bottom() - tabs.bottom() - 4);
        boolean compact = view.w() < 340;
        int height = switch (readout) {
            case PORTS -> (compact ? 24 : 12) * PORTS.size() + 90;
            case HYDRAULICS -> 60;
            case INTEGRITY -> 122;
            case SOLVER -> 108;
        };
        var scroll = scroll(d, view, height);
        int width = view.w() - (scroll.max() > 0 ? ScrollView.BAR + 3 : 0);
        int y = view.y() - scroll.offset();
        d.c.clip(view);
        switch (readout) {
            case PORTS -> ports(d, view.x(), y, width, compact, mass);
            case HYDRAULICS -> table(d, view.x(), y, width,
                    List.of(new String[]{"Hydraulics", "Design", "Actual"},
                            new String[]{"Total tray pressure drop", "21.8 kPa", "16.9 kPa"},
                            new String[]{"Peak tray flooding", "82 %", "88 %"},
                            new String[]{"Limiting tray", "28", "28"}));
            case INTEGRITY -> integrity(d, view.x(), y, width, position == Switch.OFF);
            case SOLVER -> solver(d, view.x(), y, width);
        }
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
    }

    private static ScrollView scroll(GuiPrototypes.Door d, Rect area, int height) {
        var scroll = new ScrollView();
        scroll.layout(area, area.right() - ScrollView.BAR, height);
        while (d.end && scroll.offset() < scroll.max()) scroll.wheel(area.x() + 1, area.y() + 1, -1);
        return scroll;
    }

    private static void ports(GuiPrototypes.Door d, int x, int y, int width, boolean compact, boolean mass) {
        var rows = new ArrayList<String[]>();
        rows.add(compact ? new String[]{"Port", "Set / expected", "Actual"}
                : new String[]{"Port", "Set / expected", "Actual", "Temp.", "Pressure", "Buffer fill"});
        for (var port : PORTS) {
            String set = (port.expected() ? "~" : "") + flow(port, port.actual() * 45 / 42.6, mass);
            String actual = flow(port, port.actual(), mass);
            if (compact) {
                rows.add(new String[]{port.name(), set, actual});
                rows.add(new String[]{port.temperature() + " °C  ·  " + port.pressure() + " kPa  ·  " + port.fill() + " % fill", "", ""});
            } else {
                rows.add(new String[]{port.name(), set, actual, port.temperature() + " °C",
                        port.pressure() + " kPa", port.fill() + " %"});
            }
        }
        int line = compact ? compactPorts(d, x, y, width, rows) : table(d, x, y, width, rows);
        d.c.text("~ Expected at set feed", x + 3, line + 1, Palette.MUTED);
        table(d, x, line + 14, width, List.of(new String[]{"Heat duties", "Requested", "Actual"},
                new String[]{"Condenser", "−8.51 MW", "−7.32 MW"},
                new String[]{"Pumparound 1", "−2.10 MW", "−1.81 MW"},
                new String[]{"Pumparound 2", "−3.05 MW", "−2.62 MW"},
                new String[]{"Fans", "168.2 kW", "144.7 kW"}));
    }

    private static String flow(Port port, double rate, boolean mass) {
        return mass ? String.format(Locale.ROOT, "%.0f kg/min", rate * port.molarMass())
                : String.format(Locale.ROOT, "%.1f kmol/min", rate);
    }

    private static int compactPorts(GuiPrototypes.Door d, int x, int y, int width, List<String[]> rows) {
        var primary = new ArrayList<String[]>();
        for (int i = 0; i < rows.size(); i++) if (i == 0 || i % 2 == 1) primary.add(rows.get(i));
        int[] widths = OperationColumn.widths(primary, width, d.m);
        for (int i = 0; i < primary.size(); i++) {
            var row = primary.get(i);
            if (i > 0 && i % 2 == 0) d.c.fill(x, y, x + width, y + 24, DialogColumns.BAND);
            int cell = x;
            for (int j = 0; j < row.length; j++) {
                int at = j == 0 ? x + 3 : cell + widths[j] - 3 - d.m.width(row[j]);
                d.c.text(row[j], at, y + 2, i == 0 ? Palette.MUTED : j == 0 ? Palette.TEXT : Palette.ACCENT);
                cell += widths[j];
            }
            if (i == 0) {
                d.c.hLine(x + 2, x + width - 2, y + 12, Palette.LINE);
                y += 14;
            } else {
                d.c.text(rows.get(i * 2)[0], x + 3, y + 13, Palette.MUTED);
                y += 24;
            }
        }
        return y;
    }

    private static void integrity(GuiPrototypes.Door d, int x, int y, int width, boolean stopped) {
        int next = table(d, x, y, width, List.of(new String[]{"Fouling", "Value"},
                new String[]{"Tray stack capacity", "88 % of clean"}));
        d.skin.button(d.c, new Rect(x + 3, next + 3, 74, 18), "Clean trays",
                stopped ? Skin.Press.REST : Skin.Press.OFF, false);
        table(d, x, next + 33, width, List.of(new String[]{"Corrosion", "Value"},
                new String[]{"Shell material", "Carbon steel"}, new String[]{"Wall allowance left", "81 %"},
                new String[]{"Wall loss rate", "0.38 mm/y"}));
    }

    private static void solver(GuiPrototypes.Door d, int x, int y, int width) {
        int next = table(d, x, y, width, List.of(new String[]{"Solver", "Last accepted solve"},
                new String[]{"Trigger", "Feed enthalpy"}, new String[]{"Initialization", "Warm start"},
                new String[]{"Table age", "45 s"}, new String[]{"Pending solve", "—"}));
        table(d, x, next + 8, width, List.of(new String[]{"Refused", "Requested", "Accepted"},
                new String[]{"Draw 3", "0.073 mol/mol", "0.067 mol/mol"}));
    }

    private static int table(GuiPrototypes.Door d, int x, int y, int width, List<String[]> rows) {
        int[] widths = OperationColumn.widths(rows, width, d.m);
        if (java.util.Arrays.stream(widths).sum() > width)
            throw new IllegalArgumentException("Table too wide at " + d.w + ": " + rows.getFirst()[0]);
        return OperationColumn.table(d.c, new Rect(x, y, width, rows.size() * 12 + 3), widths, rows, d.m);
    }
}
