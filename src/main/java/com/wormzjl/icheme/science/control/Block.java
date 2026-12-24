package com.wormzjl.icheme.science.control;

import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * A function block of a control program (CONTROL_SYSTEM_PLAN.md section 6), one record a kind. Each has an id
 * ({@code [a-z0-9_]{1,16}}), a count of input and output pins, whether it keeps cells between scans ({@link #memory}), and its
 * cells before its first scan ({@link #initialCells}) and the output its cells stand for ({@link #standing}). What each
 * computes is {@link Scan}'s; which wires and dimensions it accepts is {@link ProgramCompiler}'s.
 */
public sealed interface Block
        permits Block.Tag, Block.Entry, Block.Toggle, Block.Push, Block.Constant,
                Block.Add, Block.Subtract, Block.Min, Block.Max, Block.Multiply, Block.Divide,
                Block.Linear, Block.Table, Block.Limit, Block.Ramp,
                Block.Compare, Block.And, Block.Or, Block.Not, Block.Latch, Block.Timer, Block.Select,
                Block.Hold, Block.Ratio, Block.Split, Block.Totalizer,
                Block.Handle, Block.Alarm, Block.Publish {
    String id();

    /** The number of input pins. */
    int inputs();

    /** The number of output pins. */
    int outputs();

    /** Whether it keeps cells between scans: a loop of wires must pass through such a block. */
    boolean memory();

    /** Its cells before its first scan; empty for a block without memory. */
    default double[] initialCells() {
        return new double[0];
    }

    /** The cells saved {@code values} stand for: themselves, or a longer list where the block's memory has grown since. */
    default double[] savedCells(double[] values) {
        return values;
    }

    /**
     * The signal output {@code pin} stands at while the block holds {@code cells}, in {@code dimension} (the compiler's): what a
     * delayed wire's reader takes where no scan before left an output (the first scan, or cells loaded without outputs). A
     * compare's, a latch's and a timer's state, a totalizer's sum, a ramp's or a hold's last output where it is finite; a
     * push is off. Bad for a block without memory.
     */
    default Signal standing(int pin, double[] cells, Dimension dimension) {
        return Signal.bad(dimension);
    }

    /** {@code id} where it is a valid block id, else an {@link IllegalArgumentException}. */
    static String checkId(String id) {
        if (id == null || !Ids.PATTERN.matcher(id).matches())
            throw new IllegalArgumentException("A block id is 1 to 16 of a-z, 0-9 and _: " + id);
        return id;
    }

    /** {@code value} where it is finite, else an {@link IllegalArgumentException}. */
    private static double finite(double value, String what) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException(what + " is not finite");
        return value;
    }

    /** The id pattern, apart so an interface keeps no mutable state. */
    final class Ids {
        private static final Pattern PATTERN = Pattern.compile("[a-z0-9_]{1,16}");

        private Ids() {}
    }

    // ---- sources -----------------------------------------------------------------------------------------------------

    /** A tag's reading, as {@link Scan.Inputs#tag} gives it, in {@code dimension}. */
    record Tag(String id, UUID tag, Dimension dimension) implements Block {
        public Tag {
            checkId(id);
            Objects.requireNonNull(tag);
            Objects.requireNonNull(dimension);
        }

        public int inputs() { return 0; }
        public int outputs() { return 1; }
        public boolean memory() { return false; }
    }

    /** An operator's number on the faceplate. */
    record Entry(String id, Dimension dimension, double value) implements Block {
        public Entry {
            checkId(id);
            Objects.requireNonNull(dimension);
            if (!dimension.numeric()) throw new IllegalArgumentException("An entry is a number");
            finite(value, "An entry");
        }

        public int inputs() { return 0; }
        public int outputs() { return 1; }
        public boolean memory() { return false; }
    }

    /** An operator's switch: a state. */
    record Toggle(String id, boolean on) implements Block {
        public Toggle {
            checkId(id);
        }

        /** A switch that stands off. */
        public Toggle(String id) {
            this(id, false);
        }

        public int inputs() { return 0; }
        public int outputs() { return 1; }
        public boolean memory() { return false; }
    }

    /** An operator's push button: on for the one scan after a press. Cell 0 is the pending press; off before its first scan. */
    record Push(String id) implements Block {
        public Push {
            checkId(id);
        }

        public int inputs() { return 0; }
        public int outputs() { return 1; }
        public boolean memory() { return true; }
        @Override public double[] initialCells() { return new double[] {0}; }
        /** Off: a pending press shows at its own block's next scan, never through a delayed wire before it. */
        @Override public Signal standing(int pin, double[] cells, Dimension dimension) { return Signal.state(false); }
    }

    /** A fixed number. */
    record Constant(String id, Dimension dimension, double value) implements Block {
        public Constant {
            checkId(id);
            Objects.requireNonNull(dimension);
            if (!dimension.numeric()) throw new IllegalArgumentException("A constant is a number");
            finite(value, "A constant");
        }

        public int inputs() { return 0; }
        public int outputs() { return 1; }
        public boolean memory() { return false; }
    }

    // ---- math --------------------------------------------------------------------------------------------------------

    /** a + b. */
    record Add(String id) implements Block {
        public Add { checkId(id); }
        public int inputs() { return 2; }
        public int outputs() { return 1; }
        public boolean memory() { return false; }
    }

    /** a - b. */
    record Subtract(String id) implements Block {
        public Subtract { checkId(id); }
        public int inputs() { return 2; }
        public int outputs() { return 1; }
        public boolean memory() { return false; }
    }

    /** The lower of a and b. */
    record Min(String id) implements Block {
        public Min { checkId(id); }
        public int inputs() { return 2; }
        public int outputs() { return 1; }
        public boolean memory() { return false; }
    }

    /** The higher of a and b. */
    record Max(String id) implements Block {
        public Max { checkId(id); }
        public int inputs() { return 2; }
        public int outputs() { return 1; }
        public boolean memory() { return false; }
    }

    /** a * b. */
    record Multiply(String id) implements Block {
        public Multiply { checkId(id); }
        public int inputs() { return 2; }
        public int outputs() { return 1; }
        public boolean memory() { return false; }
    }

    /** a / b; bad where b is 0. */
    record Divide(String id) implements Block {
        public Divide { checkId(id); }
        public int inputs() { return 2; }
        public int outputs() { return 1; }
        public boolean memory() { return false; }
    }

    /** gain * x + bias, in {@code out}. */
    record Linear(String id, double gain, double bias, Dimension out) implements Block {
        public Linear {
            checkId(id);
            finite(gain, "A gain");
            finite(bias, "A bias");
            Objects.requireNonNull(out);
            if (!out.numeric()) throw new IllegalArgumentException("A linear block gives a number");
        }

        public int inputs() { return 1; }
        public int outputs() { return 1; }
        public boolean memory() { return false; }
    }

    /** Straight lines between 2 to 8 points, x strictly rising; the end values outside. In {@code out}. */
    record Table(String id, double[] x, double[] y, Dimension out) implements Block {
        public Table {
            checkId(id);
            x = x.clone();
            y = y.clone();
            Objects.requireNonNull(out);
            if (!out.numeric()) throw new IllegalArgumentException("A table gives a number");
            if (x.length != y.length || x.length < 2 || x.length > 8)
                throw new IllegalArgumentException("A table holds 2 to 8 points");
            for (int i = 0; i < x.length; i++) {
                finite(x[i], "A table's x");
                finite(y[i], "A table's y");
                if (i > 0 && !(x[i] > x[i - 1])) throw new IllegalArgumentException("A table's x rises strictly");
            }
        }

        @Override
        public double[] x() { return x.clone(); }

        @Override
        public double[] y() { return y.clone(); }

        @Override
        public boolean equals(Object o) {
            return o instanceof Table t && id.equals(t.id) && Arrays.equals(x, t.x) && Arrays.equals(y, t.y) && out == t.out;
        }

        @Override
        public int hashCode() {
            return Objects.hash(id, Arrays.hashCode(x), Arrays.hashCode(y), out);
        }

        @Override
        public String toString() {
            return "Table[id=" + id + ", x=" + Arrays.toString(x) + ", y=" + Arrays.toString(y) + ", out=" + out + "]";
        }

        public int inputs() { return 1; }
        public int outputs() { return 1; }
        public boolean memory() { return false; }
    }

    /** x held between low and high. */
    record Limit(String id, double low, double high) implements Block {
        public Limit {
            checkId(id);
            if (Double.isNaN(low) || Double.isNaN(high) || low > high)
                throw new IllegalArgumentException("A limit's low is at most its high");
        }

        public int inputs() { return 1; }
        public int outputs() { return 1; }
        public boolean memory() { return false; }
    }

    /**
     * Moves from its last output toward x by at most rate a process second. Cell 0 is its last output (none before its first
     * scan: it then takes x, and its output before that scan is bad).
     */
    record Ramp(String id, double rate) implements Block {
        public Ramp {
            checkId(id);
            if (finite(rate, "A rate") < 0) throw new IllegalArgumentException("A rate is not negative");
        }

        public int inputs() { return 1; }
        public int outputs() { return 1; }
        public boolean memory() { return true; }
        @Override public double[] initialCells() { return new double[] {Double.NaN}; }
        @Override public Signal standing(int pin, double[] cells, Dimension dimension) { return Signal.of(cells[0], dimension); }
    }

    // ---- logic -------------------------------------------------------------------------------------------------------

    /**
     * Whether x stands above (or below) limit, with a dead band on each side: ABOVE turns on above limit + band and off below
     * limit - band, and keeps its last state between. At the limit with no band it is on where {@code onAtLimit}, else it
     * keeps its last state. BELOW is ABOVE inverted. Cell 0 is ABOVE's state, off before the first scan (so ABOVE stands off
     * and BELOW on).
     */
    record Compare(String id, Mode mode, double band, boolean onAtLimit) implements Block {
        public enum Mode { ABOVE, BELOW }

        public Compare {
            checkId(id);
            Objects.requireNonNull(mode);
            if (finite(band, "A band") < 0) throw new IllegalArgumentException("A band is not negative");
        }

        public int inputs() { return 2; }
        public int outputs() { return 1; }
        public boolean memory() { return true; }
        @Override public double[] initialCells() { return new double[] {0}; }
        /** Cell 0's ABOVE state, inverted for BELOW: what the block gives inside its band. */
        @Override public Signal standing(int pin, double[] cells, Dimension dimension) {
            return Signal.state(mode == Mode.ABOVE == (cells[0] != 0));
        }
    }

    /** a and b. */
    record And(String id) implements Block {
        public And { checkId(id); }
        public int inputs() { return 2; }
        public int outputs() { return 1; }
        public boolean memory() { return false; }
    }

    /** a or b. */
    record Or(String id) implements Block {
        public Or { checkId(id); }
        public int inputs() { return 2; }
        public int outputs() { return 1; }
        public boolean memory() { return false; }
    }

    /** Not a. */
    record Not(String id) implements Block {
        public Not { checkId(id); }
        public int inputs() { return 1; }
        public int outputs() { return 1; }
        public boolean memory() { return false; }
    }

    /** Set and reset: reset wins over set, set turns it on, else it keeps its last state. Cell 0 is the state, off at first. */
    record Latch(String id) implements Block {
        public Latch { checkId(id); }
        public int inputs() { return 2; }
        public int outputs() { return 1; }
        public boolean memory() { return true; }
        @Override public double[] initialCells() { return new double[] {0}; }
        @Override public Signal standing(int pin, double[] cells, Dimension dimension) { return Signal.state(cells[0] != 0); }
    }

    /**
     * A timer in process seconds. ON_DELAY: on once a has stayed on for the time; OFF_DELAY: off once a has stayed off for
     * the time; PULSE: on for the time after a turns on. Cells: the time counted, the state, the last input; all 0 (off) at
     * first.
     */
    record Timer(String id, Mode mode, double seconds) implements Block {
        public enum Mode { ON_DELAY, OFF_DELAY, PULSE }

        public Timer {
            checkId(id);
            Objects.requireNonNull(mode);
            if (finite(seconds, "A time") < 0) throw new IllegalArgumentException("A time is not negative");
        }

        public int inputs() { return 1; }
        public int outputs() { return 1; }
        public boolean memory() { return true; }
        @Override public double[] initialCells() { return new double[] {0, 0, 0}; }
        @Override public Signal standing(int pin, double[] cells, Dimension dimension) { return Signal.state(cells[1] != 0); }
    }

    /** a while which is on, b while it is off; only the chosen input's quality counts. Inputs: which, a, b. */
    record Select(String id) implements Block {
        public Select { checkId(id); }
        public int inputs() { return 3; }
        public int outputs() { return 1; }
        public boolean memory() { return false; }
    }

    // ---- regulate ----------------------------------------------------------------------------------------------------

    /**
     * Holds pv at sp by its output, in {@code out}, kept between low and high: the law is the regulator's
     * ({@link Scan.Regulator}). Inputs: pv, sp. Cells: the last output, then the regulator's own ({@link SearchLaw}); none
     * (NaN) before its first scan, when its output is bad.
     */
    record Hold(String id, double low, double high, Action action, Dimension out) implements Block {
        /** How pv answers the output: rising with it (DIRECT), falling (REVERSE), or learned (AUTO). */
        public enum Action { AUTO, DIRECT, REVERSE }

        public Hold {
            checkId(id);
            Objects.requireNonNull(action);
            Objects.requireNonNull(out);
            if (!out.numeric()) throw new IllegalArgumentException("A hold gives a number");
            if (Double.isNaN(low) || Double.isNaN(high) || low > high)
                throw new IllegalArgumentException("A hold's low is at most its high");
        }

        public int inputs() { return 2; }
        public int outputs() { return 1; }
        public boolean memory() { return true; }
        @Override
        public double[] initialCells() {
            var cells = new double[SearchLaw.CELLS];
            java.util.Arrays.fill(cells, Double.NaN);
            return cells;
        }

        @Override public double[] savedCells(double[] values) { return values.length == 3 ? SearchLaw.ofThree(values) : values; }
        @Override public Signal standing(int pin, double[] cells, Dimension dimension) { return Signal.of(cells[0], dimension); }
    }

    /** x * ratio, in x's dimension. Inputs: x, ratio. */
    record Ratio(String id) implements Block {
        public Ratio { checkId(id); }
        public int inputs() { return 2; }
        public int outputs() { return 1; }
        public boolean memory() { return false; }
    }

    /** a = share * total, b = (1 - share) * total, share held between 0 and 1. Inputs: share, total. */
    record Split(String id) implements Block {
        public Split { checkId(id); }
        public int inputs() { return 2; }
        public int outputs() { return 2; }
        public boolean memory() { return false; }
    }

    /**
     * Adds flow * seconds; reset sets 0. A number: kg for a mass flow, m3 for a volume flow. Inputs: flow, reset. Cell 0 is the
     * sum, 0 at first.
     */
    record Totalizer(String id) implements Block {
        public Totalizer { checkId(id); }
        public int inputs() { return 2; }
        public int outputs() { return 1; }
        public boolean memory() { return true; }
        @Override public double[] initialCells() { return new double[] {0}; }
        @Override public Signal standing(int pin, double[] cells, Dimension dimension) { return Signal.of(cells[0], Dimension.NUMBER); }
    }

    // ---- sinks -------------------------------------------------------------------------------------------------------

    /**
     * Writes x to handle {@code handle} ({@link Scan.Result#handles}). Written bad, the handle takes its fail action: hold its
     * last value, go to {@code failValue}, or release to its own settings. One Handle block a handle.
     */
    record Handle(String id, UUID handle, Fail fail, double failValue) implements Block {
        public enum Fail { HOLD, VALUE, RELEASE }

        public Handle {
            checkId(id);
            Objects.requireNonNull(handle);
            Objects.requireNonNull(fail);
            if (Double.isNaN(failValue)) throw new IllegalArgumentException("A fail value is a number");
        }

        public int inputs() { return 1; }
        public int outputs() { return 0; }
        public boolean memory() { return false; }
    }

    /** Raises an alarm of priority 1 to 4 with {@code text} while its state is on. */
    record Alarm(String id, int priority, String text) implements Block {
        public Alarm {
            checkId(id);
            Objects.requireNonNull(text);
            if (priority < 1 || priority > 4) throw new IllegalArgumentException("An alarm's priority is 1 to 4");
            if (text.isBlank() || text.length() > 64) throw new IllegalArgumentException("An alarm's text is 1 to 64 characters");
        }

        public int inputs() { return 1; }
        public int outputs() { return 0; }
        public boolean memory() { return false; }
    }

    /** Publishes x as a value named {@code name}. */
    record Publish(String id, String name) implements Block {
        public Publish {
            checkId(id);
            Objects.requireNonNull(name);
            if (name.isBlank() || name.length() > 32) throw new IllegalArgumentException("A published name is 1 to 32 characters");
        }

        public int inputs() { return 1; }
        public int outputs() { return 0; }
        public boolean memory() { return false; }
    }
}
