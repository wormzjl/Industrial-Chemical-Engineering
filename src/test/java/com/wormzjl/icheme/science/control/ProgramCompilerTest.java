package com.wormzjl.icheme.science.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.control.ProgramCompiler.Reason;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The compiler of a control program (batch 2026-12-01-control-system, brief 1 step 1): one test a refusal, the scan order of
 * a chain, and a loop through a latch, whose delayed wire reads the last scan.
 */
class ProgramCompilerTest {
    private static final UUID LEVEL = new UUID(1, 1), FLOW = new UUID(1, 2), VALVE = new UUID(2, 1), PUMP = new UUID(2, 2);
    private static final ProgramCompiler.Catalog CATALOG = new ProgramCompiler.Catalog() {
        @Override
        public Dimension tag(UUID tag, Dimension asked) {
            return Map.of(LEVEL, Dimension.LEVEL, FLOW, Dimension.MASS_FLOW).get(tag);
        }

        @Override
        public Dimension handle(UUID handle) {
            return Map.of(VALVE, Dimension.MASS_FLOW, PUMP, Dimension.STATE).get(handle);
        }
    };

    private static ProgramCompiler.Refused refused(List<Block> blocks, List<Wire> wires) {
        return assertThrows(ProgramCompiler.Refused.class, () -> ProgramCompiler.compile(new Program(blocks, wires), CATALOG));
    }

    private static void refuses(Reason reason, String block, List<Block> blocks, List<Wire> wires) {
        var r = refused(blocks, wires);
        assertEquals(reason, r.reason());
        assertEquals(block, r.block());
    }

    @Test
    void moreThanTheLimitOfBlocksIsRefused() {
        assertEquals(128, Program.LIMIT, "owner decision D8: a control box's program holds at most 128 blocks");
        var blocks = new ArrayList<Block>();
        for (int i = 0; i < Program.LIMIT; i++) blocks.add(new Block.Constant("c" + i, Dimension.NUMBER, i));
        assertEquals(Program.LIMIT, ProgramCompiler.compile(new Program(blocks, List.of()), CATALOG).order().size());
        blocks.add(new Block.Constant("c" + Program.LIMIT, Dimension.NUMBER, Program.LIMIT));
        refuses(Reason.TOO_MANY_BLOCKS, "c" + Program.LIMIT, blocks, List.of());
    }

    @Test
    void aWireToABlockThatIsNotThereIsRefused() {
        refuses(Reason.UNKNOWN_BLOCK, "nope", List.of(new Block.Not("n")), List.of(new Wire("nope", 0, "n", 0)));
        refuses(Reason.UNKNOWN_BLOCK, "nope", List.of(new Block.Toggle("t")), List.of(new Wire("t", 0, "nope", 0)));
    }

    @Test
    void aWireToAPinThatIsNotThereIsRefused() {
        var blocks = List.<Block>of(new Block.Toggle("t"), new Block.Not("n"));
        refuses(Reason.UNKNOWN_PIN, "n", blocks, List.of(new Wire("t", 0, "n", 1)));
        refuses(Reason.UNKNOWN_PIN, "t", blocks, List.of(new Wire("t", 1, "n", 0)));
    }

    @Test
    void anInputWithoutAWireIsRefused() {
        refuses(Reason.UNWIRED_INPUT, "a", List.of(new Block.Toggle("t"), new Block.And("a")), List.of(new Wire("t", 0, "a", 0)));
    }

    @Test
    void twoWiresToOneInputAreRefused() {
        refuses(Reason.TWO_WIRES_ONE_INPUT, "n", List.of(new Block.Toggle("t"), new Block.Toggle("u"), new Block.Not("n")),
                List.of(new Wire("t", 0, "n", 0), new Wire("u", 0, "n", 0)));
    }

    @Test
    void wiresOfDimensionsThatDoNotFitAreRefused() {
        var level = new Block.Tag("lt", LEVEL, Dimension.LEVEL);
        var flow = new Block.Tag("ft", FLOW, Dimension.MASS_FLOW);
        refuses(Reason.DIMENSION, "sum", List.of(level, flow, new Block.Add("sum")),
                List.of(new Wire("lt", 0, "sum", 0), new Wire("ft", 0, "sum", 1)));
        refuses(Reason.DIMENSION, "sum", List.of(level, new Block.Toggle("t"), new Block.Add("sum")),
                List.of(new Wire("lt", 0, "sum", 0), new Wire("t", 0, "sum", 1)));
        refuses(Reason.DIMENSION, "out", List.of(level, new Block.Handle("out", VALVE, Block.Handle.Fail.HOLD, 0)),
                List.of(new Wire("lt", 0, "out", 0)));
        refuses(Reason.DIMENSION, "lt", List.of(new Block.Tag("lt", LEVEL, Dimension.PRESSURE)), List.of());
        // A plain number fits a dimension's pin.
        ProgramCompiler.compile(new Program(List.of(level, new Block.Constant("k", Dimension.NUMBER, 2), new Block.Add("sum")),
                List.of(new Wire("lt", 0, "sum", 0), new Wire("k", 0, "sum", 1))), CATALOG);
    }

    @Test
    void aTagTheControllerDoesNotSeeIsRefused() {
        refuses(Reason.UNKNOWN_TAG, "pv", List.of(new Block.Tag("pv", new UUID(9, 9), Dimension.LEVEL)), List.of());
    }

    @Test
    void aHandleTheControllerDoesNotSeeIsRefused() {
        refuses(Reason.UNKNOWN_HANDLE, "out", List.of(new Block.Constant("k", Dimension.NUMBER, 1),
                new Block.Handle("out", new UUID(9, 9), Block.Handle.Fail.HOLD, 0)), List.of(new Wire("k", 0, "out", 0)));
    }

    @Test
    void aHandleWrittenByTwoBlocksIsRefused() {
        refuses(Reason.HANDLE_TWICE, "two", List.of(new Block.Toggle("t"),
                        new Block.Handle("one", PUMP, Block.Handle.Fail.HOLD, 0), new Block.Handle("two", PUMP, Block.Handle.Fail.HOLD, 0)),
                List.of(new Wire("t", 0, "one", 0), new Wire("t", 0, "two", 0)));
    }

    @Test
    void aLoopWithoutAMemoryBlockIsRefused() {
        refuses(Reason.LOOP_WITHOUT_MEMORY, "a", List.of(new Block.Not("a"), new Block.Not("b")),
                List.of(new Wire("a", 0, "b", 0), new Wire("b", 0, "a", 0)));
        refuses(Reason.LOOP_WITHOUT_MEMORY, "n", List.of(new Block.Not("n")), List.of(new Wire("n", 0, "n", 0)));
    }

    /** A chain listed backwards scans forwards; blocks that wait on nothing go in their listed order. */
    @Test
    void aChainScansInTheOrderOfItsWires() {
        var blocks = List.<Block>of(
                new Block.Publish("pub", "y"),
                new Block.Linear("lin", 2, 1, Dimension.LEVEL),
                new Block.Constant("b", Dimension.NUMBER, 3),
                new Block.Add("sum"),
                new Block.Tag("pv", LEVEL, Dimension.LEVEL));
        var wires = List.of(new Wire("lin", 0, "pub", 0), new Wire("sum", 0, "lin", 0), new Wire("pv", 0, "sum", 0),
                new Wire("b", 0, "sum", 1));
        var compiled = ProgramCompiler.compile(new Program(blocks, wires), CATALOG);
        assertEquals(List.of(2, 4, 3, 1, 0), compiled.order(), "the constant first, the first listed of the free ones");
        assertTrue(compiled.delayed().isEmpty());
        assertEquals(List.of(Dimension.LEVEL), compiled.dimensions().get(3), "the sum takes the level, not the plain number");
    }

    /**
     * A loop through a latch compiles: the wire leaving the latch inside the loop is delayed, and its reader takes the latch's
     * output of the scan before (at the first scan, what its initial cells stand for: off and good).
     */
    @Test
    void aLoopThroughALatchCompilesAndItsDelayedWireReadsTheLastScan() {
        var blocks = List.<Block>of(
                new Block.Toggle("set"),
                new Block.Toggle("which"),
                new Block.Select("sel"),
                new Block.Latch("hold"),
                new Block.Toggle("reset"),
                new Block.Publish("pub", "y"));
        var wires = List.of(
                new Wire("which", 0, "sel", 0), new Wire("hold", 0, "sel", 1), new Wire("set", 0, "sel", 2),
                new Wire("sel", 0, "hold", 0), new Wire("reset", 0, "hold", 1), new Wire("sel", 0, "pub", 0));
        var compiled = ProgramCompiler.compile(new Program(blocks, wires), CATALOG);
        assertEquals(List.of(new Wire("hold", 0, "sel", 1)), compiled.delayed());
        assertEquals(List.of(0, 1, 2, 4, 3, 5), compiled.order());

        var inputs = new Scan.Inputs() {
            public Signal tag(UUID tag, Dimension asked) { return null; }
            public Scan.Regulator regulator() { return SearchLaw.LAW; }
        };
        // The which toggle on at the first scan: the delayed wire has no last scan, so it reads what the latch's cells say.
        var reading = new Program(List.of(new Block.Toggle("set"), new Block.Toggle("which", true), blocks.get(2), blocks.get(3),
                blocks.get(4), blocks.get(5)), wires);
        assertEquals(Signal.state(false), Scan.run(ProgramCompiler.compile(reading, CATALOG), inputs, Scan.Memory.EMPTY, 5)
                .published().get("y"));
        // Which off: the select passes set (off), the latch stays off.
        var first = Scan.run(compiled, inputs, Scan.Memory.EMPTY, 5);
        assertEquals(Signal.state(false), first.published().get("y"));
        assertEquals(Signal.state(false), first.values().get("hold")[0]);
        // Set on, through the select: the latch turns on.
        var setting = new Program(List.of(new Block.Toggle("set", true), new Block.Toggle("which"), blocks.get(2), blocks.get(3),
                blocks.get(4), blocks.get(5)), wires);
        var on = Scan.run(ProgramCompiler.compile(setting, CATALOG), inputs, first.memory(), 5);
        assertEquals(Signal.state(true), on.values().get("hold")[0]);
        // Which on, set off: the select passes the latch's output of the scan before, and the latch holds itself on.
        var read = Scan.run(ProgramCompiler.compile(reading, CATALOG), inputs, on.memory(), 5);
        assertEquals(Signal.state(true), read.published().get("y"), "the delayed wire reads the latch's last output");
        assertEquals(Signal.state(true), read.values().get("hold")[0]);
        var after = Scan.run(ProgramCompiler.compile(reading, CATALOG), inputs, first.memory(), 5);
        assertEquals(Signal.state(false), after.published().get("y"), "a latch that was off at the last scan reads off");
    }

    /** One missing reading does not stay in a loop: a latch that holds itself through its delayed wire keeps its state over it. */
    @Test
    void aLoopKeepsNoBadSignal() {
        var blocks = List.<Block>of(new Block.Tag("pv", LEVEL, Dimension.LEVEL), new Block.Constant("limit", Dimension.LEVEL, 1), new Block.Compare("high", Block.Compare.Mode.ABOVE, 0, false),
                new Block.Toggle("reset"), new Block.Latch("hold"), new Block.Or("either"), new Block.Publish("pub", "y"));
        var wires = List.of(new Wire("pv", 0, "high", 0), new Wire("limit", 0, "high", 1), new Wire("high", 0, "either", 0), new Wire("hold", 0, "either", 1), new Wire("either", 0, "hold", 0),
                new Wire("reset", 0, "hold", 1), new Wire("hold", 0, "pub", 0));
        var compiled = ProgramCompiler.compile(new Program(blocks, wires), CATALOG);
        var memory = Scan.Memory.EMPTY;
        var out = new StringBuilder();
        for (var pv : new Signal[]{Signal.of(0, Dimension.LEVEL), Signal.of(2, Dimension.LEVEL), Signal.bad(Dimension.LEVEL), Signal.of(0, Dimension.LEVEL), Signal.of(0, Dimension.LEVEL)}) {
            var result = Scan.run(compiled, new Scan.Inputs() {
                public Signal tag(UUID tag, Dimension asked) { return pv; }
                public Scan.Regulator regulator() { return SearchLaw.LAW; }
            }, memory, 1);
            memory = result.memory();
            var y = result.published().get("y");
            out.append(y.good() ? y.on() ? '1' : '0' : '?');
        }
        assertEquals("01?11", out.toString());
    }

    @Test
    void aLoopWithTwoMemoryBlocksDelaysOnlyTheFirst() {
        var blocks = List.<Block>of(
                new Block.Tag("pv", LEVEL, Dimension.LEVEL),
                new Block.Ramp("r1", 1),
                new Block.Add("sum"),
                new Block.Ramp("r2", 1),
                new Block.Publish("pub", "y"));
        var wires = List.of(new Wire("sum", 0, "r1", 0), new Wire("r1", 0, "r2", 0), new Wire("r2", 0, "sum", 0),
                new Wire("pv", 0, "sum", 1), new Wire("r2", 0, "pub", 0));
        var compiled = ProgramCompiler.compile(new Program(blocks, wires), CATALOG);
        assertEquals(List.of(new Wire("r1", 0, "r2", 0)), compiled.delayed());
        assertEquals(List.of(Dimension.LEVEL), compiled.dimensions().get(1), "a ramp in a loop takes the level its loop adds");
        var tags = new HashMap<UUID, Signal>();
        tags.put(LEVEL, Signal.of(2, Dimension.LEVEL));
        assertNotNull(Scan.run(compiled, new Scan.Inputs() {
            public Signal tag(UUID tag, Dimension asked) { return tags.get(tag); }
            public Scan.Regulator regulator() { return SearchLaw.LAW; }
        }, Scan.Memory.EMPTY, 1));
    }

    /**
     * A sum of a plain number and a loop's delayed wire whose real dimension is a level (brief 3 step 3): the first pass
     * settles the sum as a plain number before the loop's level is known, and the later pass raises it to the level. Without
     * the raise the strict check refused it as DIMENSION at the sum.
     */
    @Test
    void aSumOfAPlainNumberAndALoopsDelayedLevelIsALevel() {
        var blocks = List.<Block>of(
                new Block.Constant("k", Dimension.NUMBER, .1),
                new Block.Add("add"),
                new Block.Min("mn"),
                new Block.Ramp("rmp", 1),
                new Block.Tag("pv", LEVEL, Dimension.LEVEL),
                new Block.Publish("pub", "y"));
        var wires = List.of(new Wire("rmp", 0, "add", 0), new Wire("k", 0, "add", 1), new Wire("add", 0, "mn", 0),
                new Wire("pv", 0, "mn", 1), new Wire("mn", 0, "rmp", 0), new Wire("rmp", 0, "pub", 0));
        var compiled = ProgramCompiler.compile(new Program(blocks, wires), CATALOG);
        assertEquals(List.of(new Wire("rmp", 0, "add", 0)), compiled.delayed());
        for (int b : new int[] {1, 2, 3})
            assertEquals(List.of(Dimension.LEVEL), compiled.dimensions().get(b), blocks.get(b).id());
    }
}
