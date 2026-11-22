import com.wormzjl.icheme.client.gui.common.kit.Column;

import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.fluid.network.VesselGeometry;
import java.awt.geom.Ellipse2D;
import java.util.List;
import java.util.Locale;


import static com.wormzjl.icheme.client.gui.common.kit.Palette.ACCENT;
import static com.wormzjl.icheme.client.gui.common.kit.Palette.MUTED;
import static com.wormzjl.icheme.client.gui.common.kit.Palette.TEXT;

/** Floating-roof tank and storage sphere overview designs with illustrative inventory. */
final class StorageOverviewPrototypes {
    private static final int ORGANIC = 0xFF775423, AQUEOUS = 0xFF245179, STEEL = 0xFF607481;
    private static final int GOLD = 0xFFFFD595, BLUE = 0xFF9ACDF2;

    private StorageOverviewPrototypes() {}

    @FunctionalInterface
    private interface Drawing {
        void draw(GuiPrototypes.Door door, Rect box, boolean compact);
    }

    static List<GuiPrototypes.Prototype> sheets() {
        return List.of(
                new GuiPrototypes.Prototype("storage-overview-floating-roof", 464, 254, (d, s) -> floating(d), true),
                new GuiPrototypes.Prototype("storage-overview-sphere", 464, 254, (d, s) -> sphere(d), true),
                new GuiPrototypes.Prototype("storage-overview-floating-roof-minimum", 304, 224, (d, s) -> floating(d), true),
                new GuiPrototypes.Prototype("storage-overview-sphere-minimum", 304, 224, (d, s) -> sphere(d), true));
    }

    private static void floating(GuiPrototypes.Door d) {
        overview(d, "Floating-roof tank", "TK-101",
                readings("21.0", "101.3", "135.0", "0.06", "9.0"),
                List.of(
                        new EquipmentOverviewPrototypes.Stock("Water", "Water", 1045),
                        new EquipmentOverviewPrototypes.Stock("crude_pc04", "Crude oil, NBP 182.9–231.5°C", 800),
                        new EquipmentOverviewPrototypes.Stock("crude_pc06", "Crude oil, NBP 280.3–329.1°C", 560),
                        new EquipmentOverviewPrototypes.Stock("crude_pc08", "Crude oil, NBP 377.9–450.0°C", 120)),
                List.of("Organic phase 58.6%", "Aqueous phase 41.4%"), StorageOverviewPrototypes::drawFloating);
    }

    private static void sphere(GuiPrototypes.Door d) {
        overview(d, "Storage sphere", "TK-102",
                readings("24.0", "620.0", "634.2", "0.04", "7.0"),
                List.of(
                        new EquipmentOverviewPrototypes.Stock("Propane", "Propane", 328),
                        new EquipmentOverviewPrototypes.Stock("Isobutane", "Isobutane", 32),
                        new EquipmentOverviewPrototypes.Stock("N-butane", "N-butane", 177)),
                List.of("Vapor 3.2%", "Organic phase 96.8%"), StorageOverviewPrototypes::drawSphere);
    }

    private static void overview(GuiPrototypes.Door d, String title, String tag, List<Column.Group> readings,
                                 List<EquipmentOverviewPrototypes.Stock> stocks, List<String> phases,
                                 Drawing figure) {
        EquipmentOverviewPrototypes.frame(d, title, tag, "Overview", "Datasheet");
        int top = EquipmentOverviewPrototypes.OVERVIEW_TOP;
        int height = d.h - top - 39;
        boolean compact = d.w < 400;
        Rect drawing;
        Rect panel;
        if (compact) {
            EquipmentOverviewPrototypes.tab(d, new Rect(8, top, 54, 15), "Vessel", true);
            EquipmentOverviewPrototypes.tab(d, new Rect(65, top, 54, 15), "Readings", false);
            drawing = new Rect(8, top + 18, 111, height - 18);
            panel = new Rect(124, top, d.w - 132, height);
        } else {
            Rect meters = new Rect(8, top, 124, height);
            EquipmentOverviewPrototypes.drawReadings(d, meters, readings);
            drawing = new Rect(meters.right() + 5, top, 120, height);
            panel = new Rect(drawing.right() + 5, top, d.w - drawing.right() - 13, height);
        }
        figure.draw(d, d.well(drawing), compact);
        var glass = d.well(panel);
        int heading = compact ? 3 : 15;
        if (!compact) d.c.text("Composition", glass.x() + 4, glass.y() + 3, MUTED);
        EquipmentOverviewPrototypes.inventory(d,
                new Rect(glass.x() + 2, glass.y() + heading, glass.w() - 4, glass.h() - heading - 2), stocks, phases);
    }

    private static List<Column.Group> readings(String temperature, String top, String bottom, String rate, String used) {
        return List.of(
                GuiPrototypes.Door.group("Readings", null,
                        GuiPrototypes.Door.reading("temperature", "Temp.", temperature, "°C"),
                        GuiPrototypes.Door.reading("top", "Top P", top, "kPa"),
                        GuiPrototypes.Door.reading("bottom", "Base P", bottom, "kPa")),
                GuiPrototypes.Door.group("Corrosion", null,
                        GuiPrototypes.Door.reading("rate", "Rate", rate, "mm/yr"),
                        GuiPrototypes.Door.reading("used", "Used", used, "%"),
                        new Column.Line("Carbon steel", MUTED)));
    }

    private static void drawFloating(GuiPrototypes.Door d, Rect box, boolean compact) {
        if (!compact) d.c.text("Vessel", box.x() + 4, box.y() + 3, MUTED);
        var geometry = VesselGeometry.round(VesselGeometry.Form.CYLINDER, 10, 6, 0, 0);
        double liquid = geometry.heightAt(geometry.volumeAt(4.2));
        double aqueous = geometry.heightAt(geometry.volumeAt(.24));
        int l = box.x() + 19, r = box.right() - 28;
        int top = box.y() + (compact ? 16 : 31);
        int h = compact ? 34 : 48;
        int bottom = top + h, center = (l + r) / 2;
        int roof = bottom - (int)Math.round(h * liquid / 7);
        int water = bottom - (int)Math.round(h * aqueous / 7);
        int overflow = bottom - (int)Math.round(h * 6.5 / 7);

        d.c.fill(l + 1, roof, r, water, ORGANIC);
        d.c.fill(l + 1, water, r, bottom, AQUEOUS);
        d.c.hLine(l - 3, r + 3, bottom, STEEL);
        d.c.hLine(l - 5, r + 5, bottom + 2, STEEL);
        d.c.vLine(l, top, bottom + 1, MUTED);
        d.c.vLine(r, top, bottom + 1, MUTED);
        d.c.hLine(l - 3, l + 6, top, MUTED);
        d.c.hLine(r - 6, r + 3, top, MUTED);
        d.c.hLine(l + 1, r, roof, GOLD);
        d.c.hLine(l + 1, r, roof - 1, MUTED);
        center(d, "Roof", center, roof - 11, TEXT);
        center(d, "Organic", center, roof + 3, GOLD);

        d.c.hLine(box.x() + 4, l, overflow, STEEL);
        d.c.vLine(box.x() + 4, overflow - 2, overflow + 3, MUTED);
        d.c.text("Overflow", box.x() + 4, top - 11, MUTED);

        int gauge = r + 12;
        d.c.vLine(gauge - 1, overflow - 1, bottom, STEEL);
        d.c.vLine(gauge + 2, overflow - 1, bottom, STEEL);
        d.c.hLine(r, gauge + 2, overflow - 1, STEEL);
        d.c.hLine(r, gauge + 2, bottom - 1, STEEL);
        d.c.fill(gauge, roof, gauge + 2, water, GOLD);
        d.c.fill(gauge, water, gauge + 2, bottom - 1, BLUE);
        d.c.text("LG", gauge + 4, overflow - 2, TEXT);

        int portY = bottom - 4;
        d.c.hLine(box.x() + 5, l + 3, portY, ACCENT);
        EquipmentOverviewPrototypes.arrow(d, l + 3, portY, 1, 0, ACCENT);
        for (int px = r; px < box.right() - 5; px += 4) d.c.hLine(px, px + 2, portY + 2, GOLD);
        EquipmentOverviewPrototypes.arrow(d, box.right() - 5, portY + 2, 1, 0, GOLD);
        d.c.text("Front", box.x() + 4, bottom + 5, ACCENT);
        EquipmentOverviewPrototypes.right(d, "Rear", box.right() - 4, bottom + 5, GOLD);
        EquipmentOverviewPrototypes.sensor(d, l - 6, bottom - 14);
        if (!compact) d.c.text("LT", box.x() + 3, bottom - 26, ACCENT);

        d.c.text(level(liquid), box.x() + 4, bottom + 17, GOLD);
        EquipmentOverviewPrototypes.right(d, "Aqueous", box.right() - 4, bottom + 17, BLUE);
    }

    private static void drawSphere(GuiPrototypes.Door d, Rect box, boolean compact) {
        if (!compact) {
            d.c.text("Vessel", box.x() + 4, box.y() + 3, MUTED);
            EquipmentOverviewPrototypes.right(d, "Vapor out", box.right() - 4, box.y() + 3, TEXT);
        }
        var geometry = VesselGeometry.round(VesselGeometry.Form.SPHERE, 6, 0, 0, 0);
        double liquid = geometry.heightAt(geometry.volumeAt(2.75));
        int diameter = compact ? 41 : 57;
        int center = box.x() + box.w() / 2;
        int top = box.y() + (compact ? 19 : 31);
        int l = center - diameter / 2, r = l + diameter, bottom = top + diameter;
        int liquidY = bottom - (int)Math.round(diameter * liquid / geometry.height());
        int base = bottom + 8;
        d.c.vLine(l + 7, top + diameter / 2, base, STEEL);
        d.c.vLine(r - 7, top + diameter / 2, base, STEEL);
        d.c.hLine(l + 3, l + 12, base, STEEL);
        d.c.hLine(r - 11, r - 2, base, STEEL);

        var shell = new Ellipse2D.Double(l, top, diameter, diameter);
        EquipmentOverviewPrototypes.fillShell(d, shell, liquidY, box.bottom(), box);
        center(d, "Vapor", center, top + 9, TEXT);
        center(d, compact ? "Org." : "Organic", center, liquidY + 2, GOLD);

        d.c.vLine(center, top - 14, top + 1, MUTED);
        EquipmentOverviewPrototypes.arrow(d, center, top - 14, 0, -1, MUTED);
        d.c.hLine(center - 16, center + 16, top - 4, STEEL);
        EquipmentOverviewPrototypes.sensor(d, center - 13, top - 6);
        EquipmentOverviewPrototypes.sensor(d, center + 13, top - 6);
        d.c.text("PT", l - 2, top - 17, ACCENT);
        d.c.text("LT", r - 7, top - 17, ACCENT);

        d.c.vLine(center, bottom - 1, base + 2, GOLD);
        d.c.hLine(center, box.right() - 5, base + 1, GOLD);
        EquipmentOverviewPrototypes.arrow(d, box.right() - 5, base + 1, 1, 0, GOLD);
        d.c.text(level(liquid), box.x() + 4, base + 4, GOLD);
        EquipmentOverviewPrototypes.right(d, compact ? "Liquid" : "Liquid out", box.right() - 4, base + 4, GOLD);
    }

    private static String level(double metres) {
        return String.format(Locale.ROOT, "%.2f m", metres);
    }

    private static void center(GuiPrototypes.Door d, String text, int x, int y, int color) {
        d.c.text(text, x - d.m.width(text) / 2, y, color);
    }
}
