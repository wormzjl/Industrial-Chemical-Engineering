package com.wormzjl.icheme.science.fluid.thermo;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Fault 19 of batch 2026-12-23-test-world-hydroprocessing: wet steam with next to no oil. An off-gas line that washes toward pure
 * steam passes every share of oil down to nothing, within microkelvins of the boiling point, and the three-slot flash refused it.
 *
 * <p>Expected, from the phases alone: the oil stands in the vapour, whose water has the pressure left, so at a temperature
 * {@code d} below the boiling point {@code Ts} the vapour's share {@code v} of the moles gives {@code oil / v = 1 - Psat(T) / P},
 * which is {@code d} times one constant: {@code oil / v} falls in a straight line, the same at every share of oil.
 */
class SteamWithATraceOfOilTest {
    private static final double PRESSURE = 250_000;
    private static final List<String> OIL = List.of("Propane", "N-butane", "N-pentane", "crude_pc01", "crude_pc03", "crude_pc05", "crude_pc08", "crude_pc10", "crude_pc13");
    private final FluidThermodynamics model = FluidTestSupport.networkModel();

    private double[] steam(double oil) {
        double[] z = new double[model.components().size()];
        var held = OIL.stream().filter(model.components()::contains).toList();
        for (var o : held) z[model.components().indexOf(o)] = oil / held.size();
        z[model.components().indexOf("Water")] = 1 - oil;
        return z;
    }

    private static double sum(double[] x) {
        return Arrays.stream(x).sum();
    }

    private FluidThermodynamics.State holds(double t, double p, double[] z, double vapour, double liquid, double aqueous) {
        var s = model.flashTP(t, p, z, () -> {});
        assertEquals(vapour, sum(s.vaporAmountsView()), 1e-6 * vapour, "vapour at " + t + " K");
        assertEquals(liquid, sum(s.liquidAmountsView()), 1e-3 * liquid, "oil film at " + t + " K");
        assertEquals(aqueous, sum(s.aqueousAmountsView()), 1e-6 * aqueous, "water at " + t + " K");
        for (int c = 0; c < z.length; c++) assertEquals(z[c], s.vaporAmountsView()[c] + s.liquidAmountsView()[c] + s.aqueousAmountsView()[c], 1e-15, "compound " + c + " closes");
        return s;
    }

    /** The vapour's slot fell on the liquid root and no slot was left for the steam: found by the audit, then lost again. */
    @Test
    void theSteamIsFoundInTheDewBand() {
        holds(400.568079, PRESSURE, steam(1e-9), 9.565939737e-4, 0, 1 - 9.565939737e-4);
    }

    /** With the vapour held, the fractions' matrix has entries many orders apart and factors only when it is scaled. */
    @Test
    void theFractionsAreSolvedBesideAPhaseOfNextToNothing() {
        holds(400.5681087, PRESSURE, steam(1e-10), 1.863062354e-2, 0, 1 - 1.863062354e-2);
    }

    /** A feed of the off-gas line: steam, water and a film of 3.7e-9 of oil, whose entries go round by rounding after the Newton finish. */
    @Test
    void theSubstitutionEndsWhereOnlyRoundingMoves() {
        var feed = new LinkedHashMap<String, Double>(Map.of("Methane", 2.1274700410012167E-10, "Ethane", 4.540294784771889E-10, "Propane", 1.1610192704096577E-9,
                "Isobutane", 5.872209994421125E-10, "N-butane", 1.2918861987726466E-9, "Isopentane", 9.934223473345786E-10, "N-pentane", 1.277257303715887E-9,
                "HydrogenSulfide", 6.082975448061234E-17, "Ammonia", 6.082975448061238E-17));
        feed.putAll(Map.of("Ethylene", 6.082975448061226E-17, "Propylene", 6.082975448061232E-17, "HydrogenChloride", 6.082975448061235E-17, "Water", 0.9999999391702452));
        double[] cuts = {4.059872216252884E-9, 7.480398749222997E-9, 7.93037159010792E-9, 7.547058796241118E-9, 6.620913014464078E-9, 5.4711148419201255E-9,
                4.8254531594187804E-9, 4.367136412684502E-9, 3.3902126228076534E-9, 1.7951938140167776E-9, 8.737516163018843E-10, 4.906950449214198E-10};
        double[] z = new double[model.components().size()];
        feed.forEach((name, share) -> z[model.components().indexOf(name)] = share);
        for (int i = 0; i < cuts.length; i++) z[model.components().indexOf(String.format("crude_pc%02d", i + 1))] = cuts[i];
        holds(384.48810319449564, 150000.1477841017, z, 0.2573471921, 3.689794868e-9, 0.7426528042);
    }

    /** Heated through the band the vapour's share only rises, and {@code 1 / v} falls in a straight line, one slope times the oil at every share of oil. */
    @Test
    void theSteamRisesThroughTheBandByOneLaw() {
        double slope = Double.NaN;
        for (double oil : new double[] {1e-9, 1e-8, 1e-7}) {
            // From 1 to 5 % of vapour: the boiling point is at 400.56810886 K, the share 29 K times the oil over the distance to it. Below
            // that the heaviest cuts form a film; within 4e-7 K of the boiling point the stability test takes steam alone for good.
            double low = 400.56810886 - 3e3 * oil, high = 400.56810886 - 6e2 * oil, first = 1 / vapour(low, oil), last = 1 / vapour(high, oil), before = 0, off = 0;
            for (int j = 0; j <= 60; j++) {
                double t = low + (high - low) * j / 60, vapour = vapour(t, oil);
                assertTrue(vapour > before, "more steam at " + t + " K: " + vapour + " after " + before + ", oil " + oil);
                before = vapour;
                off = Math.max(off, Math.abs(1 / vapour - (first + (last - first) * j / 60)) / first);
            }
            double times = (first - last) * oil / (high - low);
            System.out.println("STEAM_BAND oil " + oil + ": slope of 1/v times the oil " + times + " 1/K, off the line by " + off + " of the first, from " + 1 / first + " to " + 1 / last);
            assertTrue(off < 1e-2, "a straight line: off by " + off);
            if (Double.isNaN(slope)) slope = times;
            assertEquals(slope, times, .02 * slope, "one slope, oil " + oil);
        }
    }

    private double vapour(double t, double oil) {
        return sum(model.flashTP(t, PRESSURE, steam(oil), () -> {}).vaporAmountsView());
    }
}
