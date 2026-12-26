package com.wormzjl.icheme.science.adsorption;

import com.google.gson.JsonObject;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static com.wormzjl.icheme.science.adsorption.SwingLaw.array;
import static com.wormzjl.icheme.science.adsorption.SwingLaw.d;
import static com.wormzjl.icheme.science.adsorption.SwingLaw.near;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** The first cycle of a new bed against the law check's: the same steps and the same result. */
class SwingCycleTest {
    @ParameterizedTest @MethodSource("com.wormzjl.icheme.science.adsorption.SwingLaw#cases") void theFirstCycleIsReproduced(String name) {
        var c = SwingLaw.aCase(name);
        var bed = SwingLaw.newBed(c);
        var first = c.getAsJsonObject("first");
        var result = new SwingCycle(bed.compounds).run(bed, SwingLaw.settings(c), SwingLaw.feed(c), null);
        assertEquals(first.get("steps").getAsLong(), bed.steps(), name + " steps");
        same(first.getAsJsonObject("result"), result, name);
    }

    /**
     * The first law on the model bed: over cycles from a new one, what crossed its ends (the feed at the temperature the heats are counted
     * from) is what it holds more: its gas's heat, the adsorbent's, less the heat of adsorption and the pressure's work. Within 1 %: the
     * equalizations' gas is given and received in cycles of their own pressures, which the first cycle only guesses.
     */
    @ParameterizedTest @MethodSource("com.wormzjl.icheme.science.adsorption.SwingLaw#cases") void whatCrossesTheEndsIsWhatTheBedHolds(String name) {
        var c = SwingLaw.aCase(name);
        var bed = SwingLaw.newBed(c);
        var set = SwingLaw.settings(c);
        var feed = SwingLaw.feed(c);
        var cycle = new SwingCycle(bed.compounds);
        double first = energy(bed), crossed = 0;
        double[] eq = null;
        for (int k = 0; k < 8; k++) {
            var r = cycle.run(bed, set, feed, eq);
            eq = r.eq();
            double one = r.cycleSeconds() / set.beds(); // one bed's part of the set's rates
            if (!Double.isNaN(r.productKelvin())) crossed -= one * bed.capacity(r.product()) * (r.productKelvin() - feed.kelvin());
            if (!Double.isNaN(r.tailKelvin())) crossed -= one * bed.capacity(r.tail()) * (r.tailKelvin() - feed.kelvin());
        }
        assertEquals(crossed, energy(bed) - first, .01 * Math.abs(crossed), name);
    }

    private static double energy(SwingBed bed) {
        double s = bed.stored();
        double[] cell = new double[bed.compounds];
        for (int j = 0; j < bed.cells; j++) {
            for (int i = 0; i < bed.compounds; i++) cell[i] = bed.g[j * bed.compounds + i] + bed.mass[j] * bed.q[j * bed.compounds + i];
            s += bed.capacity(cell) * (bed.kelvin[j] - bed.reference);
        }
        return s;
    }

    static void same(JsonObject e, SwingCycle.Result r, String name) {
        near(d(e, "Tc"), r.cycleSeconds(), 1e-9, name + " cycle");
        near(d(e, "unit"), r.unit(), 1e-9, name + " unit");
        near(d(e, "perBed"), r.perBed(), 1e-9, name + " per bed");
        near(array(e, "fed"), r.fed(), 1e-9, 1e-11, name + " fed");
        // the net product is a difference of amounts of the feed's size: where the beds take all they made back, only its rounding is left
        near(array(e, "product"), r.product(), 1e-9, 1e-11, 1e-14 * SwingBed.sum(array(e, "fed")), name + " product");
        near(array(e, "tail"), r.tail(), 1e-9, 1e-11, name + " tail");
        near(d(e, "productKelvin"), r.productKelvin(), 1e-9, name + " product temperature");
        near(d(e, "tailKelvin"), r.tailKelvin(), 1e-9, name + " tail temperature");
        near(array(e, "eq"), r.eq(), 1e-9, 1e-11, name + " carried pressures");
        near(array(e, "reached"), r.reached(), 1e-9, 1e-11, name + " reached");
        near(d(e, "purged"), r.purged(), 1e-9, name + " purged");
        near(d(e, "wanted"), r.wanted(), 1e-9, name + " wanted");
        near(d(e, "used"), r.used(), 1e-9, name + " used");
        near(d(e, "madeMoles"), r.madeMoles(), 1e-9, name + " made");
        near(array(e, "held"), r.held(), 1e-9, 1e-11, name + " held");
        near(d(e, "bedKelvin"), r.bedKelvin(), 1e-9, name + " bed temperature");
        near(array(e, "end"), r.end(), 1e-9, 1e-11, name + " end");
        near(d(e, "tailEnd"), r.tailEnd(), 1e-9, name + " end pressure");
        assertEquals(d(e, "reservoir"), r.reservoir(), 1e-9 * Math.abs(d(e, "reservoir")) + 1, name + " reservoir");
    }
}
