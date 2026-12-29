package com.wormzjl.icheme.science.column.v3;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/**
 * The amine regenerator on its cold start (package C4 of batch 2026-12-25-amine-absorption, the plan's check M5): 30 kg/s of
 * loaded solvent at 100 °C onto tray 3, the top at 2.0 bar, a condenser at 50 °C, all liquid returned.
 */
class V3AmineRegeneratorTest {
    private static final int WATER = 0, AMINE = 1, CARBON_DIOXIDE = 2, HYDROGEN_SULFIDE = 3, METHANE = 4;

    private record Solved(V3ColumnInput input, V3ColumnResult result, V3NeuralSeed profile, String path, int iterations) {
        V3ColumnStreamProperties stream(String id) {
            return result.streams().stream().filter(stream -> stream.streamId().equals(id)).findFirst().orElseThrow();
        }

        double loading(int gas) {
            var bottoms = stream("bottoms_liquid").moleFractions();
            return bottoms.get(gas).moleFraction() / bottoms.get(AMINE).moleFraction();
        }
    }

    /**
     * MEA of 30 wt% at loading 0.45 on 16 trays. The plan's estimate: a lean loading of about 0.25, 0.20 and 0.15 at 6, 7.5 and
     * 9 MW. Calculated: 0.232, 0.162 and 0.102, leaner than the estimate by up to 0.05.
     */
    @Test
    void aLoadedSolventIsStrippedLeanerWithMoreDuty() {
        double[] megawatts = {6, 7.5, 9}, calculated = {0.232, 0.162, 0.102};
        for (int d = 0; d < megawatts.length; d++) {
            var solved = solve(V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, 0.45, 0, 373.15, 16, 3, 2e5, megawatts[d] * 1e6));
            assertCloses(solved);
            assertEquals(calculated[d], solved.loading(CARBON_DIOXIDE), 0.01, megawatts[d] + " MW");
            assertEquals(273.15 + 124, solved.stream("bottoms_liquid").temperatureKelvin(), 2.5);
            assertEquals(0.063, solved.stream("overhead_vapor").moleFractions().get(WATER).moleFraction(), 0.003, "saturated at 50 °C and 2 bar");
        }
    }

    /** DEA of 30 wt% with hydrogen sulfide: the weaker bond strips further on the same steam. */
    @Test
    void hydrogenSulfideIsStrippedFromDea() {
        var solved = solve(V3AmineTestInputs.regenerator(V3AmineTestInputs.DEA, 30, 0.05, 0.30, 373.15, 16, 3, 2e5, 5e6));
        assertCloses(solved);
        assertEquals(0.008, solved.loading(HYDROGEN_SULFIDE), 0.002);
        assertEquals(0.021, solved.loading(CARBON_DIOXIDE), 0.003);
    }

    /** MDEA of 45 wt% with hydrogen sulfide alone, a tail gas unit's, at 4 and 5 MW. */
    @Test
    void hydrogenSulfideIsStrippedFromMdea() {
        double[] megawatts = {4, 5}, calculated = {0.0476, 0.0062};
        for (int d = 0; d < megawatts.length; d++) {
            var solved = solve(V3AmineTestInputs.regenerator(V3AmineTestInputs.MDEA, 30, 0, 0.30, 373.15, 16, 3, 2e5, megawatts[d] * 1e6));
            assertCloses(solved);
            assertEquals(calculated[d], solved.loading(HYDROGEN_SULFIDE), 0.05 * calculated[0], megawatts[d] + " MW");
        }
    }

    /** The reference feed at 115 °C, 4 % of it vapour on its tray: hotter feed, more overhead steam and a leaner bottom. */
    @Test
    void aFeedThatFlashesOnItsTraySolves() {
        double before = 1;
        for (double celsius : new double[] {105, 110, 115}) {
            var input = V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, 0.45, 0, 273.15 + celsius, 16, 3, 2e5, 7.5e6);
            var model = V3ColumnProperties.of(input);
            assertTrue(model.flashTP(input.feedTemperatureKelvin(), 2e5 + 1400, input.feedComponentMolarFlowsMolPerSecond(),
                    model.newWorkspace()).vaporFraction() > 0.005, "the feed flashes");
            var solved = solve(input);
            assertCloses(solved);
            assertTrue(solved.loading(CARBON_DIOXIDE) < before);
            before = solved.loading(CARBON_DIOXIDE);
        }
    }

    /** Dissolved light gas, 5e-4 of the feed: it leaves overhead with the acid gas and moves the sump by a tenth of a kelvin. */
    @Test
    void aTraceOfMethaneLeavesOverhead() {
        var plain = solve(with(reference(), 0, 700, V3ColumnInput.PRESCRIBED_DROP_DIAMETER, null));
        var gassy = solve(with(reference(), 5e-4, 700, V3ColumnInput.PRESCRIBED_DROP_DIAMETER, null));
        assertCloses(gassy);
        double methane = gassy.input().feedComponentMolarFlowsMolPerSecond()[METHANE];
        var overhead = gassy.stream("overhead_vapor");
        assertEquals(methane, overhead.molarFlowMolPerSecond() * overhead.moleFractions().get(METHANE).moleFraction(), 1e-6 * methane);
        assertEquals(plain.stream("bottoms_liquid").temperatureKelvin(), gassy.stream("bottoms_liquid").temperatureKelvin(), 0.3);
        assertEquals(plain.loading(CARBON_DIOXIDE), gassy.loading(CARBON_DIOXIDE), 0.01);
    }

    /**
     * A set diameter: 2 m under a nominal drop of 400 Pa per tray, which the trays' own drop of about 740 Pa corrects. The
     * drop is that of 50 mm of solvent and more, so the density read is the solution's.
     */
    @Test
    void theTraysOfASetDiameterCorrectThePressure() {
        var solved = solve(with(reference(), 0, 400, 2.0, null));
        var trays = solved.result().trayHydraulics().orElseThrow();
        assertTrue(solved.result().acceptanceAudit().accepted());
        assertTrue(trays.correctionApplied(), trays::toString);
        assertEquals(740, trays.meanTrayPressureDropPascal(), 40, trays::toString);
        assertEquals(0.5, trays.maximumFloodFraction(), 0.05, trays::toString);
        assertTrue(trays.residualMismatchFraction() < 0.1, trays::toString);
    }

    /** A reflux ratio of 3 draws a quarter of the condensate, water with a trace of amine; the overhead stands as at total reflux. */
    @Test
    void aFiniteRefluxDrawsWater() {
        var solved = solve(with(reference(), 0, 700, V3ColumnInput.PRESCRIBED_DROP_DIAMETER, new V3ColumnSpecification.OrganicRefluxRatio(3)));
        assertTrue(solved.result().acceptanceAudit().accepted());
        var drawn = solved.stream("distillate_liquid");
        assertEquals(6.57, drawn.molarFlowMolPerSecond(), 0.3);
        assertTrue(drawn.moleFractions().get(WATER).moleFraction() > 0.999 && drawn.moleFractions().get(AMINE).moleFraction() < 1e-6);
        double[] feed = solved.input().feedComponentMolarFlowsMolPerSecond(), top = flows(solved.stream("overhead_vapor")),
                bottom = flows(solved.stream("bottoms_liquid")), distillate = flows(drawn);
        for (int c = 0; c < feed.length; c++) assertEquals(feed[c], top[c] + distillate[c] + bottom[c], 1e-6 * feed[AMINE], "component " + c);
    }

    /**
     * A condenser set hotter than the top tray, 120 °C against 100: it takes no duty, nothing condenses and the column runs
     * without reflux. The overhead is the feed tray's vapour, with the 30 mol/s of water and the 0.17 mol/s of amine that the
     * reflux returned. Warm, it solves from itself and hands over to the column with reflux.
     */
    @Test
    void aCondenserSetHotterThanTheOverheadIdles() {
        var refluxed = solve(reference());
        for (V3ColumnSpecification reflux : new V3ColumnSpecification[] {null, new V3ColumnSpecification.OrganicRefluxRatio(3)}) {
            for (double diameter : new double[] {V3ColumnInput.PRESCRIBED_DROP_DIAMETER, 2.0}) {
                var input = condensingAt(with(reference(), 0, diameter > 0 ? 400 : 700, diameter, reflux), 393.15);
                var solved = solve(input);
                assertTrue(solved.path().contains("/idle-condenser"), solved.path());
                assertTrue(solved.result().acceptanceAudit().accepted());
                assertTrue(solved.result().acceptanceAudit().advisoryEvidence().stream().anyMatch(line -> line.startsWith(
                        "Warning: the condenser takes no duty at its set temperature of 120.0 °C: the overhead leaves uncondensed at 99.9 °C")));
                assertEquals(0.0, solved.result().dutyLedger().orElseThrow().condenserWatts(), 1.0);
                assertEquals(List.of("overhead_vapor", "bottoms_liquid"), solved.result().streams().stream().map(V3ColumnStreamProperties::streamId).toList());
                double[] feed = input.feedComponentMolarFlowsMolPerSecond(), top = flows(solved.stream("overhead_vapor")), bottom = flows(solved.stream("bottoms_liquid"));
                for (int c = 0; c < feed.length; c++) assertEquals(feed[c], top[c] + bottom[c], 1e-6 * feed[AMINE], "component " + c);
                assertEquals(30.0, top[WATER], 1.0);
                assertEquals(0.165, top[AMINE], 0.02);
                assertEquals(refluxed.loading(CARBON_DIOXIDE), solved.loading(CARBON_DIOXIDE), 0.01);
            }
        }
        var hot = condensingAt(reference(), 393.15);
        var seed = solve(hot).result().warmSeed().orElseThrow();
        assertTrue(warm(hot, seed).diagnostics().solvePath().startsWith("warm/"));
        var back = warm(reference(), seed);
        assertTrue(back.diagnostics().solvePath().startsWith("warm/"));
        assertEquals(refluxed.result().dutyLedger().orElseThrow().condenserWatts(), back.result().dutyLedger().orElseThrow().condenserWatts(), 100.0);
    }

    /** The reference's strong ions at {@code anion} mol per mol of its amine. */
    private static V3Chemistry perAmine(double anion) {
        return V3AmineTestInputs.perAmine(anion, reference());
    }

    /** A solvent's salts drift with every cycle's count: a rounding and 1 % start warm. Half or twice as much, none and another amine do not. */
    @Test
    void aSaltedSolventStartsWarm() {
        String amine = V3AmineTestInputs.MEA.amine();
        var salted = reference().withChemistry(perAmine(0.03));
        var seed = solve(salted).result().warmSeed().orElseThrow();
        for (double anion : new double[] {Math.nextUp(0.03), 0.0303, 0.0297}) {
            var drifted = salted.withChemistry(perAmine(anion));
            var warm = warm(drifted, seed);
            assertTrue(warm.diagnostics().solvePath().startsWith("warm/"), warm.diagnostics().solvePath());
            assertEquals(perAmine(anion), warm.result().problem().input().chemistry());
            // The warm solve is the drifted request's, not the seed's.
            double cold = solve(drifted).loading(CARBON_DIOXIDE);
            double[] bottoms = warm.result().warmSeed().orElseThrow().liquid()[17];
            assertEquals(cold, bottoms[CARBON_DIOXIDE] / bottoms[AMINE], 1e-6);
        }
        // The aggressive strategy takes a drift of a half.
        for (double anion : new double[] {0.0149, 0.0601, 0}) {
            assertTrue(warm(salted.withChemistry(perAmine(anion)), seed).diagnostics().solvePath().startsWith("cold/"), "anion " + anion);
        }
        assertTrue(warm(reference().withChemistry(perAmine(1e-7)), solve(reference()).result().warmSeed().orElseThrow())
                .diagnostics().solvePath().startsWith("warm/"), "a trace is none");
        var other = V3AmineTestInputs.regenerator(V3AmineTestInputs.DEA, 30, 0.45, 0, 373.15, 16, 3, 2e5, 7.5e6);
        assertTrue(warm(other, solve(reference()).result().warmSeed().orElseThrow()).diagnostics().solvePath().startsWith("cold/"));
    }

    /** A column that states no foaming is the one it was: request and result to the bit. They were set again with the one water chemistry, whose order of sums moved the sump by 2e-8 K. */
    @Test
    void aColumnWithoutFoamingIsTheOneItWas() {
        var result = solve(reference().copy().diameter(2).build()).result();
        var profile = result.warmSeed().orElseThrow();
        long bits = 0;
        for (double[][] values : new double[][][] {profile.liquid(), profile.vapor(), {profile.temperatures(), result.problem().nodePressuresPascal()}}) {
            for (double[] row : values) for (double value : row) bits = 31 * bits + Double.doubleToLongBits(value);
        }
        assertEquals("a2c2fe4921e914724e68f495d0f660d641fec93d6d4186a3ba0a4077826cce11", V3InputDigest.of(result.problem(), "f", "p", "a").hexadecimalSha256());
        assertEquals(-7990088731013851431L, bits);
        assertEquals(0.5037057391016078, result.trayHydraulics().orElseThrow().maximumFloodFraction());
    }

    /** Across the switch the condenser's duty goes to zero: 0.30 MW at 90 °C, and none from the top tray's 99.9 °C up. */
    @Test
    void theCondensersDutyEndsWhereItIdles() {
        double before = 0.0;
        for (double celsius : new double[] {130, 101, 97, 90, 70, 50}) {
            var solved = solve(condensingAt(reference(), 273.15 + celsius));
            double duty = solved.result().dutyLedger().orElseThrow().condenserWatts();
            assertEquals(celsius > 99.9, solved.path().contains("/idle-condenser"), celsius + " °C " + solved.path());
            assertTrue(celsius > 99.9 ? Math.abs(duty) < 1.0 : duty < before - 1.0e4, celsius + " °C: " + duty);
            before = Math.min(before, duty);
        }
    }

    /**
     * With the feed on tray 6 the five dry trays above it drop 3.5 kPa, so the overhead's dew point lies half a kelvin below the
     * top tray. Set between the two the condenser cools the overhead and condenses nothing; set below, it condenses and returns.
     */
    @Test
    void aCondenserSetAboveTheOverheadsDewPointOnlyCoolsIt() {
        var input = V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, 0.45, 0, 373.15, 16, 6, 2e5, 7.5e6);
        var idle = solve(condensingAt(input, 393.15));
        double top = idle.stream("overhead_vapor").temperatureKelvin();
        var cooled = solve(condensingAt(input, top - 0.1));
        assertTrue(cooled.path().contains("/idle-condenser"), cooled.path());
        assertEquals(top - 0.1, cooled.stream("overhead_vapor").temperatureKelvin(), 1e-9);
        double watts = cooled.result().dutyLedger().orElseThrow().condenserWatts();
        assertTrue(watts < -100 && watts > -1000, "sensible heat alone: " + watts);
        assertTrue(cooled.result().acceptanceAudit().advisoryEvidence().stream().anyMatch(line -> line.startsWith("Warning: the condenser condenses nothing")));
        assertTrue(solve(condensingAt(input, top - 3)).path().endsWith("/fine-fd"));
    }

    /**
     * Live steam in place of the reboiler (package C5): 187 mol/s of saturated steam at 3 bar into the sump, 7.5 MW of latent
     * heat, and no duty. The solvent leaves stripped as by the reboiler (calculated 0.156 against 0.162), with the steam's water
     * in it: 16 % more water.
     */
    @Test
    void liveSteamStripsAsTheReboilerDoesAndDilutesTheSolvent() {
        double steam = 187;
        var reboiled = solve(reference());
        var input = V3AmineTestInputs.withDuty(reference(), 0.0).withFurtherFeeds(List.of(new V3FeedSpec(17, 406.7, new double[] {steam, 0, 0, 0, 0})));
        var solved = solve(input);
        assertCloses(solved);
        assertTrue(solved.path().endsWith("/feeds-2"), solved.path());
        assertEquals(0.156, solved.loading(CARBON_DIOXIDE), 0.005);
        assertEquals(reboiled.loading(CARBON_DIOXIDE), solved.loading(CARBON_DIOXIDE), 0.02);
        double before = flows(reboiled.stream("bottoms_liquid"))[WATER], after = flows(solved.stream("bottoms_liquid"))[WATER];
        double lost = flows(solved.stream("overhead_vapor"))[WATER] - flows(reboiled.stream("overhead_vapor"))[WATER];
        assertEquals(steam - lost, after - before, 1e-6 * steam);
        assertEquals(0.16, (after - before) / before, 0.01);
        // Without the steam the same request is refused only where its feed is colder: here the feed already boils at the sump.
        var cold = V3AmineTestInputs.withDuty(V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, 0.45, 0, 323.15, 16, 3, 2e5, 1e6), 0.0);
        assertEquals(V3SolverFailureCode.INFEASIBLE_SPECIFICATION, assertInstanceOf(V3ColumnOutcome.Failure.class, V3TestInputs.calculate(cold)).code());
        assertCloses(solve(cold.withFurtherFeeds(List.of(new V3FeedSpec(17, 406.7, new double[] {450, 0, 0, 0, 0})))));
    }

    /**
     * Everything at once: a second solvent above the first, live steam into the sump, a heater of 0.5 MW on tray 9 and 40 mol/s drawn
     * from tray 12. Each component closes over the three products, and the energy over them and the four duties.
     */
    @Test
    void severalFeedsWithADrawAndStageHeatClose() {
        double[] second = V3AmineTestInputs.MEA.moles(0.30, 0, 0);
        for (int c = 0; c < second.length; c++) second[c] *= 5;
        var solved = solve(V3AmineTestInputs.withDuty(reference(), 5e6).copy().furtherFeeds(List.of(new V3FeedSpec(2, 363.15, second),
                        new V3FeedSpec(17, 406.7, new double[] {60, 0, 0, 0, 0}))).sideDraws(List.of(new V3SideDrawSpec(12, 40)))
                .pumparounds(List.of(new V3PumparoundSpec(9, 9, 0.5e6, V3PumparoundSpec.Split.RETURN_TRAY))).build());
        var input = solved.input();
        assertTrue(solved.result().acceptanceAudit().accepted());
        assertTrue(solved.path().endsWith("/feeds-3/draws-1/heat-1"), solved.path());
        var model = V3ColumnProperties.of(input);
        var workspace = model.newWorkspace();
        double[] left = input.totalFeedFlowsMolPerSecond();
        double out = 0;
        assertEquals(3, solved.result().streams().size());
        for (var stream : solved.result().streams()) {
            double[] flows = flows(stream);
            for (int c = 0; c < left.length; c++) left[c] -= flows[c];
            out += total(flows) * model.molarEnthalpy(stream.temperatureKelvin(), stream.pressurePascal(), flows,
                    stream.streamId().equals("overhead_vapor") ? Root.VAPOR : Root.LIQUID, workspace);
        }
        for (int c = 0; c < left.length; c++) assertEquals(0, left[c], 1e-6 * input.feedComponentMolarFlowsMolPerSecond()[AMINE], "component " + c);
        var ledger = solved.result().dutyLedger().orElseThrow();
        assertEquals(out, ledger.feedEnthalpyWatts() + 5e6 + 0.5e6 + ledger.condenserWatts(), 1e-6 * Math.abs(ledger.feedEnthalpyWatts()), "the column's energy");
    }

    /** The condenser is judged on the state that is published, whose trays' pressures the diameter has corrected. */
    @Test
    void theIdleCondenserIsThatOfThePublishedColumn() {
        for (double celsius : new double[] {97, 99, 99.5, 100, 101}) {
            var solved = solve(condensingAt(reference().copy().diameter(2.5).build(), 273.15 + celsius));
            assertTrue(solved.result().acceptanceAudit().accepted());
            if (solved.path().contains("/idle-condenser")) {
                double[] overhead = solved.profile().vapor()[0];
                var model = V3ColumnProperties.of(solved.input());
                assertTrue(celsius + 273.15 >= solved.profile().temperatures()[1] || model.flashTP(273.15 + celsius, 2e5, overhead, model.newWorkspace()).vaporFraction() == 1,
                        celsius + " °C");
            } else {
                assertTrue(total(solved.profile().liquid()[0]) > 0, celsius + " °C");
            }
        }
    }

    private static V3ColumnOutcome.Success warm(V3ColumnInput input, V3NeuralSeed seed) {
        return assertInstanceOf(V3ColumnOutcome.Success.class, V3ColumnCalculator.calculateWithStrategy(input, V3SolveControl.UNBOUNDED,
                V3SolveStrategy.AGGRESSIVE, seed, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO));
    }

    private static V3ColumnInput condensingAt(V3ColumnInput input, double kelvin) {
        var specifications = new ArrayList<>(input.specifications());
        specifications.set(0, new V3ColumnSpecification.CondenserOutletTemperature(kelvin));
        return new V3ColumnInput(input.schemaVersion(), input.packageId(), input.assayId(), input.componentBasis(), input.feedComponentMolarFlowsMolPerSecond(),
                input.feedTemperatureKelvin(), input.stageCount(), input.feedStageNumber(), input.topPressurePascal(), input.stagePressureDropPascal(),
                specifications, List.of(), List.of(), List.of(), input.columnDiameterMetres(), 0.0, input.chemistry());
    }

    private static V3ColumnInput reference() {
        return V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, 0.45, 0, 373.15, 16, 3, 2e5, 7.5e6);
    }

    /** {@code input} with this mole fraction of methane fed, drop per tray, diameter and reflux (null keeps its own). */
    private static V3ColumnInput with(V3ColumnInput input, double methane, double dropPascal, double diameter, V3ColumnSpecification reflux) {
        double[] feed = input.feedComponentMolarFlowsMolPerSecond();
        feed[METHANE] = methane * total(feed);
        var specifications = new ArrayList<>(input.specifications());
        if (reflux != null) specifications.set(1, reflux);
        return new V3ColumnInput(input.schemaVersion(), input.packageId(), input.assayId(), input.componentBasis(), feed,
                input.feedTemperatureKelvin(), input.stageCount(), input.feedStageNumber(), input.topPressurePascal(), dropPascal,
                specifications, List.of(), List.of(), List.of(), diameter, 0.0, input.chemistry());
    }

    /** A tall stripper with a short front between two pinches: the whole request stalls, a column of fewer trays places the front. */
    @Test
    void aTallStripperIsSolvedFromAShortOne() {
        var solved = solve(V3AmineTestInputs.regenerator(V3AmineTestInputs.MDEA, 30, 0.30, 0.20, 373.15, 30, 10, 2e5, 2e6));
        assertCloses(solved);
        assertEquals("cold/aqueous/stage-continuation/fine-fd", solved.path());
    }

    /**
     * Ammonia beside the amine: one mole in 980 of amine. It does not stay in the sump, so it leaves with the acid gas, and gathers in the
     * reflux until that gas carries it, there as ammonium bisulfide: 1 mol/kg, 120 times the feed's. A warm start takes 3 % more of it,
     * and a salt of the amine changes nothing of this.
     */
    @Test
    void ammoniaLeavesWithTheAcidGas() {
        for (double anion : new double[] {0, 0.05}) {
            var cold = assertInstanceOf(V3ColumnOutcome.Success.class, V3ColumnCalculator.calculateWithStrategy(V3AmineTestInputs.withAmmonia(0.085, anion),
                    V3SolveControl.UNBOUNDED, V3SolveStrategy.AGGRESSIVE, null, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO));
            assertEquals("cold/aqueous/fine-fd/hyd", cold.diagnostics().solvePath());
            assertAmmonia(cold, 0.085);
            var warm = warm(V3AmineTestInputs.withAmmonia(0.0875, anion), cold.result().warmSeed().orElseThrow());
            assertTrue(warm.diagnostics().solvePath().startsWith("warm/"), warm.diagnostics().solvePath());
            assertAmmonia(warm, 0.0875);
        }
    }

    private static void assertAmmonia(V3ColumnOutcome.Success solved, double fed) {
        int ammonia = 3;
        var profile = solved.result().warmSeed().orElseThrow();
        double[] drum = profile.liquid()[0], sump = profile.liquid()[17], feed = profile.input().totalFeedFlowsMolPerSecond();
        assertTrue(solved.result().acceptanceAudit().accepted());
        for (int c = 0; c < feed.length; c++) assertEquals(feed[c], profile.vapor()[0][c] + sump[c], 1e-9 * total(feed), "component " + c);
        assertEquals(fed, profile.vapor()[0][ammonia], 1e-4 * fed);
        assertEquals(1.03, drum[ammonia] / (drum[WATER] * 0.0180153), 0.04, "mol/kg in the drum");
        assertTrue(sump[ammonia] / (sump[WATER] * 0.0180153) < 1e-6, "none in the lean solvent");
    }

    /**
     * An amine and ammonia whose acid gas is too little to hold it, or none: ammonia water of 20 mol/kg gathers in the drum, and the cold start finds
     * it. Under 2e-4 of gas in the feed one start in five does not: nearly nothing then leaves a column that returns its condensate.
     */
    @Test
    void ammoniaWithLittleAcidGasSolves() {
        for (double ammonia : new double[] {0.1, 0.5, 3}) for (double sulfide : new double[] {0, 1, 20}) {
            var input = V3SourWaterTestInputs.stripper(new double[] {353, ammonia, sulfide, 0, 0}, 95, 10, 1.6, 2.4, V3Chemistry.WATER);
            var ids = new java.util.ArrayList<>(input.componentBasis().componentIds());
            ids.set(ids.indexOf("Methane"), V3AmineTestInputs.MDEA.amine());
            double[] flows = {353, ammonia, sulfide, 0, 40};
            var mixed = new V3ColumnInput(input.schemaVersion(), input.packageId(), input.assayId(), new V3ComponentBasis(ids), flows, input.feedTemperatureKelvin(), input.stageCount(),
                    input.feedStageNumber(), input.topPressurePascal(), input.stagePressureDropPascal(), List.of(new V3ColumnSpecification.CondenserOutletTemperature(333.15),
                    new V3ColumnSpecification.TotalReflux(), new V3ColumnSpecification.ReboilerDuty(2.4e6)), List.of(), List.of(), List.of(), 1.4, 0, V3Chemistry.WATER);
            assertInstanceOf(V3ColumnOutcome.Success.class, V3ColumnCalculator.calculateWithStrategy(mixed, V3SolveControl.UNBOUNDED, V3SolveStrategy.AGGRESSIVE, null,
                    V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO), ammonia + " mol/s of ammonia, " + sulfide + " of sulfide");
        }
    }

    /** A sixth of the heat that brings the feed to its boiling point: nothing boils, and the request is refused before any solve. */
    @Test
    void aReboilerThatCannotBoilTheSolventIsRefused() {
        var cold = V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, 0.45, 0, 323.15, 8, 3, 2e5, 1e6);
        var failure = assertInstanceOf(V3ColumnOutcome.Failure.class, V3TestInputs.calculate(cold));
        assertEquals(V3SolverFailureCode.INFEASIBLE_SPECIFICATION, failure.code(), failure::toString);
        assertEquals(V3ColumnOutcome.SUMP_BOILING_PATH, failure.diagnostics().solvePath());
        assertEquals(0, failure.diagnostics().newtonIterations());
        assertTrue(failure.summary().startsWith("The reboiler's 1.00 MW cannot boil the sump's liquid: the feed at 50.0 °C takes "), failure::summary);
        // The bound itself: a hundredth below it is refused, a twentieth above it solves.
        double needed = V3HeatFeasibility.sumpBoiling(cold, V3ColumnProperties.of(cold)).watts();
        assertInstanceOf(V3ColumnOutcome.Failure.class, V3TestInputs.calculate(
                V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, 0.45, 0, 323.15, 8, 3, 2e5, 0.99 * needed)));
        assertCloses(solve(V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, 0.45, 0, 323.15, 8, 3, 2e5, 1.05 * needed)));
    }

    /**
     * The game's closure over trays, pressure, duty, loading and feed temperature: 216 columns, each accepted or listed with
     * its failure class; at 110 and 115 °C, taken at the richer loading, the feed flashes on its tray. Left out of the lane ({@code tools/merge-lane/left-out.txt}); run by name when the seed or the model
     * changes.
     */
    @Test
    void theGamesColdStartSolvesTheSweep() {
        var failures = new ArrayList<String>();
        var classes = new TreeMap<String, Integer>();
        int cases = 0, continued = 0;
        for (int trays : new int[] {10, 15, 20, 25}) for (double bar : new double[] {1.8, 2.0, 2.2}) for (double factor : new double[] {0.5, 1, 1.5})
            for (double loading : new double[] {0.3, 0.45}) for (double celsius : loading < 0.4 ? new double[] {95, 105} : new double[] {95, 105, 110, 115}) {
                cases++;
                var input = V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, loading, 0, 273.15 + celsius, trays, 3, bar * 1e5, factor * 7.5e6);
                var outcome = V3ColumnCalculator.calculateWithStrategy(input, V3SolveControl.UNBOUNDED, V3SolveStrategy.AGGRESSIVE, null,
                        V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO);
                if (outcome instanceof V3ColumnOutcome.Success success) {
                    assertTrue(success.result().acceptanceAudit().accepted());
                    if (success.diagnostics().solvePath().contains("stage-continuation")) continued++;
                } else if (outcome instanceof V3ColumnOutcome.Failure failure) {
                    classes.merge(failure.code().name(), 1, Integer::sum);
                    failures.add(trays + " trays, " + bar + " bar, duty x" + factor + ", loading " + loading + ", " + celsius + " °C: " + failure.code()
                            + " " + failure.summary());
                }
            }
        System.out.println("C4 sweep: " + (cases - failures.size()) + " of " + cases + " accepted, " + continued + " by the stage continuation, " + classes);
        assertTrue(failures.isEmpty(), () -> String.join("\n", failures));
    }

    private static Solved solve(V3ColumnInput input) {
        var profile = new AtomicReference<V3NeuralSeed>();
        var success = assertInstanceOf(V3ColumnOutcome.Success.class, 
                V3ColumnCalculator.calculateWithAcceptedProfile(input, V3SolveControl.UNBOUNDED, profile::set));
        var solved = new Solved(input, success.result(), profile.get(), success.diagnostics().solvePath(), success.diagnostics().newtonIterations());
        System.out.printf(Locale.ROOT, "C4: %s, %.1f MW: lean %.4f CO2 %.4f H2S, sump %.2f °C, condenser %.3f MW, %d Newton iterations, %s%n",
                V3AmineTestInputs.amineOf(input.componentBasis().componentIds()), V3ColumnCalculator.specValue(input, V3ColumnSpecification.ReboilerDuty.class) / 1e6,
                solved.loading(CARBON_DIOXIDE), solved.loading(HYDROGEN_SULFIDE), solved.stream("bottoms_liquid").temperatureKelvin() - 273.15,
                solved.result().dutyLedger().orElseThrow().condenserWatts() / 1e6, solved.iterations(), solved.path());
        return solved;
    }

    /** Accepted at the strict closure; components and energy close over the column; the sump boils; the condenser's duty is what the overhead loses. */
    private static void assertCloses(Solved solved) {
        var input = solved.input();
        var result = solved.result();
        assertTrue(result.acceptanceAudit().accepted());
        assertEquals(V3ConvergenceEvidence.MAXIMUM_LOG_FLOW_CHANGE, result.closureTolerance());
        assertTrue(result.streams().stream().noneMatch(stream -> stream.streamId().equals("distillate_liquid")));
        assertTrue(result.datasetRevision().contains(";aqueous-apparent-r1:"), result::datasetRevision);
        var overhead = solved.stream("overhead_vapor");
        var bottoms = solved.stream("bottoms_liquid");
        double[] feed = input.totalFeedFlowsMolPerSecond();
        double[] top = flows(overhead), bottom = flows(bottoms);
        for (int c = 0; c < feed.length; c++) assertEquals(feed[c], top[c] + bottom[c], 1e-6 * feed[AMINE], "component " + c);
        var ledger = result.dutyLedger().orElseThrow();
        var model = V3ColumnProperties.of(input);
        var workspace = model.newWorkspace();
        double out = overhead.molarFlowMolPerSecond() * model.molarEnthalpy(overhead.temperatureKelvin(), overhead.pressurePascal(), top, Root.VAPOR, workspace)
                + bottoms.molarFlowMolPerSecond() * model.molarEnthalpy(bottoms.temperatureKelvin(), bottoms.pressurePascal(), bottom, Root.LIQUID, workspace);
        double duty = V3ColumnCalculator.specValue(input, V3ColumnSpecification.ReboilerDuty.class);
        assertEquals(out, ledger.feedEnthalpyWatts() + duty + ledger.condenserWatts(), 1e-6 * Math.abs(ledger.feedEnthalpyWatts()), "the column's energy");
        assertEquals(V3AqueousInitializer.bubblePoint(model, bottoms.pressurePascal(), bottom, workspace), bottoms.temperatureKelvin(), 0.5, "the sump boils");
        // The top tray's vapour in, the drum's vapour and its liquid out.
        double[] rising = solved.profile().vapor()[1], vapour = solved.profile().vapor()[0], liquid = solved.profile().liquid()[0];
        double drum = input.topPressurePascal(), cold = solved.profile().temperatures()[0];
        double lost = total(vapour) * model.molarEnthalpy(cold, drum, vapour, Root.VAPOR, workspace)
                + total(liquid) * model.molarEnthalpy(cold, drum, liquid, Root.LIQUID, workspace)
                - total(rising) * model.molarEnthalpy(solved.profile().temperatures()[1], drum, rising, Root.VAPOR, workspace);
        assertEquals(lost, ledger.condenserWatts(), 1e-6 * Math.abs(ledger.feedEnthalpyWatts()), "the condenser's duty");
        assertTrue(lost < 0);
    }

    private static double[] flows(V3ColumnStreamProperties stream) {
        return stream.moleFractions().stream().mapToDouble(c -> c.moleFraction() * stream.molarFlowMolPerSecond()).toArray();
    }

    private static double total(double[] flows) { return java.util.Arrays.stream(flows).sum(); }
}
