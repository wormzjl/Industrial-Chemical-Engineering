package com.wormzjl.icheme.science.column.v3;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.column.v3.V3AmineTestInputs.Solvent;
import com.wormzjl.icheme.science.column.v3.thermo.V3AmineProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3FeedPhase;
import com.wormzjl.icheme.science.column.v3.thermo.V3FugacityResult;
import com.wormzjl.icheme.science.column.v3.thermo.V3PengRobinsonThermo;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoDerivatives;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoWorkspace;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.AmineTestCatalog;
import com.wormzjl.icheme.science.solute.AmineLaw;
import com.wormzjl.icheme.science.solute.AmineLaw.Species;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import com.wormzjl.icheme.science.thermo.TraceTruncationPolicy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * The property model of an aqueous amine column (package C2 of batch 2026-12-25-amine-absorption): its gas fugacities are the
 * law's, its enthalpy the network's on the true composition, its flash its own fugacities', and it is smooth and finite over
 * the states a column visits.
 */
class V3AminePropertiesTest {
    private static final double PASCAL = 2.0e5, WATER_KG_PER_MOL = 0.0180153;
    private static final int WATER = 0, AMINE = 1, CARBON_DIOXIDE = 2, HYDROGEN_SULFIDE = 3, METHANE = 4;
    private static final List<Solvent> SOLVENTS = List.of(V3AmineTestInputs.MEA, V3AmineTestInputs.DEA);

    private static V3ColumnInput input(Solvent solvent) {
        return V3AmineTestInputs.regenerator(solvent, 30.0, 0.45, 0.05, 373.15, 20, 3, PASCAL, 7.5e6);
    }

    private static V3AmineProperties model(Solvent solvent) { return V3AmineTestInputs.in(() -> V3AmineProperties.of(input(solvent))); }

    private static double[] normalized(double[] amounts) {
        double total = Arrays.stream(amounts).sum();
        return Arrays.stream(amounts).map(amount -> amount / total).toArray();
    }

    @Test
    void theGasFugacitiesAreTheLaws() {
        for (Solvent solvent : SOLVENTS) {
            var law = solvent == V3AmineTestInputs.MEA ? AmineLaw.MEA : AmineLaw.DEA;
            var model = model(solvent);
            var workspace = model.newWorkspace();
            var state = new AmineLaw.State();
            for (double celsius : new double[] {40, 80, 120}) for (double carbon : new double[] {0.1, 0.3, 0.5}) for (double sulfur : new double[] {0, 0.1, 0.3}) {
                double[] x = normalized(solvent.moles(carbon, sulfur, 0));
                double kelvin = 273.15 + celsius, kilograms = x[WATER] * WATER_KG_PER_MOL;
                var liquid = model.fugacity(kelvin, PASCAL, x, Root.LIQUID, workspace);
                AmineLaw.solve(law, kelvin, x[AMINE] / kilograms, x[CARBON_DIOXIDE] / kilograms, x[HYDROGEN_SULFIDE] / kilograms, state);
                String at = solvent.amine() + " " + celsius + " °C, " + carbon + ", " + sulfur;
                assertEquals(state.carbonDioxidePascal, fugacity(liquid, x, CARBON_DIOXIDE), 1e-12 * state.carbonDioxidePascal, at);
                if (sulfur > 0) assertEquals(state.hydrogenSulfidePascal, fugacity(liquid, x, HYDROGEN_SULFIDE), 1e-12 * state.hydrogenSulfidePascal, at);
            }
        }
    }

    private static double fugacity(V3FugacityResult phase, double[] x, int component) {
        return Math.exp(phase.logFugacityCoefficient(component)) * x[component] * PASCAL;
    }

    /** The apparent liquid's enthalpy is the network's on the true composition, which this test splits by the plan's formula. */
    @Test
    void theLiquidsEnthalpyIsTheNetworksOnTheTrueComposition() {
        for (Solvent solvent : SOLVENTS) {
            var model = model(solvent);
            var workspace = model.newWorkspace();
            var ids = new ArrayList<>(solvent.basis().componentIds());
            ids.addAll(List.of(V3Chemistry.boundCarbonDioxide(solvent.amine()), V3Chemistry.boundHydrogenSulfide(solvent.amine()), "Nitrogen"));
            ids.remove("Water");
            var network = FluidThermodynamics.forNetwork(AmineTestCatalog.view(ids), AmineTestCatalog.PACKAGE_ID);
            var order = network.components();
            var state = new AmineLaw.State();
            var law = solvent == V3AmineTestInputs.MEA ? AmineLaw.MEA : AmineLaw.DEA;
            for (double celsius : new double[] {40, 80, 120}) for (double carbon : new double[] {0.1, 0.45}) for (double sulfur : new double[] {0.05, 0.3}) {
                double kelvin = 273.15 + celsius;
                double[] x = normalized(solvent.moles(carbon, sulfur, 1e-4));
                double kilograms = x[WATER] * WATER_KG_PER_MOL;
                AmineLaw.solve(law, kelvin, x[AMINE] / kilograms, x[CARBON_DIOXIDE] / kilograms, x[HYDROGEN_SULFIDE] / kilograms, state);
                double boundCarbon = x[CARBON_DIOXIDE] - state.molality(Species.CARBON_DIOXIDE) * kilograms;
                double boundSulfur = x[HYDROGEN_SULFIDE] - state.molality(Species.HYDROGEN_SULFIDE) * kilograms;
                double[] amounts = new double[order.size()];
                for (int c = 0; c < x.length; c++) amounts[order.indexOf(solvent.basis().componentIds().get(c))] = x[c];
                amounts[order.indexOf(solvent.amine())] -= boundCarbon + boundSulfur;
                amounts[order.indexOf("CarbonDioxide")] -= boundCarbon;
                amounts[order.indexOf("HydrogenSulfide")] -= boundSulfur;
                amounts[order.indexOf(V3Chemistry.boundCarbonDioxide(solvent.amine()))] = boundCarbon;
                amounts[order.indexOf(V3Chemistry.boundHydrogenSulfide(solvent.amine()))] = boundSulfur;
                double expected = network.state(kelvin, PASCAL, new double[amounts.length], new double[amounts.length], amounts).enthalpy();
                assertEquals(expected, model.molarEnthalpy(kelvin, PASCAL, x, Root.LIQUID, workspace), 1e-9 * Math.abs(expected),
                        solvent.amine() + " " + celsius + " °C, " + carbon + ", " + sulfur);
            }
        }
    }

    /**
     * The heat of absorption is in the bound compounds' records: what a mole of gas adds to the solution at 80 °C and loading
     * 0.3, less its ideal gas's enthalpy. Measured on the records of candidate H: -90.6 and -89.7 kJ/mol for MEA with carbon
     * dioxide and hydrogen sulfide, -39.3 and -38.8 for DEA; they move with package K1's enthalpy offsets.
     */
    @Test
    void theHeatOfAbsorptionIsTheRecords() {
        double[][] measured = {{-90.6e3, -89.7e3}, {-39.3e3, -38.8e3}};
        for (int s = 0; s < SOLVENTS.size(); s++) {
            Solvent solvent = SOLVENTS.get(s);
            var model = model(solvent);
            var workspace = model.newWorkspace();
            for (int gas : new int[] {CARBON_DIOXIDE, HYDROGEN_SULFIDE}) {
                double[] pure = new double[5];
                pure[gas] = 1;
                double heat = (perAmine(model, solvent, gas, 0.31, workspace) - perAmine(model, solvent, gas, 0.30, workspace)) / 0.01
                        - model.molarEnthalpy(353.15, 1.0, pure, Root.VAPOR, workspace);
                assertEquals(measured[s][gas - CARBON_DIOXIDE], heat, 2.0e3, solvent.amine() + " " + gas);
            }
        }
    }

    private static double perAmine(V3AmineProperties model, Solvent solvent, int gas, double loading, V3ThermoWorkspace workspace) {
        double[] x = normalized(solvent.moles(gas == CARBON_DIOXIDE ? loading : 0, gas == CARBON_DIOXIDE ? 0 : loading, 0));
        return model.molarEnthalpy(353.15, PASCAL, x, Root.LIQUID, workspace) / x[AMINE];
    }

    /** Loaded solutions between 100 and 125 °C, and a regenerator's overhead at 50 °C: water, gas and a trace of amine. */
    @Test
    void theFlashAgreesWithTheFugacities() {
        var mea = V3AmineTestInputs.MEA;
        double[][] mixtures = {mea.moles(0.5, 0, 0), mea.moles(0.3, 0, 0), mea.moles(0.5, 0, 0), mea.moles(0.1, 0, 0),
                mea.moles(0.4, 0.1, 0.05), {0.6, 1e-5, 0.39999, 0, 0}, {0.6, 1e-5, 0.3, 0.09999, 0}};
        double[] celsius = {100, 122, 120, 125, 110, 50, 50};
        var model = model(mea);
        var workspace = model.newWorkspace();
        for (int m = 0; m < mixtures.length; m++) {
            double[] z = normalized(mixtures[m]);
            double kelvin = 273.15 + celsius[m];
            var flash = model.flashTP(kelvin, PASCAL, z, workspace);
            assertEquals(V3FeedPhase.TWO_PHASE, flash.phase(), "mixture " + m);
            double[] x = flash.liquidComposition(), y = flash.vaporComposition();
            var liquid = model.fugacity(kelvin, PASCAL, x, Root.LIQUID, workspace);
            var vapor = model.fugacity(kelvin, PASCAL, y, Root.VAPOR, workspace);
            for (int c = 0; c < z.length; c++) {
                assertEquals(z[c], (1 - flash.vaporFraction()) * x[c] + flash.vaporFraction() * y[c], 1e-12);
                if (z[c] == 0) continue;
                assertEquals(Math.log(y[c]) + vapor.logFugacityCoefficient(c), Math.log(x[c]) + liquid.logFugacityCoefficient(c), 1e-10,
                        "mixture " + m + ", component " + c);
            }
            assertEquals((1 - flash.vaporFraction()) * liquid.molarEnthalpyJoulesPerMol()
                    + flash.vaporFraction() * vapor.molarEnthalpyJoulesPerMol(), flash.molarEnthalpyJoulesPerMol(), 1e-6);
        }
        assertEquals(V3FeedPhase.LIQUID, model.flashTP(323.15, PASCAL, mea.moles(0.45, 0, 0), workspace).phase());
        assertEquals(V3FeedPhase.VAPOR, model.flashTP(400.0, PASCAL, new double[] {0.6, 1e-5, 0.4, 0, 0}, workspace).phase());
        assertThrows(IllegalArgumentException.class, () -> model.flashTP(373.15, PASCAL, mea.moles(0.45, 0, 0),
                TraceTruncationPolicy.of(1e-4), workspace, () -> { }));
    }

    /** Central differences at two steps agree: the law's tolerance and the flash of the ions leave no noise in a Jacobian. */
    @Test
    void theModelIsSmoothInFlowsAndTemperature() {
        for (Solvent solvent : SOLVENTS) {
            var model = model(solvent);
            var workspace = model.newWorkspace();
            for (double[] amounts : new double[][] {solvent.moles(0.01, 0, 1e-4), solvent.moles(0.5, 0.1, 1e-3), solvent.moles(0, 0, 0)}) {
                double[] x = normalized(amounts);
                for (double kelvin : new double[] {313.15, 393.15}) for (int variable = 0; variable <= x.length; variable++) {
                    if (variable < x.length && x[variable] == 0) continue;
                    double unit = variable < x.length ? 1e-6 : Math.max(1e-4, 1e-6 * kelvin);
                    double[] fine = slopes(model, x, kelvin, variable, unit, workspace), coarse = slopes(model, x, kelvin, variable, 10 * unit, workspace);
                    for (int row = 0; row < fine.length; row++) {
                        // Relative, with a floor for a slope that is nearly zero: ln phi to 1e-3, the enthalpy to 10 J/mol.
                        double floor = row < x.length ? 1e-3 : 10;
                        assertEquals(coarse[row], fine[row], 1e-4 * Math.max(floor, Math.abs(coarse[row])),
                                solvent.amine() + " " + kelvin + " K, row " + row + ", variable " + variable);
                    }
                }
            }
        }
    }

    private static double[] slopes(V3AmineProperties model, double[] x, double kelvin, int variable, double step, V3ThermoWorkspace workspace) {
        double[][] values = new double[2][];
        for (int side = 0; side < 2; side++) {
            double signed = side == 0 ? step : -step;
            double[] moved = x.clone();
            if (variable < x.length) moved[variable] *= Math.exp(signed);
            var liquid = model.fugacity(variable < x.length ? kelvin : kelvin + signed, PASCAL, moved, Root.LIQUID, workspace);
            values[side] = Arrays.copyOf(liquid.logFugacityCoefficients(), x.length + 1);
            values[side][x.length] = liquid.molarEnthalpyJoulesPerMol();
        }
        double[] slopes = new double[x.length + 1];
        for (int row = 0; row < slopes.length; row++) slopes[row] = (values[0][row] - values[1][row]) / (2 * step);
        return slopes;
    }

    @Test
    void everyLiquidIsFinite() {
        for (Solvent solvent : List.of(V3AmineTestInputs.MEA, V3AmineTestInputs.DEA, new Solvent("Methyldiethanolamine", 0.45, 119.163))) {
            var model = model(solvent);
            var workspace = model.newWorkspace();
            for (double[] x : new double[][] {solvent.moles(0, 0, 0), solvent.moles(0.3, 0, 0), solvent.moles(0, 0.3, 0), solvent.moles(1.2, 0, 0),
                    {0.98, 0, 0.02, 0, 0}, {1, 0, 0, 0, 0}, {1e-7, 0.5, 0.2, 0.2, 0.1}, {0, 1, 0, 0, 0}, {1e-9, 0, 1, 0, 0}, {0, 0, 0, 0, 1}}) {
                for (double kelvin : new double[] {250, 313.15, 393.15, 500}) {
                    var liquid = model.fugacity(kelvin, PASCAL, x, Root.LIQUID, workspace);
                    for (double value : liquid.logFugacityCoefficients()) assertTrue(Double.isFinite(value), Arrays.toString(x));
                    double weight = 0;
                    for (int c = 0; c < x.length; c++) weight += x[c] * model.componentMolecularWeightKgPerMol(c);
                    double density = model.liquidDensityKgPerCubicMetre(kelvin, x, workspace);
                    assertTrue(weight > 0 && density > 0 && Double.isFinite(density), Arrays.toString(x));
                }
            }
            assertNull(model.liquidNotice(353.15, solvent.moles(0.3, 0, 0), workspace));
            assertEquals("holds too little water for the amine's chemistry", model.liquidNotice(353.15, new double[] {1e-7, 1, 0, 0, 0}, workspace));
            assertEquals("holds a liquid outside the data of the amine's chemistry",
                    model.liquidNotice(353.15, new double[] {1, 1, 0.1, 0, 0}, workspace));
        }
    }

    /**
     * Where the law's passes do not converge (a few states of MDEA with tens of moles of gas per kg of water) the model gives a
     * typed refusal, and a value everywhere else.
     */
    @Test
    void aLiquidTheLawDoesNotSettleIsRefused() {
        V3AmineTestInputs.in(() -> {
            var model = model(new Solvent("Methyldiethanolamine", 0.45, 119.163));
            var workspace = model.newWorkspace();
            var state = new AmineLaw.State();
            int refused = 0;
            for (int molality = 20; molality <= 100; molality++) {
                double[] liquid = {1 / WATER_KG_PER_MOL, molality, 97, 0, 0};
                AmineLaw.solve(AmineLaw.MDEA, 423, molality, 97, 1e-14 * molality, state);
                try {
                    assertTrue(Double.isFinite(model.fugacity(423, PASCAL, liquid, Root.LIQUID, workspace).logFugacityCoefficient(CARBON_DIOXIDE)));
                    assertTrue(state.converged, "molality " + molality);
                } catch (V3ThermoException unsettled) {
                    refused++;
                    assertEquals(V3ThermoException.Code.DOMAIN, unsettled.code());
                    assertFalse(state.converged, "molality " + molality);
                    assertThrows(V3ThermoException.class, () -> model.molarEnthalpy(423, PASCAL, liquid, Root.LIQUID, workspace));
                    assertThrows(V3ThermoException.class, () -> model.liquidDensityKgPerCubicMetre(423, liquid, workspace));
                }
            }
            assertTrue(refused > 0, "no state left that the law does not settle");
            return null;
        });
    }

    /** One liquid evaluation is one law solve; a probe moves one unknown up and down and reads both phases of its stage. */
    @Test
    void aLocalJacobianOfTwentyTraysCostsTwoProbesPerUnknown() {
        V3AmineTestInputs.in(() -> {
            var input = input(V3AmineTestInputs.MEA);
            var model = V3AmineProperties.of(input);
            assertFalse((V3ColumnProperties) model instanceof V3ThermoDerivatives);
            var problem = V3ColumnProblemResolver.resolve(input, V3CondenserPhaseBranch.TWO_PHASE);
            var state = V3ColumnInitializer.initialize(problem, model, model.newWorkspace()).state();
            var evaluations = new AtomicInteger();
            var laws = new AtomicInteger();
            var counting = new V3ColumnPropertiesTest.Forwarding(model, evaluations) {
                @Override public V3FugacityResult fugacity(double t, double p, double[] x, Root phase, V3ThermoWorkspace w) {
                    if (phase == Root.LIQUID) laws.incrementAndGet();
                    return super.fugacity(t, p, x, phase, w);
                }
            };
            var evaluator = new V3MeshResidualEvaluator(problem, counting, 0.0);
            var coordinates = new V3DryMeshCoordinateMap(problem);
            V3BlockJacobianAssembler.assembleLocal(problem, evaluator, coordinates, state, counting::newWorkspace,
                    V3FiniteDifferenceJacobian.DifferenceScale.FINE, V3SolveControl.UNBOUNDED);
            int nodes = problem.topology().nodeCount();
            assertEquals(2 * coordinates.coordinateCount() + nodes, laws.get());
            assertEquals(2 * laws.get(), evaluations.get());
            return null;
        });
    }

    @Test
    void theSelectorAnswersTheAmineModelAndRefusesAWrongAxis() {
        V3AmineTestInputs.in(() -> {
            var input = input(V3AmineTestInputs.MEA);
            var model = assertInstanceOf(V3AmineProperties.class, V3ColumnProperties.of(input));
            assertEquals(input.componentBasis(), model.componentBasis());
            assertTrue(model.datasetRevision().endsWith("mea@" + AmineLaw.MEA.revision()), model::datasetRevision);
            var other = V3PengRobinsonThermo.fromRegisteredPackage(input.packageId());
            assertThrows(IllegalArgumentException.class, () -> model.fugacity(353.15, PASCAL, new double[] {1, 0, 0, 0, 0}, Root.LIQUID, other.newWorkspace()));

            assertRefused(input.withChemistry(new V3Chemistry("Ethanolamine", 0)), "no law");
            assertRefused(input.withChemistry(new V3Chemistry("Diethanolamine", 0)), "needs Diethanolamine");
            assertRefused(on(input, "Methane", "Diethanolamine"), "one amine");
            assertRefused(on(input, "Methane", "MonoethanolamineCarbonDioxide"), "total gases");
            assertRefused(on(input, "Water", "Nitrogen"), "needs Water");
            var cut = assertInstanceOf(V3ColumnOutcome.Failure.class, V3ColumnCalculator.calculate(input, V3SolveControl.UNBOUNDED, 1e-4, 0,
                    V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO));
            assertEquals(V3SolverFailureCode.INVALID_INPUT, cut.code());
            assertTrue(cut.summary().contains("cutoff"), cut::summary);
            return null;
        });
        assertThrows(IllegalArgumentException.class, () -> new V3Chemistry("Monoethanolamine", -0.1));
    }

    private static V3ColumnInput on(V3ColumnInput input, String component, String instead) {
        var ids = new ArrayList<>(input.componentBasis().componentIds());
        ids.set(ids.indexOf(component), instead);
        return new V3ColumnInput(input.schemaVersion(), input.packageId(), input.assayId(), new V3ComponentBasis(ids),
                input.feedComponentMolarFlowsMolPerSecond(), input.feedTemperatureKelvin(), input.stageCount(), input.feedStageNumber(),
                input.topPressurePascal(), input.stagePressureDropPascal(), input.specifications(), input.sideDraws(), input.steamFeeds(),
                input.pumparounds(), input.columnDiameterMetres(), input.refluxFreeWaterMolPerSecond(), input.chemistry());
    }

    private static void assertRefused(V3ColumnInput input, String words) {
        var refused = assertInstanceOf(V3ColumnOutcome.Failure.class, V3TestInputs.calculate(input));
        assertEquals(V3SolverFailureCode.INVALID_INPUT, refused.code(), refused::toString);
        assertTrue(refused.summary().contains(words), refused::summary);
    }

    /** The chemistry is part of the request and of its digest; a request without one keeps both as they were. */
    @Test
    void theChemistryIsPartOfTheRequest() {
        var input = input(V3AmineTestInputs.MEA);
        var plain = input.withChemistry(null);
        var salted = input.withChemistry(new V3Chemistry("Monoethanolamine", 0.02));
        assertNotEquals(input, plain);
        assertNotEquals(input, salted);
        assertEquals(input, salted.withChemistry(input.chemistry()));
        assertEquals(input.chemistry(), input.withColumnDiameter(3).chemistry());
        assertEquals(input.chemistry(), V3ContinuationLadder.withStageGeometry(input, 8).chemistry());
        var digests = java.util.stream.Stream.of(input, plain, salted).map(request -> V3InputDigest.of(
                V3ColumnProblemResolver.resolve(request, V3CondenserPhaseBranch.TWO_PHASE), "f", "p", "a").hexadecimalSha256()).distinct().toList();
        assertEquals(3, digests.size());
    }

    /** A strong acid's anion holds amine: less gas is bound, so its fugacity rises. */
    @Test
    void aHeatStableSaltRaisesTheGasFugacity() {
        var solvent = V3AmineTestInputs.MEA;
        double[] x = normalized(solvent.moles(0.3, 0, 0));
        var clean = model(solvent);
        var salted = V3AmineTestInputs.in(() -> V3AmineProperties.of(input(solvent).withChemistry(new V3Chemistry(solvent.amine(), 0.05))));
        assertTrue(salted.fugacity(393.15, PASCAL, x, Root.LIQUID, salted.newWorkspace()).logFugacityCoefficient(CARBON_DIOXIDE)
                > clean.fugacity(393.15, PASCAL, x, Root.LIQUID, clean.newWorkspace()).logFugacityCoefficient(CARBON_DIOXIDE) + 0.1);
        assertArrayEquals(clean.componentBasis().componentIds().toArray(), salted.componentBasis().componentIds().toArray());
    }
}
