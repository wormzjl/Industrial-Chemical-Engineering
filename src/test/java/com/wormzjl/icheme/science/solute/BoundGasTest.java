package com.wormzjl.icheme.science.solute;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** The split of an aqueous amine's acid gases into bound compounds and molecular gas. */
class BoundGasTest {
    /** Each amine with its molar mass, g/mol. */
    private static final Map<String, Double> AMINES = Map.of("Monoethanolamine", 61.083, "Diethanolamine", 105.136, "Methyldiethanolamine", 119.163);
    private static final double WATER = 18.0153, CARBON_DIOXIDE = 44.0095, HYDROGEN_SULFIDE = 34.0809;

    /** 3,000 liquids a law: 2 to 55 % of amine, loadings to 1.4, 20 to 130 °C, some with a strong acid's salt. */
    @Test
    void aminesGasesAndMassClose() {
        Random random = new Random(20261225);
        BoundGas.State state = new BoundGas.State();
        for (var entry : AMINES.entrySet()) {
            AmineLaw.Amine amine = BoundGas.amine(entry.getKey());
            for (int k = 0; k < 3000; k++) {
                double water = Math.pow(10, 4 * random.nextDouble() - 2), mass = 0.02 + 0.53 * random.nextDouble();
                double moles = water * WATER * mass / (1 - mass) / entry.getValue();
                double carbon = k % 5 == 0 ? 0 : moles * 0.7 * random.nextDouble(), sulfur = k % 7 == 0 ? 0 : moles * 0.7 * random.nextDouble();
                double anion = k % 3 == 0 ? 0.1 * moles * random.nextDouble() : 0;
                BoundGas.split(amine, 293.15 + 110 * random.nextDouble(), water, moles, carbon, sulfur, anion, state);
                String at = entry.getKey() + " liquid " + k;
                assertTrue(state.settled(), at);
                assertFalse(state.littleWater(), at);
                assertEquals(carbon, state.boundCarbonDioxide() + state.molecularCarbonDioxide(), 1e-12 * carbon, at);
                assertEquals(sulfur, state.boundHydrogenSulfide() + state.molecularHydrogenSulfide(), 1e-12 * sulfur, at);
                assertEquals(moles, state.freeAmine() + state.boundCarbonDioxide() + state.boundHydrogenSulfide(), 1e-12 * moles, at);
                // The bound compounds weigh their parts, so a closed count closes the mass.
                double before = moles * entry.getValue() + carbon * CARBON_DIOXIDE + sulfur * HYDROGEN_SULFIDE;
                double after = state.freeAmine() * entry.getValue() + state.boundCarbonDioxide() * (entry.getValue() + CARBON_DIOXIDE)
                        + state.boundHydrogenSulfide() * (entry.getValue() + HYDROGEN_SULFIDE)
                        + state.molecularCarbonDioxide() * CARBON_DIOXIDE + state.molecularHydrogenSulfide() * HYDROGEN_SULFIDE;
                assertEquals(before, after, 1e-12 * before, at);
                for (double part : new double[]{state.freeAmine(), state.boundCarbonDioxide(), state.boundHydrogenSulfide(),
                        state.molecularCarbonDioxide(), state.molecularHydrogenSulfide()}) assertTrue(part >= 0, at);
                assertEquals(carbon == 0, state.carbonDioxidePascal() == 0, at);
                assertEquals(sulfur == 0, state.hydrogenSulfidePascal() == 0, at);
            }
        }
    }

    /** Twice as much gas as amine: the amine binds no more than itself, and the rest is molecular. */
    @Test
    void aLoadingAboveOneLeavesTheExcessMolecular() {
        for (String id : AMINES.keySet()) {
            BoundGas.State state = BoundGas.split(BoundGas.amine(id), 313.15, 100, 5, 6, 4, 0);
            assertTrue(state.settled(), id);
            double bound = state.boundCarbonDioxide() + state.boundHydrogenSulfide();
            assertTrue(bound <= 5 && bound > 4.5, id + " binds " + bound);
            assertEquals(10 - bound, state.molecularCarbonDioxide() + state.molecularHydrogenSulfide(), 1e-11, id);
        }
    }

    /** Nothing in, nothing out; and a gas in water without amine is molecular though it ionises. */
    @Test
    void zeroAmountsStayZero() {
        for (String id : AMINES.keySet()) {
            AmineLaw.Amine amine = BoundGas.amine(id);
            for (double water : new double[]{0, 100}) {
                BoundGas.State state = BoundGas.split(amine, 313.15, water, 0, 0, 0, 0);
                assertTrue(state.settled(), id);
                for (double part : new double[]{state.freeAmine(), state.boundCarbonDioxide(), state.boundHydrogenSulfide(), state.molecularCarbonDioxide(),
                        state.molecularHydrogenSulfide(), state.carbonDioxidePascal(), state.hydrogenSulfidePascal()}) assertEquals(0.0, part, id);
            }
            BoundGas.State lean = BoundGas.split(amine, 313.15, 100, 5, 0, 0, 0);
            assertEquals(5, lean.freeAmine(), 5e-12, id);

            BoundGas.State gas = BoundGas.split(amine, 313.15, 100, 0, 0.01, 0.02, 0);
            assertEquals(0.0, gas.freeAmine(), id);
            assertEquals(0.01, gas.molecularCarbonDioxide(), 1e-12, id);
            assertEquals(0.02, gas.molecularHydrogenSulfide(), 1e-12, id);
            assertEquals(0.0, gas.boundCarbonDioxide(), id);
            assertEquals(0.0, gas.boundHydrogenSulfide(), id);
        }
    }

    /** A gas far below what the law reads keeps Henry's proportion: a millionth of the gas, a millionth of the fugacity. */
    @Test
    void aTraceKeepsItsProportion() {
        BoundGas.State more = BoundGas.split(AmineLaw.MDEA, 313.15, 100, 10, 0, 1e-11, 0), less = BoundGas.split(AmineLaw.MDEA, 313.15, 100, 10, 0, 1e-17, 0);
        assertEquals(1e-6, less.hydrogenSulfidePascal() / more.hydrogenSulfidePascal(), 1e-12);
        assertEquals(1e-6, less.boundHydrogenSulfide() / more.boundHydrogenSulfide(), 1e-12);
    }

    /** One result whatever the unit of amount, the state's past and the route; an amine without water is flagged. */
    @Test
    void theStateHoldsNoPastAndTheDryLiquidIsFlagged() {
        BoundGas.State used = BoundGas.split(AmineLaw.MEA, 390, 1, 0.3, 0.2, 0.1, 0.01), fresh = BoundGas.split(AmineLaw.DEA, 313.15, 100, 8, 2, 1, 0);
        BoundGas.split(AmineLaw.DEA, 313.15, 100, 8, 2, 1, 0, used);
        assertEquals(fresh.boundCarbonDioxide(), used.boundCarbonDioxide());
        assertEquals(fresh.freeAmine(), used.freeAmine());
        assertEquals(fresh.hydrogenSulfidePascal(), used.hydrogenSulfidePascal());
        BoundGas.splitWithTraces(AmineLaw.DEA, 313.15, 100, 8, 2, 1, 0, BoundGas.MINIMUM_WATER_FRACTION * 111, used);
        assertEquals(fresh.boundHydrogenSulfide(), used.boundHydrogenSulfide());
        assertTrue(BoundGas.split(AmineLaw.DEA, 313.15, 0, 8, 0, 0, 0).littleWater());
    }

    @Test
    void refusesOtherCompoundsAndNegativeAmounts() {
        assertSame(AmineLaw.MEA, BoundGas.amine("Monoethanolamine"));
        assertSame(AmineLaw.DEA, BoundGas.amine("Diethanolamine"));
        assertSame(AmineLaw.MDEA, BoundGas.amine("Methyldiethanolamine"));
        assertNull(BoundGas.amine("Water"));
        assertThrows(IllegalArgumentException.class, () -> BoundGas.split(AmineLaw.MEA, 313.15, 100, 5, -1e-9, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> BoundGas.split(AmineLaw.MEA, 313.15, 100, Double.NaN, 0, 0, 0));
    }
}
