package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Program;
import com.wormzjl.icheme.science.control.Wire;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.TagParser;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/**
 * A control box's saved program (batch 2026-12-01-control-system, brief 3 steps 1 and 2): every block kind round-trips
 * through its saved form, and a damaged form of each sort is refused whole; in the control store (format 7) a box carries its
 * program and its cells.
 */
class ProgramFactsTest {
    private static final UUID A = new UUID(0, 101), B = new UUID(0, 102);
    private static final long VALVE = 20;

    /** A program of every block kind (29), wired so it compiles. */
    static ProgramFacts everyKind() {
        var out = ControlOutput.of(VALVE, ControlOutput.Kind.VALVE_MASS_FLOW);
        double[] x = {0, 1, 2, 3, 4, 5, 6, 7}, y = {0, .5, 1, 1.5, 1.75, 1.875, 2, 2};
        var blocks = List.<Block>of(
                new Block.Tag("t1", A, Dimension.PRESSURE),
                new Block.Tag("t2", B, Dimension.PRESSURE),
                new Block.Entry("en", Dimension.PRESSURE, 5e4),
                new Block.Toggle("tg", true),
                new Block.Push("pb"),
                new Block.Constant("k", Dimension.NUMBER, 2),
                new Block.Add("add"),
                new Block.Subtract("sub"),
                new Block.Min("mn"),
                new Block.Max("mx"),
                new Block.Multiply("mul"),
                new Block.Divide("div"),
                new Block.Linear("lin", 2, 1, Dimension.TEMPERATURE),
                new Block.Table("tab", x, y, Dimension.MASS_FLOW),
                new Block.Limit("lim", Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY),
                new Block.Ramp("rmp", .5),
                new Block.Compare("cmp", Block.Compare.Mode.ABOVE, 5000, true),
                new Block.And("and"),
                new Block.Or("or"),
                new Block.Not("not"),
                new Block.Latch("lat"),
                new Block.Timer("tim", Block.Timer.Mode.ON_DELAY, 30),
                new Block.Select("sel"),
                new Block.Hold("hld", 0, 2, Block.Hold.Action.REVERSE, Dimension.MASS_FLOW),
                new Block.Ratio("rat"),
                new Block.Split("spl"),
                new Block.Totalizer("tot"),
                new Block.Handle("out", out.id(), Block.Handle.Fail.VALUE, .25),
                new Block.Alarm("alm", 4, "x".repeat(64)),
                new Block.Publish("pub", "total"));
        var wires = List.of(
                new Wire("t1", 0, "add", 0), new Wire("t2", 0, "add", 1),
                new Wire("add", 0, "sub", 0), new Wire("en", 0, "sub", 1),
                new Wire("sub", 0, "mn", 0), new Wire("t1", 0, "mn", 1),
                new Wire("mn", 0, "mx", 0), new Wire("t2", 0, "mx", 1),
                new Wire("mx", 0, "mul", 0), new Wire("k", 0, "mul", 1),
                new Wire("mul", 0, "div", 0), new Wire("k", 0, "div", 1),
                new Wire("div", 0, "lin", 0),
                new Wire("lin", 0, "tab", 0),
                new Wire("tab", 0, "lim", 0),
                new Wire("lim", 0, "rmp", 0),
                new Wire("t1", 0, "cmp", 0), new Wire("en", 0, "cmp", 1),
                new Wire("cmp", 0, "and", 0), new Wire("tg", 0, "and", 1),
                new Wire("and", 0, "or", 0), new Wire("pb", 0, "or", 1),
                new Wire("or", 0, "not", 0),
                new Wire("not", 0, "lat", 0), new Wire("pb", 0, "lat", 1),
                new Wire("lat", 0, "tim", 0),
                new Wire("tim", 0, "sel", 0), new Wire("rmp", 0, "sel", 1), new Wire("lim", 0, "sel", 2),
                new Wire("t1", 0, "hld", 0), new Wire("en", 0, "hld", 1),
                new Wire("sel", 0, "rat", 0), new Wire("k", 0, "rat", 1),
                new Wire("k", 0, "spl", 0), new Wire("rat", 0, "spl", 1),
                new Wire("spl", 0, "tot", 0), new Wire("pb", 0, "tot", 1),
                new Wire("hld", 0, "out", 0),
                new Wire("tim", 0, "alm", 0),
                new Wire("tot", 0, "pub", 0));
        return facts(true, blocks, wires, Map.of("out", out));
    }

    /** A program of {@code blocks} and {@code wires}, each block placed by its index. */
    static ProgramFacts facts(boolean enabled, List<Block> blocks, List<Wire> wires, Map<String, ControlOutput> handles) {
        var places = new HashMap<String, ProgramFacts.Place>();
        for (int i = 0; i < blocks.size(); i++) places.put(blocks.get(i).id(), new ProgramFacts.Place(i * 40 - 600, -i * 7));
        return new ProgramFacts(enabled, new Program(blocks, wires), places, handles);
    }

    private static void roundTrips(ProgramFacts facts) {
        var saved = facts.save();
        var read = ProgramFacts.load(saved);
        assertEquals(facts, read);
        assertEquals(saved, read.save());
    }

    @Test
    void theWireCapNeverRefusesAProgramWithinTheBlockLimit() {
        int widest = everyKind().program().blocks().stream().mapToInt(Block::inputs).max().orElseThrow();
        assertTrue(ProgramFacts.WIRES >= Program.LIMIT * widest, "every input of a full program of the widest kind wired");
    }

    @Test
    void everyBlockKindRoundTrips() {
        var facts = everyKind();
        assertEquals(ProgramFacts.Kind.values().length, facts.program().blocks().size() - 1, "every kind once, two tags");
        roundTrips(facts);
        var limit = (Block.Limit) ProgramFacts.load(facts.save()).program().blocks().get(14);
        assertEquals(Double.NEGATIVE_INFINITY, limit.low());
        assertEquals(Double.POSITIVE_INFINITY, limit.high());
        roundTrips(facts.enabled(false));
    }

    @Test
    void everyEnumConstantRoundTrips() {
        for (var d : Dimension.values()) {
            roundTrips(facts(true, List.of(new Block.Tag("t", A, d)), List.of(), Map.of()));
            if (d.numeric()) {
                roundTrips(facts(true, List.of(new Block.Constant("c", d, -1.5)), List.of(), Map.of()));
                roundTrips(facts(true, List.of(new Block.Entry("e", d, 3)), List.of(), Map.of()));
            }
        }
        var c = new Block.Constant("c", Dimension.PRESSURE, 1);
        for (var mode : Block.Compare.Mode.values())
            roundTrips(facts(true, List.of(c, new Block.Compare("cmp", mode, 0, false)),
                    List.of(new Wire("c", 0, "cmp", 0), new Wire("c", 0, "cmp", 1)), Map.of()));
        for (var mode : Block.Timer.Mode.values())
            roundTrips(facts(true, List.of(new Block.Toggle("tg"), new Block.Timer("tim", mode, 0)),
                    List.of(new Wire("tg", 0, "tim", 0)), Map.of()));
        for (var action : Block.Hold.Action.values())
            roundTrips(facts(true, List.of(c, new Block.Hold("h", -1, 1, action, Dimension.FRACTION)),
                    List.of(new Wire("c", 0, "h", 0), new Wire("c", 0, "h", 1)), Map.of()));
        int i = 0;
        for (var kind : ControlOutput.Kind.values()) {
            var fail = Block.Handle.Fail.values()[i++ % 3];
            var out = ControlOutput.of(VALVE + i, kind, kind.indexed() ? 2 : 0);
            Block source = kind.dimension == Dimension.STATE ? new Block.Toggle("s", true) : new Block.Constant("s", kind.dimension, 1);
            roundTrips(facts(true, List.of(source, new Block.Handle("h", out.id(), fail, -2)),
                    List.of(new Wire("s", 0, "h", 0)), Map.of("h", out)));
        }
        for (var fail : Block.Handle.Fail.values()) {
            var out = ControlOutput.of(VALVE, ControlOutput.Kind.HEAT_OUTLET);
            roundTrips(facts(true, List.of(new Block.Constant("s", Dimension.TEMPERATURE, 400), new Block.Handle("h", out.id(), fail, 300)),
                    List.of(new Wire("s", 0, "h", 0)), Map.of("h", out)));
        }
    }

    /** The saved form is the same bytes after a load and a save. */
    @Test
    void theSavedFormIsTheSameBytesAfterALoad() throws IOException {
        var saved = everyKind().save();
        assertArrayEquals(bytes(saved), bytes(ProgramFacts.load(saved).save()));
    }

    static byte[] bytes(CompoundTag tag) throws IOException {
        var buffer = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(buffer)) {
            NbtIo.write(tag, out);
        }
        return buffer.toByteArray();
    }

    private static CompoundTag block(CompoundTag program, String id) {
        for (var b : program.getList("blocks", 10))
            if (((CompoundTag) b).getString("id").equals(id)) return (CompoundTag) b;
        throw new AssertionError(id);
    }

    private static void refused(Consumer<CompoundTag> damage) {
        var tag = everyKind().save();
        damage.accept(tag);
        var thrown = assertThrows(IllegalArgumentException.class, () -> ProgramFacts.load(tag));
        assertEquals("Damaged control program", thrown.getMessage());
    }

    /**
     * A saved link to an output that no longer exists (batch 2026-12-09-boiler-revision: BOILER_LIMIT, the boiler's firing
     * limit, replaced by its on/off switch) never refuses the world: a program's handle to it is dropped with its wires, the rest
     * of the program kept; a controller's hand value of it is dropped.
     */
    @Test
    void aSavedLinkToTheRemovedBoilerLimitIsDroppedNotRefused() {
        var tag = everyKind().save();
        block(tag, "out").putString("handle", "BOILER_LIMIT");
        var loaded = ProgramFacts.load(tag);
        var ids = loaded.program().blocks().stream().map(Block::id).toList();
        assertFalse(ids.contains("out"), "the handle dropped");
        assertEquals(everyKind().program().blocks().size() - 1, ids.size(), "every other block kept");
        assertTrue(loaded.program().wires().stream().noneMatch(w -> w.to().equals("out") || w.from().equals("out")), "its wire dropped");
        assertEquals(everyKind().program().wires().size() - 1, loaded.program().wires().size(), "every other wire kept");
        assertTrue(loaded.handles().isEmpty(), "no handle named");

        var settings = new ControlSettings("PIC-1", false, null, 42, com.wormzjl.icheme.runtime.instrument.Sensor.Unit.ABSOLUTE_PASCAL, 1e6,
                ControlSettings.Action.OUTLET, new ControlSettings.Hand(ControlOutput.Kind.BOILER_PRESSURE, 1e6)).save();
        settings.getCompound("hand").putString("kind", "BOILER_LIMIT");
        var hand = ControlSettings.load(settings);
        assertNull(hand.hand(), "the hand value dropped");
        assertEquals("PIC-1", hand.name(), "the controller kept");
    }

    @Test
    void aDamagedProgramOfEachSortIsRefused() {
        // A missing key, at the top and in a block.
        refused(t -> t.remove("wires"));
        refused(t -> block(t, "alm").remove("text"));
        // An extra key.
        refused(t -> t.putString("note", "x"));
        refused(t -> block(t, "cmp").putDouble("hysteresis", 1));
        // A wrong type.
        refused(t -> block(t, "en").putInt("value", 5));
        refused(t -> block(t, "tg").putString("on", "yes"));
        refused(t -> t.putInt("enabled", 1));
        refused(t -> block(t, "tg").putByte("on", (byte) 2));
        // An unknown kind, an unknown enum name.
        refused(t -> block(t, "add").putString("kind", "PID"));
        refused(t -> block(t, "add").putString("kind", "Add"));
        refused(t -> block(t, "cmp").putString("mode", "SIDEWAYS"));
        refused(t -> block(t, "t1").putString("dimension", "LENGTH"));
        refused(t -> block(t, "out").putString("handle", "VALVE_POSITION"));
        // One block above the limit.
        refused(t -> {
            var blocks = new ListTag();
            for (int i = 0; i <= com.wormzjl.icheme.science.control.Program.LIMIT; i++) {
                var b = new CompoundTag();
                b.putString("kind", "TOGGLE");
                b.putString("id", "b" + i);
                b.putInt("x", 0);
                b.putInt("y", 0);
                b.putBoolean("on", false);
                blocks.add(b);
            }
            t.put("blocks", blocks);
            t.put("wires", new ListTag());
        });
        // A wire to no block, and from a pin a block does not have.
        refused(t -> {
            var w = new CompoundTag();
            w.putString("from", "k");
            w.putInt("out", 0);
            w.putString("to", "ghost");
            w.putInt("in", 0);
            t.getList("wires", 10).add(w);
        });
        refused(t -> ((CompoundTag) t.getList("wires", 10).get(0)).putInt("out", 1));
        // A record's own refusal: a place off the sheet, a NaN band, a blank alarm, two blocks of one id.
        refused(t -> block(t, "k").putInt("x", 40_000));
        refused(t -> block(t, "cmp").putDouble("band", Double.NaN));
        refused(t -> block(t, "alm").putString("text", "x".repeat(65)));
        refused(t -> block(t, "mx").putString("id", "mn"));
        // A handle whose host is 0.
        refused(t -> block(t, "out").putLong("host", 0));
        // A handle's index (brief 17): on a kind that has none, written 0, or not an int.
        refused(t -> block(t, "out").putInt("index", 2));
        refused(t -> block(t, "out").putInt("index", 0));
        refused(t -> block(t, "out").putString("index", "2"));
        // An input left unwired: the compile against its own catalog refuses it.
        refused(t -> t.getList("wires", 10).remove(0));
    }

    @Test
    void aLoopWithoutMemoryIsRefused() {
        var k = new Block.Constant("k", Dimension.NUMBER, 1);
        var loop = List.of(new Wire("a", 0, "b", 0), new Wire("k", 0, "b", 1), new Wire("b", 0, "a", 0), new Wire("k", 0, "a", 1));
        assertThrows(IllegalArgumentException.class,
                () -> facts(true, List.of(k, new Block.Add("a"), new Block.Add("b")), loop, Map.of()));
        // A loop through a latch compiles; saved with the latch made an and, the loop has no memory and is refused at load.
        var saved = facts(true, List.of(new Block.Toggle("s"), new Block.Latch("a"), new Block.And("b")),
                List.of(new Wire("s", 0, "a", 0), new Wire("b", 0, "a", 1), new Wire("a", 0, "b", 0), new Wire("s", 0, "b", 1)),
                Map.of()).save();
        roundTrips(ProgramFacts.load(saved));
        var looped = saved.copy();
        block(looped, "a").putString("kind", "AND");
        var thrown = assertThrows(IllegalArgumentException.class, () -> ProgramFacts.load(looped));
        assertTrue(thrown.getCause().getMessage().contains("LOOP_WITHOUT_MEMORY"), thrown.getCause().getMessage());
    }

    // ---- the control store, format 7 (step 2) --------------------------------------------------------------------------

    private static final UUID BOX = new UUID(0, 2);

    /** The corpus image of a box with the filter changeover program, its compare off and its latch on. */
    static CompoundTag image() throws Exception {
        return TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-program.snbt")));
    }

    private static CompoundTag box(CompoundTag store) {
        return store.getList("panels", 10).getCompound(0);
    }

    @Test
    void theCorpusImagesProgramIsTheSameBytesAfterALoad() throws Exception {
        var program = box(image()).getCompound("program");
        assertArrayEquals(bytes(program), bytes(ProgramFacts.load(program).save()));
    }

    /**
     * Brief 17, step 5: a handle names its set point's index, written only when not 0 (the corpus image {@code control-7-setpoint}:
     * a box writing column host 30's pumparound 2 and its reflux). The store keeps format 7: the field is appended, absent reads 0.
     */
    @Test
    void anIndexedHandleRoundTripsInTheStore() throws Exception {
        var tag = TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-setpoint.snbt")));
        var program = box(tag).getCompound("program");
        var facts = ProgramFacts.load(program);
        assertEquals(ControlOutput.of(30, ControlOutput.Kind.COLUMN_PUMPAROUND, 2), facts.handles().get("pa2"));
        assertEquals(ControlOutput.of(30, ControlOutput.Kind.COLUMN_REFLUX), facts.handles().get("rfx"));
        assertArrayEquals(bytes(program), bytes(facts.save()));
        var saved = facts.save().getList("blocks", 10);
        for (int k = 0; k < saved.size(); k++) {
            var b = saved.getCompound(k);
            if (b.getString("id").equals("rfx")) assertFalse(b.contains("index"), "an index of 0 is not written");
            if (b.getString("id").equals("pa2")) assertEquals(2, b.getInt("index"));
        }
        assertEquals(tag, ControlFacts.load(tag).save(new CompoundTag(), null));
    }

    @Test
    void aBoxsProgramAndItsCellsRoundTripInTheStore() throws Exception {
        var tag = image();
        var facts = ControlFacts.load(tag);
        var box = facts.panel(BOX);
        assertTrue(box.program().enabled());
        assertEquals(10, box.program().program().blocks().size());
        assertEquals(ControlOutput.of(31, ControlOutput.Kind.VALVE_SWITCH), box.program().handles().get("vb"));
        var cells = facts.cells(BOX);
        assertEquals(Set.of("cmp", "lat"), cells.keySet());
        assertArrayEquals(new double[] {0}, cells.get("cmp"));
        assertArrayEquals(new double[] {1}, cells.get("lat"));
        var saved = facts.save(new CompoundTag(), null);
        assertEquals(tag, saved);
        assertArrayEquals(bytes(saved), bytes(ControlFacts.load(saved).save(new CompoundTag(), null)));
    }

    @Test
    void aFormatSixStoreIsRefusedWhole() throws Exception {
        var six = TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-sensor.snbt")));
        six.putInt("format", 6);
        var refusal = assertThrows(IllegalArgumentException.class, () -> ControlFacts.load(six)).getMessage();
        assertTrue(refusal.contains("refused whole"), refusal);
        var programSix = image();
        programSix.putInt("format", 6);
        assertThrows(IllegalArgumentException.class, () -> ControlFacts.load(programSix));
    }

    @Test
    void aConsoleWithAProgramIsDamaged() throws Exception {
        var console = image();
        box(console).putBoolean("dcs", true);
        for (var p : console.getList("ports", 10))
            if (((CompoundTag) p).getString("kind").equals("CONTROLLER")) ((CompoundTag) p).putString("kind", "DCS");
        assertThrows(IllegalArgumentException.class, () -> ControlFacts.load(console));
        var bare = console.copy();
        box(bare).remove("program");
        box(bare).remove("cells");
        assertTrue(ControlFacts.load(bare).panel(BOX).dcs());
    }

    @Test
    void cellsOfNoKeptBlockAreDamaged() throws Exception {
        for (var snbt : List.of("{block:\"ghost\",values:[0.0d]}", "{block:\"rst\",values:[0.0d]}", "{block:\"dp\",values:[0.0d]}",
                "{block:\"lat\",values:[1.0d]}", "{block:\"tot\",values:[1.0d]}")) {
            var tag = image();
            box(tag).getList("cells", 10).add(TagParser.parseTag(snbt));
            var thrown = assertThrows(IllegalArgumentException.class, () -> ControlFacts.load(tag), snbt);
            assertEquals("Damaged control program", thrown.getMessage(), snbt);
        }
        var length = image();
        box(length).getList("cells", 10).getCompound(1).put("values", ProgramFacts.doubles(new double[] {1, 0}));
        assertThrows(IllegalArgumentException.class, () -> ControlFacts.load(length));
        var extra = image();
        box(extra).getList("cells", 10).getCompound(0).putInt("scan", 3);
        assertThrows(IllegalArgumentException.class, () -> ControlFacts.load(extra));
        var orphan = image();
        box(orphan).remove("program");
        assertThrows(IllegalArgumentException.class, () -> ControlFacts.load(orphan));
        var extraKey = image();
        box(extraKey).putInt("memory", 1);
        assertThrows(IllegalArgumentException.class, () -> ControlFacts.load(extraKey));
        // No cells, or an empty list: every block starts from its initial cells.
        var none = image();
        box(none).remove("cells");
        assertTrue(ControlFacts.load(none).cells(BOX).isEmpty());
        var empty = image();
        box(empty).put("cells", new ListTag());
        assertTrue(ControlFacts.load(empty).cells(BOX).isEmpty());
    }

    @Test
    void cellsMarkTheStoreDirtyOnlyWhenTheyChange() throws Exception {
        var facts = ControlFacts.load(image());
        long topology = facts.topologyRevision();
        facts.setDirty(false);
        // The push's pending press is not kept.
        facts.cells(BOX, Map.of("cmp", new double[] {0}, "lat", new double[] {1}, "rst", new double[] {1}));
        assertFalse(facts.isDirty());
        assertEquals(Set.of("cmp", "lat"), facts.cells(BOX).keySet());
        facts.cells(BOX, Map.of("cmp", new double[] {1}, "lat", new double[] {1}));
        assertTrue(facts.isDirty());
        assertArrayEquals(new double[] {1}, facts.cells(BOX).get("cmp"));
        assertEquals(topology, facts.topologyRevision());
        assertEquals(5, facts.panel(BOX).revision());
    }

    @Test
    void aHandleNamesItsOwnHostAndKind() {
        var out = ControlOutput.of(VALVE, ControlOutput.Kind.VALVE_SWITCH);
        var other = ControlOutput.of(VALVE + 1, ControlOutput.Kind.VALVE_SWITCH);
        var blocks = List.<Block>of(new Block.Toggle("s", true), new Block.Handle("h", out.id(), Block.Handle.Fail.HOLD, 0));
        var wires = List.of(new Wire("s", 0, "h", 0));
        facts(true, blocks, wires, Map.of("h", out));
        assertThrows(IllegalArgumentException.class, () -> facts(true, blocks, wires, Map.of("h", other)));
        assertThrows(IllegalArgumentException.class, () -> facts(true, blocks, wires, Map.of()));
        assertThrows(IllegalArgumentException.class, () -> facts(true, blocks, wires, Map.of("h", out, "s", other)));
        // The saved form names the host and the kind; the derived id is never written.
        var saved = block(facts(true, blocks, wires, Map.of("h", out)).save(), "h");
        assertEquals(VALVE, saved.getLong("host"));
        assertEquals("VALVE_SWITCH", saved.getString("handle"));
        assertFalse(saved.contains("id", 11));
    }
}
