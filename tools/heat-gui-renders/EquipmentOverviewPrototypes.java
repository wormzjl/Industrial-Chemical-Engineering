import com.wormzjl.icheme.client.gui.common.CompositionPhase;
import com.wormzjl.icheme.client.gui.common.DeviceColumn;
import com.wormzjl.icheme.client.gui.common.InformationDetail;
import com.wormzjl.icheme.client.gui.common.OperationReadouts;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.science.fluid.network.VesselGeometry;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.plant.column.OperationView.Composition;
import com.wormzjl.icheme.science.plant.column.OperationView.CompositionKind;
import com.wormzjl.icheme.science.plant.column.OperationView.FluidPhase;
import com.wormzjl.icheme.science.plant.column.OperationView.Fraction;
import com.wormzjl.icheme.science.plant.column.OperationView.PhaseShare;
import com.wormzjl.icheme.science.plant.column.OperationView.ReadingSource;
import com.wormzjl.icheme.science.plant.column.OperationView.StreamState;
import java.awt.Color;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.wormzjl.icheme.client.gui.common.kit.Palette.ACCENT;
import static com.wormzjl.icheme.client.gui.common.kit.Palette.LINE;
import static com.wormzjl.icheme.client.gui.common.kit.Palette.MUTED;
import static com.wormzjl.icheme.client.gui.common.kit.Palette.TEXT;

/** Drum overview design sheets and the shared vessel preview panels. */
final class EquipmentOverviewPrototypes {
    private static final int GAS = 0xFF2B3944, ORGANIC = 0xFF775423, AQUEOUS = 0xFF245179;
    private static final int GOLD = 0xFFFFD595, BLUE = 0xFF9ACDF2;
    private static final int HEADER = 0xFF343C41, BAND = 0xFF293236;

    private EquipmentOverviewPrototypes() {}

    static List<GuiPrototypes.Prototype> sheets() {
        return List.of(
                new GuiPrototypes.Prototype("drum-overview-inventory", 464, 254, (d, s) -> overview(d, false, false, false), true),
                new GuiPrototypes.Prototype("drum-overview-feed", 608, 284, (d, s) -> overview(d, true, false, false), true),
                new GuiPrototypes.Prototype("drum-overview-vertical", 464, 254, (d, s) -> overview(d, false, true, false)),
                new GuiPrototypes.Prototype("drum-overview-unsettled", 608, 284, (d, s) -> overview(d, false, true, true)),
                new GuiPrototypes.Prototype("drum-overview-accessories", 464, 254, (d, s) -> overview(d, false, false, false, true), true),
                new GuiPrototypes.Prototype("drum-overview-accessories-minimum", 304, 224, (d, s) -> compactOverview(d, "accessory.blanket.group"), true),
                new GuiPrototypes.Prototype("drum-overview-accessories-safety-minimum", 304, 224, (d, s) -> compactOverview(d, "accessory.relief.group")),
                new GuiPrototypes.Prototype("drum-overview-minimum-a", 304, 224, (d, s) -> minimum(d, true), true),
                new GuiPrototypes.Prototype("drum-overview-minimum-b", 304, 224, (d, s) -> minimum(d, false)));
    }

    static final int OVERVIEW_TOP = 76;

    static void frame(GuiPrototypes.Door d, String title, String tag, String... tabs) {
        frame(d, title, tag, false, tabs);
    }

    private static void frame(GuiPrototypes.Door d, String title, String tag, boolean apply, String... tabs) {
        d.title(title);
        d.name(tag, false);
        d.tabs(0, tabs);
        d.skin.status(d.c, new Rect(14, 59, d.w - 28, 9), "Operating", MUTED);
        if (apply) d.footer(2, "Close", "Apply", "Mole", "°C", "kPa", "/min");
        else d.footer(1, "Close", "Mole", "°C", "kPa", "/min");
    }

    private static void overview(GuiPrototypes.Door d, boolean feed, boolean vertical, boolean mixed) {
        overview(d, feed, vertical, mixed, false);
    }

    private static void overview(GuiPrototypes.Door d, boolean feed, boolean vertical, boolean mixed, boolean focus) {
        frame(d, "Drum", "V-101", true, "Overview", "Datasheet");
        int middleWidth = feed || mixed ? 168 : 120;
        Rect readings = new Rect(8, OVERVIEW_TOP, feed ? 130 : 124, d.h - OVERVIEW_TOP - 39);
        Rect vessel = new Rect(readings.right() + 5, readings.y(), middleWidth, readings.h());
        Rect composition = new Rect(vessel.right() + 5, vessel.y(), d.w - 8 - vessel.right() - 5, vessel.h());
        readings(d, readings, focus ? "accessory.blanket.group" : "");
        figure(d, vessel, feed, vertical, mixed);
        composition(d, composition, feed);
    }

    private static void minimum(GuiPrototypes.Door d, boolean split) {
        if (split) {
            compactOverview(d, "");
            return;
        }
        frame(d, "Drum", "V-101", true, "Overview", "Datasheet");
        tab(d, new Rect(8, OVERVIEW_TOP, 94, 16), "Readings", false);
        tab(d, new Rect(105, OVERVIEW_TOP, 94, 16), "Vessel", true);
        tab(d, new Rect(202, OVERVIEW_TOP, 94, 16), "Composition", false);
        figure(d, new Rect(8, OVERVIEW_TOP + 19, d.w - 16, d.h - OVERVIEW_TOP - 58), false, false, false);
    }

    private static void compactOverview(GuiPrototypes.Door d, String focus) {
        frame(d, "Drum", "V-101", true, "Overview", "Datasheet");
        boolean settings = !focus.isEmpty();
        tab(d, new Rect(8, OVERVIEW_TOP, 54, 15), "Vessel", !settings);
        tab(d, new Rect(65, OVERVIEW_TOP, 54, 15), "Readings", settings);
        var side = new Rect(8, OVERVIEW_TOP + 18, 111, d.h - OVERVIEW_TOP - 57);
        if (settings) readings(d, side, focus);
        else figure(d, side, false, false, false);
        composition(d, new Rect(124, OVERVIEW_TOP, d.w - 132, d.h - OVERVIEW_TOP - 39), false);
    }

    static void tab(GuiPrototypes.Door d, Rect box, String text, boolean active) {
        d.skin.button(d.c, box, text, active ? Skin.Press.CURRENT : Skin.Press.REST, false);
    }

    private static void readings(GuiPrototypes.Door d, Rect area, String focus) {
        var texts = GuiPrototypes.TEXTS;
        var blanket = (Column.Group) DeviceColumn.blanketValve(true, "kPa", "250.0", "250.0", texts).getFirst();
        var rows = new ArrayList<Column.Row>();
        rows.add(GuiPrototypes.Door.group("Readings", null,
                GuiPrototypes.Door.reading("temperature", "Temperature", "48.0", "°C"),
                GuiPrototypes.Door.reading("pressure_top", "Top pressure", "250.0", "kPa"),
                GuiPrototypes.Door.reading("pressure_bottom", "Bottom pressure", "258.7", "kPa")));
        rows.add(new Column.Group(blanket.title(), texts.get("accessory.blanket.hint"), List.of(blanket.rows().getFirst())));
        rows.addAll(DeviceColumn.reliefValve(true, "kPa", "400.0", null, "0.0", "kg/min", false, texts));
        rows.add(GuiPrototypes.Door.group("Corrosion", null,
                GuiPrototypes.Door.reading("rate", "Rate", "0.08", "mm/yr"),
                GuiPrototypes.Door.reading("used", "Used", "12.0", "%"),
                new Column.Line("Carbon steel", Palette.MUTED)));
        drawReadings(d, area, rows, Map.of("blanket", "250.0", "relief", "400.0"), focus.isEmpty() ? "" : texts.get(focus));
    }

    static void drawReadings(GuiPrototypes.Door d, Rect area, List<Column.Group> rows) {
        drawReadings(d, area, rows, Map.of(), "");
    }

    private static void drawReadings(GuiPrototypes.Door d, Rect area, List<? extends Column.Row> rows,
                                     Map<String, String> values, String focus) {
        int height = Column.place(rows, area.x(), area.y(), area.w(), d.m, Column.Metrics.COMPACT).bounds().h();
        int width = height > area.h() ? area.w() - ScrollView.BAR - 3 : area.w();
        var column = Column.place(rows, area.x(), area.y(), width, d.m, Column.Metrics.COMPACT);
        var scroll = scroll(area, column.bounds().h(), d.end);
        if (!d.end && !focus.isEmpty()) {
            for (var placed : column.rows()) {
                if (placed.row() instanceof Column.Group group && group.title().equals(focus)) {
                    scroll.scrollTo(placed.rect().y() - area.y());
                    break;
                }
            }
        }
        d.c.clip(area);
        column.draw(d.c, -scroll.offset(), d.skin);
        for (var row : column.rows()) {
            if (row.row() instanceof Column.Field field) {
                var slot = row.slots().get(field.key());
                if (scroll.visible(slot)) d.skin.field(d.c, scroll.onScreen(slot), values.get(field.key()), "", false);
            }
        }
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
    }

    private static void figure(GuiPrototypes.Door d, Rect area, boolean feed, boolean vertical, boolean mixed) {
        var glass = d.well(area);
        int x = glass.x() + 4, width = glass.w() - 8;
        boolean compact = area.h() < 130;
        if (!compact) d.c.text("Vessel", x, glass.y() + 3, MUTED);
        var geometry = vertical
                ? VesselGeometry.round(VesselGeometry.Form.VERTICAL_DRUM, 2.4, 4.8, 0, 0)
                : VesselGeometry.round(VesselGeometry.Form.HORIZONTAL_DRUM, 2.4, 5.6, .84, .58);
        int shellTop = glass.y() + (compact ? 30 : 41);
        int bodyWidth = vertical ? 46 : Math.min(compact ? 126 : 144, width - 16);
        int bodyHeight = vertical ? 66 : Math.min(compact ? 32 : 44,
                (int) Math.round(bodyWidth * geometry.height() / (geometry.length() + geometry.diameter() / 2)));
        int left = glass.x() + (glass.w() - bodyWidth) / 2;
        int bottom = shellTop + bodyHeight;
        int bootX = left + bodyWidth * 39 / 100;
        double pxPerMeter = bodyHeight / geometry.height();
        double liquid = geometry.heightAt(geometry.volumeAt(vertical ? 2.80 : 1.05));
        double aqueous = geometry.heightAt(geometry.volumeAt(vertical ? .72 : -.18));
        int liquidY = bottom - (int) Math.round(liquid * pxPerMeter);
        int aqueousY = bottom - (int) Math.round(aqueous * pxPerMeter);
        int bootDepth = (int) Math.round(geometry.bootDepth() * pxPerMeter);
        int bootHalf = geometry.boot() ? Math.max(6, (int) Math.round(geometry.bootDiameter() * pxPerMeter / 2)) : 0;

        Area shell = vesselOutline(left, shellTop, bodyWidth, bodyHeight, vertical);
        if (geometry.boot()) {
            shell.add(new Area(new Rectangle2D.Double(bootX - bootHalf, bottom - 3, bootHalf * 2, bootDepth - 1)));
            shell.add(new Area(new Ellipse2D.Double(bootX - bootHalf, bottom + bootDepth - 9, bootHalf * 2, 9)));
        }
        double mixedHeight = 1.50;
        int mixedTop = mixed ? bottom - (int) Math.round(mixedHeight * pxPerMeter) : aqueousY;
        fillShell(d, shell, liquidY, mixedTop, aqueousY, area);
        int center = left + bodyWidth / 2;
        int vent = vertical ? center : left + bodyWidth - 22;
        int relief = vertical ? left + bodyWidth - 3 : vent - (compact ? 20 : 31);
        d.c.fill(vent - 2, shellTop - 13, vent + 2, shellTop + 1, MUTED);
        d.c.fill(vent - 3, shellTop - 13, vent + 4, shellTop - 12, MUTED);
        arrow(d, vent, shellTop - 17, 0, -1, MUTED);
        int vaporLabelX = vertical ? x : Math.min(vent - 13, glass.right() - d.m.width("Vapor out") - 3);
        d.c.text("Vapor out", vaporLabelX, shellTop - (compact ? 24 : 28), TEXT);
        d.c.fill(relief, shellTop - 9, relief + 2, shellTop + 2, MUTED);
        d.c.fill(relief - 3, shellTop - 10, relief + 5, shellTop - 8, Palette.WARN);
        d.c.text("PSV", vertical ? relief + 4 : relief - 15, shellTop - (compact ? 17 : 20), Palette.WARN);
        int blanket = left + (vertical ? 3 : 16);
        d.c.fill(blanket, shellTop - 7, blanket + 2, shellTop + 1, MUTED);
        d.c.fill(blanket - 2, shellTop - 8, blanket + 4, shellTop - 6, ACCENT);
        if (!compact) d.c.text("GB", blanket - 18, shellTop - (vertical ? 22 : 14), ACCENT);
        int feedY = shellTop + bodyHeight / 2 - (vertical ? 10 : 3);
        d.c.fill(x, feedY - 1, left + 7, feedY + 1, feed ? ACCENT : MUTED);
        arrow(d, left + 6, feedY, 1, 0, feed ? ACCENT : MUTED);
        d.c.text("Feed", x, feedY - 9, feed ? ACCENT : TEXT);
        int outletY = Math.min(bottom - (vertical ? 10 : 8), liquidY + 8);
        d.c.fill(left + bodyWidth - 6, outletY, glass.right() - 4, outletY + 1, GOLD);
        arrow(d, glass.right() - 4, outletY, 1, 0, GOLD);
        if (!compact) right(d, vertical ? "Liquid out" : "Organic out", glass.right() - 3, bottom + (vertical ? 5 : 15), GOLD);

        if (vertical) {
            d.c.text("Vapor", left + (bodyWidth - d.m.width("Vapor")) / 2, shellTop + 13, TEXT);
            d.c.text("Organic", left + (bodyWidth - d.m.width("Organic")) / 2, liquidY + 5, GOLD);
            d.c.text("Aqueous", x, bottom + 5, BLUE);
        } else {
            d.c.text("Vapor", center - d.m.width("Vapor") / 2, shellTop + 5, TEXT);
            if (bottom - liquidY >= 10)
                d.c.text("Organic", center - d.m.width("Organic") / 2, liquidY + 3, GOLD);
            int drainY = bottom + bootDepth;
            d.c.fill(bootX, drainY, bootX + 1, drainY + 5, BLUE);
            arrow(d, bootX, drainY + 5, 0, 1, BLUE);
            if (!compact) right(d, "Aqueous drain", glass.right() - 3, bottom + 42, BLUE);
        }

        String level = String.format(Locale.ROOT, "%.2f m", liquid);
        int ltX = vertical ? left - 1 : left + 12;
        int ltY = vertical ? liquidY : bottom + 5;
        if (!vertical) d.c.fill(ltX, liquidY + 1, ltX + 1, ltY, ACCENT);
        sensor(d, ltX, ltY);
        sensor(d, vertical ? left - 3 : left + 12, shellTop);
        if (vertical) {
            d.c.text("PT-1", x, shellTop - 12, ACCENT);
            d.c.text("LT-1", x, liquidY - 4, ACCENT);
            d.c.text(level, x, bottom + 17, GOLD);
        } else if (compact) {
            d.c.text(level, x, bottom + 8, GOLD);
            right(d, "Aqueous drain", glass.right() - 3, glass.bottom() - 12, BLUE);
        } else {
            d.c.text("PT-1", x, shellTop - 29, ACCENT);
            d.c.text("LT-1", x, bottom + 15, ACCENT);
            d.c.text(level, x, bottom + 26, GOLD);
        }
        if (mixed) {
            double volume = geometry.volumeAt(mixedHeight) - geometry.volumeAt(aqueous);
            int infoY = glass.bottom() - 13;
            d.c.fill(x, infoY, x + 4, infoY + 6, GOLD);
            d.c.fill(x + 4, infoY, x + 8, infoY + 6, BLUE);
            d.c.text(String.format(Locale.ROOT, "Unsettled liquids  %.2f m³", volume), x + 11, infoY - 1, TEXT);
        }
        if (feed) d.c.text("Feed  →  21.000 kmol/min", x, glass.bottom() - 12, ACCENT);
    }

    private static Area vesselOutline(int x, int y, int w, int h, boolean vertical) {
        int head = vertical ? Math.max(6, w / 4) : Math.max(8, h / 4);
        var shell = new Area(vertical ? new Rectangle2D.Double(x, y + head, w, h - 2 * head)
                : new Rectangle2D.Double(x + head, y, w - 2 * head, h));
        shell.add(new Area(vertical ? new Ellipse2D.Double(x, y, w, 2 * head) : new Ellipse2D.Double(x, y, 2 * head, h)));
        shell.add(new Area(vertical ? new Ellipse2D.Double(x, y + h - 2 * head, w, 2 * head)
                : new Ellipse2D.Double(x + w - 2 * head, y, 2 * head, h)));
        return shell;
    }

    static void fillShell(GuiPrototypes.Door d, Shape shell, int liquid, int aqueous, Rect area) {
        fillShell(d, shell, liquid, aqueous, aqueous, area);
    }

    private static void fillShell(GuiPrototypes.Door d, Shape shell, int liquid, int mixed, int aqueous, Rect area) {
        var g = ((HeatDiagramRender.Java2dCanvas) d.c).graphics();
        var saved = g.getClip();
        g.clip(shell);
        g.setColor(new Color(GAS, true));
        g.fill(shell);
        g.setColor(new Color(ORGANIC, true));
        g.fillRect(area.x(), liquid, area.w(), area.bottom() - liquid);
        g.setColor(new Color(AQUEOUS, true));
        g.fillRect(area.x(), aqueous, area.w(), area.bottom() - aqueous);
        if (mixed < aqueous) {
            g.setColor(new Color(0xFF514F42, true));
            g.fillRect(area.x(), mixed, area.w(), aqueous - mixed);
            var beforeHatch = g.getClip();
            g.clipRect(area.x(), mixed, area.w(), aqueous - mixed);
            g.setColor(new Color(0xFF89A6B5, true));
            for (int x = area.x() - (aqueous - mixed); x <= area.right(); x += 4)
                g.drawLine(x, aqueous, x + aqueous - mixed, mixed);
            g.setClip(beforeHatch);
        }
        g.setColor(new Color(GOLD, true));
        g.drawLine(area.x(), liquid, area.right(), liquid);
        g.setColor(new Color(BLUE, true));
        g.drawLine(area.x(), aqueous, area.right(), aqueous);
        g.setClip(saved);
        g.setColor(new Color(MUTED, true));
        g.draw(shell);
    }

    static void arrow(GuiPrototypes.Door d, int x, int y, int dx, int dy, int ink) {
        for (int step = 0; step < 3; step++) {
            for (int cross = -step; cross <= step; cross++) {
                int px = x - step * dx + cross * dy, py = y - step * dy + cross * dx;
                d.c.fill(px, py, px + 1, py + 1, ink);
            }
        }
    }

    static void sensor(GuiPrototypes.Door d, int x, int y) {
        d.c.fill(x - 2, y - 2, x + 3, y + 3, ACCENT);
        d.c.fill(x - 1, y - 1, x + 2, y + 2, GAS);
    }

    private static void composition(GuiPrototypes.Door d, Rect area, boolean feed) {
        var box = d.well(area);
        int heading = area.h() >= 130 ? 15 : 3;
        if (heading == 15) d.c.text("Composition", box.x() + 4, box.y() + 3, MUTED);
        Rect list = new Rect(box.x() + 2, box.y() + heading, box.w() - 4, box.h() - heading - 2);
        if (feed) stream(d, list);
        else inventory(d, list);
    }

    /** The selected feed stream uses the current column renderer, including the phase table and flow columns. */
    private static void stream(GuiPrototypes.Door d, Rect box) {
        var fractions = List.of(new Fraction("Methane", .125, .02), new Fraction("Propane", .15, .073),
                new Fraction("Water", .225, .045), new Fraction("crude_pc04", .5, .862));
        var organic = List.of(new Fraction("Propane", .075 / .575, .045 / .907), new Fraction("crude_pc04", .5 / .575, .862 / .907));
        var state = new StreamState(321.15, 250_000, ReadingSource.NOZZLE, List.of(
                new PhaseShare(FluidPhase.VAPOR, .20, .048, List.of(new Fraction("Methane", .625, .020 / .048), new Fraction("Propane", .375, .028 / .048))),
                new PhaseShare(FluidPhase.ORGANIC, .575, .907, organic),
                new PhaseShare(FluidPhase.AQUEOUS, .225, .045, List.of(new Fraction("Water", 1, 1)))), 350, 31.5);
        var view = OperationPrototypes.crude(0, 0, 0).withReadings(
                List.of(new Composition(CompositionKind.FEED, 0, fractions, state)), null, null);
        var selection = Map.of(new OperationReadouts.StreamKey(CompositionKind.FEED, 0), CompositionPhase.ORGANIC);
        Rect lines = new Rect(box.x(), box.y(), box.w() - ScrollView.BAR - 2, box.h());
        var catalog = MaterialCatalog.bundled();
        var reading = OperationReadouts.layout(OperationReadouts.Page.COMPOSITIONS, view, OperationPrototypes.UNITS,
                GuiPrototypes.DIALOG, lines.w(), d.m, InformationDetail.NORMAL, OperationReadouts.Group.INPUT,
                id -> catalog.name(id).english().replace(" (estimated)", ""), null, selection, true);
        var scroll = scroll(box, reading.height(), d.end);
        d.c.clip(box);
        reading.draw(d.c, lines, scroll.offset(), d.m, d.skin, null);
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
    }

    record Stock(String id, String name, double kmol) {}

    /** The inventory variant of the column's stream card uses amounts in place of rates. */
    private static void inventory(GuiPrototypes.Door d, Rect box) {
        var stocks = List.of(new Stock("crude_pc04", "Crude oil, NBP 182.9–231.5°C", 16.8),
                new Stock("Propane", "Propane", 3.04), new Stock("Water", "Water", 4.382),
                new Stock("crude_pc02", "Crude oil, NBP 84.3–134.5°C", 5.758),
                new Stock("Methane", "Methane", 1.32));
        inventory(d, box, stocks, List.of("Vapor 12%", "Organic phase 74%", "Aqueous phase 14%"));
    }

    static void inventory(GuiPrototypes.Door d, Rect box, List<Stock> components, List<String> phases) {
        var stocks = new ArrayList<>(components);
        stocks.sort(java.util.Comparator.comparing(Stock::id, OperationReadouts.componentOrder(MaterialCatalog.bundled())));
        double total = stocks.stream().mapToDouble(Stock::kmol).sum();
        String amountFormat = total >= 100 ? "%.1f" : "%.3f";
        int x = box.x() + 3, end = box.right() - ScrollView.BAR - 3;
        int width = end - x;
        int top = box.y();
        d.c.fill(x, top, end, top + 16, HEADER);
        d.c.text("Inventory ▾", x + 3, top + 4, TEXT);
        tab(d, new Rect(end - 41, top + 1, 40, 14), "Copy", false);
        int y = top + 19;
        d.c.text(String.format(Locale.ROOT, amountFormat, total) + " kmol", x + 3, y, ACCENT);
        if (d.w < 400) {
            y += 12;
            tab(d, new Rect(x, y, width, 15), "Whole inventory ▾", false);
            y += 7;
        } else {
            var choices = new ArrayList<String>();
            choices.add("Whole inventory");
            choices.addAll(phases);
            for (int start = 0; start < choices.size(); start += 2) {
                y += 12;
                int count = Math.min(2, choices.size() - start);
                int half = count == 1 ? width : (width - 2) / 2;
                for (int i = 0; i < count; i++) {
                    int at = x + i * (half + 2);
                    var rect = new Rect(at, y, half, 18);
                    boolean selected = start + i == 0;
                    d.c.fill(at, y, rect.right(), rect.bottom(), selected ? 0xFF354650 : 0xFF202A31);
                    d.c.hLine(at, rect.right(), y, LINE);
                    var captions = d.m.wrap(choices.get(start + i), half - 4);
                    int lineY = y + (18 - d.m.height() * captions.size()) / 2;
                    for (String caption : captions) {
                        d.c.text(caption, at + (half - d.m.width(caption)) / 2, lineY, selected ? TEXT : MUTED);
                        lineY += d.m.height();
                    }
                }
                y += 9;
            }
        }
        int header = y + 13;
        var shares = stocks.stream().map(stock -> String.format(Locale.ROOT, "%.3f", stock.kmol() * 100 / total)).toList();
        var amounts = stocks.stream().map(stock -> String.format(Locale.ROOT, amountFormat, stock.kmol())).toList();
        int amountRight = end - 3;
        int shareRight = amountRight - cellWidth(d, "kmol", amounts) - 7;
        int nameWidth = shareRight - cellWidth(d, "Mole %", shares) - x - 6;
        String nameHeading = d.m.width("Component") <= nameWidth ? "Component" : "Species";
        d.c.text(nameHeading, x + 2, header, MUTED);
        right(d, "Mole %", shareRight, header, MUTED);
        right(d, "kmol", amountRight, header, MUTED);
        d.c.hLine(x, end, header + 10, LINE);
        var names = new ArrayList<>(stocks.stream().map(stock -> d.m.wrap(stock.name(), nameWidth)).toList());
        var stacked = stocks.stream().map(stock -> java.util.Arrays.stream(stock.name().split(" "))
                .anyMatch(word -> d.m.width(word) > nameWidth)).toList();
        for (int i = 0; i < stocks.size(); i++)
            if (stacked.get(i)) names.set(i, d.m.wrap(stocks.get(i).name(), width - 6));
        Rect table = new Rect(x, header + 11, box.right() - x, Math.max(0, box.bottom() - header - 11));
        int height = 0;
        for (int i = 0; i < names.size(); i++) height += 2 + (names.get(i).size() + (stacked.get(i) ? 1 : 0)) * 10;
        var scroll = scroll(table, height, d.end);
        y = table.y() - scroll.offset();
        d.c.clip(table);
        for (int i = 0; i < stocks.size(); i++) {
            int numberY = stacked.get(i) ? y + names.get(i).size() * 10 + 1 : y + 1;
            int rowHeight = 2 + (names.get(i).size() + (stacked.get(i) ? 1 : 0)) * 10;
            if (i % 2 == 1) d.c.fill(x, y, end, y + rowHeight, BAND);
            for (int line = 0; line < names.get(i).size(); line++)
                d.c.text(names.get(i).get(line), x + 2, y + line * 10 + 1, TEXT);
            right(d, shares.get(i), shareRight, numberY, ACCENT);
            right(d, amounts.get(i), amountRight, numberY, ACCENT);
            y += rowHeight;
        }
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
    }

    private static int cellWidth(GuiPrototypes.Door d, String heading, List<String> values) {
        return Math.max(d.m.width(heading), values.stream().mapToInt(d.m::width).max().orElse(0));
    }

    static void right(GuiPrototypes.Door d, String text, int right, int y, int ink) {
        d.c.text(text, right - d.m.width(text), y, ink);
    }

    private static ScrollView scroll(Rect area, int content, boolean end) {
        var scroll = new ScrollView();
        scroll.layout(area, area.right() - ScrollView.BAR, content);
        if (end) scroll.scrollTo(scroll.max());
        return scroll;
    }
}
