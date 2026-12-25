package com.wormzjl.icheme.science.column.v3;

import static com.wormzjl.icheme.science.column.v3.V3AttemptLoop.runRung;
import static com.wormzjl.icheme.science.column.v3.V3ColumnCalculator.MAXIMUM_NEWTON_ITERATIONS;
import static com.wormzjl.icheme.science.column.v3.V3ColumnCalculator.publishesSuccess;
import static com.wormzjl.icheme.science.column.v3.V3SolveReport.boundedSummary;
import static com.wormzjl.icheme.science.column.v3.V3SolveReport.mergedEvents;

import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException;
import java.util.List;

/**
 * The cold start of a column without condenser and reboiler (package A1 of batch 2026-12-25-amine-absorption): the whole
 * request from Kremser's seed ({@link V3AbsorberInitializer}). Where that fails, a column of fewer trays refined to the
 * request; where that fails, the request with equilibrium trays, whose efficiencies come down to the set ones in
 * {@value #EFFICIENCY_STEPS} warm steps.
 */
final class V3AbsorberRoute {
    private static final int EFFICIENCY_STEPS = 4;

    private V3AbsorberRoute() {}

    static V3SolvePass solve(V3ColumnInput input, V3ColumnProblem problem, V3ColumnProperties thermo, V3SolveControl control,
            V3SolvePolicy policy, CondenserAttempts attempts) {
        V3SolvePass direct = null;
        RuntimeException refused = null;
        try {
            direct = rung(problem, thermo, seed(problem, thermo), control, "cold/absorber/fine-fd", policy, attempts);
            if (publishesSuccess(direct.attempt(), direct.audit())) return direct;
        } catch (V3ThermoException | InitializationFailure failure) {
            refused = failure;
        }
        for (boolean byTrays : new boolean[] {true, false}) {
            try {
                V3SolvePass pass = byTrays ? byTrays(input, thermo, control, policy, attempts) : byEfficiency(input, thermo, control, policy, attempts);
                if (pass != null) return withEvents(pass, mergedEvents(List.of(byTrays ? "absorber start failed; solved from a column of fewer trays"
                        : "absorber start failed; solved from equilibrium trays"), pass.solverEvents()));
            } catch (V3ThermoException | InitializationFailure failure) {
                // A rung that did not start is a rung that failed: the whole request's own failure stands.
            }
        }
        if (direct == null) throw refused;
        return direct;
    }

    /** The request from a column of fewer trays, or null where a rung fails. */
    private static V3SolvePass byTrays(V3ColumnInput input, V3ColumnProperties thermo, V3SolveControl control, V3SolvePolicy policy, CondenserAttempts attempts) {
        V3SolvePass pass = null;
        for (int count : V3ContinuationLadder.continuationStageCounts(input.stageCount())) {
            if (pass == null && count == input.stageCount()) return null;
            V3ColumnProblem stage = problem(count == input.stageCount() ? input : V3ContinuationLadder.withStageGeometry(input, count));
            pass = rung(stage, thermo, pass == null ? seed(stage, thermo) : V3ContinuationLadder.continuationSeed(
                    stage, pass.prepared().problem().topology(), pass.attempt().state(), thermo, control), control,
                    "cold/absorber/stage-continuation/fine-fd", policy, attempts);
            if (!publishesSuccess(pass.attempt(), pass.audit())) return null;
        }
        return pass;
    }

    /** The request from its own equilibrium trays, or null where a step fails or it has no efficiencies. */
    private static V3SolvePass byEfficiency(V3ColumnInput input, V3ColumnProperties thermo, V3SolveControl control, V3SolvePolicy policy, CondenserAttempts attempts) {
        if (input.trayEfficiencies() == null) return null;
        V3SolvePass pass = null;
        for (int step = 0; step <= EFFICIENCY_STEPS; step++) {
            V3ColumnProblem stage = problem(input.withTrayEfficiencies(input.trayEfficiencies().fromEquilibrium(step / (double) EFFICIENCY_STEPS)));
            pass = rung(stage, thermo, pass == null ? seed(stage, thermo) : pass.attempt().state(), control,
                    "cold/absorber/efficiency-continuation/fine-fd", policy, attempts);
            if (!publishesSuccess(pass.attempt(), pass.audit())) return null;
        }
        return pass;
    }

    private static V3ColumnProblem problem(V3ColumnInput input) {
        return V3ColumnProblemResolver.resolve(input, V3CondenserPhaseBranch.VAPOR_ONLY);
    }

    private static V3SolvePass rung(V3ColumnProblem problem, V3ColumnProperties thermo, V3DryMeshState seed, V3SolveControl control,
            String path, V3SolvePolicy policy, CondenserAttempts attempts) {
        control.checkpoint();
        V3SolvePass pass = runRung(problem, thermo, seed, control, path,
                RungOptions.of(ContinuationJacobianPolicy.STAGE_LOCAL_BLOCKS, MAXIMUM_NEWTON_ITERATIONS), policy, attempts);
        return withEvents(pass, pass.solverEvents());
    }

    /** The pass with these events, closed to the classical material-closed fallback. */
    private static V3SolvePass withEvents(V3SolvePass pass, List<String> events) {
        return new V3SolvePass(pass.attempt(), pass.audit(), pass.feedMolarEnthalpyJoulesPerMol(), pass.solvePath(),
                pass.recoverySeed(), pass.terminalStageCount(), pass.reachedRequestedProblem(), pass.attemptedRequestedProblem(),
                false, events, pass.prepared());
    }

    private static V3DryMeshState seed(V3ColumnProblem problem, V3ColumnProperties thermo) {
        try {
            return V3AbsorberInitializer.initialize(problem, thermo, thermo.newWorkspace());
        } catch (V3ThermoException | IllegalArgumentException failure) {
            throw new InitializationFailure("V3 absorber initialization failed: " + boundedSummary(failure.getMessage()), failure);
        }
    }
}
