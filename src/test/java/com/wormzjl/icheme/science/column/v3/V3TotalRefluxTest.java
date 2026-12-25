package com.wormzjl.icheme.science.column.v3;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.material.PilotAqueousTestCatalog;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * Total reflux (package C3 of batch 2026-12-25-amine-absorption): all condensed liquid returns and the condenser's vapour is
 * the only overhead product, as an amine regenerator and a sour water stripper run.
 *
 * <p>The column: 100 mol/s of water with ethanol (0.10) and 2 mol/s of nitrogen at 340 K onto tray 4 of ten, at 1 atm, the
 * condenser at 320 K. Nitrogen leaves overhead saturated with ethanol and water; the rest of the ethanol leaves in the
 * bottoms.</p>
 */
class V3TotalRefluxTest {
    private static final String PILOT = PilotAqueousTestCatalog.PACKAGE_ID;
    private static final MaterialCatalog VIEW = PilotAqueousTestCatalog.catalog().restrict(PILOT, List.of("Water", "Ethanol", "Nitrogen"));
    private static final List<String> IDS = VIEW.requirePackage(PILOT).components();
    private static final V3ColumnSpecification TOTAL = new V3ColumnSpecification.TotalReflux();
    private static final double DUTY = 1.77e6;

    @Test
    void theSplitOfARatioKeepsItsExpressionAndTotalRefluxReturnsAll() {
        for (double ratio : new double[] {0, 0.1, 1.0 / 3, 2, 4.17, 200, 1e10}) {
            var split = V3Reflux.of(column(new V3ColumnSpecification.OrganicRefluxRatio(ratio), DUTY));
            assertEquals(Double.doubleToRawLongBits(ratio / (1.0 + ratio)), Double.doubleToRawLongBits(split.returnedFraction()));
            assertEquals(Double.doubleToRawLongBits(1.0 / (1.0 + ratio)), Double.doubleToRawLongBits(split.distillateFraction()));
            assertEquals(ratio > 0, split.returnsLiquid());
            assertFalse(split.total());
        }
        var total = V3Reflux.of(column(TOTAL, DUTY));
        assertTrue(total.total() && total.returnsLiquid());
        assertEquals(1.0, total.returnedFraction());
        assertEquals(0.0, total.distillateFraction());
    }

    @Test
    void theSystemIsSquareWithTheVapourAsTheOutletAndHasNoOtherBranch() {
        var ratio = V3ColumnProblemResolver.resolve(column(new V3ColumnSpecification.OrganicRefluxRatio(2), DUTY),
                V3CondenserPhaseBranch.TWO_PHASE).degreeOfFreedomLedger();
        var total = V3ColumnProblemResolver.resolve(column(TOTAL, DUTY), V3CondenserPhaseBranch.TWO_PHASE).degreeOfFreedomLedger();
        assertTrue(total.isValid(), total::humanReadableDiagnostic);
        assertEquals(total.unknownCount(), total.structuralRank());
        assertEquals(total.unknownCount(), total.equationCount());
        assertEquals(ratio.unknownCount(), total.unknownCount(), "the split is a coefficient: no unknown and no row");
        for (var branch : new V3CondenserPhaseBranch[] {V3CondenserPhaseBranch.LIQUID_ONLY, V3CondenserPhaseBranch.VAPOR_ONLY}) {
            assertThrows(IllegalArgumentException.class, () -> V3ColumnProblemResolver.resolve(column(TOTAL, DUTY), branch), branch::name);
        }
    }

    /** Without a reflux control the ledger's typed refusal is the answer on every route, not an exception. */
    @Test
    void aMissingRefluxControlIsAnInvalidInput() {
        var whole = column(TOTAL, DUTY);
        var missing = new V3ColumnInput(whole.schemaVersion(), whole.packageId(), whole.assayId(), whole.componentBasis(),
                whole.feedComponentMolarFlowsMolPerSecond(), whole.feedTemperatureKelvin(), whole.stageCount(), whole.feedStageNumber(),
                whole.topPressurePascal(), whole.stagePressureDropPascal(),
                whole.specifications().stream().filter(s -> !(s instanceof V3ColumnSpecification.TotalReflux)).toList(), whole.sideDraws());
        var outcomes = List.of(MaterialRuntime.with(VIEW, PILOT, () -> V3TestInputs.calculate(missing)),
                MaterialRuntime.with(VIEW, PILOT, () -> V3ColumnCalculator.calculateWithStrategy(missing, V3SolveControl.UNBOUNDED,
                        V3SolveStrategy.AGGRESSIVE, null, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO)));
        for (var outcome : outcomes) {
            var failure = assertInstanceOf(V3ColumnOutcome.Failure.class, outcome, outcome::toString);
            assertEquals(V3SolverFailureCode.INVALID_INPUT, failure.code(), failure::toString);
            assertTrue(failure.summary().contains("MISSING_CONTROL"), failure::summary);
        }
    }

    @Test
    void onlyTheTemperatureAndTheDutyHaveASingleValue() {
        var input = column(TOTAL, DUTY);
        assertEquals(320, V3ColumnCalculator.specValue(input, V3ColumnSpecification.CondenserOutletTemperature.class));
        assertEquals(DUTY, V3ColumnCalculator.specValue(input, V3ColumnSpecification.ReboilerDuty.class));
        assertThrows(IllegalArgumentException.class, () -> V3ColumnCalculator.specValue(input, V3ColumnSpecification.OrganicRefluxRatio.class));
    }

    @Test
    void theColumnSolvesColdAndClosesWithoutADistillate() {
        assertSolves(DUTY);
    }

    @Test
    void theColumnSolvesColdAtHalfTheDuty() {
        assertSolves(DUTY / 2);
    }

    @Test
    void theColumnSolvesColdAtTwiceTheDuty() {
        assertSolves(DUTY * 2);
    }

    /**
     * A ratio's column loses the liquid distillate L/(1 + R), so it stands off the total-reflux one in proportion to
     * 1/(1 + R) and meets it within the closure where that distillate is below it.
     */
    @Test
    void aGrowingRatioMeetsTotalReflux() {
        var total = solve(column(TOTAL, DUTY));
        var at200 = warm(200, total);
        var at20000 = warm(20_000, at200);
        var at1e10 = warm(1e10, at20000);
        double coarse = distance(total, at200), fine = distance(total, at20000), last = distance(total, at1e10);
        System.out.printf(Locale.ROOT, "C3: off total reflux, mol/s: ratio 200 %.4e, 2e4 %.4e, 1e10 %.4e; distillate at 200 %.4e%n",
                coarse, fine, last, stream(at200, "distillate_liquid").molarFlowMolPerSecond());
        assertEquals(201.0 / 20_001.0, fine / coarse, 0.05 * 201.0 / 20_001.0);
        assertEquals(0, last, 1e-6 * 102, "within the closure");
    }

    @Test
    void theRequestScreenDigestAndLearnedStartKnowTotalReflux() {
        var drawn = with(column(TOTAL, DUTY), List.of(new V3SideDrawSpec(2, 60)));
        assertEquals(V3LiquidSupplyScreen.Verdict.NONE, V3LiquidSupplyScreen.evaluate(drawn), "the condenser's heat, not the feed, bounds the reflux");
        var digests = new java.util.HashSet<String>();
        for (var reflux : List.of(TOTAL, new V3ColumnSpecification.OrganicRefluxRatio(1), new V3ColumnSpecification.OrganicRefluxRatio(200))) {
            var problem = V3ColumnProblemResolver.resolve(column(reflux, DUTY), V3CondenserPhaseBranch.TWO_PHASE);
            digests.add(V3InputDigest.of(problem, "f", "p", "a").toString());
        }
        assertEquals(3, digests.size());
        assertEquals(Double.POSITIVE_INFINITY, V3GeneralNeuralFeatures.global(column(TOTAL, DUTY))[7], "outside every trained bound");
        assertNotEquals(column(TOTAL, DUTY), column(new V3ColumnSpecification.OrganicRefluxRatio(1), DUTY));
    }

    private static void assertSolves(double duty) {
        var success = solve(column(TOTAL, duty));
        var result = success.result();
        System.out.printf(Locale.ROOT, "C3: duty %.3f MW, overhead %s, bottoms %s, %d Newton iterations, %s%n", duty / 1e6,
                stream(success, "overhead_vapor"), stream(success, "bottoms_liquid"), success.diagnostics().newtonIterations(), success.diagnostics().solvePath());
        assertTrue(result.acceptanceAudit().accepted());
        assertEquals(V3ConvergenceEvidence.MAXIMUM_LOG_FLOW_CHANGE, result.closureTolerance(), "the strict closure");
        assertEquals(V3CondenserPhaseBranch.TWO_PHASE, result.problem().topology().condenserPhaseBranch());
        assertEquals(List.of("overhead_vapor", "bottoms_liquid"), result.streams().stream().map(V3ColumnStreamProperties::streamId).toList());
        double[] feed = result.problem().input().feedComponentMolarFlowsMolPerSecond();
        double[] out = add(flows(success, "overhead_vapor"), flows(success, "bottoms_liquid"));
        for (int i = 0; i < feed.length; i++) assertEquals(feed[i], out[i], 1e-6, IDS.get(i));
        assertEquals(320, stream(success, "overhead_vapor").temperatureKelvin());
        // Nitrogen goes overhead, saturated: at 320 K the liquid's vapour pressure is 11 (water) to 25 kPa (ethanol) of 101.
        double nitrogen = flows(success, "overhead_vapor")[IDS.indexOf("Nitrogen")] / Arrays.stream(flows(success, "overhead_vapor")).sum();
        assertTrue(nitrogen > 0.70 && nitrogen < 0.92, "nitrogen fraction " + nitrogen);
    }

    /** The largest difference of a component's flow in the overhead vapour and the bottoms. */
    private static double distance(V3ColumnOutcome.Success a, V3ColumnOutcome.Success b) {
        double worst = 0;
        for (String id : List.of("overhead_vapor", "bottoms_liquid")) {
            double[] x = flows(a, id), y = flows(b, id);
            for (int i = 0; i < x.length; i++) worst = Math.max(worst, Math.abs(x[i] - y[i]));
        }
        return worst;
    }

    private static V3ColumnOutcome.Success solve(V3ColumnInput input) {
        var outcome = MaterialRuntime.with(VIEW, PILOT, () -> V3TestInputs.calculate(input));
        return assertInstanceOf(V3ColumnOutcome.Success.class, outcome, outcome::toString);
    }

    private static V3ColumnOutcome.Success warm(double ratio, V3ColumnOutcome.Success from) {
        var input = column(new V3ColumnSpecification.OrganicRefluxRatio(ratio), DUTY);
        var outcome = MaterialRuntime.with(VIEW, PILOT, () -> V3ColumnCalculator.calculateWithStrategy(input, V3SolveControl.UNBOUNDED,
                V3SolveStrategy.DRIFT_SPEC, from.result().warmSeed().orElseThrow(), V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO));
        var success = assertInstanceOf(V3ColumnOutcome.Success.class, outcome, outcome::toString);
        assertTrue(success.diagnostics().solvePath().startsWith("warm/"), success.diagnostics().solvePath());
        return success;
    }

    private static V3ColumnStreamProperties stream(V3ColumnOutcome.Success success, String id) {
        return success.result().streams().stream().filter(s -> s.streamId().equals(id)).findFirst().orElseThrow();
    }

    private static double[] flows(V3ColumnOutcome.Success success, String id) {
        var stream = stream(success, id);
        return stream.moleFractions().stream().mapToDouble(f -> f.moleFraction() * stream.molarFlowMolPerSecond()).toArray();
    }

    private static double[] add(double[] a, double[] b) {
        double[] sum = a.clone();
        for (int i = 0; i < sum.length; i++) sum[i] += b[i];
        return sum;
    }

    private static V3ColumnInput column(V3ColumnSpecification reflux, double duty) {
        double[] feed = new double[IDS.size()];
        feed[IDS.indexOf("Water")] = 90;
        feed[IDS.indexOf("Ethanol")] = 10;
        feed[IDS.indexOf("Nitrogen")] = 2;
        return V3TestInputs.dry(V3ColumnInput.SCHEMA_VERSION, PILOT, "icheme:none", new V3ComponentBasis(IDS), feed, 340, 10, 4,
                101_325, 0, List.of(new V3ColumnSpecification.CondenserOutletTemperature(320), reflux, new V3ColumnSpecification.ReboilerDuty(duty)));
    }

    private static V3ColumnInput with(V3ColumnInput input, List<V3SideDrawSpec> draws) {
        return new V3ColumnInput(input.schemaVersion(), input.packageId(), input.assayId(), input.componentBasis(),
                input.feedComponentMolarFlowsMolPerSecond(), input.feedTemperatureKelvin(), input.stageCount(), input.feedStageNumber(),
                input.topPressurePascal(), input.stagePressureDropPascal(), input.specifications(), draws);
    }
}
