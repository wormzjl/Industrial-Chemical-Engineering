package com.wormzjl.icheme.science.combustion;

import com.wormzjl.icheme.science.math.StiffMarch;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The combustion module's test cases (CK-1, brief section 4): the bundled mechanism and the element balances. */
final class Cases {
    static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    static final Mechanism MECHANISM = Mechanism.of(CATALOG);
    /** kg of carbon per mole. */
    static final double CARBON = .012011;

    private Cases() {
    }

    static int i(String id) { int k = MECHANISM.index(id); if (k < 0) throw new AssertionError(id); return k; }

    static Feed.Inert nitrogen(double moles) { return new Feed.Inert(CATALOG.idealGasThermo("Nitrogen").orElseThrow(), moles); }

    static Feed feed(Map<String, Double> amounts, List<Feed.Inert> inerts, double kelvin) { return Feed.of(MECHANISM, amounts, inerts, 0, kelvin); }

    /** The C (with the carbon used), H and O atoms of {@code amounts}. */
    static double[] elements(double[] amounts, double carbon) {
        double[] e = {carbon, 0, 0};
        for (int k = 0; k < amounts.length; k++) {
            var f = MECHANISM.formula(k);
            e[0] += amounts[k] * f.getOrDefault("C", 0.0); e[1] += amounts[k] * f.getOrDefault("H", 0.0); e[2] += amounts[k] * f.getOrDefault("O", 0.0);
        }
        return e;
    }

    /** C (the carbon used entering on the feed's side), H and O balance to 1e-12 of the feed's total moles. */
    static void balanced(Feed feed, Result r, String what) {
        double[] in = elements(feed.amounts(), r.carbon()), out = elements(r.amounts(), 0);
        String[] names = {"C", "H", "O"};
        for (int k = 0; k < 3; k++) assertEquals(in[k], out[k], 1e-12 * feed.totalMoles(), what + ": " + names[k]);
    }

    /** Within {@code relative} of {@code expected}. */
    static void near(double expected, double actual, double relative, String what) {
        assertEquals(expected, actual, relative * Math.abs(expected), what);
    }

    /** At most twice the prototype's evaluations. */
    static void cost(long prototype, Result r, String what) {
        assertTrue(r.evaluations() <= 2 * prototype, what + ": " + r.evaluations() + " evaluations, the prototype " + prototype);
        assertEquals(0, r.forced(), what + ": forced steps");
        steps(r, what);
    }

    /** Prints the steps the march tried (CK-1b: the budget is {@link StiffMarch#STEPS}). */
    static void steps(Result r, String what) { print("CK1B_STEPS %s: %d steps tried", what, r.steps()); }

    static void print(String format, Object... args) { System.out.printf(Locale.ROOT, format + "%n", args); }
}
