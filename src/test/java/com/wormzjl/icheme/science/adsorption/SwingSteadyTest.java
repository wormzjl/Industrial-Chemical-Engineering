package com.wormzjl.icheme.science.adsorption;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static com.wormzjl.icheme.science.adsorption.SwingLaw.array;
import static com.wormzjl.icheme.science.adsorption.SwingLaw.d;
import static com.wormzjl.icheme.science.adsorption.SwingLaw.near;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The steady cycle of a new bed and its readings against the law check's: the hydrogen cases. {@link SwingSteadyAirTest} has the air cases, so that each class stays short. */
class SwingSteadyTest {
    @Test void theNumbersOfTheSolveAreTheLawChecks() {
        var steady = SwingLaw.LAW.getAsJsonObject("constants").getAsJsonObject("steady");
        assertEquals(d(steady, "close"), SwingSteady.CLOSE);
        assertEquals(d(steady, "kelvin"), SwingSteady.KELVIN);
        assertEquals(d(steady, "block"), SwingSteady.BLOCK);
        assertEquals(d(steady, "cap"), SwingSteady.FARTHEST);
        assertEquals(d(steady, "most"), SwingSteady.MOST);
    }

    /** The cases that separate air, or the others. */
    static Stream<String> cases(boolean air) {
        return SwingLaw.cases().filter(name -> SwingLaw.aCase(name).getAsJsonArray("compounds").contains(new JsonPrimitive("Oxygen")) == air);
    }

    static Stream<String> hydrogen() {
        return cases(false);
    }

    @ParameterizedTest @MethodSource("hydrogen") void theSteadyCycleIsReproduced(String name) {
        reproduced(name);
    }

    static void reproduced(String name) {
        var c = SwingLaw.aCase(name);
        var bed = SwingLaw.newBed(c);
        var set = SwingLaw.settings(c);
        var feed = SwingLaw.feed(c);
        var expected = c.getAsJsonObject("steady");
        var outcome = SwingSteady.solve(new SwingCycle(bed.compounds), bed, set, feed);
        assertEquals(expected.get("cycles").getAsInt() + " cycles, " + expected.get("jumps").getAsInt() + " jumps", outcome.cycles() + " cycles, " + outcome.jumps() + " jumps", name);
        assertTrue(outcome.settled(), name);
        SwingCycleTest.same(expected.getAsJsonObject("result"), outcome.result(), name);
        same(expected.getAsJsonObject("readings"), SwingReadings.of(bed, SwingLaw.solid(c), set, feed, outcome.result(), SwingLaw.light(c), array(c, "molarMass"), array(c, "viscosity")), name);
    }

    private static void same(JsonObject e, SwingReadings r, String name) {
        near(d(e, "purity"), r.purity(), 1e-9, name + " purity");
        near(d(e, "recovery"), r.recovery(), 1e-9, name + " recovery");
        near(d(e, "product"), r.product(), 1e-9, name + " product");
        near(d(e, "tail"), r.tail(), 1e-9, name + " tail");
        near(d(e, "feed"), r.feed(), 1e-9, name + " feed");
        // a difference of flows of the feed's size, near nothing at the steady cycle
        near(array(e, "closure"), r.closure(), 1e-9, 0, 1e-9 * r.feed(), name + " closure");
        near(d(e, "speed"), r.speed(), 1e-9, name + " speed");
        near(d(e, "drop"), r.drop(), 1e-9, name + " drop");
        near(d(e, "lift"), r.lift(), 1e-9, name + " lift");
        near(d(e, "volumes"), r.volumes(), 1e-9, name + " volumes");
    }
}
