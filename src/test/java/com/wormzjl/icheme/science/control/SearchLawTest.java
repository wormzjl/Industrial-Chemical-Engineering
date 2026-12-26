package com.wormzjl.icheme.science.control;

import static org.junit.jupiter.api.Assertions.*;

import java.util.function.DoubleUnaryOperator;
import org.junit.jupiter.api.Test;

/**
 * The search law (batch 2026-12-01-control-system, brief 1 step 1), each loop closed on its plant: one that answers the output of
 * the scan before, and one that is late and slow, as over an exchanger (batch 2026-12-23-test-world-hydroprocessing, fault 28).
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
            return scan(Double.NaN);
        }

        double scan(double stands) {
            last = SearchLaw.LAW.hold(hold, Signal.of(plant.applyAsDouble(out), Dimension.NUMBER), Signal.of(target, Dimension.NUMBER), cells, 20, stands);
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

    /** A loop switched on moves nothing; what its output stands at is kept in the range. */
    @Test
    void aLoopTakesOverWhereItsOutputStands() {
        var loop = new Loop(0, 10, Block.Hold.Action.AUTO, u -> 3 * u + 1, 22);
        for (double[] stands : new double[][] {{7, 7}, {2, 2}, {-1, 0}, {40, 10}}) {
            var first = SearchLaw.LAW.hold(loop.hold, Signal.of(5, Dimension.NUMBER), Signal.of(22, Dimension.NUMBER), loop.hold.initialCells(), 20, stands[0]);
            assertEquals(stands[1], first.out().value(), 0);
        }
        loop.out = 7;
        for (int i = 0; i < 5; i++) assertEquals(7, loop.scan(7), 0, "on its target it stays");
        assertNull(loop.last.status());
        loop = new Loop(0, 10, Block.Hold.Action.DIRECT, u -> 3 * u + 1, 22);
        loop.out = 2;
        assertEquals(2, loop.scan(2), 0);
        assertEquals(2.5, loop.scan(), 0, "then a step");
        assertEquals(5, loop.scan(), 0, "the secant's 7 held to a move of 25 % of the span");
        assertEquals(7, loop.scan(), 1e-12);
    }

    /** Off, the valve is shut; AUTO may only go one way from there, whatever the reading does. */
    @Test
    void autoStartsFromAShutValve() {
        var loop = new Late(Block.Hold.Action.AUTO);
        loop.stands = 0;
        loop.settles(160, "330 °C with the quench shut, over the target");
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
        var answer = SearchLaw.LAW.hold(hold, Signal.of(1, Dimension.NUMBER), Signal.of(2, Dimension.NUMBER), cells, 20);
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

    // ---- a late and slow process ---------------------------------------------------------------------------------------------

    /**
     * U-400's quench over an exchanger, measured swinging 248 to 320 °C round 274 with the law before: the reading follows the output
     * 40 s late and with a lag of 30 s, a scan every 20 s.
     */
    private static final class Late {
        final double[] cells;
        final java.util.ArrayDeque<Double> way = new java.util.ArrayDeque<>();
        Block.Hold hold;
        double target = 274, load, reading, out, stands = Double.NaN;
        boolean running = true;
        int moves;
        String status;

        Late(Block.Hold.Action action) {
            hold = new Block.Hold("h", 0, 15, action, Dimension.MASS_FLOW);
            cells = hold.initialCells();
            for (int s = 0; s < 40; s++) way.add(0.);
            reading = steady(0);
        }

        double steady(double flow) {
            return running ? 330 - 6 * flow + load : 300;
        }

        void scan() {
            var answer = SearchLaw.LAW.hold(hold, Signal.of(reading, Dimension.NUMBER), Signal.of(target, Dimension.NUMBER), cells, 20, stands);
            double next = answer.out().value();
            assertTrue(next >= hold.low() && next <= hold.high(), "in the range: " + next);
            if (next != out) moves++;
            out = next;
            status = answer.status();
            for (int s = 0; s < 20; s++) {
                way.add(out);
                reading += (steady(way.remove()) - reading) / 30;
            }
        }

        /** Runs {@code scans} scans; the reading is then within 1 °C of the target and stays there over a quarter as many more, with no move. */
        void settles(int scans, String label) {
            for (int i = 0; i < scans; i++) scan();
            int before = moves;
            for (int i = 0; i < scans / 4; i++) {
                scan();
                assertEquals(target, reading, 1, label);
            }
            assertEquals(before, moves, label + ": it rests");
            assertNull(status, label);
        }
    }

    @Test
    void aLateProcessSettlesAndRests() {
        var loop = new Late(Block.Hold.Action.REVERSE);
        loop.settles(80, "the start");
        assertTrue(loop.moves < 15, "few moves: " + loop.moves);
        loop.load = 15;
        loop.settles(80, "a load of 15 °C more");
        loop.target = 300;
        loop.settles(80, "another target");
    }

    /** Before its answer is in, the output stands and says so: a box on that status is scanned at every cadence (ControlDue). */
    @Test
    void anOutputThatWaitsForItsAnswerSaysSo() {
        var loop = new Late(Block.Hold.Action.REVERSE);
        int waits = 0;
        for (int i = 0; i < 12; i++) {
            double before = loop.out;
            loop.scan();
            if (i > 0 && loop.out == before) {
                assertEquals(SearchLaw.SETTLING, loop.status);
                waits++;
            }
        }
        assertTrue(waits > 3, "it waits: " + waits);
    }

    @Test
    void aTargetOutOfReachStandsAtTheLimitAndComesOffIt() {
        var loop = new Late(Block.Hold.Action.REVERSE);
        loop.target = 200;
        for (int i = 0; i < 100; i++) loop.scan();
        assertEquals(15, loop.out);
        assertEquals(SearchLaw.LIMITED_HIGH, loop.status);
        loop.target = 274;
        loop.settles(80, "back in reach");
    }

    @Test
    void newLimitsAndANewActionHoldAtOnce() {
        var loop = new Late(Block.Hold.Action.REVERSE);
        loop.settles(80, "the start");
        loop.hold = new Block.Hold("h", 0, 5, Block.Hold.Action.REVERSE, Dimension.MASS_FLOW);
        loop.scan();
        assertEquals(5, loop.out, "within the new limits at the next scan");
        // The wrong way first, then put right.
        loop = new Late(Block.Hold.Action.DIRECT);
        for (int i = 0; i < 200; i++) loop.scan();
        assertEquals(0, loop.out, "the wrong way, to the wrong limit");
        loop.hold = new Block.Hold("h", 0, 15, Block.Hold.Action.REVERSE, Dimension.MASS_FLOW);
        loop.settles(80, "the right way");
    }

    /** AUTO learns which way the reading goes, also where the plant stood still at first and the output ran to its limit. */
    @Test
    void autoLearnsTheWay() {
        new Late(Block.Hold.Action.AUTO).settles(120, "from the start");
        var loop = new Late(Block.Hold.Action.AUTO);
        loop.running = false;
        for (int i = 0; i < 100; i++) loop.scan();
        loop.running = true;
        loop.settles(160, "after a plant that stood still");
    }

    // ---- what a wait may not do ----------------------------------------------------------------------------------------------

    /** A process that rests after each step is moved as it was before the law knew of others: every move, to the bit. */
    @Test
    void aProcessThatRestsIsMovedAsBefore() {
        double[][] moves = {{0, 7.5}, {20, 8.25}, {32, 9.115529128051456}, {44, 9.287937067766816}, {56, 9.324467800424094}, {68, 9.331584551409357},
                {101, 10.33815819681715}, {113, 11.487252395095474}, {125, 11.783696737016077}, {137, 11.823138274617762}, {149, 11.831418624771935},
                {200, 8.299723780566193}, {212, 7.669809192443789}, {224, 7.532806556187805}, {236, 7.506489305813341}, {248, 7.501269053570393}};
        var loop = new Late(Block.Hold.Action.REVERSE);
        int next = 0;
        for (int scan = 0; scan < 300; scan++) {
            if (scan == 100) loop.load = 15;
            if (scan == 200) loop.target = 300;
            double before = loop.out;
            loop.scan();
            if (scan > 0 && loop.out == before) continue;
            assertEquals(moves[next][0], scan, 0);
            assertEquals(moves[next++][1], loop.out, 0);
        }
        assertEquals(moves.length, next);
    }

    private static double held(Block.Hold hold, double[] cells, double reading, double target, double seconds, double stands) {
        return SearchLaw.LAW.hold(hold, Signal.of(reading, Dimension.NUMBER), Signal.of(target, Dimension.NUMBER), cells, seconds, stands).out().value();
    }

    /** The look 0.2 s before the end of a wait of 160 s is the last one; the next would come after 320 s. */
    @Test
    void theLookAtTheEndOfTheWaitEndsIt() {
        var hold = new Block.Hold("h", 0, 10, Block.Hold.Action.DIRECT, Dimension.NUMBER);
        var cells = hold.initialCells();
        held(hold, cells, 0, 100, 20, 5);
        assertEquals(5.5, held(hold, cells, 0, 100, 20, 5), 0);
        // The answer comes late, and the reading then climbs on and on, as a level does.
        double[] seconds = {16.6, .4, 2.8, 20, 20, 20, 20, 20, 20, 20};
        for (int scan = 0; scan < seconds.length; scan++) {
            double out = held(hold, cells, scan, 100, seconds[scan], 5);
            if (scan < seconds.length - 1) assertEquals(5.5, out, 0, "it waits: " + scan);
            else assertTrue(out > 5.5, "after 159.8 s");
        }
    }

    /**
     * U-400's feed exchanger, from the traces of 2026-12-26: the oil leaves it at 262 °C with all of 27 kg/s past it, at 283 with 19.35 and at 307
     * with 10.85; over 290 °C the reactor heats its own feed, and all this climbs. Hydrogen cools the bed in the first 50 s. The law's second scan
     * found the reading still at the move's. With the law before, the steps came after 320 and 480 s, and the oil passed 339 °C after 635 s.
     */
    @Test
    void aProcessThatFeedsOnItselfIsCaught() {
        var hold = new Block.Hold("h", 10, 27, Block.Hold.Action.REVERSE, Dimension.MASS_FLOW);
        var cells = hold.initialCells();
        double target = 274, reading = 306, before = reading, out = held(hold, cells, reading, target, .2, 10), climbed = 0, peak = reading;
        assertEquals(10, out, 0);
        var moves = new java.util.ArrayList<Integer>();
        for (int scan = 0; scan < 120; scan++) {
            if (scan == 1) held(hold, cells, before, target, 16.6, 10);
            double next = held(hold, cells, reading, target, scan == 0 ? .2 : scan == 1 ? 3.2 : 20, 10);
            if (next != out) {
                moves.add(scan);
                if (moves.size() < 5) assertTrue(next > out, "more past the exchanger");
            }
            out = next;
            before = reading;
            for (int s = 0; s < 20; s++) {
                climbed = Math.max(0, climbed + (reading > 290 ? reading - 290 : -climbed) / 400);
                reading += (climbed + 262 + 2.8 * (27 - out) - (20 * scan + s < 50 ? 12 : 0) - reading) / 20;
            }
            peak = Math.max(peak, reading);
            if (scan > 30) assertEquals(target, reading, 2, "scan " + scan);
        }
        assertEquals(java.util.List.of(0, 4), moves.subList(0, 2), "the second step after 80 s, at the second look");
        assertTrue(peak < 310, "peak " + peak);
    }

    /**
     * A load that came and stays, on a process slower than the looks: the reading goes away for as long as no answer can have come. The steps meanwhile
     * do not carry it past the target by more than one full step does, and it settles.
     */
    @Test
    void aLoadOnALateProcessIsNotPaidTwice() {
        for (double[] late : new double[][] {{60, 30}, {140, 100}}) {
            var hold = new Block.Hold("h", 0, 15, Block.Hold.Action.REVERSE, Dimension.MASS_FLOW);
            var cells = hold.initialCells();
            var way = new java.util.ArrayDeque<Double>();
            for (int s = 0; s < late[0]; s++) way.add(5.);
            double reading = 300, out = 5, lowest = reading;
            for (int scan = 0; scan < 160; scan++) {
                double next = held(hold, cells, reading, 300, 20, 5);
                assertTrue(Math.abs(next - out) <= SearchLaw.MOVE * 15 + 1e-12, "a full step at most");
                out = next;
                for (int s = 0; s < 20; s++) {
                    way.add(out);
                    reading += (350 - 6 * (way.remove() - 5) - reading) / late[1];
                }
                lowest = Math.min(lowest, reading);
                if (scan > 110) assertEquals(300, reading, 1, "late by " + late[0]);
            }
            assertTrue(300 - lowest <= 6 * SearchLaw.MOVE * 15, "late by " + late[0] + ": " + lowest);
        }
    }

    /** Once the gain is known, all steps on a reading that goes away unanswered together ask for no more than the error. */
    @Test
    void stepsWithoutAnAnswerDoNotPassTheError() {
        var hold = new Block.Hold("h", 0, 100, Block.Hold.Action.REVERSE, Dimension.NUMBER);
        var cells = hold.initialCells();
        double out = 20;
        for (int scan = 0; scan < 10; scan++) out = held(hold, cells, 420 - 6 * out, 280, 20, 20);
        double rest = 420 - 6 * out, stood = out;
        assertEquals(280, rest, .1);
        int moves = 0;
        for (int scan = 1; scan <= 30; scan++) {
            double reading = rest + 2 * scan, next = held(hold, cells, reading, 280, 20, 20);
            if (next != out) moves++;
            out = next;
            assertTrue(6 * (out - stood) <= reading - 280 + 1e-6, "scan " + scan + ": " + out);
        }
        assertTrue(moves > 5, "it goes on stepping: " + moves);
    }
}
