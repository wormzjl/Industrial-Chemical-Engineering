package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.runtime.control.ControlOutput;
import com.wormzjl.icheme.runtime.control.ControlSettings;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Wire;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The Program page's ready programs (batch 2026-12-01-control-system, brief 5; sheet 07), each a pure builder of a draft whose
 * readings and handles are still to pick (yellow on the glass), and the simple form's one loop as a draft, block for block
 * the program {@code ControlTemplates.of} builds on the server. No Minecraft class. The blocks stand far enough apart that every
 * output wire keeps room for its value at 464 by 254 (brief 22, the Field Guide cards' spacing: a handle 30 further right after a
 * hold, the ratio wider, the filter closer with room before its subtraction and comparison); a template places only a new
 * draft's blocks, so no saved program moves.
 */
public final class ProgramTemplates {
    private ProgramTemplates() {}

    /** The templates, in the list's order. */
    public enum Template {
        LEVEL, PRESSURE, FLOW, CASCADE, RATIO, SPLIT, OVERRIDE, FILTER, CUTOFF;

        /** The key of its name under {@code gui.icheme.}; {@code .hint} says what it does. */
        public String key() {
            return "control.program.template." + name().toLowerCase(Locale.ROOT);
        }
    }

    /** The draft of {@code template}. */
    public static ProgramDraft of(Template template) {
        return switch (template) {
            case LEVEL -> valve(Dimension.LEVEL_SHARE, 50, Dimension.VOLUME_FLOW);
            case PRESSURE -> valve(Dimension.PRESSURE, 2e5, Dimension.PRESSURE);
            case FLOW -> valve(Dimension.MASS_FLOW, 1, Dimension.MASS_FLOW);
            case CASCADE -> cascade();
            case RATIO -> ratio();
            case SPLIT -> split();
            case OVERRIDE -> override();
            case FILTER -> filter();
            case CUTOFF -> cutoff();
        };
    }

    /**
     * The draft of {@code template} with its parts picked (control system brief 19: the Field Guide's worked cases): each
     * {@code Tag} block named in {@code tags} reads that reading, each {@code Handle} block named in {@code handles} writes that
     * handle; a part named in neither stays to pick. Blocks, ids, places and wires are the template's own.
     */
    public static ProgramDraft of(Template template, java.util.Map<String, UUID> tags, java.util.Map<String, ControlOutput> handles) {
        var draft = of(template);
        var nodes = new ArrayList<ProgramDraft.Node>();
        for (var node : draft.nodes()) {
            var block = node.block();
            if (block instanceof Block.Tag t && tags.containsKey(t.id()))
                nodes.add(new ProgramDraft.Node(new Block.Tag(t.id(), tags.get(t.id()), t.dimension()), node.x(), node.y(), null));
            else if (block instanceof Block.Handle h && handles.containsKey(h.id())) {
                var output = handles.get(h.id());
                nodes.add(new ProgramDraft.Node(new Block.Handle(h.id(), output.id(), h.fail(), h.failValue()), node.x(), node.y(), output));
            } else nodes.add(node);
        }
        return new ProgramDraft(draft.enabled(), nodes, draft.wires());
    }

    private static final class Sheet {
        final List<ProgramDraft.Node> nodes = new ArrayList<>();
        final List<Wire> wires = new ArrayList<>();

        Sheet add(Block block, int x, int y) {
            nodes.add(new ProgramDraft.Node(block, x, y, null));
            return this;
        }

        Sheet add(Block block, int x, int y, @Nullable ControlOutput handle) {
            nodes.add(new ProgramDraft.Node(block, x, y, handle));
            return this;
        }

        Sheet wire(String from, int out, String to, int in) {
            wires.add(new Wire(from, out, to, in));
            return this;
        }

        ProgramDraft draft() {
            return new ProgramDraft(true, nodes, wires);
        }
    }

    private static Block.Tag tag(String id, Dimension dimension) {
        return new Block.Tag(id, BlockKinds.UNPICKED, dimension);
    }

    private static Block.Handle handle(String id) {
        return new Block.Handle(id, BlockKinds.UNPICKED, Block.Handle.Fail.HOLD, 0);
    }

    private static Block.Hold hold(String id, Dimension out) {
        return new Block.Hold(id, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, Block.Hold.Action.AUTO, out);
    }

    /** A control valve's native pair: a reading, its target, a hold and the valve's handle (the level, pressure and flow valves). */
    private static ProgramDraft valve(Dimension reading, double target, Dimension out) {
        return new Sheet().add(tag("pv", reading), 0, 12).add(new Block.Constant("sp", reading, target), 0, 42)
                .add(hold("hold", out), 120, 0).add(handle("out"), 230, 12)
                .wire("pv", 0, "hold", 0).wire("sp", 0, "hold", 1).wire("hold", 0, "out", 0).draft();
    }

    /** A hold's output is another hold's target: a temperature held by a flow held by the valve. */
    private static ProgramDraft cascade() {
        return new Sheet().add(tag("pv", Dimension.TEMPERATURE), 0, 12).add(new Block.Constant("sp", Dimension.TEMPERATURE, 353.15), 0, 42)
                .add(hold("outer", Dimension.MASS_FLOW), 120, 0).add(tag("flow", Dimension.MASS_FLOW), 120, 70)
                .add(hold("inner", Dimension.MASS_FLOW), 240, 30).add(handle("out"), 380, 42)
                .wire("pv", 0, "outer", 0).wire("sp", 0, "outer", 1).wire("flow", 0, "inner", 0).wire("outer", 0, "inner", 1)
                .wire("inner", 0, "out", 0).draft();
    }

    /** One flow follows another, times a ratio. */
    private static ProgramDraft ratio() {
        return new Sheet().add(tag("wild", Dimension.MASS_FLOW), 0, 12).add(new Block.Entry("k", Dimension.NUMBER, .05), 0, 42)
                .add(new Block.Ratio("ratio"), 150, 0).add(handle("out"), 288, 12)
                .wire("wild", 0, "ratio", 0).wire("k", 0, "ratio", 1).wire("ratio", 0, "out", 0).draft();
    }

    /** A hold's output, 0 to 1, shares a total flow between two valves. */
    private static ProgramDraft split() {
        return new Sheet().add(tag("pv", Dimension.PRESSURE), 0, 12).add(new Block.Constant("sp", Dimension.PRESSURE, 2e5), 0, 42)
                .add(new Block.Hold("hold", 0, 1, Block.Hold.Action.AUTO, Dimension.FRACTION), 120, 0)
                .add(new Block.Entry("total", Dimension.MASS_FLOW, 10), 120, 70)
                .add(new Block.Split("split"), 240, 30).add(handle("a"), 380, 42).add(handle("b"), 380, 72)
                .wire("pv", 0, "hold", 0).wire("sp", 0, "hold", 1).wire("hold", 0, "split", 0).wire("total", 0, "split", 1)
                .wire("split", 0, "a", 0).wire("split", 1, "b", 0).draft();
    }

    /** The lower of two holds' outputs: a tank's level wins over a temperature. */
    private static ProgramDraft override() {
        return new Sheet().add(tag("level", Dimension.LEVEL_SHARE), 0, 12).add(new Block.Constant("low", Dimension.LEVEL_SHARE, 20), 0, 42)
                .add(tag("temp", Dimension.TEMPERATURE), 0, 92).add(new Block.Constant("set", Dimension.TEMPERATURE, 343.15), 0, 122)
                .add(hold("guard", Dimension.MASS_FLOW), 120, 0).add(hold("main", Dimension.MASS_FLOW), 120, 80)
                .add(new Block.Min("min"), 240, 40).add(handle("out"), 380, 52)
                .wire("level", 0, "guard", 0).wire("low", 0, "guard", 1).wire("temp", 0, "main", 0).wire("set", 0, "main", 1)
                .wire("guard", 0, "min", 0).wire("main", 0, "min", 1).wire("min", 0, "out", 0).draft();
    }

    /**
     * A filter's pressure drop over a limit latches the changeover to the standby filter until Reset: the corpus image's program
     * ({@code control-7-program.snbt}), its readings and valves still to pick.
     */
    private static ProgramDraft filter() {
        return new Sheet().add(tag("p1", Dimension.PRESSURE), 0, 12).add(tag("p2", Dimension.PRESSURE), 0, 42)
                .add(new Block.Subtract("dp"), 124, 0).add(new Block.Constant("lim", Dimension.PRESSURE, 50_000), 124, 60)
                .add(new Block.Compare("cmp", Block.Compare.Mode.ABOVE, 5_000, false), 259, 30).add(new Block.Push("rst"), 259, 100)
                .add(new Block.Latch("lat"), 344, 60).add(handle("vb"), 437, 52).add(new Block.Not("inv"), 437, 100)
                .add(handle("va"), 514, 112)
                .wire("p1", 0, "dp", 0).wire("p2", 0, "dp", 1).wire("dp", 0, "cmp", 0).wire("lim", 0, "cmp", 1)
                .wire("cmp", 0, "lat", 0).wire("rst", 0, "lat", 1).wire("lat", 0, "vb", 0).wire("lat", 0, "inv", 0)
                .wire("inv", 0, "va", 0).draft();
    }

    /** A high level latches a shutoff valve closed until Reset. */
    private static ProgramDraft cutoff() {
        return new Sheet().add(tag("level", Dimension.LEVEL_SHARE), 0, 12).add(new Block.Constant("high", Dimension.LEVEL_SHARE, 90), 0, 42)
                .add(new Block.Compare("cmp", Block.Compare.Mode.ABOVE, 2, false), 120, 0).add(new Block.Push("rst"), 120, 70)
                .add(new Block.Latch("lat"), 230, 30).add(new Block.Not("inv"), 330, 30).add(handle("out"), 430, 42)
                .wire("level", 0, "cmp", 0).wire("high", 0, "cmp", 1).wire("cmp", 0, "lat", 0).wire("rst", 0, "lat", 1)
                .wire("lat", 0, "inv", 0).wire("inv", 0, "out", 0).draft();
    }

    // ---- the simple form's loop -------------------------------------------------------------------------------------------

    /** The ids the simple form's loop has, as {@code ControlTemplates} names them. */
    public static final String PV = "pv", SP = "sp", COMPARE = "cmp", INVERT = "inv", HOLD = "hold", OUT = "out";

    /**
     * The simple form's loop as a draft (the Program key, "Open as diagram"): reading {@code sensor} in {@code dimension} held at
     * {@code target} by handle {@code output} ({@code inlet}: the valve on the vessel's inlet), the blocks and ids
     * {@code ControlTemplates.of} builds, placed in a row. A null {@code output} leaves the handle to pick.
     */
    public static ProgramDraft loop(UUID sensor, Dimension dimension, double target, @Nullable ControlOutput output, boolean inlet) {
        var s = new Sheet().add(new Block.Tag(PV, sensor, dimension), 0, 12).add(new Block.Constant(SP, dimension, target), 0, 42);
        var kind = output == null ? null : output.kind();
        var out = output == null ? handle(OUT)
                : kind == ControlOutput.Kind.STILL_REFLUX || kind == ControlOutput.Kind.COLUMN_FEED
                ? new Block.Handle(OUT, output.id(), Block.Handle.Fail.VALUE, Double.POSITIVE_INFINITY)
                : new Block.Handle(OUT, output.id(), Block.Handle.Fail.HOLD, 0);
        if (kind == ControlOutput.Kind.VALVE_SWITCH) {
            s.add(new Block.Compare(COMPARE, Block.Compare.Mode.ABOVE, ControlSettings.ON_OFF_BAND * target, false), 120, 0);
            if (inlet) {
                s.add(new Block.Not(INVERT), 230, 12).add(out, 330, 12, output);
                return s.wire(PV, 0, COMPARE, 0).wire(SP, 0, COMPARE, 1).wire(COMPARE, 0, INVERT, 0).wire(INVERT, 0, OUT, 0).draft();
            }
            s.add(out, 230, 12, output);
            return s.wire(PV, 0, COMPARE, 0).wire(SP, 0, COMPARE, 1).wire(COMPARE, 0, OUT, 0).draft();
        }
        if (kind == ControlOutput.Kind.DIVERTER_OUTLET) {
            s.add(new Block.Compare(COMPARE, Block.Compare.Mode.ABOVE, 0, true), 120, 0).add(out, 230, 12, output);
            return s.wire(PV, 0, COMPARE, 0).wire(SP, 0, COMPARE, 1).wire(COMPARE, 0, OUT, 0).draft();
        }
        s.add(hold(HOLD, output == null ? dimension : output.dimension()), 120, 0).add(out, 230, 12, output);
        return s.wire(PV, 0, HOLD, 0).wire(SP, 0, HOLD, 1).wire(HOLD, 0, OUT, 0).draft();
    }

    /**
     * The handle of a simple form's loop on output {@code host}: the kind the server resolves for the box's settings, as the view
     * carries it ({@code ControlPublication}, the box row's {@code handle}; empty or unknown: none, the part stays to pick).
     */
    public static @Nullable ControlOutput loopOutput(long host, String handle) {
        if (handle.isEmpty()) return null;
        try {
            return ControlOutput.of(host, ControlOutput.Kind.valueOf(handle));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }
}
