package com.wormzjl.icheme.science.combustion;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.science.combustion.Cases.*;
import static org.junit.jupiter.api.Assertions.*;

/** A char bed at a set temperature in a stirred zone (CK-1, brief section 4): 6 000 m², 1 kg/s of steam, start FEED. */
class StirredTest {
    /** Oxygen kg/s, °C, bar, s; carbon kg/s; dry H2, CO, CO2, CH4 %; standard heat kW; evaluations. */
    private static final double[][] BEDS = {
            {.3, 1000, 1, 2, .4575, 45.20, 37.44, 17.33, 0, 19, 229},
            {.3, 1000, 25, 2, .7563, 40.21, 51.50, 5.77, 2.515, -2937, 247},
            {.3, 850, 25, 2, .4975, 40.49, 32.72, 22.07, 4.720, 404, 247},
            {.3, 750, 25, 20, .2566, 41.77, 13.04, 42.55, 2.640, 2571, 283},
            {0, 850, 25, 20, .3853, 47.18, 28.91, 16.52, 7.390, -2874, 165}};

    @Test void aCharBedComesToRest() {
        for (var row : BEDS) {
            var feed = feed(Map.of("Water", 1 / .01801528, "Oxygen", row[0] / .0319988), List.of(), row[1] + 273.15);
            var r = Stirred.run(MECHANISM, feed, row[2] * 1e5, row[3], 6000, Energy.isothermal(row[1] + 273.15), Stirred.Start.FEED);
            var n = r.amounts(); double dry = -n[i("Water")]; for (double v : n) dry += v;
            double[] gas = {100 * n[i("Hydrogen")] / dry, 100 * n[i("CarbonMonoxide")] / dry, 100 * n[i("CarbonDioxide")] / dry, 100 * n[i("Methane")] / dry};
            String at = row[0] + " kg/s O2, " + row[1] + " C, " + row[2] + " bar, " + row[3] + " s";
            print("CK1_BED %s: carbon %.5f kg/s; dry H2 %.3f %%, CO %.3f, CO2 %.3f, CH4 %.4f; standard heat %.1f kW; %d evaluations, %d rejected, %d forced, at rest %s",
                    at, r.carbon() * CARBON, gas[0], gas[1], gas[2], gas[3], r.standardHeat() / 1e3, r.evaluations(), r.rejected(), r.forced(), r.complete());
            balanced(feed, r, at);
            assertTrue(r.complete(), at);
            near(row[4], r.carbon() * CARBON, .005, at + ": carbon");
            for (int k = 0; k < 4; k++) if (row[5 + k] == 0) assertEquals(0, gas[k], 5e-4, at + ": gas " + k); else near(row[5 + k], gas[k], .005, at + ": gas " + k);
            assertEquals(row[9], r.standardHeat() / 1e3, 2, at + ": standard heat");
            cost((long) row[10], r, at);
        }
    }
}
