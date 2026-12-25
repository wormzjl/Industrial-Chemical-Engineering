package com.wormzjl.icheme.science.adsorption;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.adsorption.SwingBed.End;
import com.wormzjl.icheme.science.adsorption.SwingBed.Mode;
import com.wormzjl.icheme.science.adsorption.SwingBed.Only;
import com.wormzjl.icheme.science.adsorption.SwingBed.Sink;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static com.wormzjl.icheme.science.adsorption.SwingLaw.array;
import static com.wormzjl.icheme.science.adsorption.SwingLaw.d;
import static com.wormzjl.icheme.science.adsorption.SwingLaw.near;
import static org.junit.jupiter.api.Assertions.*;

/** Single steps of a bed against the law check's own ({@value SwingLaw#FIXTURE}), run by run of a cycle, and the gas they conserve. */
class SwingBedTest {
    static Stream<String> stepped() {
        return SwingLaw.cases().filter(name -> SwingLaw.aCase(name).has("steps"));
    }

    private static final Map<String, Mode> MODES = Map.of("ab", Mode.BOTH_FLOWS, "aP", Mode.FEED_FLOW_AND_PRESSURE, "bP", Mode.PRODUCT_FLOW_AND_PRESSURE, "back", Mode.BACK_PRESSURE);

    private static End end(JsonObject group) {
        var end = new End().begin(MODES.get(group.get("mode").getAsString()));
        // a null is a condition the mode does not take
        if (!group.get("a").isJsonNull()) end.a = d(group, "a");
        if (!group.get("b").isJsonNull()) end.b = d(group, "b");
        if (!group.get("P").isJsonNull()) end.pressure = d(group, "P");
        if (!group.get("only").isJsonNull()) end.only = group.get("only").getAsString().equals("out") ? Only.OUT : Only.IN;
        if (!group.get("ramp").isJsonNull()) {
            var ramp = group.getAsJsonObject("ramp");
            end.ramp = true;
            end.rampFrom = d(ramp, "from");
            end.rampTo = d(ramp, "to");
            end.rampSeconds = d(group, "seconds");
        }
        if (!group.get("feed").isJsonNull()) {
            end.feedShares = array(group.getAsJsonObject("feed"), "y");
            end.feedKelvin = d(group.getAsJsonObject("feed"), "T");
        }
        if (!group.get("back").isJsonNull()) {
            end.backShares = array(group.getAsJsonObject("back"), "y");
            end.backKelvin = d(group.getAsJsonObject("back"), "T");
        }
        return end;
    }

    private static void exact(double expected, double actual, String what) {
        near(new double[]{expected}, new double[]{actual}, 1e-12, 1e-14, what);
    }

    private static void exact(double[] expected, double[] actual, String what) {
        near(expected, actual, 1e-12, 1e-14, what);
    }

    @ParameterizedTest @MethodSource("stepped") void everyRecordedStepIsReproduced(String name) {
        var c = SwingLaw.aCase(name);
        var bed = SwingLaw.bed(c);
        int all = bed.cells * bed.compounds;
        double[] g = new double[all], q = new double[all], kelvin = new double[bed.cells], before = new double[bed.compounds], after = new double[bed.compounds];
        for (var e : c.getAsJsonObject("steps").getAsJsonArray("groups")) {
            var group = e.getAsJsonObject();
            var states = group.getAsJsonArray("states");
            var first = states.get(0).getAsJsonObject();
            bed.restore(d(first, "P"), array(first, "g"), array(first, "q"), array(first, "T"));
            var sinks = new TreeMap<String, Sink>();
            for (var s : group.getAsJsonObject("sinks").entrySet()) {
                var from = s.getValue().getAsJsonObject();
                var sink = new Sink(bed.compounds);
                System.arraycopy(array(from, "moles"), 0, sink.moles, 0, bed.compounds);
                sink.heat = d(from, "heat");
                sink.capacity = d(from, "cap");
                sinks.put(s.getKey(), sink);
            }
            var end = end(group);
            var feedEnd = sinks.get(group.get("feedEnd").getAsString());
            var productEnd = sinks.get(group.get("productEnd").getAsString());
            var steps = group.getAsJsonArray("steps");
            for (int s = 0; s < steps.size(); s++) {
                var step = steps.get(s).getAsJsonObject();
                String what = name + " " + group.get("run").getAsString() + " step " + d(step, "index");
                end.rampElapsed = d(step, "elapsed");
                held(bed, sinks, before);
                double dt = bed.step(d(step, "ask"), end, feedEnd, productEnd);
                assertEquals(d(step, "dt"), dt, what + " dt");
                exact(d(step, "a"), bed.lastA(), what + " a");
                exact(d(step, "b"), bed.lastB(), what + " b");
                var expected = states.get(s + 1).getAsJsonObject();
                bed.state(g, q, kelvin);
                exact(d(expected, "P"), bed.pressure(), what + " P");
                exact(array(expected, "T"), kelvin, what + " T");
                exact(array(expected, "g"), g, what + " g");
                exact(array(expected, "q"), q, what + " q");
                for (var sink : step.getAsJsonObject("sinks").entrySet()) {
                    var out = sink.getValue().getAsJsonObject();
                    exact(array(out, "moles"), sinks.get(sink.getKey()).moles, what + " " + sink.getKey());
                    exact(d(out, "heat"), sinks.get(sink.getKey()).heat, what + " " + sink.getKey() + " heat");
                    exact(d(out, "cap"), sinks.get(sink.getKey()).capacity, what + " " + sink.getKey() + " capacity");
                }
                // what the bed and the sinks hold now is what they held and what entered
                held(bed, sinks, after);
                double gas = SwingBed.sum(g);
                for (int i = 0; i < bed.compounds; i++) {
                    double in = (end.feedShares != null ? Math.max(bed.lastA(), 0) * end.feedShares[i] : 0) + (end.backShares != null ? Math.max(bed.lastB(), 0) * end.backShares[i] : 0);
                    assertEquals(before[i] + in * dt, after[i], 1e-9 * gas, what + " balance of compound " + i);
                }
            }
        }
    }

    private static void held(SwingBed bed, Map<String, Sink> sinks, double[] out) {
        bed.inventory(out);
        for (var sink : sinks.values()) for (int i = 0; i < out.length; i++) out[i] += sink.moles[i];
    }

    @Test void aRefusedStepLeavesTheBedAsItWas() {
        var bed = SwingLaw.newBed(SwingLaw.aCase("h2_carbon"));
        double[] before = new double[bed.compounds], after = new double[bed.compounds];
        bed.inventory(before);
        double pascal = bed.pressure();
        var end = new End().begin(Mode.BOTH_FLOWS);
        end.b = -1e12;
        var sink = new Sink(bed.compounds);
        assertThrows(SwingBed.StepRefused.class, () -> bed.step(1, end, sink, sink));
        bed.inventory(after);
        assertArrayEquals(before, after);
        assertEquals(pascal, bed.pressure());
        assertEquals(0, sink.total());
        assertTrue(Double.isNaN(sink.kelvin()));
    }
}
