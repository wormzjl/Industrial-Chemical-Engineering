import com.wormzjl.icheme.client.gui.common.DeviceColumn;
import com.wormzjl.icheme.client.gui.common.DeviceMeters;
import com.wormzjl.icheme.client.gui.common.DialogColumns;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.runtime.fluid.DesalterStatus;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.display.DisplayUnit;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The desalter's page (batch 2026-11-16-solute-reaction-system, WP6 P4; the owner's pick A, -Donly=desalter-) from the
 * shipped code: the view's {@link FluidView.Desalter} read by {@link DeviceMeters#desalting()}, its Desalting group placed
 * by {@link DeviceColumn#rows}, the status word {@link DesalterStatus#clause} gives in the client's words. The default
 * desalter (3.5 m by 16 m) on the medium crude at 120 °C (91 mg/kg of chloride, 0.1667 hydrolysable: 125.0 mg of sodium
 * chloride per kg of the {@code salt} tag and 25.0 of {@code hydrolysable_chloride}, 150.0 together as the Contents count it),
 * the shares from {@code Desalting.removal} (P4b): running (N 17.60, 4.96 % wash: 14.9 mg/kg out, 90.1 % removed), nothing entered (empty
 * meters), no field and gassing (N 0.15), no wash water. The field's
 * draw and store in the Power group. At 464 by 254 and in a 320 by 240 window (its 304 by 224 image), both doors: opened and
 * scrolled to the end.
 */
final class DesalterPrototypes {
    private DesalterPrototypes() {
    }

    /** A sample state: the view's desalter readings, the field's draw and store, the oil's water out, the phases by volume. */
    record State(String name, FluidView.Desalter desalter, double drawKw, double store, double waterInOil, double oil, double water) {
    }

    static List<State> states() {
        return List.of(
                new State("running", law(true, false, 17.60, .0496), 22.9, 96, 0.0, 92, 6),
                new State("nothing-entered", new FluidView.Desalter(true, false, null, null, null, null), 22.9, 96, 0.0, 92, 6),
                new State("no-field", law(false, false, .15, .0496), 0.0, 0, 3.8, 95, 3),
                new State("gassing", law(true, true, .15, .0496), 0.0, 96, 3.8, 60, 3),
                new State("no-wash", law(true, false, 17.60, 0), 22.9, 96, 0.0, 99, 0));
    }

    /** The salt-tag and hydrolysable chlorine of the medium crude, mg of sodium chloride per kg of oil (75.8 and 15.2 mg of Cl per kg; 150.0 together). */
    static final double SALT = 125.0, HYDROLYSABLE = 25.0;

    /** The readings {@code DesalterStatus.readings} gives for the law's shares at settling number {@code n} and wash ratio {@code wash}. */
    static FluidView.Desalter law(boolean powered, boolean gas, double n, double wash) {
        var r = com.wormzjl.icheme.science.solute.Desalting.removal(n, 1, 1, wash);
        double in = SALT + HYDROLYSABLE, removed = (r.salt() * SALT + r.hydrolysable() * HYDROLYSABLE) / in;
        return new FluidView.Desalter(powered, gas, wash, in, in * (1 - removed), removed);
    }

    static List<GuiPrototypes.Prototype> all() {
        var out = new ArrayList<GuiPrototypes.Prototype>();
        for (var s : states())
            for (int[] size : new int[][]{{464, 254}, {304, 224}}) {
                out.add(sheet(s, size[0], size[1], false));
                out.add(sheet(s, size[0], size[1], true));
            }
        return out;
    }

    static String n(double v, int digits) {
        return String.format(Locale.ROOT, "%." + digits + "f", v);
    }

    /**
     * The door column with the column scrolled so the Desalting group stands at the top of the view (the third view: neither the
     * opened nor the scrolled-to-end view shows its salt meters); where the group is taller than the view, its top. As
     * {@code GuiPrototypes.device}, the offset exact rather than in the wheel's steps.
     */
    static void desaltingInView(GuiPrototypes.Door d, List<com.wormzjl.icheme.client.gui.common.kit.Column.Row> rows, String plate) {
        int side = FluidGuiLayout.side(d.w), top = FluidGuiLayout.DOOR_TOP, bottom = d.h - FluidGuiLayout.DOOR_FOOT;
        var column = com.wormzjl.icheme.client.gui.common.kit.Column.place(rows, 10, top, side - 10, d.m, com.wormzjl.icheme.client.gui.common.kit.Column.Metrics.COMPACT);
        var view = new ScrollView();
        view.layout(new Rect(8, top, side - 6, bottom - top), side + 3, column.bounds().h());
        int target = 0;
        for (var p : column.rows())
            if (p.row() instanceof com.wormzjl.icheme.client.gui.common.kit.Column.Group g && g.title().equals(plate)) {
                target = p.rect().y() - top - 2;
                if (d.skin == com.wormzjl.icheme.client.gui.common.kit.PanelSkin.LIGHT)
                    System.out.printf(Locale.ROOT, "desalting group %d by %d: %d px tall in a %d px view%s%n", d.w, d.h, p.rect().h() + 4, bottom - top, p.rect().h() + 4 > bottom - top ? ": taller, its top shown" : "");
            }
        // The player's drag on the bar: the offset nearest the group's top that leaves it whole at the top of the view.
        var vp = view.viewport();
        int best = -1;
        for (int y = vp.y(); y <= vp.bottom() && view.max() > 0; y++) {
            if (!view.press(side + 4, y, 0)) continue;
            if (view.offset() <= target) best = y;
            view.release();
        }
        if (best >= 0) {
            view.press(side + 4, best, 0);
            view.release();
        }
        d.c.clip(view.viewport());
        column.draw(d.c, -view.offset(), d.skin);
        for (var p : column.rows())
            if (p.row() instanceof com.wormzjl.icheme.client.gui.common.kit.Column.Buttons b)
                for (var spec : b.buttons()) {
                    var r = p.slots().get(spec.key());
                    if (!view.visible(r)) continue;
                    if (spec.soft()) d.skin.softKey(d.c, view.onScreen(r), spec.text(), false);
                    else d.skin.button(d.c, view.onScreen(r), spec.text(), spec.latched() ? Skin.Press.CURRENT : !spec.active() ? Skin.Press.OFF : Skin.Press.REST, false);
                }
        d.c.unclip();
        view.drawBar(d.c, d.skin);
        d.skin.vDivider(d.c, side + 13, top, bottom);
        d.well(new Rect(side + 15, 72, d.w - side - 20, d.h - 50 - 72));
    }

    static GuiPrototypes.Prototype sheet(State s, int w, int h, boolean group) {
        var t = GuiPrototypes.TEXTS;
        var base = List.of(GuiPrototypes.meter("temperature", "120", "°C"), GuiPrototypes.meter("pressure", "8.00", "bar"),
                new DeviceColumn.Meter("net_flow", "0.0", "kg/h", t.get("net_flow.hint")));
        double filled = s.oil() + s.water();
        var tank = new FluidView.Tank(2, false, 0, 0, 154.0, 800000.0, 810000.0).withDesalter(s.desalter());
        var contents = new FluidView.Contents(1.5, 15.0, 40.0, 4.0, 6.0, null, s.desalter().removed() == null ? 15.2 : 15.2 * (1 - com.wormzjl.icheme.science.solute.Desalting.removal(s.name().equals("running") || s.name().equals("no-wash") ? 17.60 : .15, 1, 1, s.desalter().wash()).hydrolysable()), null, null, s.desalter().saltOut() == null ? SALT + HYDROLYSABLE : s.desalter().saltOut(), 7.6, true);
        var meters = new DeviceMeters(new DeviceMeters.Data(Kind.RESERVOIR, new FluidView(2, 1, 0, 0, "RUNNING", null, 0, List.of(), null, 1, List.of(), null, null, List.of(), tank).withContents(contents),
                List.of("Water"), List.of(0.018), true, null, false, List.of()), null, DeviceMeters.PhaseRatioBasis.VOLUME, DisplayUnit.TemperatureUnit.CELSIUS,
                DisplayUnit.PressureUnit.BAR, DisplayUnit.FlowRateUnit.PER_HOUR, true, t);
        var power = new DeviceColumn.Power(n(s.drawKw(), 1), n(s.drawKw() * 50, 0));
        var input = new DeviceColumn.Input(Kind.RESERVOIR, true, false, true, "bar", "°C", "/h", DeviceColumn.Valve.NONE, null, false,
                new DeviceColumn.Level(filled / 100, String.valueOf((int) (1540 * filled / 100)), "154000.0", false), null,
                // Its built-in valves' set points lead (batch 2026-11-24-test-world-desalter, D3), as FluidDeviceScreen builds them.
                DeviceColumn.desalterControls(new DeviceColumn.DesalterControls("14.21", "0.455", "0.452", "167", "5"), true, "bar", t),
                GuiPrototypes.phases("volume", s.oil(), s.water(), 100 - filled, 0), base, null, power, null)
                .withCarried(meters.carried(s.waterInOil() / 100, 0.0, 0.0)).withDesalting(meters.desalting());
        var rows = DeviceColumn.rows(input, t);
        // The status line as the client says it: the clause's word in its words (FluidDeviceScreen.clauseText), else RUNNING.
        String clause = DesalterStatus.clause(s.desalter()), word = DesalterStatus.word(clause);
        String status = word == null ? "Running" : t.get("status." + word.toLowerCase(Locale.ROOT).replace(' ', '_'));
        String file = "desalter-" + s.name() + "-" + (w == 304 ? "320x240" : w + "x" + h) + (group ? "-desalting" : "");
        return new GuiPrototypes.Prototype(file, w, h, (d, k) -> {
            d.title("Desalter");
            d.name("D-101", false);
            d.tabs(0, "Overview", "Outlets", "Datasheet");
            d.status(status, word == null ? Palette.ACCENT : Palette.WARN);
            if (group) desaltingInView(d, rows, t.get("device_group.desalting"));
            else GuiPrototypes.device(d, input, rows, Map.of("desalter_pressure", "14.21", "interface_height", "0.455", "feed_rate", "167", "wash_ratio", "5"));
            // The glass: the vessel's composition with the whole stream's Contents under it (CONTENTS_DISPLAY_REVIEW.md); the
            // cut carries the oil's sulfur and metals, the water the salt the wash took.
            int x = FluidGuiLayout.side(w) + 24, tw = w - x - 22;
            var ids = List.of("crude_pc04", "Water");
            double oilVolume = 1.54 * s.oil(), waterVolume = 1.54 * s.water();
            var state = new FluidView.State(800000, 393.15, 154, oilVolume * 850 + waterVolume * 998, new double[]{oilVolume, waterVolume, 154 - oilVolume - waterVolume},
                    new double[][]{{oilVolume * 850 / .189, 0}, {0, waterVolume * 998 / .018}, {0, 0}}, com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY, 154);
            var inventory = com.wormzjl.icheme.client.gui.common.VesselComposition.inventory(state, ids, List.of(.189, .018));
            var held = contents.withCarriers(List.of(new FluidView.Contents.Carrier("crude_pc04", List.of(new FluidView.Contents.Tag("sulfur", .015),
                    new FluidView.Contents.Tag("nickel", 1.5e-5), new FluidView.Contents.Tag("vanadium", 4e-5), new FluidView.Contents.Tag("asphaltenes", .04), new FluidView.Contents.Tag("salt", 3.8e-6),
                    new FluidView.Contents.Tag("hydrolysable_chloride", 3.6e-6)), false),
                    new FluidView.Contents.Carrier("Water", List.of(new FluidView.Contents.Tag("salt", 3e-4)), true)));
            java.util.function.BiFunction<String, Object[], String> tr = (key, args) -> t.get(key, args);
            java.util.function.Function<String, String> names = id -> id.equals("Water") ? "Water" : "Crude cut 4";
            var units = new com.wormzjl.icheme.client.gui.common.OperationColumn.Units(DisplayUnit.TemperatureUnit.CELSIUS, DisplayUnit.PressureUnit.BAR, DisplayUnit.FlowRateUnit.PER_HOUR);
            var card = com.wormzjl.icheme.client.gui.common.OperationReadouts.vesselCard("inventory", t.get("overview.inventory"), true, inventory, null, units,
                    GuiPrototypes.DIALOG, names, java.util.Comparator.comparing(ids::indexOf), false)
                    .withContents(com.wormzjl.icheme.client.gui.common.ContentsTable.table(held, tr),
                            id -> com.wormzjl.icheme.client.gui.common.ContentsTable.carrierHint(held, id, names.apply(id), tr));
            var box = d.well(new Rect(x - 3, 82, tw + 3, h - 82 - 40));
            var table = new Rect(box.x(), box.y(), box.w() - ScrollView.BAR - 2, box.h());
            var reading = com.wormzjl.icheme.client.gui.common.CompositionCard.layout(List.of(card), table.w(), d.m);
            var bar = new ScrollView();
            bar.layout(box, box.right() - ScrollView.BAR, reading.height());
            while (d.end && bar.offset() < bar.max()) bar.wheel(box.x() + 2, box.y() + 2, -1);
            d.c.clip(box);
            reading.draw(d.c, table, bar.offset(), d.m, d.skin, null);
            d.c.unclip();
            bar.drawBar(d.c, d.skin);
            d.footer(2, "Close", "Mole", "°C", "bar", "/h");
        }, !group);
    }
}
