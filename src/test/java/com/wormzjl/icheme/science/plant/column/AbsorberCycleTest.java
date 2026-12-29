package com.wormzjl.icheme.science.plant.column;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * An absorber's cycle (sections 4 and 12 of {@code ABSORBER_EQUIPMENT_PLAN.md}): what its gas and its solvent do with and without each
 * other, that no share jumps, that both books close exactly, and which states ask a solve. Its gas goes by in the network ({@link PassedGas}).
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

    /** What a mole leaves with in the treated gas, J. */
    private static final double[] PRICE = {-4800, -9000, -80_000, -240_000};

    private static ColumnCycle.Step cycle(SplitTable table, Account gas, Account solvent, double bottoms, double trays) {
        var step = PassedGas.cycle(table, SECONDS, gas, solvent, DEMAND, bottoms, trays, PRICE);
        closes(step);
        return step;
    }

    /** What the cycle took is in the bottoms or stays on the trays for the gas, to the bit of each mole and the energy; its other product is the gas that went by. */
    private static void closes(ColumnCycle.Step step) {
        double[] in = step.taken().moles(), out = step.products().get(BOTTOMS).plus(step.stays()).moles();
        for (int i = 0; i < in.length; i++) assertEquals(in[i], out[i], 1e-12 * Math.max(1, in[i]), AXIS.get(i));
        assertEquals(step.taken().energy(), step.products().get(BOTTOMS).energy() + step.stays().energy(), 1e-12 * Math.abs(step.taken().energy()) + 1e-12);
        assertEquals(step.taken().energy(), step.fromFeed().energy() + step.solvent().energy(), 1e-12 * Math.abs(step.taken().energy()) + 1e-12);
    }

    private static ColumnCycle.Step cycle(Account gas, Account solvent) {
        return cycle(TABLE, gas, solvent, FREE, 1);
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
        double[] all = both.products().get(TOP).plus(both.products().get(BOTTOMS)).plus(both.stays()).moles();
        for (int i = 0; i < all.length; i++) assertEquals(GAS[i] + SOLVENT[i], all[i], 1e-12 * (GAS[i] + SOLVENT[i]), "the gas and the solvent are in the two products and on the trays: " + AXIS.get(i));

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

        var waiting = cycle(SplitTable.untreated(AXIS, TABLE.reference(), 47e5, 47.1e5), gas(1), solvent(1), FREE, 1);
        assertArrayEquals(GAS, waiting.products().get(TOP).moles(), 0);
        assertArrayEquals(SOLVENT, waiting.products().get(BOTTOMS).moles(), 0);
        assertEquals(List.of(Condition.UNTREATED), found(waiting));

        // Water, which the solve did not hold, stays in the stream that brought it.
        double[] wet = GAS.clone(), damp = SOLVENT.clone();
        wet[3] = 3;
        damp[3] = 5;
        var water = cycle(new Account(wet, -5e6), new Account(damp, -36e6));
        assertEquals(3, water.products().get(TOP).moles()[3], 0);
        assertEquals(5 * DEMAND / 405.1, water.products().get(BOTTOMS).moles()[3], 1e-3);
    }

    /** All of the gas goes by at half, once and one and a half of the design's, whose rate is no demand (section 12, proof 1); the solvent is its set flow. */
    @Test
    void theGasIsWhatTheLineGivesAndTheSolventItsSet() {
        for (double share : new double[] {.5, 1, 1.5}) {
            var step = cycle(gas(share), solvent(3));
            assertEquals(1000 * share, step.feedMoles(), 0);
            assertEquals(DEMAND, step.solvent().total(), 1e-4 * DEMAND);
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
            double bottoms = random.nextInt(4) == 0 ? 600 * random.nextDouble() : FREE;
            var step = cycle(TABLE, gas(g), solvent(s), bottoms, .5 + .5 * random.nextDouble());
            assertTrue(step.products().get(BOTTOMS).total() <= bottoms * (1 + 1e-9), "the bottoms' room");
            assertEquals(1000 * g, step.feedMoles(), 1e-9 * 1000 * g, "nothing here holds the gas back");
        }
    }

    /** What the gas strips of the solvent waits on the trays, that compound alone, and the rest goes down. */
    @Test
    void whatTheGasStripsStaysOnTheTrays() {
        // The table sends .001 of the solvent's third compound's like up, and the gas brings none of it.
        double[] lean = solvent(1).moles();
        lean[0] = .02;
        var clean = new Account(new double[] {0, 1000, 0, 0}, -5e6);
        var step = ColumnCycle.contact(TABLE, SECONDS, clean, clean, Account.empty(4), new Account(lean, solvent(1).energy()), DEMAND, FREE, 1);
        closes(step);
        double up = TABLE.meet(clean.moles(), step.solvent().moles()).top()[0];
        assertTrue(up > .9 * step.solvent().moles()[0], "the gas strips it: " + up);
        assertEquals(Math.min(step.solvent().moles()[0], ColumnCycle.STRIP_CYCLES * up), step.stays().moles()[0], 1e-15);
        assertTrue(step.stays().total() < 1e-3 * step.solvent().total(), "and little else: " + step.stays());
        // A cycle later it gave a cycle's worth to the gas; the bottoms get what of the solvent's the gas leaves.
        var waits = step.stays().moles();
        waits[0] -= up;
        var next = ColumnCycle.contact(TABLE, SECONDS, clean, clean, new Account(waits, step.stays().energy()), step.solvent(), DEMAND, FREE, 1);
        closes(next);
        assertEquals(waits[0] + step.solvent().moles()[0] - next.stays().moles()[0], next.products().get(BOTTOMS).moles()[0], 1e-15);
        // Without a gas they keep it for the one the table was made for, which comes back at once.
        var still = ColumnCycle.contact(TABLE, SECONDS, Account.empty(4), Account.empty(4), step.stays(), step.solvent(), DEMAND, FREE, 1);
        closes(still);
        assertTrue(still.stays().total() < 1e-3 * step.solvent().total());
    }

    /** A blocked bottoms line stops the solvent, and what was caught waits; the gas goes by untreated from then on (section 5, "Cases"). */
    @Test
    void aBlockedBottomsLineStopsTheSolventAlone() {
        var caught = new Account(new double[] {1, 19, 0, 0}, -200_000);
        var blocked = ColumnCycle.contact(TABLE, SECONDS, gas(1), gas(1), caught, solvent(1), DEMAND, 0, 1);
        closes(blocked);
        assertEquals(1000, blocked.feedMoles(), 0);
        assertEquals(0, blocked.solvent().total(), 0);
        assertEquals(0, blocked.fromFeed().total(), 0, "what was caught waits");
        assertEquals(0, blocked.alpha(), 0, "the share of the set solvent");
        assertEquals(List.of(Condition.PRODUCT_FULL), found(blocked));
        assertNull(Condition.find(blocked.conditions(), Condition.UNTREATED), "the solvent is there");
        // Room for some of it: what was caught goes first.
        var tight = ColumnCycle.contact(TABLE, SECONDS, gas(1), gas(1), caught, solvent(1), DEMAND, 100, 1);
        closes(tight);
        assertEquals(20, tight.fromFeed().total(), 1e-12);
        assertEquals(80, tight.solvent().total(), 1e-9);
        assertEquals(80 / DEMAND, Condition.find(tight.conditions(), Condition.PRODUCT_FULL).value(), 1e-9);
    }

    /** More gas than the trays carry cuts neither stream: it says so, by a table solved with foam at its own flood, and by the fouling's capacity beside it. */
    @Test
    void floodIsANoticeAndCutsNothing() {
        // 1000 mol/s at the flood: a cycle passes 5000 mol.
        var full = cycle(TABLE, gas(8), solvent(1), FREE, 1);
        assertEquals(8000, full.feedMoles(), 0);
        assertEquals(DEMAND, full.solvent().total(), 1e-3 * DEMAND);
        assertEquals(1.6, load(full), 1e-9);
        assertTrue(Condition.find(full.conditions(), Condition.HIGH_LOAD).text().startsWith("tray 15 floods, at 160 %"), full.conditions()::toString);
        assertEquals(1, full.alpha(), 0, "nothing binds");
        // The same trays under a solvent that leaves them 59 % of their capacity: the solved flood stands so much higher.
        double factor = .59 / .9;
        var foaming = table(new SplitTable.Flood(1. / 1000 / factor, 15, true, 5000, 3000));
        assertEquals(1.6 / factor, load(cycle(foaming, gas(8), solvent(1), FREE, 1)), 1e-9);
        assertEquals(1.6 / factor / .8, load(cycle(foaming, gas(8), solvent(1), FREE, .8)), 1e-9);
        assertTrue(Condition.find(cycle(TABLE, gas(4.5), solvent(1), FREE, 1).conditions(), Condition.HIGH_LOAD).text().startsWith("tray 15 at 90 %"), "an absorber's trays count from its top one");
        assertNull(Condition.find(cycle(TABLE, gas(2), solvent(1), FREE, 1).conditions(), Condition.HIGH_LOAD));
    }

    private static double load(ColumnCycle.Step step) {
        return Condition.find(step.conditions(), Condition.HIGH_LOAD).value();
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
        assertEquals(DriftBands.Trigger.THROUGHPUT, asked(PassedGas.cycle(TABLE, SECONDS, gas(1.25), solvent(1.25), DEMAND * 1.25, FREE, 1, PRICE)));
    }
}
