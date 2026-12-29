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
            var service = WaterTrays.on(AXIS);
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
        double loading = WaterTrays.on(AXIS).loading(rich.moles());
        System.out.printf("ABSORBER treated gas %.2f ppm at %.1f °C, rich loading %.4f at %.1f °C, flood %.3f on tray %d%n", 1e6 * share(treated, H2S), table.products().get(table.product(Port.OFF_GAS, 0)).temperature() - 273.15,
                loading, table.bottomsTemperature() - 273.15, table.flood().fraction(265), table.trayNumber(table.flood().tray()));
        assertEquals(8.4, 1e6 * share(treated, H2S), .5);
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

    /**
     * An amine's table at other ratios than its own: the solvent takes all the acid gas up to its limit, then gas goes by; the treated gas
     * beside fresh solves at the same gas rate; and which ratios leave the bands at once, which only once they last.
     */
    @Test
    void anAmineTakesItsGasUpToItsLimit() {
        var c = treater();
        var table = solved(c, SolventFoaming.Dirt.NONE).table();
        var service = table.reference().solvent().trays();
        double limit = table.reference().solvent().limit(), demand = Arrays.stream(c.gas()).sum();
        System.out.printf("ABSORBER limit loading %.4f%n", limit);
        assertEquals(.376, limit, .015, "by the 0.376 where fresh solves on more and more gas level off");
        // The gas; the table's treated gas and a fresh solve's, ppm.
        double[][] fresh = {{.8, 8.4, 3.7}, {1, 8.4, 8.4}, {1.1, 8.4, 25}, {1.2, 8.4, 128}, {1.3, 397, 400}, {1.5, 1116, 1036}};
        double last = 0;
        for (double[] at : fresh) {
            var met = table.meet(times(c.gas(), at[0]), c.solvent());
            double ppm = 1e6 * met.top()[AXIS.indexOf(H2S)] / Arrays.stream(met.top()).sum();
            System.out.printf("ABSORBER gas %.2f: %.1f ppm on the table of 1.00, %.1f of a fresh solve, %.4f of the gas in contact%n", at[0], ppm, at[2], met.phi());
            assertEquals(at[1], ppm, Math.max(.1, .03 * at[1]), "gas " + at[0]);
            assertTrue(at[2] - ppm < 120, "too clean only near the limit: gas " + at[0]);
            assertTrue(ppm >= .99 * last);
            assertTrue(service.loading(met.bottom()) <= limit * (1 + 1e-3));
            last = ppm;
        }
        // Nothing jumps where the limit is reached.
        double low = 1, high = 1.5;
        while (high - low > 1e-10) if (table.meet(times(c.gas(), .5 * (low + high)), c.solvent()).phi() < 1) high = .5 * (low + high); else low = .5 * (low + high);
        double[] under = table.meet(times(c.gas(), low), c.solvent()).top(), over = table.meet(times(c.gas(), high), c.solvent()).top();
        for (int i = 0; i < under.length; i++) assertEquals(under[i], over[i], 1e-6, AXIS.get(i));
        // A load past its band asks once it has stood: 6 cycles toward a heavier one, 60 toward a lighter one however light, from new on either side.
        for (double[] at : new double[][] {{1.04, 0}, {1.07, 6}, {.97, 0}, {.9, 60}, {.5, 60}}) {
            var step = taken(table, c, at[0]);
            int standing = DriftBands.check(table, step, demand * SECONDS).map(DriftBands.Crossing::standing).orElse(0);
            assertEquals((int) at[1], standing, "gas " + at[0]);
            var stood = new DriftBands.Standing();
            assertTrue(DriftBands.asks(table, taken(table, c, at[0] > 1 ? .9 : 1.1), demand * SECONDS, stood, null).isEmpty());
            int asked = 0;
            for (int cycle = 1; cycle <= 100 && asked == 0; cycle++) if (DriftBands.asks(table, step, demand * SECONDS, stood, null).isPresent()) asked = cycle;
            assertEquals((int) at[1], asked, "gas " + at[0]);
        }
        // More of both streams alike is the throughput's.
        double more = 1.25;
        var step = ColumnCycle.contact(table, SECONDS, account(times(c.gas(), more), table.reference().feedEnthalpy()), account(times(c.solvent(), more), table.reference().solvent().enthalpy()),
                more * Arrays.stream(c.solvent()).sum() * SECONDS, new double[] {1e12, 1e12}, 1, (k, n) -> 0);
        var crossing = DriftBands.check(table, step, demand * SECONDS).orElseThrow();
        assertEquals(DriftBands.Trigger.THROUGHPUT, crossing.trigger());
        assertEquals(DriftBands.HEAVIER_STANDING, crossing.standing());
    }

    /** F7: the acid gas in the gas is a load as its flow is. A content that swings asks nothing, one that lasts asks after 6 cycles up and 60 down, and more of it is seen through more solvent. */
    @Test
    void theGassSulfurIsALoad() {
        var c = treater();
        var table = solved(c, SolventFoaming.Dirt.NONE).table();
        double demand = Arrays.stream(c.gas()).sum() * SECONDS;
        var stood = new DriftBands.Standing();
        for (int cycle = 0; cycle < 240; cycle++) {
            var asked = DriftBands.asks(table, taken(table, sulfur(c, 1 + .12 * Math.sin(2 * Math.PI * cycle / 10)), 1), demand, stood, null);
            assertTrue(asked.isEmpty(), "cycle " + cycle + ": " + asked);
        }
        for (double[] at : new double[][] {{1.12, 1, 6}, {.88, 1, 60}, {1.05, 1, 0}, {1.12, .9, 6}}) {
            stood = new DriftBands.Standing();
            int asked = 0;
            for (int cycle = 1; cycle <= 100 && asked == 0; cycle++) {
                var crossing = DriftBands.asks(table, taken(table, sulfur(c, at[0]), at[1]), demand, stood, null);
                if (crossing.isEmpty()) continue;
                asked = cycle;
                assertEquals(DriftBands.Trigger.LOADING, crossing.get().trigger());
            }
            assertEquals((int) at[2], asked, "sulfur " + at[0] + ", gas " + at[1]);
        }
    }

    /**
     * An absorber asks a solve of a state that has stood. A surge of three times the gas with a quarter of its sulfide, for one cycle, two or
     * three, asks none, nor does the usual gas after it; it only begins the count of a state past its band again. What stays asks at the sixth
     * cycle, what keeps moving at the twelfth, and a compound the table did not hold at once.
     */
    @Test
    void aSurgeIsNoStateToSolve() {
        var c = treater();
        var table = solved(c, SolventFoaming.Dirt.NONE).table();
        double demand = Arrays.stream(c.gas()).sum() * SECONDS;
        var usual = taken(table, c, 1);
        var surge = taken(table, sulfur(c, .25), 3);
        assertTrue(DriftBands.check(table, surge, demand).isPresent(), "the surge is past a band");
        for (int cycles : new int[] {1, 2, 3}) {
            var stood = new DriftBands.Standing();
            for (int cycle = 0; cycle < 90; cycle++) {
                var asked = DriftBands.asks(table, cycle >= 10 && cycle < 10 + cycles ? surge : usual, demand, stood, null);
                assertTrue(asked.isEmpty(), "a surge of " + cycles + ", cycle " + cycle + ": " + asked);
            }
        }
        // Five cycles past a band, then the surge: the state before it had not stood, and is asked once it has.
        var heavier = taken(table, sulfur(c, 1.12), 1);
        var stood = new DriftBands.Standing();
        for (int cycle = 0; cycle < 5; cycle++) assertTrue(DriftBands.asks(table, heavier, demand, stood, null).isEmpty());
        assertTrue(DriftBands.asks(table, surge, demand, stood, null).isEmpty());
        for (int cycle = 0; cycle < 5; cycle++) assertTrue(DriftBands.asks(table, heavier, demand, stood, null).isEmpty());
        assertEquals(DriftBands.Trigger.LOADING, DriftBands.asks(table, heavier, demand, stood, null).orElseThrow().trigger());
        // Every band stands, the feed's own as the load's: 2 K warmer.
        var warm = ColumnCycle.contact(table, SECONDS, account(c.gas(), table.reference().feedEnthalpy() + 2 * table.reference().enthalpySlope()), account(c.solvent(), table.reference().solvent().enthalpy()),
                Arrays.stream(c.solvent()).sum() * SECONDS, new double[] {1e12, 1e12}, 1, (k, n) -> 0);
        assertEquals(6, first(table, demand, cycle -> warm, DriftBands.Trigger.ENTHALPY));
        // A gas that grows by a tenth of the design's every cycle has left the band at its first and is no cycle as the one before.
        assertEquals(12, first(table, demand, cycle -> taken(table, c, 1 + .1 * cycle), DriftBands.Trigger.SOLVENT_RATIO));
        // One that grows by 2 % a cycle is, and is past the band of 5 % at the third.
        assertEquals(8, first(table, demand, cycle -> taken(table, c, 1 + .02 * cycle), DriftBands.Trigger.SOLVENT_RATIO));
        double[] with = c.gas().clone();
        int ammonia = AXIS.indexOf("Ammonia");
        assertEquals(0, with[ammonia], 0);
        with[ammonia] = 1e-3;
        assertEquals(1, first(table, demand, cycle -> taken(table, c.with(with, c.solvent()), 1), DriftBands.Trigger.COMPONENT));
    }

    /** The cycle, from 1, whose step of {@code steps} first asks a solve of {@code table}, for {@code trigger}. */
    private static int first(SplitTable table, double demand, java.util.function.IntFunction<ColumnCycle.Step> steps, DriftBands.Trigger trigger) {
        var stood = new DriftBands.Standing();
        for (int cycle = 1; cycle <= 100; cycle++) {
            var asked = DriftBands.asks(table, steps.apply(cycle), demand, stood, null);
            if (asked.isEmpty()) continue;
            assertEquals(trigger, asked.get().trigger());
            return cycle;
        }
        return 0;
    }

    /** {@code c} with {@code by} times the hydrogen sulfide in its gas. */
    private static AbsorberTestCase sulfur(AbsorberTestCase c, double by) {
        double[] gas = c.gas().clone();
        gas[AXIS.indexOf(H2S)] *= by;
        return c.with(gas, c.solvent());
    }

    /** F6: a first solve is asked once both streams have been taken for 6 cycles in a row. */
    @Test
    void theFirstSolveWaitsForBothStreams() {
        var c = treater();
        var solved = solved(c, SolventFoaming.Dirt.NONE).table();
        var table = SplitTable.untreated(AXIS, solved.reference(), 47e5, 47.1e5);
        double demand = Arrays.stream(c.gas()).sum() * SECONDS;
        var stood = new DriftBands.Standing();
        var both = taken(table, c, 1);
        for (int cycle = 0; cycle < 5; cycle++) assertTrue(DriftBands.asks(table, both, demand, stood, null).isEmpty());
        assertTrue(DriftBands.asks(table, taken(table, c, 0), demand, stood, null).isEmpty(), "the gas fails once");
        for (int cycle = 0; cycle < 5; cycle++) assertTrue(DriftBands.asks(table, both, demand, stood, null).isEmpty(), "and the count begins again");
        assertEquals(DriftBands.Trigger.START, DriftBands.asks(table, both, demand, stood, null).orElseThrow().trigger());
        // The table it gives begins a count of its own.
        assertTrue(DriftBands.asks(solved, taken(solved, c, 1.2), demand, stood, null).isEmpty());
    }

    /** T1: the first solve at every temperature of the solvent under its gas's 45 °C, at the design's flow, at three quarters of it and at twice it. */
    @Test
    void aFirstSolveTakesAnySolventsTemperature() {
        var c = treater();
        var failed = new java.util.ArrayList<String>();
        for (double kilograms : new double[] {1.0, 1.35, 2.7}) for (int celsius = 25; celsius <= 45; celsius += 5) {
            var cold = new AbsorberTestCase(c.design(), c.gas(), c.gasKelvin(), lean(kilograms), 273.15 + celsius, MDEA);
            var outcome = cold.solve(SolventFoaming.Dirt.NONE, null);
            int calls = 1;
            String route = outcome instanceof ColumnSolve.Solved s ? s.route() : "";
            while (outcome instanceof ColumnSolve.Solved s && !s.settled() && calls < 6) {
                outcome = cold.solve(SolventFoaming.Dirt.NONE, s.lagged());
                calls++;
            }
            String said = String.format(java.util.Locale.ROOT, "ABSORBER first solve, %.2f kg/s at %d °C: %s", kilograms, celsius, outcome instanceof ColumnSolve.Solved s
                    ? String.format(java.util.Locale.ROOT, "%d calls, treated gas %.2f °C, rich solvent %.2f °C, %s", calls, s.table().products().get(0).temperature() - 273.15, s.table().products().get(1).temperature() - 273.15, route)
                    : ((ColumnSolve.Failed) outcome).reason());
            System.out.println(said);
            if (!(outcome instanceof ColumnSolve.Solved s && s.settled())) failed.add(said);
        }
        assertTrue(failed.isEmpty(), () -> String.join("\n", failed));
    }

    private static ColumnCycle.Step taken(SplitTable table, AbsorberTestCase c, double gas) {
        return ColumnCycle.contact(table, SECONDS, account(times(c.gas(), gas), table.reference().feedEnthalpy()), account(c.solvent(), table.reference().solvent().enthalpy()),
                Arrays.stream(c.solvent()).sum() * SECONDS, new double[] {1e12, 1e12}, 1, (k, n) -> 0);
    }

    private static Account account(double[] perSecond, double enthalpy) {
        double[] moles = times(perSecond, SECONDS);
        return new Account(moles, enthalpy * Arrays.stream(moles).sum());
    }

    /** D10: liquid oil that comes with the gas falls into the sump at its nozzle. It never rises to the treated gas, and foams the solvent. */
    @Test
    void oilInTheGasLeavesWithTheRichSolvent() {
        var c = treater();
        int oil = AXIS.indexOf("crude_pc12");
        double[] gas = c.gas().clone();
        gas[oil] = 1.35 * 1000e-6 / WORLD.molecularWeight(oil);
        var wet = c.with(gas, c.solvent());
        var table = solved(wet, SolventFoaming.Dirt.NONE).table();
        var foam = table.solvent().foaming();
        System.out.println("ABSORBER oil in the gas: " + foam + ", " + foam.text() + "; to the bottoms " + table.products().get(table.product(Port.BOTTOMS, 0)).share(oil));
        assertTrue(table.products().get(table.product(Port.BOTTOMS, 0)).share(oil) > .98, "it leaves with the rich solvent");
        assertEquals(1000, foam.gasOil(), 60, "a heavy oil is liquid");
        assertEquals(0, foam.oil(), 1e-9, "none came with the solvent");
        assertTrue(foam.foams());
        assertTrue(foam.text().endsWith("oil that comes with the gas as a liquid"), foam.text());
        // Between two solves: more of it is liquid too, the same gas on half the solvent has twice as much a kilogram, none is none.
        double[] weights = com.wormzjl.icheme.science.column.v3.V3Foaming.oilWeights(WORLD.catalog(), "icheme:refinery", AXIS), molar = WORLD.molecularWeights();
        double[] more = gas.clone();
        more[oil] *= 1.5;
        double kilograms = SolventFoaming.mass(c.solvent(), molar);
        assertEquals(foam.gasOil(), foam.withGas(gas, table.reference(), kilograms, weights, molar).gasOil(), 1e-6 * foam.gasOil());
        assertEquals(1.5, foam.withGas(more, table.reference(), kilograms, weights, molar).gasOil() / foam.gasOil(), .06);
        assertEquals(2, foam.withGas(gas, table.reference(), kilograms / 2, weights, molar).gasOil() / foam.gasOil(), 1e-6);
        assertEquals(0, foam.withGas(c.gas(), table.reference(), kilograms, weights, molar).gasOil(), 60);
    }

    /** F3: a solvent colder than the gas's dew point drops oil on its trays. The solve derates them, and the notice says why and what cures it. */
    @Test
    void oilThatCondensesFromTheGasIsNamed() {
        var c = treater();
        double[] gas = c.gas().clone();
        gas[AXIS.indexOf("crude_pc02")] = 1.5;
        var foam = solved(new AbsorberTestCase(c.design(), gas, 333.15, c.solvent(), 313.15, MDEA), SolventFoaming.Dirt.NONE).table().solvent().foaming();
        System.out.println("ABSORBER cold solvent, a light cut in the gas: " + foam + ", " + foam.text());
        assertTrue(foam.condensing() >= 300, foam::toString);
        assertTrue(foam.kept() < foam.factor(), "the worst tray keeps less than the solvent's own foam leaves");
        assertTrue(foam.condensing() > foam.gasOil(), foam::toString);
        assertTrue(foam.foams());
        assertTrue(foam.text().endsWith("oil that condenses from the gas; a warmer solvent keeps it a gas"), foam.text());
    }

    /**
     * T-302 of the diesel hydrotreater round an outage of its oil (merged-engine faults, 2026-12-26): the gas it took in two cycles of the oil's
     * return, whose hydrogen sulfide had fallen by a fifth and by two fifths. No start solved either, and the first refusal stood to the run's end.
     * Each is solved from nothing and from the table the outage found, and to one answer.
     */
    @Test
    void theGasOfAnOutageIsSolvedFromAnyStart() {
        double[] solvent = moles(H2S, 45.28 * 4.84e-8, MDEA, 45.28 * .110, MDEA + H2S, 45.28 * .000363, "Water", 45.28 * .8896);
        // mol/s, J/mol, and the shares of hydrogen, hydrogen sulfide, methane, water: before the outage, then two cycles of the return.
        double[][] gases = {{260, 597.8, .9912, .0058, 8e-6, .0025}, {240.96, 555.8, .9927, .00455, 5.4e-6, .00232}, {248.41, 564.7, .9938, .00344, 3.9e-6, .00235}};
        ColumnSolve.Solved before = null;
        for (double[] g : gases) {
            double[] gas = moles("Hydrogen", g[0] * g[2], H2S, g[0] * g[3], "Methane", g[0] * g[4], "Water", g[0] * g[5]);
            var c = new AbsorberTestCase(design(46.4e5, 15, 1, 700, MDEA, gas, 318.15, WaterTrays.on(AXIS).apparent(solvent), 323.15), gas, 318.15 + (g[1] - 597.8) / 32, solvent, 323.15, MDEA);
            var cold = solved(c, SolventFoaming.Dirt.NONE);
            double ppm = 1e6 * share(cycle(c, cold).products().get(0), H2S);
            System.out.printf(java.util.Locale.ROOT, "ABSORBER outage: %.0f mol/s with %.0f ppm leaves %.3f ppm%n", g[0], 1e6 * g[3], ppm);
            assertTrue(ppm > .3 && ppm < 10, "treated to " + ppm);
            if (before == null) {
                before = cold;
                continue;
            }
            var outcome = c.solve(SolventFoaming.Dirt.NONE, before.lagged());
            var warm = assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString);
            // On the values of the state before it goes on until it stands, as a running column asks again: its first solve still has that state's efficiencies.
            for (int further = 1; !warm.settled(); further++) {
                assertTrue(further < 5, "settles");
                outcome = c.solve(SolventFoaming.Dirt.NONE, warm.lagged());
                warm = assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString);
            }
            assertEquals(ppm, 1e6 * share(cycle(c, warm).products().get(0), H2S), .1 * ppm);
        }
    }

    /** Water alone takes what dissolves in it: a wash is an absorber as an amine's is, without a limit of its own. */
    @Test
    void aWaterWashIsAnAbsorber() {
        var c = treater();
        double[] water = new double[AXIS.size()];
        water[AXIS.size() - 1] = 70;
        var washed = c.with(c.gas(), water);
        var solved = solved(washed, SolventFoaming.Dirt.NONE);
        assertEquals(0, solved.table().reference().solvent().limit(), 0);
        var step = cycle(washed, solved);
        double taken = step.products().get(solved.table().product(Port.BOTTOMS, 0)).moles()[AXIS.indexOf(H2S)];
        System.out.printf("ABSORBER water wash takes %.4f of the hydrogen sulfide%n", taken / (c.gas()[AXIS.indexOf(H2S)] * SECONDS));
        assertTrue(taken > 0 && taken < .3 * c.gas()[AXIS.indexOf(H2S)] * SECONDS);
    }

    /** The trays hold what the solvent is: a design made for an oil runs on an amine that comes to it. */
    @Test
    void anOilsAbsorberRunsOnTheAmineItIsGiven() {
        var c = oil();
        var solved = solved(c.with(c.gas(), lean(1.35)), SolventFoaming.Dirt.NONE);
        assertNotNull(solved.table().solvent());
        assertNotNull(solved.table().reference().solvent().trays());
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

    /** The gas of an amine absorber brings a little of its amine: the wash behind it has no amine's limit, so all of its gas meets the trays, and what the gas's amine binds is in the sump's balance. */
    @Test
    void aWashTakesTheAmineTheGasBrings() {
        var c = treater();
        double[] water = new double[AXIS.size()], gas = c.gas().clone();
        water[AXIS.size() - 1] = 70;
        for (double share : new double[] {0, 1e-5, 1e-4}) {
            gas[AXIS.indexOf(MDEA)] = share * Arrays.stream(c.gas()).sum();
            var solved = solved(c.with(gas, water), SolventFoaming.Dirt.NONE);
            var met = solved.table().meet(gas, water);
            double[] bottom = WaterTrays.on(AXIS).apparent(met.bottom());
            System.out.printf("ABSORBER water wash with %.0e of amine in its gas: limit %.3f, %.3f of the gas in contact, takes %.4f of the hydrogen sulfide and %.4f of the amine%n", share, solved.table().reference().solvent().limit(), met.phi(),
                    bottom[AXIS.indexOf(H2S)] / gas[AXIS.indexOf(H2S)], share > 0 ? bottom[AXIS.indexOf(MDEA)] / gas[AXIS.indexOf(MDEA)] : 1);
            assertEquals(0, solved.table().reference().solvent().limit(), 0);
            assertEquals(1, met.phi(), 0);
            if (share > 0) assertTrue(bottom[AXIS.indexOf(MDEA)] > .99 * gas[AXIS.indexOf(MDEA)], "washed out");
            double[] out = WaterTrays.on(AXIS).apparent(met.top());
            for (int i = 0; i < out.length; i++) assertEquals(gas[i] + water[i], out[i] + bottom[i], 1e-12 * Math.max(1, gas[i] + water[i]), AXIS.get(i));
        }
    }

    /** On either side of the least amine of a solvent the solved column is the same, and so is its split but for the margin off the solved ratio. */
    @Test
    void theLeastAmineOfASolventMakesNoJump() {
        var c = treater();
        double[][] top = new double[2][], short_ = new double[2][];
        for (int k = 0; k < 2; k++) {
            double[] lean = new double[AXIS.size()];
            lean[AXIS.size() - 1] = 70;
            lean[AXIS.indexOf(MDEA)] = 70 * com.wormzjl.icheme.science.masstransfer.FoamingLaw.SOLVENT * (k == 0 ? .999 : 1.003);
            var table = solved(c.with(c.gas(), lean), SolventFoaming.Dirt.NONE).table();
            assertEquals(k == 1, table.reference().solvent().limit() > 0);
            top[k] = table.meet(c.gas(), lean).top();
            short_[k] = table.meet(c.gas(), times(lean, .95)).top();
        }
        int sulfide = AXIS.indexOf(H2S);
        System.out.printf("ABSORBER at the least amine: treated gas %.5f and %.5f mol/s of hydrogen sulfide, on 5 %% less solvent %.5f and %.5f%n", top[0][sulfide], top[1][sulfide], short_[0][sulfide], short_[1][sulfide]);
        assertEquals(top[0][sulfide], top[1][sulfide], 5e-3 * top[0][sulfide]);
        assertEquals(short_[0][sulfide], short_[1][sulfide], SplitTable.CONTACT_MARGIN * c.gas()[sulfide]);
    }
}
