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
        final SwingSequencer sequencer;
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
}
