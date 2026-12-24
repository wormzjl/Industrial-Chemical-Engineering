package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The selected block's panel over the Program page's glass (batch 2026-12-01-control-system, brief 5; sheet 01): the block's
 * name, kind and keys first, its entries built from the kit's rows, then its last scan's values. Entries are typed in the
 * client's units ({@link ProgramUnits}) and kept in SI. A reader sees the entries as lines and no keys. No Minecraft class.
 */
public final class ProgramPanel {
    private ProgramPanel() {}

    static final String KEY = ProgramPage.KEY;

    /** The dimensions a numeric entry steps through. */
    static final List<Dimension> NUMERIC = Arrays.stream(Dimension.values()).filter(Dimension::numeric).toList();

    /**
     * What the panel shows: the block on the sheet; whether the player may edit; the units; the dimension its first input carries
     * (null: not known yet, the draft does not compile); a tag's reading or a handle's handle as the glass names it; the
     * dimensions a tag's reading offers; the last scan's outputs as text (empty: none); whether a push block is in the running
     * program, so a press reaches it.
     */
    public record Input(ProgramDraft.Node node, boolean editor, ProgramUnits units, @Nullable Dimension in, String reading,
                        List<Dimension> offered, List<String> values, boolean pressable) {}

    private static String dimension(Dimension d, HeatControlColumn.Texts t) {
        return t.get(KEY + "dimension." + d.name().toLowerCase(Locale.ROOT));
    }

    private static Column.Button key(String key, String text, boolean editor, boolean current, String hint) {
        return new Column.Button(key, text, editor, hint, current);
    }

    /** The panel's rows for {@code in}. */
    public static List<Column.Row> rows(Input in, HeatControlColumn.Texts t) {
        var block = in.node().block();
        var kind = in.node().kind();
        var u = in.units();
        boolean e = in.editor();
        var rows = new ArrayList<Column.Row>();
        var selected = new ArrayList<Column.Row>();
        selected.add(e ? new Column.Wide("name", t.get(KEY + "name.hint")) : new Column.Line(BlockKinds.shown(block.id(), kind, k -> t.get(k)), Palette.TEXT));
        selected.add(new Column.Line(t.get(kind.key()), Palette.MUTED));
        var keys = new ArrayList<Column.Button>();
        if (block instanceof Block.Push) keys.add(new Column.Button("press", t.get(KEY + "press"), in.pressable() && e, t.get(KEY + "press.hint")));
        if (e) keys.add(new Column.Button("delete", t.get(KEY + "delete"), true, t.get(KEY + "delete.hint")));
        if (!keys.isEmpty()) selected.add(new Column.Buttons(keys));
        rows.add(new Column.Group(t.get(KEY + "selected"), t.get(KEY + "selected.hint"), selected));
        switch (block) {
            case Block.Tag b -> {
                var reading = new ArrayList<Column.Row>();
                reading.add(e ? new Column.Buttons(List.of(new Column.Button("pick", in.reading(), true, t.get(KEY + "pick_reading.hint"))))
                        : new Column.Paragraph(in.reading(), Palette.TEXT));
                if (in.offered().size() > 1) {
                    var dims = new ArrayList<Column.Button>();
                    for (var d : in.offered()) dims.add(key("as:" + d.name(), dimension(d, t), e, d == b.dimension(), t.get(KEY + "as.hint")));
                    reading.add(new Column.Buttons(dims));
                }
                rows.add(new Column.Group(t.get(KEY + "reading"), t.get(KEY + "reading.hint"), reading));
            }
            case Block.Entry b -> rows.add(value(b.dimension(), in, t));
            case Block.Constant b -> rows.add(value(b.dimension(), in, t));
            case Block.Toggle b -> rows.add(new Column.Group(t.get(KEY + "switch"), t.get(KEY + "switch.hint"), List.of(new Column.Selector(t.get(KEY + "switch"),
                    new Column.Button("off", t.get(KEY + "off"), e && b.on(), null, !b.on()), new Column.Button("on", t.get(KEY + "on"), e && !b.on(), null, b.on())))));
            case Block.Linear b -> rows.add(new Column.Group(t.get(KEY + "line"), t.get(KEY + "line.hint"), List.of(
                    field("gain", t.get(KEY + "gain"), "", e, t), field("bias", t.get(KEY + "bias"), u.symbol(b.out()), e, t), out(b.out(), e, t))));
            case Block.Table b -> rows.add(new Column.Group(t.get(KEY + "points"), t.get(KEY + "points.hint"), List.of(
                    new Column.Line(t.get(KEY + "points.units", unit(u, in.in(), t), unit(u, b.out(), t)), Palette.MUTED),
                    e ? new Column.Wide("points", t.get(KEY + "points.hint")) : new Column.Paragraph(points(b, u, in.in()), Palette.TEXT), out(b.out(), e, t))));
            case Block.Limit b -> rows.add(new Column.Group(t.get(KEY + "limits"), t.get(KEY + "limits.hint"), List.of(
                    field("low", t.get(KEY + "low"), symbol(in), e, t), field("high", t.get(KEY + "high"), symbol(in), e, t))));
            case Block.Ramp b -> rows.add(new Column.Group(t.get(KEY + "ramp"), t.get(KEY + "ramp.hint"), List.of(
                    field("rate", t.get(KEY + "rate"), symbol(in).isEmpty() ? "/s" : symbol(in) + "/s", e, t))));
            case Block.Compare b -> rows.add(new Column.Group(t.get(KEY + "compare"), t.get(KEY + "compare.hint"), List.of(
                    new Column.Buttons(List.of(key("mode:ABOVE", t.get(KEY + "above"), e, b.mode() == Block.Compare.Mode.ABOVE, t.get(KEY + "above.hint")),
                            key("mode:BELOW", t.get(KEY + "below"), e, b.mode() == Block.Compare.Mode.BELOW, t.get(KEY + "below.hint")))),
                    field("band", t.get(KEY + "band"), symbol(in), e, t),
                    new Column.Buttons(List.of(key("at_limit", t.get(KEY + "at_limit"), e, b.onAtLimit(), t.get(KEY + "at_limit.hint")))))));
            case Block.Timer b -> rows.add(new Column.Group(t.get(KEY + "timer"), t.get(KEY + "timer.hint"), List.of(
                    new Column.Buttons(List.of(key("timer:ON_DELAY", t.get(KEY + "on_delay"), e, b.mode() == Block.Timer.Mode.ON_DELAY, t.get(KEY + "on_delay.hint")),
                            key("timer:OFF_DELAY", t.get(KEY + "off_delay"), e, b.mode() == Block.Timer.Mode.OFF_DELAY, t.get(KEY + "off_delay.hint")),
                            key("timer:PULSE", t.get(KEY + "pulse"), e, b.mode() == Block.Timer.Mode.PULSE, t.get(KEY + "pulse.hint")))),
                    field("seconds", t.get(KEY + "time"), "s", e, t))));
            case Block.Hold b -> {
                rows.add(new Column.Group(t.get(KEY + "limits"), t.get(KEY + "hold_limits.hint"), List.of(
                        field("low", t.get(KEY + "low"), u.symbol(b.out()), e, t), field("high", t.get(KEY + "high"), u.symbol(b.out()), e, t), out(b.out(), e, t))));
                // The keys name the controller, as the trade does: a direct one raises its output on a high reading. The block names the process: DIRECT is a reading that rises with the output.
                rows.add(new Column.Group(t.get(KEY + "action"), t.get(KEY + "action.hint"), List.of(new Column.Buttons(List.of(
                        key("action:AUTO", t.get(KEY + "auto"), e, b.action() == Block.Hold.Action.AUTO, t.get(KEY + "auto.hint")),
                        key("action:REVERSE", t.get(KEY + "direct"), e, b.action() == Block.Hold.Action.REVERSE, t.get(KEY + "direct.hint")),
                        key("action:DIRECT", t.get(KEY + "reverse"), e, b.action() == Block.Hold.Action.DIRECT, t.get(KEY + "reverse.hint")))))));
            }
            case Block.Handle b -> {
                rows.add(new Column.Group(t.get(KEY + "handle"), t.get(KEY + "handle.hint"), List.of(e
                        ? new Column.Buttons(List.of(new Column.Button("pick", in.reading(), true, t.get(KEY + "pick_handle.hint"))))
                        : new Column.Paragraph(in.reading(), Palette.TEXT))));
                var fail = new ArrayList<Column.Row>();
                fail.add(new Column.Buttons(List.of(key("fail:HOLD", t.get(KEY + "fail.hold"), e, b.fail() == Block.Handle.Fail.HOLD, t.get(KEY + "fail.hold.hint")),
                        key("fail:VALUE", t.get(KEY + "fail.value"), e, b.fail() == Block.Handle.Fail.VALUE, t.get(KEY + "fail.value.hint")),
                        key("fail:RELEASE", t.get(KEY + "fail.release"), e, b.fail() == Block.Handle.Fail.RELEASE, t.get(KEY + "fail.release.hint")))));
                if (b.fail() == Block.Handle.Fail.VALUE)
                    fail.add(field("fail_value", t.get(KEY + "fail.go_to"), in.node().handle() == null ? "" : u.symbol(in.node().handle().dimension()), e, t));
                rows.add(new Column.Group(t.get(KEY + "bad_signal"), t.get(KEY + "bad_signal.hint"), fail));
            }
            case Block.Alarm b -> rows.add(new Column.Group(t.get(KEY + "alarm"), t.get(KEY + "alarm.hint"), List.of(
                    new Column.Buttons(List.of(key("priority:1", "1", e, b.priority() == 1, t.get(KEY + "priority.hint")), key("priority:2", "2", e, b.priority() == 2, t.get(KEY + "priority.hint")),
                            key("priority:3", "3", e, b.priority() == 3, t.get(KEY + "priority.hint")), key("priority:4", "4", e, b.priority() == 4, t.get(KEY + "priority.hint")))),
                    e ? new Column.Wide("text", t.get(KEY + "alarm_text.hint")) : new Column.Paragraph(b.text(), Palette.TEXT))));
            case Block.Publish b -> rows.add(new Column.Group(t.get(KEY + "publish"), t.get(KEY + "publish.hint"), List.of(
                    e ? new Column.Wide("published", t.get(KEY + "publish.hint")) : new Column.Paragraph(b.name(), Palette.TEXT))));
            default -> {}
        }
        // The last scan's values last: what the plant reads moves no widget above.
        if (!kind.outs.isEmpty()) {
            var readings = new ArrayList<Column.Row>();
            for (int i = 0; i < kind.outs.size(); i++) {
                String v = i < in.values().size() ? in.values().get(i) : "—";
                int space = v.lastIndexOf(' ');
                boolean unit = space > 0 && !v.equals(t.get(KEY + "bad"));
                readings.add(new Column.Reading("value:" + i, kind.outs.get(i), unit ? v.substring(0, space) : v, unit ? v.substring(space + 1) : "", null));
            }
            rows.add(new Column.Group(t.get(KEY + "readings"), t.get(KEY + "readings.hint"), readings));
        }
        if (e) return rows;
        // A reader's entries are meters showing what each entry holds.
        var shown = fields(in.node(), u, in.in());
        return rows.stream().map(row -> row instanceof Column.Group g ? new Column.Group(g.title(), g.hint(), g.rows().stream()
                .map(r -> r instanceof Column.Reading m && m.value().isEmpty() && shown.containsKey(m.key())
                        ? (Column.Row) new Column.Reading(m.key(), m.label(), shown.get(m.key()), m.unit(), m.hint()) : r).toList()) : row).toList();
    }

    private static String symbol(Input in) {
        return in.in() == null ? "" : in.units().symbol(in.in());
    }

    private static Column.Row field(String key, String label, String unit, boolean editor, HeatControlColumn.Texts t) {
        return editor ? new Column.Field(key, label, unit, null) : new Column.Reading(key, label, "", unit, null);
    }

    /** An entry's value and its dimension key. */
    private static Column.Row value(Dimension d, Input in, HeatControlColumn.Texts t) {
        return new Column.Group(t.get(KEY + "value"), t.get(KEY + "value.hint"), List.of(field("value", t.get(KEY + "value"), in.units().symbol(d), in.editor(), t),
                new Column.Buttons(List.of(new Column.Button("dimension", dimension(d, t), in.editor(), t.get(KEY + "dimension.hint"))))));
    }

    /** An output's dimension key: a press steps to the next. */
    private static Column.Row out(Dimension d, boolean editor, HeatControlColumn.Texts t) {
        return new Column.Buttons(List.of(new Column.Button("dimension", dimension(d, t), editor, t.get(KEY + "dimension.hint"))));
    }

    /** A table column's unit as the group names it: the client's symbol of {@code d}, or "number" where none is known or it has none. */
    private static String unit(ProgramUnits u, @Nullable Dimension d, HeatControlColumn.Texts t) {
        var symbol = d == null ? "" : u.symbol(d);
        return symbol.isEmpty() ? t.get(KEY + "points.number") : symbol;
    }

    /**
     * A table's points as typed: {@code x y; x y}, each column in the client's unit of its dimension (x: the input's {@code in},
     * a plain number where it is not known; y: the table's output). Each point converts on its own: a temperature is affine.
     */
    static String points(Block.Table b, ProgramUnits u, @Nullable Dimension in) {
        var x = b.x();
        var y = b.y();
        var s = new StringBuilder();
        for (int i = 0; i < x.length; i++) s.append(i == 0 ? "" : "; ").append(ProgramUnits.number(in == null ? x[i] : u.display(x[i], in)))
                .append(' ').append(ProgramUnits.number(u.display(y[i], b.out())));
        return s.toString();
    }

    /** What each entry of {@code block} shows when the panel opens, by its key, in the client's units. */
    public static Map<String, String> fields(ProgramDraft.Node node, ProgramUnits u, @Nullable Dimension in) {
        var block = node.block();
        var out = new LinkedHashMap<String, String>();
        out.put("name", block.id());
        java.util.function.BiConsumer<String, Double> put = (k, v) -> out.put(k, ProgramUnits.number(v));
        switch (block) {
            case Block.Entry b -> put.accept("value", u.display(b.value(), b.dimension()));
            case Block.Constant b -> put.accept("value", u.display(b.value(), b.dimension()));
            case Block.Linear b -> {
                put.accept("gain", b.gain());
                put.accept("bias", u.display(b.bias(), b.out()));
            }
            case Block.Table b -> out.put("points", points(b, u, in));
            case Block.Limit b -> {
                put.accept("low", in == null ? b.low() : u.display(b.low(), in));
                put.accept("high", in == null ? b.high() : u.display(b.high(), in));
            }
            case Block.Ramp b -> put.accept("rate", in == null ? b.rate() : u.display(b.rate(), in) - (in == Dimension.TEMPERATURE ? u.display(0, in) : 0));
            case Block.Compare b -> put.accept("band", in == null ? b.band() : difference(u, b.band(), in));
            case Block.Timer b -> put.accept("seconds", b.seconds());
            case Block.Hold b -> {
                put.accept("low", u.display(b.low(), b.out()));
                put.accept("high", u.display(b.high(), b.out()));
            }
            case Block.Handle b -> put.accept("fail_value", node.handle() == null ? b.failValue() : u.display(b.failValue(), node.handle().dimension()));
            case Block.Alarm b -> out.put("text", b.text());
            case Block.Publish b -> out.put("published", b.name());
            default -> {}
        }
        return out;
    }

    /** A difference (a band, a rate) of {@code d} in the client's units: a temperature difference has no offset. */
    private static double difference(ProgramUnits u, double si, Dimension d) {
        return u.display(si, d) - u.display(0, d);
    }

    private static double siDifference(ProgramUnits u, double shown, Dimension d) {
        return u.si(shown, d) - u.si(0, d);
    }

    /**
     * Block {@code b} with entry {@code key} typed as {@code typed} in the client's units; null where the typing is no valid entry
     * (the draft keeps its block until it is). {@code in} is the dimension its first input carries, null where not known (SI).
     */
    public static @Nullable Block entered(ProgramDraft.Node node, String key, String typed, ProgramUnits u, @Nullable Dimension in) {
        var b = node.block();
        // The text the entry shows for the block's own value (rounded for the eye) is that value: an entry put back as it was
        // shown changes nothing.
        if (typed.strip().equals(fields(node, u, in).get(key))) return b;
        try {
            if (key.equals("text") && b instanceof Block.Alarm a) return new Block.Alarm(a.id(), a.priority(), typed);
            if (key.equals("published") && b instanceof Block.Publish p) return new Block.Publish(p.id(), typed);
            if (key.equals("points") && b instanceof Block.Table tb) return table(tb, typed, u, in);
            double v;
            return switch (b) {
                case Block.Entry x when key.equals("value") -> new Block.Entry(x.id(), x.dimension(), finite(u.parse(typed, x.dimension())));
                case Block.Constant x when key.equals("value") -> new Block.Constant(x.id(), x.dimension(), finite(u.parse(typed, x.dimension())));
                case Block.Linear x when key.equals("gain") -> new Block.Linear(x.id(), finite(u.parse(typed, Dimension.NUMBER)), x.bias(), x.out());
                case Block.Linear x when key.equals("bias") -> new Block.Linear(x.id(), x.gain(), finite(u.parse(typed, x.out())), x.out());
                case Block.Limit x when key.equals("low") -> new Block.Limit(x.id(), number(u.parse(typed, in == null ? Dimension.NUMBER : in)), x.high());
                case Block.Limit x when key.equals("high") -> new Block.Limit(x.id(), x.low(), number(u.parse(typed, in == null ? Dimension.NUMBER : in)));
                case Block.Ramp x when key.equals("rate") -> new Block.Ramp(x.id(), finite(in == null ? u.parse(typed, Dimension.NUMBER) : siDifference(u, Double.parseDouble(typed.strip()), in)));
                case Block.Compare x when key.equals("band") -> new Block.Compare(x.id(), x.mode(),
                        finite(in == null ? u.parse(typed, Dimension.NUMBER) : siDifference(u, Double.parseDouble(typed.strip()), in)), x.onAtLimit());
                case Block.Timer x when key.equals("seconds") -> new Block.Timer(x.id(), x.mode(), finite(u.parse(typed, Dimension.NUMBER)));
                case Block.Hold x when key.equals("low") -> new Block.Hold(x.id(), number(u.parse(typed, x.out())), x.high(), x.action(), x.out());
                case Block.Hold x when key.equals("high") -> new Block.Hold(x.id(), x.low(), number(u.parse(typed, x.out())), x.action(), x.out());
                case Block.Handle x when key.equals("fail_value") -> new Block.Handle(x.id(), x.handle(), x.fail(),
                        number(u.parse(typed, node.handle() == null ? Dimension.NUMBER : node.handle().dimension())));
                default -> null;
            };
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private static double finite(double v) {
        if (!Double.isFinite(v)) throw new IllegalArgumentException("not a finite number");
        return v;
    }

    private static double number(double v) {
        if (Double.isNaN(v)) throw new IllegalArgumentException("not a number");
        return v;
    }

    /** A table typed as {@link #points}: each column in the client's unit of its dimension, kept in SI. */
    private static Block.Table table(Block.Table b, String typed, ProgramUnits u, @Nullable Dimension in) {
        var parts = typed.split(";");
        var x = new double[parts.length];
        var y = new double[parts.length];
        for (int i = 0; i < parts.length; i++) {
            var xy = parts[i].strip().split("\\s+");
            if (xy.length != 2) throw new IllegalArgumentException("a point is x and y");
            x[i] = finite(in == null ? Double.parseDouble(xy[0]) : u.si(Double.parseDouble(xy[0]), in));
            y[i] = finite(u.si(Double.parseDouble(xy[1]), b.out()));
        }
        return new Block.Table(b.id(), x, y, b.out());
    }

    /** Block {@code b} after a press of panel key {@code key} (a mode, an action, a fail action, a priority, a switch, a dimension); null for another key. */
    public static @Nullable Block pressed(Block b, String key) {
        int colon = key.indexOf(':');
        String what = colon < 0 ? key : key.substring(0, colon), arg = colon < 0 ? "" : key.substring(colon + 1);
        return switch (b) {
            case Block.Toggle x when what.equals("on") || what.equals("off") -> new Block.Toggle(x.id(), what.equals("on"));
            case Block.Compare x when what.equals("mode") -> new Block.Compare(x.id(), Block.Compare.Mode.valueOf(arg), x.band(), x.onAtLimit());
            case Block.Compare x when what.equals("at_limit") -> new Block.Compare(x.id(), x.mode(), x.band(), !x.onAtLimit());
            case Block.Timer x when what.equals("timer") -> new Block.Timer(x.id(), Block.Timer.Mode.valueOf(arg), x.seconds());
            case Block.Hold x when what.equals("action") -> new Block.Hold(x.id(), x.low(), x.high(), Block.Hold.Action.valueOf(arg), x.out());
            case Block.Hold x when what.equals("dimension") -> new Block.Hold(x.id(), x.low(), x.high(), x.action(), next(x.out()));
            case Block.Handle x when what.equals("fail") -> new Block.Handle(x.id(), x.handle(), Block.Handle.Fail.valueOf(arg), x.failValue());
            case Block.Alarm x when what.equals("priority") -> new Block.Alarm(x.id(), Integer.parseInt(arg), x.text());
            case Block.Entry x when what.equals("dimension") -> new Block.Entry(x.id(), next(x.dimension()), x.value());
            case Block.Constant x when what.equals("dimension") -> new Block.Constant(x.id(), next(x.dimension()), x.value());
            case Block.Linear x when what.equals("dimension") -> new Block.Linear(x.id(), x.gain(), x.bias(), next(x.out()));
            case Block.Table x when what.equals("dimension") -> new Block.Table(x.id(), x.x(), x.y(), next(x.out()));
            default -> null;
        };
    }

    /** The numeric dimension after {@code d}. */
    static Dimension next(Dimension d) {
        int i = NUMERIC.indexOf(d);
        return NUMERIC.get((i + 1) % NUMERIC.size());
    }
}
