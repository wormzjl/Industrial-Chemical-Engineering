package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.column.v3.V3SimultaneousColumnSolver.NewtonTrace;

import com.wormzjl.icheme.science.column.v3.thermo.V3FlashResult;
import com.wormzjl.icheme.science.column.v3.thermo.V3FeedPhase;
import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CancellationException;

import static com.wormzjl.icheme.science.column.v3.V3AttemptLoop.audit;
import static com.wormzjl.icheme.science.column.v3.V3AttemptLoop.correctCondenserPhase;
import static com.wormzjl.icheme.science.column.v3.V3AttemptLoop.prepareAttempt;
import static com.wormzjl.icheme.science.column.v3.V3AttemptLoop.runRung;
import static com.wormzjl.icheme.science.column.v3.V3AttemptLoop.solveSingleProblem;
import static com.wormzjl.icheme.science.column.v3.V3ContinuationLadder.hasCondenserPhaseMismatch;
import static com.wormzjl.icheme.science.column.v3.V3ContinuationLadder.initializeForSolve;
import static com.wormzjl.icheme.science.column.v3.V3ContinuationLadder.originalProblem;
import static com.wormzjl.icheme.science.column.v3.V3ContinuationLadder.recoverWithBubblePointProjection;
import static com.wormzjl.icheme.science.column.v3.V3ContinuationLadder.requiresPressureContinuation;
import static com.wormzjl.icheme.science.column.v3.V3ContinuationLadder.solvePressureContinuation;
import static com.wormzjl.icheme.science.column.v3.V3ContinuationLadder.solveStageContinuation;
import static com.wormzjl.icheme.science.column.v3.V3ContinuationLadder.withStageGeometry;
import static com.wormzjl.icheme.science.column.v3.V3ContinuationLadder.withoutPumparounds;
import static com.wormzjl.icheme.science.column.v3.V3ContinuationLadder.withoutSideDraws;
import static com.wormzjl.icheme.science.column.v3.V3ContinuationLadder.withoutSteamWithSurrogateDuty;
import static com.wormzjl.icheme.science.column.v3.V3FeatureRamp.recoverWithDrawRamp;
import static com.wormzjl.icheme.science.column.v3.V3SolveReport.boundedEvent;
import static com.wormzjl.icheme.science.column.v3.V3SolveReport.boundedSolvePath;
import static com.wormzjl.icheme.science.column.v3.V3SolveReport.failureCode;
import static com.wormzjl.icheme.science.column.v3.V3SolveReport.mergedEvents;
import static com.wormzjl.icheme.science.column.v3.V3SolveReport.sideDrawDiagnostic;
import static com.wormzjl.icheme.science.column.v3.V3SolveReport.stageTraceEvent;
import static com.wormzjl.icheme.science.column.v3.V3SolveReport.terminalFailure;
import static com.wormzjl.icheme.science.column.v3.V3SolveReport.waterDiagnostic;
import static com.wormzjl.icheme.science.column.v3.V3SolveReport.withdrawal;

/**
 * Stateless dry-V3 calculation façade for a fully immutable input snapshot.
 *
 * <p>This class has no Minecraft, cache, warm-state, executor, or packet dependency. A caller must arrange any
 * cancellation/deadline policy outside this direct numerical boundary. Every candidate is freshly audited before a
 * {@link V3ColumnOutcome.Success} can be returned.</p>
 *
 * <p>The façade keeps the entry points, the catalog pin, the branch order, {@code calculateBranch} with its warm
 * start, the acceptance gates and the diagnostics. The rungs live in {@link V3ContinuationLadder} (stage grids and
 * pressure legs), {@link V3FeatureRamp} (steam, stage heat and draws) and {@link V3AttemptLoop} (one rung's solve
 * and its condenser phase correction); the learned start in {@link V3LearnedRoute}; the publication in
 * {@link V3HydraulicPublish} (batch 2026-11-13-codebase-review, D-C1 to D-C4).</p>
 */
public final class V3ColumnCalculator {
    public static final int MAXIMUM_NEWTON_ITERATIONS = 128;
    public static final double SCALED_RESIDUAL_TOLERANCE = 1.0e-8;
    /** Fast interactive requests use the admitted gameplay closure; strict/offline requests retain 1e-8. */
    static final double AGGRESSIVE_CLOSURE_TOLERANCE = 1.0e-3;
    /**
     * Calibrated ratio of the request-only liquid-supply screen every existing entry point uses.
     *
     * <p>See {@link V3LiquidSupplyScreen}. Zero disables the calibrated tier and leaves only the physically
     * necessary {@code rho >= 1} rejection; a caller that wants the raw solver on a draw-wall specification
     * passes zero as the screen ratio.</p>
     */
    public static final double DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO = V3LiquidSupplyScreen.DEFAULT_CALIBRATED_RATIO;

    private V3ColumnCalculator() {}

    /** Offline export hook: called only after the requested state passes every publication gate. */
    public static V3ColumnOutcome calculateWithAcceptedProfile(V3ColumnInput input, V3SolveControl control,
            java.util.function.Consumer<V3NeuralSeed> observer) {
        return calculateWithAcceptedProfile(input, control, observer, DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO);
    }

    static V3ColumnOutcome calculateWithAcceptedProfile(V3ColumnInput input, V3SolveControl control,
            java.util.function.Consumer<V3NeuralSeed> observer, double liquidSupplyScreenRatio) {
        return calculate(input, control,
                new V3SolvePolicy(0.0, 0.0, V3ConvergenceEvidence.MAXIMUM_LOG_FLOW_CHANGE,
                        Objects.requireNonNull(observer, "observer")), liquidSupplyScreenRatio);
    }

    /**
     * Explicit initializer strategy at an authored liquid-supply screen ratio. The learned path never calls a
     * classical initializer before deciding whether backup is allowed.
     *
     * <p>Screening is a property of the request, so it happens once at this entry, before the neural
     * candidates and before any flash: the learned and classical routes publish the identical typed failure
     * for a screened specification. See {@link V3LiquidSupplyScreen}; {@code 0} disables the calibrated tier.</p>
     *
     * @throws IllegalArgumentException if the screen ratio is nonfinite or outside [0, 1]
     */
    public static V3ColumnOutcome calculate(V3ColumnInput input, V3SolveControl control,
            double cutoff, double closureFraction, V3InitializationOptions options, V3NeuralInitializer model,
            double liquidSupplyScreenRatio) {
        return calculate(input, control, cutoff, closureFraction, options, model, null, liquidSupplyScreenRatio,
                NewtonTrace.NONE);
    }

    /** Offline export after native seed correction; intermediate or parametric states are never exported. */
    public static V3ColumnOutcome calculateWithAcceptedProfile(V3ColumnInput input, V3SolveControl control,
            V3InitializationOptions options, V3NeuralInitializer model, java.util.function.Consumer<V3NeuralSeed> observer) {
        return calculate(input, control, 0, 0, options, model, Objects.requireNonNull(observer, "observer"),
                DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, NewtonTrace.NONE);
    }

    /**
     * Offline diagnostic seam: the unchanged learned path with a caller-owned Newton observation trace.
     *
     * <p>The trace only observes. It cannot change a step, a support, a budget or an outcome, and every
     * production entry point above passes {@link NewtonTrace#NONE}, so the traced and untraced paths
     * run the same arithmetic in the same order. It exists because the correction trajectory of a seed
     * that runs out of iterations or budget is not recoverable from the published evidence. A non-null
     * {@code observer} also exports the accepted profile, so a traced request can be audited like any other.</p>
     */
    static V3ColumnOutcome calculateWithNeuralTrace(V3ColumnInput input, V3SolveControl control,
            V3InitializationOptions options, V3NeuralInitializer model, NewtonTrace trace,
            java.util.function.Consumer<V3NeuralSeed> observer) {
        // The seam observes the production learned entry, so it screens on the same terms as that entry.
        return calculate(input, control, 0, 0, options, model, observer, DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO,
                Objects.requireNonNull(trace, "trace"));
    }

    private static V3ColumnOutcome calculate(V3ColumnInput input, V3SolveControl control,
            double cutoff, double closureFraction, V3InitializationOptions options, V3NeuralInitializer model,
            java.util.function.Consumer<V3NeuralSeed> observer, double liquidSupplyScreenRatio,
            NewtonTrace trace) {
        return com.wormzjl.icheme.science.material.MaterialRuntime.pinned(input.packageId(),
                () -> V3SolveScratch.within(() -> V3DrumAsSolved.within(null, () -> V3LearnedRoute.calculateInCatalog(input, control, cutoff, closureFraction, options, model, observer, liquidSupplyScreenRatio, trace))));
    }

    /** An audited pass may publish only when it solved the authored request itself, every wet row included. */
    static boolean publishesRequestedGeometry(V3SolvePass pass, V3ColumnInput input) {
        return pass.prepared().problem().input().equals(input)
                && !pass.prepared().problem().wetTraySet().isParametric();
    }

    /**
     * Calculates one dry V3 problem without sharing mutable numerical state across callers.
     *
     * <p>{@code control} is caller-owned cooperative cancellation: a cancellation exception from it intentionally
     * escapes unchanged so an outer service can publish its own typed deadline or cancellation completion.</p>
     *
     * <p>{@code stageTraceCutoffMoleFraction} freezes per-attempt stage support with an audited molar defect. It
     * is a mole fraction in [0, 0.01], not a feed filter. Zero uses the exact untruncated path. A failed truncated
     * chain retries once untruncated, except for admission failures and caller-owned cancellation.</p>
     *
     * <p>{@code convergenceClosureFraction} is the relative closure every residual row must reach: a component
     * balance closes to that fraction of its own local throughput, an equilibrium row to that difference in log
     * composition, a tray energy row to that fraction of {@code F_total * 1e5 W}. Zero selects the frozen
     * default {@link V3ConvergenceEvidence#MAXIMUM_LOG_FLOW_CHANGE} and reproduces the default path bit for
     * bit, including its digest and formulation label. A positive value loosens the Newton stop, the final-step
     * gate, the equilibrium and condenser-split audit limits and the two energy-closure audit limits together,
     * and appends a closure suffix to the formulation label so an accepted result at one closure can never be
     * mistaken for one at another.</p>
     *
     * <p>{@code liquidSupplyScreenRatio} is the calibrated tier of {@link V3LiquidSupplyScreen}: a request
     * whose authored side draws withdraw at least that fraction of the liquid reflux, feed and authored
     * pumparound condensation can deliver to their trays is typed {@code INFEASIBLE_SPECIFICATION} before any
     * flash, so it fails in microseconds instead of seconds. {@code 0} disables the calibrated tier, leaving
     * only the physically necessary {@code rho >= 1} rejection, and is how a research probe reaches the raw
     * solver on the draw-wall specifications this project intends to learn to solve.</p>
     *
     * <p>The screen reads nothing but the request, evaluates no thermodynamics and changes no digest,
     * closure, support rule, ramp schedule or acceptance limit.</p>
     *
     * @throws IllegalArgumentException if the cutoff or closure is out of range, or if the screen ratio is
     *         nonfinite or outside [0, 1]
     */
    public static V3ColumnOutcome calculate(
            V3ColumnInput input, V3SolveControl control, double stageTraceCutoffMoleFraction,
            double convergenceClosureFraction, double liquidSupplyScreenRatio) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(control, "control");
        V3TruncationSupport.requireCutoff(stageTraceCutoffMoleFraction);
        V3LiquidSupplyScreen.requireRatio(liquidSupplyScreenRatio);
        double closure = closureTolerance(convergenceClosureFraction);
        if (stageTraceCutoffMoleFraction == 0.0) {
            return closure == V3ConvergenceEvidence.MAXIMUM_LOG_FLOW_CHANGE
                    ? calculate(input, control, V3SolvePolicy.OFF, liquidSupplyScreenRatio)
                    : calculate(input, control, new V3SolvePolicy(0.0, 0.0, closure), liquidSupplyScreenRatio);
        }
        return V3DrumAsSolved.within(null, () -> V3TruncationFallback.calculate(stageTraceCutoffMoleFraction, attemptCutoff -> calculate(
                input, control, new V3SolvePolicy(stageTraceCutoffMoleFraction, attemptCutoff, closure),
                liquidSupplyScreenRatio)));
    }

    /** Re-solves a request using one of the repeat-request warm-start policies. */
    public static V3ColumnOutcome calculateWithStrategy(
            V3ColumnInput input, V3SolveControl control, V3SolveStrategy strategy,
            V3NeuralSeed warmStart, double liquidSupplyScreenRatio) {
        return calculateWithStrategy(input, control, strategy, warmStart, liquidSupplyScreenRatio, true);
    }

    /**
     * {@link #calculateWithStrategy} without the cold chain's last rung, the rise in pressure: for a caller that has other
     * requests to try first and asks for the rise once, after them ({@link #calculatePressureRise}).
     */
    public static V3ColumnOutcome calculateWithoutPressureRise(
            V3ColumnInput input, V3SolveControl control, V3SolveStrategy strategy,
            V3NeuralSeed warmStart, double liquidSupplyScreenRatio) {
        return calculateWithStrategy(input, control, strategy, warmStart, liquidSupplyScreenRatio, false);
    }

    private static V3ColumnOutcome calculateWithStrategy(
            V3ColumnInput input, V3SolveControl control, V3SolveStrategy strategy,
            V3NeuralSeed warmStart, double liquidSupplyScreenRatio, boolean rises) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(control, "control");
        Objects.requireNonNull(strategy, "strategy");
        V3LiquidSupplyScreen.requireRatio(liquidSupplyScreenRatio);
        return com.wormzjl.icheme.science.material.MaterialRuntime.pinned(input.packageId(),
                () -> V3SolveScratch.within(() -> V3DrumAsSolved.within(warmStart, () -> calculateInCatalog(input, control, policy(strategy, warmStart), liquidSupplyScreenRatio,
                        strategy, warmStart, rises))));
    }

    /**
     * Warm corrections already have a nearby certified state; keep their strict hydraulic polish. The coarse
     * ramp and no-second-pressure-solve policy are reserved for the expensive first interactive solve.
     */
    private static V3SolvePolicy policy(V3SolveStrategy strategy, V3NeuralSeed warmStart) {
        return strategy == V3SolveStrategy.AGGRESSIVE && warmStart == null ? V3SolvePolicy.OFF_FAST : V3SolvePolicy.OFF;
    }

    /** Whether {@code failure} of {@code input} is one a rise in pressure may answer ({@link #calculatePressureRise}). */
    public static boolean mayRiseInPressure(V3ColumnInput input, V3ColumnOutcome.Failure failure) {
        return V3ContinuationLadder.risesInPressure(input) && !failure.coolingBound() && !endsTheRequest(failure)
                && failure.code() != V3SolverFailureCode.INTERNAL_ERROR;
    }

    /** The rise in pressure alone, as {@link #calculateWithStrategy} runs it last with these arguments; null where it does not reach the request. */
    public static V3ColumnOutcome calculatePressureRise(
            V3ColumnInput input, V3SolveControl control, V3SolveStrategy strategy,
            V3NeuralSeed warmStart, double liquidSupplyScreenRatio) {
        return com.wormzjl.icheme.science.material.MaterialRuntime.pinned(input.packageId(),
                () -> V3SolveScratch.within(() -> calculatePressureRise(input, control, policy(strategy, warmStart), liquidSupplyScreenRatio, strategy)));
    }

    /**
     * Converts an authored closure request into the tolerance every gate uses.
     *
     * @throws IllegalArgumentException if the request is nonfinite or outside
     *         [0, {@link V3ConvergenceEvidence#MAXIMUM_CLOSURE_TOLERANCE}]
     */
    public static double closureTolerance(double convergenceClosureFraction) {
        if (!Double.isFinite(convergenceClosureFraction) || convergenceClosureFraction < 0.0
                || convergenceClosureFraction > V3ConvergenceEvidence.MAXIMUM_CLOSURE_TOLERANCE) {
            throw new IllegalArgumentException("V3 convergence closure fraction must be finite and in [0, 1e-3]");
        }
        return Math.max(V3ConvergenceEvidence.MAXIMUM_LOG_FLOW_CHANGE, convergenceClosureFraction);
    }

    /**
     * The strict classical calculation on {@code model} in place of the input's own ({@link V3ColumnProperties#of}), for a
     * test's model; no production caller. The caller runs it inside the catalog the model was built on.
     */
    static V3ColumnOutcome calculate(V3ColumnInput input, V3SolveControl control,
            java.util.function.Consumer<V3NeuralSeed> observer, V3ColumnProperties model) {
        Objects.requireNonNull(model, "model");
        return calculate(input, control, new V3SolvePolicy(0.0, 0.0, V3ConvergenceEvidence.MAXIMUM_LOG_FLOW_CHANGE,
                observer, null, false, requested -> model), DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO);
    }

    private static V3ColumnOutcome calculate(
            V3ColumnInput input, V3SolveControl control, V3SolvePolicy policy, double liquidSupplyScreenRatio) {
        return com.wormzjl.icheme.science.material.MaterialRuntime.pinned(input.packageId(),
                () -> V3SolveScratch.within(() -> V3DrumAsSolved.within(null, () -> calculateInCatalog(input, control, policy, liquidSupplyScreenRatio,
                        V3SolveStrategy.DRIFT_SPEC, null))));
    }

    private static V3ColumnOutcome calculateInCatalog(
            V3ColumnInput input, V3SolveControl control, V3SolvePolicy policy, double liquidSupplyScreenRatio,
            V3SolveStrategy strategy, V3NeuralSeed warmStart) {
        return calculateInCatalog(input, control, policy, liquidSupplyScreenRatio, strategy, warmStart, true);
    }

    private static V3ColumnOutcome calculateInCatalog(
            V3ColumnInput input, V3SolveControl control, V3SolvePolicy policy, double liquidSupplyScreenRatio,
            V3SolveStrategy strategy, V3NeuralSeed warmStart, boolean rises) {
        if (V3DrumAsSolved.second()) return calculateRefused(input, control, policy, liquidSupplyScreenRatio, strategy, warmStart, rises);
        return V3DrumAsSolved.kept(input, calculateRequest(input, control, policy, liquidSupplyScreenRatio, strategy, warmStart, rises));
    }

    /**
     * A request of a calculation that was refused ({@link V3DrumAsSolved}): its column without reflux where its condenser condenses nothing, or a start for the
     * one with reflux where it condenses a little; then, where a drum's phase was all that refused a pass, the request again with that pass
     * standing; else its failure.
     */
    private static V3ColumnOutcome calculateRefused(
            V3ColumnInput input, V3SolveControl control, V3SolvePolicy policy, double liquidSupplyScreenRatio,
            V3SolveStrategy strategy, V3NeuralSeed warmStart, boolean rises) {
        V3ColumnOutcome.Failure known = V3DrumAsSolved.failure(input);
        if (known != null && !unsolved(known)) return known;
        V3NeuralSeed condensing = null;
        // A column with chemistry has tried this already.
        if (input.chemistry() == null && !input.absorber()) {
            CondenserAttempts attempts = new CondenserAttempts();
            V3ColumnOutcome idle = calculateBranch(V3IdleCondenser.request(input), control, V3CondenserPhaseBranch.VAPOR_ONLY, policy, attempts, strategy, null, null);
            if (idle instanceof V3ColumnOutcome.Success) return idle;
            condensing = attempts.condensing();
            V3NeuralSeed start = refluxedStart(input, attempts, policy);
            if (start != null && calculateBranch(input, control, V3CondenserPhaseBranch.TWO_PHASE, policy, new CondenserAttempts(), strategy, start,
                    fromIdle(input)) instanceof V3ColumnOutcome.Success refluxed) return refluxed;
            if (known == null) known = (V3ColumnOutcome.Failure) idle;
        }
        V3ColumnOutcome again = V3DrumAsSolved.refused() || known == null ? calculateRequest(input, control, policy, liquidSupplyScreenRatio, strategy, warmStart, rises) : null;
        if (condensing != null && again instanceof V3ColumnOutcome.Success success && nearer(condensing, success, policy)) {
            V3NeuralSeed start = condensing;
            V3ColumnOutcome idle = V3DrumAsSolved.uncondensed(() -> calculateBranch(V3IdleCondenser.request(input), control, V3CondenserPhaseBranch.VAPOR_ONLY, policy,
                    new CondenserAttempts(), strategy, start, "cold/without-reflux"));
            if (idle instanceof V3ColumnOutcome.Success) return idle;
        }
        return again instanceof V3ColumnOutcome.Success || known == null ? again : withDryDraws(input, known);
    }

    /** Whether the drum of the column without reflux {@code idle} is nearer to its flash than that of {@code solved}, which stands as solved. */
    private static boolean nearer(V3NeuralSeed idle, V3ColumnOutcome.Success solved, V3SolvePolicy policy) {
        V3NeuralSeed profile = solved.result().warmSeed().orElseThrow();
        if (!profile.drumAsSolved()) return false;
        try {
            V3ColumnProperties thermo = policy.properties(idle.input());
            return V3IdleCondenser.departure(idle, thermo) < V3IdleCondenser.departure(profile, thermo);
        } catch (V3ThermoException unreadable) {
            return false;
        }
    }

    /** {@code failure}, which lower draws may answer where a side draw of {@code input} stands on a tray that is dry without reflux. */
    private static V3ColumnOutcome.Failure withDryDraws(V3ColumnInput input, V3ColumnOutcome.Failure failure) {
        if (input.sideDraws().isEmpty() || input.absorber() || failure.drawBound()) return failure;
        int wet = input.topFeedStageNumber();
        for (V3PumparoundSpec cooler : input.pumparounds()) if (cooler.dutyWatts() < 0.0) wet = Math.min(wet, cooler.returnTray());
        for (V3SideDrawSpec draw : input.sideDraws())
            if (draw.trayNumber() < wet) return new V3ColumnOutcome.Failure(failure.code(), failure.summary(), failure.diagnostics(), 1.0);
        return failure;
    }

    /** Whether another start may answer {@code failure}. */
    static boolean unsolved(V3ColumnOutcome.Failure failure) {
        return UNSOLVED.contains(failure.code());
    }

    private static V3ColumnOutcome calculateRequest(
            V3ColumnInput input, V3SolveControl control, V3SolvePolicy policy, double liquidSupplyScreenRatio,
            V3SolveStrategy strategy, V3NeuralSeed warmStart, boolean rises) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(control, "control");
        // The truncated flash is the PR78 model's alone.
        if (input.chemistry() != null && policy.requestedCutoff() > 0.0) {
            return terminalFailure(V3SolverFailureCode.INVALID_INPUT, "V3 chemistry takes no stage-trace cutoff", "input", List.of());
        }
        V3Admission.RequestAdmission admission = V3Admission.requestOnlyAdmission(input, liquidSupplyScreenRatio, policy.model());
        if (admission.typed()) return admission.failure();
        CondenserAttempts condenserAttempts = new CondenserAttempts();
        // Without a condenser there is one phase branch.
        if (input.absorber()) return calculateBranch(input, control, V3CondenserPhaseBranch.VAPOR_ONLY, policy, condenserAttempts, strategy, warmStart, null);
        V3ColumnOutcome outcome = input.chemistry() == null
                ? calculateFromSeeds(input, control, policy, condenserAttempts, strategy, warmStart)
                : calculateChemistry(input, control, policy, condenserAttempts, strategy, warmStart);
        if (!rises || !(outcome instanceof V3ColumnOutcome.Failure failure) || !V3ContinuationLadder.risesInPressure(input)
                || !condenserAttempts.allowsPressureRise() || endsTheRequest(failure)
                || failure.code() == V3SolverFailureCode.INTERNAL_ERROR) return outcome;
        // The last rung of the cold chain; the chain's own failure stands where it does not reach the request.
        V3ColumnOutcome risen = calculatePressureRise(input, control, policy, liquidSupplyScreenRatio, strategy);
        return risen == null ? outcome : risen;
    }

    /** A failure of the request itself, which no other start can change. */
    static boolean endsTheRequest(V3ColumnOutcome.Failure failure) {
        return failure.code() == V3SolverFailureCode.INVALID_INPUT
                || failure.code() == V3SolverFailureCode.PROPERTY_OUT_OF_RANGE
                || failure.code() == V3SolverFailureCode.INFEASIBLE_SPECIFICATION;
    }

    /** {@code known}, the failure of a request whose last start a deadline ended: its code, and a summary that says so first, for a player reads no more than its head. */
    static V3ColumnOutcome.Failure outOfTime(V3ColumnOutcome.Failure known) {
        String summary = "The last start ran out of time; a changed set point tries again. " + known.summary();
        return new V3ColumnOutcome.Failure(known.code(), summary.substring(0, Math.min(512, summary.length())), known.diagnostics(), known.withdrawal());
    }

    /**
     * A column with chemistry ({@link #calculateFromSeeds}). A request that no seed solves is reached from its column on another duty,
     * with its reflux and then without ({@link V3AqueousRoute#fromAnotherDuty}). A deadline that ends this last start leaves the
     * failure that is known by then ({@link #outOfTime}).
     */
    private static V3ColumnOutcome calculateChemistry(V3ColumnInput input, V3SolveControl control, V3SolvePolicy policy,
            CondenserAttempts condenserAttempts, V3SolveStrategy strategy, V3NeuralSeed warmStart) {
        V3ColumnOutcome outcome = calculateFromSeeds(input, control, policy, condenserAttempts, strategy, warmStart);
        if (!(outcome instanceof V3ColumnOutcome.Failure failure) || !UNSOLVED.contains(failure.code())) return outcome;
        CondenserAttempts spent = new CondenserAttempts();
        try {
            for (V3ColumnInput request : List.of(input, V3IdleCondenser.request(input))) {
                V3ColumnOutcome reached = V3AqueousRoute.fallback(() -> reachedFromAnotherDuty(request, input, control, policy, spent));
                if (reached != null) return reached;
            }
        } catch (CancellationException expired) {
            return outOfTime(failure);
        }
        return outcome;
    }

    /** {@code request}, which is {@code input} or its column without reflux, from another duty; null where it is not reached. */
    private static V3ColumnOutcome reachedFromAnotherDuty(V3ColumnInput request, V3ColumnInput input, V3SolveControl control, V3SolvePolicy policy,
            CondenserAttempts spent) {
        V3SolvePass pass = V3AqueousRoute.fromAnotherDuty(request, request == input ? V3CondenserPhaseBranch.TWO_PHASE : V3CondenserPhaseBranch.VAPOR_ONLY,
                control, policy.unobserved(), spent);
        if (pass == null) return null;
        try {
            return published(request, pass, control, policy);
        } catch (V3IdleCondenser.Condenses condenses) {
            V3SolvePass refluxed = V3AqueousRoute.refluxed(input, pass, condenses.solved, control, policy.unobserved(), spent);
            return refluxed == null ? null : published(input, refluxed, control, policy);
        }
    }

    private static V3ColumnOutcome published(V3ColumnInput input, V3SolvePass pass, V3SolveControl control, V3SolvePolicy policy) {
        return V3HydraulicPublish.publishAccepted(input, pass, policy.properties(input), policy, control,
                pass.solvePath() + requestSuffix(input, pass.prepared()), publishedEvents(pass));
    }

    /** The path of a solve that starts from this request's own column without reflux, not from a caller's last result. */
    private static String fromIdle(V3ColumnInput input) {
        return input.chemistry() == null ? "cold/reflux-continuation" : "cold/aqueous/reflux-continuation";
    }

    /** What a solve ends on where a better start may solve the request. */
    private static final Set<V3SolverFailureCode> UNSOLVED = Set.of(V3SolverFailureCode.INITIALIZATION_FAILURE, V3SolverFailureCode.LINEAR_SOLVE_FAILURE,
            V3SolverFailureCode.NONCONVERGENCE, V3SolverFailureCode.ACCEPTANCE_AUDIT_FAILURE);

    /**
     * A column with its reflux, and one with chemistry, where that fails, without ({@link V3IdleCondenser}), its condenser set above
     * the overhead's dew point; any other goes without it only once all its caller's requests are refused ({@link #calculateRefused}).
     * The column without reflux goes first where the last result was one, or, with chemistry, where the set
     * temperature is above the feed's, which is about its top tray's; it stands only where its condenser would not condense,
     * and where it would, by a little, the solved column is a start for the one with reflux.
     */
    private static V3ColumnOutcome calculateFromSeeds(V3ColumnInput input, V3SolveControl control, V3SolvePolicy policy,
            CondenserAttempts condenserAttempts, V3SolveStrategy strategy, V3NeuralSeed warmStart) {
        boolean idled = warmStart != null && warmStart.branch() == V3CondenserPhaseBranch.VAPOR_ONLY;
        V3ColumnInput idle = V3IdleCondenser.request(input);
        boolean first = idled || input.chemistry() != null && specValue(input, V3ColumnSpecification.CondenserOutletTemperature.class) > input.feedTemperatureKelvin();
        CondenserAttempts idleAttempts = new CondenserAttempts();
        if (first && calculateBranch(idle, control, V3CondenserPhaseBranch.VAPOR_ONLY, policy, idleAttempts, strategy,
                idled ? warmStart : null, null) instanceof V3ColumnOutcome.Success success) return success;
        V3NeuralSeed start = idled || warmStart == null ? refluxedStart(input, idleAttempts, policy) : warmStart;
        V3ColumnOutcome outcome = calculateBranches(input, control, policy, condenserAttempts, strategy, start, warmStart == null ? fromIdle(input) : null);
        if (first || input.chemistry() == null || !(outcome instanceof V3ColumnOutcome.Failure failure) || failure.code() == V3SolverFailureCode.INVALID_INPUT
                || failure.code() == V3SolverFailureCode.INFEASIBLE_SPECIFICATION) return outcome;
        if (calculateBranch(idle, control, V3CondenserPhaseBranch.VAPOR_ONLY, policy, idleAttempts, strategy, null, null)
                instanceof V3ColumnOutcome.Success success) return success;
        start = refluxedStart(input, idleAttempts, policy);
        return start != null && calculateBranch(input, control, V3CondenserPhaseBranch.TWO_PHASE, policy, new CondenserAttempts(), strategy,
                start, fromIdle(input)) instanceof V3ColumnOutcome.Success success ? success : outcome;
    }

    private static V3NeuralSeed refluxedStart(V3ColumnInput input, CondenserAttempts idleAttempts, V3SolvePolicy policy) {
        if (idleAttempts.condensing() == null) return null;
        try {
            return V3IdleCondenser.refluxed(input, idleAttempts.condensing(), policy.properties(input));
        } catch (V3ThermoException | IllegalArgumentException unavailable) {
            return null;
        }
    }

    /** The preferred condenser branch, then the alternate where the first failure allows a cold restart. */
    private static V3ColumnOutcome calculateBranches(
            V3ColumnInput input, V3SolveControl control, V3SolvePolicy policy, CondenserAttempts condenserAttempts,
            V3SolveStrategy strategy, V3NeuralSeed warmStart, String startPath) {
        // Total reflux has one branch: its vapour is the only overhead product.
        boolean totalReflux = V3Reflux.of(input).total();
        V3CondenserPhaseBranch preferred = totalReflux ? V3CondenserPhaseBranch.TWO_PHASE : warmStart != null
                && (input.equals(warmStart.input()) || warmCompatible(input, warmStart.input(), strategy))
                ? warmStart.branch() : preferredCondenserBranch(input, control, policy);
        V3ColumnOutcome outcome = calculateBranch(input, control, preferred, policy, condenserAttempts, strategy, warmStart, startPath);
        if (outcome instanceof V3ColumnOutcome.Success
                || outcome instanceof V3ColumnOutcome.Failure failure && endsTheRequest(failure)) return outcome;
        if (totalReflux) return outcome;
        V3CondenserPhaseBranch alternate = preferred == V3CondenserPhaseBranch.LIQUID_ONLY
                ? V3CondenserPhaseBranch.TWO_PHASE : V3CondenserPhaseBranch.LIQUID_ONLY;
        // A known phase mismatch has its bounded same-rung warm correction. Restarting either branch
        // from the smallest grid discards that useful profile and can revisit an inappropriate phase.
        if (!condenserAttempts.allowsColdRecovery() || condenserAttempts.hasAttempted(alternate)) return outcome;
        V3ColumnOutcome alternative = calculateBranch(input, control, alternate, policy, condenserAttempts, strategy, warmStart, startPath);
        return alternative instanceof V3ColumnOutcome.Success ? alternative : outcome;
    }

    /**
     * The request solved by its own cold chain at 0.2 MPa and raised from there ({@link V3ContinuationLadder#solvePressureRise}),
     * on the request's own control; null where the anchor or a leg does not solve.
     */
    private static V3ColumnOutcome calculatePressureRise(V3ColumnInput input, V3SolveControl control, V3SolvePolicy policy,
            double liquidSupplyScreenRatio, V3SolveStrategy strategy) {
        if (V3DrumAsSolved.second() && !V3DrumAsSolved.refused()) return null;
        try {
            if (!(calculateInCatalog(V3ContinuationLadder.pressureRiseAnchor(input), control, policy.unobserved(),
                    liquidSupplyScreenRatio, strategy, null) instanceof V3ColumnOutcome.Success anchor)) return null;
            V3ColumnProperties thermo = policy.properties(input);
            V3SolvePass pass = V3ContinuationLadder.solvePressureRise(input, thermo, control,
                    anchor.result().warmSeed().orElseThrow(), policy);
            if (pass == null) return null;
            return V3HydraulicPublish.publishAccepted(input, pass, thermo, policy, control,
                    pass.solvePath() + requestSuffix(input, pass.prepared()), publishedEvents(pass));
        } catch (CancellationException cancelled) {
            throw cancelled;
        } catch (V3ThermoException | IllegalArgumentException | IllegalStateException unavailable) {
            return null;
        }
    }

    /** What the published path says of the request: its condenser branch where it is all liquid, its draws, steam and stage heat. */
    private static String requestSuffix(V3ColumnInput input, PreparedAttempt selected) {
        return (selected.problem().topology().condenserPhaseBranch() == V3CondenserPhaseBranch.LIQUID_ONLY ? "/liquid-only-condenser" : "")
                + (V3IdleCondenser.of(selected.problem()) ? "/idle-condenser" : "")
                + (input.absorber() ? "/absorber" : "")
                + (input.furtherFeeds().isEmpty() ? "" : "/feeds-" + (1 + input.furtherFeeds().size()))
                + (input.sideDraws().isEmpty() ? "" : "/draws-" + input.sideDraws().size())
                + (input.steamFeeds().isEmpty() ? "" : "/steam-" + input.steamFeeds().size())
                + (input.pumparounds().isEmpty() ? "" : "/heat-" + input.pumparounds().size());
    }

    /** The pass's events, led by its stage-trace support where one was cut. */
    private static List<String> publishedEvents(V3SolvePass pass) {
        PreparedAttempt selected = pass.prepared();
        return selected.support().isIdentity() ? pass.solverEvents() : mergedEvents(List.of(stageTraceEvent(
                selected.support(), pass.attempt().state(), selected.problem())), pass.solverEvents());
    }

    /** Alias of {@link V3Admission#requestOnlyAdmission} for the offline population screens in {@code tools/}. */
    static V3Admission.RequestAdmission requestOnlyAdmission(V3ColumnInput input, double liquidSupplyScreenRatio) {
        return V3Admission.requestOnlyAdmission(input, liquidSupplyScreenRatio);
    }

    /** A seed flash only orders the branch attempts; the solved liquid outlet is independently audited. */
    private static V3CondenserPhaseBranch preferredCondenserBranch(V3ColumnInput input, V3SolveControl control, V3SolvePolicy policy) {
        control.checkpoint();
        // The overhead of a stripped solution holds its acid gas; the seed below is the classical one.
        if (input.chemistry() != null) return V3CondenserPhaseBranch.TWO_PHASE;
        try {
            V3ColumnProperties thermo = policy.properties(input);
            V3ColumnInput noDrawInput = withoutPumparounds(withoutSteamWithSurrogateDuty(withoutSideDraws(input)));
            V3ColumnInput probeInput = noDrawInput.stageCount() <= 4 ? noDrawInput : withStageGeometry(noDrawInput, 4);
            V3ColumnProblem probe = V3ColumnProblemResolver.resolve(probeInput, V3CondenserPhaseBranch.TWO_PHASE);
            if (V3OperatingDomainValidator.assess(probe, thermo) instanceof V3OperatingDomainValidator.Assessment.Rejected) {
                return V3CondenserPhaseBranch.TWO_PHASE;
            }
            V3DryMeshState seed = V3ColumnInitializer.initialize(probe, thermo, thermo.newWorkspace(),
                    V3ColumnInitializer.Mode.SEQUENTIAL_MATERIAL_VLE).state();
            double[] overhead = new double[input.componentBasis().componentCount()];
            for (int component = 0; component < seed.componentCount(); component++) {
                overhead[probe.activeComponentBasis().publicIndex(component)] = seed.vaporFlow(1, component);
            }
            control.checkpoint();
            V3FlashResult flash = thermo.flashTP(seed.temperatureKelvin(0), probe.nodePressurePascal(0),
                    overhead, thermo.newWorkspace());
            return flash.phase() == V3FeedPhase.LIQUID
                    ? V3CondenserPhaseBranch.LIQUID_ONLY : V3CondenserPhaseBranch.TWO_PHASE;
        } catch (V3ThermoException | IllegalArgumentException unavailableSeedFlash) {
            return V3CondenserPhaseBranch.TWO_PHASE;
        }
    }

    /** {@code startPath} is what a solve from {@code warmStart} is published as where that is no caller's last result; else null. */
    private static V3ColumnOutcome calculateBranch(V3ColumnInput input, V3SolveControl control,
            V3CondenserPhaseBranch condenserBranch, V3SolvePolicy policy, CondenserAttempts condenserAttempts,
            V3SolveStrategy strategy, V3NeuralSeed warmStart, String startPath) {
        List<String> advisoryEvidence = List.of();
        boolean admitted = false;
        try {
            condenserAttempts.recordAttempt(condenserBranch);
            control.checkpoint();
            V3ColumnProperties thermo = policy.properties(input);
            advisoryEvidence = thermo.advisoryEvidence();
            V3ColumnProblem problem = V3ColumnProblemResolver.resolve(input, condenserBranch);
            V3OperatingDomainValidator.Assessment admission = V3OperatingDomainValidator.assess(problem, thermo);
            if (admission instanceof V3OperatingDomainValidator.Assessment.Rejected rejected) {
                return terminalFailure(V3SolverFailureCode.PROPERTY_OUT_OF_RANGE,
                        input.chemistry() == null ? rejected.detail() : rejected.waterDetail(), "admission", advisoryEvidence);
            }
            admitted = true;
            V3SolvePass pass;
            V3SolvePass requestedColdFailure = null;
            pass = warmStartPass(input, problem, thermo, control, policy, strategy, warmStart, startPath);
            if (pass == null && input.absorber()) {
                pass = V3AbsorberRoute.solve(input, problem, thermo, control, policy, condenserAttempts);
            } else if (pass == null && input.chemistry() != null) {
                pass = V3AqueousRoute.solve(input, problem, thermo, control, policy, condenserAttempts);
            }
            // Preserve the authored phase layout before trying an auxiliary column. A pot has no
            // smaller tray grid; a zero-reflux tower can lose its dry upper section in that auxiliary.
            if (pass == null && (problem.topology().dryTopTrayCount() > 0 || input.stageCount() < 2)) {
                pass = runRung(problem, thermo,
                        initializeForSolve(problem, thermo, V3ColumnInitializer.Mode.MATERIAL_CLOSED), control,
                        "cold/phase-available/fine-fd",
                        RungOptions.of(ContinuationJacobianPolicy.NONE, MAXIMUM_NEWTON_ITERATIONS), policy,
                        condenserAttempts);
                if (!publishesSuccess(pass.attempt(), pass.audit())
                        && (!input.sideDraws().isEmpty() || !input.pumparounds().isEmpty())) {
                    V3ColumnInput baseInput = withoutPumparounds(withoutSideDraws(input));
                    V3ColumnProblem baseProblem = V3ColumnProblemResolver.resolve(baseInput, condenserBranch);
                    V3SolvePass base = runRung(baseProblem, thermo,
                            initializeForSolve(baseProblem, thermo, V3ColumnInitializer.Mode.MATERIAL_CLOSED), control,
                            "cold/phase-available-base/fine-fd",
                            RungOptions.of(ContinuationJacobianPolicy.NONE, MAXIMUM_NEWTON_ITERATIONS), policy,
                            condenserAttempts);
                    if (publishesSuccess(base.attempt(), base.audit())) {
                        V3ColumnProblem target = V3ColumnProblemResolver.resolve(input, base.prepared().problem().topology().condenserPhaseBranch());
                        pass = recoverWithDrawRamp(target, thermo, base, control, policy, condenserAttempts, true);
                    }
                }
                if (!publishesSuccess(pass.attempt(), pass.audit())) {
                    requestedColdFailure = pass;
                    pass = null;
                }
            }
            if (pass == null) {
                pass = requiresPressureContinuation(admission)
                        ? solvePressureContinuation(input, thermo, control, condenserBranch, policy, condenserAttempts,
                                strategy)
                        : solveStageContinuation(input, thermo, control, condenserBranch, policy, condenserAttempts,
                                strategy);
            }
            if (requestedColdFailure != null && !publishesSuccess(pass.attempt(), pass.audit())) pass = requestedColdFailure;
            if (!publishesSuccess(pass.attempt(), pass.audit())
                    && !hasCondenserPhaseMismatch(pass)
                    && condenserAttempts.allowsColdRecovery()
                    && pass.attemptedRequestedProblem()
                    && pass.terminalStageCount() >= input.stageCount()
                    && pass.allowsFreshMaterialClosedFallback()) {
                problem = originalProblem(pass);
                // The sequential material/VLE preconditioner is deliberately optional. It must not turn an
                // otherwise solvable MESH problem into a failure; this is a fresh V3 material-closed seed,
                // no approximation or retained warm state is used.
                V3DryMeshState fallbackSeed = initializeForSolve(
                        problem, thermo, V3ColumnInitializer.Mode.MATERIAL_CLOSED);
                pass = withPriorSupportNotes(pass, solveSingleProblem(problem, thermo, fallbackSeed,
                        control, "cold/material-closed-fallback/fine-fd",
                        RungOptions.of(ContinuationJacobianPolicy.NONE, MAXIMUM_NEWTON_ITERATIONS), policy));
                PhaseCorrection fallbackPhase = correctCondenserPhase(pass, thermo, control, policy, condenserAttempts);
                pass = fallbackPhase.pass();
                if (!publishesSuccess(pass.attempt(), pass.audit())
                        && !fallbackPhase.attempted() && !hasCondenserPhaseMismatch(pass)) {
                    V3SolvePass recovered = recoverWithBubblePointProjection(
                            problem, thermo, pass.attempt().state(), control,
                            "cold/material-closed-fallback/material-vle-recovery/fine-fd",
                            ContinuationJacobianPolicy.STAGE_LOCAL_BLOCKS, MAXIMUM_NEWTON_ITERATIONS, policy);
                    recovered = correctCondenserPhase(recovered, thermo, control, policy, condenserAttempts).pass();
                    if (publishesSuccess(recovered.attempt(), recovered.audit())
                            || recovered.attempt().evidence().maximumScaledResidual()
                            < pass.attempt().evidence().maximumScaledResidual()) {
                        pass = withPriorSupportNotes(pass, recovered);
                    }
                }
                // The material-closed fallback may rescue the dry surrogate after an early stage rung
                // fails. It is still only a seed for an authored request that carries draws, steam or
                // stage heat, and must never publish a no-draw, dry surrogate in place of that ramp.
                if ((!input.steamFeeds().isEmpty() || !input.pumparounds().isEmpty()
                        || !input.sideDraws().isEmpty())
                        && publishesSuccess(pass.attempt(), pass.audit())
                        && !pass.prepared().problem().hasSideDraws()
                        && !pass.prepared().problem().hasSteamFeeds()
                        && !pass.prepared().problem().hasPumparounds()) {
                    V3ColumnProblem requested = V3ColumnProblemResolver.resolve(input,
                            pass.prepared().problem().topology().condenserPhaseBranch());
                    pass = recoverWithDrawRamp(requested, thermo, pass, control, policy, condenserAttempts, false);
                }
            }
            V3SimultaneousColumnSolver.Attempt attempt = pass.attempt();
            V3AcceptanceAudit audit = pass.audit();
            String solvePath = pass.solvePath();
            PreparedAttempt selected = pass.prepared();
            if (pass.reachedRequestedProblem() && !publishesSuccess(attempt, audit)
                    && !hasCondenserPhaseMismatch(pass) && condenserAttempts.allowsColdRecovery()) {
                try {
                    control.checkpoint();
                    // A failed material-closed fallback may still describe the feature-free surrogate.
                    // Its state can seed a recovery, but only the authored input can be recovered/published.
                    V3ColumnProblem coarseRequested = V3ColumnProblemResolver.resolve(input,
                            pass.prepared().problem().topology().condenserPhaseBranch());
                    PreparedAttempt coarsePrepared = prepareAttempt(coarseRequested, thermo, pass.recoverySeed(), policy);
                    V3MeshResidualEvaluator evaluator = new V3MeshResidualEvaluator(
                            coarsePrepared.problem(), thermo, pass.feedMolarEnthalpyJoulesPerMol());
                    V3SimultaneousColumnSolver.Attempt coarseAttempt = V3SimultaneousColumnSolver.solve(
                            coarsePrepared.problem(), evaluator, new V3DryMeshCoordinateMap(coarsePrepared.problem()),
                            coarsePrepared.seed(), thermo::newWorkspace,
                            V3ConvergenceEvidence.unavailable(policy.closureTolerance()), MAXIMUM_NEWTON_ITERATIONS,
                            policy.closureTolerance(),
                            V3FiniteDifferenceJacobian.DifferenceScale.COARSE, control);
                    control.checkpoint();
                    V3AcceptanceAudit coarseAudit = audit(coarsePrepared.problem(), thermo,
                            pass.feedMolarEnthalpyJoulesPerMol(), coarseAttempt.state(), control, policy);
                    V3SolvePass coarsePass = withPriorSupportNotes(pass, new V3SolvePass(coarseAttempt, coarseAudit,
                            pass.feedMolarEnthalpyJoulesPerMol(), "cold/coarse-fd-recovery", pass.recoverySeed(),
                            pass.terminalStageCount(), pass.reachedRequestedProblem(), pass.attemptedRequestedProblem(),
                            pass.allowsFreshMaterialClosedFallback(), List.of("coarse finite-difference recovery"), coarsePrepared));
                    PhaseCorrection coarsePhase = correctCondenserPhase(coarsePass, thermo, control, policy, condenserAttempts);
                    coarsePass = coarsePhase.pass();
                    if (coarsePhase.attempted() || publishesSuccess(coarsePass.attempt(), coarsePass.audit())
                            || coarsePass.attempt().evidence().maximumScaledResidual() < attempt.evidence().maximumScaledResidual()) {
                        pass = coarsePass;
                        attempt = coarsePass.attempt();
                        audit = coarsePass.audit();
                        solvePath = coarsePass.solvePath();
                        selected = coarsePass.prepared();
                    }
                } catch (CancellationException cancelled) {
                    throw cancelled;
                } catch (IllegalStateException unavailableRecovery) {
                    // The primary fine attempt remains a complete typed result when this optional stencil violates
                    // the band-structure guard because of finite-difference noise.
                }
            }
            solvePath += requestSuffix(input, selected);
            List<String> solverEvents = publishedEvents(pass);
            V3SolverDiagnostics diagnostics = diagnostics(attempt, audit, solvePath, solverEvents, policy, null);
            if (pass.reachedRequestedProblem() && publishesRequestedGeometry(pass, input)
                    && attempt instanceof V3SimultaneousColumnSolver.Attempt.Converged converged && audit.accepted()
                    && converged.evidence().convergenceEvidence().satisfiesGates(policy.closureTolerance())) {
                return V3HydraulicPublish.publishAccepted(input, pass, thermo, policy, control, solvePath, solverEvents);
            }
            if (attempt instanceof V3SimultaneousColumnSolver.Attempt.Failure failure) {
                String detail = !pass.attemptedRequestedProblem() && pass.terminalStageCount() >= input.stageCount()
                        ? "Pressure continuation stalled before the requested operating point at "
                        + pass.solvePath() + " after " + failure.evidence().iterations()
                        + " Newton iterations; maximum scaled residual "
                        + failure.evidence().maximumScaledResidual() + ": " + failure.evidence().termination()
                        : pass.terminalStageCount() < input.stageCount()
                        ? "Stage continuation stalled at " + pass.terminalStageCount() + " stages after "
                        + failure.evidence().iterations() + " Newton iterations; maximum scaled residual "
                        + failure.evidence().maximumScaledResidual() + ": " + failure.evidence().termination()
                        : failure.evidence().termination();
                String operatingDetail = sideDrawDiagnostic(selected.problem(), attempt.state(), input.stageCount())
                        + waterDiagnostic(selected.problem(), attempt.state());
                if (!operatingDetail.isEmpty() && detail.length() + operatingDetail.length() > 512) {
                    detail = detail.substring(0, Math.max(0, 512 - operatingDetail.length()));
                }
                return new V3ColumnOutcome.Failure(failureCode(failure.attemptCode()), detail + operatingDetail, diagnostics,
                        withdrawal(selected.problem(), attempt.state()));
            }
            return new V3ColumnOutcome.Failure(V3SolverFailureCode.ACCEPTANCE_AUDIT_FAILURE,
                    "The fresh V3 acceptance audit rejected the converged candidate"
                            + sideDrawDiagnostic(selected.problem(), attempt.state(), input.stageCount())
                            + waterDiagnostic(selected.problem(), attempt.state()), diagnostics, withdrawal(selected.problem(), attempt.state()));
        } catch (CancellationException cancelled) {
            throw cancelled;
        } catch (InitializationFailure initialization) {
            return terminalFailure(V3SolverFailureCode.INITIALIZATION_FAILURE,
                    initialization.getMessage(), "initialization", advisoryEvidence);
        } catch (PathDependentHeatBound pathBound) {
            // Not INFEASIBLE_SPECIFICATION: the bound was measured on a continuation state, so the same
            // request can still be solvable from another seed. The diagnostic survives as the hint. The
            // recorded flag keeps the caller's cold-recovery decision exactly as it was under the old code.
            condenserAttempts.recordPathDependentHeatBound();
            return terminalFailure(V3SolverFailureCode.NONCONVERGENCE, pathBound.getMessage(),
                    pathBound.solvePath(), advisoryEvidence);
        } catch (V3ThermoException thermoFailure) {
            // A law or a flash of a chemistry that does not settle inside the admitted range refuses a trial, not the request.
            return terminalFailure(admitted && (policy.attemptCutoff() > 0.0 || input.chemistry() != null) ? V3SolverFailureCode.NONCONVERGENCE
                    : V3SolverFailureCode.PROPERTY_OUT_OF_RANGE, thermoFailure.getMessage(), "property", advisoryEvidence);
        } catch (IllegalArgumentException invalid) {
            return terminalFailure(admitted && policy.attemptCutoff() > 0.0 ? V3SolverFailureCode.NONCONVERGENCE
                    : V3SolverFailureCode.INVALID_INPUT, invalid.getMessage(), "input", advisoryEvidence);
        } catch (V3IdleCondenser.Condenses condenses) {
            condenserAttempts.recordCondensing(condenses.solved);
            return terminalFailure(V3SolverFailureCode.NONCONVERGENCE, condenses.getMessage(), "idle-condenser", advisoryEvidence);
        } catch (IllegalStateException internal) {
            return terminalFailure(V3SolverFailureCode.INTERNAL_ERROR, internal.getMessage(), "internal", advisoryEvidence);
        }
    }

    /** Attempts a direct correction from the previous accepted state; a rejected candidate never replaces cold solve. */
    private static V3SolvePass warmStartPass(V3ColumnInput input, V3ColumnProblem problem,
            V3ColumnProperties thermo, V3SolveControl control, V3SolvePolicy policy,
            V3SolveStrategy strategy, V3NeuralSeed warmStart, String startPath) {
        if (warmStart == null || warmStart.branch() != problem.topology().condenserPhaseBranch()
                || !(input.equals(warmStart.input()) || warmCompatible(input, warmStart.input(), strategy))) {
            return null;
        }
        V3DryMeshState seed;
        try {
            seed = retargetWarmSeed(input, problem, warmStart);
            int iterations = strategy == V3SolveStrategy.AGGRESSIVE ? 8 : 16;
            V3SolvePass pass = solveSingleProblem(problem, thermo, seed, control,
                    startPath != null ? startPath : strategy == V3SolveStrategy.AGGRESSIVE ? "warm/aggressive" : "warm/drift-spec",
                    RungOptions.of(ContinuationJacobianPolicy.STAGE_LOCAL_BLOCKS, iterations), policy);
            if (V3DrumAsSolved.stands()) pass = correctCondenserPhase(pass, thermo, control, policy, new CondenserAttempts()).pass();
            if (publishesSuccess(pass.attempt(), pass.audit())) return pass;
        } catch (V3ThermoException | IllegalArgumentException | IllegalStateException ignored) {
            // Warm starts are an optional cache. Any shape, property or trust-region mismatch uses cold recovery.
        }
        return null;
    }

    private static V3DryMeshState retargetWarmSeed(V3ColumnInput input, V3ColumnProblem problem,
            V3NeuralSeed source) {
        double[] temperature = source.temperatures();
        temperature[0] = input.overheadKelvin(temperature[1]);
        double[] water = source.freeWater();
        for (double value : water) if (value != 0.0) throw new IllegalArgumentException("wet warm seed requires wet continuation");
        V3NeuralSeed retargeted = new V3NeuralSeed(input, source.propertyRevision(), source.branch(),
                source.liquid(), source.vapor(), temperature, water, new boolean[input.stageCount() + 2]);
        return retargeted.stateFor(problem);
    }

    private static boolean warmCompatible(V3ColumnInput target, V3ColumnInput source, V3SolveStrategy strategy) {
        if (!target.packageId().equals(source.packageId()) || !target.componentBasis().equals(source.componentBasis())
                || target.stageCount() != source.stageCount() || target.feedStageNumber() != source.feedStageNumber()
                || target.absorber() != source.absorber()
                || !sameFeatureShape(target, source)) {
            return false;
        }
        double limit = strategy == V3SolveStrategy.AGGRESSIVE ? 0.50 : 0.15;
        if (relativeDrift(target.topPressurePascal(), source.topPressurePascal()) > limit
                || relativeDrift(target.feedTemperatureKelvin(), source.feedTemperatureKelvin()) > limit
                || !sameChemistry(target.chemistry(), source.chemistry(), limit)
                || relativeDrift(specValue(target, V3ColumnSpecification.CondenserOutletTemperature.class),
                        specValue(source, V3ColumnSpecification.CondenserOutletTemperature.class)) > limit) {
            return false;
        }
        double[] a = target.feedComponentMolarFlowsMolPerSecond(), b = source.feedComponentMolarFlowsMolPerSecond();
        for (int i = 0; i < a.length; i++) if (relativeDrift(a[i], b[i]) > limit) {
            return false;
        }
        for (int f = 0; f < target.furtherFeeds().size(); f++) {
            V3FeedSpec x = target.furtherFeeds().get(f), y = source.furtherFeeds().get(f);
            if (relativeDrift(x.temperatureKelvin(), y.temperatureKelvin()) > limit) return false;
            for (int i = 0; i < a.length; i++) {
                if (relativeDrift(x.componentMolarFlowsMolPerSecond().get(i), y.componentMolarFlowsMolPerSecond().get(i)) > limit) return false;
            }
        }
        return relativeDrift(reboilerDuty(target), reboilerDuty(source)) <= limit;
    }

    /** Strong ions under this ({@link V3Chemistry#strongAnion}) are as good as none. */
    private static final double LEAST_SALT = 1.0e-6;

    /** One solvent whose strong ions have drifted: a running unit counts them again each cycle. */
    private static boolean sameChemistry(V3Chemistry a, V3Chemistry b, double limit) {
        if (a == null || b == null) return a == b;
        return sameSalts(a.strongAnion(), b.strongAnion(), limit) && sameSalts(a.strongCation(), b.strongCation(), limit);
    }

    /** Strong ions are tenths of a mole and less, so their drift is of their own size, down to amounts that move nothing. */
    private static boolean sameSalts(double a, double b, double limit) {
        return Math.abs(a - b) <= limit * Math.max(LEAST_SALT, Math.max(a, b));
    }

    private static boolean sameFeatureShape(V3ColumnInput a, V3ColumnInput b) {
        if (a.sideDraws().size() != b.sideDraws().size() || a.steamFeeds().size() != b.steamFeeds().size()
                || a.pumparounds().size() != b.pumparounds().size() || a.furtherFeeds().size() != b.furtherFeeds().size()
                || (a.trayEfficiencies() == null) != (b.trayEfficiencies() == null)) return false;
        for (int i = 0; i < a.furtherFeeds().size(); i++)
            if (a.furtherFeeds().get(i).stageNumber() != b.furtherFeeds().get(i).stageNumber()) return false;
        for (int i = 0; i < a.sideDraws().size(); i++)
            if (a.sideDraws().get(i).trayNumber() != b.sideDraws().get(i).trayNumber()) return false;
        for (int i = 0; i < a.steamFeeds().size(); i++)
            if (a.steamFeeds().get(i).stageNumber() != b.steamFeeds().get(i).stageNumber()) return false;
        for (int i = 0; i < a.pumparounds().size(); i++)
            if (a.pumparounds().get(i).drawTray() != b.pumparounds().get(i).drawTray()
                    || a.pumparounds().get(i).returnTray() != b.pumparounds().get(i).returnTray()) return false;
        return true;
    }

    /** The condenser temperature or the reboiler duty of a request, 0 where it states none; {@link V3Reflux} reads the reflux. */
    static double specValue(V3ColumnInput input,
            Class<? extends V3ColumnSpecification> type) {
        if (type != V3ColumnSpecification.CondenserOutletTemperature.class && type != V3ColumnSpecification.ReboilerDuty.class) {
            throw new IllegalArgumentException("V3 has no single value of " + type.getSimpleName());
        }
        return input.specifications().stream().filter(type::isInstance).findFirst()
                .map(spec -> spec instanceof V3ColumnSpecification.CondenserOutletTemperature t ? t.kelvin()
                        : ((V3ColumnSpecification.ReboilerDuty) spec).watts())
                .orElse(0.0);
    }

    private static double reboilerDuty(V3ColumnInput input) {
        return specValue(input, V3ColumnSpecification.ReboilerDuty.class);
    }

    private static double relativeDrift(double a, double b) {
        return Math.abs(a - b) / Math.max(1.0, Math.max(Math.abs(a), Math.abs(b)));
    }

    /** Alias of {@link V3ColumnLabels#formulationRevision(V3ColumnInput, double, double)} for the learned-start tools in {@code tools/}. */
    static String formulationRevision(V3ColumnInput input, double requestedCutoff, double closureTolerance) {
        return V3ColumnLabels.formulationRevision(input, requestedCutoff, closureTolerance);
    }

    static V3SolvePass withPriorSupportNotes(V3SolvePass previous, V3SolvePass next) {
        // Preserve availability and phase-transition evidence without retaining earlier numerical states.
        List<String> notes = null;
        for (String event : previous.solverEvents()) {
            if (!event.startsWith("stage-trace support:") && !event.startsWith("condenser phase transition")
                    && !event.startsWith("flash-trace ")) continue;
            if (notes == null) notes = new ArrayList<>();
            if (!notes.contains(event) && !next.solverEvents().contains(event)) notes.add(event);
        }
        if (notes == null || notes.isEmpty()) return next;
        return new V3SolvePass(next.attempt(), next.audit(), next.feedMolarEnthalpyJoulesPerMol(), next.solvePath(),
                next.recoverySeed(), next.terminalStageCount(), next.reachedRequestedProblem(),
                next.attemptedRequestedProblem(), next.allowsFreshMaterialClosedFallback(),
                mergedEvents(notes, next.solverEvents()), next.prepared());
    }

    static boolean publishesSuccess(V3SimultaneousColumnSolver.Attempt attempt, V3AcceptanceAudit audit) {
        return attempt instanceof V3SimultaneousColumnSolver.Attempt.Converged converged
                && converged.evidence().convergenceEvidence().satisfiesGates() && audit.accepted();
    }

    /** A pass's bounded evidence; {@code trailer} (the calculation's band factorizations, P7, or null) follows the termination where there is room. */
    static V3SolverDiagnostics diagnostics(
            V3SimultaneousColumnSolver.Attempt attempt,
            V3AcceptanceAudit audit,
            String solvePath,
            List<String> solverEvents,
            V3SolvePolicy policy,
            String trailer) {
        V3SimultaneousColumnSolver.Evidence evidence = attempt.evidence();
        double finalStepNorm = Math.max(evidence.convergenceEvidence().maximumLogFlowChange(),
                evidence.convergenceEvidence().maximumTemperatureChangeKelvin());
        List<String> events = new ArrayList<>(solverEvents);
        if (events.size() < V3SolverDiagnostics.MAX_EVENTS) events.add(evidence.termination());
        if (trailer != null && events.size() < V3SolverDiagnostics.MAX_EVENTS) events.add(boundedEvent(trailer));
        return new V3SolverDiagnostics(0, evidence.iterations(), 0, 0, evidence.maximumScaledResidual(), finalStepNorm,
                boundedSolvePath(solvePath), events, audit, evidence.convergenceEvidence(), policy.closureTolerance());
    }
}
