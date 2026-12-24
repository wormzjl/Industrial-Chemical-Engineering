package com.wormzjl.icheme.science.control;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * One pass of a compiled program (CONTROL_SYSTEM_PLAN.md sections 4 to 6, H5): each block in scan order, once, on its inputs'
 * signals; a delayed wire's reader takes the value its block gave at the last scan, and where no scan left one (the first
 * scan, cells loaded without outputs) the output its block's present cells {@linkplain Block#standing stand for} (with initial
 * cells: an ABOVE compare, a latch, a timer and a push off, a BELOW compare on, a totalizer 0, a ramp and a hold bad). An
 * input that is bad
 * makes every output of its block bad, except where a block says otherwise ({@link Block.Select}). A {@link Block.Hold} asks
 * the regulator for its output. A refusal of the regulator is the scan's status (the first in scan order), and no handle fed
 * from that block, directly or through other blocks, is written. A status that is no refusal ({@code LIMITED LOW},
 * {@code LIMITED HIGH}, {@code SETTLING}) is the scan's status where no refusal stands, and its handles are written. Only +, -, *, / and
 * comparisons: no transcendental math.
 */
public final class Scan {
    private Scan() {}

    /**
     * What a scan reads: each tag's signal in the dimension its {@code Tag} block asks (null for none; one reading may offer
     * two dimensions) and the regulator of its {@link Block.Hold} blocks.
     */
    public interface Inputs {
        Signal tag(UUID tag, Dimension asked);

        Regulator regulator();
    }

    /** The law of a {@link Block.Hold}: its output from pv, sp and its cells, which it may change, over the {@code seconds} since the last scan. */
    public interface Regulator {
        Regulated hold(Block.Hold block, Signal pv, Signal sp, double[] cells, double seconds);
    }

    /**
     * A regulator's answer: the output (in its own dimension: the block's, or the one the law gives), a status (null: none),
     * and whether the status is a refusal, which leaves the block's handles unwritten.
     */
    public record Regulated(Signal out, String status, boolean refused) {
        public Regulated {
            Objects.requireNonNull(out);
            if (refused && status == null) throw new IllegalArgumentException("A refusal says why");
        }

        public static Regulated of(Signal out) {
            return new Regulated(out, null, false);
        }

        public static Regulated refusal(String status, Dimension dimension) {
            return new Regulated(Signal.bad(dimension), status, true);
        }
    }

    /** An alarm a scan raised: the block, its priority and its text. */
    public record Raised(String block, int priority, String text) {}

    /**
     * The cells each memory block keeps between scans, by block id, and the outputs a delayed wire reads at the next scan. An
     * immutable value: a scan returns the next one. A block with no cells yet starts from its {@linkplain Block#initialCells
     * initial cells}; a delayed wire with no output yet, or a bad one, reads what its block's cells {@linkplain Block#standing stand for}.
     */
    public static final class Memory {
        public static final Memory EMPTY = new Memory(Map.of(), Map.of());

        private final Map<String, double[]> cells;
        private final Map<String, Signal[]> outputs;

        private Memory(Map<String, double[]> cells, Map<String, Signal[]> outputs) {
            this.cells = cells;
            this.outputs = outputs;
        }

        /** Block {@code id}'s cells, a copy, or null for none. */
        public double[] cells(String id) {
            var c = cells.get(id);
            return c == null ? null : c.clone();
        }

        /** The signal block {@code id} gave on output {@code pin} at the last scan, for a delayed wire; null for none. */
        public Signal output(String id, int pin) {
            var o = outputs.get(id);
            return o == null || pin >= o.length ? null : o[pin];
        }

        /** This memory with block {@code id}'s cells set to {@code value} (an operator's press, a seeded state). */
        public Memory with(String id, double[] value) {
            var next = new HashMap<>(cells);
            next.put(Block.checkId(id), value.clone());
            return new Memory(Collections.unmodifiableMap(next), outputs);
        }

        /** This memory, and {@code earlier}'s cells and outputs of the blocks this one does not hold. */
        public Memory over(Memory earlier) {
            var c = new HashMap<>(earlier.cells);
            c.putAll(cells);
            var o = new HashMap<>(earlier.outputs);
            o.putAll(outputs);
            return new Memory(Collections.unmodifiableMap(c), Collections.unmodifiableMap(o));
        }
    }

    /**
     * A scan's result: the handles written, in scan order (a bad signal is written too: the runtime applies the handle's fail
     * action), the alarms raised, the values published, the status (null: none), every block's outputs, and the next memory.
     */
    public record Result(Map<UUID, Signal> handles, List<Raised> alarms, Map<String, Signal> published, String status,
                         Map<String, Signal[]> values, Memory memory) {}

    public static Result run(ProgramCompiler.Compiled compiled, Inputs inputs, Memory memory, double seconds) {
        if (!(seconds >= 0) || !Double.isFinite(seconds)) throw new IllegalArgumentException("A scan's time is not negative");
        var blocks = compiled.program().blocks();
        int n = blocks.size();
        var out = new Signal[n][];
        // Whether an output carries a refused hold's answer: a handle fed from it is not written.
        var refusedOut = new boolean[n][];
        var delayedFrom = new boolean[n];
        for (int b = 0; b < n; b++)
            for (var s : compiled.sources().get(b))
                if (s.delayed()) delayedFrom[s.block()] = true;
        var handles = new LinkedHashMap<UUID, Signal>();
        var alarms = new ArrayList<Raised>();
        var published = new LinkedHashMap<String, Signal>();
        var values = new LinkedHashMap<String, Signal[]>();
        var nextCells = new HashMap<String, double[]>();
        var nextOutputs = new HashMap<String, Signal[]>();
        String refusal = null, notice = null;
        for (int b : compiled.order()) {
            var block = blocks.get(b);
            var sources = compiled.sources().get(b);
            var dims = compiled.dimensions().get(b);
            var in = new Signal[sources.size()];
            var inRefused = new boolean[sources.size()];
            for (int k = 0; k < in.length; k++) {
                var s = sources.get(k);
                if (s.delayed()) {
                    var source = blocks.get(s.block());
                    var last = memory.output(source.id(), s.out());
                    // A loop keeps no bad signal: a reading missing at one scan would circle in it for good.
                    in[k] = last != null && last.good() ? last : source.standing(s.out(), cells(source, memory), compiled.dimensions().get(s.block()).get(s.out()));
                } else {
                    in[k] = out[s.block()][s.out()];
                    inRefused[k] = refusedOut[s.block()][s.out()];
                }
            }
            double[] cells = block.memory() ? cells(block, memory) : null;
            var result = new Signal[block.outputs()];
            boolean tainted = false;
            for (boolean r : inRefused) tainted |= r;
            switch (block) {
                case Block.Tag t -> {
                    var read = inputs.tag(t.tag(), t.dimension());
                    result[0] = read == null || !read.dimension().fits(t.dimension())
                            ? Signal.bad(t.dimension())
                            : new Signal(read.value(), t.dimension(), read.good());
                }
                case Block.Entry e -> result[0] = Signal.of(e.value(), e.dimension());
                case Block.Constant c -> result[0] = Signal.of(c.value(), c.dimension());
                case Block.Toggle t -> result[0] = Signal.state(t.on());
                case Block.Push p -> {
                    result[0] = Signal.state(cells[0] != 0);
                    cells[0] = 0;
                }
                case Block.Add a -> result[0] = math(in, dims.get(0), in[0].value() + in[1].value());
                case Block.Subtract s -> result[0] = math(in, dims.get(0), in[0].value() - in[1].value());
                case Block.Min m -> result[0] = math(in, dims.get(0), Math.min(in[0].value(), in[1].value()));
                case Block.Max m -> result[0] = math(in, dims.get(0), Math.max(in[0].value(), in[1].value()));
                case Block.Multiply m -> result[0] = math(in, dims.get(0), in[0].value() * in[1].value());
                case Block.Divide d -> result[0] = in[1].value() == 0
                        ? Signal.bad(dims.get(0))
                        : math(in, dims.get(0), in[0].value() / in[1].value());
                case Block.Linear l -> result[0] = math(in, dims.get(0), l.gain() * in[0].value() + l.bias());
                case Block.Table t -> result[0] = math(in, dims.get(0), table(t, in[0].value()));
                case Block.Limit l -> result[0] = math(in, dims.get(0), Math.clamp(in[0].value(), l.low(), l.high()));
                case Block.Ramp r -> {
                    if (good(in)) {
                        double x = in[0].value(), last = cells[0], step = r.rate() * seconds;
                        double next = Double.isNaN(last) ? x : x > last + step ? last + step : x < last - step ? last - step : x;
                        cells[0] = next;
                        result[0] = Signal.of(next, dims.get(0));
                    } else result[0] = Signal.bad(dims.get(0));
                }
                case Block.Compare c -> {
                    if (good(in)) {
                        double x = in[0].value(), limit = in[1].value();
                        boolean above;
                        if (x > limit + c.band()) above = true;
                        else if (x < limit - c.band()) above = false;
                        else if (c.band() == 0 && c.onAtLimit()) above = true;
                        else above = cells[0] != 0;
                        cells[0] = above ? 1 : 0;
                        result[0] = Signal.state(c.mode() == Block.Compare.Mode.ABOVE == above);
                    } else result[0] = Signal.bad(Dimension.STATE);
                }
                case Block.And a -> result[0] = good(in) ? Signal.state(in[0].on() && in[1].on()) : Signal.bad(Dimension.STATE);
                case Block.Or o -> result[0] = good(in) ? Signal.state(in[0].on() || in[1].on()) : Signal.bad(Dimension.STATE);
                case Block.Not x -> result[0] = good(in) ? Signal.state(!in[0].on()) : Signal.bad(Dimension.STATE);
                case Block.Latch l -> {
                    if (good(in)) {
                        if (in[1].on()) cells[0] = 0;
                        else if (in[0].on()) cells[0] = 1;
                        result[0] = Signal.state(cells[0] != 0);
                    } else result[0] = Signal.bad(Dimension.STATE);
                }
                case Block.Timer t -> {
                    if (good(in)) {
                        result[0] = Signal.state(timer(t, in[0].on(), cells, seconds));
                    } else result[0] = Signal.bad(Dimension.STATE);
                }
                case Block.Select s -> {
                    if (!in[0].good()) result[0] = Signal.bad(dims.get(0));
                    else {
                        int chosen = in[0].on() ? 1 : 2;
                        var x = in[chosen];
                        result[0] = new Signal(x.value(), dims.get(0), x.good());
                        tainted = inRefused[0] || inRefused[chosen];
                    }
                }
                case Block.Hold h -> {
                    if (good(in)) {
                        var regulated = inputs.regulator().hold(h, in[0], in[1], cells, seconds);
                        result[0] = regulated.out();
                        if (regulated.refused()) {
                            tainted = true;
                            if (refusal == null) refusal = regulated.status();
                        } else if (regulated.status() != null && notice == null) notice = regulated.status();
                    } else result[0] = Signal.bad(dims.get(0));
                }
                case Block.Ratio r -> result[0] = math(in, dims.get(0), in[0].value() * in[1].value());
                case Block.Split s -> {
                    if (good(in)) {
                        double share = Math.clamp(in[0].value(), 0, 1), total = in[1].value();
                        result[0] = Signal.of(share * total, dims.get(0));
                        result[1] = Signal.of((1 - share) * total, dims.get(1));
                    } else {
                        result[0] = Signal.bad(dims.get(0));
                        result[1] = Signal.bad(dims.get(1));
                    }
                }
                case Block.Totalizer t -> {
                    if (good(in)) {
                        cells[0] = in[1].on() ? 0 : cells[0] + in[0].value() * seconds;
                        result[0] = Signal.of(cells[0], Dimension.NUMBER);
                    } else result[0] = Signal.bad(Dimension.NUMBER);
                }
                case Block.Handle h -> {
                    if (!tainted) handles.put(h.handle(), in[0]);
                }
                case Block.Alarm a -> {
                    if (in[0].on()) alarms.add(new Raised(a.id(), a.priority(), a.text()));
                }
                case Block.Publish p -> published.put(p.name(), in[0]);
            }
            out[b] = result;
            refusedOut[b] = new boolean[result.length];
            java.util.Arrays.fill(refusedOut[b], tainted);
            values.put(block.id(), result.clone());
            if (cells != null) nextCells.put(block.id(), cells);
            if (delayedFrom[b]) nextOutputs.put(block.id(), result.clone());
        }
        return new Result(Collections.unmodifiableMap(handles), List.copyOf(alarms), Collections.unmodifiableMap(published),
                refusal != null ? refusal : notice, Collections.unmodifiableMap(values),
                new Memory(Collections.unmodifiableMap(nextCells), Collections.unmodifiableMap(nextOutputs)));
    }

    /** Block {@code block}'s cells in {@code memory} (a copy), or its initial cells where the memory holds none of its size. */
    private static double[] cells(Block block, Memory memory) {
        var cells = memory.cells(block.id());
        var initial = block.initialCells();
        return cells == null || cells.length != initial.length ? initial : cells;
    }

    private static boolean good(Signal[] in) {
        for (var s : in)
            if (!s.good()) return false;
        return true;
    }

    /** A number block's output: bad where an input is bad (or the value is not finite), else {@code value} in {@code dimension}. */
    private static Signal math(Signal[] in, Dimension dimension, double value) {
        return good(in) ? Signal.of(value, dimension) : Signal.bad(dimension);
    }

    /** Straight lines between the table's points; the end values outside. */
    static double table(Block.Table t, double x) {
        double[] xs = t.x(), ys = t.y();
        int last = xs.length - 1;
        if (x <= xs[0]) return ys[0];
        if (x >= xs[last]) return ys[last];
        int i = 0;
        while (x >= xs[i + 1]) i++;
        return ys[i] + (ys[i + 1] - ys[i]) * (x - xs[i]) / (xs[i + 1] - xs[i]);
    }

    /**
     * A timer's state after input {@code on} over {@code seconds}; cells: the time counted, the state, the last input.
     * ON_DELAY counts while the input stays on and turns on at the time; OFF_DELAY counts while it stays off and turns off at
     * the time; PULSE turns on at a rising input and off once the time has run.
     */
    private static boolean timer(Block.Timer t, boolean on, double[] cells, double seconds) {
        boolean was = cells[2] != 0, state = cells[1] != 0;
        double counted = cells[0];
        switch (t.mode()) {
            case ON_DELAY -> {
                counted = on ? (was ? counted + seconds : 0) : 0;
                state = on && counted >= t.seconds();
            }
            case OFF_DELAY -> {
                if (on) {
                    counted = 0;
                    state = true;
                } else {
                    counted = was ? 0 : counted + seconds;
                    state = state && counted < t.seconds();
                }
            }
            case PULSE -> {
                if (on && !was && !state) {
                    counted = 0;
                    state = counted < t.seconds();
                } else if (state) {
                    counted += seconds;
                    state = counted < t.seconds();
                }
            }
        }
        cells[0] = counted;
        cells[1] = state ? 1 : 0;
        cells[2] = on ? 1 : 0;
        return state;
    }
}
