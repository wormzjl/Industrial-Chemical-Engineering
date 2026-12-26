package com.wormzjl.icheme.science.plant.column;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * An absorber's cycle (sections 4 and 12 of {@code ABSORBER_EQUIPMENT_PLAN.md}): what its gas and its solvent do with and without each
 * other, that no share jumps, that both books close exactly, and which states ask a solve.
 */
class AbsorberCycleTest {
    /** A gas, the compound it is treated of, an oil and water: an oil's absorber, so that no compound is bound. */
    private static final List<String> AXIS = List.of("Gas", "Sour", "Oil", SplitTable.WATER);
    private static final double[] GAS = {980, 20, 0, 0}, SOLVENT = {0, .1, 400, 0};
    private static final double SECONDS = 5, DEMAND = 400.1, FREE = 1e12;
    private static final int TOP = 0, BOTTOMS = 1;

    private static SplitTable table(SplitTable.Flood flood) {
        var set = Setpoints.absorber(200, 10);
        double[] z = Arrays.stream(SOLVENT).map(n -> n / 400.1).toArray();
        var reference = new SplitTable.Reference(new double[] {.98, .02, 0, 0}, -5000, 35, new double[0], 1, set, 318, new double[0], new double[0],
                new SplitTable.Reference.Entering(.4001, z, -90_000, 180, 323, null));
        var products = List.of(new SplitTable.Product(Port.OFF_GAS, 0, new double[] {.999, .001, .0001, 0}, 323, 47e5), new SplitTable.Product(Port.BOTTOMS, 0, new double[] {.001, .999, .9999, 1}, 320, 47.1e5));
        return new SplitTable(AXIS, products, 0, new double[0], 0, reference, new boolean[] {true, true, true, false}).withFlood(flood);
    }

    private static final SplitTable TABLE = table(new SplitTable.Flood(1. / 1000, 15, true, 5000, 3000));

    private static Account gas(double share) {
        return new Account(times(GAS, share), -5000 * 1000 * share);
    }

    private static Account solvent(double share) {
        return new Account(times(SOLVENT, share), -90_000 * 400.1 * share);
    }

    private static double[] times(double[] n, double by) {
        return Arrays.stream(n).map(v -> v * by).toArray();
    }

    private static ColumnCycle.Step cycle(SplitTable table, Account gas, Account solvent, double top, double bottoms, double trays) {
        var step = ColumnCycle.contact(table, SECONDS, gas, solvent, DEMAND, new double[] {top, bottoms}, trays, (k, n) -> k == TOP ? -4800 * n[0] - 9000 * n[1] - 80_000 * n[2] : Double.NaN);
        double[] in = step.taken().moles(), out = step.products().get(TOP).plus(step.products().get(BOTTOMS)).moles();
        for (int i = 0; i < in.length; i++) assertEquals(in[i], out[i], 1e-12 * Math.max(1, in[i]), AXIS.get(i));
        double energy = step.taken().energy();
        assertEquals(energy, step.products().get(TOP).energy() + step.products().get(BOTTOMS).energy(), 1e-12 * Math.abs(energy) + 1e-12);
        for (var p : step.products()) for (double n : p.moles()) assertTrue(n >= 0, "no product is drawn below empty");
        return step;
    }

    private static ColumnCycle.Step cycle(Account gas, Account solvent) {
        return cycle(TABLE, gas, solvent, FREE, FREE, 1);
    }

    private static List<Condition> found(ColumnCycle.Step step) {
        return step.conditions().stream().map(Condition.Active::condition).toList();
    }

    private static double sour(ColumnCycle.Step step) {
        return step.products().get(TOP).moles()[1];
    }

    /** The rows of section 4: each stream leaves where it leaves without the other. */
    @Test
    void eachStreamGoesThroughWhateverTheOtherDoes() {
        var both = cycle(gas(1), solvent(1));
        assertEquals(List.of(), found(both));
        assertEquals(.001 * 20.1, sour(both), 1e-12);

        var half = cycle(gas(1), solvent(.5));
        assertEquals(20 * (1 - .5 / .95), sour(half), .03, "the gas that found no solvent goes by");
        assertEquals(List.of(Condition.SOLVENT_SHORT), found(half));

        var alone = cycle(gas(1), solvent(0));
        assertArrayEquals(GAS, alone.products().get(TOP).moles(), 0);
        assertEquals(gas(1).energy(), alone.products().get(TOP).energy(), 0);
        assertEquals(0, alone.products().get(BOTTOMS).total(), 0);
        assertEquals(List.of(Condition.UNTREATED), found(alone));

        var lean = cycle(gas(0), solvent(1));
        assertArrayEquals(SOLVENT, lean.products().get(BOTTOMS).moles(), 0);
        assertEquals(solvent(1).energy(), lean.products().get(BOTTOMS).energy(), 0);
        assertEquals(List.of(Condition.IDLE), found(lean));

        var waiting = cycle(SplitTable.untreated(AXIS, TABLE.reference(), 47e5, 47.1e5), gas(1), solvent(1), FREE, FREE, 1);
        assertArrayEquals(GAS, waiting.products().get(TOP).moles(), 0);
        assertArrayEquals(SOLVENT, waiting.products().get(BOTTOMS).moles(), 0);
        assertEquals(List.of(Condition.UNTREATED), found(waiting));

        // Water, which the solve did not hold, stays in the stream that brought it.
        double[] wet = GAS.clone(), damp = SOLVENT.clone();
        wet[3] = 3;
        damp[3] = 5;
        var water = cycle(new Account(wet, -5e6), new Account(damp, -36e6));
        assertEquals(3, water.products().get(TOP).moles()[3], 0);
        assertEquals(5 * DEMAND / 405.1, water.products().get(BOTTOMS).moles()[3], 1e-12);
    }

    /** All of the gas is taken at half, once and one and a half of the design's, whose rate is no demand (section 12, proof 1); the solvent is its set flow. */
    @Test
    void theGasIsWhatTheLineGivesAndTheSolventItsSet() {
        for (double share : new double[] {.5, 1, 1.5}) {
            var step = cycle(gas(share), solvent(3));
            assertEquals(1000 * share, step.feedMoles(), 0);
            assertEquals(DEMAND, step.solvent().total(), 1e-9);
            assertEquals(1, step.alpha(), 0);
            assertNull(Condition.find(step.conditions(), Condition.FEED_SHORT));
        }
    }

    /** Nothing jumps at the margin, and a hundredth less solvent lets no gas by. */
    @Test
    void theSharesAreContinuous() {
        double reference = sour(cycle(gas(1), solvent(1)));
        assertEquals(reference, sour(cycle(gas(1), solvent(.99))), 1e-3 * reference);
        for (double at : new double[] {.95, 1 / .95}) {
            var under = TABLE.meet(gas(1).moles(), solvent(at - 1e-9).moles());
            var over = TABLE.meet(gas(1).moles(), solvent(at + 1e-9).moles());
            for (int i = 0; i < AXIS.size(); i++) assertEquals(under.top()[i], over.top()[i], 1e-5, AXIS.get(i));
        }
    }

    @Test
    void bothBooksCloseAtAnyRatio() {
        var random = new Random(20261226);
        for (int i = 0; i < 2000; i++) {
            double g = random.nextInt(12) == 0 ? 0 : Math.exp(3 * random.nextGaussian()), s = random.nextInt(12) == 0 ? 0 : Math.exp(3 * random.nextGaussian());
            double top = random.nextInt(4) == 0 ? 2000 * random.nextDouble() : FREE, bottoms = random.nextInt(4) == 0 ? 600 * random.nextDouble() : FREE;
            var step = cycle(TABLE, gas(g), solvent(s), top, bottoms, .5 + .5 * random.nextDouble());
            assertTrue(step.products().get(TOP).total() <= top * (1 + 1e-9), "the off gas's room");
            assertTrue(step.products().get(BOTTOMS).total() <= bottoms * (1 + 1e-9), "the bottoms' room");
            assertTrue(TABLE.flood().fraction(step.feedMoles() / SECONDS) <= 1 + 1e-9, "the trays");
        }
    }

    /** A blocked line stops its own stream (section 4, "Shares"; section 12, proof 2). */
    @Test
    void aBlockedLineStopsItsOwnStream() {
        var rich = cycle(TABLE, gas(1), solvent(1), FREE, 0, 1);
        assertEquals(1000, rich.feedMoles(), 0);
        assertEquals(0, rich.solvent().total(), 0);
        assertEquals(1000, rich.products().get(TOP).total(), 1e-9);
        var treated = cycle(TABLE, gas(1), solvent(1), 0, FREE, 1);
        assertEquals(0, treated.feedMoles(), 0);
        assertEquals(DEMAND, treated.solvent().total(), 1e-9);
        for (var step : List.of(rich, treated)) assertNotNull(Condition.find(step.conditions(), Condition.PRODUCT_FULL), step.conditions()::toString);
    }

    /** More gas than the trays carry is cut to their flood (proof 3), once: a table solved with foam holds it, and the fouling's capacity beside it is its own (F1b). */
    @Test
    void floodCutsTheGasOnceAndNeverTheSolvent() {
        // 1000 mol/s at the flood: a cycle takes 5000 mol.
        var full = cycle(TABLE, gas(8), solvent(1), FREE, FREE, 1);
        assertEquals(5000, full.feedMoles(), 1e-9);
        assertEquals(DEMAND, full.solvent().total(), 1e-9);
        assertNotNull(Condition.find(full.conditions(), Condition.FLOODING));
        // The same trays under a solvent that leaves them 59 % of their capacity: the solved flood stands so much higher.
        double factor = .59 / .9;
        var foaming = table(new SplitTable.Flood(1. / 1000 / factor, 15, true, 5000, 3000));
        assertEquals(5000 * factor, cycle(foaming, gas(8), solvent(1), FREE, FREE, 1).feedMoles(), 1e-9);
        assertEquals(5000 * factor * .8, cycle(foaming, gas(8), solvent(1), FREE, FREE, .8).feedMoles(), 1e-9);
        var near = cycle(TABLE, gas(4.5), solvent(1), FREE, FREE, 1);
        assertEquals(4500, near.feedMoles(), 0);
        assertTrue(Condition.find(near.conditions(), Condition.HIGH_LOAD).text().startsWith("tray 15 "), "an absorber's trays count from its top one");
    }

    /** What a limit says: the share taken of the gas that arrived, whatever waits in its account, and of the solvent's set flow for a blocked bottoms line. */
    @Test
    void aLimitNamesItsOwnStreamsShare() {
        ColumnCycle.ProductEnergy free = (k, n) -> 0;
        // 5000 mol a cycle at the flood: 5250 arrive on an account of six cycles.
        var flooded = ColumnCycle.contact(TABLE, SECONDS, gas(30), 5250, solvent(1), DEMAND, new double[] {FREE, FREE}, 1, free);
        assertEquals(5000. / 5250, Condition.find(flooded.conditions(), Condition.FLOODING).value(), 1e-9);
        assertEquals(5000. / 5250, flooded.alpha(), 1e-9);
        // An account that empties takes more than arrives.
        assertEquals(1, ColumnCycle.contact(TABLE, SECONDS, gas(30), 4000, solvent(1), DEMAND, new double[] {FREE, FREE}, 1, free).alpha(), 0);
        var blocked = ColumnCycle.contact(TABLE, SECONDS, gas(6), 0, solvent(1), DEMAND, new double[] {0, FREE}, 1, free);
        assertEquals(0, blocked.alpha(), 0);
        assertNull(Condition.find(blocked.conditions(), Condition.IDLE), "six cycles of gas wait");
        var held = cycle(TABLE, gas(1), solvent(1), FREE, 0, 1);
        assertEquals(0, held.alpha(), 0, "the solvent's share, with all of the gas going by");
        assertNull(Condition.find(held.conditions(), Condition.UNTREATED), "the solvent is there");
    }

    /** Gas that a full outlet keeps in the inlet's account passes no tray: the outlet is what limits, and the trays flood only on what passes them. */
    @Test
    void whatWaitsBehindAFullOutletDoesNotFlood() {
        // 5000 mol a cycle at the flood: six cycles of gas wait, the treated gas's line leaves room for 990 mol.
        var step = cycle(TABLE, gas(6), solvent(1), 990, FREE, 1);
        assertTrue(step.feedMoles() < 1050, "taken " + step.feedMoles());
        assertEquals(List.of(Condition.PRODUCT_FULL), found(step));
        // Once the inlet follows, all that arrives passes: the outlet sets the flow and limits nothing. A shut one passes nothing.
        ColumnCycle.ProductEnergy free = (k, n) -> 0;
        assertEquals(List.of(), found(ColumnCycle.contact(TABLE, SECONDS, gas(2), 990, solvent(1), DEMAND, new double[] {990, FREE}, 1, free)));
        assertEquals(List.of(Condition.PRODUCT_FULL), found(ColumnCycle.contact(TABLE, SECONDS, gas(2), 1100, solvent(1), DEMAND, new double[] {990, FREE}, 1, free)));
        assertEquals(List.of(Condition.PRODUCT_FULL), found(ColumnCycle.contact(TABLE, SECONDS, gas(2), 0, solvent(1), DEMAND, new double[] {0, FREE}, 1, free)));
        // With room for more than the trays pass, the trays are what limits.
        assertEquals(List.of(Condition.FLOODING, Condition.HIGH_LOAD), found(cycle(TABLE, gas(6), solvent(1), 5500, FREE, 1)));
    }

    private static DriftBands.Trigger asked(ColumnCycle.Step step) {
        return DriftBands.check(TABLE, step, 1000).map(DriftBands.Crossing::trigger).orElse(null);
    }

    /** Which states ask a solve: none at the reference, none without the solvent, the ratio's first. */
    @Test
    void theBandsOfTwoInlets() {
        assertNull(asked(cycle(gas(1), solvent(1))));
        assertNull(asked(cycle(gas(1), solvent(0))), "the table that stands serves when the solvent is back");
        assertNull(asked(cycle(gas(1.04), solvent(1))));
        assertEquals(DriftBands.Trigger.SOLVENT_RATIO, asked(cycle(gas(1), solvent(.94))));
        assertEquals(DriftBands.Trigger.ENTHALPY, asked(cycle(gas(1), new Account(SOLVENT, (-90_000 + 2.1 * 180) * 400.1))));
        assertNull(asked(cycle(gas(1), new Account(SOLVENT, (-90_000 + .5 * 180) * 400.1))));
        double[] dirty = SOLVENT.clone();
        dirty[3] = 8;
        assertEquals(DriftBands.Trigger.COMPONENT, asked(cycle(gas(1), new Account(dirty, -90_000 * 408.1))));
        // Both 25 % up: the throughput.
        assertEquals(DriftBands.Trigger.THROUGHPUT, asked(ColumnCycle.contact(TABLE, SECONDS, gas(1.25), solvent(1.25), DEMAND * 1.25, new double[] {FREE, FREE}, 1, (k, n) -> 0)));
    }
}
