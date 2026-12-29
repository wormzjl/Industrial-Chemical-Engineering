package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.SolverOwnership;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.SolveTally;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.Objects;

/**
 * One interval solver kept for one island across its jobs, so the sparsity pattern, the colouring and the
 * fill-reducing ordering survive between intervals instead of being rebuilt per job.
 *
 * <p>Nothing numeric crosses a job boundary but the committed interval: at the start of every job the solver is reset to
 * what a fresh solver would derive from the island's committed interval (its first step starts from the interval's end
 * flows, heads and modes) ({@link PassiveIntervalSolver#replayStart}; the coordinator hands the
 * committed interval over at dispatch, {@link #committed}), and an ordinary interval starts at
 * {@code min(initialStep, duration)}, a function of the interval alone; only the retry of a job that was cut off, and the shortened slices after it, start lower ({@link #startsAt}). A certified island is woken with a new handle,
 * and its replay must reproduce the island that solved every interval bit for bit; a factorization or a step estimate
 * carried from an earlier job made them differ in the last digits (HANDOFF_REVIEW.md 8.9 of the mixed-gas junction
 * batch). The cost is one fresh Jacobian per job, +8 % wall time at 5 s slices. What the handle keeps across jobs besides
 * structure is capacity: the island's sparse-LU storages with each column's reach (finding P-17b, batch
 * 2026-11-13-codebase-review), which carry nothing numeric from one factorization to the next.
 *
 * <p>This is ephemeral cost state, never material state: dropping it costs one Jacobian build and a
 * few substeps and changes nothing that is committed. The coordinator replaces the handle whenever
 * an island's revision changes (property suspension, topology repartition), and a new island gets a
 * new handle, so a stale model or topology can never reach a retained workspace.
 *
 * <p>Exclusive use is enforced by {@link SolverOwnership}: each call claims the latch and returns it
 * in a {@code finally}, including on cancellation and on the wall deadline, and a second
 * concurrent job on the same island fails fast instead of corrupting the cached factorization.
 * Workers therefore still touch only the immutable snapshot and this handle.
 */
public final class RetainedSolver {
    private final SolverOwnership ownership=SolverOwnership.released();
    /**
     * The largest step this handle's next job starts at, s; infinite, but on the handle that follows a cut-off job ({@link #afterCutOff}). That job spent its
     * limit on step sizes the event at hand does not take: U-400's overhead line turning round took 9 steps from 0.008 s up after 9 refused on the way down to them, each
     * job anew (batch 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md section 19). The retry begins where that one's steps passed and grows from there; the jobs
     * after it begin at the largest step the last one took, until the island's slice has its full length again ({@link #startAnew}).
     */
    private double startsAt=Double.POSITIVE_INFINITY;
    double startsAt(){return startsAt;}
    /** The next job starts as any other: the slices shortened by a cut-off job have their full length again. */
    void startAnew(){startsAt=Double.POSITIVE_INFINITY;}
    public RetainedSolver(){}
    /**
     * The handle of the retry after {@code cut}'s job was cut off at its limit: a fresh one, but for the smallest step that job had accepted. One that tried steps and
     * accepted none says nothing of a size that passes, so its retry starts as any other; one that ended no step hands on the size it was given.
     */
    static RetainedSolver afterCutOff(RetainedSolver cut) {
        var next=new RetainedSolver();double passed=cut.tally.smallest();next.startsAt=passed>0?passed:cut.tally.tried()?Double.POSITIVE_INFINITY:cut.startsAt;return next;
    }
    private PassiveIntervalSolver solver;
    /** The counters of the job this handle runs, or ran last ({@link SolveTally}): the coordinator reads them where it cuts the job off. */
    private final SolveTally tally=new SolveTally();
    public SolveTally tally(){return tally;}
    private FluidThermodynamics model;
    /** The island's committed interval (null for none), handed over at each dispatch. */
    private PassiveIntervalSolver.Result committed;
    /** Records the island's committed interval (null for none) for the next job's start. Called by the coordinator when
     * it dispatches, while no job holds this handle. */
    public void committed(PassiveIntervalSolver.Result result){this.committed=result;}

    /** One job's exclusive use of this island's solver: claims the latch and returns it in a {@code finally}, including
     * on cancellation and on the wall deadline. Every job starts from the committed interval
     * ({@link PassiveIntervalSolver#replayStart}). */
    public PassiveIntervalSolver.Result solve(FluidThermodynamics model,PassiveNetwork snapshot,double duration,
                                              PassiveIntervalSolver.Settings settings,Runnable checkpoint) {
        return solve(model,snapshot,duration,settings,checkpoint,java.util.Map.of());
    }
    /** {@code reads}: each coupled exchanger side's read of its other side, by connection id (plan section 5.2). */
    public PassiveIntervalSolver.Result solve(FluidThermodynamics model,PassiveNetwork snapshot,double duration,
                                              PassiveIntervalSolver.Settings settings,Runnable checkpoint,
                                              java.util.Map<Long,com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Read> reads) {
        return solve(model,snapshot,duration,settings,checkpoint,reads,java.util.Map.of());
    }
    /** {@code ports}: each running column's port planned for the slice (batch 2026-10-28-column-operation). */
    public PassiveIntervalSolver.Result solve(FluidThermodynamics model,PassiveNetwork snapshot,double duration,
                                              PassiveIntervalSolver.Settings settings,Runnable checkpoint,
                                              java.util.Map<Long,com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Read> reads,
                                              java.util.Map<Long,com.wormzjl.icheme.science.fluid.network.PortPlan> ports) {
        return solve(model,snapshot,duration,settings,checkpoint,reads,ports,com.wormzjl.icheme.science.reaction.TagPlan.EMPTY);
    }
    /** {@code plan}: the island's transformations over the slice, applied by the tag pass (batch 2026-11-16-solute-reaction-system, WP4r). */
    public PassiveIntervalSolver.Result solve(FluidThermodynamics model,PassiveNetwork snapshot,double duration,
                                              PassiveIntervalSolver.Settings settings,Runnable checkpoint,
                                              java.util.Map<Long,com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Read> reads,
                                              java.util.Map<Long,com.wormzjl.icheme.science.fluid.network.PortPlan> ports,
                                              com.wormzjl.icheme.science.reaction.TagPlan plan) {
        return solve(model,snapshot,duration,settings,checkpoint,reads,ports,plan,com.wormzjl.icheme.science.combustion.Decoke.Requests.NONE);
    }
    /**
     * {@code decokes}: the island's burning heat sides at the dispatch (CK-2b). Before the solve, on the committed interval,
     * each takes its term ({@link com.wormzjl.icheme.science.combustion.Decoke#apply}): its pipe's reaction heat on the
     * snapshot and its burn in the plan; the terms are kept for the server ({@link #decokeTerms}). Then each hot passage of
     * the plan takes its plug's pass on the same committed interval (batch 2026-11-16-solute-reaction-system, T3 stage 2,
     * {@link com.wormzjl.icheme.science.fluid.network.CrackingCoil#apply}): its pipe's reaction heat, a fired coil's demand,
     * and the paid cracking in the plan.
     */
    public PassiveIntervalSolver.Result solve(FluidThermodynamics model,PassiveNetwork snapshot,double duration,
                                              PassiveIntervalSolver.Settings settings,Runnable checkpoint,
                                              java.util.Map<Long,com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Read> reads,
                                              java.util.Map<Long,com.wormzjl.icheme.science.fluid.network.PortPlan> ports,
                                              com.wormzjl.icheme.science.reaction.TagPlan plan,
                                              com.wormzjl.icheme.science.combustion.Decoke.Requests decokes) {
        var solver=acquire(model);
        try {
            tally.begin(duration);
            var applied=com.wormzjl.icheme.science.combustion.Decoke.apply(model,committed,snapshot,plan,decokes);
            decokeTerms=applied.terms();
            var coils=com.wormzjl.icheme.science.fluid.network.CrackingCoil.apply(model,committed,applied.snapshot(),applied.plan(),checkpoint);
            crackingTerms=coils.terms();
            solver.replayStart(coils.snapshot(),committed);
            var result=solver.solve(coils.snapshot(),duration,settings,checkpoint,Math.min(Math.min(startsAt,settings.initialStep()),duration),reads,ports,coils.plan());
            if(startsAt<Double.POSITIVE_INFINITY)startsAt=tally.largest();
            return result;
        }
        finally{try{solver.rest();}finally{ownership.release();}}
    }
    /** The terms the last job set, by pipe id (CK-2b): read by the server once the job's result is routed. */
    private volatile java.util.Map<Long,com.wormzjl.icheme.science.combustion.Decoke.Term> decokeTerms=java.util.Map.of();
    public java.util.Map<Long,com.wormzjl.icheme.science.combustion.Decoke.Term> decokeTerms(){return decokeTerms;}
    /** The hot passages' passes the last job ran, by pipe id (T3 stage 2). */
    private volatile java.util.Map<Long,com.wormzjl.icheme.science.fluid.network.CrackingCoil.Term> crackingTerms=java.util.Map.of();
    public java.util.Map<Long,com.wormzjl.icheme.science.fluid.network.CrackingCoil.Term> crackingTerms(){return crackingTerms;}
    private PassiveIntervalSolver acquire(FluidThermodynamics model) {
        Objects.requireNonNull(model);ownership.acquire();
        try {
            if(solver==null||this.model!=model){solver=new PassiveIntervalSolver(model,ownership,tally);this.model=model;}
            return solver;
        }catch(RuntimeException|Error failure){ownership.release();throw failure;}
    }
}
