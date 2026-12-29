package com.wormzjl.icheme.science.column.v3;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3FlashResult;
import com.wormzjl.icheme.science.column.v3.thermo.V3FugacityResult;
import com.wormzjl.icheme.science.column.v3.thermo.V3CrudeFeed;
import com.wormzjl.icheme.science.column.v3.thermo.V3PengRobinsonThermo;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoModel;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoWorkspace;
import com.wormzjl.icheme.science.column.v3.linalg.V3BandedMatrix;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class V3BlockJacobianAssemblerTest {
    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {0, 1, 2, 4})
    void localStageBlocksMatchTheWholeSystemFiniteDifferenceOracleAndHaveNoOffBandCoupling(int drawTray) {
        V3ColumnProblem problem = problem();
        if (drawTray > 0) {
            V3ColumnInput input = problem.input();
            problem = V3ColumnProblemResolver.resolve(new V3ColumnInput(input.schemaVersion(), input.packageId(), input.assayId(),
                    input.componentBasis(), input.feedComponentMolarFlowsMolPerSecond(), input.feedTemperatureKelvin(),
                    input.stageCount(), input.feedStageNumber(), input.topPressurePascal(), input.stagePressureDropPascal(),
                    input.specifications(), List.of(new V3SideDrawSpec(drawTray, 3.0))), V3CondenserPhaseBranch.TWO_PHASE);
        }
        assertLocalBlocksMatchFiniteDifference(problem);
    }

    @Test
    void localStageBlocksMatchTheWholeSystemFiniteDifferenceOracleWithSumpSteam() {
        V3ColumnProblem problem = problem(List.of(new V3SteamFeedSpec(5, 1.0, 450.0)));

        assertLocalBlocksMatchFiniteDifference(problem);
    }

    /**
     * The free-water columns are the one place the local assembler writes derivatives in closed form rather
     * than probing for them, because they cross a node boundary: {@code F_m} reaches the equilibrium rows,
     * the saturation row and both energy rows around tray {@code m + 1} through that tray's water vapour.
     * This holds the whole assembled band, wet columns included, against the uncoloured oracle.
     */
    @Test
    void localStageBlocksMatchTheWholeSystemFiniteDifferenceOracleOnWetTrays() {
        V3ColumnProblem wet = wetProblem();
        assertTrue(wet.hasWetTrays(), "fixture must carry a free-water tray");
        assertLocalBlocksMatchFiniteDifference(wet, wetState(wet));
        // Tray one's water is carried over to the drum, a node-local lever; tray two's falls to tray three.
        V3ColumnProblem falling = wetProblem(2);
        assertTrue(falling.freeWaterFalls(2) && !wet.freeWaterFalls(1));
        assertLocalBlocksMatchFiniteDifference(falling, wetState(falling));
    }

    @Test
    void localStageBlocksMatchTheWholeSystemFiniteDifferenceOracleWithPrescribedStageHeat() {
        V3ColumnInput plain = problem().input();
        V3ColumnProblem problem = V3ColumnProblemResolver.resolve(new V3ColumnInput(plain.schemaVersion(),
                plain.packageId(), plain.assayId(), plain.componentBasis(), plain.feedComponentMolarFlowsMolPerSecond(),
                plain.feedTemperatureKelvin(), plain.stageCount(), plain.feedStageNumber(), plain.topPressurePascal(),
                plain.stagePressureDropPascal(), plain.specifications(), List.of(), List.of(),
                List.of(new V3PumparoundSpec(2, 4, -750_000.0, V3PumparoundSpec.Split.UNIFORM)), V3ColumnInput.PRESCRIBED_DROP_DIAMETER),
                V3CondenserPhaseBranch.TWO_PHASE);

        assertLocalBlocksMatchFiniteDifference(problem);
    }

    private static void assertLocalBlocksMatchFiniteDifference(V3ColumnProblem problem) {
        assertLocalBlocksMatchFiniteDifference(problem, state(problem.topology()));
    }

    private static void assertLocalBlocksMatchFiniteDifference(V3ColumnProblem problem, V3DryMeshState state) {
        SmoothThermo thermo = new SmoothThermo();
        V3MeshResidualEvaluator evaluator = new V3MeshResidualEvaluator(problem, thermo, 0.0);
        V3DryMeshCoordinateMap coordinates = new V3DryMeshCoordinateMap(problem);

        V3FiniteDifferenceJacobian.Jacobian full = V3JacobianOracle.evaluate(
                evaluator, coordinates, state, thermo::newWorkspace);
        V3BlockJacobian referenceBlocks = V3JacobianOracle.assemble(
                problem, evaluator, coordinates, state, thermo::newWorkspace);
        V3BlockJacobianAssembler.AnalyticTally tally = new V3BlockJacobianAssembler.AnalyticTally();
        V3BlockJacobian localBlocks = V3BlockJacobianAssembler.assembleLocal(
                problem, evaluator, coordinates, state, thermo::newWorkspace,
                V3FiniteDifferenceJacobian.DifferenceScale.FINE, V3SolveControl.UNBOUNDED, tally);

        // A model that does not differentiate itself is probed, and is not a fallback: nothing was refused.
        assertEquals(0, tally.analyticNodes());
        assertEquals(0, tally.fallbackNodes());
        assertEquals(6, referenceBlocks.layout().nodeCount());
        assertEquals(4, referenceBlocks.layout().size(0));
        // Two component flows per phase plus the temperature, and on a wet tray the free-water unknown.
        assertEquals(problem.isWetTray(1) ? 6 : 5, referenceBlocks.layout().size(1));
        assertTrue(referenceBlocks.maximumOffBandMagnitude() <= 1.0e-10);
        assertTrue(localBlocks.maximumOffBandMagnitude() <= 1.0e-10);
        for (int node = 0; node < referenceBlocks.layout().nodeCount(); node++) {
            assertBlockEquals(full.values(), referenceBlocks.layout(), node, node, referenceBlocks.diagonal(node), 0.0);
            assertBlockEquals(full.values(), localBlocks.layout(), node, node, localBlocks.diagonal(node), 1.0e-5);
            if (node > 0) {
                assertBlockEquals(full.values(), referenceBlocks.layout(), node, node - 1, referenceBlocks.lower(node), 0.0);
                assertBlockEquals(full.values(), localBlocks.layout(), node, node - 1, localBlocks.lower(node), 1.0e-5);
            } else {
                assertEquals(0, referenceBlocks.lower(node)[0].length);
                assertEquals(0, localBlocks.lower(node)[0].length);
            }
            if (node + 1 < referenceBlocks.layout().nodeCount()) {
                assertBlockEquals(full.values(), referenceBlocks.layout(), node, node + 1, referenceBlocks.upper(node), 0.0);
                assertBlockEquals(full.values(), localBlocks.layout(), node, node + 1, localBlocks.upper(node), 1.0e-5);
            } else {
                assertEquals(0, referenceBlocks.upper(node)[0].length);
                assertEquals(0, localBlocks.upper(node)[0].length);
            }
        }
    }

    /**
     * The real-crude blocks against the coloured whole-system oracle, on the branches the calculator uses.
     *
     * <p>The reference is differenced at the coarse resolution rather than the fine one, because that is the
     * more accurate oracle for exactly the entries this fixture stresses. A tray's phase enthalpy rate here is
     * of order {@code 1e12} W and a trace component's contribution to its derivative is of order one, so a
     * log-flow step of {@code 1e-6} moves the sum by a few units in its last place and the difference of two
     * such sums is quantisation, not slope. Ten times the step is still far inside the quadratic truncation
     * budget and recovers a decimal order of resolution. The blocks themselves do not change with the
     * resolution at all when the property model differentiates itself, which is the point of asserting the
     * fallback count is zero: nothing here was differenced.</p>
     *
     * <p>Two agreements are asserted. The first is the entrywise one this test has always made — observed
     * 8.7e-7 (TWO_PHASE) and 8.6e-6 (LIQUID_ONLY), against 3.9e-6 and 7.2e-5 at the fine resolution, which is
     * the quantisation described above and not a disagreement about any slope. The second is the one that
     * decides what the linear algebra sees: every row of the band is equilibrated by its own maximum before
     * pivoting, so a difference is only meaningful against that maximum, and against it the analytic blocks
     * and the oracle agree to {@code 1e-6} — observed 9.0e-9 and 1.1e-8 at the coarse resolution, 1.4e-7 and
     * 1.1e-7 at the fine one.</p>
     */
    @ParameterizedTest
    @EnumSource(value = V3CondenserPhaseBranch.class, names = {"TWO_PHASE", "LIQUID_ONLY"})
    void localStageBlocksMatchTheColoredReferenceForRealCrudeCondenserBranches(V3CondenserPhaseBranch branch) {
        V3PengRobinsonThermo thermo = V3TestInputs.mediumCrudeThermo();
        V3CrudeFeed crude = thermo.crudeFeed(V3TestInputs.MEDIUM_CRUDE_ASSAY);
        V3ColumnInput input = realCrudeInput(crude, 100_000.0);
        V3ColumnProblem problem = V3ColumnProblemResolver.resolve(input, branch);
        V3DryMeshState state = V3ColumnInitializer.initialize(
                problem, thermo, thermo.newWorkspace(), V3ColumnInitializer.Mode.SEQUENTIAL_MATERIAL_VLE).state();
        V3FlashResult feed = thermo.flashTP(input.feedTemperatureKelvin(),
                problem.nodePressurePascal(problem.topology().feedTrayNumber()),
                input.feedComponentMolarFlowsMolPerSecond(), thermo.newWorkspace());
        V3MeshResidualEvaluator evaluator = new V3MeshResidualEvaluator(problem, thermo, feed.molarEnthalpyJoulesPerMol());
        V3DryMeshCoordinateMap coordinates = new V3DryMeshCoordinateMap(problem);

        V3FiniteDifferenceJacobian.Jacobian reference = V3JacobianOracle.evaluateStageColored(
                evaluator, coordinates, state, thermo::newWorkspace, V3FiniteDifferenceJacobian.DifferenceScale.COARSE);
        V3BlockJacobianAssembler.AnalyticTally tally = new V3BlockJacobianAssembler.AnalyticTally();
        V3BlockJacobian local = V3BlockJacobianAssembler.assembleLocal(
                problem, evaluator, coordinates, state, thermo::newWorkspace,
                V3FiniteDifferenceJacobian.DifferenceScale.COARSE, V3SolveControl.UNBOUNDED, tally);
        V3BandedMatrix flattened = local.toBandedMatrix();
        double[][] referenceValues = reference.values();

        assertEquals(problem.topology().nodeCount(), tally.analyticNodes());
        assertEquals(0, tally.fallbackNodes());
        assertEquals(referenceValues.length, flattened.size());
        for (int row = 0; row < referenceValues.length; row++) {
            for (int column = 0; column < referenceValues[row].length; column++) {
                assertClose(referenceValues[row][column], flattened.get(row, column),
                        "row " + row + ", column " + column);
            }
        }
        assertEquilibratedRowsAgree(referenceValues, flattened, branch.toString());
    }

    /**
     * The analytic blocks against the coloured oracle on every feature the rows can carry.
     *
     * <p>Each fixture below adds one thing to the same converging real-crude state: a side draw, whose
     * withdrawal fraction makes the liquid leaving a tray a function of that tray's own composition; a
     * prescribed stage heat, which is a constant and must therefore change nothing; a steam feed, which puts
     * water in every vapour at and below it and so adds the dilution term to the equilibrium rows and a water
     * term to the vapour enthalpy; a steam feed large enough to condense on tray one, which adds the free
     * water unknown and its saturation row; and a small steam feed, which caps the condenser's water split at
     * the water that arrived and so switches off the one place a node's own vapour changes its own water.</p>
     *
     * <p>The condenser's uncapped split is the subtlest of these: on the two-phase branch of the free-water
     * regime the overhead carries a fixed number of moles of water per mole of hydrocarbon vapour, so the
     * node's water is a function of the node's own unknowns, which is true nowhere else in the column.</p>
     *
     * <p>"efficiency" gives three components a vapour efficiency, whose row reads the vapour of the tray below: the one
     * coupling the assembler writes in closed form besides the free water's.</p>
     *
     * <p>Every fixture agrees with the oracle to 4.9e-9 of its row maximum at the coarse resolution and to
     * 4.8e-8 at the fine one.</p>
     */
    @ParameterizedTest
    @ValueSource(strings = {"plain", "draw", "heat", "steam", "wet", "wet-below", "capped-condenser", "efficiency"})
    void analyticStageBlocksMatchTheColoredReferenceOnEveryRowFeature(String feature) {
        V3PengRobinsonThermo thermo = V3TestInputs.mediumCrudeThermo();
        V3ColumnProblem dry = V3ColumnProblemResolver.resolve(
                featuredInput("plain"), V3CondenserPhaseBranch.TWO_PHASE);
        V3DryMeshState state = V3ColumnInitializer.initialize(
                dry, thermo, thermo.newWorkspace(), V3ColumnInitializer.Mode.SEQUENTIAL_MATERIAL_VLE).state();
        V3ColumnInput input = featuredInput(feature);
        V3ColumnProblem problem = V3ColumnProblemResolver.resolve(input, V3CondenserPhaseBranch.TWO_PHASE);
        if (feature.startsWith("wet")) {
            // "wet": tray one carries its free water over to the decanting drum (E31), a node-local lever;
            // "wet-below": tray two's falls to tray three, the cross-node coupling written in closed form.
            int tray = feature.equals("wet") ? 1 : 2;
            boolean[] wet = new boolean[problem.topology().nodeCount()];
            wet[tray] = true;
            problem = V3ColumnProblemResolver.withTruncation(problem, problem.truncationSupport(),
                    V3WetTraySet.of(problem.topology(), wet));
            double[] freeWater = new double[problem.topology().nodeCount()];
            freeWater[tray] = 3.0;
            state = V3ColumnInitializer.withFreeWater(state, problem.topology(), freeWater);
            assertTrue(problem.hasFreeWaterUnknown(tray), "the wet fixture must carry a free-water unknown");
            assertEquals(tray == 1, !problem.freeWaterFalls(tray), "the decanting drum takes tray one's water only");
        }
        V3FlashResult feed = thermo.flashTP(input.feedTemperatureKelvin(),
                problem.nodePressurePascal(problem.topology().feedTrayNumber()),
                input.feedComponentMolarFlowsMolPerSecond(), thermo.newWorkspace());
        V3MeshResidualEvaluator evaluator =
                new V3MeshResidualEvaluator(problem, thermo, feed.molarEnthalpyJoulesPerMol());
        V3DryMeshCoordinateMap coordinates = new V3DryMeshCoordinateMap(problem);
        assertEquals(!input.steamFeeds().isEmpty(), problem.hasSteamFeeds());
        if (!input.steamFeeds().isEmpty()) {
            double arriving = problem.waterVaporFlowMolPerSecond(1);
            boolean capped = problem.waterVaporFlow(state, 0) >= arriving;
            assertEquals(feature.equals("capped-condenser"), capped,
                    "the condenser split of " + feature + " must exercise the intended side of its cap");
        }

        V3FiniteDifferenceJacobian.Jacobian reference = V3JacobianOracle.evaluateStageColored(
                evaluator, coordinates, state, thermo::newWorkspace, V3FiniteDifferenceJacobian.DifferenceScale.COARSE);
        V3BlockJacobianAssembler.AnalyticTally tally = new V3BlockJacobianAssembler.AnalyticTally();
        V3BandedMatrix flattened = V3BlockJacobianAssembler.assembleLocal(problem, evaluator, coordinates, state,
                thermo::newWorkspace, V3FiniteDifferenceJacobian.DifferenceScale.COARSE, V3SolveControl.UNBOUNDED,
                tally).toBandedMatrix();

        assertEquals(problem.topology().nodeCount(), tally.analyticNodes(), feature + " analytic nodes");
        assertEquals(0, tally.fallbackNodes(), feature + " probe fallbacks");
        assertEquilibratedRowsAgree(reference.values(), flattened, feature);
    }

    /**
     * An amine absorber with efficiencies: the property model is probed, the vapour from below is written in closed form, and the
     * two together are the oracle's band.
     */
    @Test
    void probedStageBlocksMatchTheColoredReferenceOnAnAmineAbsorberWithEfficiencies() {
        V3ColumnInput input = V3AbsorberTestInputs.with(V3AbsorberTestInputs.recycleGas(30), 0.04, 0.6);
        V3ColumnProblem problem = V3ColumnProblemResolver.resolve(input, V3CondenserPhaseBranch.VAPOR_ONLY);
        V3ColumnProperties model = V3ColumnProperties.of(input);
        V3DryMeshState state = V3AbsorberRoute.seed(problem, model);
        V3MeshResidualEvaluator evaluator = new V3MeshResidualEvaluator(problem, model,
                V3ProcessFeeds.flash(problem, model, input.feeds().getFirst()).referenceMolarEnthalpyJoulesPerMol());
        V3DryMeshCoordinateMap coordinates = new V3DryMeshCoordinateMap(problem);
        V3FiniteDifferenceJacobian.Jacobian reference = V3JacobianOracle.evaluateStageColored(
                evaluator, coordinates, state, model::newWorkspace, V3FiniteDifferenceJacobian.DifferenceScale.COARSE);
        V3BlockJacobianAssembler.AnalyticTally tally = new V3BlockJacobianAssembler.AnalyticTally();
        V3BandedMatrix flattened = V3BlockJacobianAssembler.assembleLocal(problem, evaluator, coordinates, state, model::newWorkspace,
                V3FiniteDifferenceJacobian.DifferenceScale.COARSE, V3SolveControl.UNBOUNDED, tally).toBandedMatrix();
        assertEquals(0, tally.analyticNodes());
        assertEquilibratedRowsAgree(reference.values(), flattened, "amine absorber");
    }

    /**
     * The one condenser branch the calculator reaches only without reflux, on the same analytic path.
     *
     * <p>A vapour-only condenser has no liquid at all, so the node contributes no equilibrium rows and no
     * liquid enthalpy; the analytic derivatives have to produce exact zeros there rather than evaluate a
     * phase that is not present. Observed agreement 3.3e-8 of the row maximum.</p>
     */
    @Test
    void analyticStageBlocksMatchTheColoredReferenceOnAVaporOnlyCondenser() {
        V3PengRobinsonThermo thermo = V3TestInputs.mediumCrudeThermo();
        V3CrudeFeed crude = thermo.crudeFeed(V3TestInputs.MEDIUM_CRUDE_ASSAY);
        double[] flows = crude.moleFractions();
        double totalFlowMolPerSecond = 2_000.0 * 1_000.0 / 3_600.0;
        for (int component = 0; component < flows.length; component++) flows[component] *= totalFlowMolPerSecond;
        V3ColumnInput input = V3TestInputs.dry(V3ColumnInput.SCHEMA_VERSION, crude.packageId(), crude.assayId(),
                crude.componentBasis(), flows, 638.15, 30, 24, 250_000.0, 750.0, List.of(
                        new V3ColumnSpecification.CondenserOutletTemperature(323.15),
                        new V3ColumnSpecification.OrganicRefluxRatio(0.0),
                        new V3ColumnSpecification.ReboilerDuty(8_000_000.0)));
        V3ColumnProblem problem = V3ColumnProblemResolver.resolve(input, V3CondenserPhaseBranch.VAPOR_ONLY);
        V3DryMeshState state = V3ColumnInitializer.initialize(
                problem, thermo, thermo.newWorkspace(), V3ColumnInitializer.Mode.SEQUENTIAL_MATERIAL_VLE).state();
        V3FlashResult feed = thermo.flashTP(input.feedTemperatureKelvin(),
                problem.nodePressurePascal(problem.topology().feedTrayNumber()),
                input.feedComponentMolarFlowsMolPerSecond(), thermo.newWorkspace());
        V3MeshResidualEvaluator evaluator =
                new V3MeshResidualEvaluator(problem, thermo, feed.molarEnthalpyJoulesPerMol());
        V3DryMeshCoordinateMap coordinates = new V3DryMeshCoordinateMap(problem);

        V3FiniteDifferenceJacobian.Jacobian reference = V3JacobianOracle.evaluateStageColored(
                evaluator, coordinates, state, thermo::newWorkspace, V3FiniteDifferenceJacobian.DifferenceScale.COARSE);
        V3BlockJacobianAssembler.AnalyticTally tally = new V3BlockJacobianAssembler.AnalyticTally();
        V3BandedMatrix flattened = V3BlockJacobianAssembler.assembleLocal(problem, evaluator, coordinates, state,
                thermo::newWorkspace, V3FiniteDifferenceJacobian.DifferenceScale.COARSE, V3SolveControl.UNBOUNDED,
                tally).toBandedMatrix();

        assertEquals(problem.topology().nodeCount(), tally.analyticNodes());
        assertEquals(0, tally.fallbackNodes());
        assertEquilibratedRowsAgree(reference.values(), flattened, "VAPOR_ONLY");
    }

    /**
     * Compares every entry against its own row's largest magnitude.
     *
     * <p>That is the scale the band solver equilibrates each row by before it pivots, so it is the scale at
     * which a difference between two Jacobians can change what the solver does. Measuring instead against the
     * entry itself asks for relative accuracy in entries a hundred million times smaller than their
     * neighbours, which no finite difference of a phase enthalpy rate can deliver.</p>
     */
    private static void assertEquilibratedRowsAgree(double[][] reference, V3BandedMatrix actual, String location) {
        assertEquals(reference.length, actual.size(), location);
        for (int row = 0; row < reference.length; row++) {
            double rowMaximum = 0.0;
            for (double value : reference[row]) rowMaximum = Math.max(rowMaximum, Math.abs(value));
            assertTrue(rowMaximum > 0.0, location + " row " + row + " is empty");
            for (int column = 0; column < reference[row].length; column++) {
                assertEquals(reference[row][column] / rowMaximum, actual.get(row, column) / rowMaximum, 1.0e-6,
                        location + " row " + row + ", column " + column);
            }
        }
    }

    private static V3ColumnInput featuredInput(String feature) {
        V3PengRobinsonThermo thermo = V3TestInputs.mediumCrudeThermo();
        V3CrudeFeed crude = thermo.crudeFeed(V3TestInputs.MEDIUM_CRUDE_ASSAY);
        double[] flows = crude.moleFractions();
        double totalFlowMolPerSecond = 2_000.0 * 1_000.0 / 3_600.0;
        for (int component = 0; component < flows.length; component++) flows[component] *= totalFlowMolPerSecond;
        List<V3SideDrawSpec> draws = feature.equals("draw") || feature.equals("everything") ? List.of(new V3SideDrawSpec(10, 40.0)) : List.of();
        List<V3SteamFeedSpec> steam = switch (feature) {
            case "steam" -> List.of(new V3SteamFeedSpec(31, 20.0, 533.15));
            case "wet", "wet-below", "everything" -> List.of(new V3SteamFeedSpec(31, 60.0, 533.15));
            // Under the 1.86 mol/s of water that the seed's 36 mol/s of condenser vapour can carry.
            case "capped-condenser" -> List.of(new V3SteamFeedSpec(31, 1.0, 533.15));
            default -> List.of();
        };
        List<V3PumparoundSpec> pumparounds = feature.equals("heat") || feature.equals("everything")
                ? List.of(new V3PumparoundSpec(8, 10, -3.0e6, V3PumparoundSpec.Split.UNIFORM)) : List.of();
        V3ColumnInput input = new V3ColumnInput(V3ColumnInput.SCHEMA_VERSION, crude.packageId(), crude.assayId(),
                crude.componentBasis(), flows, 638.15, 30, 24, 250_000.0, 750.0, List.of(
                        new V3ColumnSpecification.CondenserOutletTemperature(323.15),
                        new V3ColumnSpecification.OrganicRefluxRatio(2.0),
                        new V3ColumnSpecification.ReboilerDuty(8_000_000.0)), draws, steam, pumparounds, V3ColumnInput.PRESCRIBED_DROP_DIAMETER);
        // Three components with a vapour efficiency, whose rows read the vapour of the tray below and the feed's: one passes through.
        var ids = crude.componentBasis().componentIds();
        return feature.equals("efficiency") ? input.withTrayEfficiencies(V3TrayEfficiencies.uniform(
                List.of(ids.get(2), ids.get(8), ids.get(12)), 30, 0.87, 0.2, 0.0)) : input;
    }

    /**
     * Holds the single-entry probe decode and the shared thermodynamic workspace to the bit against the
     * whole-vector decode and the per-probe workspace they replaced.
     *
     * <p>The local assembler is a pure function of the base local terms and, per column, of the two probe
     * terms; nothing else about it changed. So a bitwise agreement on the probe state and on every number of
     * the terms that state produces is a bitwise agreement on the assembled blocks, which is the property the
     * solver depends on: the same Newton direction, the same line search, the same iterate. This asserts both
     * halves — the decoded state entry by entry, and the terms field by field — for every coordinate of a
     * registered medium crude and for both signs of its finite-difference step.</p>
     */
    @Test
    void everyProbeOfTheRealCrudeFixtureDecodesAndEvaluatesBitwiseAsTheWholeVectorProbeDid() {
        V3PengRobinsonThermo thermo = V3TestInputs.mediumCrudeThermo();
        V3CrudeFeed crude = thermo.crudeFeed(V3TestInputs.MEDIUM_CRUDE_ASSAY);
        V3ColumnInput input = realCrudeInput(crude, 100_000.0);
        V3ColumnProblem problem = V3ColumnProblemResolver.resolve(input, V3CondenserPhaseBranch.TWO_PHASE);
        V3DryMeshState state = V3ColumnInitializer.initialize(
                problem, thermo, thermo.newWorkspace(), V3ColumnInitializer.Mode.SEQUENTIAL_MATERIAL_VLE).state();
        V3FlashResult feed = thermo.flashTP(input.feedTemperatureKelvin(),
                problem.nodePressurePascal(problem.topology().feedTrayNumber()),
                input.feedComponentMolarFlowsMolPerSecond(), thermo.newWorkspace());
        V3MeshResidualEvaluator evaluator = new V3MeshResidualEvaluator(problem, thermo, feed.molarEnthalpyJoulesPerMol());
        V3DryMeshCoordinateMap coordinates = new V3DryMeshCoordinateMap(problem);

        assertEveryProbeIsBitwiseIdentical(evaluator, coordinates, state, thermo::newWorkspace);
    }

    /**
     * The same bitwise agreement on the one coordinate family the crude fixture has none of.
     *
     * <p>A free-water coordinate is the only one that moves a vector outside the two flow matrices, so it is
     * the only one whose single-entry decode touches a different array than the others.</p>
     */
    @Test
    void everyProbeOfAWetFixtureDecodesAndEvaluatesBitwiseAsTheWholeVectorProbeDid() {
        V3ColumnProblem wet = wetProblem();
        SmoothThermo thermo = new SmoothThermo();
        V3MeshResidualEvaluator evaluator = new V3MeshResidualEvaluator(wet, thermo, 0.0);
        V3DryMeshCoordinateMap coordinates = new V3DryMeshCoordinateMap(wet);
        assertTrue(coordinates.unknowns().stream().anyMatch(unknown ->
                        unknown.id().family() == V3DegreeOfFreedomLedger.UnknownFamily.FREE_WATER_FLOW),
                "fixture must carry a free-water coordinate");

        assertEveryProbeIsBitwiseIdentical(evaluator, coordinates, wetState(wet), thermo::newWorkspace);
    }

    /**
     * A step no coordinate survives has to be refused by the single-entry decode exactly where the whole-vector
     * decode refused it, because that refusal is what tells the assembler a probe is inadmissible.
     */
    @Test
    void anInadmissibleProbeStepIsRefusedIdenticallyByBothDecodes() {
        V3PengRobinsonThermo thermo = V3TestInputs.mediumCrudeThermo();
        V3CrudeFeed crude = thermo.crudeFeed(V3TestInputs.MEDIUM_CRUDE_ASSAY);
        V3ColumnProblem problem = V3ColumnProblemResolver.resolve(
                realCrudeInput(crude, 100_000.0), V3CondenserPhaseBranch.TWO_PHASE);
        V3DryMeshState state = V3ColumnInitializer.initialize(
                problem, thermo, thermo.newWorkspace(), V3ColumnInitializer.Mode.SEQUENTIAL_MATERIAL_VLE).state();
        V3DryMeshCoordinateMap coordinates = new V3DryMeshCoordinateMap(problem);
        double[] base = coordinates.encode(state);
        V3DryMeshState decodedBase = coordinates.decode(base);
        int refusedFlows = 0;

        for (int index = 0; index < base.length; index++) {
            final int column = index;
            for (double signedStep : new double[] {
                    1.0e6, -1.0e6, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NaN}) {
                String location = "column " + column + " step " + signedStep;
                String whole = rejection(() -> coordinates.decode(perturbed(base, column, signedStep)));
                String single = rejection(() -> coordinates.decodePerturbed(decodedBase, base, column, signedStep));
                assertEquals(whole, single, location);
                if (whole != null && coordinates.unknowns().get(column).id().family()
                        != V3DegreeOfFreedomLedger.UnknownFamily.TEMPERATURE) {
                    refusedFlows++;
                }
            }
        }
        // Every flow coordinate overflows one way and underflows the other, and no coordinate survives a
        // non-finite step, so a silently admissible fixture would mean the loop above proved nothing.
        assertTrue(refusedFlows > 0, "the fixture must actually reach the refusing branch");
    }

    private static void assertEveryProbeIsBitwiseIdentical(
            V3MeshResidualEvaluator evaluator,
            V3DryMeshCoordinateMap coordinates,
            V3DryMeshState state,
            V3FiniteDifferenceJacobian.V3ThermoWorkspaceFactory workspaceFactory) {
        double[] base = coordinates.encode(state);
        V3DryMeshState decodedBase = coordinates.decode(base);
        // The assembler's shared workspace has already carried a whole-column residual before the first probe
        // reaches it, so the reused one under test starts out exactly as loaded as the production one.
        V3ThermoWorkspace shared = workspaceFactory.newWorkspace();
        evaluator.evaluate(state, shared);
        int compared = 0;
        int refused = 0;

        for (int index = 0; index < base.length; index++) {
            final int column = index;
            V3DegreeOfFreedomLedger.UnknownId unknown = coordinates.unknowns().get(column).id();
            double step = V3FiniteDifferenceJacobian.step(
                    base[column], unknown.family(), V3FiniteDifferenceJacobian.DifferenceScale.FINE);
            for (double signedStep : new double[] {step, -step}) {
                String location = "column " + column + " (" + unknown + ") step " + signedStep;
                assertEquals(rejection(() -> coordinates.decode(perturbed(base, column, signedStep))),
                        rejection(() -> coordinates.decodePerturbed(decodedBase, base, column, signedStep)),
                        location + " decode rejection");
                V3DryMeshState whole = coordinates.decode(perturbed(base, column, signedStep));
                V3DryMeshState single = coordinates.decodePerturbed(decodedBase, base, column, signedStep);
                assertStateBitsEqual(whole, single, location);

                // A probe the property package refuses is admissible input to the assembler, which reads the
                // refusal as a missing side of the difference; both paths have to refuse it the same way.
                String wholeRefusal = rejection(() ->
                        evaluator.localTerms(whole, unknown.node(), workspaceFactory.newWorkspace()));
                String singleRefusal = rejection(() -> evaluator.localTerms(single, unknown.node(), shared));
                assertEquals(wholeRefusal, singleRefusal, location + " evaluation rejection");
                if (wholeRefusal != null) {
                    refused++;
                    continue;
                }
                assertTermsBitsEqual(evaluator.localTerms(whole, unknown.node(), workspaceFactory.newWorkspace()),
                        evaluator.localTerms(single, unknown.node(), shared), location);
                compared++;
            }
        }
        assertEquals(2 * base.length, compared + refused, "every coordinate must be probed on both sides");
        assertTrue(compared > 0, "the fixture must produce admissible probes to compare");
    }

    private static double[] perturbed(double[] base, int column, double signedStep) {
        double[] candidate = base.clone();
        candidate[column] += signedStep;
        return candidate;
    }

    /** The class and message a decode refused a candidate with, or {@code null} when it accepted it. */
    private static String rejection(Runnable decode) {
        try {
            decode.run();
            return null;
        } catch (RuntimeException refused) {
            return refused.getClass().getName() + ": " + refused.getMessage();
        }
    }

    private static void assertStateBitsEqual(V3DryMeshState expected, V3DryMeshState actual, String location) {
        assertEquals(expected.nodeCount(), actual.nodeCount(), location + " node count");
        assertEquals(expected.componentCount(), actual.componentCount(), location + " component count");
        for (int node = 0; node < expected.nodeCount(); node++) {
            assertBitsEqual(expected.temperatureKelvin(node), actual.temperatureKelvin(node),
                    location + " temperature " + node);
            assertBitsEqual(expected.freeWaterFlow(node), actual.freeWaterFlow(node),
                    location + " free water " + node);
            for (int component = 0; component < expected.componentCount(); component++) {
                assertBitsEqual(expected.liquidFlow(node, component), actual.liquidFlow(node, component),
                        location + " liquid " + node + "/" + component);
                assertBitsEqual(expected.vaporFlow(node, component), actual.vaporFlow(node, component),
                        location + " vapor " + node + "/" + component);
            }
        }
    }

    private static void assertTermsBitsEqual(
            V3MeshResidualEvaluator.LocalNodeTerms expected,
            V3MeshResidualEvaluator.LocalNodeTerms actual,
            String location) {
        double[] expectedEquilibrium = expected.equilibriumResiduals();
        double[] actualEquilibrium = actual.equilibriumResiduals();
        assertEquals(expectedEquilibrium.length, actualEquilibrium.length, location + " equilibrium length");
        for (int component = 0; component < expectedEquilibrium.length; component++) {
            assertBitsEqual(expectedEquilibrium[component], actualEquilibrium[component],
                    location + " equilibrium " + component);
        }
        assertBitsEqual(expected.liquidPhaseEnergy(), actual.liquidPhaseEnergy(), location + " liquid energy");
        assertBitsEqual(expected.vaporPhaseEnergy(), actual.vaporPhaseEnergy(), location + " vapor energy");
        assertBitsEqual(expected.freeWaterPhaseEnergy(), actual.freeWaterPhaseEnergy(), location + " free-water energy");
        assertBitsEqual(expected.waterSaturationResidual(), actual.waterSaturationResidual(),
                location + " water saturation");
    }

    private static void assertBitsEqual(double expected, double actual, String location) {
        assertEquals(Double.doubleToRawLongBits(expected), Double.doubleToRawLongBits(actual), location);
    }

    private static void assertBlockEquals(
            double[][] full,
            V3StageBlockLayout layout,
            int rowNode,
            int columnNode,
            double[][] block,
            double tolerance) {
        assertEquals(layout.size(rowNode), block.length);
        assertEquals(layout.size(columnNode), block[0].length);
        for (int row = 0; row < block.length; row++) {
            for (int column = 0; column < block[row].length; column++) {
                assertEquals(full[layout.start(rowNode) + row][layout.start(columnNode) + column], block[row][column], tolerance);
            }
        }
    }

    private static void assertClose(double expected, double actual, String location) {
        assertEquals(expected, actual, 5.0e-5 * Math.max(1.0, Math.abs(expected)), location);
    }

    private static V3ColumnInput realCrudeInput(V3CrudeFeed crude, double topPressurePascal) {
        double[] flows = crude.moleFractions();
        double totalFlowMolPerSecond = 2_000.0 * 1_000.0 / 3_600.0;
        for (int component = 0; component < flows.length; component++) flows[component] *= totalFlowMolPerSecond;
        return V3TestInputs.dry(V3ColumnInput.SCHEMA_VERSION, crude.packageId(), crude.assayId(),
                crude.componentBasis(), flows, 638.15, 30, 24, topPressurePascal, 750.0, List.of(
                        new V3ColumnSpecification.CondenserOutletTemperature(323.15),
                        new V3ColumnSpecification.OrganicRefluxRatio(2.0),
                        new V3ColumnSpecification.ReboilerDuty(8_000_000.0)));
    }

    private static V3ColumnProblem problem() {
        return problem(List.of());
    }

    private static V3ColumnProblem problem(List<V3SteamFeedSpec> steamFeeds) {
        V3ColumnInput input = new V3ColumnInput(V3ColumnInput.SCHEMA_VERSION, "test:manufactured", "test:binary",
                new V3ComponentBasis(List.of("component-a", "component-b")), new double[] {30.0, 60.0}, 400.0,
                4, 2, steamFeeds.isEmpty() ? 250_000.0 : 150_000.0, 750.0, List.of(
                        new V3ColumnSpecification.CondenserOutletTemperature(400.0),
                        new V3ColumnSpecification.OrganicRefluxRatio(1.0),
                        new V3ColumnSpecification.ReboilerDuty(0.0)), List.of(), steamFeeds, List.of(), V3ColumnInput.PRESCRIBED_DROP_DIAMETER);
        return V3ColumnProblemResolver.resolve(input, V3CondenserPhaseBranch.TWO_PHASE);
    }

    /**
     * The manufactured binary at 1.5 MPa with 10 mol/s of sump steam: at 410 K the water saturation pressure
     * is 349 kPa and the tray-one vapour would carry 10 of 40 mol/s of water at 1.5 MPa, so tray one is
     * supersaturated and takes a free-water phase. The drum at 400 K decants, so tray one carries it over (E31).
     */
    private static V3ColumnProblem wetProblem() {
        return wetProblem(1);
    }

    private static V3ColumnProblem wetProblem(int tray) {
        V3ColumnInput input = new V3ColumnInput(V3ColumnInput.SCHEMA_VERSION, "test:manufactured", "test:binary",
                new V3ComponentBasis(List.of("component-a", "component-b")), new double[] {30.0, 60.0}, 400.0,
                4, 2, 1_500_000.0, 750.0, List.of(
                        new V3ColumnSpecification.CondenserOutletTemperature(400.0),
                        new V3ColumnSpecification.OrganicRefluxRatio(1.0),
                        new V3ColumnSpecification.ReboilerDuty(0.0)), List.of(),
                List.of(new V3SteamFeedSpec(5, 10.0, 520.0)), List.of(), V3ColumnInput.PRESCRIBED_DROP_DIAMETER);
        V3ColumnProblem dry = V3ColumnProblemResolver.resolve(input, V3CondenserPhaseBranch.TWO_PHASE);
        boolean[] wet = new boolean[dry.topology().nodeCount()];
        wet[tray] = true;
        return V3ColumnProblemResolver.withTruncation(dry, dry.truncationSupport(),
                V3WetTraySet.of(dry.topology(), wet));
    }

    /** 2.5 mol/s of free water on every wet tray of the problem. */
    private static V3DryMeshState wetState(V3ColumnProblem problem) {
        double[] freeWater = new double[problem.topology().nodeCount()];
        for (int tray : problem.wetTraySet().wetTrays()) freeWater[tray] = 2.5;
        return V3ColumnInitializer.withFreeWater(state(problem.topology()), problem.topology(), freeWater);
    }

    private static V3DryMeshState state(V3ColumnTopology topology) {
        return new V3DryMeshState(topology, 2, new double[][] {
                {10.0, 10.0}, {5.0, 5.0}, {35.0, 65.0}, {35.0, 65.0}, {35.0, 65.0}, {17.0, 53.0}
        }, new double[][] {
                {8.0, 2.0}, {18.0, 12.0}, {18.0, 12.0}, {18.0, 12.0}, {18.0, 12.0}, {18.0, 12.0}
        }, new double[] {400.0, 410.0, 420.0, 430.0, 440.0, 450.0});
    }

    private static final class SmoothThermo implements V3ThermoModel {
        private static final double[][] K = {
                {1.6, 0.4}, {1.2, 0.8}, {12.0 / 7.0, 8.0 / 13.0},
                {12.0 / 7.0, 8.0 / 13.0}, {12.0 / 7.0, 8.0 / 13.0}, {42.0 / 17.0, 28.0 / 53.0}
        };
        private final V3ComponentBasis basis = new V3ComponentBasis(List.of("component-a", "component-b"));

        @Override public V3ComponentBasis componentBasis() { return basis; }
        @Override public V3ThermoWorkspace newWorkspace() { return new V3ThermoWorkspace(2); }

        @Override
        public V3FugacityResult fugacity(
                double temperatureKelvin, double pressurePascal, double[] composition, Root phase,
                V3ThermoWorkspace workspace) {
            int node = (int) Math.round((temperatureKelvin - 400.0) / 10.0);
            if (node < 0 || node >= K.length) throw new IllegalArgumentException("Manufactured VLE temperature is outside its grid");
            double[] logPhi = new double[2];
            if (phase == Root.LIQUID) {
                double referenceTemperature = 400.0 + 10.0 * node;
                for (int component = 0; component < 2; component++) logPhi[component] = Math.log(K[node][component])
                        + (component + 1) * 1.0e-3 * (temperatureKelvin - referenceTemperature);
            }
            return new V3FugacityResult(phase, logPhi, 1.0, 0.0, 1, 0.0);
        }

        @Override
        public double molarEnthalpy(
                double temperatureKelvin, double pressurePascal, double[] composition, Root phase,
                V3ThermoWorkspace workspace) {
            return 0.0;
        }

        @Override
        public V3FlashResult flashTP(
                double temperatureKelvin, double pressurePascal, double[] overallComposition, V3ThermoWorkspace workspace) {
            throw new UnsupportedOperationException("The smooth manufactured model does not implement a flash");
        }
    }

    /** The real crude with a draw, stage heat and steam, tray one's free water carried over and tray two's falling. */
    private record Everything(V3PengRobinsonThermo thermo, V3ColumnProblem problem, V3DryMeshState state,
            V3MeshResidualEvaluator evaluator, V3DryMeshCoordinateMap coordinates) {
        static Everything of() {
            V3PengRobinsonThermo thermo = V3TestInputs.mediumCrudeThermo();
            V3DryMeshState dry = V3ColumnInitializer.initialize(
                    V3ColumnProblemResolver.resolve(featuredInput("plain"), V3CondenserPhaseBranch.TWO_PHASE), thermo,
                    thermo.newWorkspace(), V3ColumnInitializer.Mode.SEQUENTIAL_MATERIAL_VLE).state();
            V3ColumnProblem problem = V3ColumnProblemResolver.resolve(featuredInput("everything"), V3CondenserPhaseBranch.TWO_PHASE);
            boolean[] wet = new boolean[problem.topology().nodeCount()];
            wet[1] = wet[2] = true;
            double[] freeWater = new double[wet.length];
            freeWater[1] = 3.0;
            freeWater[2] = 2.0;
            problem = V3ColumnProblemResolver.withTruncation(problem, problem.truncationSupport(), V3WetTraySet.of(problem.topology(), wet));
            assertTrue(!problem.freeWaterFalls(1) && problem.freeWaterFalls(2) && problem.hasSideDraws() && problem.hasSteamFeeds());
            return new Everything(thermo, problem, V3ColumnInitializer.withFreeWater(dry, problem.topology(), freeWater),
                    new V3MeshResidualEvaluator(problem, thermo, 0.0), new V3DryMeshCoordinateMap(problem));
        }
    }

    /** Batch 2026-12-23-codebase-optimization: the layout's tables against the identities they stand for. */
    @Test
    void theLayoutFindsEveryRowAndColumnByItsIdentityAndGroupsTheColumnsByColourAndSlot() {
        V3ColumnProblem problem = Everything.of().problem();
        V3StageBlockLayout layout = new V3StageBlockLayout(problem);
        var unknowns = problem.degreeOfFreedomLedger().unknowns();
        var equations = problem.degreeOfFreedomLedger().equationIds();
        Map<List<Object>, List<Integer>> groups = new LinkedHashMap<>();
        int columns = 0;
        int rows = 0;
        for (int index = 0; index < equations.length; index++) {
            var unknown = unknowns.get(index).id();
            var equation = equations[index];
            assertEquals(unknown.node(), layout.node(index));
            assertEquals(equation.node(), layout.node(index));
            switch (unknown.family()) {
                case LIQUID_COMPONENT_FLOW -> assertEquals(index, layout.liquidColumn(unknown.node(), unknown.component()));
                case VAPOR_COMPONENT_FLOW -> assertEquals(index, layout.vaporColumn(unknown.node(), unknown.component()));
                case FREE_WATER_FLOW -> assertEquals(index, layout.freeWaterColumn(unknown.node()));
                case TEMPERATURE -> { }
            }
            switch (equation.family()) {
                case VAPOR_LIQUID_EQUILIBRIUM -> assertEquals(index, layout.equilibriumRow(equation.node(), equation.component()));
                case WATER_SATURATION -> assertEquals(index, layout.saturationRow(equation.node()));
                case ENERGY_BALANCE -> assertEquals(index, layout.energyRow(equation.node()));
                case COMPONENT_MATERIAL_BALANCE -> { }
            }
            if (unknown.family() != V3DegreeOfFreedomLedger.UnknownFamily.TEMPERATURE) columns++;
            if (equation.family() != V3DegreeOfFreedomLedger.EquationFamily.COMPONENT_MATERIAL_BALANCE) rows++;
            groups.computeIfAbsent(List.of(unknown.node() % 3, unknown.family(), unknown.component()), ignored -> new ArrayList<>()).add(index);
        }
        // Everything else is -1, so no absent row or column takes the index of one that stands.
        for (int node = 0; node < layout.nodeCount(); node++) {
            for (int component = 0; component < problem.activeComponentBasis().componentCount(); component++) {
                if (layout.liquidColumn(node, component) >= 0) columns--;
                if (layout.vaporColumn(node, component) >= 0) columns--;
                if (layout.equilibriumRow(node, component) >= 0) rows--;
            }
            if (layout.freeWaterColumn(node) >= 0) columns--;
            if (layout.saturationRow(node) >= 0) rows--;
            if (layout.energyRow(node) >= 0) rows--;
        }
        assertEquals(0, columns);
        assertEquals(0, rows);
        int[][] found = layout.columnGroups();
        assertEquals(groups.size(), found.length);
        int group = 0;
        for (var expected : groups.values()) assertArrayEquals(expected.stream().mapToInt(Integer::intValue).toArray(), found[group++]);
    }

    /**
     * Batch 2026-12-23-codebase-optimization: a coloured probe decodes only what it moves, from the base point's state, and
     * reads the rows near it. Both against probes decoded and evaluated whole.
     */
    @Test
    void everyColouredProbeAndItsJacobianEntriesAreBitwiseTheWholeVectorProbes() {
        Everything fixture = Everything.of();
        var coordinates = fixture.coordinates();
        var evaluator = fixture.evaluator();
        V3StageBlockLayout layout = new V3StageBlockLayout(fixture.problem());
        V3MeshResidual residual = evaluator.evaluate(fixture.state(), fixture.thermo().newWorkspace());
        double[] scales = residual.scales();
        double[] base = coordinates.encode(fixture.state());
        V3DryMeshState decodedBase = coordinates.decode(base);
        var jacobian = V3FiniteDifferenceJacobian.evaluateCompact(evaluator, coordinates, fixture.state(), residual, layout,
                fixture.thermo()::newWorkspace, V3FiniteDifferenceJacobian.DifferenceScale.FINE, V3SolveControl.UNBOUNDED);
        int compared = 0;
        for (int[] group : layout.columnGroups()) {
            double[] steps = new double[group.length];
            double[] higher = base.clone();
            double[] lower = base.clone();
            for (int i = 0; i < group.length; i++) {
                steps[i] = V3FiniteDifferenceJacobian.step(base[group[i]], coordinates.unknowns().get(group[i]).id().family(),
                        V3FiniteDifferenceJacobian.DifferenceScale.FINE);
                higher[group[i]] += steps[i];
                lower[group[i]] -= steps[i];
            }
            String location = "group of " + coordinates.unknowns().get(group[0]).id();
            V3DryMeshState wholeHigher = coordinates.decode(higher);
            V3DryMeshState wholeLower = coordinates.decode(lower);
            assertStateBitsEqual(wholeHigher, coordinates.decodePerturbed(decodedBase, higher, group), location);
            assertStateBitsEqual(wholeLower, coordinates.decodePerturbed(decodedBase, lower, group), location);
            // A side the property package refuses is differenced another way, which the entry comparison leaves out.
            if (rejection(() -> evaluator.evaluate(wholeHigher, fixture.thermo().newWorkspace())) != null
                    || rejection(() -> evaluator.evaluate(wholeLower, fixture.thermo().newWorkspace())) != null) continue;
            V3MeshResidual above = evaluator.evaluate(wholeHigher, fixture.thermo().newWorkspace());
            V3MeshResidual below = evaluator.evaluate(wholeLower, fixture.thermo().newWorkspace());
            for (int i = 0; i < group.length; i++) {
                int node = coordinates.unknowns().get(group[i]).id().node();
                for (int row = 0; row < base.length; row++) {
                    double expected = Math.abs(residual.equation(row).node() - node) > 1 ? 0.0
                            : (above.physicalValue(row) / scales[row] - below.physicalValue(row) / scales[row]) / (2.0 * steps[i]);
                    assertBitsEqual(expected, jacobian.value(row, group[i]), location + " row " + residual.equation(row));
                }
                compared++;
            }
        }
        assertTrue(compared > base.length / 2, "the fixture must produce admissible probes to compare");
    }

    /**
     * Batch 2026-12-23-codebase-optimization: the assembly from the solve's own evaluation, layout and used blocks against
     * the blocks worked out here from the identities, with every property evaluated again.
     */
    @Test
    void theBlocksOfASteamedWetDrawnColumnAreBitwiseThoseWorkedOutFromTheStateAlone() {
        Everything fixture = Everything.of();
        V3ColumnProblem problem = fixture.problem();
        V3StageBlockLayout layout = new V3StageBlockLayout(problem);
        var evaluated = fixture.evaluator().evaluated(fixture.state(), fixture.thermo().newWorkspace());
        V3SolveScratch scratch = new V3SolveScratch();
        for (int offset = -1; offset <= 1; offset++) {
            for (double[][] block : scratch.blocks(layout, offset)) for (double[] row : block) java.util.Arrays.fill(row, 7.0);
        }
        V3BlockJacobian blocks = V3BlockJacobianAssembler.assembleLocal(problem, fixture.evaluator(), fixture.coordinates(),
                fixture.state(), evaluated, layout, fixture.thermo()::newWorkspace,
                V3FiniteDifferenceJacobian.DifferenceScale.FINE, V3SolveControl.UNBOUNDED, scratch);
        double[][] expected = blocksFromIdentities(fixture);
        for (int node = 0; node < layout.nodeCount(); node++) {
            for (int columnNode = Math.max(0, node - 1); columnNode <= Math.min(layout.nodeCount() - 1, node + 1); columnNode++) {
                double[][] block = columnNode < node ? blocks.lower(node) : columnNode == node ? blocks.diagonal(node) : blocks.upper(node);
                for (int row = 0; row < block.length; row++) for (int column = 0; column < block[row].length; column++) {
                    int globalRow = layout.start(node) + row;
                    int globalColumn = layout.start(columnNode) + column;
                    assertBitsEqual(expected[globalRow][globalColumn], block[row][column],
                            problem.degreeOfFreedomLedger().equationIds()[globalRow] + " by "
                                    + fixture.coordinates().unknowns().get(globalColumn).id());
                }
            }
        }
    }

    /** The assembler's sums, in its order, with each row and column found by its identity and no property taken over. */
    private static double[][] blocksFromIdentities(Everything fixture) {
        V3ColumnProblem problem = fixture.problem();
        V3DryMeshState state = fixture.state();
        V3MeshResidual residual = fixture.evaluator().evaluate(state, fixture.thermo().newWorkspace());
        Map<V3DegreeOfFreedomLedger.EquationId, Integer> rows = new HashMap<>();
        Map<V3DegreeOfFreedomLedger.UnknownId, Integer> columns = new HashMap<>();
        for (int index = 0; index < residual.size(); index++) {
            rows.put(residual.equation(index), index);
            columns.put(fixture.coordinates().unknowns().get(index).id(), index);
        }
        double[][] values = new double[residual.size()][residual.size()];
        int components = problem.activeComponentBasis().componentCount();
        int trays = problem.topology().trayCount();
        double reflux = 2.0 / (1.0 + 2.0);
        for (int row = 0; row < values.length; row++) {
            var id = residual.equation(row);
            if (id.family() != V3DegreeOfFreedomLedger.EquationFamily.COMPONENT_MATERIAL_BALANCE) continue;
            int node = id.node();
            int component = id.component();
            double scale = residual.scale(row);
            if (node > 1 && problem.nodeSideDrawMolPerSecond(node - 1) > 0.0) {
                for (int k = 0; k < components; k++) {
                    addFlow(values, columns, state, row, scale, true, node - 1, k, problem.liquidWithdrawalFraction(state, node - 1)
                            * state.liquidFlow(node - 1, component) / V3SideDrawSpec.liquidTotal(state, node - 1));
                }
            }
            if (node > 0) addFlow(values, columns, state, row, scale, true, node - 1, component,
                    node == 1 ? reflux : 1.0 - problem.liquidWithdrawalFraction(state, node - 1));
            if (node <= trays) addFlow(values, columns, state, row, scale, false, node + 1, component, 1.0);
            addFlow(values, columns, state, row, scale, true, node, component, -1.0);
            addFlow(values, columns, state, row, scale, false, node, component, -1.0);
        }
        for (int source = 1; source <= trays; source++) {
            if (!problem.hasFreeWaterUnknown(source) || !problem.freeWaterFalls(source)) continue;
            int column = columns.get(new V3DegreeOfFreedomLedger.UnknownId(V3DegreeOfFreedomLedger.UnknownFamily.FREE_WATER_FLOW, source, -1));
            int node = source + 1;
            double free = state.freeWaterFlow(source);
            double water = problem.waterVaporFlow(state, node);
            double hydrocarbon = V3WetTraySet.hydrocarbonVaporTotal(state, node);
            double enthalpy = com.wormzjl.icheme.science.column.v3.thermo.V3WaterProperties.steamEnthalpyRateByWater(
                    state.temperatureKelvin(node), problem.nodePressurePascal(node), water, hydrocarbon);
            for (int component = 0; component < components; component++) {
                add(values, residual, rows, V3DegreeOfFreedomLedger.EquationFamily.VAPOR_LIQUID_EQUILIBRIUM, node, component, column,
                        -free / (hydrocarbon + water));
            }
            add(values, residual, rows, V3DegreeOfFreedomLedger.EquationFamily.WATER_SATURATION, node, -1, column,
                    free * (1.0 / water - 1.0 / (hydrocarbon + water)));
            add(values, residual, rows, V3DegreeOfFreedomLedger.EquationFamily.ENERGY_BALANCE, node, -1, column, -free * enthalpy);
            add(values, residual, rows, V3DegreeOfFreedomLedger.EquationFamily.ENERGY_BALANCE, source, -1, column, free * enthalpy);
        }
        for (int column = 0; column < values.length; column++) {
            var id = fixture.coordinates().unknowns().get(column).id();
            int node = id.node();
            var derivatives = fixture.evaluator().localDerivatives(state, node, fixture.thermo().newWorkspace());
            double liquidEnergy = fixture.evaluator().localTerms(state, node, fixture.thermo().newWorkspace()).liquidPhaseEnergy();
            for (int component = 0; component < components; component++) {
                add(values, residual, rows, V3DegreeOfFreedomLedger.EquationFamily.VAPOR_LIQUID_EQUILIBRIUM, node, component, column,
                        derivatives.equilibriumDerivative(id.family(), id.component(), component));
            }
            add(values, residual, rows, V3DegreeOfFreedomLedger.EquationFamily.WATER_SATURATION, node, -1, column,
                    derivatives.waterSaturationDerivative(id.family(), id.component()));
            double liquid = derivatives.liquidEnergyDerivative(id.family(), id.component());
            double vapor = derivatives.vaporEnergyDerivative(id.family(), id.component());
            double freeWater = derivatives.freeWaterEnergyDerivative(id.family());
            add(values, residual, rows, V3DegreeOfFreedomLedger.EquationFamily.ENERGY_BALANCE, node, -1, column, -(liquid + vapor + freeWater));
            if (node <= trays) {
                add(values, residual, rows, V3DegreeOfFreedomLedger.EquationFamily.ENERGY_BALANCE, node + 1, -1, column,
                        problem.freeWaterFalls(node) ? freeWater : 0.0);
                double split = problem.nodeSideDrawMolPerSecond(node) > 0.0
                        && id.family() == V3DegreeOfFreedomLedger.UnknownFamily.LIQUID_COMPONENT_FLOW
                        ? problem.liquidWithdrawalFraction(state, node) * state.liquidFlow(node, id.component())
                                / V3SideDrawSpec.liquidTotal(state, node) * liquidEnergy : 0.0;
                add(values, residual, rows, V3DegreeOfFreedomLedger.EquationFamily.ENERGY_BALANCE, node + 1, -1, column,
                        (node == 0 ? reflux : 1.0 - problem.liquidWithdrawalFraction(state, node)) * liquid + split);
            }
            if (node >= 2) {
                add(values, residual, rows, V3DegreeOfFreedomLedger.EquationFamily.ENERGY_BALANCE, node - 1, -1, column, vapor);
            }
        }
        return values;
    }

    private static void addFlow(double[][] values, Map<V3DegreeOfFreedomLedger.UnknownId, Integer> columns, V3DryMeshState state,
            int row, double scale, boolean liquid, int node, int component, double coefficient) {
        Integer column = columns.get(new V3DegreeOfFreedomLedger.UnknownId(liquid
                ? V3DegreeOfFreedomLedger.UnknownFamily.LIQUID_COMPONENT_FLOW
                : V3DegreeOfFreedomLedger.UnknownFamily.VAPOR_COMPONENT_FLOW, node, component));
        if (column == null) return;
        values[row][column] += coefficient * (liquid ? state.liquidFlow(node, component) : state.vaporFlow(node, component)) / scale;
    }

    private static void add(double[][] values, V3MeshResidual residual, Map<V3DegreeOfFreedomLedger.EquationId, Integer> rows,
            V3DegreeOfFreedomLedger.EquationFamily family, int node, int component, int column, double derivative) {
        Integer row = rows.get(new V3DegreeOfFreedomLedger.EquationId(family, node, component));
        if (row != null) values[row][column] += derivative / residual.scale(row);
    }

    /**
     * Batch 2026-12-23-codebase-optimization: an iteration takes the residual its line search evaluated, so each one must
     * be the residual of the state it stands at.
     */
    @Test
    void everyNewtonIterationReadsTheResidualOfItsOwnState() {
        V3PengRobinsonThermo thermo = V3TestInputs.mediumCrudeThermo();
        V3ColumnInput input = featuredInput("draw");
        V3ColumnProblem problem = V3ColumnProblemResolver.resolve(input, V3CondenserPhaseBranch.TWO_PHASE);
        V3DryMeshState state = V3ColumnInitializer.initialize(
                problem, thermo, thermo.newWorkspace(), V3ColumnInitializer.Mode.SEQUENTIAL_MATERIAL_VLE).state();
        double feed = thermo.flashTP(input.feedTemperatureKelvin(),
                problem.nodePressurePascal(problem.topology().feedTrayNumber()),
                input.feedComponentMolarFlowsMolPerSecond(), thermo.newWorkspace()).molarEnthalpyJoulesPerMol();
        V3MeshResidualEvaluator evaluator = new V3MeshResidualEvaluator(problem, thermo, feed);
        List<V3DryMeshState> sampled = new ArrayList<>();
        V3SimultaneousColumnSolver.solveWithContinuationLocalBlocks(problem, evaluator, new V3DryMeshCoordinateMap(problem), state,
                thermo::newWorkspace, 6, 1.0e-9, V3SolveControl.UNBOUNDED, new V3SimultaneousColumnSolver.NewtonTrace() {
                    @Override public void sampledIteration(int iteration, V3MeshResidual residual, double scaledMerit) { }

                    @Override public void sampledState(
                            int iteration, V3DryMeshState at, V3MeshResidual residual, double scaledMerit) {
                        V3MeshResidual fresh = evaluator.evaluate(at, thermo.newWorkspace());
                        for (int row = 0; row < fresh.size(); row++) {
                            assertBitsEqual(fresh.physicalValue(row), residual.physicalValue(row), iteration + " " + fresh.equation(row));
                            assertBitsEqual(fresh.scale(row), residual.scale(row), iteration + " scale of " + fresh.equation(row));
                        }
                        sampled.add(at);
                    }
                });
        assertTrue(sampled.stream().distinct().count() > 1, "the solve must take a step");
    }

    // Merged from V3BlockJacobianOwnershipTest.
    @Test
    void copyingConstructorAndOwnedAssemblyBothKeepAccessorSnapshotsIndependent() {
        V3StageBlockLayout layout = new V3StageBlockLayout(
                V3TruncationSupportTest.problem(V3CondenserPhaseBranch.TWO_PHASE, 0.0, 2));
        for (boolean owned : new boolean[]{false, true}) {
            double[][][] lower = blocks(layout, -1);
            double[][][] diagonal = blocks(layout, 0);
            double[][][] upper = blocks(layout, 1);
            diagonal[0][0][0] = -0.0;
            diagonal[0][0][1] = 3.5;
            V3BlockJacobian matrix = owned ? V3BlockJacobian.fromOwnedBlocks(layout, lower, diagonal, upper, 0)
                    : new V3BlockJacobian(layout, lower, diagonal, upper, 0);
            if (!owned) diagonal[0][0][1] = 99;
            double[][] snapshot = matrix.diagonal(0);
            snapshot[0][0] = 9;
            snapshot[0][1] = 99;
            snapshot[1] = new double[1];
            assertEquals(Double.doubleToRawLongBits(-0.0), Double.doubleToRawLongBits(matrix.diagonal(0)[0][0]));
            assertEquals(3.5, matrix.diagonal(0)[0][1]);
            assertEquals(3.5, matrix.toBandedMatrix().get(0, 1));
        }
    }

    @Test
    void ownedAssemblyStillRejectsInvalidShapesAndNonfiniteEntries() {
        V3StageBlockLayout layout = new V3StageBlockLayout(
                V3TruncationSupportTest.problem(V3CondenserPhaseBranch.TWO_PHASE, 0.0, 2));
        double[][][] diagonal = blocks(layout, 0);
        diagonal[0][0][0] = Double.NaN;
        assertThrows(IllegalArgumentException.class,
                () -> V3BlockJacobian.fromOwnedBlocks(layout, blocks(layout, -1), diagonal, blocks(layout, 1), 0));
        assertThrows(IllegalArgumentException.class,
                () -> V3BlockJacobian.fromOwnedBlocks(layout, blocks(layout, 0), blocks(layout, 0), blocks(layout, 1), 0));
    }

    private static double[][][] blocks(V3StageBlockLayout layout, int offset) {
        double[][][] blocks = new double[layout.nodeCount()][][];
        for (int node = 0; node < blocks.length; node++) {
            int columnNode = node + offset;
            blocks[node] = new double[layout.size(node)][columnNode < 0 || columnNode >= blocks.length ? 0 : layout.size(columnNode)];
        }
        return blocks;
    }
}
