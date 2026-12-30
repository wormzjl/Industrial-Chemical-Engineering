package com.wormzjl.icheme.science.fluid.diagnostics;

import java.util.*;
import java.util.concurrent.atomic.LongAdder;

/**
 * Opt-in instrumentation of the fluid solver. {@link #ENABLED} defaults to {@code false}; every recording site then
 * performs one volatile boolean read, allocates nothing and reads no clock, so production numerics are unchanged
 * whether or not it is enabled. The counters are process-wide {@link LongAdder}s, so any number of workers may record
 * into them at once; the nesting markers ({@link #inJacobian()}, {@link #inReconstruct()}), which decide whether a
 * factorization, solve or ordering is charged to the Newton side or the transport side, are per thread. The timers are
 * per-thread {@code nanoTime} deltas summed into the same adders: under a pool they measure occupied thread time. A job
 * already running when the switch flips contributes only the part of itself that follows the flip, which is why the
 * server benchmark resets and enables at the start of its measurement window.
 */
public final class SolverDiagnostics {
    private SolverDiagnostics() {}

    /** Master switch. Off in production; only the diagnostic harness turns it on. */
    public static volatile boolean ENABLED=false;

    // ---- interval and step control ----
    public static final LongAdder implicitSolves=new LongAdder();
    public static final LongAdder activeSetPasses=new LongAdder();
    /** Converged passes whose one device change moved a flow valve between VALVE_OPEN and VALVE_REGULATING, either way. */
    public static final LongAdder valveModeChanges=new LongAdder();
    /** Failed passes, in solves that hold a flow valve, solved again because DeviceModes.openForLevel, openStarved or openPumping opened a flow valve. */
    public static final LongAdder valveFailureOpenings=new LongAdder();
    /** Failed passes solved again because DeviceModes.shutReversed shut a pressure valve. */
    public static final LongAdder reversedValvesShut=new LongAdder();
    /** Regulated balances started for a flow valve's change to regulation, in solves that hold a flow valve. */
    public static final LongAdder valveBalanceRestarts=new LongAdder();
    /** Implicit solves whose graph holds a flow valve (a mass- or volume-flow control valve that is not bare). */
    public static final LongAdder flowValveSolves=new LongAdder();
    /** The active-set passes of those solves. */
    public static final LongAdder flowValvePasses=new LongAdder();
    /** Steps taken on the pressure and flow model where the exact solve failed ({@code PassiveStepSolver.modelStep}), and failed steps it refused too. */
    public static final LongAdder modelSteps=new LongAdder(),modelStepsRefused=new LongAdder();
    /** The times that model was stated again on the end it was booked to ({@code PressureFlowModel.again}), and its Newton iterations. */
    public static final LongAdder modelRounds=new LongAdder(),modelIterations=new LongAdder();
    // ---- Newton ----
    public static final LongAdder newtonSolves=new LongAdder();
    public static final LongAdder newtonIterations=new LongAdder();
    public static final LongAdder newtonBacktracks=new LongAdder();
    public static final LongAdder residualEvaluations=new LongAdder();
    public static final LongAdder residualEvaluationsInJacobian=new LongAdder();
    public static final LongAdder jacobianBuilds=new LongAdder();
    public static final LongAdder jacobianColors=new LongAdder();
    public static final LongAdder jacobianNonzeros=new LongAdder();
    /** Per Newton Jacobian build, the entries its equations declare ({@code SparseNewton}'s pattern, exact zeros included),
     * added where {@link #jacobianNonzeros} is, so the two are a pair: declared, and kept by the LU (S0 of batch
     * 2026-11-15-fluid-step-cost). */
    public static final LongAdder jacobianDeclaredEntries=new LongAdder();
    /**
     * Where a Newton iteration's search direction came from, so the cost of the modified-Newton
     * chord can be told from the cost of a fresh Jacobian. {@code newtonSolvesPreconditioned}
     * counts the solves that opened on an inherited factorization instead of building one, and
     * {@code newtonIterationsPreconditioned} the iterations those solves spent; the fresh/stale
     * pair splits every iteration by whether its own direction came from a Jacobian built in that
     * iteration, and the step-evaluation pair splits the line-search residuals the same way.
     */
    /** Jacobian builds assembled from per-node block perturbations, the columns they swept, and the
     * builds that had to fall back to the coloured whole-island sweep. */
    public static final LongAdder jacobianBlockBuilds=new LongAdder();
    public static final LongAdder jacobianBlockColumns=new LongAdder();
    public static final LongAdder jacobianBlockFallbacks=new LongAdder();
    /**
     * The node Jacobian from phase tangents (ANALYTIC_JACOBIAN_PLAN.md of batch 2026-11-11-aqueous-solvents): the phase
     * tangents built (one derivative evaluation each), the phases of perturbed columns taken from a tangent, those taken
     * from the equation of state because the column's step was not small for the phase (section 3.4) or because the
     * phase had no tangent (a slot the base does not hold, a root too close to coalescence), and the columns that held
     * at least one phase of the first kind.
     */
    public static final LongAdder jacobianTangentsBuilt=new LongAdder();
    public static final LongAdder jacobianTangentPhases=new LongAdder();
    /** The laws of the pressure and flow model a job's work counts ({@link SolveWork}). */
    public static final LongAdder modelLaws=new LongAdder();
    public static final LongAdder jacobianExactPhases=new LongAdder();
    public static final LongAdder jacobianUntangentPhases=new LongAdder();
    public static final LongAdder jacobianExactColumns=new LongAdder();
    public static final LongAdder newtonSolvesPreconditioned=new LongAdder();
    public static final LongAdder newtonIterationsPreconditioned=new LongAdder();
    public static final LongAdder newtonIterationsFresh=new LongAdder();
    public static final LongAdder newtonIterationsStale=new LongAdder();
    public static final LongAdder newtonStepEvaluationsFresh=new LongAdder();
    public static final LongAdder newtonStepEvaluationsStale=new LongAdder();
    /** Triangular solves spent on the affine-invariant merit probe, which is compared and discarded. */
    public static final LongAdder newtonMeritProbes=new LongAdder();
    /** Why the modified-Newton chord was given up: poor contraction, age, or a failed step. */
    public static final LongAdder newtonRefreshesStalled=new LongAdder();
    public static final LongAdder newtonRefreshesAged=new LongAdder();
    public static final LongAdder newtonRefreshesFailed=new LongAdder();
    // ---- sparse linear algebra, Newton side ----
    public static final LongAdder luFactorizations=new LongAdder();
    public static final LongAdder luFactorNanos=new LongAdder();
    /** The entries of L plus U stored by each completed factorization (every reached row, structural zeros included;
     * {@code UpLookingLu#factorEntries}), summed; against {@link #jacobianNonzeros} it is the fill (S0 of batch
     * 2026-11-15-fluid-step-cost). {@link #transportFactorEntries} is the transport side's twin. */
    public static final LongAdder luFactorEntries=new LongAdder();
    public static final LongAdder luSolves=new LongAdder();
    public static final LongAdder luSolveNanos=new LongAdder();
    public static final LongAdder luChecks=new LongAdder();
    public static final LongAdder luRefinements=new LongAdder();
    public static final LongAdder luOrderings=new LongAdder();
    public static final LongAdder luOrderingNanos=new LongAdder();
    /** Reusable factorization workspaces allocated; every further factorization refills one. An island keeps its storages
     * across steps and jobs (P-17b, batch 2026-11-13-codebase-review), so this counts new structures, not steps. */
    public static final LongAdder luStorages=new LongAdder();
    /** Columns the sparse LU factored (Newton and transport side together), and the columns whose reach it searched
     * again: one per column of a new pattern, or of a column after a changed pivot; none while a kept reach serves. */
    public static final LongAdder luColumnsFactored=new LongAdder(),luReachSearches=new LongAdder();
    /** Of {@link #luReachSearches}: the columns of factorizations whose pattern (exact zeros dropped) was not among
     * the ones their storage keeps. The rest searched again after a changed pivot or a rejected factorization. */
    public static final LongAdder luPatternSearches=new LongAdder();
    /** Newton workspaces that found their preconditioner superseded by a sibling's refactorization. */
    public static final LongAdder luSupersededFactorizations=new LongAdder();
    // ---- sparse linear algebra, conservative transport side ----
    public static final LongAdder transportFactorizations=new LongAdder();
    public static final LongAdder transportFactorNanos=new LongAdder();
    public static final LongAdder transportFactorEntries=new LongAdder();
    public static final LongAdder transportSolves=new LongAdder();
    public static final LongAdder transportSolveNanos=new LongAdder();
    public static final LongAdder transportOrderings=new LongAdder();
    public static final LongAdder transportOrderingNanos=new LongAdder();
    // ---- residuals outside the Newton loop ----
    /**
     * Residual evaluations that do not go through {@link com.wormzjl.icheme.science.fluid.solver.SparseNewton}
     * and are therefore absent from {@link #residualEvaluations}: the equation gate the conservative
     * reconstruction has to pass.
     */
    public static final LongAdder verificationResiduals=new LongAdder();
    /**
     * Steps the reconstruction's equation gate refused (after the polish below had its chance), the refused points the
     * step solver re-solved once on a fresh Jacobian before refusing (decision D13), and the subset of those that then
     * passed the gate and were accepted.
     */
    public static final LongAdder equationGateRejections=new LongAdder();
    public static final LongAdder equationGatePolishes=new LongAdder();
    public static final LongAdder equationGatePolishesAccepted=new LongAdder();
    /** The ports asked how their line answers ({@code PortAnswer}) that took a solution on the last step's factors, and of them those whose factors no longer stood: one Jacobian more. */
    public static final LongAdder portAnswers=new LongAdder(),portAnswerJacobians=new LongAdder();
    /** Nodes whose trace components an accepted step flushed ({@code PassiveIntervalSolver.flushTraces}). */
    public static final LongAdder traceFlushes=new LongAdder();
    /** Intervals the rest step answered at their start ({@code NetworkReduction.atRest}), and intervals it ended at an
     * accepted step because the gauge read the island at rest there (decision D42). */
    public static final LongAdder restIntervals=new LongAdder(),restStops=new LongAdder();
    /** Junction buffers settled at their crystal equilibrium after a failed step ({@code JunctionCrystals.settle}, called from
     * {@code PassiveIntervalSolver}; owner, 2026-11-30): one per settle that changed the graph. */
    public static final LongAdder junctionCrystalSettles=new LongAdder();
    /** The tag pass ({@code TagTransport}, batch 2026-11-16-solute-reaction-system): intervals it ran on (not skipped), its
     * factorizations (one per carrier and scope that holds a tag and moved), and the tags it back-substituted on them. */
    public static final LongAdder tagPasses=new LongAdder(),tagFactorizations=new LongAdder(),tagSolves=new LongAdder();
    /** The reactions at their sites (WP4r): site evaluations, rate constants evaluated (each an exp), island plans built. */
    public static final LongAdder reactionEvaluations=new LongAdder(),reactionRates=new LongAdder(),reactionPlans=new LongAdder();
    /** The salt's posting at a dry heat side (WP4d-2): the links of a tag pass that turned their two gases into salt. */
    public static final LongAdder saltPostings=new LongAdder();
    /** The wash of a wet heat side's wall (WP4d-3): the pipes of a tag pass whose wall gave salt back to the water. */
    public static final LongAdder saltWashes=new LongAdder();
    /** The decoking of a heat side's wall (CK-2): the pipes of a tag pass whose burn posted the six accounts. */
    public static final LongAdder decokeBurns=new LongAdder();
    /** The decoking screen (CK-2b): the coked heat sides read at the walls' cadence (one rates call each), and the plug's rate evaluations in the jobs. */
    public static final LongAdder decokeScreens=new LongAdder(),decokeEvaluations=new LongAdder();
    /** The particle factor on oil liquid viscosities (WP5v): factors applied outside the default band, each one exp. */
    public static final LongAdder particleFactors=new LongAdder();
    /** The water chemistry of a holdup ({@code AqueousExchange}, a column's receiver): the law's solves; the vessels whose ions, and whose gas bound to an
     * amine, moved at an interval's start; and the holdups that kept their split because the law, a flash or a closure gave no answer. */
    public static final LongAdder speciations=new LongAdder(),speciationExchanges=new LongAdder(),boundGasExchanges=new LongAdder(),aqueousSkips=new LongAdder();
    /** The vessels whose tags became a solid at an interval's start (WP4c, {@code SoluteExchange}). */
    public static final LongAdder solidExchanges=new LongAdder();
    /** The law's solves for a reading of a water ({@code WaterReader}): one per state, by who makes it; a view, a wall and a draw make none. */
    public static final LongAdder waterReadings=new LongAdder();
    /**
     * A vessel's salt at its equilibrium (WP4d-4, {@code SoluteExchange}): the vessels whose salt solid formed, gave gas back or
     * dissolved at an interval's start; and the phases {@code pending()} evaluated again for a fugacity (a slot whose support
     * does not carry the compound).
     */
    public static final LongAdder saltExchanges=new LongAdder(),saltPendingPhases=new LongAdder();
    /** WPK-2: the vessels whose compounds' accounts settled at an interval's start (SoluteExchange.account). */
    public static final LongAdder accountExchanges=new LongAdder();
    /** S48 of batch 2026-12-25-amine-absorption: the fittings the walk under the vessels' liquid outlets read at the intervals' starts, and those that took the vessel's liquid ({@code StillLines}). */
    public static final LongAdder stillLineFittings=new LongAdder(),stillLineExchanges=new LongAdder();
    /** The lines at rest that gas rose through after an accepted step ({@code RisingGas}). */
    public static final LongAdder risingGasExchanges=new LongAdder();
    /** S49 of batch 2026-12-25-amine-absorption: the pockets of gas a pressure loop on a feeding valve read, and the nodes walked for them ({@code GasPocket}). */
    public static final LongAdder gasPockets=new LongAdder(),gasPocketNodes=new LongAdder();
    /** T2: the vessels whose cracked mass became the cracking law's products at an interval's start (SoluteExchange.crack), and the
     * island growths the reaction sites asked for so that an island lists every product of its cracking cuts (Reactions.cracks). */
    public static final LongAdder crackingExchanges=new LongAdder(),crackingGrowths=new LongAdder();
    /** T3: the passage cracking terms a tag pass applied, one per pipe and carrier. */
    public static final LongAdder crackingPassageTerms=new LongAdder();
    /** T3 stage 2: hot coils' plug passes in a job (each secant round one), the steps their marches tried, and their field
     * evaluations (each call of a plug's field, its slopes' temperature difference one more). */
    public static final LongAdder crackingPlugs=new LongAdder(),crackingPlugSteps=new LongAdder(),crackingPlugEvaluations=new LongAdder();
    /** WP6 P3b: the links into a vessel on which the salt law at entry moved a tag from the oil to the water, per tag. */
    public static final LongAdder saltEntryTerms=new LongAdder();
    /** WP7g: the flashes of a column's taken feed for its wall's feed spot, one per cycle that took feed; and those that failed. */
    public static final LongAdder columnFeedFlashes=new LongAdder(),columnFeedFlashFailures=new LongAdder();
    /** K3 of batch 2026-12-11-catalyst-trickle-bed: trickle-bed solves ({@code science/reactor.BedSolve}), the flashes they
     * asked of {@code BedThermo} (three a zone), and the steps their marches tried (under 400 a zone on the anchors). */
    public static final LongAdder bedSolves=new LongAdder(),bedFlashes=new LongAdder(),bedMarchSteps=new LongAdder();
    /** W2 of the same batch: the cycles a running bed applied its table on ({@code science/reactor.BedCycle.step}). */
    public static final LongAdder bedCycles=new LongAdder();
    /** Of {@link #bedCycles}, the steps a worker ran on a new table's reference intake for the wall's state (review W2R-14), not a running bed's. */
    public static final LongAdder bedWallSteps=new LongAdder();
    /**
     * The reactor units' cycles on the server thread ({@code runtime/fluid.ReactorOperation}), the bytes they allocated, and of
     * those the bytes inside the bed's arithmetic (the thread's allocated bytes, counted, not timed; 0 where the JVM does not
     * count them; review W2R-04).
     */
    public static final LongAdder reactorCycles=new LongAdder(),reactorCycleBytes=new LongAdder(),reactorBedBytes=new LongAdder();
    /** The calling thread's allocated bytes so far, where the JVM counts them; 0 where it does not. */
    public static long allocatedBytes(){return THREADS instanceof com.sun.management.ThreadMXBean t?t.getCurrentThreadAllocatedBytes():0;}
    private static final java.lang.management.ThreadMXBean THREADS=java.lang.management.ManagementFactory.getThreadMXBean();
    /** States whose trace phases were folded ({@code FluidThermodynamics.folded}, decision D34), and the active-set passes
     * solved again because the reconstruction folded a phase the pass had solved. */
    public static final LongAdder traceFolds=new LongAdder();
    public static final LongAdder traceFoldPasses=new LongAdder();
    /** Outer phase checks that seeded a phase a node lacks at the node's own split ({@code StepPhaseRules.phaseCheck},
     * decision D26: a vessel's closure of its inventory, a junction's closure of its own rows). */
    public static final LongAdder phaseSeeds=new LongAdder();
    /** Outer phase checks whose own split refused a proposed phase, its closure having driven it under the trace share or
     * driving it to nothing (the D26 amendment of 2026-10-16, by direction in form 4), and proposals the next pass refuted
     * (owner decision D39 B): the refusal is written to the solve's A85 record. */
    public static final LongAdder phaseRefusals=new LongAdder();
    /** Passes ended because they emptied a phase of a fitting, and solved again without it ({@code StepEquations.PhaseLeaves}). */
    public static final LongAdder phasesLeft=new LongAdder();
    /** Failed passes solved again with a two-phase junction their rows stalled on at its own flash (PhaseActiveSet.stalled). */
    public static final LongAdder stalledFittings=new LongAdder();
    // ---- properties ----
    public static final LongAdder stateCalls=new LongAdder();
    /** The subset of {@link #stateCalls} performed while building a Jacobian: the node decodes a
     * block-structured or analytic Jacobian is trying to remove. */
    public static final LongAdder stateCallsInJacobian=new LongAdder();
    /** Peng-Robinson temperature preparations. The name is kept from the {@code TemperatureTerms} this
     * counted before WP6a replaced those three n x n matrices with the shared kernel's 3n vectors, so the
     * measurements across work packages stay comparable: it counts the same event either way. */
    public static final LongAdder temperatureTermsCalls=new LongAdder();
    public static final LongAdder flashCalls=new LongAdder();
    // ---- reconstruction ----
    public static final LongAdder reconstructCalls=new LongAdder();
    public static final LongAdder reconstructNanos=new LongAdder();

    // ---- phase-specific trace truncation ----
    /**
     * Unknowns the frozen per-component phase support removed from an implicit solve, summed over the
     * nodes of every active-set pass: one per component the seed put below the trace cutoff in one of
     * the two hydrocarbon phases. Each also removes one equilibrium row, so the system stays square.
     * {@code truncatedNodePasses} counts the node blocks that lost at least one, which is what the
     * per-node average is taken over, and {@code traceReactivations} counts the components the
     * converged fugacity coefficients put back into both phases.
     */
    public static final LongAdder traceOmittedUnknowns=new LongAdder();
    public static final LongAdder truncatedNodePasses=new LongAdder();
    public static final LongAdder traceReactivations=new LongAdder();
    // ---- solid phase ----
    /**
     * Trial points whose decoded solid moments had to be projected onto the nonnegative orthant,
     * and the subset of those projections that were active at an <em>accepted</em> solve point.
     * The first is expected to be nonzero - it is the line search exploring past a moment boundary,
     * which is what the projection exists to permit. The second must stay at zero: an accepted
     * point with a negative solid unknown would mean owned inventory was being clipped rather than
     * solved for, and the conservation audits would be reading a projected state.
     */
    public static final LongAdder solidMomentProjections=new LongAdder();
    public static final LongAdder solidMomentProjectionsAtAcceptedPoints=new LongAdder();
    /** Substeps rejected because a stage guard saw a solid transport transition inside the step. */
    public static final LongAdder solidTransitionRejections=new LongAdder();
    // ---- workspace reuse ----
    /** Newton workspaces served from the retained map, and those that had to be built or forked.
     * A cache key that accidentally varies per stage shows up here as zero reuse. */
    public static final LongAdder workspaceReuses=new LongAdder();
    public static final LongAdder workspaceBuilds=new LongAdder();
    // ---- adaptive step control ----
    /** Every interval attempt, and the accepted subset; exact even when the attempt log is full. */
    public static final LongAdder stepAttempts=new LongAdder();
    public static final LongAdder stepAttemptsAccepted=new LongAdder();

    /**
     * Per-thread nesting markers. Only ever touched inside an {@link #ENABLED} guard, so a
     * production run neither allocates the holder nor pays the thread-local lookup.
     */
    private static final class Markers {boolean jacobian,reconstruct;}
    private static final ThreadLocal<Markers> MARKERS=ThreadLocal.withInitial(Markers::new);

    public static boolean inJacobian(){return MARKERS.get().jacobian;}
    public static boolean inReconstruct(){return MARKERS.get().reconstruct;}
    /** Marks this thread as building a Jacobian and returns the previous value for the {@code finally}. */
    public static boolean enterJacobian(){var m=MARKERS.get();boolean previous=m.jacobian;m.jacobian=true;return previous;}
    public static void leaveJacobian(boolean previous){MARKERS.get().jacobian=previous;}
    /** Marks this thread as inside a conservative reconstruction; same contract as {@link #enterJacobian}. */
    public static boolean enterReconstruct(){var m=MARKERS.get();boolean previous=m.reconstruct;m.reconstruct=true;return previous;}
    public static void leaveReconstruct(boolean previous){MARKERS.get().reconstruct=previous;}

    /** One adaptive interval attempt: its step, whether it was accepted, and which term dominated. */
    public record Attempt(int index,double step,boolean accepted,String dominant,double error) {}
    /**
     * The log is bounded so a two-minute pool run cannot grow it without limit; the two attempt
     * counters above stay exact past the bound, and a replay fixture never approaches it.
     */
    public static final int MAXIMUM_ATTEMPTS=200_000;
    private static final List<Attempt> ATTEMPTS=Collections.synchronizedList(new ArrayList<>());

    public static void count(LongAdder target){if(ENABLED)target.increment();}
    public static void count(LongAdder target,long amount){if(ENABLED)target.add(amount);}
    public static void attempt(int index,double step,boolean accepted,String dominant,double error) {
        if(!ENABLED)return;
        stepAttempts.increment();if(accepted)stepAttemptsAccepted.increment();
        synchronized(ATTEMPTS){if(ATTEMPTS.size()<MAXIMUM_ATTEMPTS)ATTEMPTS.add(new Attempt(index,step,accepted,dominant,error));}
    }
    public static List<Attempt> attempts(){synchronized(ATTEMPTS){return List.copyOf(ATTEMPTS);}}
    /** Per accepted step, its flow valves' modes by connection id (the mode's name): a test reads the stops inside a slice. */
    private static final List<Map<Long,String>> STEP_MODES=new ArrayList<>();
    public static void stepModes(Map<Long,String> modes){if(!ENABLED)return;synchronized(STEP_MODES){if(STEP_MODES.size()<MAXIMUM_ATTEMPTS)STEP_MODES.add(Map.copyOf(modes));}}
    /** The steps' valve modes recorded since the last call, which clears them. */
    public static List<Map<Long,String>> takeStepModes(){synchronized(STEP_MODES){var all=List.copyOf(STEP_MODES);STEP_MODES.clear();return all;}}

    private static final Map<String,LongAdder> COUNTERS=counters();
    private static Map<String,LongAdder> counters() {
        var map=new LinkedHashMap<String,LongAdder>();
        map.put("implicitSolves",implicitSolves);map.put("activeSetPasses",activeSetPasses);
        map.put("valveModeChanges",valveModeChanges);map.put("valveFailureOpenings",valveFailureOpenings);map.put("reversedValvesShut",reversedValvesShut);map.put("valveBalanceRestarts",valveBalanceRestarts);map.put("flowValveSolves",flowValveSolves);map.put("flowValvePasses",flowValvePasses);
        map.put("modelSteps",modelSteps);map.put("modelStepsRefused",modelStepsRefused);map.put("modelRounds",modelRounds);map.put("modelIterations",modelIterations);
        map.put("newtonSolves",newtonSolves);map.put("newtonIterations",newtonIterations);map.put("newtonBacktracks",newtonBacktracks);
        map.put("residualEvaluations",residualEvaluations);map.put("residualEvaluationsInJacobian",residualEvaluationsInJacobian);
        map.put("jacobianBuilds",jacobianBuilds);map.put("jacobianColors",jacobianColors);map.put("jacobianNonzeros",jacobianNonzeros);
        map.put("jacobianDeclaredEntries",jacobianDeclaredEntries);
        map.put("jacobianBlockBuilds",jacobianBlockBuilds);map.put("jacobianBlockColumns",jacobianBlockColumns);
        map.put("jacobianBlockFallbacks",jacobianBlockFallbacks);
        map.put("jacobianTangentsBuilt",jacobianTangentsBuilt);map.put("jacobianTangentPhases",jacobianTangentPhases);
        map.put("modelLaws",modelLaws);
        map.put("jacobianExactPhases",jacobianExactPhases);map.put("jacobianUntangentPhases",jacobianUntangentPhases);
        map.put("jacobianExactColumns",jacobianExactColumns);
        map.put("newtonSolvesPreconditioned",newtonSolvesPreconditioned);
        map.put("newtonIterationsPreconditioned",newtonIterationsPreconditioned);
        map.put("newtonIterationsFresh",newtonIterationsFresh);map.put("newtonIterationsStale",newtonIterationsStale);
        map.put("newtonStepEvaluationsFresh",newtonStepEvaluationsFresh);map.put("newtonStepEvaluationsStale",newtonStepEvaluationsStale);
        map.put("newtonMeritProbes",newtonMeritProbes);
        map.put("newtonRefreshesStalled",newtonRefreshesStalled);map.put("newtonRefreshesAged",newtonRefreshesAged);
        map.put("newtonRefreshesFailed",newtonRefreshesFailed);
        map.put("verificationResiduals",verificationResiduals);
        map.put("portAnswers",portAnswers);map.put("portAnswerJacobians",portAnswerJacobians);
        map.put("equationGateRejections",equationGateRejections);map.put("equationGatePolishes",equationGatePolishes);
        map.put("equationGatePolishesAccepted",equationGatePolishesAccepted);map.put("traceFlushes",traceFlushes);
        map.put("restIntervals",restIntervals);map.put("restStops",restStops);map.put("junctionCrystalSettles",junctionCrystalSettles);
        map.put("traceFolds",traceFolds);map.put("traceFoldPasses",traceFoldPasses);
        map.put("phaseSeeds",phaseSeeds);map.put("phaseRefusals",phaseRefusals);map.put("stalledFittings",stalledFittings);map.put("phasesLeft",phasesLeft);
        map.put("luFactorizations",luFactorizations);map.put("luFactorNanos",luFactorNanos);map.put("luFactorEntries",luFactorEntries);
        map.put("luSolves",luSolves);map.put("luSolveNanos",luSolveNanos);
        map.put("luChecks",luChecks);map.put("luRefinements",luRefinements);
        map.put("luOrderings",luOrderings);map.put("luOrderingNanos",luOrderingNanos);
        map.put("luStorages",luStorages);map.put("luSupersededFactorizations",luSupersededFactorizations);
        map.put("luColumnsFactored",luColumnsFactored);map.put("luReachSearches",luReachSearches);map.put("luPatternSearches",luPatternSearches);
        map.put("transportFactorizations",transportFactorizations);map.put("transportFactorNanos",transportFactorNanos);
        map.put("transportFactorEntries",transportFactorEntries);
        map.put("transportSolves",transportSolves);map.put("transportSolveNanos",transportSolveNanos);
        map.put("transportOrderings",transportOrderings);map.put("transportOrderingNanos",transportOrderingNanos);
        map.put("stateCalls",stateCalls);map.put("stateCallsInJacobian",stateCallsInJacobian);
        map.put("temperatureTermsCalls",temperatureTermsCalls);map.put("flashCalls",flashCalls);
        map.put("reconstructCalls",reconstructCalls);map.put("reconstructNanos",reconstructNanos);
        map.put("traceOmittedUnknowns",traceOmittedUnknowns);map.put("truncatedNodePasses",truncatedNodePasses);
        map.put("traceReactivations",traceReactivations);
        map.put("solidMomentProjections",solidMomentProjections);
        map.put("solidMomentProjectionsAtAcceptedPoints",solidMomentProjectionsAtAcceptedPoints);
        map.put("solidTransitionRejections",solidTransitionRejections);
        map.put("workspaceReuses",workspaceReuses);map.put("workspaceBuilds",workspaceBuilds);
        map.put("stepAttempts",stepAttempts);map.put("stepAttemptsAccepted",stepAttemptsAccepted);
        map.put("tagPasses",tagPasses);map.put("tagFactorizations",tagFactorizations);map.put("tagSolves",tagSolves);
        map.put("reactionEvaluations",reactionEvaluations);map.put("reactionRates",reactionRates);map.put("reactionPlans",reactionPlans);map.put("saltPostings",saltPostings);map.put("saltWashes",saltWashes);map.put("decokeBurns",decokeBurns);map.put("decokeScreens",decokeScreens);map.put("decokeEvaluations",decokeEvaluations);map.put("particleFactors",particleFactors);
        map.put("speciations",speciations);map.put("speciationExchanges",speciationExchanges);map.put("waterReadings",waterReadings);map.put("solidExchanges",solidExchanges);map.put("saltExchanges",saltExchanges);map.put("accountExchanges",accountExchanges);map.put("gasPockets",gasPockets);map.put("gasPocketNodes",gasPocketNodes);map.put("stillLineFittings",stillLineFittings);map.put("stillLineExchanges",stillLineExchanges);map.put("risingGasExchanges",risingGasExchanges);map.put("boundGasExchanges",boundGasExchanges);map.put("aqueousSkips",aqueousSkips);map.put("crackingExchanges",crackingExchanges);map.put("crackingGrowths",crackingGrowths);map.put("crackingPassageTerms",crackingPassageTerms);map.put("crackingPlugs",crackingPlugs);map.put("crackingPlugSteps",crackingPlugSteps);map.put("crackingPlugEvaluations",crackingPlugEvaluations);map.put("saltEntryTerms",saltEntryTerms);map.put("columnFeedFlashes",columnFeedFlashes);map.put("columnFeedFlashFailures",columnFeedFlashFailures);map.put("saltPendingPhases",saltPendingPhases);
        map.put("bedSolves",bedSolves);map.put("bedFlashes",bedFlashes);map.put("bedMarchSteps",bedMarchSteps);map.put("bedCycles",bedCycles);map.put("bedWallSteps",bedWallSteps);map.put("reactorCycles",reactorCycles);map.put("reactorCycleBytes",reactorCycleBytes);map.put("reactorBedBytes",reactorBedBytes);
        return Collections.unmodifiableMap(map);
    }

    /** Immutable readout of every counter, in declaration order. */
    public record Sample(Map<String,Long> counters,List<Attempt> attempts) {
        public Sample {counters=Map.copyOf(counters);attempts=List.copyOf(attempts);}
        public long value(String name) {
            var found=counters.get(name);
            if(found==null)throw new IllegalArgumentException("Unknown solver diagnostic "+name);
            return found;
        }
    }
    /** Ordered counter names, for tabular reports. */
    public static List<String> names(){return List.copyOf(COUNTERS.keySet());}
    /**
     * Every counter and the retained attempts. Under a pool the adders are read one after another
     * while workers keep recording, so a snapshot taken with {@link #ENABLED} still true is
     * consistent per counter but not across counters; the benchmark clears the switch first.
     */
    public static Sample sample() {
        var values=new LinkedHashMap<String,Long>();
        COUNTERS.forEach((name,adder)->values.put(name,adder.sum()));
        return new Sample(values,attempts());
    }
    /**
     * Clears every counter and the attempt log, and this thread's markers. Worker markers need no
     * clearing: each is set and restored in the same {@code finally} on its own thread.
     */
    public static void reset() {
        COUNTERS.values().forEach(LongAdder::reset);
        synchronized(ATTEMPTS){ATTEMPTS.clear();}
        synchronized(STEP_MODES){STEP_MODES.clear();}
        var markers=MARKERS.get();markers.jacobian=false;markers.reconstruct=false;
    }
}
