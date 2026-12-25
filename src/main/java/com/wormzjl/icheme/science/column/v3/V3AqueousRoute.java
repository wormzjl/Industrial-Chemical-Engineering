package com.wormzjl.icheme.science.column.v3;

import static com.wormzjl.icheme.science.column.v3.V3AttemptLoop.runRung;
import static com.wormzjl.icheme.science.column.v3.V3ColumnCalculator.MAXIMUM_NEWTON_ITERATIONS;
import static com.wormzjl.icheme.science.column.v3.V3ColumnCalculator.publishesSuccess;
import static com.wormzjl.icheme.science.column.v3.V3SolveReport.boundedSummary;
import static com.wormzjl.icheme.science.column.v3.V3SolveReport.mergedEvents;

import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException;
import com.wormzjl.icheme.science.math.DeterministicMath;
import java.util.List;

/**
 * The cold start of a column with chemistry (package C4 of batch 2026-12-25-amine-absorption): the whole request from the
 * aqueous seed ({@link V3AqueousInitializer}); where that fails, the request at twice its reboiler duty from the same seed,
 * brought down to its own duty in warm steps. A boiling column is easier to start than one that barely strips. None of the
 * classical rungs runs: their seeds, grids and pressure anchors are those of a crude.
 */
final class V3AqueousRoute {
    private static final double CONTINUATION_DUTY_FACTOR = 2.0;
    private static final int CONTINUATION_STEPS = 4;

    private V3AqueousRoute() {}

    static V3SolvePass solve(V3ColumnInput input, V3ColumnProblem problem, V3ColumnProperties thermo, V3SolveControl control,
            V3SolvePolicy policy, CondenserAttempts condenserAttempts) {
        V3SolvePass direct = rung(problem, thermo, seed(problem, thermo), control, "cold/aqueous/fine-fd", policy, condenserAttempts);
        double duty = V3ColumnCalculator.specValue(input, V3ColumnSpecification.ReboilerDuty.class);
        if (publishesSuccess(direct.attempt(), direct.audit()) || !(duty > 0.0)) return direct;
        V3DryMeshState state = null;
        for (int step = 0; step <= CONTINUATION_STEPS; step++) {
            control.checkpoint();
            double factor = DeterministicMath.pow(CONTINUATION_DUTY_FACTOR, 1.0 - step / (double) CONTINUATION_STEPS);
            V3ColumnProblem stage = step == CONTINUATION_STEPS ? problem : V3ColumnProblemResolver.resolve(
                    withReboilerDuty(input, factor * duty), problem.topology().condenserPhaseBranch());
            V3SolvePass pass = rung(stage, thermo, state == null ? seed(stage, thermo) : state, control,
                    "cold/aqueous/duty-continuation/fine-fd", policy, condenserAttempts);
            if (!publishesSuccess(pass.attempt(), pass.audit())) return direct;
            if (step == CONTINUATION_STEPS) return withoutFallback(pass, mergedEvents(
                    List.of("aqueous start failed; reboiler duty brought down from twice its value"), pass.solverEvents()));
            state = pass.attempt().state();
        }
        return direct;
    }

    private static V3SolvePass rung(V3ColumnProblem problem, V3ColumnProperties thermo, V3DryMeshState seed, V3SolveControl control,
            String path, V3SolvePolicy policy, CondenserAttempts condenserAttempts) {
        V3SolvePass pass = runRung(problem, thermo, seed, control, path,
                RungOptions.of(ContinuationJacobianPolicy.STAGE_LOCAL_BLOCKS, MAXIMUM_NEWTON_ITERATIONS), policy, condenserAttempts);
        return withoutFallback(pass, pass.solverEvents());
    }

    /** The pass closed to the classical material-closed fallback. */
    private static V3SolvePass withoutFallback(V3SolvePass pass, List<String> events) {
        return new V3SolvePass(pass.attempt(), pass.audit(), pass.feedMolarEnthalpyJoulesPerMol(), pass.solvePath(),
                pass.recoverySeed(), pass.terminalStageCount(), pass.reachedRequestedProblem(), pass.attemptedRequestedProblem(),
                false, events, pass.prepared());
    }

    private static V3DryMeshState seed(V3ColumnProblem problem, V3ColumnProperties thermo) {
        try {
            return V3AqueousInitializer.initialize(problem, thermo, thermo.newWorkspace());
        } catch (V3ThermoException | IllegalArgumentException failure) {
            throw new InitializationFailure("V3 aqueous initialization failed: " + boundedSummary(failure.getMessage()), failure);
        }
    }

    private static V3ColumnInput withReboilerDuty(V3ColumnInput input, double watts) {
        return new V3ColumnInput(input.schemaVersion(), input.packageId(), input.assayId(), input.componentBasis(),
                input.feedComponentMolarFlowsMolPerSecond(), input.feedTemperatureKelvin(), input.stageCount(), input.feedStageNumber(),
                input.topPressurePascal(), input.stagePressureDropPascal(), V3ContinuationLadder.withReboilerDuty(input, watts),
                input.sideDraws(), input.steamFeeds(), input.pumparounds(), input.columnDiameterMetres(),
                input.refluxFreeWaterMolPerSecond(), input.chemistry());
    }
}
