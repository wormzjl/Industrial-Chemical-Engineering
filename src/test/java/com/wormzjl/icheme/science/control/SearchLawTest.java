package com.wormzjl.icheme.science.control;

import static org.junit.jupiter.api.Assertions.*;

import java.util.function.DoubleUnaryOperator;
import org.junit.jupiter.api.Test;

/**
 * The search law (batch 2026-12-01-control-system, brief 1 step 1), each loop closed on its plant: the plant answers the
 * output of the scan before.
 */
class SearchLawTest {
    /** A closed loop: the hold's cells, the plant and the output it gave last. */
    private static final class Loop {
        final Block.Hold hold;
        final DoubleUnaryOperator plant;
        final double target;
        final double[] cells = new Block.Hold("h", 0, 1, Block.Hold.Action.AUTO, Dimension.NUMBER).initialCells();
        double out = 0;
        Scan.Regulated last;

        Loop(double low, double high, Block.Hold.Action action, DoubleUnaryOperator plant, double target) {
            hold = new Block.Hold("h", low, high, action, Dimension.NUMBER);
            this.plant = plant;
            this.target = target;
        }

        double scan() {
            last = SearchLaw.LAW.hold(hold, Signal.of(plant.applyAsDouble(out), Dimension.NUMBER), Signal.of(target, Dimension.NUMBER), cells);
            assertFalse(last.refused());
            out = last.out().value();
            return out;
        }
    }

    @Test
    void aLinearRisingPlantSettlesOnTheThirdScan() {
        var loop = new Loop(0, 10, Block.Hold.Action.AUTO, u -> 3 * u + 1, 22);
        assertEquals(5, loop.scan(), 0, "the middle of the range");
        assertEquals(5.5, loop.scan(), 0, "a step of 5 % of the span, up: pv 16 is below 22");
        assertEquals(7, loop.scan(), 0, "the secant: exactly 7");
        assertEquals(22, 3 * loop.out + 1, 0);
        assertEquals(7, loop.scan(), 0, "inside the dead band the output stays");
        assertNull(loop.last.status());
    }

    @Test
    void aFallingPlantOnReverseActionSettlesOnTheThirdScan() {
        var loop = new Loop(0, 10, Block.Hold.Action.REVERSE, u -> 20 - 2 * u, 8);
        assertEquals(5, loop.scan(), 0);
        assertEquals(5.5, loop.scan(), 0, "reverse: pv 10 above 8 steps the output up");
        assertEquals(6, loop.scan(), 0, "the secant: exactly 6");
        assertEquals(8, 20 - 2 * loop.out, 0);
    }

    @Test
    void aCurvedPlantSettlesWithinEightScans() {
        var loop = new Loop(0, 4, Block.Hold.Action.AUTO, u -> u * u, 9);
        int scans = 0;
        while (Math.abs(loop.out - 3) > 1e-3 || scans == 0) {
            loop.scan();
            assertTrue(++scans <= 8, "settles within 8 scans: " + loop.out);
        }
    }

    @Test
    void anOutputHeldAtItsLimitSaysSo() {
        var loop = new Loop(0, 10, Block.Hold.Action.AUTO, u -> 3 * u + 1, 40);
        assertEquals(5, loop.scan(), 0);
        assertEquals(5.5, loop.scan(), 0);
        assertEquals(8, loop.scan(), 0, "the secant's 13 held to a move of 25 % of the span");
        assertNull(loop.last.status());
        assertEquals(10, loop.scan(), 0, "8 + 2.5 lies beyond the high limit");
        assertEquals(SearchLaw.LIMITED_HIGH, loop.last.status());
        assertEquals(10, loop.scan(), 0);
        assertEquals(SearchLaw.LIMITED_HIGH, loop.last.status());
        assertFalse(loop.last.refused(), "a limit is no refusal");
    }

    @Test
    void anOutputHeldAtItsLowLimitSaysSo() {
        var loop = new Loop(0, 10, Block.Hold.Action.DIRECT, u -> 3 * u + 1, -20);
        loop.scan();
        while (loop.out > 0) loop.scan();
        assertEquals(SearchLaw.LIMITED_LOW, loop.last.status());
    }

    @Test
    void limitsThatAreNotFiniteAreRefused() {
        var hold = new Block.Hold("h", 0, Double.POSITIVE_INFINITY, Block.Hold.Action.AUTO, Dimension.MASS_FLOW);
        var cells = hold.initialCells();
        var answer = SearchLaw.LAW.hold(hold, Signal.of(1, Dimension.NUMBER), Signal.of(2, Dimension.NUMBER), cells);
        assertTrue(answer.refused());
        assertEquals(SearchLaw.SET_LIMITS, answer.status());
        assertFalse(answer.out().good());
        assertTrue(Double.isNaN(cells[0]), "a refusal stores nothing");
    }

    /** A slope against the set action takes the step instead of the secant. */
    @Test
    void aSlopeTheActionRefusesTakesTheStep() {
        var loop = new Loop(0, 10, Block.Hold.Action.DIRECT, u -> 20 - 2 * u, 8);
        assertEquals(5, loop.scan(), 0);
        assertEquals(4.5, loop.scan(), 0, "direct: pv 10 above 8 steps down");
        assertEquals(4, loop.scan(), 0, "the falling slope is not direct: another step down, away from the target");
    }
}
