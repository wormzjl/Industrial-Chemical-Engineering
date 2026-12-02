package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter;
import com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter.Look;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.runtime.control.ControlOutput;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Wire;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A program on the Program page's glass (batch 2026-12-01-control-system, brief 5; sheets 01 to 03): its blocks, pins and
 * wires, the last scan's values on the wires, and the hit tests that find a block or a pin under the pointer. A number's wire
 * is solid with its value and unit; a state's wire is dashed, teal while on and grey while off; a bad signal is red; a block or
 * wire of the draft that the running program does not have is amber and shows no value; a part still to pick is yellow. Sizes
 * are design px at zoom 1; a {@link Frame} places them on the canvas. No Minecraft class.
 */
public final class ProgramDiagram {
    /** A number's wire. */
    public static final int NUMBER = 0xFFA9BCC7;
    /** A pin's square, RGB. */
    static final int PIN = 0x8A9AA5;
    /** A source's and a sink's box height; a block's header height and its line a pin. */
    public static final int BOX = 14, HEADER = 13, LINE = 12;
    public static final int SOURCE_MIN = 58, SINK_MIN = 62, BLOCK_MIN = 50, WIDEST = 140;

    /** A value on a wire from the box's last scan: the number in SI, its quality and its dimension. */
    public record Value(double v, boolean good, Dimension dimension) {}

    /** The words and labels the glass shows. */
    public interface Names {
        /** A reading by its id ({@code L-0007}); {@code ?} where the view does not list it. */
        String reading(UUID tag);

        /** A handle as its host and kind read ({@code CV-0012 flow}). */
        String handle(ControlOutput output);

        /** A text under {@code gui.icheme.}. */
        String text(String key);
    }

    /**
     * What the glass shows: the draft, the running program (null: none) and its last values by block id, the selection, the
     * block a refusal names, the output pin armed for a wire.
     */
    public record Input(ProgramDraft draft, @Nullable ProgramDraft running, Map<String, List<Value>> values, Names names,
                        ProgramUnits units, Set<String> selected, @Nullable String refused, @Nullable Pin armed) {}

    /** Where the design's origin stands on the canvas, and the zoom. */
    public record Frame(int ox, int oy, double zoom) {
        public double designX(double cx) {
            return (cx - ox) / zoom;
        }

        public double designY(double cy) {
            return (cy - oy) / zoom;
        }

        public int x(int design) {
            return ox + (int) Math.round(design * zoom);
        }

        public int y(int design) {
            return oy + (int) Math.round(design * zoom);
        }
    }

    /** A pin: block {@code id}'s output ({@code out}) or input pin {@code index}. */
    public record Pin(String id, boolean out, int index) {}

    /** What is under the pointer: a pin, else a block, else nothing. */
    public record Hit(@Nullable String block, @Nullable Pin pin) {
        static final Hit NONE = new Hit(null, null);
    }

    /** A part on the glass, in design px: its box, its texts, its pins' names and its look. */
    public record Part(String id, BlockKinds.Shape shape, int x, int y, int w, int h, String text, String caption, List<String> ins,
                       List<String> outs, Look look, boolean differs, boolean unpicked) {
        public Rect rect() {
            return new Rect(x, y, w, h);
        }

        public int pinY(int i) {
            return shape == BlockKinds.Shape.BLOCK ? y + HEADER + 6 + LINE * i : y + BOX / 2;
        }

        /** The caption's box over the part: a line above its top. */
        public Rect captionRect(Measure m) {
            return new Rect(x, y - 11, Math.max(1, m.width(caption)), 10);
        }
    }

    private final Input in;
    private final Measure m;
    private final Map<String, Part> parts = new LinkedHashMap<>();
    /** The draft's and the running program's blocks by id, the running wires, and each block's difference: looked up, not searched. */
    private final Map<String, ProgramDraft.Node> nodes = new HashMap<>(), was = new HashMap<>();
    private final Set<Wire> wasWires = new HashSet<>();
    private final Map<String, Boolean> differs = new HashMap<>();
    /** Each drawn wire's colour and whether it carries a state, in the draft's wire order. */
    private final int[] wireColours;
    private final boolean[] wireStates;
    /** The value labels: each output's first wire's value text and colour, made once with the diagram. */
    private final List<Label> labels = new ArrayList<>();

    /** A value label: output {@code out} of block {@code from}, its text and its colour. */
    record Label(String from, int out, String text, int colour) {}

    public ProgramDiagram(Input in, Measure m) {
        this.in = in;
        this.m = m;
        for (var node : in.draft().nodes()) nodes.put(node.id(), node);
        if (in.running() != null) {
            for (var node : in.running().nodes()) was.put(node.id(), node);
            wasWires.addAll(in.running().wires());
        }
        for (var node : in.draft().nodes()) parts.put(node.id(), part(node));
        var wires = in.draft().wires();
        wireColours = new int[wires.size()];
        wireStates = new boolean[wires.size()];
        var shown = new HashSet<String>();
        for (int i = 0; i < wires.size(); i++) {
            var wire = wires.get(i);
            wireColours[i] = colour(wire);
            wireStates[i] = state(wire.from(), wire.out());
            if (!shown.add(wire.from() + ":" + wire.out())) continue;
            var v = value(wire.from(), wire.out());
            if (v != null) labels.add(new Label(wire.from(), wire.out(), valueText(v), wireColours[i] == NUMBER ? Palette.TEXT : wireColours[i]));
        }
    }

    public Map<String, Part> parts() {
        return parts;
    }

    public @Nullable Part part(String id) {
        return parts.get(id);
    }

    static final Set<BlockKinds.Kind> STATES = Set.of(BlockKinds.Kind.TOGGLE, BlockKinds.Kind.PUSH, BlockKinds.Kind.COMPARE,
            BlockKinds.Kind.AND, BlockKinds.Kind.OR, BlockKinds.Kind.NOT, BlockKinds.Kind.LATCH, BlockKinds.Kind.TIMER);

    /** Whether node {@code id} of the draft differs from the running program's block of that id (or there is none). */
    public boolean differs(String id) {
        if (in.running() == null) return true;
        return differs.computeIfAbsent(id, k -> {
            var now = nodes.get(k);
            var before = was.get(k);
            return now == null || before == null || !now.block().equals(before.block()) || !java.util.Objects.equals(now.handle(), before.handle());
        });
    }

    /** Whether {@code wire} of the draft differs from the running program's (it has no such wire, or either end differs). */
    public boolean differs(Wire wire) {
        return in.running() == null || !wasWires.contains(wire) || differs(wire.from()) || differs(wire.to());
    }

    /** The value output {@code out} of block {@code id} gave at the last scan, or null (none yet, or the block differs). */
    public @Nullable Value value(String id, int out) {
        if (differs(id)) return null;
        var list = in.values().get(id);
        return list == null || out >= list.size() ? null : list.get(out);
    }

    private String text(Block block, ProgramDraft.Node node) {
        var t = in.names();
        var u = in.units();
        return switch (block) {
            case Block.Tag b -> b.tag().equals(BlockKinds.UNPICKED) ? t.text("control.program.pick_reading") : t.reading(b.tag());
            case Block.Entry b -> u.format(b.value(), b.dimension(), "", "");
            case Block.Constant b -> u.format(b.value(), b.dimension(), "", "");
            case Block.Toggle b -> t.text(b.on() ? "control.program.on" : "control.program.off");
            case Block.Push b -> t.text("control.program.push");
            case Block.Handle b -> node.handle() == null ? t.text("control.program.pick_handle") : t.handle(node.handle());
            case Block.Alarm b -> b.text();
            case Block.Publish b -> b.name();
            default -> t.text(BlockKinds.of(block).key());
        };
    }

    private Look look(ProgramDraft.Node node, BlockKinds.Kind kind, boolean differs) {
        if (node.unpicked()) return Look.YELLOW;
        int stroke = switch (kind) {
            case TAG -> Palette.TEAL;
            case ENTRY, CONSTANT, TOGGLE, PUSH -> Palette.WARN;
            case HANDLE, PUBLISH -> Palette.ACCENT;
            case ALARM -> Palette.RED;
            default -> Palette.LINE;
        };
        int fill = switch (kind) {
            case TAG -> Palette.TEAL_FILL;
            case ALARM -> Palette.RED_FILL;
            default -> FlowsheetPainter.BODY;
        };
        int text = switch (kind) {
            case TAG -> Look.TEAL.text();
            case ENTRY, CONSTANT, TOGGLE, PUSH -> Palette.WARN;
            case ALARM -> Look.RED.text();
            default -> Palette.TEXT;
        };
        // A block the running program does not have stands in amber until Apply; the selection's own frame marks a selection.
        if (differs && in.running() != null) stroke = Palette.WARN;
        if (node.id().equals(in.refused())) stroke = Palette.RED;
        return new Look(fill, stroke, text);
    }

    private Part part(ProgramDraft.Node node) {
        var kind = node.kind();
        boolean differs = differs(node.id());
        // The caption names the block in full (brief 16: "Compare 1" for cmp1); the saved id stays.
        String text = text(node.block(), node), caption = BlockKinds.shown(node.id(), kind, in.names()::text);
        int cw = m.width(caption);
        if (kind.shape == BlockKinds.Shape.BLOCK) {
            int wi = 0, wo = 0;
            for (var s : kind.ins) wi = Math.max(wi, m.width(s));
            for (var s : kind.outs) wo = Math.max(wo, m.width(s));
            int w = Math.max(Math.max(BLOCK_MIN, m.width(text) + 12), Math.max(cw, wi + wo + 18));
            w += w & 1;
            int h = HEADER + LINE * Math.max(kind.ins.size(), kind.outs.size()) + 3;
            return new Part(node.id(), kind.shape, node.x(), node.y(), w, h, text, caption, kind.ins, kind.outs, look(node, kind, differs), differs, node.unpicked());
        }
        int least = kind.shape == BlockKinds.Shape.SOURCE ? SOURCE_MIN : SINK_MIN;
        int w = Math.min(WIDEST, Math.max(Math.max(least, cw), m.width(text) + 10));
        w += w & 1;
        if (m.width(text) > w - 6) text = m.cut(text, w - 6);
        return new Part(node.id(), kind.shape, node.x(), node.y(), w, BOX, text, caption, kind.ins, kind.outs, look(node, kind, differs), differs, node.unpicked());
    }

    /** The design box that holds every part and its caption; null for an empty draft. */
    public @Nullable Rect bounds() {
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE;
        for (var p : parts.values()) {
            x0 = Math.min(x0, p.x() - 4);
            y0 = Math.min(y0, p.y() - 12);
            x1 = Math.max(x1, p.x() + p.w() + 4);
            y1 = Math.max(y1, p.y() + p.h() + 10);
        }
        return parts.isEmpty() ? null : new Rect(x0, y0, x1 - x0, y1 - y0);
    }

    /** A wire's points, design px: straight where its pins are level, else across, along and across; round a block it goes back to. */
    public int[] route(Wire wire) {
        var a = parts.get(wire.from());
        var b = parts.get(wire.to());
        int x0 = a.x() + a.w(), y0 = a.pinY(wire.out()), x1 = b.x(), y1 = b.pinY(wire.in());
        if (y0 == y1 && x1 > x0) return new int[] {x0, y0, x1, y1};
        if (x1 >= x0 + 24) {
            int mid = x0 + 12;
            return new int[] {x0, y0, mid, y0, mid, y1, x1, y1};
        }
        if (x1 > x0 + 8) {
            int mid = (x0 + x1) / 2;
            return new int[] {x0, y0, mid, y0, mid, y1, x1, y1};
        }
        int below = Math.max(a.y() + a.h(), b.y() + b.h()) + 8;
        return new int[] {x0, y0, x0 + 8, y0, x0 + 8, below, x1 - 8, below, x1 - 8, y1, x1, y1};
    }

    /** Whether output {@code out} of block {@code id} carries a state: its last value's dimension, else its kind's. */
    boolean state(String id, int out) {
        var v = in.values().get(id);
        if (!differs(id) && v != null && out < v.size()) return v.get(out).dimension() == Dimension.STATE;
        var node = nodes.get(id);
        return node != null && STATES.contains(node.kind());
    }

    /** A wire's colour: amber where it differs from the running program, red for a bad signal, teal or grey for a state. */
    public int colour(Wire wire) {
        if (in.running() != null && differs(wire)) return Palette.WARN;
        var v = value(wire.from(), wire.out());
        if (v != null && !v.good()) return Palette.RED;
        if (state(wire.from(), wire.out())) return v != null && v.v() != 0 ? Palette.TEAL : Palette.LINE;
        return NUMBER;
    }

    /** A value's text: in the client's units, a state on or off, a bad signal as its word. */
    public String valueText(Value v) {
        var t = in.names();
        if (!v.good()) return t.text("control.program.bad");
        return in.units().format(v.v(), v.dimension(), t.text("control.program.on"), t.text("control.program.off"));
    }

    /** A part's box on the canvas. */
    public static Rect canvasRect(Frame f, Part p) {
        int x0 = f.x(p.x()), y0 = f.y(p.y()), x1 = f.x(p.x() + p.w()), y1 = f.y(p.y() + p.h());
        return new Rect(x0, y0, Math.max(1, x1 - x0), Math.max(1, y1 - y0));
    }

    /** The value labels the glass draws at {@code f}: each output's first wire's value, clear of every block and caption. */
    public List<FlowsheetPainter.Placed> values(FlowsheetPainter p, Frame f) {
        var out = new ArrayList<FlowsheetPainter.Placed>();
        for (var placed : place(p, f)) if (placed != null) out.add(placed);
        return out;
    }

    /** The labels placed at {@code f}, one a label in {@link #labels}' order, null where one found no room; none where the zoom shows none. */
    private List<FlowsheetPainter.Placed> place(FlowsheetPainter p, Frame f) {
        var out = new ArrayList<FlowsheetPainter.Placed>();
        if (!p.labels()) return out;
        for (var part : parts.values()) {
            p.take(canvasRect(f, part));
            if (p.labels()) {
                var cr = part.captionRect(m);
                p.take(new Rect(f.x(cr.x()), f.y(cr.y()), Math.max(1, (int) Math.ceil(cr.w() * p.fontScale())), Math.max(1, (int) Math.ceil(cr.h() * p.fontScale()))));
            }
        }
        for (var label : labels) {
            var a = parts.get(label.from());
            int x = a.x() + a.w() + 4, y = a.pinY(label.out());
            // A block's value stands over its wire; a source's under it, clear of the caption over the next source.
            int first = a.shape() == BlockKinds.Shape.BLOCK ? -6 : 6;
            var placed = p.place(label.text(), x, y + first, 0, 0);
            if (placed == null) placed = p.place(label.text(), x, y - first, 0, 0);
            out.add(placed);
        }
        return out;
    }

    /** Draws the program at {@code f} on {@code c} (clipped by the caller to its glass). */
    public void draw(Canvas c, Frame f) {
        var p = new FlowsheetPainter(c, f.ox(), f.oy(), f.zoom(), 1);
        var wires = in.draft().wires();
        for (int i = 0; i < wires.size(); i++) {
            var wire = wires.get(i);
            if (!parts.containsKey(wire.from()) || !parts.containsKey(wire.to())) continue;
            p.wire(route(wire), false, wireStates[i], wireColours[i]);
        }
        boolean labels = p.labels();
        for (var part : parts.values()) {
            var r = canvasRect(f, part);
            if (in.selected().contains(part.id())) c.outline(r.x() - 2, r.y() - 2, r.w() + 4, r.h() + 4, Palette.TEXT);
            p.box(r.x(), r.y(), r.right(), r.bottom(), part.look());
            for (int i = 0; i < part.ins().size(); i++) pin(p, c, f, part, false, i);
            for (int i = 0; i < part.outs().size(); i++) pin(p, c, f, part, true, i);
            if (!labels) continue;
            if (part.shape() == BlockKinds.Shape.BLOCK) {
                p.label(part.text(), part.x() + part.w() / 2, part.y() + 7, .5f, Palette.ACCENT);
                for (int i = 0; i < part.ins().size(); i++) p.label(part.ins().get(i), part.x() + 5, part.pinY(i), 0, Palette.TEXT);
                for (int i = 0; i < part.outs().size(); i++) p.label(part.outs().get(i), part.x() + part.w() - 5, part.pinY(i), 1, Palette.TEXT);
            } else p.label(part.text(), part.x() + part.w() / 2, part.y() + 7, .5f, part.look().text());
            p.label(part.caption(), part.x(), part.y() - 6, 0, Palette.MUTED);
        }
        // Each label in its own wire's colour, carried with it: no search by text.
        var placed = place(p, f);
        for (int i = 0; i < placed.size(); i++) if (placed.get(i) != null) placed.get(i).write(c, this.labels.get(i).colour());
    }

    private void pin(FlowsheetPainter p, Canvas c, Frame f, Part part, boolean out, int i) {
        int x = out ? part.x() + part.w() : part.x(), y = part.pinY(i);
        p.square(x, y, 4, PIN);
        var armed = in.armed();
        if (armed != null && armed.id().equals(part.id()) && armed.out() == out && armed.index() == i) {
            int cx = f.x(x), cy = f.y(y), half = Math.max(2, (int) Math.round(2 * f.zoom())) + 2;
            c.outline(cx - half - 1, cy - half - 1, 2 * half + 2, 2 * half + 2, Palette.ACCENT);
        }
    }

    /** A pin's hit box on the canvas: its square, at least 7 px across. */
    public static Rect pinRect(Frame f, Part part, boolean out, int i) {
        int x = f.x(out ? part.x() + part.w() : part.x()), y = f.y(part.pinY(i)), half = Math.max(3, (int) Math.round(2 * f.zoom()) + 1);
        return new Rect(x - half, y - half, 2 * half + 1, 2 * half + 1);
    }

    /** A pin's square as it is drawn on the canvas, its edge included ({@code FlowsheetPainter.square} of size 4). */
    public static Rect drawnPinRect(Frame f, Part part, boolean out, int i) {
        int x = f.x(out ? part.x() + part.w() : part.x()), y = f.y(part.pinY(i)), half = Math.max(2, (int) Math.round(2 * f.zoom()));
        return new Rect(x - half - 1, y - half - 1, 2 * half + 2, 2 * half + 2);
    }

    /** Whether canvas point ({@code cx}, {@code cy}) is on pin {@code pin}'s drawn square at {@code f}. */
    public boolean onDrawnPin(Frame f, Pin pin, double cx, double cy) {
        var part = parts.get(pin.id());
        return part != null && drawnPinRect(f, part, pin.out(), pin.index()).contains(cx, cy);
    }

    /** The topmost block whose box holds canvas point ({@code cx}, {@code cy}) at {@code f}, pins aside; null for none. */
    public @Nullable String blockAt(Frame f, double cx, double cy) {
        var list = new ArrayList<>(parts.values());
        for (int k = list.size() - 1; k >= 0; k--) if (canvasRect(f, list.get(k)).contains(cx, cy)) return list.get(k).id();
        return null;
    }

    /**
     * What stands at canvas point ({@code cx}, {@code cy}) at {@code f}: the nearest pin whose box holds it (zoomed out, a block's
     * pins' boxes overlap), then the topmost block.
     */
    public Hit hit(Frame f, double cx, double cy) {
        var list = new ArrayList<>(parts.values());
        Pin best = null;
        double nearest = Double.MAX_VALUE;
        for (int k = list.size() - 1; k >= 0; k--) {
            var part = list.get(k);
            for (int side = 0; side < 2; side++) {
                boolean out = side == 0;
                int n = out ? part.outs().size() : part.ins().size();
                for (int i = 0; i < n; i++) {
                    if (!pinRect(f, part, out, i).contains(cx, cy)) continue;
                    double dx = cx - f.x(out ? part.x() + part.w() : part.x()), dy = cy - f.y(part.pinY(i)), d = dx * dx + dy * dy;
                    if (d < nearest) {
                        nearest = d;
                        best = new Pin(part.id(), out, i);
                    }
                }
            }
        }
        if (best != null) return new Hit(best.id(), best);
        for (int k = list.size() - 1; k >= 0; k--) if (canvasRect(f, list.get(k)).contains(cx, cy)) return new Hit(list.get(k).id(), null);
        return Hit.NONE;
    }
}
