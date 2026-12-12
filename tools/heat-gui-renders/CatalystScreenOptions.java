import com.wormzjl.icheme.client.gui.common.BoilerColumn;
import com.wormzjl.icheme.client.gui.common.CalculatorColumn;
import com.wormzjl.icheme.client.gui.common.CompositionCard;
import com.wormzjl.icheme.client.gui.common.CompositionPhase;
import com.wormzjl.icheme.client.gui.common.DeviceColumn;
import com.wormzjl.icheme.client.gui.common.OperationColumn;
import com.wormzjl.icheme.client.gui.common.OperationReadouts;
import com.wormzjl.icheme.client.gui.common.VesselComposition;
import com.wormzjl.icheme.client.gui.common.VesselOverview;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.flowsheet.DoorFrame;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The option sheets of the catalyst and trickle-bed reactor screens (batch 2026-12-11-catalyst-trickle-bed,
 * {@code CATALYST_SCREENS_PLAN.md}): the reactor designer in the simulator's unit door (set 1, options A and B), the catalyst
 * shop (set 2, A and B) and the built reactor's Overview (set 3, A and B). Prototypes on illustrative data, drawn with the
 * kit's rows and the shipped frames ({@link DoorFrame} for set 1, {@link VesselOverview#boiler} for set 3); the drawings on
 * the glass are this file's. They leave the tool after the owner's pick. Run with {@code -Donly=catalyst-}.
 */
final class CatalystScreenOptions {
    private CatalystScreenOptions() {
    }

    /** The sheets' height: 254, the design size; {@code -Dcatalyst.height=660} shows every column whole, for a check of its rows. */
    static final int HEIGHT = Integer.getInteger("catalyst.height", 254);

    static List<GuiPrototypes.Prototype> all() {
        return List.of(
                designer("reactor-designer-a-reactor", 0, Glass.A_REACTOR),
                designer("reactor-designer-a-profiles", 2, Glass.A_PROFILES),
                designer("reactor-designer-b-reactor", 0, Glass.B_REACTOR),
                designer("reactor-designer-b-profiles", 2, Glass.B_PROFILES),
                designer("reactor-designer-catalyst-life", 3, Glass.LIFE),
                designer("reactor-designer-catalyst", 1, Glass.B_REACTOR),
                shop("catalyst-shop-a-design", true, false),
                shop("catalyst-shop-b-design", false, false),
                shop("catalyst-shop-test", true, true),
                overview("reactor-overview-a", false),
                overview("reactor-overview-b", true));
    }

    // ---- The sample (section 1) ----

    /** Zone bounds from the top of the bed, m; each zone's inlet temperature, its rise, and its first-order constant (fitted to the thermowells). */
    static final double[] Z = {0, 2, 8, 16}, IN = {345.0, 346.6, 352.0}, RISE = {1.6, 13.2, 14.8}, K = {2.2, 3.0, 2.0};
    static final double BED = 16, DIAMETER = 2.4, QUENCH = 8.0;
    static final double[] WELLS = {1.0, 3.0, 6.0, 8.5, 12.0, 15.5};
    static final String[] READINGS = {"346.2", "351.8", "359.6", "353.4", "361.9", "366.3"};
    static final String[] ZONE_CATALYST = {"NiMo ring", "NiMo trilobe", "NiMo trilobe"};
    /** The selected zone (index) and the selected thermowell (index). */
    static final int SELECTED_ZONE = 1, SELECTED_WELL = 3;

    /** The bed's temperature at depth {@code z} m: a first-order rise in each zone, the quench's step at 8.0 m. */
    static double temperature(double z) {
        int i = z < Z[1] ? 0 : z < Z[2] ? 1 : 2;
        double x = (z - Z[i]) / (Z[i + 1] - Z[i]);
        return IN[i] + RISE[i] * (1 - Math.exp(-K[i] * x)) / (1 - Math.exp(-K[i]));
    }

    /** A catalyst's stroke colour: one per library entry, from the kit's palette. */
    static int stroke(String catalyst) {
        return switch (catalyst) {
            case "NiMo ring" -> Palette.YELLOW;
            case "NiMo trilobe" -> Palette.TEAL;
            default -> Palette.RED;
        };
    }

    static int fillOf(String catalyst) {
        return switch (catalyst) {
            case "NiMo ring" -> Palette.YELLOW_FILL;
            case "NiMo trilobe" -> Palette.TEAL_FILL;
            default -> Palette.RED_FILL;
        };
    }

    static int alpha(int argb, int a) {
        return (argb & 0x00FFFFFF) | (a << 24);
    }

    // ---- Set 1: the reactor designer ----

    enum Glass { A_REACTOR, A_PROFILES, B_REACTOR, B_PROFILES, LIFE }

    static final String[] DESIGNER_TABS = {"Reactor", "Catalyst", "Profiles", "Catalyst life", "Streams", "Sizing"};

    static List<Column.Row> designerRows(int tab) {
        var rows = new ArrayList<Column.Row>();
        switch (tab) {
            case 0 -> {
                rows.add(com.wormzjl.icheme.client.gui.flowsheet.Door.name("Name"));
                rows.add(group("Vessel", field("diameter", "Diameter", "m"), field("outlet", "Outlet pressure", "bar")));
                var zones = new ArrayList<Column.Row>();
                String[] heights = {"2.0", "6.0", "8.0"};
                for (int i = 0; i < 3; i++) {
                    zones.add(new Column.Setting("zone" + i, "Zone " + (i + 1) + " height", heights[i], "m", null, true));
                    zones.add(new Column.Choice(ZONE_CATALYST[i], null, i == SELECTED_ZONE, "catalyst/" + i));
                }
                zones.add(keys(key("add", "Add zone"), key("remove", "Remove zone")));
                rows.add(new Column.Group("Zones", null, zones));
                rows.add(group("Distributors", title("Under zone 1"), selector("under1", "Under zone 1", "Plain", "Quench", false),
                        title("Under zone 2"), selector("under2", "Under zone 2", "Plain", "Quench", true),
                        field("set", "Flow set", "Nm³/h"), field("capacity", "Valve capacity", "Nm³/h")));
                rows.add(group("Thermowells", new Column.Setting("points", "Points", "6", "", null, true),
                        keys(key("even", "Space evenly")), field("point", "Selected point", "m")));
            }
            case 1 -> {
                rows.add(group("Zone 2", keys(key("previous", "<"), key("next", ">")),
                        new Column.Choice("NiMo ring", null, false, "pick/0"),
                        new Column.Choice("NiMo trilobe", null, true, "pick/1"),
                        new Column.Choice("CoMo trilobe", null, false, "pick/2"),
                        keys(key("item", "Copy from item"), key("shop", "Copy from shop"))));
                rows.add(group("NiMo trilobe", new Column.Line("Form: Trilobe 1.3 mm", Palette.TEXT),
                        reading("area", "Surface area", "244", "m²/g"), reading("pore", "Pore diameter", "9.0", "nm"),
                        reading("mo", "Molybdenum oxide", "20.0", "wt%"), reading("ni", "Nickel oxide", "4.5", "wt%"),
                        reading("load", "To load (186 items)", "18.6", "t")));
            }
            case 2 -> {
                rows.add(group("Curve", keys(latched("temperature", "Temperature", true), latched("sulfur", "Sulfur", false)),
                        keys(latched("nitrogen", "Nitrogen", false), latched("conversion", "Conversion", false)),
                        keys(latched("hydrogen", "Hydrogen pressure", false), latched("pressure", "Pressure", false))));
                rows.add(group("Bed", reading("in", "Inlet temperature", "345.0", "°C"), reading("out", "Outlet temperature", "366.8", "°C"),
                        reading("wabt", "Weighted average bed temperature", "357.4", "°C"), reading("dp", "Pressure drop", "1.9", "bar"),
                        reading("s", "Product sulfur", "9.6", "mg/kg"), reading("h2", "Hydrogen consumed", "71", "Nm³/m³")));
            }
            default -> {
                rows.add(group("Span", new Column.Setting("span", "Hours shown", "8000", "h", null, true)));
                rows.add(group("At the start", reading("s0", "Product sulfur", "9.6", "mg/kg"), reading("t0", "Outlet temperature", "366.8", "°C"),
                        reading("dp0", "Pressure drop", "1.9", "bar")));
                rows.add(group("After 8000 h", reading("s1", "Product sulfur", "88", "mg/kg"), reading("activity", "Sulfur activity left", "0.62", ""),
                        reading("metals", "Metals taken up", "0.4", "g/100 g"), reading("dp1", "Pressure drop", "2.3", "bar"),
                        new Column.Line("Catalyst not spent", Palette.TEXT)));
            }
        }
        return rows;
    }

    static final Map<String, String> DESIGNER_VALUES = Map.of("name", "R-201", "diameter", "2.4", "outlet", "60.0",
            "set", "5200", "capacity", "12000", "point", "8.5");

    static GuiPrototypes.Prototype designer(String file, int tab, Glass glass) {
        return new GuiPrototypes.Prototype(file, 464, HEIGHT, (d, s) -> {
            var door = new com.wormzjl.icheme.client.gui.flowsheet.Door("Trickle-bed reactor",
                    com.wormzjl.icheme.client.gui.flowsheet.Door.tabs(tab, DESIGNER_TABS), tab, "Solved.", Palette.ACCENT, false,
                    List.of(designerRows(tab)), DESIGNER_VALUES, (c, skin, box) -> designerGlass(c, box, glass), List.of(), null);
            // The unit door as SimulatorRender.door draws it, from the shipped DoorFrame; its six tabs placed here (FluidGuiLayout.tabs takes five).
            DoorFrame.back(d.c, d.skin, door, d.w, d.h);
            d.skin.iconKey(d.c, CalculatorColumn.theme(d.w), Skin.Icon.THEME, false);
            int n = DESIGNER_TABS.length, size = (d.w - 20 - 6 * (n - 1)) / n;
            for (int i = 0; i < n; i++)
                d.skin.button(d.c, new Rect(10 + i * (size + 6), 29, size, 18), DESIGNER_TABS[i], i == tab ? Skin.Press.CURRENT : Skin.Press.REST, false);
            var area = DoorFrame.areas(door, d.w, d.h).getFirst();
            GuiPrototypes.doorColumn(d, DoorFrame.columns(door, d.w).getFirst(), area, door.values(), file);
            var footer = DoorFrame.footer(door, d.w, d.h, d.m);
            d.skin.button(d.c, footer.getFirst(), "Close", Skin.Press.REST, false);
            String[] soft = {"Mole", "°C", "bar", "/h"};
            for (int i = 0; i < 4; i++) d.skin.softKey(d.c, footer.get(footer.size() - 4 + i), soft[i], false);
        }, true);
    }

    static void designerGlass(Canvas c, Rect box, Glass glass) {
        switch (glass) {
            case A_REACTOR -> reactorA(c, box);
            case A_PROFILES -> profileAcross(c, box);
            case B_REACTOR, B_PROFILES -> {
                var e = strip(c, box, true);
                var chart = new Rect(box.x() + 72, box.y(), box.w() - 74, box.h());
                if (glass == Glass.B_REACTOR) {
                    profileBeside(c, chart, e, false);
                    calloutsBeside(c, chart, e);
                } else profileBeside(c, chart, e, true);
            }
            case LIFE -> lifeChart(c, box);
        }
    }

    // ---- The vessel's elevation (one method for the three sets) ----

    /** Where the elevation stands: the shell's left and right, the bed's top and bottom, px a metre of height, the head's depth. */
    /** {@code inert}: the inert packing's layer above zone 1 and under the last zone, px; it counts in no axis or number. */
    record Elevation(int left, int right, int bedTop, int bedBottom, double s, int head, int inert) {
        int y(double z) {
            return bedTop + (int) Math.round(z * s);
        }

        int cx() {
            return (left + right) / 2;
        }
    }

    /**
     * The elevation centred on {@code cx} in {@code h} px from {@code y0}: the height to scale, the width at twice that scale
     * and at least 24 px, a 3 px nozzle at each end, and a layer of inert packing above zone 1 and under the last, each 8 %
     * of the drawn vessel (heads, packing and zones: 0.08 (2.4 s + 16 s) / 0.84 = 1.75 s).
     */
    static Elevation fit(int cx, int y0, int h) {
        double s = (h - 6) / (BED + 2 * 1.2 + 2 * 1.752);
        int head = (int) Math.round(1.2 * s), inert = (int) Math.round(1.752 * s), width = Math.max(24, (int) Math.round(2 * DIAMETER * s));
        int top = y0 + 3 + head + inert;
        return new Elevation(cx - width / 2, cx - width / 2 + width, top, top + (int) Math.round(BED * s), s, head, inert);
    }

    /**
     * The vessel: heads at both ends with the feed and effluent nozzles, a band a zone in its catalyst's colour, the two
     * distributors as lines, the quench's valve outside the shell at 8.0 m, the thermowell ticks at the left with
     * {@code wellText} (null: the tags), the selected zone outlined where {@code select}; {@code named} writes the connections.
     */
    static void vessel(Canvas c, Elevation e, String[] wellText, boolean select, boolean named) {
        var m = c.measure();
        int w = e.right() - e.left();
        double r = w / 2.0;
        // The shell: a line-coloured silhouette, its inside one px in; its straight side runs from the top packing to the bottom's.
        int upper = e.bedTop() - e.inert(), lower = e.bedBottom() + e.inert();
        for (int y = upper - e.head(); y < lower + e.head(); y++) {
            double dy = y < upper ? (upper - y - 0.5) / e.head() : y >= lower ? (y - lower + 0.5) / e.head() : 0;
            if (dy > 1) continue;
            double half = r * Math.sqrt(1 - dy * dy);
            int x0 = (int) Math.round(e.cx() - half), x1 = (int) Math.round(e.cx() + half);
            if (w % 2 == 1) x1++;
            c.fill(x0, y, x1, y + 1, Palette.LINE);
            boolean edge = y == upper - e.head() || y == lower + e.head() - 1;
            if (!edge && x1 - x0 > 2) c.fill(x0 + 1, y, x1 - 1, y + 1, Palette.BG);
        }
        // The inert packing above zone 1 and under the last: neutral grey balls, larger than a catalyst's dots.
        for (int[] band : new int[][]{{upper, e.bedTop()}, {e.bedBottom(), lower}}) {
            c.fill(e.left() + 1, band[0], e.right() - 1, band[1], 0xFF2E3438);
            for (int y = band[0] + 1; y + 2 <= band[1]; y += 3)
                for (int x = e.left() + 2 + ((y / 3) % 2) * 2; x + 2 <= e.right() - 1; x += 4)
                    c.fill(x, y, x + 2, y + 2, 0xFF8E979C);
        }
        // The bed: a band a zone, packed pellets as dots in the catalyst's colour, one pattern for every catalyst.
        for (int i = 0; i < 3; i++) {
            int y0 = e.y(Z[i]), y1 = e.y(Z[i + 1]);
            c.fill(e.left() + 1, y0, e.right() - 1, y1, fillOf(ZONE_CATALYST[i]));
            int pitch = 3, dot = 1;
            for (int y = y0 + 1; y + dot <= y1; y += pitch)
                for (int x = e.left() + 2 + ((y / pitch) % 2) * (pitch / 2); x + dot <= e.right() - 1; x += pitch)
                    c.fill(x, y, x + dot, y + dot, alpha(stroke(ZONE_CATALYST[i]), 0x90));
        }
        // The distributors under zones 1 and 2: a tray line across the vessel.
        for (int i = 1; i <= 2; i++) {
            int y = e.y(Z[i]);
            c.fill(e.left() + 1, y - 1, e.right() - 1, y + 1, Palette.TEXT);
        }
        if (select) {
            int y0 = e.y(Z[SELECTED_ZONE]), y1 = e.y(Z[SELECTED_ZONE + 1]);
            c.outline(e.left() - 2, y0 - 1, w + 4, y1 - y0 + 2, 0xFFFFFFFF);
        }
        // Nozzles: the feed and the hydrogen on the top head, the effluent on the bottom, the quench on the side.
        int topY = upper - e.head(), botY = lower + e.head();
        if (named) {
            // Hydrogen on the head's left shoulder, named at the left; the feed on its right, named at the right.
            int hx = e.cx() - w / 4, fx = e.cx() + w / 4;
            c.fill(hx - 1, topY - 3, hx + 2, topY + 1, Palette.LINE);
            c.fill(fx - 1, topY - 3, fx + 2, topY + 1, Palette.LINE);
            c.text("Hydrogen", hx - 2 - m.width("Hydrogen"), topY - 10, Palette.MUTED);
            c.text("Feed", fx + 3, topY - 10, Palette.MUTED);
        } else c.fill(e.cx() - 2, topY - 3, e.cx() + 2, topY + 1, Palette.LINE);
        c.fill(e.cx() - 2, botY - 1, e.cx() + 2, botY + 3, Palette.LINE);
        int qy = e.y(QUENCH);
        c.fill(e.right(), qy - 1, e.right() + 4, qy + 1, Palette.LINE);
        valve(c, e.right() + 4, qy);
        c.fill(e.right() + 11, qy - 1, e.right() + 14, qy + 1, Palette.LINE);
        if (named) {
            // Under the bottom head: the effluent named at the nozzle's left; the quench's line comes down the right to its name.
            c.text("Effluent", e.cx() - 4 - m.width("Effluent"), botY + 4, Palette.MUTED);
            c.fill(e.right() + 14, qy - 1, e.right() + 16, botY + 3, Palette.LINE);
            c.text("Quench", e.cx() + 4, botY + 4, Palette.MUTED);
        }
        // The thermowells: ticks on the left of the shell, the selected one bright.
        // Their labels a line apart at least: a label that would touch the one under it moves up.
        int[] at = new int[WELLS.length];
        for (int j = 0; j < WELLS.length; j++) at[j] = e.y(WELLS[j]) - 4;
        for (int j = WELLS.length - 1; j > 0; j--) at[j - 1] = Math.min(at[j - 1], at[j] - 9);
        for (int j = 0; j < WELLS.length; j++) {
            int y = e.y(WELLS[j]);
            boolean chosen = select && j == SELECTED_WELL;
            int colour = chosen ? 0xFFFFFFFF : Palette.MUTED;
            c.fill(e.left() - 5, y, e.left(), y + 1, colour);
            String text = wellText == null ? "TI-" + (j + 1) : wellText[j];
            c.text(text, e.left() - 7 - m.width(text), at[j], chosen ? 0xFFFFFFFF : Palette.MUTED);
        }
    }

    /** A control valve's bow tie, 7 px wide, centred on {@code y}, from {@code x}. */
    static void valve(Canvas c, int x, int y) {
        for (int i = 0; i < 4; i++) {
            c.fill(x + i, y - 3 + i, x + i + 1, y + 4 - i, Palette.TEXT);
            c.fill(x + 6 - i, y - 3 + i, x + 7 - i, y + 4 - i, Palette.TEXT);
        }
        c.fill(x + 2, y - 6, x + 5, y - 5, Palette.TEXT);
        c.fill(x + 3, y - 5, x + 4, y, Palette.TEXT);
    }

    // ---- Set 1, option A ----

    static void reactorA(Canvas c, Rect box) {
        var m = c.measure();
        String[] callouts = {"Zone 1  2.0 m  NiMo ring", "Zone 2  6.0 m  NiMo trilobe", "FV-1  quench  5200 Nm³/h", "Zone 3  8.0 m  NiMo trilobe"};
        int text = 0;
        for (var t : callouts) text = Math.max(text, m.width(t));
        var probe = fit(0, box.y() + 2, box.h() - 4);
        int vesselW = probe.right() - probe.left(), group = 30 + vesselW + 26 + text;
        int left = box.x() + Math.max(2, (box.w() - group) / 2) + 30;
        var e = fit(left + vesselW / 2, box.y() + 2, box.h() - 4);
        vessel(c, e, null, true, false);
        int tx = e.right() + 26;
        double[] at = {1.0, 5.0, QUENCH, 12.0};
        for (int i = 0; i < callouts.length; i++) {
            int y = e.y(at[i]);
            int from = i == 2 ? e.right() + 15 : e.right() + 2;
            boolean chosen = i == 1;
            int colour = chosen ? 0xFFFFFFFF : Palette.MUTED;
            c.fill(from, y, tx - 3, y + 1, colour);
            c.text(callouts[i], tx, y - 4, chosen ? 0xFFFFFFFF : Palette.TEXT);
        }
    }

    /** A line from (x0, y0) to (x1, y1), one px wide, with no gap where it is steep. */
    static void line(Canvas c, int x0, int y0, int x1, int y1, int colour) {
        int dx = Math.abs(x1 - x0), dy = -Math.abs(y1 - y0), sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1, err = dx + dy;
        while (true) {
            c.fill(x0, y0, x0 + 1, y0 + 1, colour);
            if (x0 == x1 && y0 == y1) return;
            int e2 = 2 * err;
            if (e2 >= dy) { err += dy; x0 += sx; }
            if (e2 <= dx) { err += dx; y0 += sy; }
        }
    }

    static void dashedH(Canvas c, int x0, int x1, int y, int colour) {
        for (int x = x0; x < x1; x += 4) c.fill(x, y, Math.min(x + 2, x1), y + 1, colour);
    }

    static void dashedV(Canvas c, int x, int y0, int y1, int colour) {
        for (int y = y0; y < y1; y += 4) c.fill(x, y, x + 1, Math.min(y + 2, y1), colour);
    }

    static void dot(Canvas c, int x, int y, int colour) {
        c.fill(x - 1, y - 1, x + 2, y + 2, colour);
    }

    /** Option A's Profiles: bed height across (0 to 16 m), temperature up (340 to 370 °C), the zones as faint bands, the quench's step, the thermowells as dots. */
    static void profileAcross(Canvas c, Rect box) {
        var m = c.measure();
        int px0 = box.x() + 22, px1 = box.right() - 8, py0 = box.y() + 12, py1 = box.bottom() - 22;
        double t0 = 340, t1 = 370;
        java.util.function.DoubleUnaryOperator xOf = z -> px0 + z / BED * (px1 - px0), yOf = t -> py1 - (t - t0) / (t1 - t0) * (py1 - py0);
        for (int i = 0; i < 3; i++) {
            int x0 = (int) Math.round(xOf.applyAsDouble(Z[i])), x1 = (int) Math.round(xOf.applyAsDouble(Z[i + 1]));
            c.fill(x0, py0, x1, py1, alpha(stroke(ZONE_CATALYST[i]), i % 2 == 0 ? 0x22 : 0x16));
            String number = String.valueOf(i + 1);
            c.text(number, (x0 + x1 - m.width(number)) / 2, py0 + 2, Palette.MUTED);
        }
        axes(c, px0, py0, px1, py1);
        for (int t = 340; t <= 370; t += 10) {
            int y = (int) Math.round(yOf.applyAsDouble(t));
            c.fill(px0 - 3, y, px0, y + 1, Palette.LINE);
            if (t > 340 && t < 370) dashedH(c, px0, px1, y, alpha(Palette.LINE, 0x60));
            c.text(String.valueOf(t), px0 - 4 - m.width(String.valueOf(t)), y - 4, Palette.MUTED);
        }
        for (int z = 0; z <= 16; z += 4) {
            int x = (int) Math.round(xOf.applyAsDouble(z));
            c.fill(x, py1, x + 1, py1 + 3, Palette.LINE);
            String s = String.valueOf(z);
            c.text(s, x - m.width(s) / 2, py1 + 4, Palette.MUTED);
        }
        c.text("Temperature, °C", px0 + 2, box.y() + 2, Palette.MUTED);
        String axis = "Bed height from the top, m";
        c.text(axis, px1 - m.width(axis), box.bottom() - 10, Palette.MUTED);
        // The curve at 1 px steps; the quench's step a vertical drop at 8.0 m.
        int lastX = -1, lastY = -1;
        for (int x = px0; x <= px1; x++) {
            double z = (x - px0) / (double) (px1 - px0) * BED;
            int y = (int) Math.round(yOf.applyAsDouble(temperature(Math.min(z, BED - 1e-9))));
            if (lastX >= 0) line(c, lastX, lastY, x, y, Palette.ACCENT);
            lastX = x;
            lastY = y;
        }
        for (int j = 0; j < WELLS.length; j++) {
            int x = (int) Math.round(xOf.applyAsDouble(WELLS[j])), y = (int) Math.round(yOf.applyAsDouble(temperature(WELLS[j])));
            dot(c, x, y, 0xFFFFFFFF);
            String tag = "TI-" + (j + 1);
            c.text(tag, Math.min(x + 2, box.right() - 2 - m.width(tag)), y + 3, Palette.TEXT);
        }
    }

    static void axes(Canvas c, int x0, int y0, int x1, int y1) {
        c.fill(x0, y0, x0 + 1, y1 + 1, Palette.LINE);
        c.fill(x0, y1, x1 + 1, y1 + 1, Palette.LINE);
    }

    // ---- Set 1, option B ----

    /** Option B's strip: the vessel standing in 70 px at the left of {@code box}, no callouts; the designer's selection where {@code select}. */
    static Elevation strip(Canvas c, Rect box, boolean select) {
        var e = fit(box.x() + 30 + 14, box.y() + 2, box.h() - 4);
        vessel(c, e, null, select, false);
        c.fill(box.x() + 70, box.y() + 2, box.x() + 71, box.bottom() - 2, alpha(Palette.LINE, 0x80));
        return e;
    }

    /**
     * The chart beside the strip: bed height down, aligned with the vessel; the latched curve's value across (340 to 370 °C);
     * the zones' bands faint across it; the thermowells as dots at their ticks' height. {@code full}: the curve at full strength
     * with its axis and the outlet value; else faint behind the callouts.
     */
    static void profileBeside(Canvas c, Rect chart, Elevation e, boolean full) {
        var m = c.measure();
        int px0 = chart.x() + 4, px1 = chart.right() - (full ? 30 : 4);
        double t0 = 340, t1 = 370;
        java.util.function.DoubleUnaryOperator xOf = t -> px0 + (t - t0) / (t1 - t0) * (px1 - px0);
        for (int i = 0; i < 3; i++)
            c.fill(chart.x(), e.y(Z[i]), chart.right(), e.y(Z[i + 1]), alpha(stroke(ZONE_CATALYST[i]), i % 2 == 0 ? 0x1C : 0x12));
        for (int i = 1; i <= 2; i++) dashedH(c, chart.x(), chart.right(), e.y(Z[i]), alpha(Palette.TEXT, 0x70));
        int curve = full ? Palette.ACCENT : alpha(Palette.ACCENT, 0x60);
        if (full) {
            c.fill(px0, e.bedBottom(), px1 + 1, e.bedBottom() + 1, Palette.LINE);
            for (int t : new int[]{345, 355, 365}) {
                int x = (int) Math.round(xOf.applyAsDouble(t));
                c.fill(x, e.bedBottom(), x + 1, e.bedBottom() + 3, Palette.LINE);
                dashedV(c, x, e.bedTop(), e.bedBottom(), alpha(Palette.LINE, 0x50));
                c.text(String.valueOf(t), x - m.width(String.valueOf(t)) / 2, e.bedBottom() + 3, Palette.MUTED);
            }
            c.text("Temperature, °C", px0, chart.y() + 1, Palette.MUTED);
        }
        int lastX = -1, lastY = -1;
        for (int y = e.bedTop(); y <= e.bedBottom(); y++) {
            double z = (y - e.bedTop()) / e.s();
            int x = (int) Math.round(xOf.applyAsDouble(temperature(Math.min(z, BED - 1e-9))));
            if (lastX >= 0) line(c, lastX, lastY, x, y, curve);
            lastX = x;
            lastY = y;
        }
        for (int j = 0; j < WELLS.length; j++) {
            int x = (int) Math.round(xOf.applyAsDouble(temperature(WELLS[j]))), y = e.y(WELLS[j]);
            dot(c, x, y, full ? 0xFFFFFFFF : alpha(0xFFFFFFFF, 0x70));
        }
        if (full) {
            String out = "366.8 °C";
            c.text(out, lastX + 3, lastY - 8, Palette.TEXT);
        }
    }

    /** Option B's Reactor tab: the callouts of option A, each at its zone's height, over the faint curve. */
    static void calloutsBeside(Canvas c, Rect chart, Elevation e) {
        String[] texts = {"2.0 m  NiMo ring", "6.0 m  NiMo trilobe", "FV-1  quench  5200 Nm³/h", "8.0 m  NiMo trilobe"};
        double[] at = {1.0, 5.0, QUENCH, 12.0};
        for (int i = 0; i < texts.length; i++) {
            int y = e.y(at[i]);
            boolean chosen = i == 1;
            int x = chart.x() + 6;
            if (i == 2) y += 6;
            // A backing band under the text, so the faint curve behind stays clear of it.
            c.fill(x - 2, y - 5, x + c.measure().width(texts[i]) + 2, y + 5, 0xF00E161C);
            c.text(texts[i], x, y - 4, chosen ? 0xFFFFFFFF : Palette.TEXT);
        }
    }

    /**
     * The Catalyst life tab: the product sulfur against process hours as the catalyst ages at the setup as it stands
     * (9.6 mg/kg at the start, 31 after 4000 h, 88 after 8000 h: a quadratic through the three); the pressure drop faint on
     * its own scale at the right (1.9 to 2.3 bar). No zone is spent inside the span, so no hour is marked.
     */
    static void lifeChart(Canvas c, Rect box) {
        var m = c.measure();
        int px0 = box.x() + 22, px1 = box.right() - 22, py0 = box.y() + 12, py1 = box.bottom() - 22;
        double s1 = 100, h1 = 8000, p0 = 1.5, p1 = 3.0;
        java.util.function.DoubleUnaryOperator xOf = h -> px0 + h / h1 * (px1 - px0), yOf = s -> py1 - s / s1 * (py1 - py0),
                yP = p -> py1 - (p - p0) / (p1 - p0) * (py1 - py0);
        axes(c, px0, py0, px1, py1);
        c.fill(px1, py0, px1 + 1, py1 + 1, alpha(Palette.LINE, 0x90));
        for (int s = 0; s <= 100; s += 25) {
            int y = (int) Math.round(yOf.applyAsDouble(s));
            c.fill(px0 - 3, y, px0, y + 1, Palette.LINE);
            if (s > 0 && s < 100) dashedH(c, px0, px1, y, alpha(Palette.LINE, 0x60));
            c.text(String.valueOf(s), px0 - 4 - m.width(String.valueOf(s)), y - 4, Palette.MUTED);
        }
        // The right scale's top tick (3.0) stands under the axis's name and goes unwritten.
        for (double p : new double[]{1.5, 2.0, 2.5, 3.0}) {
            int y = (int) Math.round(yP.applyAsDouble(p));
            c.fill(px1 + 1, y, px1 + 4, y + 1, alpha(Palette.LINE, 0x90));
            String s = String.format(java.util.Locale.ROOT, "%.1f", p);
            if (p < 3) c.text(s, px1 + 5, y - 4, alpha(Palette.MUTED, 0xA0));
        }
        String[] hours = {"0", "2 000", "4 000", "6 000", "8 000"};
        for (int i = 0; i < hours.length; i++) {
            int x = (int) Math.round(xOf.applyAsDouble(i * 2000));
            c.fill(x, py1, x + 1, py1 + 3, Palette.LINE);
            int tx = i == hours.length - 1 ? Math.min(x - m.width(hours[i]) / 2, box.right() - 2 - m.width(hours[i])) : x - m.width(hours[i]) / 2;
            c.text(hours[i], tx, py1 + 4, Palette.MUTED);
        }
        c.text("Product sulfur, mg/kg", px0 + 2, box.y() + 2, Palette.MUTED);
        String right = "Pressure drop, bar";
        c.text(right, box.right() - 2 - m.width(right), box.y() + 2, alpha(Palette.MUTED, 0xA0));
        String axis = "Process hours, h";
        c.text(axis, px1 - m.width(axis), box.bottom() - 10, Palette.MUTED);
        // The pressure drop, faint; then the product sulfur at full strength, its ends written.
        int lastX = -1, lastY = -1;
        for (int x = px0; x <= px1; x++) {
            double f = (x - px0) / (double) (px1 - px0);
            int y = (int) Math.round(yP.applyAsDouble(1.9 + 0.4 * (0.6 * f + 0.4 * f * f)));
            if (lastX >= 0) line(c, lastX, lastY, x, y, alpha(Palette.MUTED, 0x90));
            lastX = x;
            lastY = y;
        }
        lastX = -1;
        for (int x = px0; x <= px1; x++) {
            double hour = (x - px0) / (double) (px1 - px0) * h1;
            int y = (int) Math.round(yOf.applyAsDouble(9.6 + 9.0e-4 * hour + 1.1125e-6 * hour * hour));
            if (lastX >= 0) line(c, lastX, lastY, x, y, Palette.ACCENT);
            lastX = x;
            lastY = y;
        }
        int y0 = (int) Math.round(yOf.applyAsDouble(9.6));
        dot(c, px0, y0, 0xFFFFFFFF);
        c.text("9.6", px0 + 4, y0 - 10, Palette.TEXT);
        dot(c, lastX, lastY, 0xFFFFFFFF);
        c.text("88", lastX - 4 - m.width("88"), lastY - 4, Palette.TEXT);
    }

    // ---- Set 2: the catalyst shop ----

    static final int SHOP_COLUMN = 190;

    static List<Column.Row> designRows() {
        var rows = new ArrayList<Column.Row>();
        rows.add(group("Form", keys(latched("sphere", "Sphere", false), latched("cylinder", "Cylinder", false), latched("trilobe", "Trilobe", true)),
                keys(latched("quadrilobe", "Quadrilobe", false), latched("ring", "Ring", false)),
                field("size", "Size", "mm"), field("ratio", "Length ratio", "")));
        rows.add(group("Support", new Column.Choice("Gamma alumina", null, true, "supports")));
        rows.add(group("Texture", field("volume", "Pore volume", "cm³/g"), field("pore", "Pore diameter", "nm"),
                field("macro", "Macropore share", "%")));
        rows.add(group("Metals", field("mo", "Molybdenum oxide", "wt%"), field("ni", "Nickel oxide", "wt%"), keys(key("metal", "Add metal"))));
        rows.add(group("Additives", field("p", "Phosphorus", "wt%"), keys(key("additive", "Add additive"))));
        rows.add(group("Preparation", selector("chelate", "", "Standard", "Chelated", true), selector("sulfide", "", "Oxide", "Presulfided", false)));
        // The warning line: empty on the sheet, its room kept.
        rows.add(new Column.Gap(Column.Metrics.COMPACT.line()));
        return rows;
    }

    static List<Column.Row> testRows() {
        var rows = new ArrayList<Column.Row>();
        rows.add(group("Test", keys(key("run", "Run test")), new Column.Line("Fresh catalyst, sulfided", Palette.TEXT)));
        rows.add(group("Feed", keys(latched("diesel", "Diesel", true), latched("vgo", "Vacuum gas oil", false), latched("residue", "Vacuum residue", false)),
                reading("t", "Temperature", "350", "°C"), reading("p", "Pressure", "60", "bar"), reading("lhsv", "Space velocity", "1.7", "/h")));
        return rows;
    }

    static final Map<String, String> SHOP_VALUES = Map.of("size", "1.3", "ratio", "3.0", "volume", "0.55", "pore", "9.0", "macro", "0",
            "mo", "20.0", "ni", "4.5", "p", "1.5");

    static GuiPrototypes.Prototype shop(String file, boolean optionA, boolean test) {
        return new GuiPrototypes.Prototype(file, 464, HEIGHT, (d, s) -> {
            d.skin.page(d.c, new Rect(0, 0, d.w, d.h));
            d.title("Catalyst shop");
            d.tabs(test ? 1 : 0, "Design", "Test", "Make", "Regenerate");
            d.status("NiMo trilobe: ready to make", Palette.ACCENT);
            int top = 74, bottom = d.h - 52, side = 10 + SHOP_COLUMN;
            GuiPrototypes.doorColumn(d, test ? testRows() : designRows(), new Rect(10, top, SHOP_COLUMN, bottom - top), SHOP_VALUES, file);
            d.skin.vDivider(d.c, side + 13, top, bottom);
            var box = d.well(new Rect(side + 15, 72, d.w - side - 20, d.h - 50 - 72));
            if (test) testTable(d, box);
            else if (optionA) shopA(d, box);
            else shopB(d, box);
            // The footer: Close at the left, then (on Design) Copy from item and Save design, the confirm one.
            d.skin.hDivider(d.c, 8, d.w - 8, d.h - 35);
            String[] texts = test ? new String[]{"Close"} : new String[]{"Close", "Copy from item", "Save design"};
            int x = 10;
            for (int i = 0; i < texts.length; i++) {
                int w = Math.max(50, d.m.width(texts[i]) + 16);
                d.skin.button(d.c, new Rect(x, d.h - 27, w, 18), texts[i], i == 2 ? Skin.Press.PRIMARY : Skin.Press.REST, false);
                x += w + 6;
            }
        }, true);
    }

    /** A filled disc of radius {@code r} centred on ({@code cx}, {@code cy}), row by row. */
    static void disc(Canvas c, double cx, double cy, double r, int colour) {
        for (int y = (int) Math.floor(cy - r); y <= (int) Math.ceil(cy + r); y++) {
            double dy = y + 0.5 - cy;
            if (Math.abs(dy) > r) continue;
            double half = Math.sqrt(r * r - dy * dy);
            int x0 = (int) Math.round(cx - half), x1 = (int) Math.round(cx + half);
            if (x1 > x0) c.fill(x0, y, x1, y + 1, colour);
        }
    }

    /** Whether ({@code x}, {@code y}) lies in a trilobe of lobe radius {@code r} round ({@code cx}, {@code cy}), grown by {@code grow}. */
    static boolean trilobe(double x, double y, double cx, double cy, double r, double grow) {
        double a = r * 1.0;
        for (int k = 0; k < 3; k++) {
            double ang = -Math.PI / 2 + k * 2 * Math.PI / 3;
            double lx = cx + a * Math.cos(ang), ly = cy + a * Math.sin(ang);
            if (Math.hypot(x - lx, y - ly) <= r + grow) return true;
        }
        return Math.hypot(x - cx, y - cy) <= a * 0.9 + grow;
    }

    /** The pellet's cross-section in {@code r}: a trilobe filled, its metals' shell a darker rim a fifth of a lobe deep, with its scale bar and label. */
    static void pellet(Canvas c, Rect area) {
        var m = c.measure();
        // A trilobe of lobe radius r spans 3.73 r across and 3.5 r down (2 r over its centre, 1.5 r under).
        double lobe = Math.min(area.w() / 3.8, (area.h() - 27) / 3.5);
        double cx = area.x() + area.w() / 2.0, cy = area.y() + 1 + 2 * lobe;
        int minY = (int) (cy - 2.1 * lobe), maxY = (int) Math.ceil(cy + 1.5 * lobe);
        for (int y = minY; y <= maxY; y++) {
            int runStart = -1, runColour = 0;
            for (int x = (int) (cx - 2.2 * lobe); x <= (int) (cx + 2.2 * lobe) + 1; x++) {
                double px = x + 0.5, py = y + 0.5;
                int colour = !trilobe(px, py, cx, cy, lobe, 0) ? 0 : trilobe(px, py, cx, cy, lobe, -0.2 * 2 * lobe) ? 0xFF8FA3AE : 0xFF3E6F68;
                if (colour != runColour) {
                    if (runColour != 0) c.fill(runStart, y, x, y + 1, runColour);
                    runStart = x;
                    runColour = colour;
                }
            }
        }
        // The size: the pellet's width across its lobes.
        double half = lobe * (1 + Math.cos(Math.PI / 6));
        int x0 = (int) Math.round(cx - half), x1 = (int) Math.round(cx + half), y = maxY + 3;
        scaleBar(c, x0, x1, y, "1.3 mm");
        // The rim's label, in the rim's colour.
        String reach = "Metals reach";
        c.text(reach, (int) cx - m.width(reach) / 2, y + 13, 0xFF6FC2B4);
    }

    static void scaleBar(Canvas c, int x0, int x1, int y, String label) {
        var m = c.measure();
        c.fill(x0, y, x1, y + 1, Palette.TEXT);
        c.fill(x0, y - 2, x0 + 1, y + 3, Palette.TEXT);
        c.fill(x1 - 1, y - 2, x1, y + 3, Palette.TEXT);
        c.text(label, (x0 + x1 - m.width(label)) / 2, y + 4, Palette.TEXT);
    }

    /**
     * One pore in section across {@code area}: two walls and the channel, {@code channel} px for its 9.0 nm; the sulfur
     * compound (0.8 nm), the free metal (1.5 nm) and the asphaltene (5 nm) to that scale, each labelled; {@code deposit} a
     * layer on each wall. From the top: the sulfur compound's label, a wall, the channel, a wall, the free metal's label,
     * the asphaltene's label.
     */
    static void pore(Canvas c, Rect area, int channel, boolean deposit) {
        var m = c.measure();
        double nm = channel / 9.0;
        int wall = channel < 20 ? 2 : Math.max(3, channel / 6), tall = 11 + 2 * wall + channel + 22;
        int top = area.y() + Math.max(0, (area.h() - tall) / 2) + 11 + wall, bottom = top + channel, cy = (top + bottom) / 2;
        int x0 = area.x() + 2, x1 = area.right() - 2;
        // The walls: alumina, grained.
        for (int y = top - wall; y < top; y++) c.fill(x0, y, x1, y + 1, (y & 1) == 0 ? 0xFF5E6E78 : 0xFF66777F);
        for (int y = bottom; y < bottom + wall; y++) c.fill(x0, y, x1, y + 1, (y & 1) == 0 ? 0xFF5E6E78 : 0xFF66777F);
        c.fill(x0, top, x1, bottom, 0xFF14202A);
        int layer = 0;
        if (deposit) {
            layer = Math.max(2, (int) Math.round(0.4 * nm));
            c.fill(x0, top, x1, top + layer, 0xFF7A5C3A);
            c.fill(x0, bottom - layer, x1, bottom, 0xFF7A5C3A);
        }
        // The pore's width: a dimension line inside the channel at its left, its value beside it.
        c.fill(x0 + 4, top + layer, x0 + 5, bottom - layer, Palette.TEXT);
        c.fill(x0 + 2, top + layer, x0 + 7, top + layer + 1, Palette.TEXT);
        c.fill(x0 + 2, bottom - layer - 1, x0 + 7, bottom - layer, Palette.TEXT);
        String width = "9.0 nm";
        c.text(width, x0 + 9, cy - 4, Palette.TEXT);
        if (deposit) {
            String text = "Deposit";
            c.text(text, x0 + 9, top + layer + 2, 0xFFC9A27A);
        }
        // The molecules to scale, past the width's text, with leaders to their labels above and below the walls.
        int from = x0 + 9 + m.width(width) + 4, span = x1 - from;
        double sr = Math.max(1.2, 0.4 * nm), mr = 0.75 * nm, ar = 2.5 * nm;
        double sx = from + sr + 6, mx = from + span * 0.32, ax = x1 - ar - 4;
        double sy = cy - channel * 0.2, my = cy + channel * 0.12;
        disc(c, sx, sy, sr, Palette.WARN);
        disc(c, mx, my, mr, Palette.ACCENT);
        disc(c, ax, cy, ar, 0xFF9C7B5C);
        int above = top - wall - 10, under = bottom + wall + 2;
        // The sulfur compound's label above, from its molecule; the free metal's under, ending at its molecule; the asphaltene's a line lower, from its molecule.
        label(c, (int) sx, (int) (sy - sr), above, "Sulfur compound 0.8 nm", Math.max(area.x(), Math.min((int) sx - 4, area.right() - m.width("Sulfur compound 0.8 nm"))));
        String metal = "Free metal 1.5 nm";
        label(c, (int) mx, (int) (my + mr), under, metal, Math.max(area.x(), (int) mx + 4 - m.width(metal)));
        String asphaltene = "Asphaltene 5 nm";
        label(c, (int) ax, (int) (cy + ar), under + 10, asphaltene, Math.min((int) ax - 4, area.right() - m.width(asphaltene)));
    }

    /** A label at ({@code lx}, {@code ty}) joined to its molecule at ({@code x}, {@code y}) by a leader. */
    static void label(Canvas c, int x, int y, int ty, String text, int lx) {
        if (ty < y) c.fill(x, ty + 9, x + 1, y, Palette.MUTED);
        else c.fill(x, y, x + 1, ty, Palette.MUTED);
        c.text(text, lx, ty, Palette.TEXT);
    }

    record Property(String name, String value) {
    }

    static final List<Property> PROPERTIES = List.of(new Property("Surface area", "244 m²/g"), new Property("Pellet density", "1200 kg/m³"),
            new Property("Bulk density", "690 kg/m³"), new Property("Porosity", "0.62"), new Property("Crush strength", "1.4 MPa"),
            new Property("Monolayer cover", "0.54"));
    static final List<Property> SITES = List.of(new Property("Direct desulfurisation", "0.74"), new Property("Hydrogenation", "1.00"),
            new Property("Demetallation", "0.35"), new Property("Acid cracking", "0.05"));

    /** {@code text} broken at its spaces into lines no wider than {@code width}, words whole. */
    static List<String> wrap(Measure m, String text, int width) {
        var lines = new ArrayList<String>();
        String line = "";
        for (var word : text.split(" ")) {
            String next = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && m.width(next) > width) {
                lines.add(line);
                line = word;
            } else line = next;
        }
        lines.add(line);
        return lines;
    }

    /**
     * The table and the bars on bands. Where a name and its value do not fit one line, the name wraps and the value
     * stands under it, and a bar goes under its name. Returns its height.
     */
    static int properties(Canvas c, Rect box, int dy, boolean draw) {
        var m = c.measure();
        int y = box.y() + 2 - dy, band = 0, room = box.w() - 6;
        for (var p : PROPERTIES) {
            boolean under = m.width(p.name()) + 6 + m.width(p.value()) > room;
            var lines = under ? wrap(m, p.name(), room) : List.of(p.name());
            int h = 10 * (lines.size() + (under ? 1 : 0));
            if (draw) {
                if (band % 2 == 1) c.fill(box.x(), y - 1, box.right(), y + h - 1, com.wormzjl.icheme.client.gui.common.DialogColumns.BAND);
                for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), box.x() + 3, y + 10 * i, Palette.TEXT);
                c.text(p.value(), box.right() - 3 - m.width(p.value()), under ? y + 10 * lines.size() : y, Palette.ACCENT);
            }
            y += h;
            band++;
        }
        y += 3;
        if (draw) c.text("Sites", box.x() + 3, y, Palette.MUTED);
        y += 11;
        int names = 0;
        for (var p : SITES) names = Math.max(names, m.width(p.name()));
        boolean under = names + 6 + 40 > room;
        for (var p : SITES) {
            double share = Double.parseDouble(p.value());
            var lines = under ? wrap(m, p.name(), room) : List.of(p.name());
            int h = 10 * lines.size() + (under ? 10 : 0);
            if (draw) {
                if (band % 2 == 1) c.fill(box.x(), y - 1, box.right(), y + h - 1, com.wormzjl.icheme.client.gui.common.DialogColumns.BAND);
                for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), box.x() + 3, y + 10 * i, Palette.TEXT);
                int bx0 = under ? box.x() + 3 : box.x() + 3 + names + 6, by = under ? y + 10 * lines.size() + 1 : y + 1;
                bar(c, bx0, by, box.right() - 4, share);
            }
            y += h;
            band++;
        }
        return y + dy - box.y();
    }

    /** The glass's own table under a scroll view, narrowed for its bar where it is taller: drawn scrolled to its end on the scrolled frames. */
    static void scrolledTable(GuiPrototypes.Door d, Rect area) {
        int full = properties(d.c, area, 0, false);
        var inner = area;
        if (full > area.h()) {
            inner = new Rect(area.x(), area.y(), area.w() - ScrollView.BAR - 2, area.h());
            full = properties(d.c, inner, 0, false);
        }
        var view = VesselOverviewRender.scroll(d, area, full);
        d.c.clip(area);
        properties(d.c, inner, view.offset(), true);
        d.c.unclip();
        view.drawBar(d.c, d.skin);
    }

    static void shopA(GuiPrototypes.Door d, Rect box) {
        int topH = 51;
        pellet(d.c, new Rect(box.x() + 2, box.y() + 2, 62, topH - 2));
        pore(d.c, new Rect(box.x() + 68, box.y() + 1, box.w() - 70, topH - 1), 13, false);
        d.c.fill(box.x() + 2, box.y() + topH + 1, box.right() - 2, box.y() + topH + 2, alpha(Palette.LINE, 0x90));
        scrolledTable(d, new Rect(box.x() + 1, box.y() + topH + 4, box.w() - 2, box.h() - topH - 5));
    }

    static void shopB(GuiPrototypes.Door d, Rect box) {
        int part = box.w() * 3 / 5;
        pore(d.c, new Rect(box.x() + 1, box.y() + 1, part - 3, box.h() - 2), 56, true);
        d.c.fill(box.x() + part, box.y() + 2, box.x() + part + 1, box.bottom() - 2, alpha(Palette.LINE, 0x90));
        scrolledTable(d, new Rect(box.x() + part + 2, box.y() + 1, box.w() - part - 3, box.h() - 2));
    }

    /**
     * The Test tab's table on the glass: one entry a feed on a band. Its seven columns do not fit the glass side by side
     * (the widest words: "Effectiveness", "temperature"), so it stacks as the kit's rule says: the feed's name across the
     * glass, its cells under it, one a line, the glass scrolling.
     */
    static int testRows(Canvas c, Rect box, int dy, boolean draw) {
        var m = c.measure();
        String[][] rows = {
                {"Diesel", "99.9", "100", "none", "0.82", "99.7", "not in 20 000"},
                {"Vacuum gas oil", "96.5", "88", "none", "0.64", "93.1", "not in 20 000"},
                {"Vacuum residue", "58", "22", "41", "0.31", "37", "2600 (pore mouths closed)"}};
        String[] names = {"Sulfur removed, %", "Nitrogen removed, %", "Metals removed, %", "Effectiveness", "Sulfur removed after 2000 h, %", "Spent after, h"};
        int y = box.y() + 2 - dy;
        for (int r = 0; r < rows.length; r++) {
            // A cell too long for its name's line stands right-aligned on the line under it.
            int lines = 1;
            for (int i = 0; i < names.length; i++) lines += box.x() + 9 + m.width(names[i]) + 6 + m.width(rows[r][i + 1]) > box.right() - 3 ? 2 : 1;
            int h = 10 * lines + 2;
            if (draw) {
                if (r % 2 == 1) c.fill(box.x(), y - 1, box.right(), y + h - 1, com.wormzjl.icheme.client.gui.common.DialogColumns.BAND);
                c.text(rows[r][0], box.x() + 3, y, Palette.TEXT);
                int yy = y + 10;
                for (int i = 0; i < names.length; i++) {
                    String cell = rows[r][i + 1];
                    boolean under = box.x() + 9 + m.width(names[i]) + 6 + m.width(cell) > box.right() - 3;
                    c.text(names[i], box.x() + 9, yy, Palette.MUTED);
                    if (under) yy += 10;
                    c.text(cell, box.right() - 3 - m.width(cell), yy, Palette.ACCENT);
                    yy += 10;
                }
            }
            y += h;
        }
        return y + dy - box.y();
    }

    static void testTable(GuiPrototypes.Door d, Rect box) {
        var area = new Rect(box.x() + 1, box.y() + 1, box.w() - 2, box.h() - 2);
        var inner = new Rect(area.x(), area.y(), area.w() - ScrollView.BAR - 2, area.h());
        var view = VesselOverviewRender.scroll(d, area, testRows(d.c, inner, 0, false));
        d.c.clip(area);
        testRows(d.c, inner, view.offset(), true);
        d.c.unclip();
        view.drawBar(d.c, d.skin);
    }

    // ---- Set 3: the built reactor's Overview ----

    static List<Column.Row> overviewRows() {
        var t = GuiPrototypes.TEXTS;
        var rows = new ArrayList<Column.Row>();
        rows.add(group("Readings", reading("in", "Inlet temperature", "345.0", "°C"), reading("out", "Outlet temperature", "366.8", "°C"),
                reading("wabt", "Weighted average bed temperature", "357.4", "°C"), reading("dp", "Pressure drop", "1.9", "bar"),
                reading("h2", "Hydrogen consumed", "71", "Nm³/m³"), reading("feed", "Feed", "212.0", "m³/h")));
        rows.add(group("Quench", new Column.Setting("set", "Flow set", "5200", "Nm³/h", null, true),
                reading("flow", "Flow", "5200", "Nm³/h"), reading("opening", "Opening", "46", "%"), reading("valve", "Valve pressure drop", "3.1", "bar"),
                reading("under", "Temperature under it", "352.0", "°C")));
        rows.add(DeviceColumn.integrity(new DeviceColumn.Wall("98.0", "0.05", "620.0", "High-temperature sulfidation", "Chromium-molybdenum steel"), t));
        return BoilerColumn.aligned(rows);
    }

    static GuiPrototypes.Prototype overview(String file, boolean optionB) {
        return new GuiPrototypes.Prototype(file, 464, HEIGHT, (d, s) -> {
            d.title("Trickle-bed reactor");
            d.name("R-201", false);
            d.tabs(0, "Overview", "Quench", "Catalyst", "Datasheet");
            d.status("Running", Palette.ACCENT);
            d.footer(2, "Close", "Apply", "Mole", "°C", "bar", "/h");
            var places = VesselOverview.boiler(d.w, d.h);
            var figure = places.figure();
            var composition = places.composition();
            if (optionB) {
                // The middle glass widened to 150 px; the right glass gives up the same.
                int grow = 150 - figure.w();
                figure = new Rect(figure.x(), figure.y(), 150, figure.h());
                composition = new Rect(composition.x() + grow, composition.y(), composition.w() - grow, composition.h());
            }
            GuiPrototypes.doorColumn(d, overviewRows(), places.readings(), Map.of(), file);
            var glass = d.well(figure);
            if (optionB) {
                var e = strip(d.c, glass, false);
                liveProfile(d.c, new Rect(glass.x() + 72, glass.y(), glass.w() - 74, glass.h()), e);
                bed(d, composition);
            } else {
                // The readings beside their ticks from the glass's left edge; the vessel after them.
                int text = 0;
                for (var t : labelled()) text = Math.max(text, d.m.width(t));
                var probe = fit(0, glass.y() + 12, glass.h() - 24);
                int width = probe.right() - probe.left();
                var e = fit(glass.x() - 3 + text + 7 + width / 2, glass.y() + 12, glass.h() - 24);
                vessel(d.c, e, labelled(), false, true);
                compositionGlass(d, composition);
            }
        }, true);
    }

    static String[] labelled() {
        var out = new String[READINGS.length];
        for (int i = 0; i < out.length; i++) out[i] = "TI-" + (i + 1) + " " + READINGS[i] + " °C";
        return out;
    }

    /** Option B's live profile: the thermowell readings as dots joined by a line, each value beside its dot, the quench's step at 8.0 m. */
    static void liveProfile(Canvas c, Rect chart, Elevation e) {
        double t0 = 340, t1 = 372;
        int px0 = chart.x() + 2, px1 = chart.right() - 30;
        java.util.function.DoubleUnaryOperator xOf = t -> px0 + (t - t0) / (t1 - t0) * (px1 - px0);
        for (int i = 0; i < 3; i++)
            c.fill(chart.x(), e.y(Z[i]), chart.right(), e.y(Z[i + 1]), alpha(stroke(ZONE_CATALYST[i]), i % 2 == 0 ? 0x1C : 0x12));
        for (int i = 1; i <= 2; i++) dashedH(c, chart.x(), chart.right(), e.y(Z[i]), alpha(Palette.TEXT, 0x70));
        var points = new ArrayList<int[]>();
        for (int j = 0; j < WELLS.length; j++) {
            points.add(new int[]{(int) Math.round(xOf.applyAsDouble(Double.parseDouble(READINGS[j]))), e.y(WELLS[j])});
            if (j == 2) {
                // Down to the distributor at the last reading, then the quench's step to its set 352.0 °C.
                int qy = e.y(QUENCH);
                points.add(new int[]{points.getLast()[0], qy});
                points.add(new int[]{(int) Math.round(xOf.applyAsDouble(352.0)), qy});
            }
        }
        var line = new java.util.HashSet<Long>();
        for (int i = 1; i < points.size(); i++) {
            line(c, points.get(i - 1)[0], points.get(i - 1)[1], points.get(i)[0], points.get(i)[1], Palette.ACCENT);
            trace(line, points.get(i - 1)[0], points.get(i - 1)[1], points.get(i)[0], points.get(i)[1]);
        }
        var m = c.measure();
        for (int j = 0; j < WELLS.length; j++) {
            int x = (int) Math.round(xOf.applyAsDouble(Double.parseDouble(READINGS[j]))), y = e.y(WELLS[j]), w = m.width(READINGS[j]);
            dot(c, x, y, 0xFFFFFFFF);
            // Each value where the line leaves it clear: at the right, else at the left, else under at the left, else under at the right.
            int[][] places = {{x + 3, y - 4}, {x - 3 - w, y - 4}, {x - 3 - w, y + 2}, {x + 3, y + 2}};
            int[] at = places[0];
            for (var place : places)
                if (place[0] >= chart.x() && place[0] + w <= chart.right() && clear(line, place[0] - 1, place[1] - 1, w + 2, 10)) { at = place; break; }
            c.text(READINGS[j], at[0], at[1], Palette.TEXT);
        }
        c.text("°C", chart.right() - m.width("°C") - 1, e.bedBottom() + 2, Palette.MUTED);
    }

    /** The pixels of the line from (x0, y0) to (x1, y1), as {@link #line} draws them. */
    static void trace(java.util.Set<Long> into, int x0, int y0, int x1, int y1) {
        int dx = Math.abs(x1 - x0), dy = -Math.abs(y1 - y0), sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1, err = dx + dy;
        while (true) {
            into.add(((long) x0 << 32) | (y0 & 0xFFFFFFFFL));
            if (x0 == x1 && y0 == y1) return;
            int e2 = 2 * err;
            if (e2 >= dy) { err += dy; x0 += sx; }
            if (e2 <= dx) { err += dx; y0 += sy; }
        }
    }

    /** Whether no pixel of {@code line} lies in the box at ({@code x}, {@code y}), {@code w} by {@code h}. */
    static boolean clear(java.util.Set<Long> line, int x, int y, int w, int h) {
        for (int yy = y; yy < y + h; yy++)
            for (int xx = x; xx < x + w; xx++)
                if (line.contains(((long) xx << 32) | (yy & 0xFFFFFFFFL))) return false;
        return true;
    }

    /** The right glass's stepper: the page's title centred between the ‹ and › keys. */
    static Rect stepper(GuiPrototypes.Door d, Rect outer, String title) {
        var glass = d.well(outer);
        d.c.text(title, glass.x() + (glass.w() - d.m.width(title)) / 2, glass.y() + 5, Palette.MUTED);
        int y = outer.y() + 6, left = outer.x() + 7, right = outer.right() - 7;
        EquipmentOverviewPrototypes.tab(d, new Rect(left, y, 18, 16), "‹", false);
        EquipmentOverviewPrototypes.tab(d, new Rect(right - 18, y, 18, 16), "›", false);
        return new Rect(glass.x() + 2, glass.y() + 20, glass.w() - 4, glass.h() - 21);
    }

    /** Option B's Bed page: a zone a band, its catalyst and rise, its activity as a bar; the pressure drop against the design's. */
    static void bed(GuiPrototypes.Door d, Rect outer) {
        var box = stepper(d, outer, "Bed");
        var c = d.c;
        var m = d.m;
        String[] rises = {"1.6", "13.2", "14.4"};
        double[] activity = {0.97, 0.91, 0.94};
        int y = box.y() + 1;
        // The header over the bars of the zones' second lines.
        c.text("Activity", box.right() - 2 - m.width("Activity"), y, Palette.MUTED);
        y += 11;
        for (int i = 0; i < 3; i++) {
            if (i % 2 == 1) c.fill(box.x(), y - 1, box.right(), y + 19, com.wormzjl.icheme.client.gui.common.DialogColumns.BAND);
            c.text("Zone " + (i + 1), box.x() + 2, y, Palette.TEXT);
            c.text(ZONE_CATALYST[i], box.right() - 2 - m.width(ZONE_CATALYST[i]), y, stroke(ZONE_CATALYST[i]));
            String rise = "Rise " + rises[i] + " K";
            c.text(rise, box.x() + 2, y + 10, Palette.MUTED);
            int bx0 = box.x() + 4 + m.width(rise) + 6, bx1 = box.right() - 2 - m.width("0.00") - 3;
            bar(c, bx0, y + 11, bx1, activity[i]);
            String a = String.format(java.util.Locale.ROOT, "%.2f", activity[i]);
            c.text(a, box.right() - 2 - m.width(a), y + 10, Palette.ACCENT);
            y += 20;
        }
        y += 1;
        c.text("Pressure drop", box.x() + 2, y, Palette.TEXT);
        String drop = "1.9 of 6.0 bar";
        c.text(drop, box.x() + 2, y + 10, Palette.ACCENT);
        bar(c, box.x() + 2 + m.width(drop) + 6, y + 11, box.right() - 2, 1.9 / 6.0);
    }

    static void bar(Canvas c, int x0, int y, int x1, double share) {
        c.fill(x0, y, x1, y + 7, Palette.LINE);
        c.fill(x0 + 1, y + 1, x1 - 1, y + 6, 0xFF14202A);
        c.fill(x0 + 1, y + 1, x0 + 1 + (int) Math.round((x1 - x0 - 2) * share), y + 6, Palette.ACCENT);
    }

    /** Option A's right glass: the Composition cards of every equipment Overview, Feed first (illustrative streams). */
    static void compositionGlass(GuiPrototypes.Door d, Rect outer) {
        var bounds = stepper(d, outer, GuiPrototypes.TEXTS.get("overview.composition"));
        var table = new Rect(bounds.x(), bounds.y(), bounds.w() - ScrollView.BAR - 2, bounds.h());
        var units = new OperationColumn.Units(com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit.CELSIUS,
                PressureUnit.BAR, FlowRateUnit.PER_HOUR, false);
        var catalog = MaterialCatalog.bundled();
        var order = OperationReadouts.componentOrder(catalog);
        java.util.function.Function<String, String> names = id -> catalog.name(id).english().replace(" (estimated)", "");
        List<String> components = List.of("Methane", "Propane", "N-butane", "Water", "crude_pc02", "crude_pc04", "crude_pc06", "crude_pc11");
        List<Double> weights = List.of(.01604, .04410, .05812, .01802, .112, .189, .288, .52);
        record Stream(String key, String name, double[][] rows, double kelvin, double pascals) {}
        // Phases by index: oil, water, vapour.
        double[][] feed = {{0, 0, 0, 0, 0, 40, 140, 30}, new double[8], new double[8]};
        double[][] gas = {new double[8], new double[8], {900, 40, 10, 0, 0, 0, 0, 0}};
        double[][] quench = {new double[8], new double[8], {60, 3, 1, 0, 0, 0, 0, 0}};
        double[][] effluent = {{0, 2, 3, 0, 6, 46, 136, 26}, new double[8], {880, 40, 9, 2, 1, 0, 0, 0}};
        var cards = new ArrayList<CompositionCard<String, CompositionPhase>>();
        for (var s : List.of(new Stream("feed", "Feed", feed, 618.15, 6_190_000), new Stream("hydrogen", "Hydrogen", gas, 618.15, 6_190_000),
                new Stream("quench", "Quench", quench, 333.15, 6_300_000), new Stream("effluent", "Effluent", effluent, 640.0, 6_000_000)))
            cards.add(OperationReadouts.vesselCard(s.key(), s.name(), false, VesselComposition.stream(s.rows(), s.kelvin(), s.pascals(), components, weights),
                    null, units, GuiPrototypes.DIALOG, names, order, false));
        var reading = CompositionCard.layout(cards, table.w(), d.m, CompositionCard.compactFor(table.w()));
        var scroll = VesselOverviewRender.scroll(d, bounds, reading.height());
        d.c.clip(bounds);
        reading.draw(d.c, table, scroll.offset(), d.m, d.skin, null);
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
    }

    // ---- Rows ----

    static Column.Group group(String title, Column.Row... rows) {
        return new Column.Group(title, null, List.of(rows));
    }

    static Column.Field field(String key, String label, String unit) {
        return new Column.Field(key, label, unit, null);
    }

    static Column.Reading reading(String key, String label, String value, String unit) {
        return new Column.Reading(key, label, value, unit, null);
    }

    static Column.Buttons keys(Column.Button... buttons) {
        return new Column.Buttons(List.of(buttons));
    }

    static Column.Button key(String key, String text) {
        return new Column.Button(key, text, true, null);
    }

    /** A mode position: latched where it stands. */
    static Column.Button latched(String key, String text, boolean on) {
        return new Column.Button(key, text, !on, null, on);
    }

    /** A selector's name: the kit's {@link Column.Selector} draws no title, so a line over it says what it switches. */
    static Column.Line title(String text) {
        return new Column.Line(text, Palette.TEXT);
    }

    /** A two-position rotary selector standing at {@code second} where true. */
    static Column.Selector selector(String key, String title, String first, String second, boolean atSecond) {
        return new Column.Selector(title, new Column.Button(key + "-0", first, atSecond, null, !atSecond),
                new Column.Button(key + "-1", second, !atSecond, null, atSecond));
    }
}
