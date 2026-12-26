package com.wormzjl.icheme.science.plant.column;

import static com.wormzjl.icheme.science.plant.column.AbsorberTestCase.*;
import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.masstransfer.FoamingLaw;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** The running absorber's solve (step A2.3 of batch 2026-12-25-amine-absorption): the network's gas and solvent in, its table out. */
class ColumnSolveAbsorberTest {
    private static final double SECONDS = 5;

    private static ColumnSolve.Solved solved(AbsorberTestCase c, SolventFoaming.Dirt dirt) {
        var outcome = c.solve(dirt, null);
        return assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString);
    }

    /** A cycle of the solved streams, whose books close: every compound with its bound gas taken apart, and the energy. */
    private static ColumnCycle.Step cycle(AbsorberTestCase c, ColumnSolve.Solved solved) {
        var ref = solved.table().reference();
        var gas = new Account(times(c.gas(), SECONDS), ref.feedEnthalpy() * Arrays.stream(c.gas()).sum() * SECONDS);
        var solvent = new Account(times(c.solvent(), SECONDS), ref.solvent().enthalpy() * Arrays.stream(c.solvent()).sum() * SECONDS);
        var h = solved.enthalpy();
        var step = ColumnCycle.contact(solved.table(), SECONDS, gas, solvent, solvent.total(), new double[] {1e9, 1e9}, 1, (k, n) -> {
            double t = 0;
            for (int i = 0; i < n.length; i++) t += h[k][i] * n[i];
            return t;
        });
        double[] in = gas.plus(solvent).moles(), out = step.products().get(0).plus(step.products().get(1)).moles();
        if (c.amine() != null) {
            var service = new SolventService(c.amine(), AXIS);
            in = service.apparent(in);
            out = service.apparent(out);
        }
        for (int i = 0; i < in.length; i++) assertEquals(in[i], out[i], 1e-9 * Math.max(1e-3, in[i]), AXIS.get(i));
        double energy = gas.energy() + solvent.energy();
        assertEquals(energy, step.products().get(0).energy() + step.products().get(1).energy(), 1e-9 * Math.abs(energy));
        return step;
    }

    private static double[] times(double[] moles, double by) {
        return Arrays.stream(moles).map(n -> n * by).toArray();
    }

    private static double share(Account a, String id) {
        return a.moles()[AXIS.indexOf(id)] / a.total();
    }

    @Test
    void theTreaterLeavesAFewPartsPerMillion() {
        var c = treater();
        var solved = solved(c, SolventFoaming.Dirt.NONE);
        var table = solved.table();
        assertTrue(table.absorber() && !table.untreated() && solved.settled());
        assertEquals(318.15, table.reference().feedTemperature(), .01);
        assertEquals(323.15, table.reference().solvent().temperature(), .01);
        var step = cycle(c, solved);
        var treated = step.products().get(table.product(Port.OFF_GAS, 0));
        var rich = step.products().get(table.product(Port.BOTTOMS, 0));
        double loading = new SolventService(MDEA, AXIS).loading(rich.moles());
        System.out.printf("ABSORBER treated gas %.2f ppm at %.1f °C, rich loading %.4f at %.1f °C, flood %.3f on tray %d%n", 1e6 * share(treated, H2S), table.products().get(table.product(Port.OFF_GAS, 0)).temperature() - 273.15,
                loading, table.bottomsTemperature() - 273.15, table.flood().fraction(265), table.trayNumber(table.flood().tray()));
        assertEquals(3.7, 1e6 * share(treated, H2S), 1.5, "the plan's section 9");
        assertEquals(.305, loading, .005);
        assertEquals(0, treated.moles()[AXIS.indexOf(MDEA + H2S)], 0, "nothing bound leaves with the gas");
        assertTrue(rich.moles()[AXIS.indexOf(MDEA + H2S)] > 20 * rich.moles()[AXIS.indexOf(H2S)], "the rich solvent carries its gas bound");
        assertTrue(DriftBands.check(table, step, Arrays.stream(c.gas()).sum() * SECONDS).isEmpty(), "at rest in its own bands");
        assertTrue(step.conditions().isEmpty(), step.conditions()::toString);
        // The heat of absorption leaves with the solvent: the rest of the energy is a liquid at the column's own sump temperature.
        double kelvin = ColumnSolve.temperature(WORLD, rich.moles(), 47e5, rich.energy() / rich.total(), 325, () -> {});
        assertEquals(table.bottomsTemperature(), kelvin, 3, "the network's temperature of the rich solvent beside the column's");
        // The next solve of the same streams is one, and gives the same.
        var again = assertInstanceOf(ColumnSolve.Solved.class, c.solve(SolventFoaming.Dirt.NONE, solved.lagged()));
        assertTrue(again.settled());
        assertEquals(1e6 * share(treated, H2S), 1e6 * share(cycle(c, again).products().get(0), H2S), .05 * 1e6 * share(treated, H2S));
    }

    /** F1b: what foams the solvent is in the solved flood, once, and named by its largest part. */
    @Test
    void aDirtySolventFloodsSooner() {
        var c = treater();
        var clean = solved(c, SolventFoaming.Dirt.NONE).table();
        assertEquals(FoamingLaw.ABSORBER, clean.solvent().foaming().factor(), 1e-12);
        assertFalse(clean.solvent().foaming().foams());
        double[] oily = c.solvent().clone();
        int oil = AXIS.indexOf("crude_pc12");
        oily[oil] = 1.35 * 2000e-6 / WORLD.molecularWeight(oil);
        var dirty = solved(c.with(c.gas(), oily), new SolventFoaming.Dirt(1.35 * .01, 1.35 * .01, 1.35 * 50e-6)).table();
        var foam = dirty.solvent().foaming();
        System.out.println("ABSORBER dirty: " + foam + ", " + foam.text());
        assertEquals(2000, foam.oil(), 100, "all of a heavy oil is liquid");
        assertEquals(FoamingLaw.Cause.OIL, foam.cause());
        assertTrue(foam.foams());
        assertEquals(clean.flood().perFeed() * FoamingLaw.ABSORBER / foam.factor(), dirty.flood().perFeed(), .03 * clean.flood().perFeed(), "the flood holds the factor");
        assertEquals(1, dirty.products().get(dirty.product(Port.BOTTOMS, 0)).share(oil), 1e-12, "the oil goes round the trays");
    }

    @Test
    void aSolventWithoutAmineSaysSo() {
        var c = treater();
        double[] water = new double[AXIS.size()];
        water[AXIS.size() - 1] = 70;
        var refused = assertInstanceOf(ColumnSolve.Failed.class, c.with(c.gas(), water).solve(SolventFoaming.Dirt.NONE, null));
        assertEquals("The column is set to amine solvent; its solvent holds no amine", refused.reason());
    }

    /** Q6: an oil in the solvent's place, on the package's own model. */
    @Test
    void aLeanOilTakesPropane() {
        var c = oil();
        var solved = solved(c, SolventFoaming.Dirt.NONE);
        var step = cycle(c, solved);
        var treated = step.products().get(solved.table().product(Port.OFF_GAS, 0));
        double left = treated.moles()[AXIS.indexOf("Propane")] / (10 * SECONDS);
        System.out.printf("ABSORBER oil: %.3f of the propane leaves with the gas%n", left);
        assertTrue(left > .01 && left < .7, "propane left " + left);
        assertNull(solved.table().solvent());
        assertTrue(DriftBands.check(solved.table(), step, 100 * SECONDS).isEmpty());
        // Water that no tray dissolves stays in the stream that brought it.
        double[] wet = c.gas().clone();
        wet[AXIS.size() - 1] = .1;
        var damp = solved(c.with(wet, c.solvent()), SolventFoaming.Dirt.NONE);
        assertEquals(.1 * SECONDS, cycle(c.with(wet, c.solvent()), damp).products().get(damp.table().product(Port.OFF_GAS, 0)).moles()[AXIS.size() - 1], 1e-12);
        // One that would dissolve is refused.
        double[] sour = c.gas().clone();
        sour[AXIS.indexOf(MDEA)] = 1;
        assertEquals(AbsorberColumn.WET_OIL, assertInstanceOf(ColumnSolve.Failed.class, c.with(sour, c.solvent()).solve(SolventFoaming.Dirt.NONE, null)).reason());
    }
}
