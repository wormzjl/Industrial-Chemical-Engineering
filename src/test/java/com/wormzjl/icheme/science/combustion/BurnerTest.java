package com.wormzjl.icheme.science.combustion;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.science.combustion.Cases.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A burner (CK-1, brief section 4): 1 mol/s of methane with air at 298.15 K and 101 325 Pa, adiabatic; a stirred flame zone
 * of 5 ms from the lit start, then a plug of 0.5 s at tolerance 1e-5. The rich zone rests at 1 050.5 K, a partly burnt
 * state, and the plug behind it burns out to the same outlet as from a hot zone: pinned as it is; which state a rich flame
 * holds is CK-4's question.
 */
class BurnerTest {
    /** Excess air; zone K; methane burnt in the zone; zone CO % (NaN: not pinned); outlet K; dry CO, H2 ppm (NaN: below 1 ppm); heat %; evaluations in all. */
    private static final double[][] BURNERS = {
            {.15, 2121.9, 1, Double.NaN, 2126.7, Double.NaN, Double.NaN, 100, 326},
            {-.05, 1050.5, .9803, 6.73, 2276.0, 17294, 7090, 93.247, 22530}};

    @Test void aBurnerBurnsOutOrLeavesMonoxide() {
        for (var row : BURNERS) {
            double e = row[0], o2 = 2 * (1 + e);
            var feed = feed(Map.of("Methane", 1.0, "Oxygen", o2), List.of(nitrogen(3.76 * o2)), 298.15);
            var zone = Stirred.run(MECHANISM, feed, 101325, .005, 0, Energy.adiabatic(), Stirred.Start.LIT);
            var z = zone.amounts(); double zoneTotal = feed.inertMoles(); for (double v : z) zoneTotal += v;
            var plug = Plug.run(MECHANISM, new Feed(z, feed.inerts(), 0, zone.kelvin()), 101325, .5, 0, Energy.adiabatic(), 1e-5);
            var n = plug.amounts(); double dry = feed.inertMoles() - n[i("Water")]; for (double v : n) dry += v;
            double lhv = -(MECHANISM.thermo(i("CarbonDioxide")).formationEnthalpy() + 2 * MECHANISM.thermo(i("Water")).formationEnthalpy() - MECHANISM.thermo(i("Methane")).formationEnthalpy());
            double heat = 0; var in = feed.amounts();
            for (int k = 0; k < n.length; k++) heat -= (n[k] - in[k]) * MECHANISM.thermo(k).formationEnthalpy();
            double burnt = 1 - z[i("Methane")], zoneCo = 100 * z[i("CarbonMonoxide")] / zoneTotal, co = 1e6 * n[i("CarbonMonoxide")] / dry, h2 = 1e6 * n[i("Hydrogen")] / dry;
            long evaluations = zone.evaluations() + plug.evaluations();
            String at = (100 * e) + " % excess air";
            print("CK1_BURNER %s: zone %.2f K, methane burnt %.4f %%, CO %.3f %% (%d evaluations, at rest %s); out %.2f K, CO %.1f ppm dry, H2 %.1f, CH4 %.3f; heat %.4f %% of %.3f kJ/mol; %d evaluations in all, %d and %d rejected",
                    at, zone.kelvin(), 100 * burnt, zoneCo, zone.evaluations(), zone.complete(), plug.kelvin(), co, h2, 1e6 * n[i("Methane")] / dry, 100 * heat / lhv, lhv / 1e3, evaluations,
                    zone.rejected(), plug.rejected());
            balanced(feed, new Result(n, 0, new double[0], plug.kelvin(), 0, 0, 0, 0, 0, true, false), at);
            assertTrue(zone.complete(), at);
            steps(zone, at + " zone"); steps(plug, at + " plug"); assertTrue(plug.complete(), at);
            assertEquals(row[1], zone.kelvin(), 1, at + ": zone");
            assertEquals(row[2], burnt, row[2] == 1 ? 5e-6 : .005 * row[2], at + ": methane burnt");
            if (!Double.isNaN(row[3])) near(row[3], zoneCo, .005, at + ": zone CO");
            assertEquals(row[4], plug.kelvin(), 1, at + ": outlet");
            if (Double.isNaN(row[5])) assertTrue(co < 1 && h2 < 1, at + ": CO " + co + ", H2 " + h2 + " ppm");
            else { near(row[5], co, .005, at + ": CO"); near(row[6], h2, .005, at + ": H2"); }
            assertEquals(row[7], 100 * heat / lhv, .01, at + ": heat");
            assertTrue(evaluations <= 2 * row[8], at + ": " + evaluations + " evaluations");
            assertEquals(0, zone.forced() + plug.forced(), at + ": forced");
        }
    }
}
