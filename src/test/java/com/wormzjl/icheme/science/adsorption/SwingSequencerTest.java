package com.wormzjl.icheme.science.adsorption;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.adsorption.SwingSequencer.Program;
import com.wormzjl.icheme.science.adsorption.SwingSequencer.StepMode;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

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
            boolean due = sequencer.due();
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
        double seconds = d(u, "engineSeconds"), kelvin = d(u, "kelvin"), rowFed = 0;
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
                    if (row >= 0) sameRow(rows.get(row).getAsJsonObject(), rowFed, rowProduct, rowTail, name + " bed cycle " + row);
                    row++;
                    var expected = rows.get(row).getAsJsonObject();
                    near(d(expected, "Tc"), unit.sequencer.cycleSeconds(), name + " bed cycle " + row + " seconds");
                    near(d(expected, "est"), unit.solvedOn, name + " bed cycle " + row + " feed");
                    rowFed = 0;
                    java.util.Arrays.fill(rowProduct, 0);
                    java.util.Arrays.fill(rowTail, 0);
                }
                rowFed += all;
                for (int i = 0; i < c; i++) {
                    rowProduct[i] += unit.product[i];
                    rowTail[i] += unit.tail[i];
                    fed[i] += f[i];
                    product[i] += unit.product[i];
                    tail[i] += unit.tail[i];
                }
            }
        }
        sameRow(rows.get(row).getAsJsonObject(), rowFed, rowProduct, rowTail, name + " bed cycle " + row);
        assertEquals(rows.size(), row + 1, name + " bed cycles");
        near(array(u, "fed"), fed, name + " fed");
        near(array(u, "product"), product, name + " product");
        near(array(u, "tail"), tail, name + " tail");
        near(array(u, "held"), unit.sequencer.holdup(), name + " held");
    }

    private static void sameRow(JsonObject expected, double fed, double[] product, double[] tail, String what) {
        near(d(expected, "fed"), fed, what + " fed");
        near(array(expected, "product"), product, what + " product");
        near(array(expected, "tail"), tail, what + " tail");
    }

    @Test void nothingIsBookedBeforeTheFirstBedCycle() {
        var u = SwingLaw.LAW.getAsJsonObject("units").getAsJsonObject("unit_air_feed");
        var unit = new Unit(u);
        double[] f = array(u.getAsJsonArray("scenario").get(0).getAsJsonObject(), "flows");
        assertTrue(unit.sequencer.due());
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
        while (!unit.sequencer.due()) {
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
        while (!unit.sequencer.due()) unit.take(f, seconds, kelvin, "first bed cycle");
        var table = unit.sequencer.table();
        var program = unit.sequencer.program();
        var next = new Program(program.beds(), program.equalizations(), StepMode.TIME, 2 * program.adsorptionSeconds(), 0, program.purge(), program.high(), program.low());
        unit.sequencer.program(next);
        unit.sequencer.request(f, seconds, kelvin);
        unit.sequencer.again();
        assertFalse(unit.sequencer.due());
        assertTrue(unit.sequencer.phase() < 1);
        assertSame(table, unit.sequencer.table());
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
        assertTrue(rebuilt.sequencer.due());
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
