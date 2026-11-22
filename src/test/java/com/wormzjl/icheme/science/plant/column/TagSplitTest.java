package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.TagModel;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A running column's tags through a cycle's split (batch 2026-11-16-solute-reaction-system, WP7a; plan 5.4): by carrier for
 * bound tags, acid gases and accounts; to the bottoms for dissolved tags, on the heaviest cut where their carrier is absent
 * or is water; by carrier again where no cut of the bottoms carries them.
 */
class TagSplitTest {
    private static final com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics MODEL = FluidTestSupport.model(MaterialCatalog.bundled(), "icheme:refinery")
            .on(List.of("Nitrogen", "crude_pc02", "crude_pc05", "crude_pc11"));
    private static final TagModel AXIS = MODEL.tagModel();
    /** Carriers: nitrogen, pc02, pc05, pc11 (in the model's order), water last. */
    private static final int N2 = index("Nitrogen"), PC02 = index("crude_pc02"), PC05 = index("crude_pc05"), PC11 = index("crude_pc11"), WATER = 4;
    private static int index(String id) { int i = MODEL.components().indexOf(id); if (i < 0) throw new AssertionError(id); return i; }
    /** {@code a} on the carriers named in the order nitrogen, pc02, pc05, pc11, water. */
    private static double[] row(double n2, double pc02, double pc05, double pc11, double water) {
        var out = new double[5]; out[N2] = n2; out[PC02] = pc02; out[PC05] = pc05; out[PC11] = pc11; out[WATER] = water; return out;
    }
    private static final int DISTILLATE = 0, DRAW = 1, BOTTOMS = 2;

    private static int tag(String id) {
        for (int t = 0; t < AXIS.tagCount(); t++) if (AXIS.tags().get(t).id().equals(id)) return t;
        throw new AssertionError(id);
    }
    /** The pooled moles and the three products: the water overhead, pc05 mostly drawn, pc11 to the bottoms with some pc05. */
    private static final double[] POOLED = row(.3, 2, 3, 4, 1.5);
    private static final double[][] PRODUCTS = {row(.3, 1.9, .2, 0, 1.5), row(0, .1, 2.5, .1, 0), row(0, 0, .3, 3.9, 0)};

    private static double[][] pooled() {
        var kg = new double[AXIS.tagCount()][5];
        kg[tag("sulfur")][PC02] = .01; kg[tag("sulfur")][PC05] = .03; kg[tag("sulfur")][PC11] = .2;
        kg[tag("acid_chloride")][WATER] = 1e-4; kg[tag("acid_chloride")][PC05] = 2e-5;
        kg[tag("asphaltenes")][PC05] = .05; kg[tag("asphaltenes")][PC11] = .4;
        kg[tag("salt")][WATER] = 3e-3; kg[tag("salt")][PC11] = 1e-3;
        kg[tag("ammonium")][WATER] = 2e-4;
        kg[tag("oxygen_account")][PC02] = -.002; kg[tag("oxygen_account")][WATER] = .001;
        return kg;
    }

    @Test void eachTagClosesAndTakesItsWay() {
        var in = pooled();
        var split = TagSplit.split(AXIS, in, POOLED, PRODUCTS, BOTTOMS);
        var out = split.products();
        assertCloses(in, split, "");
        // Bound: by carrier, exact shares; the last product with moles takes the remainder.
        int s = tag("sulfur");
        assertEquals(.03 * (.2 / 3), out[DISTILLATE][s][PC05], 1e-18);
        assertEquals(.03 * (2.5 / 3), out[DRAW][s][PC05], 1e-18);
        assertEquals(.2, out[DRAW][s][PC11] + out[BOTTOMS][s][PC11], 0);
        // An acid gas on the water goes overhead with its carrier.
        assertEquals(1e-4, out[DISTILLATE][tag("acid_chloride")][WATER], 0);
        // Dissolved: all in the bottoms; on a cut the bottoms hold it stays there, on the water it goes to the heaviest cut.
        int a = tag("asphaltenes"), salt = tag("salt");
        assertEquals(.05, out[BOTTOMS][a][PC05], 0);
        assertEquals(.4, out[BOTTOMS][a][PC11], 0);
        assertEquals(0, out[DISTILLATE][a][PC05] + out[DRAW][a][PC05]);
        // Salt is re-spread (the holdup weight): the evaporated water's and pc11's, over the bottoms' cuts by mass times weight.
        double m05 = PRODUCTS[BOTTOMS][PC05] * AXIS.molarMassAt(PC05) * AXIS.holdupAt(PC05), m11 = PRODUCTS[BOTTOMS][PC11] * AXIS.molarMassAt(PC11) * AXIS.holdupAt(PC11);
        assertEquals((3e-3 + 1e-3) * (m05 / (m05 + m11)), out[BOTTOMS][salt][PC05], 1e-18, "pc05's share of the bottoms' weighted cut mass");
        assertEquals(out[BOTTOMS][salt][PC05] / m05, out[BOTTOMS][salt][PC11] / m11, 1e-12 * out[BOTTOMS][salt][PC11] / m11, "the same per kg and weight");
        assertEquals(0, out[BOTTOMS][salt][WATER]);
        // Ammonium: carried by the water alone, no cut of the bottoms carries it: it rides its carrier.
        assertEquals(2e-4, out[DISTILLATE][tag("ammonium")][WATER], 0);
        // An account keeps its sign, by carrier.
        int o = tag("oxygen_account");
        assertTrue(out[DISTILLATE][o][PC02] < 0 && out[DRAW][o][PC02] < 0);
        assertEquals(-.002, out[DISTILLATE][o][PC02] + out[DRAW][o][PC02], 1e-18);
    }

    @Test void aStayTagOnACutAbsentFromTheBottomsMovesToTheHeaviestCutPresent() {
        var in = new double[AXIS.tagCount()][5]; int a = tag("asphaltenes");
        in[a][PC02] = .01;
        var out = TagSplit.split(AXIS, in, POOLED, PRODUCTS, BOTTOMS).products();
        assertEquals(.01, out[BOTTOMS][a][PC11], 0);
        assertEquals(0, out[DISTILLATE][a][PC02]);
    }

    @Test void withoutABottomsEveryTagGoesByCarrier() {
        var in = pooled();
        var split = TagSplit.split(AXIS, in, POOLED, PRODUCTS, -1);
        int a = tag("asphaltenes"), salt = tag("salt");
        assertEquals(.05 * (.2 / 3), split.products()[DISTILLATE][a][PC05], 1e-18);
        assertEquals(3e-3, split.products()[DISTILLATE][salt][WATER], 0, "salt rides the water overhead");
        assertCloses(in, split, "no bottoms: ");
    }

    @Test void aPassingCycleGivesEverythingToTheBottoms() {
        var in = pooled();
        var passing = new double[][]{new double[5], new double[5], POOLED.clone()};
        var out = TagSplit.split(AXIS, in, POOLED, passing, BOTTOMS).products();
        for (int t = 0; t < in.length; t++) for (int c = 0; c < 5; c++) {
            assertEquals(0, out[DISTILLATE][t][c]); assertEquals(0, out[DRAW][t][c]);
        }
        assertEquals(.4 + .05, out[BOTTOMS][tag("asphaltenes")][PC11] + out[BOTTOMS][tag("asphaltenes")][PC05], 0);
    }

    @Test void anAmountOnACarrierTakenWithoutMolesGoesToTheBottomsOrStays() {
        var in = new double[AXIS.tagCount()][5]; int s = tag("sulfur"), n = tag("nitrogen");
        in[s][N2] = 1e-3;
        var pooled = POOLED.clone(); pooled[N2] = 0;
        var products = new double[][]{PRODUCTS[0].clone(), PRODUCTS[1], PRODUCTS[2]}; products[0][N2] = 0;
        var split = TagSplit.split(AXIS, in, pooled, products, BOTTOMS);
        assertEquals(1e-3, split.products()[BOTTOMS][s][PC11], 0, "to the bottoms' heaviest cut, which carries sulfur");
        var none = TagSplit.split(AXIS, in, pooled, products, -1);
        assertEquals(1e-3, none.kept()[s][N2], 0, "no bottoms: it stays at the inlet");
        assertEquals(0, none.kept()[n][N2]);
    }

    /**
     * The re-spread with the holdup weight (CONTENTS_DISPLAY_REVIEW.md): a bottoms that holds a trace of a light cut (1e-9 of
     * its moles) gives every one of its cuts its salt per kg in the ratio of their holdup weights, the water's salt joining the
     * pool, and the salt's total is the pooled amount to the bit; asphaltenes, dissolved but spread by the profile, keep
     * today's rule: whole on the trace cut.
     */
    @Test void aHoldupTagStandsByItsWeightsOnTheBottomsCutsWhateverTheirTrace() {
        var in = new double[AXIS.tagCount()][5];
        int salt = tag("salt"), a = tag("asphaltenes");
        in[salt][PC02] = 5e-4; in[salt][PC05] = 1e-3; in[salt][PC11] = 2e-3; in[salt][WATER] = 3e-3;
        in[a][PC02] = .01;
        var products = new double[][]{row(.3, 2 - 2e-9, 2.7, 0, 1.5), row(0, 0, 0, .1, 0), row(0, 2e-9, .3, 3.9, 0)};
        var split = TagSplit.split(AXIS, in, POOLED, products, BOTTOMS);
        var out = split.products();
        double pooled = 0, total = 0;
        for (int c = 0; c < 5; c++) pooled += in[salt][c];
        for (int c = 0; c < 5; c++) total += out[BOTTOMS][salt][c];
        assertEquals(pooled, total, 0, "the salt's total is what was pooled, to the bit");
        for (int k = 0; k < 2; k++) for (int c = 0; c < 5; c++) assertEquals(0, out[k][salt][c], "a dissolved tag in the bottoms alone");
        assertEquals(0, out[BOTTOMS][salt][WATER], "the water's salt joins the pool");
        double perKg = out[BOTTOMS][salt][PC11] / (products[BOTTOMS][PC11] * AXIS.molarMassAt(PC11) * AXIS.holdupAt(PC11));
        for (int c : new int[]{PC02, PC05})
            assertEquals(perKg, out[BOTTOMS][salt][c] / (products[BOTTOMS][c] * AXIS.molarMassAt(c) * AXIS.holdupAt(c)), 1e-12 * perKg, "the same salt per kg and weight on " + c);
        double cutMass = 0;
        for (int c : new int[]{PC02, PC05, PC11}) cutMass += products[BOTTOMS][c] * AXIS.molarMassAt(c) * AXIS.holdupAt(c);
        assertEquals(pooled / cutMass, perKg, 1e-12 * perKg, "the pooled salt over the bottoms' weighted cut mass");
        assertTrue(AXIS.holdupAt(PC02) < AXIS.holdupAt(PC05) && AXIS.holdupAt(PC05) < AXIS.holdupAt(PC11) && AXIS.holdupAt(PC11) < 1, "the bundled weights rise");
        assertEquals(.01, out[BOTTOMS][a][PC02], 0, "a dissolved tag spread by the profile stays whole on its cut");
        assertCloses(in, split, "even: ");
    }

    /**
     * Each tag over the products and what was kept equals what was pooled, per tag summed over the carriers (a dissolved amount
     * changes carrier): to the rounding of one sum of a few terms.
     */
    private static void assertCloses(double[][] in, TagSplit.Result split, String what) {
        for (int t = 0; t < in.length; t++) {
            double pooled = 0, out = 0;
            for (int c = 0; c < in[t].length; c++) { pooled += in[t][c]; out += split.kept()[t][c]; for (var p : split.products()) out += p[t][c]; }
            assertEquals(pooled, out, 1e-15 * Math.max(1e-300, Math.abs(pooled)), what + "tag " + AXIS.tags().get(t).id() + " closes");
        }
    }
}
