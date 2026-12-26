package com.wormzjl.icheme.science.adsorption;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.adsorption.SwingSequencer.Program;
import com.wormzjl.icheme.science.adsorption.SwingSequencer.StepMode;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static com.wormzjl.icheme.science.adsorption.SwingLaw.array;
import static com.wormzjl.icheme.science.adsorption.SwingLaw.d;
import static org.junit.jupiter.api.Assertions.*;

/** The continuous unit on the engine's cycles against the law check's scenarios, and what its booking may never do. */
class SwingSequencerTest {
    static Stream<String> units() {
        return SwingLaw.entries("units").map(java.util.Map.Entry::getKey);
    }

    /** A unit with its model bed: the sequencer's calls in a row, as a test may run them. */
    private static final class Unit {
        final SwingBed bed;
        SwingSequencer sequencer;
        final SwingCycle cycle;
        final double[] product, tail;
        /** The flow the last bed cycle was solved on, mol/s. */
        double solvedOn;

        Unit(JsonObject u) {
            var set = u.getAsJsonObject("set");
            boolean feed = set.get("mode").getAsString().equals("feed");
            bed = SwingLaw.bed(u);
            sequencer = new SwingSequencer(new Program(set.get("beds").getAsInt(), set.get("equalizations").getAsInt(), feed ? StepMode.FEED_VOLUME : StepMode.TIME,
                    feed ? 0 : d(set, "adsorption"), feed ? d(set, "volumes") : 0, d(set, "purge"), d(set, "high"), d(set, "low")), bed.volume(), bed.compounds);
            cycle = new SwingCycle(bed.compounds);
            product = new double[bed.compounds];
            tail = new double[bed.compounds];
        }

        /** The sequencer goes on from its saved form and its holdup. */
        void reload() {
            sequencer = SwingSequencer.restore(bed.volume(), sequencer.holdup(), sequencer.saved());
        }

        /** Takes {@code f}; true when a bed cycle started. */
        boolean take(double[] f, double seconds, double kelvin, String what) {
            boolean due = sequencer.due(f, seconds);
            if (due) {
                var request = sequencer.request(f, seconds, kelvin);
                if (request.fill()) bed.fill(request.feed().shares(), SwingSequencer.START_PASCAL, request.feed().kelvin());
                sequencer.start(cycle.run(bed, request.settings(), request.feed(), request.carriedEq()));
                solvedOn = request.feed().flow();
            }
            double[] before = sequencer.holdup();
            sequencer.book(f, seconds, kelvin, product, tail);
            double[] after = sequencer.holdup();
            for (int i = 0; i < f.length; i++) {
                assertTrue(product[i] >= 0 && product[i] <= before[i] + f[i], what + ": product " + product[i] + " of " + (before[i] + f[i]));
                assertTrue(tail[i] >= 0, what + ": tail " + tail[i]);
                assertTrue(after[i] >= 0, what + ": holdup " + after[i]);
                assertEquals(before[i] + f[i] - product[i] - tail[i], after[i], what + ": holdup");
            }
            return due;
        }
    }

    private static void near(double expected, double actual, String what) {
        assertEquals(expected, actual, 1e-9 * Math.abs(expected) + 1e-9, what);
    }

    private static void near(double[] expected, double[] actual, String what) {
        assertEquals(expected.length, actual.length, what);
        for (int i = 0; i < expected.length; i++) near(expected[i], actual[i], what + " " + i);
    }

    @ParameterizedTest @MethodSource("units") void theScenarioIsReproduced(String name) {
        var u = SwingLaw.LAW.getAsJsonObject("units").getAsJsonObject(name);
        var unit = new Unit(u);
        int c = unit.bed.compounds, row = -1;
        double seconds = d(u, "engineSeconds"), kelvin = d(u, "kelvin"), rowFed = 0, rowReservoir = 0;
        double[] fed = new double[c], product = new double[c], tail = new double[c], rowProduct = new double[c], rowTail = new double[c];
        var rows = u.getAsJsonArray("rows");
        for (var e : u.getAsJsonArray("scenario")) {
            var part = e.getAsJsonObject();
            double[] f = array(part, "flows");
            for (int i = 0; i < c; i++) f[i] *= seconds;
            double all = SwingBed.sum(f);
            for (int k = 0; k < part.get("cycles").getAsInt(); k++) {
                if (!(all > 0)) continue;
                if (unit.take(f, seconds, kelvin, name)) {
                    if (row >= 0) sameRow(rows.get(row).getAsJsonObject(), rowFed, rowReservoir, rowProduct, rowTail, name + " bed cycle " + row);
                    row++;
                    var expected = rows.get(row).getAsJsonObject();
                    near(d(expected, "Tc"), unit.sequencer.cycleSeconds(), name + " bed cycle " + row + " seconds");
                    near(d(expected, "est"), unit.solvedOn, name + " bed cycle " + row + " feed");
                    rowFed = 0;
                    java.util.Arrays.fill(rowProduct, 0);
                    java.util.Arrays.fill(rowTail, 0);
                }
                rowFed += all;
                rowReservoir = unit.sequencer.reservoir();
                for (int i = 0; i < c; i++) {
                    rowProduct[i] += unit.product[i];
                    rowTail[i] += unit.tail[i];
                    fed[i] += f[i];
                    product[i] += unit.product[i];
                    tail[i] += unit.tail[i];
                }
            }
        }
        sameRow(rows.get(row).getAsJsonObject(), rowFed, rowReservoir, rowProduct, rowTail, name + " bed cycle " + row);
        assertEquals(rows.size(), row + 1, name + " bed cycles");
        near(array(u, "fed"), fed, name + " fed");
        near(array(u, "product"), product, name + " product");
        near(array(u, "tail"), tail, name + " tail");
        near(array(u, "held"), unit.sequencer.holdup(), name + " held");
    }

    private static void sameRow(JsonObject expected, double fed, double reservoir, double[] product, double[] tail, String what) {
        near(d(expected, "fed"), fed, what + " fed");
        assertEquals(d(expected, "reservoir"), reservoir, 1e-9 * Math.abs(d(expected, "reservoir")) + 1, what + " reservoir");
        near(array(expected, "product"), product, what + " product");
        near(array(expected, "tail"), tail, what + " tail");
    }

    @Test void nothingIsBookedBeforeTheFirstBedCycle() {
        var u = SwingLaw.LAW.getAsJsonObject("units").getAsJsonObject("unit_air_feed");
        var unit = new Unit(u);
        double[] f = array(u.getAsJsonArray("scenario").get(0).getAsJsonObject(), "flows");
        assertTrue(unit.sequencer.due(f, 20));
        assertArrayEquals(new double[f.length], unit.sequencer.holdup());
        assertThrows(IllegalStateException.class, () -> unit.sequencer.book(f, 20, 298, unit.product, unit.tail));
        assertThrows(IllegalArgumentException.class, () -> unit.sequencer.request(new double[f.length], 20, 298));
        assertTrue(unit.sequencer.request(f, 20, 298).fill());
    }

    /** The flows of a scenario's part, mol in an engine cycle. */
    private static double[] taken(JsonObject u, int part) {
        double[] f = array(u.getAsJsonArray("scenario").get(part).getAsJsonObject(), "flows");
        for (int i = 0; i < f.length; i++) f[i] *= d(u, "engineSeconds");
        return f;
    }

    @ParameterizedTest @MethodSource("units") void aSavedSequencerRunsOnToTheBit(String name) {
        var u = SwingLaw.LAW.getAsJsonObject("units").getAsJsonObject(name);
        var whole = new Unit(u);
        var saved = new Unit(u);
        double seconds = d(u, "engineSeconds"), kelvin = d(u, "kelvin");
        int parts = u.getAsJsonArray("scenario").size();
        for (int part = 0; part < parts; part++) {
            double[] f = taken(u, part);
            int cycles = Math.min(60, u.getAsJsonArray("scenario").get(part).getAsJsonObject().get("cycles").getAsInt());
            if (!(SwingBed.sum(f) > 0)) continue;
            for (int k = 0; k < cycles; k++) {
                String what = name + " part " + part + " cycle " + k;
                saved.reload();
                assertEquals(whole.take(f, seconds, kelvin, what), saved.take(f, seconds, kelvin, what), what);
                assertArrayEquals(whole.product, saved.product, what);
                assertArrayEquals(whole.tail, saved.tail, what);
                assertArrayEquals(whole.sequencer.holdup(), saved.sequencer.holdup(), what);
                assertEquals(whole.sequencer.phase(), saved.sequencer.phase(), what);
            }
        }
    }

    /**
     * While the beds still fill, the tail of the engine cycle that spans two bed cycles lies between its neighbours', whether the
     * bed cycle is a whole number of engine cycles (600 s) or not (610 s).
     */
    @ParameterizedTest @ValueSource(doubles = {150, 152.5}) void theTailIsEvenWhereTwoBedCyclesMeet(double adsorption) {
        var u = SwingLaw.LAW.getAsJsonObject("units").getAsJsonObject("unit_carbon_time").deepCopy();
        u.getAsJsonObject("set").addProperty("adsorption", adsorption);
        var unit = new Unit(u);
        double[] f = taken(u, 0);
        double seconds = d(u, "engineSeconds"), all = SwingBed.sum(f);
        var tails = new ArrayList<Double>();
        var crossings = new ArrayList<Integer>();
        for (int k = 0; k < 160; k++) {
            if (unit.take(f, seconds, d(u, "kelvin"), "cycle " + k) && k > 0) crossings.add(k);
            tails.add(SwingBed.sum(unit.tail));
        }
        assertTrue(crossings.size() >= 5);
        for (int k : crossings) {
            double before = tails.get(k - 1), at = tails.get(k), after = tails.get(k + 1);
            System.out.printf("SWING_CROSSING %.0f s, engine cycle %d of %.0f mol: tail %.0f %.0f %.0f %.0f %.0f mol%n", 4 * adsorption, k, all, tails.get(k - 2), before, at, after, tails.get(k + 2));
            assertTrue(at >= Math.min(before, after) - 1e-9 * all && at <= Math.max(before, after) + 1e-9 * all, "tail in cycle " + k + ": " + before + ", " + at + ", " + after);
        }
    }

    /** A bed cycle of {@code seconds} on 2 mol/s that makes {@code yield} of its feed and holds {@code held}. */
    private static SwingCycle.Result solved(double seconds, double[] yield, double[] held) {
        double[] fed = {1, 1}, product = {2 * yield[0], 2 * yield[1]};
        return new SwingCycle.Result(seconds, 0, 0, fed, product, new double[2], 300, 300, new double[0], new double[0], 0, 0, 0, 0, held, 300, held, 1e5, 1e6 * held[0]);
    }

    private static Program program(StepMode mode, double adsorption) {
        return new Program(2, 0, mode, adsorption, 1, 1, 20e5, 1.5e5);
    }

    /** Books 2 mol/s over {@code seconds} and holds the balance; gives product and tail in a row. */
    private static double[] book(SwingSequencer sequencer, double seconds) {
        double[] f = {seconds, seconds}, product = new double[2], tail = new double[2], had = sequencer.holdup();
        sequencer.book(f, seconds, 300, product, tail);
        for (int i = 0; i < 2; i++) assertEquals(had[i] + f[i], product[i] + tail[i] + sequencer.holdup()[i], 1e-12 * (had[i] + f[i]), "the balance of " + i);
        return new double[]{product[0], product[1], tail[0], tail[1]};
    }

    /** Each part of the engine cycle that spans two bed cycles is booked by its own table, the new one on the program that waited. */
    @Test void anEngineCycleThatSpansTwoBedCyclesIsSplit() {
        var sequencer = new SwingSequencer(program(StepMode.TIME, 40), 20, 2);
        double[] f = {20, 20};
        assertTrue(sequencer.due(f, 20));
        sequencer.start(solved(80, new double[]{.1, 0}, new double[]{30, 40}));
        for (int k = 0; k < 3; k++) {
            assertFalse(sequencer.due(f, 20));
            book(sequencer, 20);
            assertEquals(0, sequencer.endedProduct());
        }
        assertEquals(.75, sequencer.phase(), 1e-12);
        // An engine cycle of 40 s: 20 s of it end the first bed cycle, 20 s are in the second, which is 100 s long.
        var next = program(StepMode.TIME, 50);
        sequencer.program(next);
        assertTrue(sequencer.due(new double[]{40, 40}, 40));
        assertEquals(50, sequencer.request(new double[]{40, 40}, 40, 300).settings().adsorptionSeconds());
        sequencer.start(solved(100, new double[]{.3, 0}, new double[]{60, 90}));
        assertEquals(next, sequencer.program());
        assertFalse(sequencer.due(new double[]{40, 40}, 40), "started, it waits for its booking");
        var saved = SwingSequencer.restore(20, sequencer.holdup(), sequencer.saved());
        double[] out = book(sequencer, 40);
        assertEquals(.5 * .1 * 80 + .5 * .3 * 80, out[0], 1e-12);
        assertEquals(.25, sequencer.endedProduct(), 1e-12);
        assertEquals(.2, sequencer.phase(), 1e-12);
        assertArrayEquals(new double[]{30 + .2 * 30, 40 + .2 * 50}, sequencer.holdup(), 1e-12);
        assertEquals(30e6 + .2 * 30e6, sequencer.reservoir(), 1e-3, "the reservoir moves with the feed");
        assertArrayEquals(out, book(saved, 40), "saved between its start and its booking");
        assertArrayEquals(sequencer.holdup(), saved.holdup());
        assertEquals(sequencer.endedProduct(), saved.endedProduct());
        assertEquals(sequencer.reservoir(), saved.reservoir());
    }

    /** A bed cycle no longer than an engine cycle: the new part stops at its own end, and the next engine cycle starts the next one. */
    @Test void aBedCycleNoLongerThanAnEngineCycleEndsWithIt() {
        var sequencer = new SwingSequencer(program(StepMode.TIME, 10), 20, 2);
        for (int k = 0; k < 6; k++) {
            assertTrue(sequencer.due(new double[]{50, 50}, 50), "in engine cycle " + k);
            sequencer.start(solved(20, new double[]{.05 * k, 0}, new double[]{30 + k, 40}));
            double[] out = book(sequencer, 50);
            assertEquals(1, sequencer.phase());
            assertEquals(.05 * k * 100, out[0], 1e-12, "all by the new table");
            assertArrayEquals(new double[]{30 + k, 40}, sequencer.holdup(), 1e-12);
        }
        // the model bed itself, two beds at the shortest step
        var u = SwingLaw.LAW.getAsJsonObject("units").getAsJsonObject("unit_carbon_time").deepCopy();
        var set = u.getAsJsonObject("set");
        set.addProperty("beds", 2);
        set.addProperty("equalizations", 0);
        set.addProperty("adsorption", SwingSequencer.SHORTEST_STEP);
        double[] f = taken(u, 0);
        for (double seconds : new double[]{20, 25}) {
            var unit = new Unit(u);
            int started = 0;
            for (int k = 0; k < 40; k++) if (unit.take(f, seconds, d(u, "kelvin"), "two beds, cycle " + k)) started++;
            assertEquals(20, unit.sequencer.cycleSeconds(), 1e-9);
            assertEquals(40, started, "a bed cycle an engine cycle of " + seconds + " s");
        }
    }

    /** A bed cycle that takes half the feed it was solved on moves the reservoir by half the model's change; the holdup goes all the way. */
    @Test void theReservoirMovesWithTheFeed() {
        for (double share : new double[]{.5, 1, 1.5}) {
            var sequencer = new SwingSequencer(program(StepMode.TIME, 40), 20, 2);
            sequencer.start(solved(80, new double[]{.1, 0}, new double[]{30, 40}));
            for (int k = 0; k < 4; k++) sequencer.book(new double[]{20 * share, 20 * share}, 20, 300, new double[2], new double[2]);
            assertEquals(1, sequencer.phase(), 1e-12);
            assertEquals(share * 30e6, sequencer.reservoir(), 1e-3, "at " + share + " of the feed");
        }
    }

    /** An engine cycle without feed moves nothing and leaves every number finite. */
    @ParameterizedTest @EnumSource(StepMode.class) void withoutFeedTheReservoirStands(StepMode mode) {
        var sequencer = new SwingSequencer(program(mode, 40), 20, 2);
        sequencer.start(solved(80, new double[]{.1, 0}, new double[]{30, 40}));
        for (int k = 0; k < 3; k++) {
            book(sequencer, 20);
            double stands = sequencer.reservoir(), phase = sequencer.phase();
            double[] none = new double[2], product = new double[2], tail = new double[2], held = sequencer.holdup();
            assertFalse(sequencer.due(none, 20));
            sequencer.book(none, 20, 300, product, tail);
            assertEquals(stands, sequencer.reservoir());
            assertEquals(phase, sequencer.phase());
            assertArrayEquals(none, product);
            assertArrayEquals(none, tail, 1e-12);
            assertArrayEquals(held, sequencer.holdup(), 1e-12);
        }
    }

    /** A repeated bed cycle is a frozen bed: the same product, with the feed's heat; what it holds and what it stores stand. The next solved one takes its rise from there. */
    @Test void aRepeatedBedCycleIsAFrozenBed() {
        var sequencer = new SwingSequencer(program(StepMode.TIME, 40), 20, 2);
        sequencer.start(solved(80, new double[]{.1, 0}, new double[]{30, 40}));
        for (int k = 0; k < 4; k++) book(sequencer, 20);
        sequencer.start(solved(80, new double[]{.2, 0}, new double[]{50, 40})); // a rise of 20 MJ
        for (int k = 0; k < 4; k++) book(sequencer, 20);
        assertEquals(50e6, sequencer.reservoir(), 1e-3);
        assertFalse(sequencer.productAtFeed());
        for (int again = 1; again <= 2; again++) {
            assertTrue(sequencer.due(new double[]{20, 20}, 20));
            sequencer.again();
            assertTrue(sequencer.productAtFeed());
            for (int k = 0; k < 4; k++) {
                assertEquals(.2 * 40, book(sequencer, 20)[0], 1e-12);
                assertEquals(0, sequencer.endedProduct(), "no engine cycle spans two");
            }
            assertEquals(50e6, sequencer.reservoir(), 1e-3);
            assertArrayEquals(new double[]{50, 40}, sequencer.holdup(), 1e-12);
        }
        sequencer.start(solved(80, new double[]{.2, 0}, new double[]{60, 40}));
        assertFalse(sequencer.productAtFeed());
        for (int k = 0; k < 4; k++) book(sequencer, 20);
        assertEquals(60e6, sequencer.reservoir(), 1e-3);
    }

    /** An engine cycle that spans a bed cycle and its repeat moves the reservoir by the first one's share alone; one that spans two repeats by nothing. */
    @Test void theCrossingIntoARepeatMovesTheEndedShare() {
        var sequencer = new SwingSequencer(program(StepMode.TIME, 40), 20, 2);
        sequencer.start(solved(80, new double[]{.2, 0}, new double[]{30, 40})); // a rise of 30 MJ
        for (int k = 0; k < 2; k++) book(sequencer, 30);
        assertEquals(.75 * 30e6, sequencer.reservoir(), 1e-3);
        sequencer.again();
        book(sequencer, 30);
        assertEquals(30e6, sequencer.reservoir(), 1e-3);
        assertEquals(20 / 30., sequencer.endedProduct(), 1e-12);
        assertFalse(sequencer.endedProductAtFeed());
        for (int k = 0; k < 2; k++) book(sequencer, 30);
        sequencer.again();
        book(sequencer, 30);
        assertTrue(sequencer.endedProduct() > 0 && sequencer.endedProductAtFeed());
        assertEquals(30e6, sequencer.reservoir(), 1e-3);
    }

    /** Without a table before, a new unit and a rebuilt one book their first engine cycle by the new table alone, from what they hold. */
    @Test void theFirstBedCycleHasNoneBefore() {
        for (double[] stood : new double[][]{{0, 0}, {10, 70}}) {
            var sequencer = new SwingSequencer(program(StepMode.TIME, 40), 20, stood);
            double stored = -1e5 * stood[1];
            sequencer.starts(stored);
            assertEquals(stored, sequencer.reservoir());
            sequencer.start(solved(80, new double[]{.1, 0}, new double[]{30, 40}));
            double[] out = book(sequencer, 20);
            assertEquals(.25, sequencer.phase(), 1e-12);
            assertEquals(0, sequencer.endedProduct());
            assertEquals(.1 * 40, out[0], 1e-12);
            assertEquals(stored + .25 * 30e6, sequencer.reservoir(), 1e-3, "the model bed's is counted from what stood");
            assertThrows(IllegalStateException.class, () -> sequencer.starts(0));
            assertArrayEquals(new double[]{stood[0] + .25 * (30 - stood[0]), stood[1] + .25 * (40 - stood[1])}, sequencer.holdup(), 1e-12);
        }
    }

    /** Where a volume of feed ends the step, no feed moves nothing: at any place in the bed cycle none becomes due. */
    @Test void withoutFeedTheClockStands() {
        var sequencer = new SwingSequencer(program(StepMode.FEED_VOLUME, 0), 20, 2);
        sequencer.start(solved(80, new double[]{.1, 0}, new double[]{30, 40})); // 160 mol a bed cycle
        for (int k = 0; k < 4; k++) {
            assertFalse(sequencer.due(new double[2], 20), "at " + sequencer.phase());
            assertFalse(sequencer.due(new double[]{20, 20}, 20), "at " + sequencer.phase());
            book(sequencer, 20);
        }
        assertEquals(1, sequencer.phase());
        assertFalse(sequencer.due(new double[2], 20), "at its end");
        assertTrue(sequencer.due(new double[]{1e-9, 0}, 20), "the next feed starts the next");
        sequencer.start(solved(80, new double[]{.2, 0}, new double[]{30, 40}));
        assertEquals(.2 * 40, book(sequencer, 20)[0], 1e-12);
        assertEquals(.25, sequencer.phase(), 1e-12);
    }

    @Test void aChangedProgramStartsWithTheNextBedCycle() {
        var u = SwingLaw.LAW.getAsJsonObject("units").getAsJsonObject("unit_carbon_time");
        var unit = new Unit(u);
        var plain = new Unit(u);
        double[] f = taken(u, 0);
        double seconds = d(u, "engineSeconds"), kelvin = d(u, "kelvin");
        unit.take(f, seconds, kelvin, "first");
        plain.take(f, seconds, kelvin, "first");
        var before = unit.sequencer.program();
        // one equalization less: its carried pressures do not fit the new cycle
        var next = new Program(before.beds(), before.equalizations() - 1, StepMode.TIME, 2 * before.adsorptionSeconds(), 0, before.purge(), before.high(), before.low());
        unit.sequencer.program(next);
        assertEquals(next, unit.sequencer.pending());
        while (!unit.sequencer.due(f, seconds)) {
            unit.take(f, seconds, kelvin, "in the bed cycle");
            plain.take(f, seconds, kelvin, "in the bed cycle");
            assertArrayEquals(plain.product, unit.product, "the bed cycle in force runs on the program it began with");
            assertEquals(plain.sequencer.cycleSeconds(), unit.sequencer.cycleSeconds());
        }
        assertEquals(before, unit.sequencer.program());
        assertTrue(unit.take(f, seconds, kelvin, "next"));
        assertEquals(next, unit.sequencer.program());
        assertNull(unit.sequencer.pending());
        assertEquals(2 * plain.sequencer.cycleSeconds(), unit.sequencer.cycleSeconds(), 1e-9);
        unit.sequencer.program(before);
        unit.sequencer.program(next);
        assertNull(unit.sequencer.pending(), "a program set back waits for nothing");
    }

    /** A volume of feed ends the step between the shortest and the longest time a sequencer has. */
    @Test void aFeedVolumesStepStaysInTheSequencersRange() {
        var set = new Program(4, 2, StepMode.FEED_VOLUME, 0, 1.4, 1.2, 20e5, 1.5e5);
        double volume = 20, step = 20e5 * 1.4 * volume / (8.314462618 * 300); // mol a bed takes in its step
        for (double[] at : new double[][]{{step / 3500, 3500}, {step / 3700, 3600}, {step / 1e6, 3600}, {step / 11, 11}, {step / 9, 10}, {step / .01, 10}}) {
            var sequencer = new SwingSequencer(set, volume, 1);
            assertEquals(at[1], sequencer.request(new double[]{20 * at[0]}, 20, 300).settings().adsorptionSeconds(), 1e-9 * at[1], at[0] + " mol/s");
            // the feed turns out colder: the limit stays, the volume's own time is what moves
            var colder = sequencer.request(new double[]{20 * at[0]}, 20, 300).at(290);
            assertEquals(Math.max(10, Math.min(3600, step / at[0] * 300 / 290)), colder.settings().adsorptionSeconds(), 1e-9 * at[1], at[0] + " mol/s at 290 K");
            assertFalse(sequencer.longest() || sequencer.shortest(), "no bed cycle is in force");
        }
    }

    @Test void aRefusedSolveRunsTheBedCycleInForceOnceMore() {
        var u = SwingLaw.LAW.getAsJsonObject("units").getAsJsonObject("unit_carbon_time");
        var unit = new Unit(u);
        double[] f = taken(u, 0);
        double seconds = d(u, "engineSeconds"), kelvin = d(u, "kelvin");
        assertThrows(IllegalStateException.class, unit.sequencer::again);
        unit.take(f, seconds, kelvin, "first");
        while (!unit.sequencer.due(f, seconds)) unit.take(f, seconds, kelvin, "first bed cycle");
        var table = unit.sequencer.table();
        var program = unit.sequencer.program();
        var next = new Program(program.beds(), program.equalizations(), StepMode.TIME, 2 * program.adsorptionSeconds(), 0, program.purge(), program.high(), program.low());
        unit.sequencer.program(next);
        unit.sequencer.request(f, seconds, kelvin);
        unit.sequencer.again();
        assertFalse(unit.sequencer.due(f, seconds));
        var again = unit.sequencer.table();
        assertSame(table.yield(), again.yield());
        assertSame(table.held(), again.held());
        assertEquals(List.of(table.cycleSeconds(), table.perCycle(), table.reservoir(), 0., Double.NaN), List.of(again.cycleSeconds(), again.perCycle(), again.reservoir(), again.rise(), again.productKelvin()));
        assertEquals(program, unit.sequencer.program());
        assertEquals(next, unit.sequencer.pending());
        // the beds stay at what the table says they hold: they do not go back to where the bed cycle began
        for (int k = 0; k < 3; k++) {
            unit.take(f, seconds, kelvin, "again");
            for (int i = 0; i < f.length; i++) assertEquals(table.held()[i], unit.sequencer.holdup()[i], 1e-9 * SwingBed.sum(table.held()), "held " + i);
        }
    }

    @Test void aLostStateRebuildsOnTheStandingHoldup() {
        var u = SwingLaw.LAW.getAsJsonObject("units").getAsJsonObject("unit_carbon_time");
        var unit = new Unit(u);
        double[] f = taken(u, 0);
        double seconds = d(u, "engineSeconds"), kelvin = d(u, "kelvin");
        for (int k = 0; k < 40; k++) unit.take(f, seconds, kelvin, "before");
        double[] stood = unit.sequencer.holdup();
        assertTrue(SwingBed.sum(stood) > 0);
        var rebuilt = new Unit(u);
        rebuilt.sequencer = new SwingSequencer(unit.sequencer.program(), rebuilt.bed.volume(), stood);
        assertTrue(rebuilt.sequencer.due(f, seconds));
        assertTrue(rebuilt.sequencer.request(f, seconds, kelvin).fill(), "a new model bed");
        double[] out = new double[f.length], in = new double[f.length];
        for (int k = 0; k < 40; k++) {
            rebuilt.take(f, seconds, kelvin, "after"); // it asserts every compound's booking
            for (int i = 0; i < f.length; i++) {
                in[i] += f[i];
                out[i] += rebuilt.product[i] + rebuilt.tail[i];
            }
        }
        double[] holds = rebuilt.sequencer.holdup();
        for (int i = 0; i < f.length; i++) assertEquals(stood[i] + in[i], holds[i] + out[i], 1e-12 * (stood[i] + in[i]) * 40, "compound " + i);
    }
}
