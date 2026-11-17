package com.wormzjl.icheme.science.material;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.fluid.network.Burners;
import com.wormzjl.icheme.science.fluid.network.Flare;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Hydrogen chloride as a compound of the network package (batch 2026-11-16-solute-reaction-system, WP4b-1, plan section
 * 8.3): its ChemSep record through tools/compound-import, a Henry constant in water sized for its molecular part, its pair
 * with water derived from that constant, no pair refused, and an inert in a flame.
 */
final class HydrogenChlorideDataTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final String NETWORK = CATALOG.presets().network().packageId();
    private static final double ATM = 101_325;

    /** The sized constant: 0.1 atm at 25 C and 10 atm at 100 C, on the code's own saturation pressure (0.1 %). */
    @Test void itsHenryConstantIsSizedAtTheTwoPoints() {
        var water = CATALOG.requirePackage(NETWORK).water();
        var henry = CATALOG.henryInWater(NETWORK, "HydrogenChloride").orElseThrow();
        double cold = henry.pascal(water, 298.15), hot = henry.pascal(water, 373.15);
        System.out.printf(Locale.ROOT, "WP4B1_HENRY %.4f Pa at 298.15 K (want 10132.5), %.2f Pa at 373.15 K (want 1013250), %.4f atm at 313.15 K%n",
                cold, hot, henry.pascal(water, 313.15) / ATM);
        assertEquals(.1 * ATM, cold, 1e-3 * .1 * ATM, "0.1 atm at 298.15 K: " + cold + " Pa");
        assertEquals(10 * ATM, hot, 1e-3 * 10 * ATM, "10 atm at 373.15 K: " + hot + " Pa");
    }

    /** The package builds with it; its water pair is Henry's inside the bracket; every other pair is the method's zero; none refused. */
    @Test void itsPairsAreHenrysWithWaterAndZeroWithTheRest() {
        var pack = CATALOG.requirePackage(NETWORK);
        assertTrue(pack.components().contains("HydrogenChloride"), "in the network package");
        // The network model's own derivation: the package given water as a compound of its cubic (MaterialCatalog.withWater).
        var wet = CATALOG.withWater(NETWORK);
        var result = DerivedPairs.derive(wet, NETWORK, com.wormzjl.icheme.science.thermo.phase.PackageBinding.derivedBasis(wet, NETWORK));
        int n = result.components().size();
        assertEquals(n * (n - 1) / 2, result.pairs().size(), "every pair has one source: none refused");
        var kij = Pattern.compile("k_ij (-?[0-9.]+) at 298.15 K, (-?[0-9.]+) at 373.15 K \\(Henry\\)");
        int others = 0;
        for (var pair : result.pairs()) {
            if (!pair.first().equals("HydrogenChloride") && !pair.second().equals("HydrogenChloride")) continue;
            boolean water = pair.first().equals("Water") || pair.second().equals("Water");
            if (water) {
                assertEquals(DerivedPairs.Source.HENRY, pair.source(), pair.toString());
                var m = kij.matcher(pair.detail());
                assertTrue(m.find(), pair.detail());
                double cold = Double.parseDouble(m.group(1)), hot = Double.parseDouble(m.group(2));
                System.out.println("WP4B1_PAIR water: k_ij " + cold + " at 298.15 K, " + hot + " at 373.15 K");
                for (double k : new double[]{cold, hot}) assertTrue(k > DerivedPairs.HENRY_LOW && k < DerivedPairs.HENRY_HIGH, "inside the bracket: " + k);
                assertEquals(-.68, cold, .1, "near the design's -0.68 at 298.15 K");
                assertEquals(-.54, hot, .1, "near the design's -0.54 at 373.15 K");
            } else {
                assertTrue(pair.detail().startsWith("k_ij 0"), "the method's zero: " + pair);
                others++;
            }
        }
        assertEquals(n - 2, others, "a pair with every other compound");
    }

    /**
     * 10 mol of water, 1 mol of nitrogen and 1e-6 mol of hydrogen chloride at 313.15 K and 1 atm: a liquid and a vapour, the
     * water holding at least 90 % of the gas (by hand 97 %: y/x near 0.3 on about 10 mol of liquid and 1.08 of vapour).
     */
    @Test void aTraceOverWaterStaysInTheWater() {
        var model = FluidThermodynamics.forNetwork(CATALOG, NETWORK).on(List.of("Nitrogen", "HydrogenChloride"), true);
        var ids = model.components();
        double[] n = new double[model.componentCount()];
        n[n.length - 1] = 10; n[ids.indexOf("Nitrogen")] = 1; int hcl = ids.indexOf("HydrogenChloride"); n[hcl] = 1e-6;
        var state = model.flashTP(313.15, ATM, n, () -> {});
        assertTrue(FluidThermodynamics.holdsLiquid(state) && FluidThermodynamics.holdsPhase(state, FluidThermodynamics.GAS), "a liquid and a vapour");
        double gas = FluidThermodynamics.phaseMoles(state, FluidThermodynamics.GAS)[hcl];
        double share = 1 - gas / 1e-6;
        System.out.printf(Locale.ROOT, "WP4B1_FLASH share in the water %.4f%n", share);
        assertTrue(share >= .9, "the water holds at least 90 %: " + share);
    }

    /** It burns as an inert: its heating value 0, no hydrogen burnt, the formula's chlorine counted. */
    @Test void itBurnsAsAnInert() {
        var formulas = CATALOG.formulas(NETWORK);
        var ids = CATALOG.conservedComponents(NETWORK);
        double[] f = formulas[ids.indexOf("HydrogenChloride")];
        assertEquals(MaterialCatalog.FORMULA_ELEMENTS.size(), f.length);
        assertEquals(List.of(0., 1., 0., 0., 0., 1.), java.util.Arrays.stream(f).boxed().toList(), "H1 Cl1");
        assertEquals(0, Flare.burntHydrogen(f));
        double[] methane = formulas[ids.indexOf("Methane")];
        assertEquals(0, methane[5]);
        assertEquals(Burners.waterShare(new double[]{1}, new double[][]{methane}),
                Burners.waterShare(new double[]{1, 1}, new double[][]{methane, f}), 0, "hydrogen chloride makes no flue water");
    }
}
