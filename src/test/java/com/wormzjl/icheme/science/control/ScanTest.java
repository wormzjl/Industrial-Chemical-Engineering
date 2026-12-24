package com.wormzjl.icheme.science.control;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * One scan of a compiled program (batch 2026-12-01-control-system, brief 1 step 1): one test a block row, a bad signal's
 * passage, the select's quality rule, and the compare at its band's edges in both modes, with no band and its at-limit rule
 * both ways. Brief 2 step 1: the output a memory block's cells stand for, which a delayed wire reads where no scan left one
 * (a seal-in latch, also from loaded cells; a BELOW compare; a loop through a ramp).
 */
class ScanTest {
    private static final UUID HANDLE = new UUID(3, 1);

    /** One block fed by a tag on each input, each output published as {@code y0}, {@code y1}; scans keep their memory. */
    private static final class Rig {
        final ProgramCompiler.Compiled compiled;
        final Dimension[] dims;
        Scan.Memory memory = Scan.Memory.EMPTY;
        double seconds = 1;
        Scan.Regulator regulator = SearchLaw.LAW;
        Scan.Result last;

        Rig(Block block, Dimension... dims) {
            this.dims = dims;
            var blocks = new ArrayList<Block>();
            var wires = new ArrayList<Wire>();
            for (int k = 0; k < dims.length; k++) {
                blocks.add(new Block.Tag("in" + k, tag(k), dims[k]));
                wires.add(new Wire("in" + k, 0, block.id(), k));
            }
            blocks.add(block);
            for (int o = 0; o < block.outputs(); o++) {
                blocks.add(new Block.Publish("y" + o, "y" + o));
                wires.add(new Wire(block.id(), o, "y" + o, 0));
            }
            compiled = ProgramCompiler.compile(new Program(blocks, wires), new ProgramCompiler.Catalog() {
                public Dimension tag(UUID tag, Dimension asked) {
                    for (int k = 0; k < dims.length; k++)
                        if (Rig.tag(k).equals(tag)) return dims[k];
                    return null;
                }

                public Dimension handle(UUID handle) {
                    return handle.equals(HANDLE) ? Dimension.MASS_FLOW : null;
                }
            });
        }

        static UUID tag(int k) {
            return new UUID(1, k);
        }

        /** A scan on these input signals; the block's first output (null for a block with none). */
        Signal step(Signal... in) {
            var out = steps(in);
            return out.length == 0 ? null : out[0];
        }

        /** A scan on these input signals; the block's outputs. */
        Signal[] steps(Signal... in) {
            var tags = new HashMap<UUID, Signal>();
            for (int k = 0; k < in.length; k++) tags.put(tag(k), in[k]);
            last = Scan.run(compiled, new Scan.Inputs() {
                public Signal tag(UUID tag, Dimension asked) { return tags.get(tag); }
                public Scan.Regulator regulator() { return regulator; }
            }, memory, seconds);
            memory = last.memory();
            var out = new ArrayList<Signal>();
            for (int o = 0; last.published().containsKey("y" + o); o++) out.add(last.published().get("y" + o));
            return out.toArray(Signal[]::new);
        }

        /** A scan on these numbers, each in its input's dimension (a state: 0 or 1). */
        Signal at(double... values) {
            var in = new Signal[values.length];
            for (int k = 0; k < values.length; k++) in[k] = Signal.of(values[k], dims[k]);
            return step(in);
        }
    }

    private static Signal n(double value, Dimension d) {
        return Signal.of(value, d);
    }

    private static Signal state(boolean on) {
        return Signal.state(on);
    }

    @Test
    void aTagReadsItsSignalAndIsBadWithoutOne() {
        var blocks = List.<Block>of(new Block.Tag("pv", Rig.tag(0), Dimension.LEVEL), new Block.Publish("y", "y"));
        var compiled = ProgramCompiler.compile(new Program(blocks, List.of(new Wire("pv", 0, "y", 0))), new ProgramCompiler.Catalog() {
            public Dimension tag(UUID tag, Dimension asked) { return Dimension.LEVEL; }
            public Dimension handle(UUID handle) { return null; }
        });
        var signals = new HashMap<UUID, Signal>();
        var inputs = new Scan.Inputs() {
            public Signal tag(UUID tag, Dimension asked) { return signals.get(tag); }
            public Scan.Regulator regulator() { return SearchLaw.LAW; }
        };
        signals.put(Rig.tag(0), n(1.25, Dimension.LEVEL));
        assertEquals(n(1.25, Dimension.LEVEL), Scan.run(compiled, inputs, Scan.Memory.EMPTY, 1).published().get("y"));
        signals.put(Rig.tag(0), n(1.25, Dimension.NUMBER));
        assertEquals(n(1.25, Dimension.LEVEL), Scan.run(compiled, inputs, Scan.Memory.EMPTY, 1).published().get("y"), "a plain number fits");
        signals.put(Rig.tag(0), n(1.25, Dimension.PRESSURE));
        assertEquals(Signal.bad(Dimension.LEVEL), Scan.run(compiled, inputs, Scan.Memory.EMPTY, 1).published().get("y"), "another dimension is bad");
        signals.clear();
        assertEquals(Signal.bad(Dimension.LEVEL), Scan.run(compiled, inputs, Scan.Memory.EMPTY, 1).published().get("y"), "no reading is bad");
    }

    @Test
    void anEntryAToggleAndAConstantGiveTheirValues() {
        assertEquals(n(42, Dimension.TEMPERATURE), new Rig(new Block.Entry("e", Dimension.TEMPERATURE, 42)).step());
        assertEquals(state(true), new Rig(new Block.Toggle("t", true)).step());
        assertEquals(state(false), new Rig(new Block.Toggle("t")).step());
        assertEquals(n(-3.5, Dimension.NUMBER), new Rig(new Block.Constant("k", Dimension.NUMBER, -3.5)).step());
        assertThrows(IllegalArgumentException.class, () -> new Block.Constant("k", Dimension.STATE, 1));
        assertThrows(IllegalArgumentException.class, () -> new Block.Constant("K", Dimension.NUMBER, 1), "ids are lower case");
        assertThrows(IllegalArgumentException.class, () -> new Block.Constant("a_very_long_block", Dimension.NUMBER, 1), "and at most 16");
    }

    @Test
    void aPushIsOnForTheOneScanAfterAPress() {
        var rig = new Rig(new Block.Push("p"));
        assertEquals(state(false), rig.step());
        rig.memory = rig.memory.with("p", new double[] {1});
        assertEquals(state(true), rig.step());
        assertEquals(state(false), rig.step(), "the scan cleared the press");
    }

    @Test
    void addSubtractMinMaxTakeTheDimensionThatIsNotAPlainNumber() {
        assertEquals(n(5, Dimension.LEVEL), new Rig(new Block.Add("b"), Dimension.LEVEL, Dimension.NUMBER).at(2, 3));
        assertEquals(n(-1, Dimension.LEVEL), new Rig(new Block.Subtract("b"), Dimension.NUMBER, Dimension.LEVEL).at(2, 3));
        assertEquals(n(2, Dimension.PRESSURE), new Rig(new Block.Min("b"), Dimension.PRESSURE, Dimension.PRESSURE).at(2, 3));
        assertEquals(n(3, Dimension.NUMBER), new Rig(new Block.Max("b"), Dimension.NUMBER, Dimension.NUMBER).at(2, 3));
    }

    @Test
    void multiplyAndDivideScaleByANumberOrAFractionAndADivisionByZeroIsBad() {
        assertEquals(n(6, Dimension.MASS_FLOW), new Rig(new Block.Multiply("b"), Dimension.FRACTION, Dimension.MASS_FLOW).at(2, 3));
        assertEquals(n(6, Dimension.FRACTION), new Rig(new Block.Multiply("b"), Dimension.NUMBER, Dimension.FRACTION).at(2, 3));
        assertEquals(n(6, Dimension.NUMBER), new Rig(new Block.Multiply("b"), Dimension.PRESSURE, Dimension.LEVEL).at(2, 3));
        assertEquals(n(1.5, Dimension.MASS_FLOW), new Rig(new Block.Divide("b"), Dimension.MASS_FLOW, Dimension.NUMBER).at(3, 2));
        assertEquals(n(1.5, Dimension.NUMBER), new Rig(new Block.Divide("b"), Dimension.MASS_FLOW, Dimension.MASS_FLOW).at(3, 2));
        assertEquals(Signal.bad(Dimension.MASS_FLOW), new Rig(new Block.Divide("b"), Dimension.MASS_FLOW, Dimension.NUMBER).at(3, 0));
    }

    @Test
    void aLinearBlockIsGainTimesXPlusBias() {
        assertEquals(n(7, Dimension.TEMPERATURE), new Rig(new Block.Linear("b", 2, 1, Dimension.TEMPERATURE), Dimension.NUMBER).at(3));
    }

    @Test
    void aTableDrawsStraightLinesAndHoldsItsEndsOutside() {
        var rig = new Rig(new Block.Table("b", new double[] {0, 1, 3}, new double[] {10, 20, 0}, Dimension.PRESSURE), Dimension.NUMBER);
        assertEquals(n(10, Dimension.PRESSURE), rig.at(-1));
        assertEquals(n(15, Dimension.PRESSURE), rig.at(.5));
        assertEquals(n(20, Dimension.PRESSURE), rig.at(1));
        assertEquals(n(10, Dimension.PRESSURE), rig.at(2));
        assertEquals(n(0, Dimension.PRESSURE), rig.at(4));
        assertThrows(IllegalArgumentException.class, () -> new Block.Table("b", new double[] {0, 0}, new double[] {1, 2}, Dimension.NUMBER));
        assertThrows(IllegalArgumentException.class, () -> new Block.Table("b", new double[] {0}, new double[] {1}, Dimension.NUMBER));
    }

    @Test
    void aLimitClampsItsInput() {
        var rig = new Rig(new Block.Limit("b", 1, 2), Dimension.LEVEL);
        assertEquals(n(1, Dimension.LEVEL), rig.at(0));
        assertEquals(n(1.5, Dimension.LEVEL), rig.at(1.5));
        assertEquals(n(2, Dimension.LEVEL), rig.at(3));
        assertThrows(IllegalArgumentException.class, () -> new Block.Limit("b", 2, 1));
    }

    @Test
    void aRampMovesByAtMostItsRateASecond() {
        var rig = new Rig(new Block.Ramp("b", .5), Dimension.LEVEL);
        rig.seconds = 2;
        assertEquals(n(4, Dimension.LEVEL), rig.at(4), "the first scan takes x");
        assertEquals(n(5, Dimension.LEVEL), rig.at(10));
        assertEquals(n(5.5, Dimension.LEVEL), rig.at(5.5));
        assertEquals(n(4.5, Dimension.LEVEL), rig.at(0));
        assertEquals(Signal.bad(Dimension.LEVEL), rig.step(Signal.bad(Dimension.LEVEL)));
        assertEquals(n(3.5, Dimension.LEVEL), rig.at(0), "a bad scan keeps its last output");
    }

    /** ABOVE at limit 10 with a band of 0.5: on above 10.5, off below 9.5, the last state at both edges and between. */
    @Test
    void aCompareSwitchesOutsideItsBandAndHoldsAtItsEdges() {
        for (var mode : Block.Compare.Mode.values()) {
            var rig = new Rig(new Block.Compare("b", mode, .5, false), Dimension.LEVEL, Dimension.LEVEL);
            boolean above = mode == Block.Compare.Mode.ABOVE;
            double[] xs = {10, 10.5, Math.nextUp(10.5), 10.5, 10, 9.5, Math.nextDown(9.5), 9.5, 10};
            boolean[] on = {false, false, true, true, true, true, false, false, false};
            for (int i = 0; i < xs.length; i++)
                assertEquals(state(above == on[i]), rig.at(xs[i], 10), mode + " at " + xs[i]);
        }
    }

    /** With no band, at the limit: on where onAtLimit, else the last state; above and below as with a band. */
    @Test
    void aCompareWithNoBandFollowsItsAtLimitRule() {
        for (var mode : Block.Compare.Mode.values()) {
            boolean above = mode == Block.Compare.Mode.ABOVE;
            var onAt = new Rig(new Block.Compare("b", mode, 0, true), Dimension.LEVEL, Dimension.LEVEL);
            assertEquals(state(above), onAt.at(10, 10), mode + ": on at the limit");
            assertEquals(state(!above), onAt.at(Math.nextDown(10), 10));
            assertEquals(state(above), onAt.at(10, 10));
            assertEquals(state(above), onAt.at(Math.nextUp(10), 10));
            var keeps = new Rig(new Block.Compare("b", mode, 0, false), Dimension.LEVEL, Dimension.LEVEL);
            assertEquals(state(!above), keeps.at(10, 10), mode + ": the first scan's ABOVE state is off");
            assertEquals(state(above), keeps.at(Math.nextUp(10), 10));
            assertEquals(state(above), keeps.at(10, 10), mode + ": the last state at the limit");
            assertEquals(state(!above), keeps.at(Math.nextDown(10), 10));
            assertEquals(state(!above), keeps.at(10, 10));
        }
        assertThrows(IllegalArgumentException.class, () -> new Block.Compare("b", Block.Compare.Mode.ABOVE, -1, false));
    }

    @Test
    void andOrNotOnStates() {
        var and = new Rig(new Block.And("b"), Dimension.STATE, Dimension.STATE);
        var or = new Rig(new Block.Or("b"), Dimension.STATE, Dimension.STATE);
        for (int a = 0; a < 2; a++)
            for (int b = 0; b < 2; b++) {
                assertEquals(state(a == 1 && b == 1), and.at(a, b));
                assertEquals(state(a == 1 || b == 1), or.at(a, b));
            }
        var not = new Rig(new Block.Not("b"), Dimension.STATE);
        assertEquals(state(true), not.at(0));
        assertEquals(state(false), not.at(1));
    }

    @Test
    void aLatchsResetWinsOverItsSet() {
        var rig = new Rig(new Block.Latch("b"), Dimension.STATE, Dimension.STATE);
        assertEquals(state(false), rig.at(0, 0));
        assertEquals(state(true), rig.at(1, 0));
        assertEquals(state(true), rig.at(0, 0), "it keeps its state");
        assertEquals(state(false), rig.at(1, 1), "reset wins");
        assertEquals(state(false), rig.at(0, 0));
    }

    @Test
    void aTimerDelaysOnDelaysOffOrPulses() {
        var on = new Rig(new Block.Timer("b", Block.Timer.Mode.ON_DELAY, 10), Dimension.STATE);
        on.seconds = 5;
        assertEquals(state(false), on.at(1));
        assertEquals(state(false), on.at(1));
        assertEquals(state(true), on.at(1), "on once the input stayed on for 10 s");
        assertEquals(state(false), on.at(0));
        assertEquals(state(false), on.at(1), "counted again from the next rise");

        var off = new Rig(new Block.Timer("b", Block.Timer.Mode.OFF_DELAY, 10), Dimension.STATE);
        off.seconds = 5;
        assertEquals(state(false), off.at(0), "never on, never on after");
        assertEquals(state(true), off.at(1));
        assertEquals(state(true), off.at(0));
        assertEquals(state(true), off.at(0));
        assertEquals(state(false), off.at(0), "off once the input stayed off for 10 s");

        var pulse = new Rig(new Block.Timer("b", Block.Timer.Mode.PULSE, 10), Dimension.STATE);
        pulse.seconds = 5;
        assertEquals(state(true), pulse.at(1));
        assertEquals(state(true), pulse.at(1));
        assertEquals(state(false), pulse.at(1), "10 s after the rise");
        assertEquals(state(false), pulse.at(1));
        assertEquals(state(false), pulse.at(0));
        assertEquals(state(true), pulse.at(1), "the next rise");
    }

    @Test
    void aSelectCountsOnlyTheChosenInputsQuality() {
        var rig = new Rig(new Block.Select("b"), Dimension.STATE, Dimension.LEVEL, Dimension.NUMBER);
        assertEquals(n(1, Dimension.LEVEL), rig.step(state(true), n(1, Dimension.LEVEL), Signal.bad(Dimension.NUMBER)));
        assertEquals(Signal.bad(Dimension.LEVEL), rig.step(state(false), n(1, Dimension.LEVEL), Signal.bad(Dimension.NUMBER)));
        assertEquals(n(2, Dimension.LEVEL), rig.step(state(false), Signal.bad(Dimension.LEVEL), n(2, Dimension.NUMBER)));
        assertEquals(Signal.bad(Dimension.LEVEL), rig.step(Signal.bad(Dimension.STATE), n(1, Dimension.LEVEL), n(2, Dimension.NUMBER)), "a bad which is bad");
    }

    /** A hold asks its regulator; a refusal is the scan's status and leaves its handle unwritten, a limit is a status only. */
    @Test
    void aHoldAsksItsRegulatorAndARefusalWritesNoHandle() {
        var blocks = List.<Block>of(
                new Block.Tag("pv", Rig.tag(0), Dimension.LEVEL),
                new Block.Constant("sp", Dimension.LEVEL, 2),
                new Block.Hold("hold", 0, 10, Block.Hold.Action.AUTO, Dimension.MASS_FLOW),
                new Block.Linear("lin", 1, 0, Dimension.MASS_FLOW),
                new Block.Handle("out", HANDLE, Block.Handle.Fail.HOLD, 0));
        var wires = List.of(new Wire("pv", 0, "hold", 0), new Wire("sp", 0, "hold", 1), new Wire("hold", 0, "lin", 0),
                new Wire("lin", 0, "out", 0));
        var compiled = ProgramCompiler.compile(new Program(blocks, wires), new ProgramCompiler.Catalog() {
            public Dimension tag(UUID tag, Dimension asked) { return Dimension.LEVEL; }
            public Dimension handle(UUID handle) { return Dimension.MASS_FLOW; }
        });
        var answer = new Scan.Regulated[1];
        var seen = new double[3];
        var inputs = new Scan.Inputs() {
            public Signal tag(UUID tag, Dimension asked) { return n(1, Dimension.LEVEL); }
            public Scan.Regulator regulator() {
                return (block, pv, sp, cells, seconds) -> {
                    seen[0] = pv.value();
                    seen[1] = sp.value();
                    seen[2] = cells.length;
                    cells[0] = 7;
                    return answer[0];
                };
            }
        };
        answer[0] = Scan.Regulated.of(n(4, Dimension.MASS_FLOW));
        var written = Scan.run(compiled, inputs, Scan.Memory.EMPTY, 1);
        assertArrayEquals(new double[] {1, 2, SearchLaw.CELLS}, seen);
        assertEquals(Map.of(HANDLE, n(4, Dimension.MASS_FLOW)), written.handles());
        assertNull(written.status());
        assertEquals(7, written.memory().cells("hold")[0], "the regulator's cells are the next memory");
        answer[0] = new Scan.Regulated(n(10, Dimension.MASS_FLOW), SearchLaw.LIMITED_HIGH, false);
        var limited = Scan.run(compiled, inputs, written.memory(), 1);
        assertEquals(SearchLaw.LIMITED_HIGH, limited.status());
        assertEquals(Map.of(HANDLE, n(10, Dimension.MASS_FLOW)), limited.handles(), "a limit is written");
        answer[0] = Scan.Regulated.refusal("NO LEVEL BALANCE", Dimension.MASS_FLOW);
        var refused = Scan.run(compiled, inputs, written.memory(), 1);
        assertEquals("NO LEVEL BALANCE", refused.status());
        assertTrue(refused.handles().isEmpty(), "no handle fed from a refused hold, even through another block");
        // The search law in place: the first scan's output is the middle of the range.
        var search = Scan.run(compiled, new Scan.Inputs() {
            public Signal tag(UUID tag, Dimension asked) { return n(1, Dimension.LEVEL); }
            public Scan.Regulator regulator() { return SearchLaw.LAW; }
        }, Scan.Memory.EMPTY, 1);
        assertEquals(Map.of(HANDLE, n(5, Dimension.MASS_FLOW)), search.handles());
    }

    @Test
    void aRatioScalesItsInputAndASplitSharesItsTotal() {
        assertEquals(n(1.5, Dimension.MASS_FLOW), new Rig(new Block.Ratio("b"), Dimension.MASS_FLOW, Dimension.FRACTION).at(3, .5));
        var split = new Rig(new Block.Split("b"), Dimension.FRACTION, Dimension.MASS_FLOW);
        var shares = split.steps(n(.25, Dimension.FRACTION), n(8, Dimension.MASS_FLOW));
        assertEquals(n(2, Dimension.MASS_FLOW), shares[0]);
        assertEquals(n(6, Dimension.MASS_FLOW), shares[1]);
        shares = split.steps(n(1.5, Dimension.FRACTION), n(8, Dimension.MASS_FLOW));
        assertEquals(n(8, Dimension.MASS_FLOW), shares[0], "a share held to 1");
        assertEquals(n(0, Dimension.MASS_FLOW), shares[1]);
        assertThrows(ProgramCompiler.Refused.class, () -> new Rig(new Block.Ratio("b"), Dimension.MASS_FLOW, Dimension.MASS_FLOW));
    }

    @Test
    void aTotalizerAddsFlowTimesSecondsUntilReset() {
        var rig = new Rig(new Block.Totalizer("b"), Dimension.MASS_FLOW, Dimension.STATE);
        rig.seconds = 5;
        assertEquals(n(10, Dimension.NUMBER), rig.at(2, 0));
        assertEquals(n(25, Dimension.NUMBER), rig.at(3, 0), "kg");
        assertEquals(n(0, Dimension.NUMBER), rig.at(3, 1));
        assertEquals(n(15, Dimension.NUMBER), rig.at(3, 0));
    }

    @Test
    void aHandleIsWrittenInScanOrderBadToo() {
        var blocks = List.<Block>of(
                new Block.Handle("out", HANDLE, Block.Handle.Fail.VALUE, 1),
                new Block.Tag("pv", Rig.tag(0), Dimension.MASS_FLOW),
                new Block.Handle("two", new UUID(3, 2), Block.Handle.Fail.HOLD, 0),
                new Block.Constant("k", Dimension.NUMBER, 2));
        var wires = List.of(new Wire("pv", 0, "out", 0), new Wire("k", 0, "two", 0));
        var compiled = ProgramCompiler.compile(new Program(blocks, wires), new ProgramCompiler.Catalog() {
            public Dimension tag(UUID tag, Dimension asked) { return Dimension.MASS_FLOW; }
            public Dimension handle(UUID handle) { return handle.equals(HANDLE) ? Dimension.MASS_FLOW : Dimension.NUMBER; }
        });
        var result = Scan.run(compiled, new Scan.Inputs() {
            public Signal tag(UUID tag, Dimension asked) { return null; }
            public Scan.Regulator regulator() { return SearchLaw.LAW; }
        }, Scan.Memory.EMPTY, 1);
        assertEquals(List.of(HANDLE, new UUID(3, 2)), List.copyOf(result.handles().keySet()), "in scan order: the tag, its handle, then the constant");
        assertEquals(Signal.bad(Dimension.MASS_FLOW), result.handles().get(HANDLE), "a bad signal is written; the runtime fails it");
    }

    @Test
    void anAlarmIsRaisedWhileItsStateIsOn() {
        var rig = new Rig(new Block.Alarm("hi", 2, "LEVEL HIGH"), Dimension.STATE);
        rig.at(1);
        assertEquals(List.of(new Scan.Raised("hi", 2, "LEVEL HIGH")), rig.last.alarms());
        rig.at(0);
        assertTrue(rig.last.alarms().isEmpty());
        rig.step(Signal.bad(Dimension.STATE));
        assertTrue(rig.last.alarms().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> new Block.Alarm("hi", 5, "LEVEL HIGH"));
    }

    @Test
    void aPublishPutsItsValueUnderItsName() {
        var rig = new Rig(new Block.Publish("pub", "flow"), Dimension.MASS_FLOW);
        rig.at(3);
        assertEquals(Map.of("flow", n(3, Dimension.MASS_FLOW)), rig.last.published());
        assertEquals(1, rig.last.values().get("in0").length);
        assertEquals(0, rig.last.values().get("pub").length);
    }

    /** A bad tag makes every block after it bad, down to the handle, which is written bad; a value that is not finite is bad. */
    @Test
    void aBadSignalPassesThroughEveryBlock() {
        var blocks = List.<Block>of(
                new Block.Tag("pv", Rig.tag(0), Dimension.LEVEL),
                new Block.Constant("k", Dimension.NUMBER, 2),
                new Block.Add("sum"),
                new Block.Linear("lin", 3, 1, Dimension.MASS_FLOW),
                new Block.Limit("lim", 0, 100),
                new Block.Handle("out", HANDLE, Block.Handle.Fail.HOLD, 0));
        var wires = List.of(new Wire("pv", 0, "sum", 0), new Wire("k", 0, "sum", 1), new Wire("sum", 0, "lin", 0),
                new Wire("lin", 0, "lim", 0), new Wire("lim", 0, "out", 0));
        var compiled = ProgramCompiler.compile(new Program(blocks, wires), new ProgramCompiler.Catalog() {
            public Dimension tag(UUID tag, Dimension asked) { return Dimension.LEVEL; }
            public Dimension handle(UUID handle) { return Dimension.MASS_FLOW; }
        });
        var reading = new Signal[] {Signal.bad(Dimension.LEVEL)};
        var inputs = new Scan.Inputs() {
            public Signal tag(UUID tag, Dimension asked) { return reading[0]; }
            public Scan.Regulator regulator() { return SearchLaw.LAW; }
        };
        var bad = Scan.run(compiled, inputs, Scan.Memory.EMPTY, 1);
        for (var id : List.of("sum", "lin", "lim")) assertFalse(bad.values().get(id)[0].good(), id);
        assertEquals(Signal.bad(Dimension.MASS_FLOW), bad.handles().get(HANDLE));
        reading[0] = n(1, Dimension.LEVEL);
        assertEquals(n(10, Dimension.MASS_FLOW), Scan.run(compiled, inputs, Scan.Memory.EMPTY, 1).handles().get(HANDLE));
        assertFalse(Signal.of(Double.POSITIVE_INFINITY, Dimension.NUMBER).good());
        assertEquals(Signal.bad(Dimension.NUMBER), Signal.of(Double.NaN, Dimension.NUMBER));
    }

    /**
     * The output a block's cells stand for. With its initial cells: an ABOVE compare, a latch, a timer and a push off, a BELOW
     * compare on, a totalizer 0, all good; a ramp, a hold and a block without memory bad. With other cells: what they say.
     */
    @Test
    void eachMemoryBlockStandsAtWhatItsCellsSay() {
        var above = new Block.Compare("b", Block.Compare.Mode.ABOVE, 0, false);
        var below = new Block.Compare("b", Block.Compare.Mode.BELOW, 0, false);
        var latch = new Block.Latch("b");
        var timer = new Block.Timer("b", Block.Timer.Mode.OFF_DELAY, 1);
        var push = new Block.Push("b");
        for (var block : List.<Block>of(above, latch, timer, push))
            assertEquals(state(false), block.standing(0, block.initialCells(), Dimension.STATE), block.toString());
        assertEquals(state(true), below.standing(0, below.initialCells(), Dimension.STATE), "BELOW: ABOVE's off inverted");
        var totalizer = new Block.Totalizer("b");
        assertEquals(n(0, Dimension.NUMBER), totalizer.standing(0, totalizer.initialCells(), Dimension.NUMBER));
        var ramp = new Block.Ramp("b", 1);
        assertEquals(Signal.bad(Dimension.LEVEL), ramp.standing(0, ramp.initialCells(), Dimension.LEVEL));
        var hold = new Block.Hold("b", 0, 1, Block.Hold.Action.AUTO, Dimension.MASS_FLOW);
        assertEquals(Signal.bad(Dimension.MASS_FLOW), hold.standing(0, hold.initialCells(), Dimension.MASS_FLOW));
        assertEquals(Signal.bad(Dimension.NUMBER), new Block.Add("b").standing(0, new double[0], Dimension.NUMBER));

        assertEquals(state(true), above.standing(0, new double[] {1}, Dimension.STATE));
        assertEquals(state(false), below.standing(0, new double[] {1}, Dimension.STATE));
        assertEquals(state(true), latch.standing(0, new double[] {1}, Dimension.STATE));
        assertEquals(state(true), timer.standing(0, new double[] {0, 1, 0}, Dimension.STATE), "a timer's state is cell 1");
        assertEquals(state(false), push.standing(0, new double[] {1}, Dimension.STATE), "a pending press shows at its own scan");
        assertEquals(n(12.5, Dimension.NUMBER), totalizer.standing(0, new double[] {12.5}, Dimension.NUMBER));
        assertEquals(n(3.5, Dimension.LEVEL), ramp.standing(0, new double[] {3.5}, Dimension.LEVEL));
        assertEquals(n(.4, Dimension.MASS_FLOW), hold.standing(0, new double[] {.4, Double.NaN, Double.NaN}, Dimension.MASS_FLOW));
    }

    /** A BELOW compare read through a delayed wire stands on at the first scan: the select picks its first input. */
    @Test
    void aBelowCompareReadThroughADelayedWireIsOnAtTheFirstScan() {
        var blocks = List.<Block>of(new Block.Entry("a", Dimension.LEVEL, 1), new Block.Entry("b", Dimension.LEVEL, 9),
                new Block.Entry("lim", Dimension.LEVEL, 5), new Block.Select("sel"),
                new Block.Compare("cmp", Block.Compare.Mode.BELOW, 0, false));
        var wires = List.of(new Wire("cmp", 0, "sel", 0), new Wire("a", 0, "sel", 1), new Wire("b", 0, "sel", 2),
                new Wire("sel", 0, "cmp", 0), new Wire("lim", 0, "cmp", 1));
        var compiled = ProgramCompiler.compile(new Program(blocks, wires), new ProgramCompiler.Catalog() {
            public Dimension tag(UUID tag, Dimension asked) { return null; }
            public Dimension handle(UUID handle) { return null; }
        });
        assertEquals(List.of(new Wire("cmp", 0, "sel", 0)), compiled.delayed());
        var first = Scan.run(compiled, new Scan.Inputs() {
            public Signal tag(UUID tag, Dimension asked) { return null; }
            public Scan.Regulator regulator() { return SearchLaw.LAW; }
        }, Scan.Memory.EMPTY, 1);
        assertEquals(n(1, Dimension.LEVEL), first.values().get("sel")[0], "the delayed BELOW compare stands on");
        assertEquals(state(true), first.values().get("cmp")[0], "1 below 5");
    }

    /**
     * A seal-in: the latch's set is start or its own output (a delayed wire). Off and good before a press; on at the scan of the
     * press; still on at the next two scans; off at the scan of the stop and after it.
     */
    @Test
    void aLatchHoldsItselfOnThroughItsOwnOutput() {
        var blocks = List.<Block>of(new Block.Push("start"), new Block.Push("stop"), new Block.Or("seal"), new Block.Latch("run"),
                new Block.Publish("pub", "run"));
        var wires = List.of(new Wire("start", 0, "seal", 0), new Wire("run", 0, "seal", 1), new Wire("seal", 0, "run", 0),
                new Wire("stop", 0, "run", 1), new Wire("run", 0, "pub", 0));
        var compiled = ProgramCompiler.compile(new Program(blocks, wires), new ProgramCompiler.Catalog() {
            public Dimension tag(UUID tag, Dimension asked) { return null; }
            public Dimension handle(UUID handle) { return null; }
        });
        assertEquals(List.of(new Wire("run", 0, "seal", 1)), compiled.delayed());
        var inputs = new Scan.Inputs() {
            public Signal tag(UUID tag, Dimension asked) { return null; }
            public Scan.Regulator regulator() { return SearchLaw.LAW; }
        };
        var memory = new Scan.Memory[] {Scan.Memory.EMPTY};
        java.util.function.Supplier<Signal> scan = () -> {
            var result = Scan.run(compiled, inputs, memory[0], 1);
            memory[0] = result.memory().over(memory[0]);
            return result.published().get("run");
        };
        assertEquals(state(false), scan.get(), "off and good before a press");
        assertEquals(state(false), scan.get());
        memory[0] = memory[0].with("start", new double[] {1});
        assertEquals(state(true), scan.get(), "on at the scan of the press");
        assertEquals(state(true), scan.get(), "held on by its own output");
        assertEquals(state(true), scan.get(), "still held on");
        memory[0] = memory[0].with("stop", new double[] {1});
        assertEquals(state(false), scan.get(), "the stop resets it");
        assertEquals(state(false), scan.get(), "and it stays off");

        // Cells loaded without outputs (a saved program): the latch holds 1, so its delayed reader reads on at the first scan.
        var loaded = Scan.run(compiled, inputs, Scan.Memory.EMPTY.with("run", new double[] {1}), 1);
        assertEquals(state(true), loaded.values().get("seal")[0], "the seal reads the latch's cell");
        assertEquals(state(true), loaded.published().get("run"), "and the latch stays on");
    }

    /**
     * A loop through a ramp: the ramp has no value before its first scan, so the delayed wire's reader is bad at the first scan
     * and good at the second. The select feeds the ramp from the entry meanwhile.
     */
    @Test
    void aLoopThroughARampIsBadAtTheFirstScanAndGoodAtTheSecond() {
        var blocks = List.<Block>of(new Block.Entry("x", Dimension.LEVEL, 10), new Block.Constant("k", Dimension.LEVEL, 1),
                new Block.Toggle("use"), new Block.Add("add"), new Block.Select("sel"), new Block.Ramp("r", 100));
        var wires = List.of(new Wire("r", 0, "add", 0), new Wire("k", 0, "add", 1), new Wire("use", 0, "sel", 0),
                new Wire("add", 0, "sel", 1), new Wire("x", 0, "sel", 2), new Wire("sel", 0, "r", 0));
        var compiled = ProgramCompiler.compile(new Program(blocks, wires), new ProgramCompiler.Catalog() {
            public Dimension tag(UUID tag, Dimension asked) { return null; }
            public Dimension handle(UUID handle) { return null; }
        });
        assertEquals(List.of(new Wire("r", 0, "add", 0)), compiled.delayed());
        var inputs = new Scan.Inputs() {
            public Signal tag(UUID tag, Dimension asked) { return null; }
            public Scan.Regulator regulator() { return SearchLaw.LAW; }
        };
        var first = Scan.run(compiled, inputs, Scan.Memory.EMPTY, 1);
        assertEquals(Signal.bad(Dimension.LEVEL), first.values().get("add")[0], "the ramp's output before its first scan is bad");
        assertEquals(n(10, Dimension.LEVEL), first.values().get("r")[0], "the ramp takes the entry at its first scan");
        var second = Scan.run(compiled, inputs, first.memory(), 1);
        assertEquals(n(11, Dimension.LEVEL), second.values().get("add")[0], "the delayed wire reads the ramp's first output");
    }
}
