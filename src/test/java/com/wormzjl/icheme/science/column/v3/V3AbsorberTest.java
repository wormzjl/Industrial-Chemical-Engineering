package com.wormzjl.icheme.science.column.v3;

import static com.wormzjl.icheme.science.column.v3.V3AbsorberTestInputs.CO2;
import static com.wormzjl.icheme.science.column.v3.V3AbsorberTestInputs.H2S;
import static com.wormzjl.icheme.science.column.v3.V3AbsorberTestInputs.flows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** The column without condenser and reboiler and its trays' vapour efficiencies (package A1 of batch 2026-12-25-amine-absorption), at given efficiencies. */
class V3AbsorberTest {
    record Solved(V3ColumnInput input, V3ColumnResult result, V3NeuralSeed profile, String path, int iterations) {
        V3ColumnStreamProperties stream(String id) {
            return result.streams().stream().filter(stream -> stream.streamId().equals(id)).findFirst().orElseThrow();
        }

        int index(String component) { return input.componentBasis().componentIds().indexOf(component); }

        /** Mole fraction in the treated gas. */
        double treated(String component) { return stream("overhead_vapor").moleFractions().get(index(component)).moleFraction(); }

        /** Mole fraction in the rich solvent. */
        double dissolved(String component) { return stream("bottoms_liquid").moleFractions().get(index(component)).moleFraction(); }

        /** Moles of a gas per mole of amine in the rich solvent. */
        double loading(String gas) { return dissolved(gas) / dissolved(V3AmineTestInputs.amineOf(input.componentBasis().componentIds())); }

        double celsius(int node) { return profile.temperatures()[node] - 273.15; }

        double hottest() { return Arrays.stream(profile.temperatures()).max().orElseThrow() - 273.15; }
    }

    /**
     * 3 % of hydrogen sulfide at 50 bar into MDEA. By hand 1.05 MW of absorption heats the solvent by about 10 K. Calculated: 2.3
     * ppm left, the lean solvent's own equilibrium with the gas, a rich loading of 0.299 at 56.6 °C, and the gas's
     * condensation and heat put a maximum of 62 °C on the last tray.
     */
    @Test
    void hydrogenSulfideGoesIntoMdeaFromARecycleGas() {
        var solved = solve(V3AbsorberTestInputs.with(V3AbsorberTestInputs.recycleGas(0), 0, 0.87));
        assertCloses(solved);
        assertEquals("cold/absorber/fine-fd/absorber/feeds-2", solved.path());
        assertEquals(2.3e-6, solved.treated(H2S), 0.3e-6);
        assertEquals(0.299, solved.loading(H2S), 0.002);
        assertEquals(56.6, solved.celsius(11), 0.5);
        assertEquals(62.1, solved.hottest(), 0.5);
        assertEquals(50.0, solved.celsius(1), 0.2);
        // The model's Henry constants in 45 wt% MDEA are 10 GPa for hydrogen and 0.77 GPa for methane; in water methane's is 5.2.
        assertEquals(5.0e-4, solved.dissolved("Hydrogen"), 0.3e-4);
        assertEquals(5.0e-4, solved.dissolved("Methane"), 0.3e-4);
    }

    /** The same at equilibrium stages: the same gas, limited by the lean solvent, and the same rich solvent, whose balance does not know the trays. */
    @Test
    void equilibriumStagesReachTheLeanSolventsLimit() {
        var stages = solve(V3AbsorberTestInputs.recycleGas(0));
        var trays = solve(V3AbsorberTestInputs.with(V3AbsorberTestInputs.recycleGas(0), 0, 0.87));
        assertCloses(stages);
        assertTrue(stages.treated(H2S) <= trays.treated(H2S));
        assertEquals(stages.treated(H2S), trays.treated(H2S), 0.01 * stages.treated(H2S));
        assertEquals(stages.celsius(11), trays.celsius(11), 0.05);
        assertTrue(stages.hottest() < trays.hottest() - 4);
        // Efficiencies of 1 on the trays leave only the sump apart, which absorbs nothing.
        var full = solve(V3AbsorberTestInputs.with(V3AbsorberTestInputs.recycleGas(0), 0, 1));
        assertCloses(full);
        assertEquals(stages.treated(H2S), full.treated(H2S), 0.01 * stages.treated(H2S));
    }

    /** 3 % of carbon dioxide beside the hydrogen sulfide, at 4 % efficiency a tray: a third is absorbed, and the hydrogen sulfide is still ppm. */
    @Test
    void mdeaPassesMostOfTheCarbonDioxide() {
        var solved = solve(V3AbsorberTestInputs.with(V3AbsorberTestInputs.recycleGas(30), 0.04, 0.87));
        assertCloses(solved);
        assertEquals(5.9e-6, solved.treated(H2S), 0.6e-6);
        double left = solved.profile().vapor()[1][solved.index(CO2)];
        assertEquals(1.0 / 3, 1 - left / 30, 0.02);
        assertEquals(61.7, solved.celsius(11), 0.5);
        // At equilibrium stages the solvent takes nearly all of it, and there is no selectivity.
        assertTrue(solve(V3AbsorberTestInputs.recycleGas(30)).profile().vapor()[1][solved.index(CO2)] < 3);
    }

    /**
     * Carbon dioxide at 2 bar into MEA. By hand, at an efficiency of 0.2 and no pressure over the solvent, 1.2 % of it is left.
     * Calculated: 9 %. The heat of absorption boils water off the hot trays and it condenses on the cool ones above, 36 mol/s of
     * it in 90 of nitrogen, so the middle stands at 89 °C, where the solvent holds the gas back. At equilibrium stages 0.07 % is left.
     */
    @Test
    void carbonDioxideGoesIntoMeaOverATemperatureBulge() {
        var solved = solve(V3AbsorberTestInputs.with(V3AbsorberTestInputs.flueGas(), 0.2, 0));
        assertCloses(solved);
        assertEquals(0.0915, solved.profile().vapor()[1][solved.index(CO2)] / 10, 0.005);
        assertEquals(88.7, solved.hottest(), 0.5);
        assertEquals(53.1, solved.celsius(21), 0.5);
        assertEquals(0.10, solved.treated("Water"), 0.005);
        var stages = solve(V3AbsorberTestInputs.flueGas());
        assertCloses(stages);
        assertEquals(6.9e-4, stages.profile().vapor()[1][solved.index(CO2)] / 10, 0.5e-4);
        assertEquals(0.453, stages.loading(CO2), 0.003);
        assertEquals(78.7, stages.hottest(), 0.5);
    }

    /** Ammonia that the gas brings goes into the solvent whole, on the last trays, where most of it stands as ammonium; the sulfide goes as before. */
    @Test
    void ammoniaInTheGasGoesIntoTheAmine() {
        var plain = V3AbsorberTestInputs.recycleGas(0);
        var ids = new ArrayList<>(plain.componentBasis().componentIds());
        ids.add("Ammonia");
        double[] solvent = Arrays.copyOf(plain.feedComponentMolarFlowsMolPerSecond(), ids.size()), gas = Arrays.copyOf(plain.furtherFeeds().getFirst().flows(), ids.size());
        gas[ids.size() - 1] = 0.1;
        var input = V3AbsorberTestInputs.absorber(new V3ComponentBasis(ids), solvent, 50, gas, 45, 10, 50, V3AbsorberTestInputs.DROP, V3Chemistry.WATER);
        var cold = solve(input);
        assertCloses(cold);
        int ammonia = ids.size() - 1;
        assertTrue(cold.profile().vapor()[1][ammonia] < 1e-6 * 0.1, "none in the treated gas");
        assertEquals(solve(plain).treated(H2S), cold.treated(H2S), 0.02 * cold.treated(H2S));
        gas[ammonia] = 0.103;
        var more = V3AbsorberTestInputs.absorber(new V3ComponentBasis(ids), solvent, 50, gas, 45, 10, 50, V3AbsorberTestInputs.DROP, V3Chemistry.WATER);
        var warm = assertInstanceOf(V3ColumnOutcome.Success.class, V3ColumnCalculator.calculateWithStrategy(more, V3SolveControl.UNBOUNDED, V3SolveStrategy.AGGRESSIVE,
                cold.profile(), V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO));
        assertTrue(warm.diagnostics().solvePath().startsWith("warm/"), warm.diagnostics().solvePath());
        assertEquals(0.103, warm.result().warmSeed().orElseThrow().liquid()[11][ammonia], 1e-6);
    }

    /** Propane into an oil, no chemistry: Kremser's share at the solved mean absorption factor over the eight trays and the sump. */
    @Test
    void propaneGoesIntoAnOilAfterKremser() {
        var solved = solve(V3AbsorberTestInputs.oil());
        assertTrue(solved.result().acceptanceAudit().accepted());
        int propane = solved.index("Propane"), stages = 9;
        double logarithm = 0;
        for (int n = 1; n <= stages; n++) {
            double[] liquid = solved.profile().liquid()[n], vapor = solved.profile().vapor()[n];
            // L / (K V) with K = (v / V) / (l / L).
            logarithm += DeterministicMath.log(liquid[propane] / vapor[propane]);
        }
        double factor = DeterministicMath.exp(logarithm / stages), power = DeterministicMath.pow(factor, stages + 1);
        assertEquals((power - factor) / (power - 1), 1 - solved.profile().vapor()[1][propane] / 10, 0.05);
        assertEquals(0.796, 1 - solved.profile().vapor()[1][propane] / 10, 0.005);
        assertBalances(solved);
    }

    /** The rows' two ends on the reference: an efficiency of 1 is the equilibrium row, one of 0 hands the vapour from below on. */
    @Test
    void theEndsOfTheEfficiencyAreEquilibriumAndPassing() {
        var given = V3AbsorberTestInputs.with(V3AbsorberTestInputs.flueGas(), 0.2, 0);
        var state = solve(given).profile().stateFor(V3ColumnProblemResolver.resolve(given, V3CondenserPhaseBranch.VAPOR_ONLY));
        int gas = given.componentBasis().componentIds().indexOf(CO2);
        double[] equilibrium = rows(given.withTrayEfficiencies(null), state, gas), full = rows(V3AbsorberTestInputs.with(given, 1, 0), state, gas),
                none = rows(V3AbsorberTestInputs.with(given, 0, 0), state, gas), own = rows(given, state, gas);
        for (int tray = 1; tray <= 20; tray++) {
            assertEquals(equilibrium[tray], full[tray], "the equilibrium row itself");
            double[] leaving = fractions(state, tray), entering = fractions(state, tray + 1);
            // The least efficiency of a tray is 1e-6, and K x of the carbon dioxide is under the entering share.
            assertEquals(DeterministicMath.log(leaving[gas] / entering[gas]), none[tray], 1.1e-6);
            assertEquals(0, own[tray], 1e-8);
            // The row itself: the tray goes a fifth of the way from the entering vapour to K x.
            double held = leaving[gas] * DeterministicMath.exp(-equilibrium[tray]);
            assertEquals(0.2, (entering[gas] - leaving[gas]) / (entering[gas] - held), 1e-6);
        }
        // The sump bubbles nothing: its vapour is the gas as fed, which is a tenth carbon dioxide.
        assertEquals(DeterministicMath.log(fractions(state, 21)[gas] / 0.1), own[21], 1e-12);
    }

    /**
     * The first finding of the absorber's review. At equilibrium stages the solvent without acid gas leaves no carbon dioxide point
     * in the vapour of the upper trays; at an efficiency of 0.3 a tray passes 70 % of what rises to it. From the equilibrium trays, by
     * the route's own steps and by warm requests, the column is the one of the direct start, which never lost a point: 2.1e-4 mol/s
     * of 10 are left. Before, the tray without a vapour point took all of the gas, and none was left.
     */
    @Test
    void anEfficiencyPassesAGasOnThroughATrayThatHadLostIt() {
        var stages = lean(30);
        var given = V3AbsorberTestInputs.with(stages, 0.3, 0);
        var direct = solve(given);
        assertCloses(direct);
        assertEquals("cold/absorber/fine-fd/absorber/feeds-2", direct.path());
        int gas = direct.index(CO2);
        double left = direct.profile().vapor()[0][gas];
        assertEquals(2.1e-4, left, 0.1e-4);
        // Kremser's own figure for a solvent that holds nothing back: each tray passes (1 - E) on.
        assertEquals(DeterministicMath.pow(0.7, 30) * 10, left, 0.15 * left);

        V3NeuralSeed seed = solve(stages).profile();
        assertTrue(Arrays.stream(seed.vapor()).skip(1).filter(tray -> tray[gas] == 0).count() > 20, "the upper trays hold no vapour point");
        for (int step = 1; step <= 4; step++) {
            var warm = assertInstanceOf(V3ColumnOutcome.Success.class, V3ColumnCalculator.calculateWithStrategy(
                    given.withTrayEfficiencies(given.trayEfficiencies().fromEquilibrium(step / 4.0)), V3SolveControl.UNBOUNDED, V3SolveStrategy.DRIFT_SPEC,
                    seed, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO));
            seed = warm.result().warmSeed().orElseThrow();
        }
        assertEquals(left, seed.vapor()[0][gas], 1e-6 * left);

        var pass = V3AbsorberRoute.byEfficiency(given, V3ColumnProperties.of(given), V3SolveControl.UNBOUNDED, V3SolvePolicy.OFF, new CondenserAttempts());
        assertNotNull(pass, "the route answers from equilibrium trays");
        assertTrue(pass.audit().accepted());
        assertEquals("cold/absorber/efficiency-continuation/fine-fd", pass.solvePath());
        assertEquals(left, pass.attempt().state().vaporFlow(0, gas), 1e-6 * left);
    }

    /** The implied flows of the absent-phase rules are the residual's own row: where both phases stand, they give the state back. */
    @Test
    void theImpliedFlowsAreTheRowsOwn() {
        var given = V3AbsorberTestInputs.with(V3AbsorberTestInputs.flueGas(), 0.2, 0);
        var problem = V3ColumnProblemResolver.resolve(given, V3CondenserPhaseBranch.VAPOR_ONLY);
        var state = solve(given).profile().stateFor(problem);
        var model = V3ColumnProperties.of(given);
        var ratios = V3StageEquilibriumRatios.of(problem, model, state, model.newWorkspace());
        for (int node = 1; node <= 20; node++) for (int c = 0; c < state.componentCount(); c++) {
            double liquid = state.liquidFlow(node, c), vapor = state.vaporFlow(node, c), below = state.vaporFlow(node + 1, c);
            assertEquals(1, ratios.node(node).impliedVaporFlowMolPerSecond(c, liquid, below) / vapor, 1e-7, node + "/" + c);
            assertEquals(1, ratios.node(node).liquidShareMolPerSecond(c, liquid + vapor, below) / liquid, 1e-6, node + "/" + c);
        }
    }

    /** A rung that ends on anything but a cancellation is a rung that failed; the request's own failure is the one published. */
    @Test
    void aRungThatThrowsIsARungThatFailed() {
        assertNull(V3AqueousRoute.fallback(() -> { throw new IllegalArgumentException("no seed"); }));
        assertNull(V3AqueousRoute.fallback(() -> { throw new InitializationFailure("no seed", null); }));
        assertNull(V3AqueousRoute.fallback(() -> null));
        assertThrows(CancellationException.class, () -> V3AqueousRoute.fallback(() -> { throw new CancellationException(); }));
    }

    /**
     * T1 of batch 2026-12-25-amine-absorption's {@code ABSORBER_EQUIPMENT_REVIEW.md}: a diesel hydrotreater's gas at 45 °C on 1.35 kg/s of 45 wt% MDEA at
     * 35 °C. The seed reads its ratios against the gas that is there, so the hydrogen passes the trays in it and the column starts from it at once; against the
     * vapour the lean solvent gives by itself, none at 47 bar, a seed held the hydrogen in the solvent.
     */
    @Test
    void theSeedReadsTheGasAboveTheSolvent() {
        double amine = 0.45 * 1.35 / 0.119163;
        for (double celsius : new double[] {25, 35, 45, 55}) {
            var input = V3AbsorberTestInputs.with(V3AbsorberTestInputs.amine(V3AbsorberTestInputs.MDEA, flows(0.55 * 1.35 / 0.0180153, amine, 0, 0.005 * amine, 0, 0, 0), celsius,
                    flows(0.65, 0, 0, 1.528, 0.8, 262, 0), 45, 15, 47), 0.04, 0.87);
            var problem = V3ColumnProblemResolver.resolve(input, V3CondenserPhaseBranch.VAPOR_ONLY);
            var seed = V3AbsorberRoute.seed(problem, V3ColumnProperties.of(input));
            int hydrogen = input.componentBasis().componentIds().indexOf("Hydrogen"), water = input.componentBasis().componentIds().indexOf("Water");
            for (int node = 1; node <= 16; node++) {
                assertEquals(262, seed.vaporFlow(node, hydrogen), 0.5, "hydrogen passes tray " + node);
                assertTrue(seed.liquidFlow(node, hydrogen) < 0.1, "hydrogen in the solvent of tray " + node + ": " + seed.liquidFlow(node, hydrogen));
                assertTrue(seed.vaporFlow(node, water) < 2, "water over tray " + node + ": " + seed.vaporFlow(node, water));
            }
            var solved = solve(input);
            assertEquals("cold/absorber/fine-fd/absorber/feeds-2", solved.path());
            System.out.printf(Locale.ROOT, "A1 solvent at %.0f °C: %d Newton iterations, %.2f ppm left%n", celsius, solved.iterations(), 1e6 * solved.treated(H2S));
        }
    }

    /** Nitrogen with 10 % of carbon dioxide on twice the MEA it needs, without any acid gas in it. */
    private static V3ColumnInput lean(int trays) {
        double amine = 10 / 0.3 * 2, water = amine * 61.083 * (1 / 0.3 - 1) / 18.0153;
        return V3AbsorberTestInputs.amine(V3AbsorberTestInputs.MEA, flows(water, amine, 0, 0, 0, 0, 0), 40, flows(0, 0, 10, 0, 0, 0, 90), 40, trays, 2);
    }

    /**
     * A regenerator with efficiencies. Its trays below the feed are pinched at the feed's loading and its reboiler boils to
     * equilibrium, so the steam sets the lean loading and the trays only the length of the hot front: at a quarter of the
     * efficiency the lean loading moves by 0.001 and tray 10 is hotter.
     */
    @Test
    void aRegeneratorTakesEfficienciesToo() {
        var plain = V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, 0.45, 0, 373.15, 16, 3, 2e5, 7.5e6);
        var stages = solve(plain);
        double before = 0;
        for (double efficiency : new double[] {1, 0.5, 0.25}) {
            var solved = solve(plain.withTrayEfficiencies(V3TrayEfficiencies.uniform(List.of(CO2), 16, efficiency)));
            assertTrue(solved.result().acceptanceAudit().accepted());
            assertEquals(stages.loading(CO2), solved.loading(CO2), efficiency == 1 ? 1e-7 : 0.0015);
            assertTrue(solved.celsius(10) > before);
            before = solved.celsius(10);
        }
        assertTrue(before > stages.celsius(10) + 3);
    }

    /** The two feeds are the column's only liquid and vapour: one that lacks a phase refuses the request before any solve. */
    @Test
    void anAbsorberWithoutSolventOrGasIsRefused() {
        var input = V3AbsorberTestInputs.recycleGas(0);
        var gas = input.furtherFeeds().getFirst();
        var noSolvent = V3AbsorberTestInputs.absorber(input.componentBasis(), gas.flows(), 45, gas.flows(), 45, 10, 50, 700, input.chemistry());
        var noGas = V3AbsorberTestInputs.absorber(input.componentBasis(), input.feedComponentMolarFlowsMolPerSecond(), 50,
                input.feedComponentMolarFlowsMolPerSecond(), 50, 10, 50, 700, input.chemistry());
        for (var refused : List.of(noSolvent, noGas)) {
            var failure = assertInstanceOf(V3ColumnOutcome.Failure.class, V3TestInputs.calculate(refused));
            assertEquals(V3SolverFailureCode.INFEASIBLE_SPECIFICATION, failure.code(), failure::toString);
            assertEquals(0, failure.diagnostics().newtonIterations());
            assertTrue(failure.summary().startsWith(refused == noSolvent ? "V3 absorber has no solvent" : "V3 absorber has no gas"), failure::summary);
        }
        // Both feeds of a column of no tray enter its sump.
        var noTray = V3Admission.absorberFeeds(V3AbsorberTestInputs.absorber(input.componentBasis(), input.feedComponentMolarFlowsMolPerSecond(), 50, gas.flows(), 45,
                0, 50, 700, input.chemistry()), V3ColumnProperties::of);
        assertEquals("V3 absorber has no tray", noTray.summary());
        assertEquals(V3SolverFailureCode.INFEASIBLE_SPECIFICATION, noTray.code());
    }

    /** A set diameter corrects the pressures by the trays' own drop; a solved column is the start of one with 5 % more gas. */
    @Test
    void aSetDiameterAndAWarmStartSolve() {
        var input = V3AbsorberTestInputs.with(V3AbsorberTestInputs.recycleGas(0), 0, 0.87).copy().diameter(2.0).build();
        var solved = solve(input);
        assertCloses(solved);
        var trays = solved.result().trayHydraulics().orElseThrow();
        assertTrue(trays.residualMismatchFraction() < 0.1, trays::toString);
        var gas = input.furtherFeeds().getFirst();
        var more = input.withFurtherFeeds(List.of(new V3FeedSpec(gas.stageNumber(), gas.temperatureKelvin(),
                Arrays.stream(gas.flows()).map(flow -> 1.05 * flow).toArray())));
        var warm = assertInstanceOf(V3ColumnOutcome.Success.class, V3ColumnCalculator.calculateWithStrategy(more, V3SolveControl.UNBOUNDED,
                V3SolveStrategy.AGGRESSIVE, solved.profile(), V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO));
        assertTrue(warm.diagnostics().solvePath().startsWith("warm/"), warm.diagnostics().solvePath());
    }

    /**
     * The game's closure over trays, pressure, amine, solvent rate, gas temperature, lean loading and gas: 1,296 absorbers, each
     * accepted or listed with its failure class. The gases are 3 % of hydrogen sulfide, the same with 3 % of carbon dioxide, and
     * 10 % of carbon dioxide in nitrogen. Left out of the lane ({@code tools/merge-lane/left-out.txt}); run by name when the seed
     * or the model changes.
     */
    @Test
    void theGamesColdStartSolvesTheSweep() {
        var failures = new ArrayList<String>();
        var classes = new TreeMap<String, Integer>();
        var iterations = new ArrayList<Integer>();
        int cases = 0;
        var solvents = List.of(V3AmineTestInputs.MEA, V3AmineTestInputs.DEA, V3AmineTestInputs.MDEA);
        double[] carbonDioxide = {0.2, 0.1, 0.04};
        for (int s = 0; s < 3; s++) for (int gas = 0; gas < 3; gas++) for (int trays : new int[] {6, 10, 20}) for (double bar : new double[] {5, 20, 50, 70})
            for (double rate : new double[] {0.5, 1, 1.5}) for (double celsius : new double[] {30, 50})
                for (double loading : gas == 2 && s == 0 ? new double[] {0.15, 0.25} : new double[] {0.005, 0.05}) {
                    cases++;
                    // The amine that takes the acid gas to a loading of 0.30.
                    double amine = (gas == 0 ? 30 : gas == 1 ? 60 : 100) / 0.30 * rate;
                    double water = amine * solvents.get(s).grams() * (1 / solvents.get(s).massFraction() - 1) / 18.0153;
                    double[] lean = flows(water, amine, gas == 2 ? loading * amine : 0, gas == 2 ? 0 : loading * amine, 0, 0, 0);
                    double[] raw = gas == 2 ? flows(0, 0, 100, 0, 0, 0, 900) : flows(0, 0, gas == 1 ? 30 : 0, 30, 100, 870, 0);
                    var outcome = V3ColumnCalculator.calculateWithStrategy(V3AbsorberTestInputs.with(V3AbsorberTestInputs.amine(solvents.get(s).amine(),
                            lean, 45, raw, celsius, trays, bar), carbonDioxide[s], 0.87), V3SolveControl.UNBOUNDED, V3SolveStrategy.AGGRESSIVE, null,
                            V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO);
                    if (outcome instanceof V3ColumnOutcome.Success success) {
                        assertTrue(success.result().acceptanceAudit().accepted());
                        classes.merge(success.diagnostics().solvePath(), 1, Integer::sum);
                        iterations.add(success.diagnostics().newtonIterations());
                    } else if (outcome instanceof V3ColumnOutcome.Failure failure) {
                        classes.merge(failure.code().name(), 1, Integer::sum);
                        failures.add(solvents.get(s).amine() + ", gas " + gas + ", " + trays + " trays, " + bar + " bar, solvent x" + rate + ", " + celsius
                                + " °C, loading " + loading + ": " + failure.code() + " " + failure.summary());
                    }
                }
        iterations.sort(null);
        System.out.println("A1 sweep: " + (cases - failures.size()) + " of " + cases + " accepted, median " + iterations.get(iterations.size() / 2)
                + " and at most " + iterations.getLast() + " Newton iterations, " + classes);
        assertTrue(failures.isEmpty(), () -> String.join("\n", failures));
    }

    static Solved solve(V3ColumnInput input) {
        var profile = new AtomicReference<V3NeuralSeed>();
        var success = assertInstanceOf(V3ColumnOutcome.Success.class,
                V3ColumnCalculator.calculateWithAcceptedProfile(input, V3SolveControl.UNBOUNDED, profile::set));
        var solved = new Solved(input, success.result(), profile.get(), success.diagnostics().solvePath(), success.diagnostics().newtonIterations());
        System.out.printf(Locale.ROOT, "A1: %d trays, %.0f bar: hottest %.2f °C, sump %.2f °C, %d Newton iterations, %s%n", input.stageCount(),
                input.topPressurePascal() / 1e5, solved.hottest(), solved.celsius(input.stageCount() + 1), solved.iterations(), solved.path());
        return solved;
    }

    /** Accepted at the strict closure, on the amine's chemistry, and balanced. */
    static void assertCloses(Solved solved) {
        assertTrue(solved.result().acceptanceAudit().accepted());
        assertEquals(V3ConvergenceEvidence.MAXIMUM_LOG_FLOW_CHANGE, solved.result().closureTolerance());
        assertTrue(solved.result().datasetRevision().contains(";aqueous-apparent-r1:"));
        assertBalances(solved);
    }

    /** The treated gas and the rich solvent are the only products; components and enthalpy close over them, with no duty anywhere. */
    private static void assertBalances(Solved solved) {
        var input = solved.input();
        assertEquals(List.of("overhead_vapor", "bottoms_liquid"), solved.result().streams().stream().map(V3ColumnStreamProperties::streamId).toList());
        assertEquals(0, total(solved.profile().liquid()[0]), "no liquid at the top");
        assertEquals(solved.profile().temperatures()[1], solved.profile().temperatures()[0]);
        double[] feed = input.totalFeedFlowsMolPerSecond(), top = moles(solved.stream("overhead_vapor")), bottom = moles(solved.stream("bottoms_liquid"));
        for (int c = 0; c < feed.length; c++) assertEquals(feed[c], top[c] + bottom[c], 1e-8 * total(feed), "component " + c);
        var ledger = solved.result().dutyLedger().orElseThrow();
        assertEquals(0, ledger.reboilerWatts());
        assertEquals(0, ledger.condenserWatts(), 1e-6 * Math.abs(ledger.feedEnthalpyWatts()));
        var model = V3ColumnProperties.of(input);
        var workspace = model.newWorkspace();
        var treated = solved.stream("overhead_vapor");
        var rich = solved.stream("bottoms_liquid");
        double out = total(top) * model.molarEnthalpy(treated.temperatureKelvin(), treated.pressurePascal(), top, Root.VAPOR, workspace)
                + total(bottom) * model.molarEnthalpy(rich.temperatureKelvin(), rich.pressurePascal(), bottom, Root.LIQUID, workspace);
        assertEquals(ledger.feedEnthalpyWatts(), out, 1e-6 * Math.abs(out), "the column's energy");
    }

    /** The equilibrium rows of one component by tray, on {@code state}. */
    private static double[] rows(V3ColumnInput input, V3DryMeshState state, int component) {
        var problem = V3ColumnProblemResolver.resolve(input, V3CondenserPhaseBranch.VAPOR_ONLY);
        var model = V3ColumnProperties.of(input);
        var feed = V3ProcessFeeds.flash(problem, model, input.feeds().getFirst());
        var residual = new V3MeshResidualEvaluator(problem, model, feed.referenceMolarEnthalpyJoulesPerMol()).evaluate(state, model.newWorkspace());
        double[] rows = new double[input.stageCount() + 2];
        var ids = problem.degreeOfFreedomLedger().equationIds();
        for (int row = 0; row < ids.length; row++) {
            if (ids[row].family() == V3DegreeOfFreedomLedger.EquationFamily.VAPOR_LIQUID_EQUILIBRIUM && ids[row].component() == component) {
                rows[ids[row].node()] = residual.physicalValue(row);
            }
        }
        return rows;
    }

    private static double[] fractions(V3DryMeshState state, int node) {
        double[] fractions = new double[state.componentCount()];
        double total = 0;
        for (int c = 0; c < fractions.length; c++) total += state.vaporFlow(node, c);
        for (int c = 0; c < fractions.length; c++) fractions[c] = state.vaporFlow(node, c) / total;
        return fractions;
    }

    private static double[] moles(V3ColumnStreamProperties stream) {
        return stream.moleFractions().stream().mapToDouble(c -> c.moleFraction() * stream.molarFlowMolPerSecond()).toArray();
    }

    private static double total(double[] flows) { return Arrays.stream(flows).sum(); }
}
