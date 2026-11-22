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
 * desalter (3.5 m by 16 m) on the medium crude at 120 °C (91 mg/kg of chloride, 0.1667 hydrolysable: 38.11 PTB of the
 * {@code salt} tag and 7.63 of {@code hydrolysable_chloride}, 45.74 together as the Contents count it), the shares from
 * {@code Desalting.removal} (P4b): running (N 10.54, 4.96 % wash: 10.27 PTB out, 77.6 % removed), nothing entered (empty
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
                new State("running", law(true, false, 10.54, .0496), 22.9, 96, 0.0, 92, 6),
                new State("nothing-entered", new FluidView.Desalter(true, false, null, null, null, null), 22.9, 96, 0.0, 92, 6),
                new State("no-field", law(false, false, .15, .0496), 0.0, 0, 3.8, 95, 3),
                new State("gassing", law(true, true, .15, .0496), 0.0, 96, 3.8, 60, 3),
                new State("no-wash", law(true, false, 10.54, 0), 22.9, 96, 0.0, 99, 0));
    }

    /** The salt-tag and hydrolysable chlorine of the medium crude, PTB on its standard volume (DesalterUnitTest's 38.11 and 45.74 together). */
    static final double SALT = 38.11, HYDROLYSABLE = 7.63;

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
        var contents = new FluidView.Contents(1.5, 15.0, 40.0, 4.0, 6.0, null, s.desalter().removed() == null ? 15.2 : 15.2 * (1 - com.wormzjl.icheme.science.solute.Desalting.removal(s.name().equals("running") || s.name().equals("no-wash") ? 10.54 : .15, 1, 1, s.desalter().wash()).hydrolysable()), null, null, s.desalter().saltOut() == null ? SALT + HYDROLYSABLE : s.desalter().saltOut(), 7.6, true);
        var meters = new DeviceMeters(new DeviceMeters.Data(Kind.RESERVOIR, new FluidView(2, 1, 0, 0, "RUNNING", null, 0, List.of(), null, 1, List.of(), null, null, List.of(), tank).withContents(contents),
                List.of("Water"), List.of(0.018), true, null, false, List.of()), null, DeviceMeters.PhaseRatioBasis.VOLUME, DisplayUnit.TemperatureUnit.CELSIUS,
                DisplayUnit.PressureUnit.BAR, DisplayUnit.FlowRateUnit.PER_HOUR, true, t);
        var power = new DeviceColumn.Power(n(s.drawKw(), 1), n(s.drawKw() * 50, 0), n(s.store(), 0));
        var input = new DeviceColumn.Input(Kind.RESERVOIR, true, false, true, "bar", "°C", "/h", DeviceColumn.Valve.NONE, null, false,
                new DeviceColumn.Level(filled / 100, String.valueOf((int) (1540 * filled / 100)), "154000.0", false), null, List.of(),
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
            else GuiPrototypes.device(d, input, rows, Map.of());
            // The glass: the vessel's Contents table, its key latched.
            int x = FluidGuiLayout.side(w) + 24, tw = w - x - 22;
            var keys = DeviceColumn.glassKeys(tw, true, -1, true, null, d.m, t);
            for (int i = 0; i < keys.size(); i++) {
                var key = keys.get(i);
                d.skin.button(d.c, new Rect(x + key.x(), 82, key.w(), 18), key.label(), i == 4 ? Skin.Press.CURRENT : Skin.Press.REST, false);
            }
            List<List<String>> table = new ArrayList<>();
            for (var r : meters.contents()) table.add(List.of(t.get(r.key()), r.value(), r.unit()));
            var glass = DialogColumns.table(List.of(t.get("phase.contents"), t.get("contents_value"), t.get("contents_unit")), table, null, tw - 1, d.m);
            int lines = Math.max(1, (h - 64 - 130 + 16) / DialogColumns.PITCH);
            var box = new Rect(x - 3, 130 - 18, tw - 1, lines * DialogColumns.PITCH + 2);
            int offset = d.end ? Math.max(0, glass.lines().size() - lines) * DialogColumns.PITCH : 0;
            d.c.clip(box);
            DialogColumns.draw(d.c, glass, box, offset);
            d.c.unclip();
            if (glass.lines().size() > lines) {
                var bar = new ScrollView();
                bar.layout(new Rect(box.x(), box.y(), box.w() + 13, box.h()), w - 16, glass.lines().size() * DialogColumns.PITCH);
                while (d.end && bar.offset() < bar.max()) bar.wheel(box.x() + 2, box.y() + 2, -1);
                bar.drawBar(d.c, d.skin);
            }
            d.footer(2, "Close", "Mole", "°C", "bar", "/h");
        }, !group);
    }
}
