package com.wormzjl.icheme.science.plant.column;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.column.v3.V3AmineTestInputs;
import com.wormzjl.icheme.science.column.v3.V3ColumnCalculator;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The running column's solve on an amine (package C6 of batch 2026-12-25-amine-absorption): the regenerator of the plan's
 * check M5 (30 kg/s of 30 wt% MEA at a loading of 0.45, 16 trays, 2 bar) as the network feeds it and takes its products.
 */
class ColumnSolveAmineTest {
    private static final double SECONDS = 5;
    private static final FluidThermodynamics WORLD = FluidThermodynamics.forNetwork(MaterialCatalog.bundled(), "icheme:refinery");
    private static final List<String> AXIS = WORLD.components();
    private static final WaterTrays MEA = WaterTrays.on(AXIS);

    /** The design at a reboiler duty and a condenser temperature. */
    static V3ColumnInput design(double feedKelvin, double watts, double condenserKelvin) {
        var d = V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, 0.45, 0, feedKelvin, 16, 3, 2e5, watts);
        return new V3ColumnInput(d.schemaVersion(), d.packageId(), d.assayId(), d.componentBasis(), d.feedComponentMolarFlowsMolPerSecond(), d.feedTemperatureKelvin(),
                d.stageCount(), d.feedStageNumber(), d.topPressurePascal(), d.stagePressureDropPascal(),
                List.of(new V3ColumnSpecification.CondenserOutletTemperature(condenserKelvin), new V3ColumnSpecification.TotalReflux(), new V3ColumnSpecification.ReboilerDuty(watts)),
                List.of()).withChemistry(d.chemistry());
    }

    /** The design's feed as the network carries it, mol/s on the world list. */
    static double[] feed(V3ColumnInput design) {
        double[] out = new double[AXIS.size()], flows = design.feedComponentMolarFlowsMolPerSecond();
        for (int c = 0; c < flows.length; c++) out[AXIS.indexOf(design.componentBasis().componentId(c))] = flows[c];
        return MEA.network(out, design.feedTemperatureKelvin(), com.wormzjl.icheme.science.column.v3.V3Chemistry.WATER);
    }

    static ColumnSolve.Outcome solve(V3ColumnInput design, double[] feed, double enthalpy, double anion, ColumnComponents.Condenser condenser) {
        double rate = Arrays.stream(feed).sum();
        double watts = design.specifications().stream().filter(V3ColumnSpecification.ReboilerDuty.class::isInstance).map(V3ColumnSpecification.ReboilerDuty.class::cast).findFirst().orElseThrow().watts();
        double receiver = design.specifications().stream().filter(V3ColumnSpecification.CondenserOutletTemperature.class::isInstance).map(V3ColumnSpecification.CondenserOutletTemperature.class::cast).findFirst().orElseThrow().kelvin();
        var setpoints = new Setpoints(rate, rate, receiver, 1, watts / rate, new double[0], new double[0], new double[0]);
        return ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.COMPOSITION, design, setpoints, new ColumnSolve.Taken(feed, enthalpy, List.of(), anion), null, condenser),
                WORLD.on(List.of("Monoethanolamine", "MonoethanolamineCarbonDioxide")), V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
    }

    static ColumnSolve.Solved solved(V3ColumnInput design, double[] feed, double enthalpy) {
        var outcome = solve(design, feed, enthalpy, 0, ColumnComponents.Condenser.EXCHANGER);
        return assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString);
    }

    /** Mol of carbon dioxide per mol of amine, bound or not. */
    static double loading(double[] moles) {
        double[] apparent = MEA.apparent(moles);
        return apparent[AXIS.indexOf("CarbonDioxide")] / apparent[AXIS.indexOf("Monoethanolamine")];
    }

    /** One cycle of {@code solved} at its own feed, whose books close: every compound's parts and the energy. */
    static ColumnCycle.Step cycle(ColumnSolve.Solved solved, double[] feed, double enthalpy) {
        double rate = Arrays.stream(feed).sum();
        double[] taken = Arrays.stream(feed).map(n -> n * SECONDS).toArray(), room = new double[solved.table().products().size()];
        Arrays.fill(room, Double.MAX_VALUE);
        double[][] h = solved.enthalpy();
        var step = ColumnCycle.step(solved.table(), solved.table().reference().setpoints(), SECONDS, new Account(taken, enthalpy * rate * SECONDS), List.of(), room, (k, n) -> dot(h[k], n), false);
        assertFalse(step.tripped());
        assertFalse(step.passing(), () -> "passes: " + step.conditions());
        double[] in = MEA.apparent(step.feed().moles()), out = new double[AXIS.size()];
        double energy = step.feed().energy() + step.reboiler() + step.condenser(), given = 0;
        for (var p : step.products()) {
            double[] n = MEA.apparent(p.moles());
            for (int c = 0; c < n.length; c++) out[c] += n[c];
            given += p.energy();
        }
        for (int c = 0; c < in.length; c++) assertEquals(in[c], out[c], 1e-12 * Math.max(1, in[c]), AXIS.get(c));
        assertEquals(energy, given, 1e-9 * Math.abs(given), "the energy closes");
        return step;
    }

    private static double mass(double[] moles) {
        double kg = 0;
        for (int c = 0; c < moles.length; c++) kg += moles[c] * WORLD.molecularWeight(c);
        return kg;
    }

    private static double dot(double[] a, double[] b) {
        double t = 0;
        for (int i = 0; i < a.length; i++) t += a[i] * b[i];
        return t;
    }

    @Test
    void theRegeneratorOfTheNetworksRichSolventIsTheTestScopeColumns() {
        double[] megawatts = {6, 7.5, 9}, lean = {0.232, 0.162, 0.102};
        for (int n = 0; n < megawatts.length; n++) {
            var design = design(373.15, megawatts[n] * 1e6, 323.15);
            double[] feed = feed(design);
            var solved = solved(design, feed, Double.NaN);
            var table = solved.table();
            assertEquals(List.of(Port.OFF_GAS, Port.BOTTOMS), table.products().stream().map(SplitTable.Product::port).sorted().toList(), "total reflux: no distillate, no sour water");
            var step = cycle(solved, feed, table.reference().feedEnthalpy());
            var bottoms = step.products().get(table.product(Port.BOTTOMS, 0)).moles();
            var gas = step.products().get(table.product(Port.OFF_GAS, 0)).moles();
            assertEquals(lean[n], loading(bottoms), 0.002, megawatts[n] + " MW");
            assertTrue(bottoms[AXIS.indexOf("MonoethanolamineCarbonDioxide")] > 50 * bottoms[AXIS.indexOf("CarbonDioxide")], "the lean solvent carries its gas bound");
            assertEquals(0, gas[AXIS.indexOf("MonoethanolamineCarbonDioxide")], 0, "nothing bound leaves with the gas");
            assertEquals(0.063, gas[AXIS.indexOf("Water")] / Arrays.stream(gas).sum(), 0.002, "the acid gas is wet at 50 °C and 2 bar");
            double network = table.condenserPerFeed() * table.reference().setpoints().feedRate();
            System.out.printf("AMINE_CLOSURE %.1f MW: lean %.4f, condenser %.0f W by the network, %.0f W by the column%n", megawatts[n], loading(bottoms), network, solved.solvedCondenser());
            assertEquals(solved.solvedCondenser(), network, 40e3, "the network's closure beside the column's duty");
            assertEquals(0, step.departure(), 1e-9);
            assertTrue(DriftBands.check(table, step, table.reference().setpoints().designFeedRate() * SECONDS).isEmpty(), "at rest in its own bands");
        }
    }

    /** A feed above its bubble point: its gas is bound in the line, and the heat of its release is in the enthalpy it brings. */
    @Test
    void aFlashingFeedPaysForTheGasItReleases() {
        for (double celsius : new double[] {80, 100, 110, 115}) {
            var design = design(273.15 + celsius, 7.5e6, 323.15);
            double[] feed = feed(design);
            var solved = solved(design, feed, Double.NaN);
            var reference = solved.table().reference();
            assertEquals(273.15 + celsius, reference.feedTemperature(), 1e-6);
            double rate = Arrays.stream(feed).sum(), p = ColumnSolve.Job.stagePressure(design, design.feedStageNumber());
            double line = WORLD.flashTP(273.15 + celsius, p, feed.clone(), () -> {}).enthalpy() / rate;
            System.out.printf("AMINE_FEED %.0f °C: taken %.1f J/mol, the line's %.1f at the same temperature%n", celsius, reference.feedEnthalpy(), line);
            if (celsius == 80) assertEquals(line, reference.feedEnthalpy(), 3, "a feed that does not flash");
            else assertTrue(reference.feedEnthalpy() > line + 20, "a feed that flashes holds the heat of its gas");
            cycle(solved, feed, reference.feedEnthalpy());
            // The state taken again by its enthalpy: the same temperature.
            assertEquals(reference.feedTemperature(), solved(design, feed, reference.feedEnthalpy()).table().reference().feedTemperature(), 1e-3);
        }
    }

    @Test
    void aCondenserHotterThanTheOverheadIdlesAndTheBottomsCloseTheBalance() {
        var design = design(373.15, 7.5e6, 393.15);
        double[] feed = feed(design);
        var solved = solved(design, feed, Double.NaN);
        var table = solved.table();
        assertTrue(table.solvent().idle());
        assertEquals(0, table.condenserPerFeed(), 0);
        assertEquals(393.15, table.reference().setpoints().condenserTemperature(), 0, "the player's set point stays the reference");
        double h = table.reference().feedEnthalpy();
        assertEquals(0, cycle(solved, feed, h).condenser(), 0);
        // A feed 3 K off its table still closes, and passes nothing.
        cycle(solved, feed, h - 3 * table.reference().enthalpySlope());
        cycle(solved, feed, h + 3 * table.reference().enthalpySlope());
    }

    @Test
    void aReboilerTooSmallIsRefusedWithTheColumnThatDoesNotBoil() {
        var design = design(313.15, 6e6, 323.15);
        double[] feed = feed(design);
        var failed = assertInstanceOf(ColumnSolve.Failed.class, solve(design, feed, Double.NaN, 0, ColumnComponents.Condenser.EXCHANGER));
        assertTrue(failed.reason().contains("cannot boil the sump's liquid"), failed::reason);
        var table = failed.unboiled();
        assertTrue(table.unboiled());
        double rate = Arrays.stream(feed).sum(), needed = (table.solvent().boiling() - table.reference().feedEnthalpy()) * rate;
        System.out.printf("AMINE_BOILING from 40 °C: %.3f MW%n", needed / 1e6);
        assertTrue(needed > 6e6 && needed < 9e6, "the heat to the boiling point: " + needed);
        // The heat the column's own refusal weighs, on the network's basis: a reboiler 1 % under it is refused, 5 % over it solves.
        assertInstanceOf(ColumnSolve.Failed.class, solve(design(313.15, .99 * needed, 323.15), feed, Double.NaN, 0, ColumnComponents.Condenser.EXCHANGER));
        assertInstanceOf(ColumnSolve.Solved.class, solve(design(313.15, 1.05 * needed, 323.15), feed, Double.NaN, 0, ColumnComponents.Condenser.EXCHANGER));
    }

    /** Beside the limit, where the two property packages differ by more, the table's answer to whether its feed boils is the solve's: with oil in the feed too. */
    @Test
    void theTableAndTheSolveAgreeWhetherAFeedBoils() {
        int oil = AXIS.indexOf("crude_pc08");
        for (double kilograms : new double[] {0, .3}) {
            double[] feed = feed(design(313.15, 6e6, 323.15));
            feed[oil] = kilograms / WORLD.molecularWeight(oil);
            double rate = Arrays.stream(feed).sum();
            var cold = assertInstanceOf(ColumnSolve.Failed.class, solve(design(313.15, 6e6, 323.15), feed, Double.NaN, 0, ColumnComponents.Condenser.EXCHANGER)).unboiled();
            double needed = (cold.solvent().boiling() - cold.reference().feedEnthalpy()) * rate;
            System.out.printf("AMINE_LIMIT %.1f kg/s of oil: %.4f MW%n", kilograms, needed / 1e6);
            for (double by : new double[] {.999, .9999, 1.002}) {
                var outcome = solve(design(313.15, by * needed, 323.15), feed, Double.NaN, 0, ColumnComponents.Condenser.EXCHANGER);
                var table = outcome instanceof ColumnSolve.Solved s ? s.table() : ((ColumnSolve.Failed) outcome).unboiled();
                assertNotNull(table, outcome::toString);
                assertEquals(by > 1, outcome instanceof ColumnSolve.Solved, outcome::toString);
                assertEquals(by > 1, table.boils(table.reference().feedEnthalpy()), by + " of the duty");
            }
        }
    }

    /** What a player must read is among the four lines a column shows, before what every solve says. */
    @Test
    void theWarningsComeFirst() {
        var idle = design(373.15, 7.5e6, 393.15);
        assertTrue(solved(idle, feed(idle), Double.NaN).advisories().stream().anyMatch(a -> a.contains("the condenser takes no duty")));
        var strong = new V3AmineTestInputs.Solvent("Monoethanolamine", .60, 61.083);
        var d = V3AmineTestInputs.regenerator(strong, 30, .45, 0, 373.15, 16, 3, 2e5, 12e6);
        var advisories = solved(d, feed(d), Double.NaN).advisories();
        assertTrue(advisories.stream().anyMatch(a -> a.contains("outside the data of its water's chemistry")), advisories::toString);
        assertEquals(ColumnSolve.Solved.MAX_ADVISORIES, advisories.size());
    }

    /** A property failure on the feed is the state's own refusal, not a worker's. */
    @Test
    void aPropertyFailureIsARefusal() {
        var design = design(373.15, 7.5e6, 323.15);
        double[] feed = feed(design);
        double rate = Arrays.stream(feed).sum();
        var set = new Setpoints(rate, rate, 323.15, 1, 7.5e6 / rate, new double[0], new double[0], new double[0]);
        var failed = assertInstanceOf(ColumnSolve.Failed.class, ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.COMPOSITION, design, set, new ColumnSolve.Taken(feed, Double.NaN, List.of(), 0), null, ColumnComponents.Condenser.EXCHANGER),
                WORLD, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {
                    throw new V3ThermoException(V3ThermoException.Code.FLASH_NONCONVERGENCE, null, "the flash did not close");
                }));
        assertEquals("the flash did not close", failed.reason());
        assertFalse(failed.transientFailure());
    }

    @Test
    void aSideDrawIsRefused() {
        var design = design(373.15, 7.5e6, 323.15);
        double[] feed = feed(design);
        double rate = Arrays.stream(feed).sum();
        var set = new Setpoints(rate, rate, 323.15, 1, 7.5e6 / rate, new double[0], new double[] {.1}, new double[0]);
        var failed = assertInstanceOf(ColumnSolve.Failed.class, ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.COMPOSITION, design, set, new ColumnSolve.Taken(feed, Double.NaN, List.of(), 0), null, ColumnComponents.Condenser.EXCHANGER),
                WORLD, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {}));
        assertEquals(WaterTrays.NO_DRAWS, failed.reason());
    }

    /** A bottoms whose gas the law does not settle keeps the feed's bound share, says so, and loses no compound. */
    @Test
    void aProductThatDoesNotSettleKeepsTheFeedsShare() {
        var design = design(373.15, 7.5e6, 323.15);
        double[] feed = feed(design);
        var trays = new WaterTrays(MaterialCatalog.bundled(), AXIS) {
            @Override
            Homes homes(FluidThermodynamics model, double[] liquid, double anion, double cation, double kelvin, double pascal) {
                return kelvin > 390 ? null : super.homes(model, liquid, anion, cation, kelvin, pascal);
            }
        };
        MaterialRuntime.with(MaterialCatalog.bundled(), "icheme:refinery", () -> {
            var solvent = new SolventFeed(WORLD, "icheme:refinery", design, trays, feed, 0, 0, 2e5, 373.15, () -> {});
            double rate = Arrays.stream(feed).sum();
            double[] gas = new double[AXIS.size()], lean = new double[AXIS.size()], z = Arrays.stream(feed).map(n -> n / rate).toArray();
            Arrays.fill(lean, 1);
            gas[AXIS.indexOf("CarbonDioxide")] = .6;
            lean[AXIS.indexOf("CarbonDioxide")] = .4;
            boolean[] held = new boolean[AXIS.size()];
            var set = new Setpoints(rate, rate, 323.15, 1, 7.5e6 / rate, new double[0], new double[0], new double[0]);
            var table = solvent.table(new SplitTable(AXIS, List.of(new SplitTable.Product(Port.OFF_GAS, 0, gas, 323.15, 2e5), new SplitTable.Product(Port.BOTTOMS, 0, lean, 397, 2.1e5)), 7.5e6 / rate, new double[0], -1000,
                    new SplitTable.Reference(z, 0, 80, new double[0], 1, set, 373.15, new double[0]), held), java.util.stream.IntStream.range(0, AXIS.size()).toArray(), Double.NaN, 373.15);
            assertEquals("Warning: the bound gas of the bottoms did not settle; it keeps the feed's share", solvent.notice());
            int bound = AXIS.indexOf("MonoethanolamineCarbonDioxide"), free = AXIS.indexOf("CarbonDioxide");
            assertEquals(feed[bound] / (feed[bound] + feed[free]), table.solvent().bound()[1][trays.bonds().stream().map(WaterTrays.Bond::compound).toList().indexOf(bound)], 1e-12);
            double[][] split = table.split(feed);
            double[] in = MEA.apparent(feed), a = MEA.apparent(split[0]), b = MEA.apparent(split[1]);
            for (int c = 0; c < in.length; c++) assertEquals(in[c], a[c] + b[c], 1e-12 * Math.max(1, in[c]), AXIS.get(c));
            return null;
        });
    }

    /** Plan D10: a feed's liquid hydrocarbon goes round the trays to the bottoms, whole. */
    @Test
    void aFeedsOilGoesRoundTheTrays() {
        var design = design(373.15, 7.5e6, 323.15);
        double[] clean = feed(design), oily = clean.clone();
        int oil = AXIS.indexOf("crude_pc08");
                oily[oil] = 0.3 / WORLD.molecularWeight(oil);
        var without = solved(design, clean, Double.NaN);
        var with = assertInstanceOf(ColumnSolve.Solved.class, solve(design, oily, Double.NaN, 0, ColumnComponents.Condenser.EXCHANGER));
        assertEquals(0.3 / mass(clean), with.table().solvent().oil(), 1e-4);
        double h = with.table().reference().feedEnthalpy();
        var step = cycle(with, oily, h);
        var bottoms = step.products().get(with.table().product(Port.BOTTOMS, 0)).moles();
        assertTrue(bottoms[oil] > 0.99 * oily[oil] * SECONDS, "the oil is in the bottoms: " + bottoms[oil] / (oily[oil] * SECONDS));
        var lean = cycle(without, clean, without.table().reference().feedEnthalpy()).products().get(without.table().product(Port.BOTTOMS, 0)).moles();
        assertEquals(loading(lean), loading(bottoms), 0.003, "and changes little of the regeneration");
        assertTrue(DriftBands.check(with.table(), step, with.table().reference().setpoints().designFeedRate() * SECONDS).isEmpty(), "no compound of it asks a solve again");
    }

    /** A trace of a second amine goes down the column with the first and asks no solve of its own. */
    @Test
    void aTraceOfASecondAmineFollowsTheFirst() {
        var design = design(373.15, 7.5e6, 323.15);
        double[] feed = feed(design);
        int second = AXIS.indexOf("Diethanolamine");
        feed[second] = 5e-4 * MEA.apparent(feed)[AXIS.indexOf("Monoethanolamine")];
        var solved = solved(design, feed, Double.NaN);
        var step = cycle(solved, feed, solved.table().reference().feedEnthalpy());
        double[] sump = step.products().get(solved.table().product(Port.BOTTOMS, 0)).moles();
        assertTrue(MEA.apparent(sump)[second] > 0.99 * feed[second] * SECONDS);
        assertTrue(sump[second] > .5 * feed[second] * SECONDS && sump[second] < feed[second] * SECONDS, "it binds gas as the first does");
        assertEquals(java.util.Optional.empty(), DriftBands.check(solved.table(), step, solved.table().reference().setpoints().designFeedRate() * SECONDS));
    }

    /** A strong acid holds amine that then binds no gas: at the bottom the solvent leaves leaner (plan D9). */
    @Test
    void aStrongAnionLeansTheBottoms() {
        var design = design(373.15, 7.5e6, 323.15);
        double[] feed = feed(design);
        var without = solved(design, feed, Double.NaN);
        double amine = MEA.apparent(feed)[AXIS.indexOf("Monoethanolamine")];
        var with = assertInstanceOf(ColumnSolve.Solved.class, solve(design, feed, Double.NaN, 0.03 * amine, ColumnComponents.Condenser.EXCHANGER));
        double lean = loading(without.table().split(feed)[without.table().product(Port.BOTTOMS, 0)]), salted = loading(with.table().split(feed)[with.table().product(Port.BOTTOMS, 0)]);
        System.out.printf("AMINE_SALT lean %.4f, with 0.03 mol of anion per mol of amine %.4f%n", lean, salted);
        assertTrue(salted < lean, salted + " against " + lean);
    }

    /** An air condenser is sized for the overhead with its steam, which is most of what it condenses. */
    @Test
    void anAirCondenserIsSizedForTheSteamInTheOverhead() {
        var design = design(373.15, 7.5e6, 333.15);
        double[] feed = feed(design);
        var solved = assertInstanceOf(ColumnSolve.Solved.class, solve(design, feed, Double.NaN, 0, ColumnComponents.Condenser.AIR_COOLER));
        double rate = Arrays.stream(feed).sum(), full = solved.table().airArea()[SplitTable.FAN_STEPS] * rate, duty = -solved.table().condenserPerFeed() * rate;
        var overhead = ColumnSolve.overhead(solved.inspection(), solved.inspection().input().componentBasis(), AXIS);
        double steam = overhead[AXIS.indexOf("Water")] / Arrays.stream(overhead).sum();
        System.out.printf("AMINE_AIR %.0f m2 for %.3f MW, steam %.3f of the overhead%n", full, duty / 1e6, steam);
        assertTrue(steam > 0.3 && steam < 0.95, "the tray's own steam, once: " + steam);
        assertTrue(full > 0 && duty > 0);
    }

    @Test
    void waterWithoutAGasGoesThrough() {
        var design = design(373.15, 7.5e6, 323.15);
        double[] feed = new double[AXIS.size()];
        feed[AXIS.indexOf("Water")] = 1000;
        var failed = assertInstanceOf(ColumnSolve.Failed.class, solve(design, feed, Double.NaN, 0, ColumnComponents.Condenser.EXCHANGER));
        assertEquals(WaterTrays.NO_GAS, failed.reason());
        assertTrue(failed.gasless() && failed.unboiled().unboiled());
    }
}
