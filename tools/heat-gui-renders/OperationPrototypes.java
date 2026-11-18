import com.wormzjl.icheme.client.gui.common.AssemblyColumn;
import com.wormzjl.icheme.client.gui.common.ConstructorColumn;
import com.wormzjl.icheme.client.gui.common.OperationColumn;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.science.plant.column.Condition;
import com.wormzjl.icheme.science.plant.column.DriftBands;
import com.wormzjl.icheme.science.plant.column.OperationView;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * The column's Operation tab (batch 2026-10-28-column-operation, C7; the owner chose layout B on 2026-10-29), drawn through
 * the shipped {@link OperationColumn} in the assembly screen's frame ({@link AssemblyColumn}): the status once, the ports,
 * duties and last solve on the HMI glass, Control and the set points on the door, Close and Apply on the footer. At the
 * 1920 by 1080 window's size (scale 3 for the page's 360 px design height: 640 by 360 GUI px, the image 624 by 344), and at
 * a narrow window's (1024 by 768, scale 2: the image 496 by 368), where the largest design's door scrolls. The data are
 * illustrative: a crude column at 86 % of its feed, its cooling water short.
 */
final class OperationPrototypes {
    private OperationPrototypes() {
    }

    static final OperationColumn.Units UNITS = new OperationColumn.Units(TemperatureUnit.CELSIUS, PressureUnit.BAR, FlowRateUnit.PER_HOUR);

    static List<GuiPrototypes.Prototype> operation() {
        return List.of(new GuiPrototypes.Prototype("operation-1920x1080", 624, 344, (d, s) -> door(d, crude(1, 2, 2))),
                new GuiPrototypes.Prototype("operation-narrow-largest", 496, 368, (d, s) -> door(d, crude(2, 4, 4)), true),
                new GuiPrototypes.Prototype("operation-flooding", 624, 344, (d, s) -> door(d, flooding()), true),
                new GuiPrototypes.Prototype("operation-integrity-stopped", 624, 344, (d, s) -> door(d, stopped())));
    }

    /** A crude column with {@code steam} inlets, {@code draws} and {@code pumparounds}, at 86 % of its 120 kmol/h feed. */
    static OperationView crude(int steam, int draws, int pumparounds) {
        double design = 120 / 3.6, alpha = .86;
        double[] s = new double[steam], d = new double[draws], p = new double[pumparounds];
        for (int j = 0; j < steam; j++) s[j] = .05 / steam;
        for (int j = 0; j < draws; j++) d[j] = .155 + .033 * j;
        for (int j = 0; j < pumparounds; j++) p[j] = -63000 - 28500 * j;
        var set = new Setpoints(design, design, 318.15, 2.5, 0, s, d, p);
        double f = design * alpha;
        var streams = new ArrayList<OperationView.Stream>();
        streams.add(new OperationView.Stream(Port.FEED, 0, f, 613.15, 240000, .35, .62));
        for (int j = 0; j < steam; j++) streams.add(new OperationView.Stream(Port.STEAM, j, f * s[j], 673.15, 350000, .30, .41));
        streams.add(new OperationView.Stream(Port.OFF_GAS, 0, f * .0175, 318.15, 130000, .48, .22));
        streams.add(new OperationView.Stream(Port.SOUR_WATER, 0, f * .051, 318.15, 130000, .40, .18));
        streams.add(new OperationView.Stream(Port.DISTILLATE, 0, f * .262, 318.15, 130000, .51, .57));
        for (int j = 0; j < draws; j++) streams.add(new OperationView.Stream(Port.DRAW, j, f * d[j], 463.15 + 72 * j, 162000 + 13000 * j, .55 - .03 * j, .46 + .03 * j));
        streams.add(new OperationView.Stream(Port.BOTTOMS, 0, f * .377, 604.15, 195000, .58, .64));
        var duties = new ArrayList<OperationView.Duty>();
        duties.add(new OperationView.Duty(OperationView.DutyKind.CONDENSER, 0, -8.51e6 * alpha, -8.51e6));
        for (int j = 0; j < pumparounds; j++) duties.add(new OperationView.Duty(OperationView.DutyKind.PUMPAROUND, j, p[j] * f, p[j] * design));
        duties.add(new OperationView.Duty(OperationView.DutyKind.FANS, 0, 168.2e3 * alpha, 168.2e3));
        var conditions = List.of(new Condition.Active(Condition.COOLING_SHORT, alpha), new Condition.Active(Condition.HIGH_LOAD, .88, 27, "tray 28 at 88 % of flood"));
        return new OperationView(OperationView.Phase.LIMITED, conditions, alpha, null, "LIMITED: condenser, 86 %", true, true, set, null, streams, duties,
                new OperationView.Solve(DriftBands.Trigger.ENTHALPY, true, 45), new OperationView.Trays(16_900, .88, 21_800, 1.02, 28),
                new OperationView.Wear(.3, .81, .38, Metallurgy.CARBON_STEEL));
    }

    /**
     * The crude column stopped after a run on a feed with solids (WP8 of batch 2026-11-16-fouling-corrosion): its trays fouled
     * to 0.8 (68 % of their capacity left), its chrome steel wall weeping; the integrity on the glass, Clean acting on the
     * footer (layout B, 2026-11-16), unscrolled.
     */
    static OperationView stopped() {
        var base = crude(1, 2, 2);
        var conditions = List.of(new Condition.Active(Condition.TRAYS_FOULED, .68, -1, "trays fouled: 68 % of their clean capacity left"),
                new Condition.Active(Condition.WEEPING, .92, -1, "weeping: 92 % of the corrosion allowance used"));
        return new OperationView(OperationView.Phase.STOPPED, conditions, 0, null, "STOPPED", false, true, base.setpoints(), null, List.of(), List.of(), null,
                OperationView.Trays.NONE, new OperationView.Wear(.8, .08, 0, Metallurgy.CHROME_STEEL));
    }

    /** The crude column past flood at its set feed (W7): flooding binds at 92 %, a refused set point leaves the accepted steam and draws. */
    static OperationView flooding() {
        var base = crude(1, 2, 2);
        var s = base.setpoints();
        double[] steam = s.steamPerFeed().clone(), draws = s.drawsPerFeed().clone();
        steam[0] *= .8;
        draws[1] *= .9;
        var accepted = new Setpoints(s.designFeedRate(), s.feedRate(), s.condenserTemperature(), s.refluxRatio(), s.reboilerPerFeed(), steam, draws, s.pumparoundsPerFeed());
        var conditions = List.of(new Condition.Active(Condition.FLOODING, .92, 27, ""), new Condition.Active(Condition.HIGH_LOAD, 1, 27, "tray 28 at 100 % of flood"),
                new Condition.Active(Condition.SETPOINT_REFUSED, "the setpoint solve failed (no convergence), the table of 40 s ago kept"));
        return new OperationView(OperationView.Phase.LIMITED, conditions, .92, null, "LIMITED: flooding, 92 %", true, true, s, accepted, base.streams(), base.duties(),
                base.solve(), new OperationView.Trays(20_300, 1.0, 21_100, 1.09, 28), base.wear());
    }

    /** The Operation page as AssemblyScreen draws it, through the shipped OperationColumn. */
    static void door(GuiPrototypes.Door d, OperationView view) {
        door(d, view, false);
    }

    /** {@link #door(GuiPrototypes.Door, OperationView)}, the glass scrolled to the integrity table where {@code integrity} (WP7f). */
    static void door(GuiPrototypes.Door d, OperationView view, boolean integrity) {
        var t = GuiPrototypes.DIALOG;
        d.title(t.get(AssemblyColumn.KEY + "title"));
        var tabs = AssemblyColumn.tabs(true, true, t);
        var tabSlots = AssemblyColumn.tabSlots(d.w);
        for (int i = 0; i < tabs.size(); i++) {
            var spec = tabs.get(i);
            d.skin.button(d.c, tabSlots.get(i), spec.text(), spec.latched() ? Skin.Press.CURRENT : !spec.active() ? Skin.Press.OFF : Skin.Press.REST, false);
        }
        var status = OperationColumn.status(view, t);
        d.skin.status(d.c, AssemblyColumn.display(d.w), status.text(), status.palette());
        d.skin.hDivider(d.c, 8, d.w - 8, d.h - AssemblyColumn.DIVIDER);
        var box = d.well(AssemblyColumn.glass(d.w, d.h, true));
        // The tables, scrolled with the door to their end where they are taller than the glass.
        int need = OperationColumn.height(view, UNITS, t, box.w() - ScrollView.BAR - 2, d.m);
        var glassView = new ScrollView();
        glassView.layout(box, box.right() - ScrollView.BAR, need);
        while (d.end && glassView.offset() < glassView.max()) glassView.wheel(box.x() + 2, box.y() + 2, -1);
        var lines = need > box.h() ? new Rect(box.x(), box.y(), box.w() - ScrollView.BAR - 2, box.h()) : box;
        int target = integrity ? toIntegrity(view, lines.w(), d.m) : 0;
        while (integrity && glassView.offset() + 12 < target && glassView.offset() < glassView.max()) glassView.wheel(box.x() + 2, box.y() + 2, -1);
        int offset = integrity ? Math.min(target, Math.max(0, need - box.h())) : glassView.offset();
        d.c.clip(box);
        OperationColumn.glass(d.c, lines, offset, view, UNITS, t, d.m);
        d.c.unclip();
        glassView.drawBar(d.c, d.skin);
        // The door column in its view, narrowed for its bar where it is taller than its area (KitDoor).
        var in = new OperationColumn.Input(view, false, UNITS);
        var area = AssemblyColumn.area(d.w, d.h);
        var rows = OperationColumn.rows(in, t);
        int tall = Column.place(rows, area.x(), area.y(), area.w(), d.m, Column.Metrics.COMPACT).bounds().h();
        var column = Column.place(rows, area.x(), area.y(), tall > area.h() ? area.w() - ScrollView.BAR - 4 : area.w(), d.m, Column.Metrics.COMPACT);
        var scroll = new ScrollView();
        scroll.layout(new Rect(area.x() - 2, area.y(), area.w() + 4, area.h()), area.right() - ScrollView.BAR + 2, column.bounds().h());
        while (d.end && scroll.offset() < scroll.max()) scroll.wheel(scroll.viewport().x() + 2, scroll.viewport().y() + 2, -1);
        var values = OperationColumn.values(view.setpoints(), UNITS);
        d.c.clip(scroll.viewport());
        column.draw(d.c, -scroll.offset(), d.skin);
        for (var p : column.rows()) {
            if (p.row() instanceof Column.Field f && scroll.visible(p.slots().get(f.key())))
                d.skin.field(d.c, scroll.onScreen(p.slots().get(f.key())), values.getOrDefault(f.key(), ""), "", false);
            else if (p.row() instanceof Column.Buttons b)
                for (var spec : b.buttons()) {
                    var r = p.slots().get(spec.key());
                    if (scroll.visible(r)) d.skin.button(d.c, scroll.onScreen(r), spec.text(), spec.latched() ? Skin.Press.CURRENT : !spec.active() ? Skin.Press.OFF : Skin.Press.REST, false);
                }
        }
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
        var keys = OperationColumn.footerButtons(in, OperationColumn.applies(in, java.util.Map.of()), t);
        var footer = AssemblyColumn.footer(d.w, d.h, keys.size());
        for (int i = 0; i < keys.size(); i++)
            d.skin.button(d.c, footer.get(i), keys.get(i).text(), !keys.get(i).active() ? Skin.Press.OFF : keys.get(i).key().equals("apply") ? Skin.Press.PRIMARY : Skin.Press.REST, false);
        if (!d.end && d.skin == PanelSkin.LIGHT)
            System.out.printf(java.util.Locale.ROOT, "%-24s %d by %d: door column %d px wide, %d px tall in a %d px view; tables %d px on a %d px glass; %d keys%n", "operation",
                    d.w, d.h, area.w(), tall, area.h(), need, box.h(), ConstructorColumn.buttons(rows).size());
        if (integrity && d.skin == PanelSkin.LIGHT) {
            var wear = OperationColumn.wear(view, t);
            System.out.printf(java.util.Locale.ROOT, "WP7F %s %d by %d: glass %d by %d; the integrity table %d lines%s%n", view.running() ? "running" : "stopped", d.w, d.h, lines.w(), box.h(),
                    OperationColumn.lines(wear, lines.w(), d.m), OperationColumn.fits(wear, lines.w(), d.m) ? "" : " (stacked)");
        }
    }

    // ---- WP7f (batch 2026-11-16-solute-reaction-system): the wall per part, option C as shipped; -Donly=operation-wall ----

    /** The running and the stopped sample at the design size and the smallest window, the glass scrolled to the integrity table. */
    static List<GuiPrototypes.Prototype> wall() {
        var out = new ArrayList<GuiPrototypes.Prototype>();
        for (int[] size : new int[][]{{464, 254}, {320, 240}})
            for (boolean running : new boolean[]{true, false}) {
                boolean r = running;
                out.add(new GuiPrototypes.Prototype("operation-wall-" + (r ? "running" : "stopped") + "-" + size[0] + "x" + size[1], size[0], size[1],
                        (d, s) -> door(d, r ? wallRunning() : wallStopped(), true)));
            }
        return out;
    }

    private static OperationView.Wear.Part part(com.wormzjl.icheme.science.integrity.ColumnParts.Kind kind, int index, double left, double rate,
                                                com.wormzjl.icheme.science.integrity.Mechanism mechanism, double ph) {
        return new OperationView.Wear.Part(kind, index, left, rate, mechanism, !Double.isNaN(ph), ph, Metallurgy.CARBON_STEEL);
    }

    /** Sample 1: the medium crude preset new on carbon steel, its rates from the code (WP7e). */
    static OperationView wallRunning() {
        var sulfidation = com.wormzjl.icheme.science.integrity.Mechanism.SULFIDATION;
        var acid = com.wormzjl.icheme.science.integrity.Mechanism.ACID_CHLORIDE;
        var parts = List.of(part(com.wormzjl.icheme.science.integrity.ColumnParts.Kind.BOTTOM, 0, 1, .40, sulfidation, Double.NaN),
                part(com.wormzjl.icheme.science.integrity.ColumnParts.Kind.DRAW, 0, 1, .04, sulfidation, Double.NaN),
                part(com.wormzjl.icheme.science.integrity.ColumnParts.Kind.DRAW, 1, 1, .01, sulfidation, Double.NaN),
                part(com.wormzjl.icheme.science.integrity.ColumnParts.Kind.DRAW, 2, 1, 0, null, Double.NaN),
                part(com.wormzjl.icheme.science.integrity.ColumnParts.Kind.TOP, 0, 1, 14.36, acid, .94),
                part(com.wormzjl.icheme.science.integrity.ColumnParts.Kind.CONDENSER, 0, 1, 4.20, acid, 1.94));
        var base = crude(1, 3, 2);
        return new OperationView(base.phase(), base.conditions(), base.alpha(), null, base.engine(), true, true, base.setpoints(), null, base.streams(), base.duties(),
                base.solve(), base.trays(), new OperationView.Wear(0, 1, 14.36, Metallurgy.CARBON_STEEL, parts));
    }

    /** Sample 2: the same column worn and stopped: no rates. */
    static OperationView wallStopped() {
        var parts = List.of(part(com.wormzjl.icheme.science.integrity.ColumnParts.Kind.BOTTOM, 0, .97, 0, null, Double.NaN),
                part(com.wormzjl.icheme.science.integrity.ColumnParts.Kind.DRAW, 0, 1, 0, null, Double.NaN),
                part(com.wormzjl.icheme.science.integrity.ColumnParts.Kind.DRAW, 1, 1, 0, null, Double.NaN),
                part(com.wormzjl.icheme.science.integrity.ColumnParts.Kind.DRAW, 2, 1, 0, null, Double.NaN),
                part(com.wormzjl.icheme.science.integrity.ColumnParts.Kind.TOP, 0, .38, 0, null, Double.NaN),
                part(com.wormzjl.icheme.science.integrity.ColumnParts.Kind.CONDENSER, 0, .82, 0, null, Double.NaN));
        var base = crude(1, 3, 2);
        return new OperationView(OperationView.Phase.STOPPED, List.of(), 0, null, "STOPPED", false, true, base.setpoints(), null, List.of(), List.of(), null,
                OperationView.Trays.NONE, new OperationView.Wear(.175, .38, 0, Metallurgy.CARBON_STEEL, parts));
    }

    /** The glass's offset that puts the integrity table at its top: the tables before it, their lines on a glass {@code w} wide and their gaps. */
    static int toIntegrity(OperationView view, int w, com.wormzjl.icheme.client.gui.common.kit.Measure m) {
        var t = GuiPrototypes.DIALOG;
        int y = 0;
        for (var table : OperationColumn.tables(view, UNITS, t)) {
            if (table.getFirst()[0].equals(t.get(OperationColumn.KEY + (target != null ? target : "group.integrity")))) return y;
            y += OperationColumn.PITCH * OperationColumn.lines(table, w, m) + 2 + OperationColumn.TABLE_GAP;
        }
        return 0;
    }

    // ---- WP9 P3 (batch 2026-11-16-solute-reaction-system, option A): the column's Reactions table; -Donly=operation-reactions ----

    /** The table group key a sheet scrolls its glass to (null: the integrity table). */
    static String target;

    /**
     * The shipped Reactions table after Integrity, the glass scrolled to it: the medium crude preset (sour water pH 1.94 from
     * WP7c's test, a 453 s sump, hydrolysis complete, no cores), the column without sour water, and the bottom whose site did
     * not run ("none active").
     */
    static List<GuiPrototypes.Prototype> reactions() {
        var preset = new OperationView.Bottom(453, List.of(new OperationView.Conversion("chloride_hydrolysis", 1), new OperationView.Conversion("asphaltene_reaction", .021),
                new OperationView.Conversion("resin_reaction", .01), new OperationView.Conversion("thermal_cracking", .003), new OperationView.Conversion("core_coking", 0)));
        record Sample(String name, double sourPh, OperationView.Bottom bottom) {
        }
        var out = new ArrayList<GuiPrototypes.Prototype>();
        for (var s : List.of(new Sample("preset", 1.94, preset), new Sample("no-sour-water", Double.NaN, preset), new Sample("none-active", 1.94, null)))
            for (int[] size : new int[][]{{464, 254}, {320, 240}}) {
                if (!s.name().equals("preset") && size[0] == 320) continue;
                out.add(new GuiPrototypes.Prototype("operation-reactions-" + s.name() + "-" + size[0] + "x" + size[1], size[0], size[1], (d, k) -> {
                    target = "group.reactions";
                    try { door(d, wallRunning().withReactions(s.sourPh(), s.bottom()), true); } finally { target = null; }
                }, true));
            }
        return out;
    }
}
