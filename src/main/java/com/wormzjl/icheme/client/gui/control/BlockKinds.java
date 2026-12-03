package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;

/**
 * The block kinds a player places on the Program page (batch 2026-12-01-control-system, brief 5): each kind's family on the
 * palette, its id prefix, its sign on a tile, its pins' names, its look on the glass and the block a new one starts as. One
 * constant a {@link Block} record; no Minecraft class.
 */
public final class BlockKinds {
    private BlockKinds() {}

    /** A UUID no reading or handle has: a template's part still to pick ({@link ProgramDraft#unpicked}). */
    public static final UUID UNPICKED = new UUID(0, 0);

    /** The palette's families, in order. */
    public enum Family { SOURCES, MATH, LOGIC, REGULATE, SINKS }

    /** How a part stands on the glass: a one-line box with an output (a source), a block with pins, a one-line box with an input. */
    public enum Shape { SOURCE, BLOCK, SINK }

    public enum Kind {
        TAG(Family.SOURCES, "tag", null, Shape.SOURCE, List.of(), List.of("out"), id -> new Block.Tag(id, UNPICKED, Dimension.NUMBER)),
        ENTRY(Family.SOURCES, "entry", "12.0", Shape.SOURCE, List.of(), List.of("out"), id -> new Block.Entry(id, Dimension.NUMBER, 0)),
        TOGGLE(Family.SOURCES, "switch", null, Shape.SOURCE, List.of(), List.of("out"), Block.Toggle::new),
        PUSH(Family.SOURCES, "push", null, Shape.SOURCE, List.of(), List.of("out"), Block.Push::new),
        CONSTANT(Family.SOURCES, "const", "1.0", Shape.SOURCE, List.of(), List.of("out"), id -> new Block.Constant(id, Dimension.NUMBER, 1)),
        ADD(Family.MATH, "add", "+", Shape.BLOCK, List.of("a", "b"), List.of("out"), Block.Add::new),
        SUBTRACT(Family.MATH, "sub", "-", Shape.BLOCK, List.of("a", "b"), List.of("out"), Block.Subtract::new),
        MULTIPLY(Family.MATH, "mul", "x", Shape.BLOCK, List.of("a", "b"), List.of("out"), Block.Multiply::new),
        DIVIDE(Family.MATH, "div", "/", Shape.BLOCK, List.of("a", "b"), List.of("out"), Block.Divide::new),
        LINEAR(Family.MATH, "linear", "ax+b", Shape.BLOCK, List.of("x"), List.of("out"), id -> new Block.Linear(id, 1, 0, Dimension.NUMBER)),
        TABLE(Family.MATH, "table", "f(x)", Shape.BLOCK, List.of("x"), List.of("out"),
                id -> new Block.Table(id, new double[] {0, 1}, new double[] {0, 1}, Dimension.NUMBER)),
        MIN(Family.MATH, "min", null, Shape.BLOCK, List.of("a", "b"), List.of("out"), Block.Min::new),
        MAX(Family.MATH, "max", null, Shape.BLOCK, List.of("a", "b"), List.of("out"), Block.Max::new),
        LIMIT(Family.MATH, "limit", null, Shape.BLOCK, List.of("in"), List.of("out"), id -> new Block.Limit(id, 0, 1)),
        RAMP(Family.MATH, "ramp", null, Shape.BLOCK, List.of("in"), List.of("out"), id -> new Block.Ramp(id, 1)),
        COMPARE(Family.LOGIC, "cmp", ">", Shape.BLOCK, List.of("in", "limit"), List.of("out"),
                id -> new Block.Compare(id, Block.Compare.Mode.ABOVE, 0, false)),
        AND(Family.LOGIC, "and", "&", Shape.BLOCK, List.of("a", "b"), List.of("out"), Block.And::new),
        OR(Family.LOGIC, "or", ">=1", Shape.BLOCK, List.of("a", "b"), List.of("out"), Block.Or::new),
        NOT(Family.LOGIC, "not", null, Shape.BLOCK, List.of("in"), List.of("out"), Block.Not::new),
        LATCH(Family.LOGIC, "latch", null, Shape.BLOCK, List.of("set", "reset"), List.of("q"), Block.Latch::new),
        TIMER(Family.LOGIC, "timer", null, Shape.BLOCK, List.of("in"), List.of("out"), id -> new Block.Timer(id, Block.Timer.Mode.ON_DELAY, 10)),
        SELECT(Family.LOGIC, "select", null, Shape.BLOCK, List.of("which", "a", "b"), List.of("out"), Block.Select::new),
        HOLD(Family.REGULATE, "hold", null, Shape.BLOCK, List.of("PV", "SP"), List.of("out"),
                id -> new Block.Hold(id, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, Block.Hold.Action.AUTO, Dimension.NUMBER)),
        RATIO(Family.REGULATE, "ratio", "A:B", Shape.BLOCK, List.of("in", "ratio"), List.of("out"), Block.Ratio::new),
        SPLIT(Family.REGULATE, "split", "1>2", Shape.BLOCK, List.of("share", "total"), List.of("a", "b"), Block.Split::new),
        TOTALIZER(Family.REGULATE, "total", null, Shape.BLOCK, List.of("flow", "reset"), List.of("out"), Block.Totalizer::new),
        HANDLE(Family.SINKS, "handle", null, Shape.SINK, List.of("in"), List.of(), id -> new Block.Handle(id, UNPICKED, Block.Handle.Fail.HOLD, 0)),
        ALARM(Family.SINKS, "alarm", null, Shape.SINK, List.of("in"), List.of(), id -> new Block.Alarm(id, 2, "Alarm")),
        PUBLISH(Family.SINKS, "pub", null, Shape.SINK, List.of("in"), List.of(), id -> new Block.Publish(id, "value"));

        public final Family family;
        /** A new block's id: this prefix and a number ({@code hold1}). */
        public final String prefix;
        /** A sign that is notation ({@code ax+b}, {@code >}, {@code 12.0}), drawn as it stands; null: a word, from {@link #signKey}. */
        @Nullable
        public final String notation;
        public final Shape shape;
        public final List<String> ins, outs;
        private final Function<String, Block> make;

        Kind(Family family, String prefix, @Nullable String notation, Shape shape, List<String> ins, List<String> outs, Function<String, Block> make) {
            this.family = family;
            this.prefix = prefix;
            this.notation = notation;
            this.shape = shape;
            this.ins = ins;
            this.outs = outs;
            this.make = make;
        }

        /** A new block of this kind named {@code id}. */
        public Block make(String id) {
            return make.apply(id);
        }

        /** The key of its name under {@code gui.icheme.}. */
        public String key() {
            return "control.program.block." + name().toLowerCase(Locale.ROOT);
        }

        /** The key under {@code gui.icheme.} of its sign written out (brief 16: no abbreviation), null where the sign is notation. */
        @Nullable
        public String signKey() {
            return notation == null ? "control.program.sign." + name().toLowerCase(Locale.ROOT) : null;
        }

        /** What a palette tile shows inside its box: its notation, else its word through {@code text} (a key under {@code gui.icheme.}). */
        public String sign(Function<String, String> text) {
            return notation != null ? notation : text.apply(signKey());
        }

        /** The key under {@code gui.icheme.} of input or output pin {@code i}'s hover, null where its name says it (the Hold's PV and SP are acronyms). */
        @Nullable
        public String pinKey(boolean out, int i) {
            var names = out ? outs : ins;
            return this == HOLD && !out && i < names.size() ? "control.program.pin." + names.get(i).toLowerCase(Locale.ROOT) : null;
        }
    }

    /**
     * How the screens name block {@code id} of {@code kind} (brief 16): an id its kind's prefix gave, with a number ({@code cmp1}), as the
     * kind's name and the number ("Compare 1"); the bare prefix ({@code mul}) as the name; a name the player or a template gave stays.
     * The saved id does not change. {@code text}: a key under {@code gui.icheme.}.
     */
    public static String shown(String id, Kind kind, Function<String, String> text) {
        if (!id.startsWith(kind.prefix)) return id;
        String number = id.substring(kind.prefix.length());
        if (number.isEmpty()) return text.apply(kind.key());
        return number.charAt(0) != '0' && number.chars().allMatch(c -> c >= '0' && c <= '9') ? text.apply(kind.key()) + " " + number : id;
    }

    /** The kind of {@code block}. */
    public static Kind of(Block block) {
        return switch (block) {
            case Block.Tag b -> Kind.TAG;
            case Block.Entry b -> Kind.ENTRY;
            case Block.Toggle b -> Kind.TOGGLE;
            case Block.Push b -> Kind.PUSH;
            case Block.Constant b -> Kind.CONSTANT;
            case Block.Add b -> Kind.ADD;
            case Block.Subtract b -> Kind.SUBTRACT;
            case Block.Multiply b -> Kind.MULTIPLY;
            case Block.Divide b -> Kind.DIVIDE;
            case Block.Linear b -> Kind.LINEAR;
            case Block.Table b -> Kind.TABLE;
            case Block.Min b -> Kind.MIN;
            case Block.Max b -> Kind.MAX;
            case Block.Limit b -> Kind.LIMIT;
            case Block.Ramp b -> Kind.RAMP;
            case Block.Compare b -> Kind.COMPARE;
            case Block.And b -> Kind.AND;
            case Block.Or b -> Kind.OR;
            case Block.Not b -> Kind.NOT;
            case Block.Latch b -> Kind.LATCH;
            case Block.Timer b -> Kind.TIMER;
            case Block.Select b -> Kind.SELECT;
            case Block.Hold b -> Kind.HOLD;
            case Block.Ratio b -> Kind.RATIO;
            case Block.Split b -> Kind.SPLIT;
            case Block.Totalizer b -> Kind.TOTALIZER;
            case Block.Handle b -> Kind.HANDLE;
            case Block.Alarm b -> Kind.ALARM;
            case Block.Publish b -> Kind.PUBLISH;
        };
    }

    /** The kinds of family {@code family}, in palette order. */
    public static List<Kind> family(Family family) {
        var out = new ArrayList<Kind>();
        for (var kind : Kind.values()) if (kind.family == family) out.add(kind);
        return out;
    }

    /** {@code block} named {@code id}, every other part the same. */
    public static Block renamed(Block block, String id) {
        return switch (block) {
            case Block.Tag b -> new Block.Tag(id, b.tag(), b.dimension());
            case Block.Entry b -> new Block.Entry(id, b.dimension(), b.value());
            case Block.Toggle b -> new Block.Toggle(id, b.on());
            case Block.Push b -> new Block.Push(id);
            case Block.Constant b -> new Block.Constant(id, b.dimension(), b.value());
            case Block.Add b -> new Block.Add(id);
            case Block.Subtract b -> new Block.Subtract(id);
            case Block.Multiply b -> new Block.Multiply(id);
            case Block.Divide b -> new Block.Divide(id);
            case Block.Linear b -> new Block.Linear(id, b.gain(), b.bias(), b.out());
            case Block.Table b -> new Block.Table(id, b.x(), b.y(), b.out());
            case Block.Min b -> new Block.Min(id);
            case Block.Max b -> new Block.Max(id);
            case Block.Limit b -> new Block.Limit(id, b.low(), b.high());
            case Block.Ramp b -> new Block.Ramp(id, b.rate());
            case Block.Compare b -> new Block.Compare(id, b.mode(), b.band(), b.onAtLimit());
            case Block.And b -> new Block.And(id);
            case Block.Or b -> new Block.Or(id);
            case Block.Not b -> new Block.Not(id);
            case Block.Latch b -> new Block.Latch(id);
            case Block.Timer b -> new Block.Timer(id, b.mode(), b.seconds());
            case Block.Select b -> new Block.Select(id);
            case Block.Hold b -> new Block.Hold(id, b.low(), b.high(), b.action(), b.out());
            case Block.Ratio b -> new Block.Ratio(id);
            case Block.Split b -> new Block.Split(id);
            case Block.Totalizer b -> new Block.Totalizer(id);
            case Block.Handle b -> new Block.Handle(id, b.handle(), b.fail(), b.failValue());
            case Block.Alarm b -> new Block.Alarm(id, b.priority(), b.text());
            case Block.Publish b -> new Block.Publish(id, b.name());
        };
    }
}
