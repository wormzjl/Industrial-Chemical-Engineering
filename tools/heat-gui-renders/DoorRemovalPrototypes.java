import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.HeatFlowsheet;
import com.wormzjl.icheme.client.gui.common.ProcessEquipmentFigure;
import com.wormzjl.icheme.client.gui.common.VesselOverview;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.assembly.ExchangerBlueprint;
import com.wormzjl.icheme.science.equipment.HeatSides;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The old door's last pages in the new style (batch 2026-11-28-old-gui-removal): the open choices the owner picks
 * from, drawn with the shipped builders. Control on a kettle's tubes (A on the Overview, B a Control tab with the door
 * at the left, C a Control tab of two full-width columns); a fluid generator's recipe (A full-glass pages, B one page
 * with a door and its glass, C a dialog from the Overview).
 */
final class DoorRemovalPrototypes {
    private static final String PREFIX = "door-removal-";
    private static final HeatControlColumn.Texts T = GuiPrototypes.TEXTS;

    private DoorRemovalPrototypes() {}

    static List<GuiPrototypes.Prototype> sheets() {
        var out = new ArrayList<GuiPrototypes.Prototype>();
        for (String o : List.of("a", "b", "c")) {
            out.add(new GuiPrototypes.Prototype(PREFIX + "control-" + o, 464, 254, (d, s) -> control(d, o), true));
            out.add(new GuiPrototypes.Prototype(PREFIX + "recipe-" + o, 464, 254, (d, s) -> recipe(d, o), true));
        }
        out.add(new GuiPrototypes.Prototype(PREFIX + "recipe-a-solids", 464, 254, (d, s) -> recipe(d, "a-solids"), false));
        return out;
    }

    // ---- Control: a kettle reboiler's tubes on duty, its bypass trimming ----

    private static HeatControlColumn.Input kettle() {
        return heat("KETTLE", "TUBE");
    }

    /** A heat side {@code unit}/{@code side} on duty, its bypass trimming, as the Overview renders show its controls. */
    static HeatControlColumn.Input heat(String unit, String side) {
        var heat = new FluidView.Heat(unit, side, true, 318, -1e6, null, null, null, null, null, null)
                .with("bypass", .2, "NONE", List.of(), null).withFouling(1.5e-3).withConductance(30_000.0, 40_000.0);
        return new HeatControlColumn.Input(heat, new HeatUnit.Control(HeatUnit.Mode.DUTY, 318.15, 0, .25), true, true,
                HeatUnit.Mode.DUTY, true, TemperatureUnit.CELSIUS);
    }

    private static final Map<String, String> DRAFTS = Map.of("heatTemperature", "45.0", "heatDuty", "500.0", "lowLimit", "");

    private static List<Column.Row> readings() {
        return List.of(GuiPrototypes.Door.group(T.get("device_group.readings"), null,
                GuiPrototypes.Door.reading("t", T.get("temperature"), "35.0", "°C"),
                GuiPrototypes.Door.reading("p", T.get("pressure"), "238.0", "kPa"),
                GuiPrototypes.Door.reading("f", T.get("throughput"), "64.8", "kg/min")));
    }

    private static void frame(GuiPrototypes.Door d, String status, int tab, String... tabs) {
        d.title("Kettle reboiler · Tubes");
        d.tabs(tab, tabs);
        d.status(status, Palette.ACCENT);
        d.footer(2, "Close", "Apply", "Mass", "°C", "kPa", "/min");
    }

    private static void control(GuiPrototypes.Door d, String option) {
        var layout = VesselOverview.layout(d.w, d.h);
        String status = "Holding 500.0 kW · steady since 12 s";
        switch (option) {
            case "a" -> {
                // A: the controls on the Overview, under Readings, as the air cooler's and the fired heater's; no Control tab.
                frame(d, status, 0, "Overview", "Datasheet");
                var rows = new ArrayList<>(readings());
                rows.addAll(HeatControlColumn.rows(kettle(), T));
                GuiPrototypes.doorColumn(d, VesselOverview.alignedUnits(rows), layout.readings(), DRAFTS, "control-a");
                figure(d, layout.figure());
                composition(d, layout.composition());
            }
            case "b" -> {
                // B: a Control tab in the Overview's frame: the control column where Readings stand, the flowsheet on the glass.
                frame(d, status, 1, "Overview", "Control", "Datasheet");
                GuiPrototypes.doorColumn(d, HeatControlColumn.rows(kettle(), T), layout.readings(), DRAFTS, "control-b");
                var glass = new Rect(layout.figure().x(), layout.figure().y(), layout.composition().right() - layout.figure().x(), layout.figure().h());
                var box = d.well(glass);
                var sheet = HeatFlowsheet.forDevice(HeatSides.Unit.KETTLE, HeatSides.Side.TUBE, ExchangerBlueprint.Design.NONE);
                sheet.fit(box.x(), box.y(), box.w(), box.h());
                sheet.draw(d.c, HeatDiagramRender.data());
            }
            default -> {
                // C: a Control tab of layout C's two columns across the page; the unit's drawing stays on the Overview.
                frame(d, status, 1, "Overview", "Control", "Datasheet");
                var two = HeatControlColumn.columns(kettle(), T);
                int top = FluidGuiLayout.DOOR_TOP, h = d.h - FluidGuiLayout.DOOR_FOOT - top, half = (d.w - 20 - 14) / 2;
                GuiPrototypes.doorColumn(d, two.left(), new Rect(10, top, half, h), DRAFTS, "control-c left");
                d.skin.vDivider(d.c, 10 + half + 7, top, top + h);
                GuiPrototypes.doorColumn(d, two.right(), new Rect(10 + half + 14, top, half, h), DRAFTS, "control-c right");
            }
        }
    }

    private static void figure(GuiPrototypes.Door d, Rect area) {
        var ports = List.of(new ProcessEquipmentFigure.Port("In", "In", "In", true, true, "flowing"),
                new ProcessEquipmentFigure.Port("Out", "Out", "Out", false, true, "flowing"));
        var input = new ProcessEquipmentFigure.Input(ProcessEquipmentFigure.Kind.KETTLE, ports, null, null, 0, null);
        ProcessEquipmentFigure.draw(d.c, ProcessEquipmentFigure.layout(d.well(area), input), null);
    }

    private static void composition(GuiPrototypes.Door d, Rect area) {
        var glass = d.well(area);
        String title = T.get("overview.composition");
        d.c.text(title, glass.x() + (glass.w() - d.m.width(title)) / 2, glass.y() + 5, Palette.MUTED);
        d.table(new Rect(glass.x() + 2, glass.y() + 20, glass.w() - 4, glass.h() - 22), new int[]{glass.w() - 84, 40, 40},
                List.of(new String[]{"Component", "Mass %", "kg/min"}, new String[]{"Methane", "14.3", "9.62"},
                        new String[]{"N-heptane", "53.6", "36.1"}, new String[]{"Water", "32.1", "21.6"}));
    }

    // ---- Recipe: a fluid generator's mixture and solids ----

    private static final List<String[]> MIXTURE = List.of(new String[]{"Nitrogen", "8", "8.000"}, new String[]{"Methane", "92", "92.000"},
            new String[]{"Ethane", "", "—"});

    private static void generatorFrame(GuiPrototypes.Door d, int tab, String... tabs) {
        d.title("Fluid Generator");
        d.name("B-101", true);
        d.tabs(tab, tabs);
        d.status(T.get("flowing"), Palette.MUTED);
        d.footer(2, "Close", "Apply", "Mole", "°C", "kPa", "/min");
    }

    private static void recipe(GuiPrototypes.Door d, String option) {
        switch (option) {
            case "a", "a-solids" -> {
                // A: the Recipe and Solids pages on full glass, as a process unit's Datasheet; the set points stay on the Overview.
                boolean solids = option.equals("a-solids");
                generatorFrame(d, solids ? 2 : 1, "Overview", T.get("overview.recipe"), T.get("solids"));
                var box = d.well(new Rect(8, 72, d.w - 13, d.h - 50 - 72));
                if (solids) solidsGlass(d, box, box.y() + 4);
                else mixtureGlass(d, box, true);
            }
            case "b" -> {
                // B: one Recipe page: the door holds the mixture's keys and the solids' share, the glass both tables.
                generatorFrame(d, 1, "Overview", T.get("overview.recipe"));
                var rows = List.<Column.Row>of(
                        GuiPrototypes.Door.group("Mixture", null, new Column.Buttons(List.of(
                                new Column.Button("load", T.get("load_mixture"), true, null, false),
                                new Column.Button("new", T.get("new_mixture"), true, null, false)))),
                        GuiPrototypes.Door.group("Solids", null, GuiPrototypes.Door.field("solidFraction", "Volume share", "%")));
                var layout = VesselOverview.layout(d.w, d.h);
                GuiPrototypes.doorColumn(d, rows, layout.readings(), Map.of("solidFraction", "2.0"), "recipe-b");
                var box = d.well(new Rect(layout.figure().x(), layout.figure().y(), layout.composition().right() - layout.figure().x(), layout.figure().h()));
                int y = mixtureGlass(d, box, false);
                d.c.hLine(box.x() + 2, box.right() - 2, y + 2, Palette.LINE);
                solidsTable(d, box, y + 8);
            }
            default -> {
                // C: an Edit key on the Overview's outlet card opens the recipe as a dialog over the screen.
                generatorFrame(d, 0, "Overview");
                d.c.fill(0, 0, d.w, d.h, 0x99000000);
                var dialog = new Rect(40, 18, d.w - 80, d.h - 30);
                d.skin.page(d.c, dialog);
                d.skin.title(d.c, dialog.x() + 10, dialog.y() + 10, T.get("overview.recipe") + " · B-101");
                var box = d.well(new Rect(dialog.x() + 8, dialog.y() + 30, dialog.w() - 16, dialog.h() - 30 - 35));
                int y = mixtureGlass(d, box, true);
                d.c.hLine(box.x() + 2, box.right() - 2, y + 2, Palette.LINE);
                solidsTable(d, box, y + 8);
                var keys = com.wormzjl.icheme.client.gui.common.DialogColumns.footer(dialog.w(), dialog.h(), 2);
                d.skin.button(d.c, keys.get(0).moved(dialog.x(), dialog.y()), "Cancel", Skin.Press.REST, false);
                d.skin.button(d.c, keys.get(1).moved(dialog.x(), dialog.y()), "Save", Skin.Press.PRIMARY, false);
            }
        }
    }

    /** The mixture's keys (where {@code keys}), its search and its rows on the glass; returns the y under the last row. */
    private static int mixtureGlass(GuiPrototypes.Door d, Rect box, boolean keys) {
        int x = box.x() + 4, w = box.w() - 8, y = box.y() + 4;
        if (keys) {
            int bw = (w - 6) / 2;
            d.skin.button(d.c, new Rect(x, y, bw, 16), T.get("load_mixture"), Skin.Press.REST, false);
            d.skin.button(d.c, new Rect(x + bw + 6, y, bw, 16), T.get("new_mixture"), Skin.Press.REST, false);
            y += 22;
        }
        d.skin.field(d.c, new Rect(x, y, Math.min(w, 220), 16), "", T.get("search"), false);
        y += 22;
        int amount = x + w - 140, share = x + w - 70;
        d.c.text(T.get("component"), x, y, Palette.MUTED);
        d.c.text(T.get("relative"), amount, y, Palette.MUTED);
        d.c.text(T.get("mole_percent"), share, y, Palette.MUTED);
        y += 12;
        for (var row : MIXTURE) {
            d.c.text(row[0], x, y + 4, Palette.TEXT);
            d.skin.field(d.c, new Rect(amount, y, 46, 16), row[1], "", false);
            d.c.text(row[2], share, y + 4, Palette.ACCENT);
            d.skin.button(d.c, new Rect(x + w - 18, y, 16, 16), "×", Skin.Press.REST, false);
            y += 19;
        }
        return y;
    }

    private static void solidsGlass(GuiPrototypes.Door d, Rect box, int y) {
        int x = box.x() + 4;
        d.c.text(T.get("solid_fraction"), x, y + 4, Palette.MUTED);
        d.skin.field(d.c, new Rect(x + d.m.width(T.get("solid_fraction")) + 6, y, 46, 16), "2.0", "", false);
        solidsTable(d, box, y + 24);
    }

    private static void solidsTable(GuiPrototypes.Door d, Rect box, int y) {
        int x = box.x() + 4, w = box.w() - 8;
        int[] at = {x, x + w / 2, x + 3 * w / 4};
        for (int c = 0; c < 3; c++) d.c.text(T.get("solid_col." + c), at[c], y, Palette.MUTED);
        y += 12;
        String[][] grades = {{"icheme:sand", "150", "0.7"}, {"icheme:clay", "20", "0.3"}, {"", "", ""}};
        for (var g : grades) {
            if (y + 16 > box.bottom()) break;
            d.skin.field(d.c, new Rect(at[0], y, w / 2 - 6, 16), g[0], "", false);
            d.skin.field(d.c, new Rect(at[1], y, w / 4 - 6, 16), g[1], "", false);
            d.skin.field(d.c, new Rect(at[2], y, w / 4 - 6, 16), g[2], "", false);
            y += 19;
        }
    }
}
