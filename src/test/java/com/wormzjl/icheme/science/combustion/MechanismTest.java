package com.wormzjl.icheme.science.combustion;

import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.science.combustion.Cases.*;
import static org.junit.jupiter.api.Assertions.*;

/** The mechanism (CK-1, brief section 4): its species and steps, the sources' constants, K8, a surface step's equilibrium, the order's floor. */
class MechanismTest {
    @Test void theSpeciesAndTheStepsAreInTheirOrder() {
        assertEquals(List.of("CarbonDioxide", "CarbonMonoxide", "Hydrogen", "Methane", "Oxygen", "Water"), MECHANISM.species());
        assertEquals(List.of("carbon_dioxide_gasification", "carbon_hydrogasification", "carbon_oxidation", "carbon_oxidation", "carbon_steam_gasification",
                "hydrogen_oxidation", "methane_partial_oxidation", "methane_steam_reforming", "water_gas_shift"), MECHANISM.steps().stream().map(Mechanism.Step::id).toList());
        // Every step balances (the solid one carbon).
        for (var step : MECHANISM.steps()) {
            var c = step.coefficients(); double[] e = elements(c, step.surface() ? -1 : 0);
            for (double v : e) assertEquals(0, v, 1e-12, step.id() + " " + step.branch());
        }
    }

    /** The constants convert back to the sources' units: kmol, m³, s and kcal/mol; g of carbon per cm², atm and s. */
    @Test void theConstantsAreTheSources() {
        var source = Map.of("methane_partial_oxidation", 4.4e11, "methane_steam_reforming", 3.0e8, "hydrogen_oxidation", 6.8e15, "water_gas_shift", 2.75e9,
                "carbon_oxidation", 8710.0, "carbon_steam_gasification", 247.0, "carbon_dioxide_gasification", 247.0, "carbon_hydrogasification", .12);
        var kcal = Map.of("methane_partial_oxidation", 30.0, "methane_steam_reforming", 30.0, "hydrogen_oxidation", 40.0, "water_gas_shift", 20.0);
        for (var step : MECHANISM.steps()) {
            var law = step.law();
            if (step.surface()) {
                assertEquals(source.get(step.id()), law.constant() / 10 * .012011 * 1.01325, 1e-10 * source.get(step.id()), step.id());
            } else {
                double orders = law.orders().stream().mapToDouble(Reaction.Kinetic.Order::order).sum();
                assertEquals(source.get(step.id()), law.constant() / DeterministicMath.pow(1000, 1 - orders), 1e-10 * source.get(step.id()), step.id());
                assertEquals(kcal.get(step.id()), law.activationKelvin() * 1.98720425864e-3, 1e-10 * kcal.get(step.id()), step.id());
            }
        }
    }

    /** K8: the shift in an isothermal plug at 1 200 K comes to its equilibrium constant. */
    @Test void aReversibleGasStepRestsAtItsEquilibrium() {
        var feed = feed(Map.of("CarbonMonoxide", 1.0, "Water", 1.0), List.of(), 1200);
        var r = Plug.run(MECHANISM, feed, 1e5, 1, 0, Energy.isothermal(1200), 1e-4);
        var n = r.amounts(); int shift = MECHANISM.steps().size() - 1;
        double q = n[i("CarbonDioxide")] * n[i("Hydrogen")] / (n[i("CarbonMonoxide")] * n[i("Water")]), k = DeterministicMath.exp(MECHANISM.lnK(shift, 1200));
        print("CK1_SHIFT Q/K - 1 = %.3e, K %.4f, %d evaluations", q / k - 1, k, r.evaluations());
        assertEquals("water_gas_shift", MECHANISM.steps().get(shift).id());
        assertEquals(.7290, k, 5e-5); assertEquals(1, q / k, 1e-6);
        balanced(feed, r, "shift"); cost(5409, r, "shift");
    }

    /** A surface step stops at its equilibrium, and none runs backward. */
    @Test void aSurfaceStepStopsAtItsEquilibriumAndNeverLaysCarbonDown() {
        var feed = feed(Map.of("CarbonDioxide", 1e-3), List.of(), 1100);
        var r = Stirred.run(MECHANISM, feed, 1e5, 1000, 6000, Energy.isothermal(1100), Stirred.Start.FEED);
        var n = r.amounts(); double total = 0; for (double v : n) total += v;
        double pco = n[i("CarbonMonoxide")] / total, pco2 = n[i("CarbonDioxide")] / total, k = DeterministicMath.exp(MECHANISM.lnK(0, 1100));
        print("CK1_BOUDOUARD Q/K - 1 = %.3e, K %.4f, carbon %.6f mol/s, at rest %s, %d evaluations", pco * pco / pco2 / k - 1, k, r.carbon(), r.complete(), r.evaluations());
        assertEquals(11.313, k, .001); assertTrue(r.complete());
        assertTrue(pco * pco / pco2 <= k && pco * pco / pco2 >= .995 * k, "within 0.5 % below K: " + pco * pco / pco2);
        near(.00086, r.carbon(), .01, "carbon"); balanced(feed, r, "Boudouard"); cost(146, r, "Boudouard");
        var co = feed(Map.of("CarbonMonoxide", 1.0), List.of(), 1100);
        var none = Stirred.run(MECHANISM, co, 1e5, 1000, 6000, Energy.isothermal(1100), Stirred.Start.FEED);
        print("CK1_CO carbon %.3e mol/s, CO %.9f, %d evaluations", none.carbon(), none.amounts()[i("CarbonMonoxide")], none.evaluations());
        assertEquals(0, none.carbon()); assertEquals(1, none.amounts()[i("CarbonMonoxide")], 1e-12); cost(29, none, "pure monoxide");
    }

    /** A fractional order's rate and its slope are finite at an amount of 0, linear below the floor. */
    @Test void aFractionalOrderIsLinearAtZero() {
        var out = new double[MECHANISM.steps().size()]; var tally = new Mechanism.Tally(); int partial = MECHANISM.steps().size() - 3;
        assertEquals("methane_partial_oxidation", MECHANISM.steps().get(partial).id());
        double[] n = new double[MECHANISM.species().size()]; n[i("Oxygen")] = 1;
        MECHANISM.rates(n, 0, 1500, 1e5, 1, 0, out, tally);
        assertEquals(0, out[partial]);
        double[] slope = new double[3];
        for (int k = 0; k < 3; k++) {
            n[i("Methane")] = 1e-20 * (k + 1);
            MECHANISM.rates(n, 0, 1500, 1e5, 1, 0, out, tally);
            slope[k] = out[partial] / n[i("Methane")];
            assertTrue(Double.isFinite(slope[k]) && slope[k] > 0);
        }
        assertEquals(slope[0], slope[2], 1e-9 * slope[0], "linear below the floor");
        assertEquals(4, tally.evaluations());
    }
}
