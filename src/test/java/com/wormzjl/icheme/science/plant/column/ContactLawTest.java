package com.wormzjl.icheme.science.plant.column;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.GasContact;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** An absorber's table as a law on the arriving gas: the cycle's own numbers at the planned gas, and what it does beside it. */
class ContactLawTest {
    private static final List<String> AXIS = List.of("Gas", "Sour", "Oil", SplitTable.WATER);
    /** A sour gas with a little of the oil in it, and an oil that holds some of the gas and water the table did not hold. */
    private static final double[] GAS = {980, 20, .01, 1}, SOLVENT = {.5, .1, 400, 2}, PRICE = {-4800, -9000, -80_000, -240_000};
    private static final double GAS_ENERGY = -5000 * 1001.01, SOLVENT_ENERGY = -90_000 * 402.6;

    private static SplitTable table() {
        double all = Arrays.stream(SOLVENT).sum();
        var reference = new SplitTable.Reference(new double[] {.98, .02, 0, 0}, -5000, 35, new double[0], 1, Setpoints.absorber(200, 10), 318, new double[0], new double[0],
                new SplitTable.Reference.Entering(.4001, Arrays.stream(SOLVENT).map(n -> n / all).toArray(), -90_000, 180, 323, null));
        var products = List.of(new SplitTable.Product(Port.OFF_GAS, 0, new double[] {.999, .001, .0001, 0}, 323, 47e5), new SplitTable.Product(Port.BOTTOMS, 0, new double[] {.001, .999, .9999, 1}, 320, 47.1e5));
        return new SplitTable(AXIS, products, 0, new double[0], 0, reference, new boolean[] {true, true, true, false});
    }

    private static double[] times(double[] n, double by) {
        return Arrays.stream(n).map(v -> v * by).toArray();
    }

    private static double energy(double[] n) {
        double e = 0;
        for (int i = 0; i < n.length; i++) e += n[i] * PRICE[i];
        return e;
    }

    private static void near(double[] expected, double[] found, String name) {
        for (int i = 0; i < expected.length; i++) assertEquals(expected[i], found[i], 1e-12 * Math.max(1, Math.abs(expected[i])), name + " " + AXIS.get(i));
    }

    /** At the planned gas the law is the cycle: with enough solvent, with half of it (part of the gas goes by), with twice (part of it runs down as it came). */
    @Test
    void atThePlannedGasItIsTheCyclesContact() {
        var table = table();
        for (double share : new double[] {1, .5, 2}) {
            double[] solvent = times(SOLVENT, share);
            var gas = new Account(GAS, GAS_ENERGY);
            var lean = new Account(solvent, SOLVENT_ENERGY * share);
            var step = ColumnCycle.contact(table, 5, gas, lean, Arrays.stream(solvent).sum(), new double[] {1e12, 1e12}, 1, (k, n) -> energy(n));
            var top = step.products().get(0);
            var bottoms = step.products().get(1);
            var taken = ContactLaw.of(table, GAS, solvent, PRICE).take(GAS, GAS_ENERGY);
            double[] leaves = new double[GAS.length], rich = new double[GAS.length];
            for (int i = 0; i < GAS.length; i++) {
                leaves[i] = GAS[i] - taken.moles()[i];
                rich[i] = solvent[i] + taken.moles()[i];
            }
            near(top.moles(), leaves, "gas at " + share);
            near(bottoms.moles(), rich, "bottoms at " + share);
            assertEquals(top.energy(), GAS_ENERGY - taken.energy(), 1e-12 * Math.abs(GAS_ENERGY), "the gas's energy at " + share);
            assertEquals(bottoms.energy(), lean.energy() + taken.energy(), 1e-12 * Math.abs(lean.energy()), "the bottoms' at " + share);
        }
    }

    /** The shares hold for a flow: twice the gas leaves twice, a gas with none of a compound loses none of it, and no take is more than what arrives. */
    @Test
    void besideThePlannedGasTheTakeGoesWithTheGas() {
        var law = ContactLaw.of(table(), GAS, SOLVENT, PRICE);
        var once = law.take(GAS, GAS_ENERGY);
        var twice = law.take(times(GAS, 2), 2 * GAS_ENERGY);
        near(times(once.moles(), 2), twice.moles(), "twice");
        assertEquals(2 * once.energy(), twice.energy(), 1e-12 * Math.abs(GAS_ENERGY));
        double[] sweet = {1000, 0, 0, 0};
        var taken = law.take(sweet, -5e6);
        assertTrue(taken.moles()[1] <= 0, "nothing of the sour gas is taken where none arrives: " + taken.moles()[1]);
        for (int i = 0; i < sweet.length; i++) assertTrue(taken.moles()[i] <= sweet[i]);
        var nothing = law.take(new double[4], 0);
        assertArrayEquals(new double[4], nothing.moles(), 0);
        assertEquals(0, nothing.energy(), 0);
        // A plan without the sour gas still takes what comes of it, by the table's row.
        var planned = ContactLaw.of(table(), new double[] {1000, 0, 0, 0}, new double[] {0, 0, 400, 0}, PRICE);
        assertEquals(.001, planned.kept()[1], 1e-12);
        assertEquals(1, planned.kept()[3], 0, "a compound the solve did not hold stays in the gas");
    }

    /** Before its first solve, without a solvent and without a gas to plan on, the gas passes as it came, to the bit. */
    @Test
    void withoutASolveOrASolventItIsTheIdentity() {
        var table = table();
        var untreated = SplitTable.untreated(AXIS, table.reference(), 47e5, 47.1e5);
        for (var law : List.of(ContactLaw.of(untreated, GAS, SOLVENT, PRICE), ContactLaw.of(table, GAS, new double[4], PRICE), ContactLaw.of(table, new double[4], SOLVENT, PRICE))) {
            assertEquals(GasContact.none(4), law);
            var taken = law.take(GAS, GAS_ENERGY);
            for (double n : taken.moles()) assertEquals(0, n, 0);
            assertEquals(0, taken.energy(), 0);
        }
    }

    /** A solved amine table, whose split binds the gas it takes: the same numbers as the cycle's, and next to no hydrogen sulfide left. */
    @Test
    void anAminesTableToo() {
        var at = AbsorberTestCase.treater();
        var table = assertInstanceOf(ColumnSolve.Solved.class, at.solve(SolventFoaming.Dirt.NONE, null)).table();
        double[] price = new double[at.gas().length], gas = times(at.gas(), 20), solvent = times(at.solvent(), 20);
        for (int i = 0; i < price.length; i++) price[i] = -1000 - i;
        var step = ColumnCycle.contact(table, 20, new Account(gas, -1e6), new Account(solvent, -1e8), Arrays.stream(solvent).sum(), new double[] {1e12, 1e12}, 1, (k, n) -> {
            double e = 0;
            for (int i = 0; i < n.length; i++) e += n[i] * price[i];
            return e;
        });
        var taken = ContactLaw.of(table, gas, solvent, price).take(gas, -1e6);
        for (int i = 0; i < gas.length; i++) assertEquals(step.products().get(table.product(Port.OFF_GAS, 0)).moles()[i], gas[i] - taken.moles()[i], 1e-12 * Math.max(1, gas[i]), AbsorberTestCase.AXIS.get(i));
        int sour = AbsorberTestCase.AXIS.indexOf(AbsorberTestCase.H2S);
        assertTrue(taken.moles()[sour] > .99 * gas[sour], "the amine takes it: " + taken.moles()[sour] + " of " + gas[sour]);
    }
}
