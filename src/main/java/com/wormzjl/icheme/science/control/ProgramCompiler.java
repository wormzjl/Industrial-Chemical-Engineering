package com.wormzjl.icheme.science.control;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.UUID;

/**
 * Compiles a {@link Program} for {@link Scan}: every input wired once, the tags and handles known to the controller, the
 * dimensions agreeing, and one scan order (CONTROL_SYSTEM_PLAN.md sections 4 and 5, H5). The order is Kahn's over the wires,
 * ties by the block's place in the program. A loop of wires must pass through a memory block: in each loop the wires that
 * leave its first memory block (by place) and stay inside it are delayed, their reader taking the value the block gave at
 * the last scan (where none, the output its cells {@linkplain Block#standing stand for}); then the blocks are sorted again. A
 * program that does not compile is refused with the block named.
 */
public final class ProgramCompiler {
    private ProgramCompiler() {}

    /**
     * What the controller sees: a tag's and a handle's dimension, null for one it does not know. A tag is asked in the dimension
     * its {@code Tag} block reads ({@code asked}): one reading may offer two (a flowmeter its mass and its volume flow), and
     * the catalog answers the one it offers of them, which the block's dimension must fit.
     */
    public interface Catalog {
        Dimension tag(UUID tag, Dimension asked);

        Dimension handle(UUID handle);
    }

    /** Why a program does not compile. */
    public enum Reason {
        TOO_MANY_BLOCKS,
        UNKNOWN_BLOCK,
        UNKNOWN_PIN,
        UNWIRED_INPUT,
        TWO_WIRES_ONE_INPUT,
        DIMENSION,
        UNKNOWN_TAG,
        UNKNOWN_HANDLE,
        HANDLE_TWICE,
        LOOP_WITHOUT_MEMORY
    }

    /** A program that does not compile: the block the refusal names and why. */
    public static final class Refused extends RuntimeException {
        private final String block;
        private final Reason reason;

        public Refused(String block, Reason reason) {
            super(reason + " at " + block, null, false, false);
            this.block = block;
            this.reason = reason;
        }

        public String block() {
            return block;
        }

        public Reason reason() {
            return reason;
        }
    }

    /** Where an input reads: output pin {@code out} of the block at {@code block} in the program, now or (delayed) at the last scan. */
    public record Source(int block, int out, boolean delayed) {}

    /**
     * A compiled program: the blocks' places in scan order, each block's input sources (by place in the program), the delayed
     * wires, and each block's output dimensions.
     */
    public record Compiled(Program program, List<Integer> order, List<List<Source>> sources, List<Wire> delayed,
                           List<List<Dimension>> dimensions) {
        public Compiled {
            order = List.copyOf(order);
            sources = sources.stream().map(List::copyOf).toList();
            delayed = List.copyOf(delayed);
            dimensions = dimensions.stream().map(List::copyOf).toList();
        }
    }

    public static Compiled compile(Program program, Catalog catalog) {
        var blocks = program.blocks();
        int n = blocks.size();
        if (n > Program.LIMIT) throw new Refused(blocks.get(Program.LIMIT).id(), Reason.TOO_MANY_BLOCKS);
        var index = new HashMap<String, Integer>();
        for (int i = 0; i < n; i++) index.put(blocks.get(i).id(), i);
        var sources = new Source[n][];
        for (int i = 0; i < n; i++) sources[i] = new Source[blocks.get(i).inputs()];
        var wireOf = new Wire[n][];
        for (int i = 0; i < n; i++) wireOf[i] = new Wire[blocks.get(i).inputs()];
        for (var wire : program.wires()) {
            Integer from = index.get(wire.from()), to = index.get(wire.to());
            if (from == null) throw new Refused(wire.from(), Reason.UNKNOWN_BLOCK);
            if (to == null) throw new Refused(wire.to(), Reason.UNKNOWN_BLOCK);
            if (wire.out() >= blocks.get(from).outputs()) throw new Refused(wire.from(), Reason.UNKNOWN_PIN);
            if (wire.in() >= blocks.get(to).inputs()) throw new Refused(wire.to(), Reason.UNKNOWN_PIN);
            if (sources[to][wire.in()] != null) throw new Refused(wire.to(), Reason.TWO_WIRES_ONE_INPUT);
            sources[to][wire.in()] = new Source(from, wire.out(), false);
            wireOf[to][wire.in()] = wire;
        }
        for (int i = 0; i < n; i++)
            for (var source : sources[i])
                if (source == null) throw new Refused(blocks.get(i).id(), Reason.UNWIRED_INPUT);
        var handles = new HashSet<UUID>();
        for (var block : blocks) {
            if (block instanceof Block.Tag tag && catalog.tag(tag.tag(), tag.dimension()) == null)
                throw new Refused(block.id(), Reason.UNKNOWN_TAG);
            if (block instanceof Block.Handle handle) {
                if (catalog.handle(handle.handle()) == null) throw new Refused(block.id(), Reason.UNKNOWN_HANDLE);
                if (!handles.add(handle.handle())) throw new Refused(block.id(), Reason.HANDLE_TWICE);
            }
        }
        breakLoops(blocks, sources);
        var order = sort(n, sources);
        var delayed = new ArrayList<Wire>();
        for (var wire : program.wires()) {
            int to = index.get(wire.to());
            if (sources[to][wire.in()].delayed()) delayed.add(wire);
        }
        var dimensions = dimensions(blocks, sources, order, catalog);
        var sourceLists = new ArrayList<List<Source>>();
        for (var s : sources) sourceLists.add(Arrays.asList(s));
        var dimensionLists = new ArrayList<List<Dimension>>();
        for (var d : dimensions) dimensionLists.add(Arrays.asList(d));
        return new Compiled(program, order, sourceLists, delayed, dimensionLists);
    }

    /**
     * Delays, in each loop of the not-yet-delayed wires, the wires that leave its first memory block and stay inside it, until
     * no loop is left; a loop without a memory block is refused, named by its first block.
     */
    private static void breakLoops(List<Block> blocks, Source[][] sources) {
        int n = blocks.size();
        while (true) {
            var sets = stronglyConnected(n, sources);
            boolean looped = false;
            for (var set : sets) {
                if (set.size() == 1 && !reads(sources[set.getFirst()], set.getFirst())) continue;
                looped = true;
                int first = set.stream().min(Integer::compare).orElseThrow(), memory = -1;
                for (int b : set)
                    if (blocks.get(b).memory() && (memory < 0 || b < memory)) memory = b;
                if (memory < 0) throw new Refused(blocks.get(first).id(), Reason.LOOP_WITHOUT_MEMORY);
                var inside = new HashSet<>(set);
                for (int b : inside)
                    for (int k = 0; k < sources[b].length; k++) {
                        var s = sources[b][k];
                        if (!s.delayed() && s.block() == memory) sources[b][k] = new Source(s.block(), s.out(), true);
                    }
            }
            if (!looped) return;
        }
    }

    private static boolean reads(Source[] inputs, int block) {
        for (var s : inputs)
            if (!s.delayed() && s.block() == block) return true;
        return false;
    }

    /** Tarjan's strongly connected sets over the not-delayed wires (an edge from each source block to its reader). */
    private static List<List<Integer>> stronglyConnected(int n, Source[][] sources) {
        var readers = new ArrayList<List<Integer>>();
        for (int i = 0; i < n; i++) readers.add(new ArrayList<>());
        for (int i = 0; i < n; i++)
            for (var s : sources[i])
                if (!s.delayed()) readers.get(s.block()).add(i);
        var tarjan = new Object() {
            final int[] number = new int[n], low = new int[n];
            final boolean[] stacked = new boolean[n];
            final ArrayList<Integer> stack = new ArrayList<>();
            final List<List<Integer>> sets = new ArrayList<>();
            int next = 1;

            void visit(int v) {
                number[v] = low[v] = next++;
                stack.add(v);
                stacked[v] = true;
                for (int w : readers.get(v)) {
                    if (number[w] == 0) {
                        visit(w);
                        low[v] = Math.min(low[v], low[w]);
                    } else if (stacked[w]) low[v] = Math.min(low[v], number[w]);
                }
                if (low[v] == number[v]) {
                    var set = new ArrayList<Integer>();
                    int w;
                    do {
                        w = stack.removeLast();
                        stacked[w] = false;
                        set.add(w);
                    } while (w != v);
                    sets.add(set);
                }
            }
        };
        for (int v = 0; v < n; v++)
            if (tarjan.number[v] == 0) tarjan.visit(v);
        return tarjan.sets;
    }

    /** Kahn's order over the not-delayed wires, ties by place in the program. */
    private static List<Integer> sort(int n, Source[][] sources) {
        int[] waiting = new int[n];
        var readers = new ArrayList<List<Integer>>();
        for (int i = 0; i < n; i++) readers.add(new ArrayList<>());
        for (int i = 0; i < n; i++)
            for (var s : sources[i])
                if (!s.delayed()) {
                    waiting[i]++;
                    readers.get(s.block()).add(i);
                }
        var ready = new PriorityQueue<Integer>();
        for (int i = 0; i < n; i++)
            if (waiting[i] == 0) ready.add(i);
        var order = new ArrayList<Integer>();
        while (!ready.isEmpty()) {
            int b = ready.poll();
            order.add(b);
            for (int r : readers.get(b))
                if (--waiting[r] == 0) ready.add(r);
        }
        if (order.size() != n) throw new IllegalStateException("A loop survived its memory block");
        return order;
    }

    /**
     * Each block's output dimensions. A delayed wire's source comes later in the order, so its dimension is first taken from
     * what the known inputs say, pass by pass, until nothing changes; one that only its own loop decides is a plain number.
     * A plain number a pass settled is raised to the dimension a later pass gives (a sum of a loop's delayed level and a
     * plain number is a level once the level is known); nothing else changes once settled, so the passes end. Then every
     * block's rules are checked on the settled dimensions.
     */
    private static Dimension[][] dimensions(List<Block> blocks, Source[][] sources, List<Integer> order, Catalog catalog) {
        int n = blocks.size();
        var out = new Dimension[n][];
        for (int i = 0; i < n; i++) out[i] = new Dimension[blocks.get(i).outputs()];
        // Each output changes at most twice (unknown, a plain number, a dimension): 2n + 1 passes see the last change out.
        for (int pass = 0; pass <= 2 * n; pass++) {
            boolean changed = false;
            for (int b : order) {
                var given = infer(blocks.get(b), inputs(sources[b], out), catalog, false);
                for (int k = 0; k < given.length; k++)
                    if (given[k] != null && (out[b][k] == null
                            || out[b][k] == Dimension.NUMBER && given[k] != Dimension.NUMBER && given[k].numeric())) {
                        out[b][k] = given[k];
                        changed = true;
                    }
            }
            if (!changed) break;
        }
        for (var d : out)
            for (int k = 0; k < d.length; k++)
                if (d[k] == null) d[k] = Dimension.NUMBER;
        for (int b : order) {
            var given = infer(blocks.get(b), inputs(sources[b], out), catalog, true);
            if (!Arrays.equals(given, out[b])) throw new Refused(blocks.get(b).id(), Reason.DIMENSION);
        }
        return out;
    }

    private static Dimension[] inputs(Source[] sources, Dimension[][] out) {
        var in = new Dimension[sources.length];
        for (int k = 0; k < sources.length; k++) in[k] = out[sources[k].block()][sources[k].out()];
        return in;
    }

    /**
     * A block's output dimensions from its input dimensions. {@code strict}: every input is known and every rule is checked,
     * a broken one refused as {@link Reason#DIMENSION}. Otherwise an unknown input is skipped and no rule is checked.
     */
    private static Dimension[] infer(Block block, Dimension[] in, Catalog catalog, boolean strict) {
        var check = new Rules(block, strict);
        return switch (block) {
            case Block.Tag t -> {
                check.fits(catalog.tag(t.tag(), t.dimension()), t.dimension());
                yield new Dimension[] {t.dimension()};
            }
            case Block.Entry e -> new Dimension[] {e.dimension()};
            case Block.Constant c -> new Dimension[] {c.dimension()};
            case Block.Toggle t -> new Dimension[] {Dimension.STATE};
            case Block.Push p -> new Dimension[] {Dimension.STATE};
            case Block.Add a -> check.sum(in);
            case Block.Subtract s -> check.sum(in);
            case Block.Min m -> check.sum(in);
            case Block.Max m -> check.sum(in);
            case Block.Multiply m -> {
                if (strict) {
                    check.numeric(in[0]);
                    check.numeric(in[1]);
                }
                Dimension a = in[0], b = in[1];
                if (a == null || b == null) yield new Dimension[] {null};
                yield new Dimension[] {a == Dimension.NUMBER ? b : b == Dimension.NUMBER ? a
                        : a == Dimension.FRACTION ? b : b == Dimension.FRACTION ? a : Dimension.NUMBER};
            }
            case Block.Divide d -> {
                if (strict) {
                    check.numeric(in[0]);
                    check.numeric(in[1]);
                }
                Dimension a = in[0], b = in[1];
                if (a == null || b == null) yield new Dimension[] {null};
                // By a number or a fraction: the dividend's dimension; any other quotient is a number.
                yield new Dimension[] {b == Dimension.NUMBER || b == Dimension.FRACTION ? a : Dimension.NUMBER};
            }
            case Block.Linear l -> {
                if (strict) check.numeric(in[0]);
                yield new Dimension[] {l.out()};
            }
            case Block.Table t -> {
                if (strict) check.numeric(in[0]);
                yield new Dimension[] {t.out()};
            }
            case Block.Limit l -> {
                if (strict) check.numeric(in[0]);
                yield new Dimension[] {in[0]};
            }
            case Block.Ramp r -> {
                if (strict) check.numeric(in[0]);
                yield new Dimension[] {in[0]};
            }
            case Block.Compare c -> {
                if (strict) {
                    check.numeric(in[0]);
                    check.numeric(in[1]);
                    check.fits(in[0], in[1]);
                }
                yield new Dimension[] {Dimension.STATE};
            }
            case Block.And a -> check.logic(in);
            case Block.Or o -> check.logic(in);
            case Block.Not x -> check.logic(in);
            case Block.Latch l -> check.logic(in);
            case Block.Timer t -> check.logic(in);
            case Block.Select s -> {
                if (strict) {
                    check.state(in[0]);
                    check.fits(in[1], in[2]);
                }
                yield new Dimension[] {check.named(in[1], in[2])};
            }
            case Block.Hold h -> {
                if (strict) {
                    check.numeric(in[0]);
                    check.numeric(in[1]);
                    check.fits(in[0], in[1]);
                }
                yield new Dimension[] {h.out()};
            }
            case Block.Ratio r -> {
                if (strict) {
                    check.numeric(in[0]);
                    check.scale(in[1]);
                }
                yield new Dimension[] {in[0]};
            }
            case Block.Split s -> {
                if (strict) {
                    check.scale(in[0]);
                    check.numeric(in[1]);
                }
                yield new Dimension[] {in[1], in[1]};
            }
            case Block.Totalizer t -> {
                if (strict) {
                    check.numeric(in[0]);
                    check.state(in[1]);
                }
                yield new Dimension[] {Dimension.NUMBER};
            }
            case Block.Handle h -> {
                if (strict) check.fits(in[0], catalog.handle(h.handle()));
                yield new Dimension[0];
            }
            case Block.Alarm a -> {
                if (strict) check.state(in[0]);
                yield new Dimension[0];
            }
            case Block.Publish p -> new Dimension[0];
        };
    }

    /** The dimension rules of one block; in a strict pass a broken rule is refused as {@link Reason#DIMENSION}. */
    private record Rules(Block block, boolean strict) {
        void numeric(Dimension d) {
            if (strict && !d.numeric()) throw refused();
        }

        void state(Dimension d) {
            if (strict && d != Dimension.STATE) throw refused();
        }

        void fits(Dimension a, Dimension b) {
            if (strict && !a.fits(b)) throw refused();
        }

        /** A pin that scales: a plain number or a fraction. */
        void scale(Dimension d) {
            if (strict && d != Dimension.NUMBER && d != Dimension.FRACTION) throw refused();
        }

        /** The one of two that is not a plain number, or the known one; null if neither is known. */
        Dimension named(Dimension a, Dimension b) {
            if (a == null) return b;
            if (b == null) return a;
            return a == Dimension.NUMBER ? b : a;
        }

        /** Add, Subtract, Min, Max: two numbers that fit each other; the output is the one that is not a plain number. */
        Dimension[] sum(Dimension[] in) {
            if (strict) {
                numeric(in[0]);
                numeric(in[1]);
                fits(in[0], in[1]);
            }
            return new Dimension[] {named(in[0], in[1])};
        }

        /** And, Or, Not, Latch, Timer: states in, a state out. */
        Dimension[] logic(Dimension[] in) {
            if (strict)
                for (var d : in) state(d);
            return new Dimension[] {Dimension.STATE};
        }

        Refused refused() {
            return new Refused(block.id(), Reason.DIMENSION);
        }
    }
}
