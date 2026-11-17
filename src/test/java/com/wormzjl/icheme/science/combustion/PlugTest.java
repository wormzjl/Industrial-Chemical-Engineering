package com.wormzjl.icheme.science.combustion;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.science.combustion.Cases.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A decoke in a plug (CK-1, brief section 4): 200 m² of coke, 0.97 kg/s of steam and 0.03 kg/s of air, 3 bar, 1 s,
 * adiabatic, tolerance 1e-4; the prototype's numbers (tmp/laws-audit/combustion-real.out of the main thread).
 */
class PlugTest {
    /** Per inlet temperature (°C): coke kg/h, share by oxygen, oxygen used, CO2 ppm, H2 ppm, CO ppm, standard heat kW, outlet °C, evaluations. */
    private static final double[][] DECOKE = {
            {500, .0671, .885, .007, 28, 0, .1, .61, 500.29, 342},
            {600, 1.028, .821, .110, 433, 0, .3, 9.35, 604.32, 387},
            {700, 8.042, .618, .820, 3387, 294, 1.3, 69.26, 730.84, 810},
            {800, 29.338, .185, .999, 12056, 16480, 204.1, 43.26, 816.49, 1125},
            {900, 81.061, .062, 1.000, 30941, 56423, 2217, -69.18, 862.69, 2637}};

    static Feed decoke(double celsius, double size) {
        double air = size * .03 / .02897;
        return feed(Map.of("Water", size * .97 / .018015, "Oxygen", .2095 * air), List.of(nitrogen(.7905 * air)), celsius + 273.15);
    }

    static Result run(Feed feed, double size, double tolerance) {
        return Plug.run(MECHANISM, feed, 3e5, 1, 200 * size, Energy.adiabatic(), tolerance);
    }

    /**
     * ppm within 0.5 % of the value, or 0.5 absolute below 1 ppm, and never tighter than half the unit the prototype printed
     * ({@code half}: 0.5 for CO2 and H2, printed whole, 0.05 for CO).
     */
    private static void ppm(double expected, double actual, double half, String what) {
        assertEquals(expected, actual, expected < 1 ? .5 : Math.max(half, .005 * expected), what);
    }

    @Test void aDecokeBurnsAndGasifiesTheCoke() {
        int oxidation = -1;
        for (int j = 0; j < MECHANISM.steps().size(); j++) if (MECHANISM.steps().get(j).id().equals("carbon_oxidation") && oxidation < 0) oxidation = j;
        for (var row : DECOKE) {
            var feed = decoke(row[0], 1); var r = run(feed, 1, 1e-4);
            var n = r.amounts(); double total = feed.inertMoles(); for (double v : n) total += v;
            var by = r.carbonByStep(); double kgh = r.carbon() * CARBON * 3600, byOxygen = (by[oxidation] + by[oxidation + 1]) / r.carbon();
            double used = 1 - n[i("Oxygen")] / feed.amounts()[i("Oxygen")];
            print("CK1_DECOKE %.0f C: coke %.4f kg/h, by oxygen %.4f, O2 used %.4f, CO2 %.1f ppm, H2 %.1f, CO %.2f, CH4 %.3f, standard heat %.3f kW, out %.3f C; %d evaluations, %d rejected, %d forced, below fit %s",
                    row[0], kgh, byOxygen, used, 1e6 * n[i("CarbonDioxide")] / total, 1e6 * n[i("Hydrogen")] / total, 1e6 * n[i("CarbonMonoxide")] / total,
                    1e6 * n[i("Methane")] / total, r.standardHeat() / 1e3, r.kelvin() - 273.15, r.evaluations(), r.rejected(), r.forced(), r.belowFit());
            String at = row[0] + " C";
            balanced(feed, r, at);
            near(row[1], kgh, .005, at + ": coke");
            near(row[2], byOxygen, .005, at + ": by oxygen");
            // The prototype prints the oxygen used to 0.1 point: compared at that precision.
            assertEquals(row[3], used, .0005, at + ": oxygen used");
            ppm(row[4], 1e6 * n[i("CarbonDioxide")] / total, .5, at + ": CO2");
            ppm(row[5], 1e6 * n[i("Hydrogen")] / total, .5, at + ": H2");
            ppm(row[6], 1e6 * n[i("CarbonMonoxide")] / total, .05, at + ": CO");
            near(row[7], r.standardHeat() / 1e3, .005, at + ": standard heat");
            assertEquals(row[8], r.kelvin() - 273.15, .05, at + ": outlet");
            cost((long) row[9], r, at);
            assertTrue(r.complete()); assertEquals(row[0] + 273.15 < 1000, r.belowFit(), at + ": the gas steps below their fit (1 000 K) only from an inlet below it");
        }
    }

    @Test void aTighterToleranceMovesTheCokeLittle() {
        for (var row : DECOKE) {
            var tight = run(decoke(row[0], 1), 1, 1e-6); steps(tight, row[0] + " C at 1e-6");
            double coarse = run(decoke(row[0], 1), 1, 1e-4).carbon(), fine = tight.carbon();
            print("CK1_DECOKE_FINE %.0f C: coke differs by %.4f %%", row[0], 100 * (coarse / fine - 1));
            near(fine, coarse, .0015, row[0] + " C");
        }
    }

    @Test void theSameFeedAThousandTimesLargerOrSmallerGivesTheSameFractions() {
        for (double celsius : new double[]{600, 800}) {
            var base = run(decoke(celsius, 1), 1, 1e-4);
            for (double size : new double[]{1e-3, 1e3}) {
                var r = run(decoke(celsius, size), size, 1e-4);
                print("CK1_DECOKE_SIZE %.0f C x%.0e: coke ratio %.12f, %d evaluations against %d", celsius, size, r.carbon() / size / base.carbon(), r.evaluations(), base.evaluations());
                near(base.carbon(), r.carbon() / size, 1e-6, celsius + " C x" + size);
                assertEquals(base.evaluations(), r.evaluations(), celsius + " C x" + size + ": evaluations");
            }
        }
    }
}
