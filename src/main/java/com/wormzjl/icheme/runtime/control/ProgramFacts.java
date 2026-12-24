package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Program;
import com.wormzjl.icheme.science.control.ProgramCompiler;
import com.wormzjl.icheme.science.control.Wire;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * A control box's saved program (batch 2026-12-01-control-system, brief 3): its run switch, the pure {@link Program}, each
 * block's place on the sheet, and for each {@link Block.Handle} the host and kind of its handle. A fact of the control store
 * (format 7), held by {@link ControlFacts.Panel#program}. A handle's identity is derived from its host and kind
 * ({@link ControlOutput#of}): the saved form names the host and the kind, never the derived id. A program always compiles
 * against its own catalog ({@link #catalog}): its tags in their own dimensions, its handles in their kinds'.
 * <p>
 * The saved form (NBT): {@code enabled} (byte), {@code blocks} (at most {@link Program#LIMIT} compounds), {@code wires} (at
 * most {@link #WIRES} compounds). A block holds {@code kind} (its name in {@link Kind}), {@code id}, {@code x}, {@code y} and
 * exactly the keys of its kind (a handle also {@code index}, brief 17, appended: its set point's index from 1, written only when not 0;
 * absent: 0); a wire {@code from}, {@code out}, {@code to}, {@code in}. Enums by name; doubles as NBT
 * doubles (an infinite limit round-trips).
 */
public record ProgramFacts(boolean enabled, Program program, Map<String, Place> places, Map<String, ControlOutput> handles) {
    /**
     * The most wires a box's program holds: an input takes at most one wire and no kind has more than 3 inputs, so a program of
     * {@link Program#LIMIT} blocks is never refused for its wires.
     */
    public static final int WIRES = 3 * Program.LIMIT;
    /** The farthest a block's place stands from the sheet's origin, each way. */
    public static final int REACH = 32767;

    /** A block's place on the program sheet. */
    public record Place(int x, int y) {
        public Place {
            if (Math.abs(x) > REACH || Math.abs(y) > REACH) throw new IllegalArgumentException("A block's place is within ±" + REACH);
        }
    }

    /**
     * The saved name of each block kind, one constant a kind, with the keys its saved form holds beside {@code kind},
     * {@code id}, {@code x} and {@code y}. Never a class name.
     */
    enum Kind {
        TAG("tag", "dimension"),
        ENTRY("dimension", "value"),
        TOGGLE("on"),
        PUSH,
        CONSTANT("dimension", "value"),
        ADD,
        SUBTRACT,
        MIN,
        MAX,
        MULTIPLY,
        DIVIDE,
        LINEAR("gain", "bias", "out"),
        /** Its points' {@code xs} and {@code ys}: {@code x} and {@code y} are every block's place. */
        TABLE("xs", "ys", "out"),
        LIMIT("low", "high"),
        RAMP("rate"),
        COMPARE("mode", "band", "onAtLimit"),
        AND,
        OR,
        NOT,
        LATCH,
        TIMER("mode", "seconds"),
        SELECT,
        HOLD("low", "high", "action", "out"),
        RATIO,
        SPLIT,
        TOTALIZER,
        HANDLE("host", "handle", "fail", "failValue"),
        ALARM("priority", "text"),
        PUBLISH("name");

        /** Every key of a block of this kind. */
        final Set<String> keys;

        Kind(String... own) {
            // Every block's own keys, then its kind's.
            var all = new HashSet<>(List.of("kind", "id", "x", "y"));
            all.addAll(List.of(own));
            keys = Set.copyOf(all);
        }

        /** The kind of {@code block}. */
        static Kind of(Block block) {
            return switch (block) {
                case Block.Tag b -> TAG;
                case Block.Entry b -> ENTRY;
                case Block.Toggle b -> TOGGLE;
                case Block.Push b -> PUSH;
                case Block.Constant b -> CONSTANT;
                case Block.Add b -> ADD;
                case Block.Subtract b -> SUBTRACT;
                case Block.Min b -> MIN;
                case Block.Max b -> MAX;
                case Block.Multiply b -> MULTIPLY;
                case Block.Divide b -> DIVIDE;
                case Block.Linear b -> LINEAR;
                case Block.Table b -> TABLE;
                case Block.Limit b -> LIMIT;
                case Block.Ramp b -> RAMP;
                case Block.Compare b -> COMPARE;
                case Block.And b -> AND;
                case Block.Or b -> OR;
                case Block.Not b -> NOT;
                case Block.Latch b -> LATCH;
                case Block.Timer b -> TIMER;
                case Block.Select b -> SELECT;
                case Block.Hold b -> HOLD;
                case Block.Ratio b -> RATIO;
                case Block.Split b -> SPLIT;
                case Block.Totalizer b -> TOTALIZER;
                case Block.Handle b -> HANDLE;
                case Block.Alarm b -> ALARM;
                case Block.Publish b -> PUBLISH;
            };
        }
    }

    public ProgramFacts {
        Objects.requireNonNull(program);
        places = Map.copyOf(places);
        handles = Map.copyOf(handles);
        var blocks = program.blocks();
        if (blocks.size() > Program.LIMIT || program.wires().size() > WIRES)
            throw new IllegalArgumentException("A program holds at most " + Program.LIMIT + " blocks and " + WIRES + " wires");
        var ids = new HashSet<String>();
        var handled = new HashSet<String>();
        for (var block : blocks) {
            ids.add(block.id());
            if (block instanceof Block.Handle h) {
                handled.add(h.id());
                var output = handles.get(h.id());
                if (output == null || !output.id().equals(h.handle()))
                    throw new IllegalArgumentException("A handle block's handle is its host's and kind's: " + h.id());
            }
        }
        if (!places.keySet().equals(ids)) throw new IllegalArgumentException("Every block of a program has one place");
        if (!handles.keySet().equals(handled)) throw new IllegalArgumentException("Only a handle block names a handle");
        try {
            ProgramCompiler.compile(program, catalog(program, handles));
        } catch (ProgramCompiler.Refused refused) {
            throw new IllegalArgumentException("A saved program compiles: " + refused.getMessage());
        }
    }

    /** This program with its run switch {@code on}. */
    public ProgramFacts enabled(boolean on) {
        return on == enabled ? this : new ProgramFacts(on, program, places, handles);
    }

    /** The program compiled against its own catalog: it always compiles. */
    ProgramCompiler.Compiled compile() {
        return ProgramCompiler.compile(program, catalog());
    }

    /**
     * The program's own catalog: each tag in its {@code Tag} blocks' dimensions (two blocks may read one reading in two), each
     * handle in its kind's. A program that compiled against it always does, whatever the cables do later.
     */
    ProgramCompiler.Catalog catalog() {
        return catalog(program, handles);
    }

    private static ProgramCompiler.Catalog catalog(Program program, Map<String, ControlOutput> handles) {
        return new ProgramCompiler.Catalog() {
            @Override
            public Dimension tag(UUID tag, Dimension asked) {
                Dimension first = null;
                for (var block : program.blocks())
                    if (block instanceof Block.Tag t && t.tag().equals(tag)) {
                        if (t.dimension() == asked) return asked;
                        if (first == null) first = t.dimension();
                    }
                return first;
            }

            @Override
            public Dimension handle(UUID handle) {
                for (var output : handles.values())
                    if (output.id().equals(handle)) return output.dimension();
                return null;
            }
        };
    }

    public CompoundTag save() {
        var t = new CompoundTag();
        t.putBoolean("enabled", enabled);
        var blocks = new ListTag();
        for (var block : program.blocks()) blocks.add(save(block, places.get(block.id()), handles.get(block.id())));
        t.put("blocks", blocks);
        var wires = new ListTag();
        for (var wire : program.wires()) {
            var w = new CompoundTag();
            w.putString("from", wire.from());
            w.putInt("out", wire.out());
            w.putString("to", wire.to());
            w.putInt("in", wire.in());
            wires.add(w);
        }
        t.put("wires", wires);
        return t;
    }

    private static CompoundTag save(Block block, Place place, ControlOutput output) {
        var t = new CompoundTag();
        t.putString("kind", Kind.of(block).name());
        t.putString("id", block.id());
        t.putInt("x", place.x());
        t.putInt("y", place.y());
        switch (block) {
            case Block.Tag b -> {
                t.putUUID("tag", b.tag());
                t.putString("dimension", b.dimension().name());
            }
            case Block.Entry b -> {
                t.putString("dimension", b.dimension().name());
                t.putDouble("value", b.value());
            }
            case Block.Toggle b -> t.putBoolean("on", b.on());
            case Block.Constant b -> {
                t.putString("dimension", b.dimension().name());
                t.putDouble("value", b.value());
            }
            case Block.Linear b -> {
                t.putDouble("gain", b.gain());
                t.putDouble("bias", b.bias());
                t.putString("out", b.out().name());
            }
            case Block.Table b -> {
                t.put("xs", doubles(b.x()));
                t.put("ys", doubles(b.y()));
                t.putString("out", b.out().name());
            }
            case Block.Limit b -> {
                t.putDouble("low", b.low());
                t.putDouble("high", b.high());
            }
            case Block.Ramp b -> t.putDouble("rate", b.rate());
            case Block.Compare b -> {
                t.putString("mode", b.mode().name());
                t.putDouble("band", b.band());
                t.putBoolean("onAtLimit", b.onAtLimit());
            }
            case Block.Timer b -> {
                t.putString("mode", b.mode().name());
                t.putDouble("seconds", b.seconds());
            }
            case Block.Hold b -> {
                t.putDouble("low", b.low());
                t.putDouble("high", b.high());
                t.putString("action", b.action().name());
                t.putString("out", b.out().name());
            }
            case Block.Handle b -> {
                t.putLong("host", output.host());
                t.putString("handle", output.kind().name());
                if (output.index() != 0) t.putInt("index", output.index());
                t.putString("fail", b.fail().name());
                t.putDouble("failValue", b.failValue());
            }
            case Block.Alarm b -> {
                t.putInt("priority", b.priority());
                t.putString("text", b.text());
            }
            case Block.Publish b -> t.putString("name", b.name());
            // Push, the math without parameters, the logic and the flow blocks: their kind and id only.
            default -> {}
        }
        return t;
    }

    /**
     * Whether {@code values} are cells this program keeps for block {@code id}: a memory block of it that is no push (a
     * pending press is not kept over a save), with as many values as its initial cells.
     */
    boolean keeps(String id, double[] values) {
        for (var block : program.blocks())
            if (block.id().equals(id))
                return block.memory() && !(block instanceof Block.Push) && values.length == block.initialCells().length;
        return false;
    }

    /** Block {@code id} of this program, or null. */
    Block block(String id) {
        for (var block : program.blocks())
            if (block.id().equals(id)) return block;
        return null;
    }

    /** The saved form of this program's cells {@code cells}, by block id: each {@code {block, values}}, in program order. */
    ListTag saveCells(Map<String, double[]> cells) {
        var list = new ListTag();
        for (var block : program.blocks()) {
            var values = cells.get(block.id());
            if (values == null) continue;
            var t = new CompoundTag();
            t.putString("block", block.id());
            t.put("values", doubles(values));
            list.add(t);
        }
        return list;
    }

    /**
     * The cells a saved list holds for {@code program} (null: a box without one): each entry names a block {@link #keeps}
     * once. Anything else is "Damaged control program".
     */
    static Map<String, double[]> loadCells(ProgramFacts program, ListTag list) {
        try {
            if (list.isEmpty()) return Map.of();
            if (program == null || list.getElementType() != Tag.TAG_COMPOUND || list.size() > Program.LIMIT)
                throw new IllegalArgumentException("Cells of no program");
            var out = new HashMap<String, double[]>();
            for (var e : list) {
                var t = (CompoundTag) e;
                if (!t.getAllKeys().equals(Set.of("block", "values"))) throw new IllegalArgumentException("A cell's keys");
                var id = text(t, "block");
                var block = program.block(id);
                var values = reals(t, "values");
                if (block != null) values = block.savedCells(values);
                if (!program.keeps(id, values) || out.put(id, values) != null)
                    throw new IllegalArgumentException("Cells of no memory block: " + id);
            }
            return out;
        } catch (RuntimeException damaged) {
            throw new IllegalArgumentException("Damaged control program", damaged);
        }
    }

    static ListTag doubles(double[] values) {
        var list = new ListTag();
        for (double v : values) list.add(DoubleTag.valueOf(v));
        return list;
    }

    /**
     * The program a saved tag holds; any key, type, name, record or compile that does not check is an
     * {@link IllegalArgumentException} "Damaged control program", which refuses the store.
     */
    public static ProgramFacts load(CompoundTag t) {
        try {
            return read(t);
        } catch (RuntimeException damaged) {
            throw new IllegalArgumentException("Damaged control program", damaged);
        }
    }

    private static ProgramFacts read(CompoundTag t) {
        if (!t.getAllKeys().equals(Set.of("enabled", "blocks", "wires"))
                || !t.contains("enabled", Tag.TAG_BYTE)
                || !t.contains("blocks", Tag.TAG_LIST)
                || !t.contains("wires", Tag.TAG_LIST))
            throw new IllegalArgumentException("A program's keys");
        var blockTags = compounds((ListTag) t.get("blocks"), Program.LIMIT);
        var wireTags = compounds((ListTag) t.get("wires"), WIRES);
        var blocks = new ArrayList<Block>();
        var places = new HashMap<String, Place>();
        var handles = new HashMap<String, ControlOutput>();
        var dropped = new HashSet<String>();
        for (var b : blockTags) {
            // A handle to an output that no longer exists (ControlOutput.RETIRED): dropped, with its wires, and logged.
            if (Kind.HANDLE.name().equals(b.getString("kind")) && ControlOutput.RETIRED.contains(b.getString("handle"))) {
                dropped.add(b.getString("id"));
                com.wormzjl.icheme.IChemE.LOGGER.warn("control_facts status=DROPPED detail=program handle {} to the removed output {} of equipment {}",
                        b.getString("id"), b.getString("handle"), b.getLong("host"));
                continue;
            }
            var block = block(b, handles);
            blocks.add(block);
            if (places.put(block.id(), new Place(b.getInt("x"), b.getInt("y"))) != null)
                throw new IllegalArgumentException("Two blocks are named " + block.id());
        }
        var byId = new HashMap<String, Block>();
        for (var block : blocks) byId.put(block.id(), block);
        var wires = new ArrayList<Wire>();
        for (var w : wireTags) {
            if (!w.getAllKeys().equals(Set.of("from", "out", "to", "in"))
                    || !w.contains("from", Tag.TAG_STRING) || !w.contains("out", Tag.TAG_INT)
                    || !w.contains("to", Tag.TAG_STRING) || !w.contains("in", Tag.TAG_INT))
                throw new IllegalArgumentException("A wire's keys");
            var wire = new Wire(w.getString("from"), w.getInt("out"), w.getString("to"), w.getInt("in"));
            if (dropped.contains(wire.from()) || dropped.contains(wire.to())) continue;
            var from = byId.get(wire.from());
            var to = byId.get(wire.to());
            if (from == null || to == null || wire.out() >= from.outputs() || wire.in() >= to.inputs())
                throw new IllegalArgumentException("A wire's ends");
            wires.add(wire);
        }
        return new ProgramFacts(bool(t, "enabled"), new Program(blocks, wires), places, handles);
    }

    /** The compounds of {@code list}, at most {@code most}. */
    private static List<CompoundTag> compounds(ListTag list, int most) {
        if (list.size() > most || !list.isEmpty() && list.getElementType() != Tag.TAG_COMPOUND)
            throw new IllegalArgumentException("A list of at most " + most + " compounds");
        var out = new ArrayList<CompoundTag>();
        for (var e : list) out.add((CompoundTag) e);
        return out;
    }

    private static Block block(CompoundTag t, Map<String, ControlOutput> handles) {
        if (!t.contains("kind", Tag.TAG_STRING)) throw new IllegalArgumentException("A block's kind");
        var kind = Kind.valueOf(t.getString("kind"));
        if (!keys(t, kind)
                || !t.contains("id", Tag.TAG_STRING) || !t.contains("x", Tag.TAG_INT) || !t.contains("y", Tag.TAG_INT))
            throw new IllegalArgumentException("A block's keys");
        String id = t.getString("id");
        return switch (kind) {
            case TAG -> {
                if (!t.hasUUID("tag")) throw new IllegalArgumentException("A tag's id");
                yield new Block.Tag(id, t.getUUID("tag"), dimension(t, "dimension"));
            }
            case ENTRY -> new Block.Entry(id, dimension(t, "dimension"), real(t, "value"));
            case TOGGLE -> new Block.Toggle(id, bool(t, "on"));
            case PUSH -> new Block.Push(id);
            case CONSTANT -> new Block.Constant(id, dimension(t, "dimension"), real(t, "value"));
            case ADD -> new Block.Add(id);
            case SUBTRACT -> new Block.Subtract(id);
            case MIN -> new Block.Min(id);
            case MAX -> new Block.Max(id);
            case MULTIPLY -> new Block.Multiply(id);
            case DIVIDE -> new Block.Divide(id);
            case LINEAR -> new Block.Linear(id, real(t, "gain"), real(t, "bias"), dimension(t, "out"));
            case TABLE -> new Block.Table(id, reals(t, "xs"), reals(t, "ys"), dimension(t, "out"));
            case LIMIT -> new Block.Limit(id, real(t, "low"), real(t, "high"));
            case RAMP -> new Block.Ramp(id, real(t, "rate"));
            case COMPARE -> new Block.Compare(id, Block.Compare.Mode.valueOf(text(t, "mode")), real(t, "band"), bool(t, "onAtLimit"));
            case AND -> new Block.And(id);
            case OR -> new Block.Or(id);
            case NOT -> new Block.Not(id);
            case LATCH -> new Block.Latch(id);
            case TIMER -> new Block.Timer(id, Block.Timer.Mode.valueOf(text(t, "mode")), real(t, "seconds"));
            case SELECT -> new Block.Select(id);
            case HOLD -> new Block.Hold(id, real(t, "low"), real(t, "high"), Block.Hold.Action.valueOf(text(t, "action")),
                    dimension(t, "out"));
            case RATIO -> new Block.Ratio(id);
            case SPLIT -> new Block.Split(id);
            case TOTALIZER -> new Block.Totalizer(id);
            case HANDLE -> {
                if (!t.contains("host", Tag.TAG_LONG)) throw new IllegalArgumentException("A handle's host");
                if (t.contains("index") && (!t.contains("index", Tag.TAG_INT) || t.getInt("index") == 0)) throw new IllegalArgumentException("A handle's index");
                var output = ControlOutput.of(t.getLong("host"), ControlOutput.Kind.valueOf(text(t, "handle")), t.getInt("index"));
                handles.put(id, output);
                yield new Block.Handle(id, output.id(), Block.Handle.Fail.valueOf(text(t, "fail")), real(t, "failValue"));
            }
            case ALARM -> {
                if (!t.contains("priority", Tag.TAG_INT)) throw new IllegalArgumentException("An alarm's priority");
                yield new Block.Alarm(id, t.getInt("priority"), text(t, "text"));
            }
            case PUBLISH -> new Block.Publish(id, text(t, "name"));
        };
    }

    /** Whether block tag {@code t} holds exactly its kind's keys: a handle may also hold {@code index} (brief 17). */
    private static boolean keys(CompoundTag t, Kind kind) {
        var keys = t.getAllKeys();
        if (kind == Kind.HANDLE && keys.contains("index")) {
            keys = new HashSet<>(keys);
            keys.remove("index");
        }
        return keys.equals(kind.keys);
    }

    private static String text(CompoundTag t, String key) {
        if (!t.contains(key, Tag.TAG_STRING)) throw new IllegalArgumentException("Not a string: " + key);
        return t.getString(key);
    }

    private static double real(CompoundTag t, String key) {
        if (!t.contains(key, Tag.TAG_DOUBLE)) throw new IllegalArgumentException("Not a double: " + key);
        return t.getDouble(key);
    }

    private static boolean bool(CompoundTag t, String key) {
        if (!t.contains(key, Tag.TAG_BYTE)) throw new IllegalArgumentException("Not a byte: " + key);
        byte b = t.getByte(key);
        if (b != 0 && b != 1) throw new IllegalArgumentException("Not a switch: " + key);
        return b == 1;
    }

    private static Dimension dimension(CompoundTag t, String key) {
        return Dimension.valueOf(text(t, key));
    }

    static double[] reals(CompoundTag t, String key) {
        if (!t.contains(key, Tag.TAG_LIST)) throw new IllegalArgumentException("Not a list: " + key);
        var list = (ListTag) t.get(key);
        if (!list.isEmpty() && list.getElementType() != Tag.TAG_DOUBLE) throw new IllegalArgumentException("Not doubles: " + key);
        var out = new double[list.size()];
        for (int i = 0; i < out.length; i++) out[i] = list.getDouble(i);
        return out;
    }
}
