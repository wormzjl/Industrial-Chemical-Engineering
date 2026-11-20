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

/** Drum overview design sheets. The process samples are illustrative. */
final class EquipmentOverviewPrototypes {
    private static final int GAS = 0xFF2B3944, ORGANIC = 0xFF775423, AQUEOUS = 0xFF245179;
    private static final int GOLD = 0xFFFFD595, BLUE = 0xFF9ACDF2;
    private static final int HEADER = 0xFF343C41, BAND = 0xFF293236;

    private EquipmentOverviewPrototypes() {}

    static List<GuiPrototypes.Prototype> sheets() {
        return List.of(
                new GuiPrototypes.Prototype("drum-overview-inventory", 464, 254, (d, s) -> overview(d, false, false), true),
                new GuiPrototypes.Prototype("drum-overview-feed", 608, 284, (d, s) -> overview(d, true, false), true),
                new GuiPrototypes.Prototype("drum-overview-vertical", 464, 254, (d, s) -> overview(d, false, true)),
                new GuiPrototypes.Prototype("drum-overview-minimum-a", 304, 224, (d, s) -> minimum(d, true), true),
                new GuiPrototypes.Prototype("drum-overview-minimum-b", 304, 224, (d, s) -> minimum(d, false)));
    }

    private static void frame(GuiPrototypes.Door d) {
        d.title("Drum");
        d.name("V-101", false);
        d.tabs(0, "Overview", "Accessories", "Datasheet");
        d.skin.status(d.c, new Rect(9, 52, d.w - 18, 9), "Operating", MUTED);
        d.footer(1, "Close", "Mole", "°C", "kPa", "/min");
    }

    private static void overview(GuiPrototypes.Door d, boolean feed, boolean vertical) {
        frame(d);
        int middleWidth = feed ? 168 : 120;
        Rect readings = new Rect(8, 68, feed ? 130 : 124, d.h - 107);
        Rect vessel = new Rect(readings.right() + 5, readings.y(), middleWidth, readings.h());
        Rect composition = new Rect(vessel.right() + 5, vessel.y(), d.w - 8 - vessel.right() - 5, vessel.h());
        readings(d, readings);
        figure(d, vessel, feed, vertical);
        composition(d, composition, feed);
    }

    private static void minimum(GuiPrototypes.Door d, boolean split) {
        frame(d);
        if (split) {
            tab(d, new Rect(8, 67, 54, 15), "Vessel", true);
            tab(d, new Rect(65, 67, 54, 15), "Readings", false);
            figure(d, new Rect(8, 85, 111, d.h - 124), false, false);
            composition(d, new Rect(124, 67, d.w - 132, d.h - 106), false);
        } else {
            tab(d, new Rect(8, 67, 94, 16), "Readings", false);
            tab(d, new Rect(105, 67, 94, 16), "Vessel", true);
            tab(d, new Rect(202, 67, 94, 16), "Composition", false);
            figure(d, new Rect(8, 86, d.w - 16, d.h - 125), false, false);
        }
    }

    private static void tab(GuiPrototypes.Door d, Rect box, String text, boolean active) {
        d.skin.button(d.c, box, text, active ? Skin.Press.CURRENT : Skin.Press.REST, false);
    }

    private static void readings(GuiPrototypes.Door d, Rect area) {
        var rows = List.of(
                GuiPrototypes.Door.group("Readings", null,
                        GuiPrototypes.Door.reading("temperature", "Temp.", "48.0", "°C"),
                        GuiPrototypes.Door.reading("pressure_top", "Top P", "250.0", "kPa"),
                        GuiPrototypes.Door.reading("pressure_bottom", "Base P", "258.7", "kPa")),
                GuiPrototypes.Door.group("Corrosion", null,
                        GuiPrototypes.Door.reading("rate", "Rate", "0.08", "mm/yr"),
                        GuiPrototypes.Door.reading("used", "Used", "12.0", "%"),
                        new Column.Line("Carbon steel", Palette.MUTED)));
        int height = Column.place(rows, area.x(), area.y(), area.w(), d.m, Column.Metrics.COMPACT).bounds().h();
        int width = height > area.h() ? area.w() - ScrollView.BAR - 3 : area.w();
        var column = Column.place(rows, area.x(), area.y(), width, d.m, Column.Metrics.COMPACT);
        var scroll = scroll(area, column.bounds().h(), d.end);
        d.c.clip(area);
        column.draw(d.c, -scroll.offset(), d.skin);
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
    }

    private static void figure(GuiPrototypes.Door d, Rect area, boolean feed, boolean vertical) {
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
        fillShell(d, shell, liquidY, aqueousY, area);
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

    private static void fillShell(GuiPrototypes.Door d, Shape shell, int liquid, int aqueous, Rect area) {
        var g = ((HeatDiagramRender.Java2dCanvas) d.c).graphics();
        var saved = g.getClip();
        g.clip(shell);
        g.setColor(new Color(GAS, true));
        g.fill(shell);
        g.setColor(new Color(ORGANIC, true));
        g.fillRect(area.x(), liquid, area.w(), area.bottom() - liquid);
        g.setColor(new Color(AQUEOUS, true));
        g.fillRect(area.x(), aqueous, area.w(), area.bottom() - aqueous);
        g.setColor(new Color(GOLD, true));
        g.drawLine(area.x(), liquid, area.right(), liquid);
        g.setColor(new Color(BLUE, true));
        g.drawLine(area.x(), aqueous, area.right(), aqueous);
        g.setClip(saved);
        g.setColor(new Color(MUTED, true));
        g.draw(shell);
    }

    private static void arrow(GuiPrototypes.Door d, int x, int y, int dx, int dy, int ink) {
        for (int step = 0; step < 3; step++) {
            for (int cross = -step; cross <= step; cross++) {
                int px = x - step * dx + cross * dy, py = y - step * dy + cross * dx;
                d.c.fill(px, py, px + 1, py + 1, ink);
            }
        }
    }


    private static void sensor(GuiPrototypes.Door d, int x, int y) {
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
        var selection = Map.of(new OperationReadouts.StreamKey(CompositionKind.FEED, 0), FluidPhase.ORGANIC);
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

    private record Stock(String id, String name, double kmol) {}

    /** The inventory variant of the column's stream card uses amounts in place of rates. */
    private static void inventory(GuiPrototypes.Door d, Rect box) {
        int x = box.x() + 3, end = box.right() - ScrollView.BAR - 3;
        int width = end - x;
        int top = box.y();
        d.c.fill(x, top, end, top + 16, HEADER);
        d.c.text("Inventory ▾", x + 3, top + 4, TEXT);
        tab(d, new Rect(end - 41, top + 1, 40, 14), "Copy", false);
        int y = top + 19;
        d.c.text("31.300 kmol", x + 3, y, ACCENT);
        if (box.h() < 115) {
            y += 12;
            tab(d, new Rect(x, y, width, 15), "Whole inventory ▾", false);
            y += 7;
        } else for (String[] row : List.of(new String[]{"Whole inventory", "Vapor 12%"}, new String[]{"Organic phase 74%", "Aqueous phase 14%"})) {
            y += 12;
            int half = (width - 2) / 2;
            for (int i = 0; i < 2; i++) {
                int at = x + i * (half + 2);
                var rect = new Rect(at, y, half, 18);
                boolean selected = row[i].equals("Whole inventory");
                d.c.fill(at, y, rect.right(), rect.bottom(), selected ? 0xFF354650 : 0xFF202A31);
                d.c.hLine(at, rect.right(), y, LINE);
                var captions = d.m.wrap(row[i], half - 4);
                int lineY = y + (18 - d.m.height() * captions.size()) / 2;
                for (String caption : captions) {
                    d.c.text(caption, at + (half - d.m.width(caption)) / 2, lineY, selected ? TEXT : MUTED);
                    lineY += d.m.height();
                }
            }
            y += 9;
        }
        int header = y + 13;
        d.c.text("Component", x + 2, header, MUTED);
        right(d, "Mole %", end - 37, header, MUTED);
        right(d, "kmol", end - 3, header, MUTED);
        d.c.hLine(x, end, header + 10, LINE);
        var stocks = new ArrayList<>(List.of(new Stock("crude_pc04", "Crude oil, NBP 182.9–231.5°C", 16.8),
                new Stock("Propane", "Propane", 3.04), new Stock("Water", "Water", 4.382),
                new Stock("crude_pc02", "Crude oil, NBP 84.3–134.5°C", 5.758),
                new Stock("Methane", "Methane", 1.32)));
        stocks.sort(java.util.Comparator.comparing(Stock::id, OperationReadouts.componentOrder(MaterialCatalog.bundled())));
        int nameWidth = width - 77;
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
            right(d, String.format(Locale.ROOT, "%.3f", stocks.get(i).kmol() * 100 / 31.3), end - 37, numberY, ACCENT);
            right(d, String.format(Locale.ROOT, "%.3f", stocks.get(i).kmol()), end - 3, numberY, ACCENT);
            y += rowHeight;
        }
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
    }

    private static void right(GuiPrototypes.Door d, String text, int right, int y, int ink) {
        d.c.text(text, right - d.m.width(text), y, ink);
    }

    private static ScrollView scroll(Rect area, int content, boolean end) {
        var scroll = new ScrollView();
        scroll.layout(area, area.right() - ScrollView.BAR, content);
        if (end) scroll.scrollTo(scroll.max());
        return scroll;
    }
}
