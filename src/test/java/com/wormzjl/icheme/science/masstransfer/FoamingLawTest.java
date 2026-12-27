package com.wormzjl.icheme.science.masstransfer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The foaming law against the plan's table (D10) and the points its sources give ({@code FOAMING_SOURCES.md}). */
class FoamingLawTest {
    /** Oil, solids, salts and degraded amine; F, S and the percent of flood of an absorber sized at 80 % on its design factor. */
    @Test
    void theSizedColumnOfThePlan() {
        double[][] rows = {{0, 0, 0, 0, 0, 0.90, 71}, {0, 0, 0.8, 0, 0.23, 0.81, 79}, {500, 0, 0, 0, 0.37, 0.75, 85}, {1000, 0, 0, 0, 0.54, 0.68, 94},
                {1000, 200, 0.8, 0.5, 0.76, 0.59, 108}, {3000, 0, 0, 0, 0.78, 0.59, 109}};
        for (double[] row : rows) {
            double foam = FoamingLaw.foam(row[0], row[2], row[3], row[1]), factor = FoamingLaw.systemFactor(FoamingLaw.ABSORBER, foam);
            assertEquals(row[4], foam, 0.006);
            assertEquals(row[5], factor, 0.006);
            assertEquals(row[6], 100 * 0.80 * FoamingLaw.ABSORBER_DESIGN / factor, 0.6);
        }
    }

    /** More oil than 3000 mg/kg and more solids than 200 add nothing, solids alone foam nothing, and foam takes half a column at most. */
    @Test
    void theLawsEnds() {
        assertEquals(FoamingLaw.foam(3000, 1, 1, 200), FoamingLaw.foam(1e6, 1, 1, 1e6));
        assertEquals(0, FoamingLaw.foam(0, 0, 0, 1000));
        assertEquals(FoamingLaw.LEAST, FoamingLaw.systemFactor(FoamingLaw.ABSORBER_DESIGN, 0.9));
        assertEquals(0.55, FoamingLaw.systemFactor(FoamingLaw.REGENERATOR, 1), 1e-12);
    }

    /** From a sour water stripper's clean factor to a regenerator's over the first thousandth of amine (S50); no dirt takes a sour water's further down. */
    @Test
    void aStrippersFactorFollowsItsAmine() {
        double[] amines = {0, 2.5e-4, 5e-4, 1e-3, 0.1}, clean = {0.60, 0.6875, 0.775, 0.95, 0.95}, design = {0.60, 0.6625, 0.725, 0.85, 0.85};
        for (int i = 0; i < amines.length; i++) {
            double factor = FoamingLaw.stripper(amines[i]);
            assertEquals(clean[i], factor, 1e-12);
            assertEquals(design[i], FoamingLaw.stripperDesign(factor), 1e-12);
        }
        assertEquals(FoamingLaw.REGENERATOR, FoamingLaw.stripper(1e-3));
        assertEquals(FoamingLaw.SOUR_WATER_STRIPPER, FoamingLaw.systemFactor(FoamingLaw.stripper(0), 0.8));
        assertEquals(0.55, FoamingLaw.systemFactor(0.70, 0.8), 1e-12);
    }

    @Test
    void theOilsWeight() {
        assertEquals(0, FoamingLaw.oilWeight(272.66, false), "butane");
        assertEquals(0.2, FoamingLaw.oilWeight(309.22, false), "pentane");
        assertEquals(0.2, FoamingLaw.oilWeight(424, false), "nonane");
        assertEquals(1, FoamingLaw.oilWeight(447.3, false), "decane");
        assertEquals(1, FoamingLaw.oilWeight(353.24, true), "benzene");
    }

    /** The share thrown up at five flow parameters, as the sources' note works the fit out; above flood the value there holds. */
    @Test
    void theEntrainmentOfTheSources() {
        double[] flow = {0.05, 0.1, 0.2, 0.3, 0.5};
        double[][] rows = {{40, 0.0058, 0.0038, 0.0022, 0.0016, 0.0010}, {60, 0.0197, 0.0110, 0.0048, 0.0029, 0.0014}, {80, 0.0517, 0.0258, 0.0106, 0.0056, 0.0022},
                {90, 0.0785, 0.0379, 0.0150, 0.0076, 0.0028}, {95, 0.0950, 0.0453, 0.0176, 0.0088, 0.0031}, {100, 0.1138, 0.0538, 0.0206, 0.0101, 0.0034},
                {150, 0.1138, 0.0538, 0.0206, 0.0101, 0.0034}};
        for (double[] row : rows) for (int k = 0; k < flow.length; k++) {
            assertEquals(row[k + 1], FoamingLaw.entrainedShare(row[0] / 100, flow[k]), 0.0001, row[0] + " %, " + flow[k]);
        }
    }

    /** At 80 % of flood, a flow parameter of 0.3 and twice as much liquid as gas a pad lets 0.02 % of the gas's mass through. */
    @Test
    void aPadHoldsAPlantsLossUntilNearFlood() {
        assertEquals(0.0002, 2 * FoamingLaw.carriedShare(0.80, 0.3, true), 0.00003);
        assertEquals(0.98, FoamingLaw.padHolds(0.85), 1e-12);
        assertEquals(0.49, FoamingLaw.padHolds(0.925), 1e-12);
        assertEquals(0, FoamingLaw.padHolds(1.3));
        // Without a pad, or at flood with one, what is thrown up leaves: psi of the tray's whole liquid.
        assertEquals(FoamingLaw.entrainedShare(1, 0.3), FoamingLaw.carriedShare(1, 0.3, true), 1e-15);
        assertEquals(FoamingLaw.entrainedShare(0.7, 0.3), FoamingLaw.carriedShare(0.7, 0.3, false), 1e-15);
    }

    @Test
    void theHeadStandsUpFromEightyFivePercentOfFlood() {
        assertEquals(1, FoamingLaw.liquidHead(0.5));
        assertEquals(1, FoamingLaw.liquidHead(0.85), 1e-12);
        assertEquals(1.5, FoamingLaw.liquidHead(0.925), 1e-12);
        assertEquals(2, FoamingLaw.liquidHead(1), 1e-12);
        assertEquals(3, FoamingLaw.liquidHead(2));
    }

    /** More gas never throws up less, also where the fit's halves meet, and the share stays below one at any flow parameter. */
    @Test
    void moreLoadCarriesMore() {
        for (double flow : new double[] {0, 0.01, 0.03, 0.05, 0.08, 0.1, 0.15, 0.3, 0.5, 1, 5}) {
            double thrown = 0, carried = 0;
            for (double flood = 0.2; flood < 1.6; flood += 0.01) {
                double share = FoamingLaw.entrainedShare(flood, flow), leaves = FoamingLaw.carriedShare(flood, flow, true);
                assertTrue(share >= thrown && share < 0.5 && leaves >= carried && leaves <= share, flow + " at " + flood + ": " + share + ", " + leaves);
                thrown = share;
                carried = leaves;
            }
        }
    }
}
