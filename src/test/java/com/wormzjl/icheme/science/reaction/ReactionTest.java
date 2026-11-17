package com.wormzjl.icheme.science.reaction;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * The rate laws of the transformation records (batch 2026-11-16-solute-reaction-system, WP4a): the plan's tables (8.2, 8.4,
 * 8.5), the limit share, the passage, the Simpson mean, the records' tag order and the plan's checks.
 */
class ReactionTest {
    private static final double C = 273.15;
    /** Hydrolysis, k = 180 exp(-5190 / T), in the record's form with reference 613.15 K. */
    private static final Reaction.FirstOrder HYDROLYSIS = new Reaction.FirstOrder(180 * Math.exp(-5190 / 613.15), 613.15, 5190, Optional.empty());
    /** Bulk coking, k = 3e-5 exp(-25258 (1/T - 1/673.15)). */
    private static final Reaction.FirstOrder COKING = new Reaction.FirstOrder(3e-5, 673.15, 25258, Optional.of(new Reaction.Limit("resins", .4)));
    private static final Reaction.ThresholdDeposit SURFACE = new Reaction.ThresholdDeposit(.0575, -.66, -.33, 4811, 1.59e-10);

    /** Half a unit of the table's last digit. */
    private static void table(double expected, double actual, String what) {
        double unit = Math.pow(10, Math.floor(Math.log10(Math.abs(expected))) - 1);
        assertEquals(expected, actual, unit / 2 + 1e-15, what);
    }

    @Test void hydrolysisMeetsThePlansTable() {
        for (double[] row : new double[][]{{120, 3.3e-4}, {200, 3.1e-3}, {270, 1.3e-2}, {340, 3.8e-2}})
            table(row[1], HYDROLYSIS.k(row[0] + C), "k at " + row[0] + " C");
        for (double celsius : new double[]{120, 200, 340, 400}) {
            double t = celsius + C;
            assertEquals(180 * Math.exp(-5190 / t), HYDROLYSIS.k(t), 1e-14 * HYDROLYSIS.k(t), "the record's form is 180 exp(-5190 / T)");
        }
        double k = HYDROLYSIS.k(340 + C);
        assertEquals(.90, Reaction.passage(k, 60), .005, "90 % in 60 s at 340 C");
        assertEquals(.26, Reaction.passage(k, 8), .005, "26 % in 8 s at 340 C");
        // D-r1: a closed vessel in three intervals of 20 s keeps (1 + k 20)^-3: 82 %.
        assertEquals(.82, 1 - Math.pow(1 + k * 20, -3), .005);
    }

    @Test void bulkCokingMeetsThePlansTable() {
        assertEquals(3e-5, COKING.k(400 + C), 1e-20);
        assertEquals(.10, Reaction.passage(COKING.k(400 + C), 3600), .005, "10 % an hour at 400 C");
        assertEquals(.019, Reaction.passage(COKING.k(370 + C), 3600), .0005, "1.9 % an hour at 370 C");
        assertEquals(.003, Reaction.passage(COKING.k(340 + C), 3600), .0005, "0.3 % an hour at 340 C");
        // The plan's table gives 42 % at 430 C; its own k gives 41.5 % (k 1.49e-4 1/s).
        assertEquals(.415, Reaction.passage(COKING.k(430 + C), 3600), .0005, "41.5 % an hour at 430 C");
    }

    @Test void theLimitShareIsTheUsedTagsShareAboveTheLimit() {
        assertEquals(.2, Reaction.limitShare(.1, .2, .4), 1e-15, "0.1 asphaltenes over 0.4 x 0.2 resins: 0.02 of 0.1");
        assertEquals(0, Reaction.limitShare(.05, .2, .4), "below the limit nothing");
        assertEquals(0, Reaction.limitShare(0, .2, .4), "no used tag, no share");
        assertEquals(1, Reaction.limitShare(.1, 0, .4), "no resins: all of it");
    }

    @Test void aPassageConvertsOneMinusExpAndTakesTheSimpsonMean() {
        assertEquals(0, Reaction.passage(0, 10));
        assertEquals(1 - Math.exp(-.3), Reaction.passage(.03, 10), 1e-16);
        double in = 500, mid = 560, out = 600;
        assertEquals((HYDROLYSIS.k(in) + 4 * HYDROLYSIS.k(mid) + HYDROLYSIS.k(out)) / 6, HYDROLYSIS.k(in, mid, out), 1e-18);
        assertThrows(IllegalArgumentException.class, () -> Reaction.passage(-1, 1));
    }

    /**
     * The benchmark oil (plan 8.4): Re 17 100 and 7.2 Pa at 2 m/s, Pr 10, p 1. At another speed v, Re = 17 100 v / 2 and
     * tau_w = 7.2 (v / 2)^1.75 Pa (Blasius: a friction factor in Re^-0.25 makes the shear go as v^1.75), which is the scaling
     * that gives the plan's table.
     */
    private static double reynolds(double v) { return 17100 * v / 2; }
    private static double shear(double v) { return 7.2 * Math.pow(v / 2, 1.75); }
    private static double hours(double v, double celsius) { return .0009 / SURFACE.rate(1, reynolds(v), 10, celsius + C, shear(v)) / 3600; }

    @Test void surfaceCokingMeetsThePlansBenchmark() {
        assertEquals(0, SURFACE.rate(1, reynolds(3), 10, 229 + C, shear(3)), "no deposit at 3 m/s below 230 C");
        assertTrue(SURFACE.rate(1, reynolds(3), 10, 231 + C, shear(3)) > 0, "a deposit at 3 m/s above 230 C");
        table(8.3, hours(1, 350), "0.0009 m2K/W at 350 C and 1 m/s");
        table(14, hours(2, 350), "at 350 C and 2 m/s");
        table(4.7, hours(1, 400), "at 400 C and 1 m/s");
        table(38, hours(1, 250), "at 250 C and 1 m/s");
        double f = SURFACE.formation(1, reynolds(2), 10, 350 + C);
        assertEquals(.0575 * Math.pow(8550 * 2, -.66) * Math.pow(10, -.33) * Math.exp(-4811 / (350 + C)), f, 1e-12 * f, "the formation term alone");
        assertEquals(2 * SURFACE.rate(1, reynolds(1), 10, 350 + C, shear(1)), SURFACE.rate(2, reynolds(1), 10, 350 + C, shear(1)), 1e-20, "p scales the bracket");
    }

    private static Reaction record(String id, String used, String made, Reaction.Law law) {
        return new Reaction(id, id + "-r1", "test", List.of(new Reaction.Use(used, 1)), made == null ? List.of() : List.of(new Reaction.Make(made, 1, Reaction.Placement.SAME)),
                law, new Reaction.Window(0, true, false, false), EnumSet.of(Reaction.Site.VESSEL));
    }

    @Test void theRecordsOrderTheTagsAndACycleIsRefused() {
        var hydrolysis = record("h", "b", "a", HYDROLYSIS);
        var caustic = new Reaction("c", "c-r1", "test", List.of(new Reaction.Use("a", 1), new Reaction.Use("d", 1.128)), List.of(new Reaction.Make("s", 1, Reaction.Placement.SAME)),
                new Reaction.Transfer(true), new Reaction.Window(0, false, true, false), EnumSet.of(Reaction.Site.VESSEL));
        int[] order = Reaction.order(List.of(caustic, hydrolysis), List.of("a", "b", "d", "s"));
        var position = new int[4];
        for (int k = 0; k < 4; k++) position[order[k]] = k;
        assertTrue(position[1] < position[0] && position[0] < position[3] && position[2] < position[3], Arrays.toString(order));
        var failure = assertThrows(IllegalArgumentException.class, () -> Reaction.order(List.of(record("x", "a", "b", HYDROLYSIS), record("y", "b", "a", HYDROLYSIS)), List.of("a", "b")));
        assertTrue(failure.getMessage().contains("cycle"), failure.getMessage());
        assertThrows(IllegalArgumentException.class, () -> Reaction.order(List.of(hydrolysis), List.of("a")), "an unknown tag");
        assertThrows(IllegalArgumentException.class, () -> record("z", "a", "a", HYDROLYSIS), "a tag both used and made");
        assertThrows(IllegalArgumentException.class, () -> new Reaction("t", "t-r1", "test", List.of(new Reaction.Use("a", 1)), List.of(), new Reaction.Transfer(true),
                new Reaction.Window(0, true, false, false), EnumSet.of(Reaction.Site.VESSEL)), "a transfer uses two tags");
        assertThrows(IllegalArgumentException.class, () -> new Reaction.Use("a", 0));
        assertThrows(IllegalArgumentException.class, () -> new Reaction.Transfer(false));
    }

    @Test void aPlanRefusesWhatThePassCannotApply() {
        var first = record("h", "b", "a", HYDROLYSIS);
        var transfer = new Reaction("c", "c-r1", "test", List.of(new Reaction.Use("a", 1), new Reaction.Use("d", 1)), List.of(), new Reaction.Transfer(true),
                new Reaction.Window(0, false, true, false), EnumSet.of(Reaction.Site.VESSEL));
        var records = List.of(first, transfer);
        assertSame(TagPlan.EMPTY, TagPlan.of(records, Map.of(), Map.of(5L, List.of()), Map.of()), "no entry: the empty plan");
        assertTrue(TagPlan.EMPTY.empty());
        var plan = TagPlan.of(records, Map.of(1L, List.of(new TagPlan.Term(0, .01))), Map.of(2L, List.of(new TagPlan.Term(0, .5))), Map.of(1L, List.of(1)));
        assertFalse(plan.empty()); assertEquals(.01, plan.node(1).getFirst().coefficient()); assertEquals(List.of(), plan.node(9));
        assertThrows(IllegalArgumentException.class, () -> TagPlan.of(records, Map.of(1L, List.of(new TagPlan.Term(1, .01))), Map.of(), Map.of()), "a transfer as a loss");
        assertThrows(IllegalArgumentException.class, () -> TagPlan.of(records, Map.of(1L, List.of(new TagPlan.Term(0, -1))), Map.of(), Map.of()), "a negative k");
        assertThrows(IllegalArgumentException.class, () -> TagPlan.of(records, Map.of(), Map.of(1L, List.of(new TagPlan.Term(0, 1.5))), Map.of()), "X above 1");
        assertThrows(IllegalArgumentException.class, () -> TagPlan.of(records, Map.of(), Map.of(), Map.of(1L, List.of(0))), "a first-order record at once");
        assertThrows(IllegalArgumentException.class, () -> TagPlan.of(records, Map.of(1L, List.of(new TagPlan.Term(2, .01))), Map.of(), Map.of()), "no record 2");
        assertThrows(IllegalArgumentException.class, () -> TagPlan.of(records, Map.of(1L, List.of(new TagPlan.Term(0, .01), new TagPlan.Term(0, .02))), Map.of(), Map.of()), "a record twice");
    }
}
