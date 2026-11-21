import com.wormzjl.icheme.client.gui.common.CompositionCard;
import com.wormzjl.icheme.client.gui.common.CompositionPhase;
import com.wormzjl.icheme.client.gui.common.CompositionTable;
import com.wormzjl.icheme.client.gui.common.OperationReadouts;
import com.wormzjl.icheme.client.gui.common.VesselOverview;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.RotarySwitch;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import java.util.Comparator;
import java.util.List;

/** Design previews for a shell-and-tube exchanger and its constructor-selected bypass piping. */
final class ExchangerOverviewPrototypes {
    private static final String PREFIX = "exchanger-overview-design-";
    private static final int TUBE = 0xff76cbd2, SHELL = 0xffe6ac68;
    private static final int STEEL = 0xff32434d, EDGE = 0xff82959e;

    private ExchangerOverviewPrototypes() {}

    static List<GuiPrototypes.Prototype> sheets() {
        return List.of(
                overview("standard", 464, 254, false),
                overview("minimum", 320, 240, false),
                overview("minimum-diagram", 320, 240, true),
                overview("tall", 620, 470, false),
                constructionSheet(true),
                constructionSheet(false));
    }

    private static GuiPrototypes.Prototype overview(String size, int width, int height, boolean diagram) {
        return new GuiPrototypes.Prototype(PREFIX + size, width, height, (d, skin) -> {
            d.title("Shell-and-tube exchanger");
            d.name("E-104", true);
            d.tabs(0, "Overview", "Datasheet");
            d.status("Operating", Palette.MUTED);
            d.footer(2, "Close", "Apply", "Mass", "°C", "kPa", "/min");

            var places = VesselOverview.layout(d.w, d.h);
            if (places.compact()) {
                EquipmentOverviewPrototypes.tab(d, places.readingsTab(), "Readings", !diagram);
                EquipmentOverviewPrototypes.tab(d, places.vesselTab(), "Diagram", diagram);
            }
            if (!places.compact() || !diagram) readings(d, places.readings());
            if (!places.compact() || diagram) diagram(d, places.figure());
            streams(d, places.composition(), places.compact());
        }, !diagram && height < 300);
    }

    private static void readings(GuiPrototypes.Door d, Rect area) {
        var rows = List.of(
                group("Thermal trim",
                        new Column.Selector("Thermal trim", new Column.Button("manual", "Manual", true, null),
                                new Column.Button("auto", "Auto", true, null, true)),
                        new Column.Gap(4),
                        new Column.Buttons(List.of(
                                new Column.Button("temperature", "Outlet T", true, null, true),
                                new Column.Button("duty", "Duty", true, null, false))),
                        new Column.Gap(2),
                        new Column.Field("target", "Tube T set", "°C", null)),
                group("Tube readings",
                        meter("Outlet T", "146.8", "°C"), meter("Inlet T", "102.0", "°C"),
                        meter("Duty", "630", "kW"), meter("ΔP", "22.0", "kPa")),
                group("Bypass", meter("Flow share", "18.0", "%"), meter("Branch flow", "64.8", "kg/min")),
                group("Fouling", meter("Resistance", "0.18", "m²K/kW")),
                group("Corrosion", meter("Corrosion", "1.2", "%"), meter("Rate", "0.05", "mm/y")));
        var column = Column.place(rows, area.x(), area.y(), area.w(), d.m, Column.Metrics.COMPACT);
        int width = area.w();
        boolean overflow = column.bounds().h() > area.h();
        if (overflow) {
            width -= ScrollView.BAR + 4;
            column = Column.place(rows, area.x(), area.y(), width, d.m, Column.Metrics.COMPACT);
        }
        var clip = new Rect(area.x() - 2, area.y(), width + 4, area.h());
        var scroll = new ScrollView();
        scroll.layout(clip, area.x() + width + 3, column.bounds().h());
        if (d.end) scroll.scrollTo(scroll.max());
        d.c.clip(clip);
        column.draw(d.c, -scroll.offset(), d.skin);
        for (var placed : column.rows()) {
            if (placed.row() instanceof Column.Selector selector) {
                var slot = scroll.onScreen(placed.rect());
                RotarySwitch.draw(d.c, d.skin, slot, selector.state(false), selector.off().text(), selector.on().text(), false);
            } else if (placed.row() instanceof Column.Field field) {
                d.skin.field(d.c, scroll.onScreen(placed.slots().get(field.key())), "148.0", "", false);
            } else if (placed.row() instanceof Column.Buttons buttons) {
                for (var button : buttons.buttons())
                    d.skin.button(d.c, scroll.onScreen(placed.slots().get(button.key())), button.text(),
                            button.latched() ? Skin.Press.CURRENT : Skin.Press.REST, false);
            }
        }
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
    }

    private static Column.Group group(String name, Column.Row... rows) {
        return new Column.Group(name, null, List.of(rows), 24, true);
    }

    private static Column.Reading meter(String label, String value, String unit) {
        return GuiPrototypes.Door.reading(label, label, value, unit);
    }

    private static void diagram(GuiPrototypes.Door d, Rect area) {
        var glass = d.well(area);
        int x = glass.x() + glass.w() / 2, y = glass.y() + glass.h() / 2;
        int halfWidth = Math.min(52, (glass.w() - 38) / 2);
        boolean shortPane = glass.h() < 112;
        int top = y - (shortPane ? 27 : 36), bottom = y + (shortPane ? 25 : 35);
        int branch = shortPane ? 17 : 22;
        int left = x - halfWidth, right = x + halfWidth;
        int tube = left + 11, shellIn = right - 12, shellOut = left + 33;
        body(d, left, right, y, 22);
        line(d, TUBE, tube, top, tube, y - 10);
        line(d, TUBE, tube, y + 11, tube, bottom);
        arrow(d, tube, top, true, TUBE);
        arrow(d, tube, bottom - 6, true, TUBE);
        line(d, TUBE, tube, y - branch, left - 8, y - branch, left - 8, y + branch, tube, y + branch);
        valve(d, left - 8, y, false, TUBE);
        line(d, SHELL, shellIn, top + 4, shellIn, y - 10);
        line(d, SHELL, shellOut, y + 11, shellOut, bottom);
        arrow(d, shellIn, y - 15, false, SHELL);
        arrow(d, shellOut, bottom, false, SHELL);
        d.c.text("Tube out", left - 6, top - 11, TUBE);
        d.c.text("Shell in", shellIn - 21, top, SHELL);
        d.c.text("Tube in", left - 6, bottom + 2, TUBE);
        d.c.text("Shell out", shellOut + 4, bottom - 10, SHELL);
        if (!shortPane) center(d, "630 kW", x, bottom + 15, Palette.ACCENT);
    }

    private static void streams(GuiPrototypes.Door d, Rect area, boolean compact) {
        var glass = d.well(area);
        center(d, "Composition", glass.x() + glass.w() / 2, glass.y() + 7, Palette.MUTED);
        EquipmentOverviewPrototypes.tab(d, new Rect(glass.x() + 4, glass.y() + 3, 18, 16), "‹", false);
        EquipmentOverviewPrototypes.tab(d, new Rect(glass.right() - 22, glass.y() + 3, 18, 16), "›", false);
        var bounds = new Rect(glass.x() + 2, glass.y() + 21, glass.w() - 4, glass.h() - 22);
        var table = new Rect(bounds.x(), bounds.y(), bounds.w() - ScrollView.BAR - 2, bounds.h());
        var cards = List.of(card("Tube outlet", "360 kg/min", "146.8 °C", "428 kPa", TUBE, true),
                card("Tube inlet", "360 kg/min", "102.0 °C", "450 kPa", TUBE, true),
                card("Shell inlet", "690 kg/min", "164.0 °C", "1,100 kPa", SHELL, false),
                card("Shell outlet", "690 kg/min", "151.1 °C", "1,078 kPa", SHELL, false));
        var layout = CompositionCard.layout(cards, table.w(), d.m, compact || CompositionCard.compactFor(table.w()));
        var scroll = new ScrollView();
        scroll.layout(bounds, bounds.right() - ScrollView.BAR, layout.height());
        if (d.end) scroll.scrollTo(scroll.max());
        d.c.clip(bounds);
        layout.draw(d.c, table, scroll.offset(), d.m, d.skin, null);
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
    }

    private static CompositionCard<String, CompositionPhase> card(String name, String flow, String temperature,
                                                                   String pressure, int colour, boolean tube) {
        var header = new CompositionCard.Header(name, flow, temperature, pressure, "", colour, "");
        var phases = List.of(new CompositionCard.Phase<CompositionPhase>(null, "Whole stream", "", "", true),
                new CompositionCard.Phase<>(tube ? CompositionPhase.ORGANIC : CompositionPhase.AQUEOUS,
                        tube ? "Organic phase" : "Aqueous phase", "100%", "", true));
        var components = tube ? List.of(new CompositionTable.Component("N-decane", .32, "115.2"),
                new CompositionTable.Component("N-dodecane", .43, "154.8"),
                new CompositionTable.Component("N-tetradecane", .25, "90.0"))
                : List.of(new CompositionTable.Component("Water", 1, "690.0"));
        var table = CompositionTable.components("Component", "Mass %", "kg/min", components, id -> id,
                Comparator.naturalOrder());
        return new CompositionCard<>(name, header, phases, null, "", new CompositionCard.Copy("Copy", "", true), table, List.of());
    }

    private static GuiPrototypes.Prototype constructionSheet(boolean tube) {
        String side = tube ? "tube" : "shell";
        return new GuiPrototypes.Prototype(PREFIX + "construction-" + side, 464, 254, (d, skin) -> construction(d, tube));
    }

    private static void construction(GuiPrototypes.Door d, boolean tube) {
        d.title("Shell-and-tube exchanger");
        d.name(tube ? "E-104" : "E-105", true);
        d.column(List.of(group("Bypass piping",
                        new Column.Choice("None", null, false, "none"),
                        new Column.Choice("Tube side", null, tube, "tube"),
                        new Column.Choice("Shell side", null, !tube, "shell")),
                group("Exchanger",
                        new Column.Setting("shell", "Shell ID", "1.50", "m", null, true),
                        new Column.Setting("length", "Tube length", "6.00", "m", null, true),
                        new Column.Setting("support", "Support", "2.00", "m", null, true))),
                10, 38, 148, java.util.Map.of());
        d.footer(2, "Back", "Build");
        var glass = d.well(new Rect(166, 37, 290, d.h - 80));
        elevation(d, glass, glass.y() + 50, tube);
        footprint(d, glass, glass.y() + 127, tube);
    }

    private static void elevation(GuiPrototypes.Door d, Rect area, int y, boolean tube) {
        int left = area.x() + 58, right = area.right() - 32;
        int colour = tube ? TUBE : SHELL;
        int bottom = left + (tube ? 18 : 55), top = tube ? bottom : right - 19;
        int lowerReturn = bottom + 21, upperReturn = tube ? left + 94 : right - 47;
        body(d, left, right, y, 22);
        line(d, colour, top, y - 28, top, y - 11);
        line(d, colour, bottom, y + 11, bottom, y + 27);
        line(d, colour, top, y - 22, upperReturn, y - 22, upperReturn, y + 4,
                lowerReturn, y + 4, lowerReturn, y + 22, bottom, y + 22);
        d.c.fill(top - 1, y - 23, top + 2, y - 20, colour);
        d.c.fill(bottom - 1, y + 21, bottom + 2, y + 24, colour);
        int valve = (lowerReturn + upperReturn) / 2 - 8;
        valve(d, valve, y + 4, true, colour);
        d.c.outline(valve + 12, y, 8, 9, colour);
        arrow(d, top, y - 25, tube, colour);
        arrow(d, bottom, y + 25, tube, colour);
        d.c.text(tube ? "Tube side elevation" : "Shell side elevation", area.x() + 9, y - 46, colour);
        d.c.text(tube ? "In" : "Out", bottom + 5, y + 23, colour);
        d.c.text(tube ? "Out" : "In", top + 5, y - 34, colour);
        d.c.text("Valve + meter", valve - 12, y + 12, Palette.TEXT);
    }

    private static void footprint(GuiPrototypes.Door d, Rect area, int y, boolean tube) {
        int left = area.x() + 58, right = area.right() - 32;
        int colour = tube ? TUBE : SHELL;
        d.c.hLine(area.x() + 8, area.right() - 9, y - 36, Palette.LINE);
        d.c.text("Plan view", area.x() + 9, y - 29, Palette.MUTED);
        d.c.fill(left, y - 9, right, y + 10, STEEL);
        d.c.outline(left, y - 9, right - left, 19, EDGE);
        d.c.vLine(left + 23, y - 9, y + 10, EDGE);
        d.c.vLine(right - 7, y - 9, y + 10, EDGE);
        center(d, "Channel", left - 23, y - 4, Palette.MUTED);
        center(d, "Rear", right + 15, y - 4, Palette.MUTED);
        int rail = y + (tube ? -19 : 19);
        int edge = y + (tube ? -9 : 9);
        int start = left + (tube ? 18 : 55), end = tube ? left + 94 : right - 19;
        line(d, colour, start, edge, start, rail, end, rail);
        if (tube) {
            d.c.text("Inlet and outlet align in plan", left + 4, y + 19, Palette.MUTED);
        } else {
            line(d, colour, end, rail, end, edge);
        }
    }

    private static void arrow(GuiPrototypes.Door d, int x, int y, boolean up, int colour) {
        int tail = y + (up ? 3 : -3);
        line(d, colour, x - 2, tail, x, y, x + 2, tail);
    }

    private static void body(GuiPrototypes.Door d, int left, int right, int y, int height) {
        int half = height / 2;
        d.c.fill(left, y - half, right, y + half, STEEL);
        d.c.outline(left, y - half, right - left, height, EDGE);
        d.c.vLine(left + 23, y - half, y + half, EDGE);
        d.c.vLine(right - 7, y - half, y + half, EDGE);
        d.c.fill(left + 25, y + half, left + 30, y + half + 5, EDGE);
        d.c.fill(right - 22, y + half, right - 17, y + half + 5, EDGE);
    }

    private static void valve(GuiPrototypes.Door d, int x, int y, boolean horizontal, int colour) {
        d.c.fill(x - 4, y - 4, x + 5, y + 5, 0xff131a1e);
        if (horizontal) {
            line(d, colour, x - 4, y - 3, x + 4, y + 3, x + 4, y - 3, x - 4, y + 3, x - 4, y - 3);
        } else {
            line(d, colour, x - 3, y - 4, x + 3, y + 4, x - 3, y + 4, x + 3, y - 4, x - 3, y - 4);
        }
    }

    private static void line(GuiPrototypes.Door d, int colour, int... points) {
        var painter = new FlowsheetPainter(d.c, 0, 0, 1, 1);
        for (int i = 2; i < points.length; i += 2)
            painter.line(points[i - 2], points[i - 1], points[i], points[i + 1], colour);
    }

    private static void center(GuiPrototypes.Door d, String text, int x, int y, int colour) {
        d.c.text(text, x - d.m.width(text) / 2, y, colour);
    }
}
