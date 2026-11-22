package com.wormzjl.icheme.science.solute;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/**
 * {@link ContentProfile} (batch 2026-11-16-solute-reaction-system, WP1, plan 5.1 and 5.6): the fit to a whole-crude target,
 * its caps, the heaviest-cut rule and the blending property the design rests on (D2). Pure: no catalog.
 */
class ContentProfileTest {
    /** A crude on six compounds: a light end (no cut), four cuts and the water. Shares sum to 1. */
    private static final double[] W = {.1, .2, .3, .25, .15, 0};
    /** A profile rising with the cut; the light end and the water carry nothing. */
    private static final double[] P = {0, .001, .004, .01, .03, 0};
    private static final double CAP = .05;

    private static double[] row(double[] p, double f, double cap) {
        var out = new double[p.length];
        for (int c = 0; c < p.length; c++) out[c] = Math.min(cap, f * p[c]);
        return out;
    }
    private static void relative(double expected, double actual, double bound, String message) {
        assertEquals(expected, actual, bound * Math.abs(expected), message);
    }

    /** Case 1: a target inside the reach is met, and nothing caps. */
    @Test void aTargetInsideTheReachIsMet() {
        double target = .006;
        var fit = ContentProfile.fit(P, W, target, CAP);
        assertFalse(fit.capped());
        relative(target, ContentProfile.whole(row(P, fit.factor(), CAP), W), 1e-12, "whole");
        relative(target, fit.reached(), 1e-12, "reached");
        // Below every break point: the contents are f times the profile.
        for (int c = 0; c < P.length; c++) assertTrue(fit.factor() * P[c] <= CAP);
        var contents = ContentProfile.contents(new double[][]{P}, new double[]{fit.factor()}, new double[]{CAP});
        assertArrayEquals(row(P, fit.factor(), CAP), contents[0]);
    }

    /** Case 2: a target above the reach caps every cut that carries the tag. */
    @Test void aTargetAboveTheReachCapsEveryCut() {
        double gmax = CAP * (.2 + .3 + .25 + .15);
        var fit = ContentProfile.fit(P, W, .2, CAP);
        assertTrue(fit.capped());
        assertEquals(gmax, fit.reached(), 1e-15);
        assertEquals(CAP / .001, fit.factor(), "the largest break point");
        var contents = row(P, fit.factor(), CAP);
        for (int c = 0; c < P.length; c++) assertEquals(P[c] > 0 ? CAP : 0, contents[c], 1e-15, "compound " + c);
        assertTrue(ContentProfile.fit(P, W, gmax, CAP).capped(), "the reach itself is capped");
    }

    /** Case 3: a target that caps exactly one cut; the open cuts carry f times their profile and the whole meets the target. */
    @Test void aTargetThatCapsOneCutMeetsTheTargetOnTheOthers() {
        // Break points cap / p: 50, 12.5, 5, 1.667. Between 1.667 and 5 only the last cut caps.
        double f = 3, target = .15 * CAP + f * (.2 * .001 + .3 * .004 + .25 * .01);
        var fit = ContentProfile.fit(P, W, target, CAP);
        assertFalse(fit.capped());
        relative(f, fit.factor(), 1e-12, "factor");
        var contents = row(P, fit.factor(), CAP);
        assertEquals(CAP, contents[4], "the heaviest cut caps");
        for (int c = 1; c < 4; c++) assertEquals(fit.factor() * P[c], contents[c], "open cut " + c);
        relative(target, ContentProfile.whole(contents, W), 1e-12, "whole");
        relative(target, fit.reached(), 1e-12, "reached");
    }

    private static final double[] ONES = {1, 1, 1, 1, 1, 1};

    /**
     * Case 4: a holdup tag with every weight 1 stands at target / W on every cut with a share, W their summed share, to the
     * bit (the even row before the holdup weight); capped at the cap; none without a cut.
     */
    @Test void aHoldupTagOfEqualWeightsStandsAtOneContentOnEveryCut() {
        boolean[] cuts = {false, true, true, true, true, false};
        double[] w = {.025, .2, .3, .275, .2, 0};
        var even = ContentProfile.holdup(w, cuts, ONES, 75.83e-6, CAP);
        double content = 75.83e-6 / (.2 + .3 + .275 + .2);
        assertArrayEquals(new double[]{0, content, content, content, content, 0}, even.row());
        assertFalse(even.capped());
        relative(75.83e-6, ContentProfile.whole(even.row(), w), 1e-15, "whole");
        // A cut with no share carries none; the light end and the water never do.
        var gap = ContentProfile.holdup(new double[]{.1, .5, 0, .4, 0, 0}, cuts, ONES, 1e-4, CAP);
        assertArrayEquals(new double[]{0, 1e-4 / .9, 0, 1e-4 / .9, 0, 0}, gap.row());
        // A huge target: every cut at the cap, the whole below the target.
        var capped = ContentProfile.holdup(w, cuts, ONES, 1, CAP);
        assertTrue(capped.capped());
        assertArrayEquals(new double[]{0, CAP, CAP, CAP, CAP, 0}, capped.row());
        // No target, or no cut that holds a share.
        assertArrayEquals(new double[6], ContentProfile.holdup(w, cuts, ONES, 0, CAP).row());
        assertFalse(ContentProfile.holdup(w, cuts, ONES, 0, CAP).capped());
        var none = ContentProfile.holdup(new double[]{.9, 0, 0, 0, 0, .1}, cuts, ONES, 1e-4, CAP);
        assertArrayEquals(new double[6], none.row());
        assertTrue(none.capped());
    }

    /**
     * Case 4b (the holdup weight): unequal weights give contents in the weights' ratio, the whole the target; a carrier with
     * no share or no cut ignores its weight; the cap cuts a heavy cut alone and the whole falls below the target.
     */
    @Test void aHoldupTagStandsInTheRatioOfItsWeights() {
        boolean[] cuts = {false, true, true, true, true, false};
        double[] w = {.025, .2, .3, .275, .2, 0};
        double[] h = {7, .02, .1, .4, 1, 9};
        var row = ContentProfile.holdup(w, cuts, h, 75.83e-6, CAP);
        assertFalse(row.capped());
        double per = row.row()[4] / h[4];
        for (int c = 1; c < 5; c++) relative(per, row.row()[c] / h[c], 1e-15, "cut " + c + " per weight");
        assertEquals(0, row.row()[0]); assertEquals(0, row.row()[5]);
        relative(75.83e-6, ContentProfile.whole(row.row(), w), 1e-15, "whole");
        relative(75.83e-6 / (.2 * .02 + .3 * .1 + .275 * .4 + .2 * 1), per, 1e-15, "target over the weighted share");
        // A target the heaviest cut cannot hold: it caps, the lighter cuts keep their share, the whole falls short.
        double asked = CAP * (.2 * .02 + .3 * .1 + .275 * .4 + .2) * 1.5;
        var capped = ContentProfile.holdup(w, cuts, h, asked, CAP);
        assertTrue(capped.capped());
        assertEquals(CAP, capped.row()[4]);
        relative(1.5 * CAP * .4, capped.row()[3], 1e-15, "cut 3 below the cap, its own share");
        assertTrue(ContentProfile.whole(capped.row(), w) < asked);
        assertThrows(IllegalArgumentException.class, () -> ContentProfile.holdup(w, cuts, new double[]{1, 1, 0, 1, 1, 1}, 1e-4, CAP));
        assertThrows(IllegalArgumentException.class, () -> ContentProfile.holdup(w, cuts, new double[5], 1e-4, CAP));
    }

    /** Case 5: two crudes blend by mass; per compound the amounts add, and the blend's whole value is the mass-weighted mean. */
    @Test void blendsAddAmountsAndAverageTheWholeByMass() {
        double[] wa = {.1, .2, .3, .25, .15, 0}, wb = {.05, .05, .1, .3, .3, .2};
        double[] ca = row(P, 1.7, CAP), cb = row(P, 4.2, CAP);
        for (double m : new double[]{0, .25, .5, .9, 1}) {
            var w = new double[wa.length];var c = new double[wa.length];
            for (int i = 0; i < w.length; i++) {
                w[i] = m * wa[i] + (1 - m) * wb[i];
                c[i] = w[i] > 0 ? (m * wa[i] * ca[i] + (1 - m) * wb[i] * cb[i]) / w[i] : 0;
            }
            double expected = m * ContentProfile.whole(ca, wa) + (1 - m) * ContentProfile.whole(cb, wb);
            relative(expected, ContentProfile.whole(c, w), 1e-12, "mass ratio " + m);
        }
    }

    /** Case 6: zeros give zeros; NaN, a negative share and a negative profile value are refused. */
    @Test void zerosGiveZerosAndInvalidInputsAreRefused() {
        var zero = ContentProfile.contents(new double[][]{P}, new double[]{0}, new double[]{CAP});
        assertArrayEquals(new double[P.length], zero[0]);
        var none = ContentProfile.fit(P, W, 0, CAP);
        assertEquals(0, none.factor());assertEquals(0, none.reached());assertFalse(none.capped());
        var flat = ContentProfile.fit(new double[P.length], W, .01, CAP);
        assertEquals(0, flat.factor());assertEquals(0, flat.reached());assertTrue(flat.capped());
        assertFalse(ContentProfile.fit(new double[P.length], W, 0, CAP).capped());
        assertEquals(0, ContentProfile.whole(new double[P.length], W));
        double[] badShare = W.clone(); badShare[1] = -.01;
        double[] badProfile = P.clone(); badProfile[2] = -1e-9;
        double[] nanProfile = P.clone(); nanProfile[3] = Double.NaN;
        assertThrows(IllegalArgumentException.class, () -> ContentProfile.fit(P, W, Double.NaN, CAP));
        assertThrows(IllegalArgumentException.class, () -> ContentProfile.fit(nanProfile, W, .01, CAP));
        assertThrows(IllegalArgumentException.class, () -> ContentProfile.fit(P, badShare, .01, CAP));
        assertThrows(IllegalArgumentException.class, () -> ContentProfile.fit(badProfile, W, .01, CAP));
        assertThrows(IllegalArgumentException.class, () -> ContentProfile.fit(P, W, .01, 0));
        assertThrows(IllegalArgumentException.class, () -> ContentProfile.contents(new double[][]{badProfile}, new double[]{1}, new double[]{CAP}));
        assertThrows(IllegalArgumentException.class, () -> ContentProfile.contents(new double[][]{P}, new double[]{Double.NaN}, new double[]{CAP}));
        var ones = new double[W.length];
        java.util.Arrays.fill(ones, 1);
        assertThrows(IllegalArgumentException.class, () -> ContentProfile.holdup(badShare, new boolean[W.length], ones, .01, CAP));
        assertThrows(IllegalArgumentException.class, () -> ContentProfile.holdup(W, new boolean[W.length], ones, Double.NaN, CAP));
        assertThrows(IllegalArgumentException.class, () -> ContentProfile.holdup(W, new boolean[W.length], ones, .01, 0));
    }

    // ---------------- the sum groups' bound (WP3b) ----------------

    /** Four tags on three carriers: two in group "a", one in group "b", one in none. */
    private static final String[] GROUPS = {"a", null, "a", "b"};
    private static final double M = .9;
    private static final double[] MAXIMA = {M, 0, M, .5};

    @Test void underTheBoundEveryBitIsKept() {
        double[][] contents = {{.3, .1, 0}, {.7, .9, .2}, {.5, .2, .1}, {.2, .3, .4}};
        var bounded = ContentProfile.bounded(contents, GROUPS, MAXIMA);
        for (int t = 0; t < contents.length; t++) {
            assertArrayEquals(contents[t], bounded.contents()[t], "tag " + t);
            assertFalse(bounded.cut()[t], "tag " + t);
        }
        assertNotSame(contents[0], bounded.contents()[0], "a new array");
    }

    @Test void overTheBoundTheGroupSumsToItsMaximumAndKeepsItsRatio() {
        double[][] contents = {{.6, .1, .55}, {.7, .9, .2}, {.5, .2, .45}, {.2, .3, .4}};
        var bounded = ContentProfile.bounded(contents, GROUPS, MAXIMA);
        var out = bounded.contents();
        for (int c : new int[]{0, 2}) {
            relative(M, out[0][c] + out[2][c], 1e-15, "carrier " + c + ": the sum is the maximum");
            relative(contents[0][c] / contents[2][c], out[0][c] / out[2][c], 1e-15, "carrier " + c + ": the ratio is kept");
        }
        assertEquals(contents[0][1], out[0][1], "a carrier under the bound keeps its bits");
        assertEquals(contents[2][1], out[2][1]);
        assertTrue(bounded.cut()[0] && bounded.cut()[2]);
        assertArrayEquals(contents[1], out[1], "a tag in no group is untouched, though it is above any maximum");
        assertFalse(bounded.cut()[1]);
        assertArrayEquals(contents[3], out[3], "group b alone is under its own maximum");
        assertFalse(bounded.cut()[3]);
        assertArrayEquals(new double[]{.6, .1, .55}, contents[0], "the input is not changed");
    }

    @Test void twoGroupsAreIndependent() {
        double[][] contents = {{.1, .1}, {0, 0}, {.1, .1}, {.6, .2}};
        var bounded = ContentProfile.bounded(contents, GROUPS, MAXIMA);
        assertArrayEquals(contents[0], bounded.contents()[0], "group a is under its maximum");
        assertArrayEquals(contents[2], bounded.contents()[2]);
        assertEquals(.5, bounded.contents()[3][0], 1e-15, "group b, a single member, is cut to its own maximum");
        assertEquals(.2, bounded.contents()[3][1]);
        assertTrue(bounded.cut()[3]);
        assertFalse(bounded.cut()[0] || bounded.cut()[2]);
    }

    @Test void anInvalidGroupIsRefused() {
        double[][] contents = {{.1}, {.1}, {.1}, {.1}};
        assertThrows(IllegalArgumentException.class, () -> ContentProfile.bounded(contents, GROUPS, new double[]{M, 0, .8, .5}), "different maxima in one group");
        assertThrows(IllegalArgumentException.class, () -> ContentProfile.bounded(contents, GROUPS, new double[]{0, 0, 0, .5}), "a maximum of 0");
        assertThrows(IllegalArgumentException.class, () -> ContentProfile.bounded(contents, new String[3], MAXIMA), "unequal lengths");
    }
}
