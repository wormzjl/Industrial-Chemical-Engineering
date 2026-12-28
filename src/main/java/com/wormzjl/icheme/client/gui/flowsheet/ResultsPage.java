package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.gui.common.DialogColumns;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.Note;
import com.wormzjl.icheme.science.flowsheet.Report;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;

/**
 * The Results tab (batch 2026-11-02-process-simulator, sheets 14 and 15): pick streams and read their properties; what each unit did and the sheet's balance;
 * the Log, each note in the player's units. Rows for the door column, and what the glass draws. Keys: {@code view/<i>}, {@code export}; a click on the list ticks.
 */
public final class ResultsPage {
    public enum View {
        STREAMS, UNITS, LOG
    }

    /** What the player picked. */
    public static final class State {
        public View view = View.STREAMS;
        public final Set<String> ticked = new LinkedHashSet<>();
        public int offset;
    }

    private static final int FIRST = 160, ROW = 12, LINE = 14;
    /** A CSV holds what the table does. */
    private static final int MOST_SHOWN = 6;

    private ResultsPage() {
    }

    public static List<Column.Row> rows(SheetContext x, State state) {
        var rows = new ArrayList<Column.Row>();
        rows.add(Door.group(x.text("results.view"), new Column.Buttons(List.of(Door.position("view/0", x.text("results.streams"), state.view == View.STREAMS), Door.position("view/1", x.text("results.units"), state.view == View.UNITS),
                Door.position("view/2", x.text("results.log"), state.view == View.LOG)))));
        rows.add(Door.group(x.text("results.sheet"), new Column.Buttons(List.of(Door.key("export", x.text("results.export"), x.state().results() != null, null)))));
        var results = x.state().results();
        if (state.view == View.UNITS && results != null) {
            var run = results.run();
            var u = x.units();
            rows.add(Door.group(x.text("results.mass"), Door.meter(x.text("results.in"), u.tonnes(run.massIn()), u.tonnesUnit()), Door.meter(x.text("results.out"), u.tonnes(run.massOut()), u.tonnesUnit()), Door.meter(x.text("results.gap"), SheetUnits.number(2, results.massGap()), "%")));
            var heat = heat(x);
            rows.add(Door.group(x.text("results.heat"), Door.meter(x.text("results.fired"), SheetUnits.megawatts(heat[0]), "MW"), Door.meter(x.text("results.recovered"), SheetUnits.megawatts(heat[1]), "MW"), Door.meter(x.text("results.cooled"), SheetUnits.megawatts(heat[2]), "MW"),
                    Door.meter("heat_gap", x.text("results.gap"), SheetUnits.number(2, results.heatGap()), "%")));
        }
        return rows;
    }

    /** Fired, recovered between streams, and cooled away, W. */
    private static double[] heat(SheetContext x) {
        double fired = 0, recovered = 0, cooled = 0;
        var results = x.state().results();
        for (var unit : x.editor().sheet().units()) {
            double duty = results.reading(unit.id(), "duty");
            if (Double.isNaN(duty)) continue;
            switch (unit.type()) {
                case "fired_heater" -> fired += duty;
                // A batch still's firing and its condenser's duty, over its cycle (batch 2026-11-09-batch-distiller, W7).
                case "batch_still" -> {
                    fired += duty;
                    double condenser = results.reading(unit.id(), "condenser");
                    if (!Double.isNaN(condenser)) cooled += Math.abs(condenser);
                }
                case "exchanger", "kettle" -> recovered += Math.abs(duty);
                case "cooler" -> cooled += Math.abs(duty);
                case CoolingTowerUnit.INDUCED, CoolingTowerUnit.NATURAL -> cooled -= duty;
                default -> {
                }
            }
            for (var part : parts(results, unit)) if (part.endsWith("/condenser")) cooled += Math.abs(results.reading(unit.id(), "condenser"));
        }
        for (var unit : x.editor().sheet().units())
            if (unit.type().equals("column")) for (var id : parts(results, unit)) if (id.contains("/pa ")) {
                var report = results.report(id);
                if (report != null) recovered += Math.abs(report.readings().getOrDefault("duty", 0.0));
            }
        return new double[]{fired, recovered, cooled};
    }

    private static List<String> parts(SheetResults results, Flowsheet.Unit unit) {
        var ids = new ArrayList<String>();
        for (var id : results.run().reports().keySet()) if (id.startsWith(unit.id() + "/")) ids.add(id);
        ids.sort(String::compareTo);
        return ids;
    }

    /** What the status says. */
    public static String status(SheetContext x, State state) {
        var results = x.state().results();
        if (results == null) return x.text("results.none");
        return switch (state.view) {
            case STREAMS -> x.text("results.showing", shown(x, state).size(), x.editor().sheet().streams().size(), results.passes());
            case UNITS -> {
                long warnings = NoteText.all(results.run()).stream().filter(n -> n.severity() == Note.Severity.WARNING).count();
                yield x.text("results.units_status", x.editor().sheet().units().size(), warnings);
            }
            case LOG -> x.text("results.log_status");
        };
    }

    /** The ticked streams the table holds, in the sheet's order, the player's first picks when too many are ticked. */
    public static List<Flowsheet.Stream> shown(SheetContext x, State state) {
        var picked = new ArrayList<Flowsheet.Stream>();
        for (var stream : order(x)) if (state.ticked.contains(stream.id()) && picked.size() < MOST_SHOWN) picked.add(stream);
        return picked;
    }

    /** Streams in list order: feeds, lines, products. */
    public static List<Flowsheet.Stream> order(SheetContext x) {
        var streams = new ArrayList<Flowsheet.Stream>();
        var all = x.editor().sheet().streams();
        for (var stream : all) if (stream.from() == null) streams.add(stream);
        for (var stream : all) if (stream.from() != null && stream.to() != null) streams.add(stream);
        for (var stream : all) if (stream.from() != null && stream.to() == null) streams.add(stream);
        return streams;
    }

    /** The list's well, under the door's rows. */
    public static Rect list(Column column, int bottom) {
        int top = column.bounds().bottom() + 4;
        return new Rect(5, top, SimulatorFrame.RESULT_DOOR - 2, bottom - top);
    }

    /** The stream ticked at a point of the list, or null. */
    public static @Nullable String tick(SheetContext x, Rect list, double px, double py) {
        if (!list.contains(px, py)) return null;
        int i = (int) Math.floor((py - list.y() - 13) / LINE);
        var streams = order(x);
        return i >= 0 && i < streams.size() ? streams.get(i).id() : null;
    }

    public static void toggle(State state, String id) {
        if (!state.ticked.remove(id)) state.ticked.add(id);
    }

    public static void drawList(Canvas c, Skin skin, SheetContext x, State state, Rect list) {
        c.text(x.text("results.streams"), list.x() + 4, list.y() + 3, Palette.MUTED);
        c.clip(list);
        int i = 0;
        for (var stream : order(x)) {
            int y = list.y() + 16 + i * LINE;
            boolean ticked = state.ticked.contains(stream.id());
            if (i % 2 == 1) c.fill(list.x(), y - 3, list.right(), y + 11, DialogColumns.BAND);
            skin.mark(c, list.x() + 5, y, ticked);
            c.text(stream.name(), list.x() + 18, y, ticked ? Palette.TEXT : Palette.MUTED);
            i++;
        }
        c.unclip();
    }

    /** The glass of the view shown. */
    public static void draw(Canvas c, Skin skin, SheetContext x, State state, Rect box) {
        var results = x.state().results();
        if (results == null) {
            c.text(x.text("results.none"), box.x() + 4, box.y() + 5, Palette.MUTED);
            return;
        }
        c.clip(box);
        switch (state.view) {
            case STREAMS -> streams(c, skin, x, state, box);
            case UNITS -> units(c, x, box);
            case LOG -> log(c, x, box);
        }
        c.unclip();
    }

    /** A name in its cell: a bracket that does not fit goes first. */
    private static String fitted(Measure m, String name, int w) {
        int bracket = name.lastIndexOf(" (");
        return m.cut(m.width(name) > w && bracket > 0 ? name.substring(0, bracket) : name, w);
    }

    private static int table(Canvas c, Rect box, List<String[]> rows, int x0, int y, int cell) {
        var m = c.measure();
        for (int r = 0; r < rows.size() && y + 10 < box.bottom(); r++, y += ROW) {
            if (r % 2 == 1) c.fill(box.x(), y - 2, box.right() - 10, y + 10, DialogColumns.BAND);
            var cells = rows.get(r);
            c.text(fitted(m, cells[0], FIRST - 4), x0, y, Palette.TEXT);
            for (int i = 1; i < cells.length; i++) c.text(cells[i], x0 + FIRST + i * cell - m.width(cells[i]), y, Palette.ACCENT);
        }
        return y;
    }

    private static String[] row(String label, List<@Nullable StreamProps> props, Function<StreamProps, String> value) {
        var cells = new String[props.size() + 1];
        cells[0] = label;
        for (int i = 0; i < props.size(); i++) cells[i + 1] = props.get(i) == null ? "" : value.apply(props.get(i));
        return cells;
    }

    private static String mPa(double value) {
        return Double.isNaN(value) ? "" : SheetUnits.number(value * 1e3 < .1 ? 3 : 2, value * 1e3);
    }

    private static void streams(Canvas c, Skin skin, SheetContext x, State state, Rect box) {
        var m = c.measure();
        var picked = shown(x, state);
        if (picked.isEmpty()) {
            c.text(x.text("results.pick"), box.x() + 4, box.y() + 5, Palette.MUTED);
            return;
        }
        int x0 = box.x() + 4, cell = (box.w() - FIRST - 10) / Math.max(picked.size(), MOST_SHOWN), y = box.y() + 4;
        for (int i = 0; i < picked.size(); i++) {
            String name = m.cut(picked.get(i).name(), cell - 4);
            c.text(name, x0 + FIRST + (i + 1) * cell - m.width(name), y, Palette.TEXT);
        }
        c.hLine(box.x() + 2, box.right() - 12, y + 10, Palette.LINE);
        y += LINE;
        c.text(x.text("results.properties"), x0, y, Palette.MUTED);
        y += ROW;
        var u = x.units();
        var props = new ArrayList<@Nullable StreamProps>();
        var solved = new ArrayList<@Nullable FlowStream>();
        for (var stream : picked) {
            props.add(x.props(stream));
            solved.add(x.solved(stream));
        }
        var rows = new ArrayList<String[]>();
        rows.add(row(x.text("label.temperature", u.temperature().symbol()), props, p -> u.t(p.temperature())));
        rows.add(row(x.text("label.pressure", u.pressure().symbol()), props, p -> u.p(p.pressure())));
        rows.add(row(x.text("label.vapour"), props, p -> SheetUnits.number(1, p.vapour())));
        rows.add(row(x.text("label.flow", u.molesUnit()), props, p -> u.moles(p.moles())));
        rows.add(row(x.text("label.flow", u.tonnesUnit()), props, p -> u.tonnes(p.mass())));
        rows.add(row(x.text("label.liquid_volume", u.time().unit("m³")), props, p -> SheetUnits.reading(1, u.time().display(p.liquidVolume()))));
        rows.add(row(x.text("label.density"), props, p -> SheetUnits.number(1, p.density())));
        rows.add(row(x.text("label.liquid_viscosity"), props, p -> mPa(p.liquidMu())));
        rows.add(row(x.text("label.gas_viscosity"), props, p -> mPa(p.gasMu())));
        rows.add(row(x.text("label.mean_weight"), props, p -> SheetUnits.number(1, p.weight())));
        rows.add(row(x.text("label.enthalpy"), props, p -> SheetUnits.number(1, p.enthalpy() / 1e3)));
        y = table(c, box, rows, x0, y, cell);
        y += 4;
        c.hLine(box.x() + 2, box.right() - 12, y, Palette.LINE);
        y += 4;
        c.text(x.text("results.composition"), x0, y, Palette.MUTED);
        y += ROW;
        var names = x.fluids().axis();
        var comp = new ArrayList<String[]>();
        for (int i = 0; i < names.size(); i++) {
            var cells = new String[picked.size() + 1];
            cells[0] = x.fluids().names().apply(names.get(i));
            boolean used = false;
            for (int k = 0; k < picked.size(); k++) {
                var stream = solved.get(k);
                double total = stream == null ? 0 : stream.total();
                double share = total == 0 ? 0 : 100 * stream.amountsView()[i] / total;
                used |= share > 0;
                cells[k + 1] = stream == null ? "" : SheetUnits.reading(2, share);
            }
            if (used) comp.add(cells);
        }
        table(c, box, comp, x0, y, cell);
        y += comp.size() * ROW;
        // The whole streams' Contents under their composition (the owner, 2026-11-22), a row per reading any of them states.
        // In two groups, each under its name where it has a row: the oil's per kg of oil, the free water's per kg of that water.
        var contents = contentsRows(x, solved);
        if (!contents.isEmpty()) {
            y += 4;
            if (y < box.bottom()) c.hLine(box.x() + 2, box.right() - 12, y, Palette.LINE);
            y += 4;
            if (y + 10 < box.bottom()) c.text(x.t().get("fluid.contents_heading"), x0, y, Palette.MUTED);
            y += ROW;
            for (var group : contents) {
                if (y + 10 < box.bottom()) c.text(x.t().get("fluid.contents_" + group.key()), x0, y, Palette.MUTED);
                y += ROW;
                table(c, box, group.rows(), x0, y, cell);
                y += group.rows().size() * ROW;
            }
        }
        var view = new ScrollView();
        view.layout(box, box.right() - ScrollView.BAR, y - box.y());
        view.drawBar(c, skin);
    }

    /** One group of the Contents: its heading's key under {@code contents_} and its rows. */
    record ContentsGroup(String key, List<String[]> rows) {
    }

    /**
     * The picked streams' Contents rows in two groups (the oil's, then the free water's), each row "Sulfur (wt%)" and each
     * stream's value ("" where it states none), in the vessel's row order; a group with no row is left out.
     */
    static List<ContentsGroup> contentsRows(SheetContext x, List<@Nullable FlowStream> solved) {
        var out = new ArrayList<ContentsGroup>();
        var oil = contentsRows(x, solved, List.of("sulfur", com.wormzjl.icheme.science.solute.TagUnits.NITROGEN.key(), "nickel", "vanadium", "asphaltenes", "salt", "resins", "acid", "hydrolysable", "fines", "cracked", com.wormzjl.icheme.science.solute.TagUnits.HYDROGEN_CARBON.key()));
        var water = contentsRows(x, solved, List.of("water_salt", "water_hardness", "water_dissolved_salts", "water_tds", "water_conductivity", "water_acid", "water_base", "water_caustic", "ph"));
        if (!oil.isEmpty()) out.add(new ContentsGroup(com.wormzjl.icheme.client.gui.common.ContentsTable.OIL, oil));
        if (!water.isEmpty()) out.add(new ContentsGroup(com.wormzjl.icheme.client.gui.common.ContentsTable.WATER, water));
        return out;
    }

    /** The picked streams' Contents rows of {@code keys}, in that order. */
    private static List<String[]> contentsRows(SheetContext x, List<@Nullable FlowStream> solved, List<String> keys) {
        var values = new java.util.LinkedHashMap<String, String[]>();
        var units = new java.util.HashMap<String, String>();
        for (var key : keys) values.put(key, null);
        for (int k = 0; k < solved.size(); k++) {
            for (var row : com.wormzjl.icheme.client.gui.common.ContentsTable.rows(StreamContents.contents(x.fluids().model(), solved.get(k)))) {
                if (row.heading() || !values.containsKey(row.key())) continue;
                var cells = values.get(row.key());
                if (cells == null) {
                    cells = new String[solved.size() + 1];
                    java.util.Arrays.fill(cells, "");
                    values.put(row.key(), cells);
                }
                cells[k + 1] = row.value();
                units.put(row.key(), row.unit());
            }
        }
        var rows = new ArrayList<String[]>();
        values.forEach((key, cells) -> {
            if (cells == null) return;
            String label = x.t().get("fluid.contents_" + key);
            cells[0] = units.get(key).isEmpty() ? label : label + " (" + units.get(key) + ")";
            rows.add(cells);
        });
        return rows;
    }

    private static String stateOf(SheetContext x, @Nullable Flowsheet.Stream in, @Nullable Flowsheet.Stream out) {
        return stateOf(x, in, out, true);
    }

    private static String stateOf(SheetContext x, @Nullable Flowsheet.Stream in, @Nullable Flowsheet.Stream out, boolean pressure) {
        var u = x.units();
        var a = x.props(in);
        var b = x.props(out);
        if (in == null || out == null) return in != null ? in.name() : out != null ? out.name() : "";
        String head = x.text("results.from_to", in.name(), out.name());
        if (a == null || b == null) return head;
        if (!pressure) return head + ": " + x.text("results.span_t", u.t(a.temperature()), u.t(b.temperature()), u.temperature().symbol());
        return head + ": " + x.text("results.span", u.t(a.temperature()), u.t(b.temperature()), u.temperature().symbol(), u.p(a.pressure()), u.p(b.pressure()), u.pressure().symbol());
    }

    private static void units(Canvas c, SheetContext x, Rect box) {
        var m = c.measure();
        String[] head = {x.text("results.unit"), x.text("results.kind"), x.text("results.heat_work"), x.text("results.streams")};
        int[] at = {0, 46, 150, 250};
        int y = box.y() + 4, x0 = box.x() + 4;
        for (int i = 0; i < 4; i++) c.text(head[i], x0 + at[i], y, Palette.MUTED);
        c.hLine(box.x() + 2, box.right() - 2, y + 10, Palette.LINE);
        y += LINE;
        var results = x.state().results();
        int r = 0;
        for (var unit : x.editor().sheet().units()) {
            var rows = unitRows(x, results, unit);
            boolean warn = x.state().tone(unit.id()) == SheetState.Tone.WARNING;
            for (int i = 0; i < rows.size(); i++, r++, y += LINE) {
                if (r % 2 == 1) c.fill(box.x(), y - 3, box.right(), y + 11, DialogColumns.BAND);
                if (i == 0) {
                    c.text(unit.name(), x0 + at[0], y, warn ? Palette.WARN : Palette.TEXT);
                    c.text(m.cut(x.t().get(Tiles.name(unit.type())), at[2] - at[1] - 4), x0 + at[1], y, Palette.MUTED);
                }
                c.text(rows.get(i)[0], x0 + at[2], y, Palette.ACCENT);
                c.text(m.cut(rows.get(i)[1], box.right() - x0 - at[3] - 4), x0 + at[3], y, Palette.MUTED);
            }
        }
    }

    /** A unit's lines: its heat or work, what went through. */
    private static List<String[]> unitRows(SheetContext x, SheetResults results, Flowsheet.Unit unit) {
        var rows = new ArrayList<String[]>();
        String id = unit.id();
        double power = results.reading(id, "power"), duty = results.reading(id, "duty");
        // A cooler takes heat out of its stream, and reads below zero as the sheet's other coolers would.
        if (unit.type().equals("cooler")) duty = -Math.abs(duty);
        String work = !Double.isNaN(power) ? SheetUnits.number(1, power / 1e3) + " kW" : !Double.isNaN(duty) ? SheetUnits.megawatts(duty) + " MW" : "0";
        switch (unit.type()) {
            case "exchanger", "kettle" -> rows.add(new String[]{SheetUnits.megawatts(Math.abs(duty)) + " MW", x.text("results.sides", stateOf(x, x.into(id, "tube_in"), x.outOf(id, "tube_out"), false), stateOf(x, x.into(id, "shell_in"), x.outOf(id, "shell_out"), false))});
            case "column" -> {
                for (var part : parts(results, unit)) {
                    var report = results.report(part);
                    if (report == null || !report.readings().containsKey("duty")) continue;
                    String row = part.substring(part.indexOf('/') + 1);
                    if (row.startsWith("pa ")) {
                        String pa = row.substring(3);
                        rows.add(new String[]{SheetUnits.megawatts(Math.abs(report.readings().get("duty"))) + " MW", x.text("results.pa", pa, stateOf(x, x.into(id, "pa/" + pa + "/in"), x.outOf(id, "pa/" + pa + "/out")))});
                    }
                }
                boolean absorber = ColumnDoor.of(unit.params()).absorber();
                double condenser = results.reading(id, "condenser");
                String water = stateOf(x, x.into(id, "condenser_in"), x.outOf(id, "condenser_out"));
                // Air then water (C1): the air cooler's share to 40 °C, then the trim's on the cooling water's pair.
                if (absorber) {
                    // No duty: how far the solvent is loaded, for one that binds its gas.
                    double loading = results.reading(id, "loading");
                    if (!Double.isNaN(loading)) rows.add(new String[]{SheetUnits.number(3, loading), x.text("results.loading")});
                } else if (ColumnDoor.of(unit.params()).condenser() == ColumnComponents.Condenser.AIR_THEN_WATER) {
                    rows.add(new String[]{SheetUnits.megawatts(Math.abs(results.reading(id, "condenser_air"))) + " MW", x.text("results.condenser_air")});
                    rows.add(new String[]{SheetUnits.megawatts(Math.abs(results.reading(id, "condenser_water"))) + " MW", x.text("results.trim", water)});
                } else rows.add(new String[]{SheetUnits.megawatts(Math.abs(condenser)) + " MW", x.text("results.condenser", water)});
                // What a sour water keeps, in all its forms.
                for (String gas : x.fluids().axis()) {
                    double share = results.reading(id, com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit.STRIPPED + gas);
                    if (!Double.isNaN(share)) rows.add(new String[]{SheetUnits.number(1, share * 1e6) + " mg/kg", x.text("results.stripped", x.fluids().names().apply(gas))});
                }
                // Each stripping steam as V3 took it, past its inlet valve (U1b).
                var u = x.units();
                for (var row : ColumnDoor.of(unit.params()).steam()) {
                    double t = results.reading(id, "steam_temperature/" + row.id()), p = results.reading(id, "steam_pressure/" + row.id());
                    if (!Double.isNaN(t) && !Double.isNaN(p))
                        rows.add(new String[]{"", x.text("results.steam", row.id(), u.t(t), u.temperature().symbol(), u.p(p), u.pressure().symbol())});
                }
                var out = new ArrayList<String>();
                for (var stream : x.streams(id, false)) if (!stream.from().port().equals("condenser_out") && !stream.from().port().contains("/out")) out.add(stream.name());
                rows.add(new String[]{"0", x.text("results.column_out", String.join(", ", out))});
            }
            default -> {
                var in = x.streams(id, true);
                var out = x.streams(id, false);
                rows.add(new String[]{work, stateOf(x, in.isEmpty() ? null : in.getFirst(), out.isEmpty() ? null : out.getFirst())});
            }
        }
        return rows;
    }

    /** One line of the Log. */
    public record Line(String text, int tone) {
    }

    /** The Log: the solver's order, each loop's passes and how it ended, the status, the hot sides, the notes. */
    public static List<Line> logLines(SheetContext x) {
        var run = x.state().results().run();
        var sheet = x.editor().sheet();
        var lines = new ArrayList<Line>();
        var order = order(x, run, sheet);
        if (order != null) lines.add(new Line(order, Palette.TEXT));
        for (var loop : run.loops()) {
            for (var pass : run.passes()) if (pass.tears().equals(loop.tears())) lines.add(new Line(pass(x, pass, sheet), Palette.TEXT));
            var tears = new ArrayList<String>();
            for (var tear : loop.tears()) tears.add(NoteText.subject(tear, sheet));
            lines.add(new Line(x.text(loop.closed() ? "results.loop_closed" : "results.loop_open", String.join(", ", tears), loop.passes()), Palette.TEXT));
        }
        lines.add(new Line(x.state().status(x.t(), x.units(), false, x.informationDetail()).text(), Palette.TEXT));
        var checked = checked(x, run, sheet);
        if (checked != null) lines.add(new Line(x.text("log.checked", checked), Palette.TEXT));
        for (var note : NoteText.all(run)) lines.add(new Line(NoteText.text(note, x.t(), sheet, x.units(), x.informationDetail()), note.severity() == Note.Severity.ERROR ? Palette.RED : note.severity() == Note.Severity.WARNING ? Palette.WARN : Palette.TEXT));
        return lines;
    }

    /** The order the solver planned: steps in a row, then each loop with its tears. A source starts nothing, so it is left out. */
    private static @Nullable String order(SheetContext x, FlowsheetRun run, Flowsheet sheet) {
        var parts = new ArrayList<String>();
        var plain = new ArrayList<String>();
        for (var stage : run.order()) {
            var names = stage.calculations().stream().filter(id -> !id.startsWith("feed ")).map(id -> NoteText.subject(id, sheet)).toList();
            if (stage.tears().isEmpty()) {
                plain.addAll(names);
                continue;
            }
            if (!plain.isEmpty()) parts.add(String.join(", ", plain));
            plain.clear();
            parts.add(x.text("log.loop", String.join(", ", names), String.join(", ", stage.tears().stream().map(id -> NoteText.subject(id, sheet)).toList())));
        }
        if (!plain.isEmpty()) parts.add(String.join(", ", plain));
        return parts.isEmpty() ? null : x.text("log.order", String.join(x.text("log.then"), parts));
    }

    /** What a pass did: each duty and where each block set out from, what it took, and how far its tear moved. */
    private static String pass(SheetContext x, FlowsheetRun.Pass pass, Flowsheet sheet) {
        var said = new ArrayList<String>();
        var units = new HashSet<String>();
        for (var step : pass.steps()) {
            String name = NoteText.subject(step.unit(), sheet);
            if (step.failed()) said.add(x.text("log.failed", name));
            else if (step.start() != null) said.add(x.text(step.start() == Report.Start.LEARNED ? "log.from_learned" : "log.from_last", name));
            else if (!Double.isNaN(step.duty()) && units.add(step.unit())) said.add(step.duty() == 0 ? x.text("log.no_duty", name) : x.text("log.duty", name, SheetUnits.megawatts(Math.abs(step.duty()))));
        }
        String seconds = SheetUnits.number(1, pass.seconds());
        String line = said.isEmpty() ? x.text("log.pass_plain", pass.pass(), seconds) : x.text("log.pass", pass.pass(), String.join(", ", said), seconds);
        if (pass.tear() == null) return line;
        String tear = NoteText.subject(pass.tear(), sheet);
        if (!Double.isNaN(pass.moved())) return line + " " + x.text("log.tear_moved", tear, SheetUnits.number(2, 100 * pass.moved()));
        return Double.isNaN(pass.temperature()) ? line : line + " " + x.text("log.tear_out", tear, x.units().t(pass.temperature()), x.units().temperature().symbol());
    }

    /** Each hot side a column rated, by what it has in hand, or null with none: kelvin, and a stripping steam's pressure over its stage (U1b). */
    private static @Nullable String checked(SheetContext x, FlowsheetRun run, Flowsheet sheet) {
        var margins = new ArrayList<String>();
        for (var id : new TreeSet<>(run.reports().keySet())) {
            var margin = run.reports().get(id).readings().get("margin");
            if (margin == null) continue;
            boolean steam = id.contains("/steam ");
            margins.add(NoteText.subject(id.replaceFirst(" check$", ""), sheet) + " " + (steam ? x.units().p(margin) + " " + x.units().pressure().symbol() : SheetUnits.number(1, margin) + " K"));
        }
        return margins.isEmpty() ? null : String.join(", ", margins);
    }

    private static void log(Canvas c, SheetContext x, Rect box) {
        var m = c.measure();
        int y = box.y() + 5, i = 0, width = box.w() - 8;
        for (var line : logLines(x))
            for (var text : m.wrap(line.text(), width)) {
                if (i % 2 == 1) c.fill(box.x(), y - 3, box.right(), y + 11, DialogColumns.BAND);
                c.text(text, box.x() + 4, y, line.tone());
                y += LINE;
                i++;
            }
    }

    /** The table as CSV: one line a stream, in SI. */
    public static String csv(SheetContext x, State state) {
        var out = new StringBuilder("stream,temperature_K,pressure_Pa,vapour_percent,mol_per_s,kg_per_s,density_kg_m3,mean_weight,enthalpy_J_kg\n");
        for (var stream : order(x)) {
            var p = x.props(stream);
            if (p == null) continue;
            out.append('"').append(stream.name().replace("\"", "\"\"")).append('"');
            for (double value : new double[]{p.temperature(), p.pressure(), p.vapour(), p.moles(), p.mass(), p.density(), p.weight(), p.enthalpy()}) out.append(',').append(value);
            out.append('\n');
        }
        return out.toString();
    }

    /** Keys the page itself answers. */
    public static boolean press(State state, String key) {
        if (!key.startsWith("view/")) return false;
        state.view = View.values()[Integer.parseInt(key.substring(5))];
        return true;
    }

    /** Ticks the first streams, so the table opens with something to read. */
    public static void first(SheetContext x, State state) {
        if (!state.ticked.isEmpty()) return;
        for (var stream : order(x)) if (state.ticked.size() < MOST_SHOWN) state.ticked.add(stream.id());
    }
}
