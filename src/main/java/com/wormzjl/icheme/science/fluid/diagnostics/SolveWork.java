package com.wormzjl.icheme.science.fluid.diagnostics;

import com.wormzjl.icheme.science.thermo.PengRobinsonKernel;

/**
 * The work this thread has done for the fluid solver, in units counted at the places that cost time: what a job is cut off by, the
 * same on every run and every machine. Always on, one count per thread, read as a difference ({@link #now}).
 *
 * <p>Three counts make it: a law of the pressure and flow model ({@link #law}), a compound of an evaluation of the equation of
 * state ({@link PengRobinsonKernel#compoundsEvaluated}, which the kernel counts itself) and a phase of a Jacobian's perturbed column taken from a tangent ({@link #tangent}). Their weights are the fit of the 29 held
 * jobs' times (batch 2026-12-30-work-limit-and-last-resort, WORK_LIMIT_REVIEW.md, A0): 98 ns a unit on a Ryzen 7 9700X, each
 * case within 25 %.</p>
 *
 * <p>Work whose result is kept for a later use, in this job or another, is not counted ({@link #hold}): whether a job finds the
 * result depends on what ran before it.</p>
 */
public final class SolveWork {
    private SolveWork() {}

    /** Units of one connection's law in the pressure and flow model, one compound of an evaluation of the equation of state, one phase taken from a tangent. */
    public static final int LAW=1,COMPOUND=1,TANGENT_PHASE=40;
    /** The work a job may do: 45 s of it at 98 ns a unit is 458 million. The largest of the 29 held jobs does 146 million. */
    public static final long DEFAULT_JOB_WORK_LIMIT=450_000_000L;

    /** {@code skipped}: the kernel's compounds evaluated on hold; {@code from}: its count when the hold under way began. */
    private static final class Count {long done,skipped,from;int held;}
    private static final ThreadLocal<Count> COUNT=ThreadLocal.withInitial(Count::new);

    /** The work this thread has done since it started. */
    public static long now() {
        var c=COUNT.get();
        return c.done+COMPOUND*((c.held>0?c.from:PengRobinsonKernel.compoundsEvaluated())-c.skipped);
    }

    /** {@code laws} evaluations of a connection's law in the pressure and flow model. */
    public static void law(int laws) {
        var c=COUNT.get();if(c.held>0)return;
        c.done+=(long)laws*LAW;SolverDiagnostics.count(SolverDiagnostics.modelLaws,laws);
    }
    /** One phase of a perturbed column, taken from its tangent. */
    public static void tangent() {
        var c=COUNT.get();if(c.held>0)return;
        c.done+=TANGENT_PHASE;SolverDiagnostics.count(SolverDiagnostics.jacobianTangentPhases);
    }
    /** The work from here to {@link #release} is for a result that is kept, and is not counted; the release goes in a {@code finally}. */
    public static void hold() {
        var c=COUNT.get();if(c.held++==0)c.from=PengRobinsonKernel.compoundsEvaluated();
    }
    public static void release() {
        var c=COUNT.get();if(--c.held==0)c.skipped+=PengRobinsonKernel.compoundsEvaluated()-c.from;
    }
}
