package com.wormzjl.icheme.science.fluid.solver;

import com.wormzjl.icheme.science.fluid.SolverOwnership;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.linalg.SparseLuSolver;
import com.wormzjl.icheme.science.fluid.linalg.SparseMatrix;
import com.wormzjl.icheme.science.fluid.thermo.ThermoHold;
import java.util.*;

/** Per-call sparse Newton workspace. Inputs and residuals must already be dimensionlessly scaled. */
public final class SparseNewton {
    private SparseNewton() {}

    public interface Equations {
        int size();
        /** Must not mutate variables. IllegalArgumentException denotes a trial outside the property domain. */
        double[] residual(double[] variables);
        /** Sorted unique residual rows influenced by each variable. Include structurally possible zero derivatives. The
         * default: every row, for {@link #dense} equations. */
        default int[][] columnRows() {
            int[][] rows=new int[size()][size()];
            for(int[] column:rows)for(int i=0;i<column.length;i++)column[i]=i;
            return rows;
        }
        /**
         * Whether every variable influences every row, as in the closure of one vessel or junction. The pattern, its colours
         * and its ordering are then functions of {@link #size} alone, and one instance per size serves every solve
         * ({@link Pattern#dense}); {@link #columnRows} is then not asked for.
         */
        default boolean dense(){return false;}
        default double differenceScale(int column,double value){return Math.max(1,Math.abs(value));}
        /**
         * The signed step column {@code column} is differenced by at {@code value}: {@code step} is the caller's positive
         * {@code differenceStep x differenceScale}. An implementation returns its negative for a column whose rows have a kink
         * that {@code value + step} would cross, so that the column is differenced on its value's own side (batch
         * 2026-11-30-flow-difference-side).
         */
        default double differenceSide(int column,double value,double step){return step;}
        default double maximumStep(double[] variables,double[] direction){return 1;}
        /**
         * Maps a line-search trial {@code candidate} (the current point {@code variables} plus a
         * scaled step) onto the admissible side of a bound that {@link #maximumStep} deliberately
         * leaves out of the step length, in place. Called for every trial, never for a Jacobian
         * perturbation. The default leaves every trial as it is.
         */
        default void project(double[] variables,double[] candidate){}
        /** Called with every point the line search accepts that is no root yet, evaluated last. Equations that see there that they have no root
         * as they are laid out end the solve by throwing; the default sees nothing. */
        default void accepted(double[] variables){}
        /**
         * Whether a Jacobian built at {@code built} still describes the equations at {@code now}, so that a chord step may
         * reuse it. Asked before every chord step; {@code built} is null where the point is unknown. Only the equations know
         * which of their rows change slope with which unknown: the residual's contraction, the solver's own test, sees a
         * stale slope only once it has cost a step, and a row whose stated slope is twice its own still contracts by a half
         * per chord step, which that test reads as progress. The default: always.
         */
        default boolean linearisationHolds(double[] built,double[] now){return true;}
        /**
         * Optional block-structured Jacobian: fills {@code entries}, the values of the pattern
         * {@code columnRows()} declares in column-major order ({@code entryOffsets} indexes it per
         * column, {@code entryRows} is the row of each entry), with the same one-sided differences
         * {@link #residual} would produce column by column. An implementation that can re-evaluate
         * one perturbed column's rows without a whole-system residual pass replaces the coloured
         * sweep with it; the arithmetic of every entry must be the coloured sweep's, which is why
         * the row formulas have to be shared rather than restated. Entries with an exact slope are the
         * same in both forms: the block sweep writes them itself, the coloured sweep through {@link #exactEntries}.
         *
         * <p>Returns the number of residual evaluations to charge the caller, or a negative number
         * when this call could not be completed - a trial outside the property domain, say - and
         * the coloured sweep must run instead. A refusal may leave {@code entries} partly written;
         * the coloured sweep overwrites every one of them.</p>
         */
        default int differentiateEntries(double[] variables,double[] residual,double differenceStep,
                                         int[] entryOffsets,int[] entryRows,double[] entries,Runnable checkpoint) {
            return -1;
        }
        /**
         * Replaces, after the coloured sweep, the entries whose slope these equations know exactly (same layout as
         * {@link #differentiateEntries}) at {@code variables}, the point the Jacobian is built at. A block sweep writes the
         * same entries itself. The default knows none.
         */
        default void exactEntries(double[] variables,int[] entryOffsets,int[] entryRows,double[] entries){}
        /**
         * Brackets a Jacobian build at {@code base}. Between this call and {@link #linearised} every residual the build
         * evaluates is a one-sided trial about {@code base}; equations with a kinked row (a vessel's wall, decision A423)
         * state it, for those trials, on the branch {@code base} is on, so the differences read that branch's slope: the
         * generalised Jacobian of a semismooth Newton. A trial the line search evaluates is never inside a bracket. The
         * defaults do nothing.
         */
        default void linearising(double[] base){}
        /** Ends the bracket {@link #linearising} opened. */
        default void linearised(){}
        /**
         * The norm of a residual the solve converges on ({@link Settings#tolerance}) and its line search descends in: the
         * largest row. Equations whose rows mean different precision at one value weight them here (a taut vessel's
         * balance and wall rows in the pressure they imply, owner decision D12); the rows stay what {@link #residual}
         * returns.
         */
        default double residualNorm(double[] residual){return norm(residual);}
    }
    /**
     * The iteration limit of every Newton the fluid solver runs (a step's pass, its polish, a vessel's closure, the
     * crystal refresh's joint closure): one constant, no condition and no per-island case (owner decision of 2026-10-18 on
     * the t38 plan, question 3). Chosen 30 on the 200-seed quick check among 30, 40 and 60: it was 20 for a pass and 24 for a closure; with the velocity cap in every line's law a
     * network deep in saturation (lines past five times their cap, slopes of 1e-7 and below) converges at 0.06 to 0.36 per
     * step and ran out of 20 at a residual of 1e-8 (cold seed 19).
     */
    public static final int ITERATIONS=30;
    public record Settings(int iterations,double tolerance,double differenceStep,int backtracks) {
        public Settings {
            if(iterations<1||!Double.isFinite(tolerance)||tolerance<=0||!Double.isFinite(differenceStep)
                    ||differenceStep<=0||backtracks<1)throw new IllegalArgumentException("Invalid Newton settings");
        }
        public static Settings defaults(){return new Settings(20,1e-8,1e-6,24);}
    }
    public record Result(double[] variables,double residualNorm,int iterations,int residualEvaluations,int jacobianNonzeros,int colors) {
        public Result {variables=variables.clone();}
        @Override public double[] variables(){return variables.clone();}
    }
    public static final class Nonconvergence extends RuntimeException {
        private final double[] lastVariables;
        private final ThermoHold phaseHold;
        public Nonconvergence(String message){this(message,null);}
        public Nonconvergence(String message,double[] lastVariables){this(message,lastVariables,null);}
        /** {@code phaseHold}: a phase hold stopped this solve ({@link ThermoHold}: a phase set the network cannot carry, or
         * one the engine could not converge inside the declared critical band) - the failing iteration's line search was
         * refused by it - and a rejection count or a held island should name it rather than the Newton symptom. */
        public Nonconvergence(String message,double[] lastVariables,ThermoHold phaseHold) {
            super(message);this.lastVariables=lastVariables==null?null:lastVariables.clone();this.phaseHold=phaseHold;
        }
        public double[] lastVariables(){return lastVariables==null?null:lastVariables.clone();}
        /** The phase hold that stopped this solve, or {@code null} when the failure was numerical. */
        public ThermoHold phaseHold(){return phaseHold;}
        /** This failure with the hold that stopped it at a known network node ({@link ThermoHold#at}): a caller that knows
         * the node a failed solve belongs to names it as it names a hold. Itself where no hold stopped the solve or the
         * hold already names a node. */
        public Nonconvergence at(long node) {
            var named=phaseHold==null?null:phaseHold.at(node);
            return named==phaseHold?this:new Nonconvergence(getMessage(),lastVariables,named);
        }
    }
    /** The phase hold a refusal stands for: the hold itself, or the one a failed solve carries; else null. */
    public static ThermoHold phaseHold(Throwable refusal) {
        if(refusal instanceof ThermoHold hold)return hold;
        if(refusal instanceof Nonconvergence failure)return failure.phaseHold();
        return null;
    }

    /** Reusable modified-Newton workspace for one unchanged equation structure on one worker. */
    public static final class Workspace {
        /** Difference and factorization storage shared by a whole fork family: one timestep's
         * workspace is forked from the previous one, they are used strictly in sequence, and a
         * refactorization by any of them supersedes the older factors, which is the same event a
         * modified-Newton refresh already handles. */
        private static final class Shared {
            /** Null until the first factorization of a workspace that takes its storage from {@link #kept}. */
            private SparseLuSolver.Storage factors;
            private final KeptFactors kept;private KeptFactors.Key key;
            private double[] derivatives=new double[0],steps=new double[0];
            private Shared(SolverOwnership ownership){factors=new SparseLuSolver.Storage(ownership);kept=null;}
            private Shared(KeptFactors kept){this.kept=kept;}
            private SparseLuSolver.Storage factors(Pattern pattern) {
                if(factors==null){key=pattern.key();factors=kept.borrow(key);}
                return factors;
            }
            private void giveBack(){if(key!=null)kept.giveBack(key,factors);}
        }
        private final SolverOwnership ownership;
        private final Shared shared;
        private Pattern pattern;
        private SparseMatrix matrix;
        private SparseLuSolver.Factorization factorization;
        public Workspace(){this(SolverOwnership.confinedToCurrentThread());}
        /** Retained across jobs: the latch, not the creating thread, decides who may use it. */
        public Workspace(SolverOwnership ownership) {
            this.ownership=Objects.requireNonNull(ownership);shared=new Shared(ownership);
        }
        /** One solve's workspace, confined to this thread, whose LU storage is borrowed from {@code kept} at its first
         * factorization and given back after the solve ({@link #solve(Equations,double[],Settings,Runnable)}). */
        private Workspace(KeptFactors kept){ownership=SolverOwnership.confinedToCurrentThread();shared=new Shared(kept);}
        private Workspace(Workspace parent){ownership=parent.ownership;shared=parent.shared;}
        private void owned(){ownership.check("Newton workspace belongs to the worker holding its solver latch");}
        /** The point the current factorization was differenced at ({@link Equations#linearisationHolds}). */
        private double[] jacobianPoint;
        /** Whether the factorization was built by the timestep this one was forked from: the same structure, another step or state. */
        private boolean inherited;
        public void invalidate(){owned();matrix=null;factorization=null;jacobianPoint=null;}
        /** Reuse immutable sparsity/coloring/order for another timestep, with fresh numeric factors. */
        public Workspace forkStructure(){owned();var fork=new Workspace(this);fork.pattern=pattern;return fork;}
        /** Seed modified Newton with the previous timestep's Jacobian. All uses remain sequential
         * on this worker; poor contraction, a failed line search or a sibling's refactorization
         * refreshes from current equations. The current nonlinear residual, not this approximation,
         * decides convergence. */
        public Workspace forkPreconditioner(){owned();var fork=forkStructure();fork.matrix=matrix;fork.factorization=factorization;fork.jacobianPoint=jacobianPoint;fork.inherited=factorization!=null;return fork;}
        /** A usable preconditioner: built, and not superseded by a sibling timestep's refresh. */
        private boolean preconditioned() {
            if(factorization==null)return false;
            if(!factorization.superseded())return true;
            SolverDiagnostics.count(SolverDiagnostics.luSupersededFactorizations);matrix=null;factorization=null;return false;
        }
        private double[] derivatives(int length) {
            if(shared.derivatives.length!=length)shared.derivatives=new double[length];
            return shared.derivatives;
        }
        private double[] steps(int length) {
            if(shared.steps.length!=length)shared.steps=new double[length];
            return shared.steps;
        }
    }

    /**
     * A solve on its own workspace (a vessel's closure, a junction's split, a crystal's joint closure). Inside a job of an
     * island with {@link KeptFactors} ({@link KeptFactors#around}), its LU storage is the island's kept one for this
     * Jacobian pattern, given back when the solve ends; nothing numeric crosses from one solve to the next (see
     * {@link KeptFactors}).
     */
    public static Result solve(Equations equations,double[] initial,Settings settings,Runnable checkpoint) {
        var kept=KeptFactors.BOUND.get();
        if(kept==null||!kept.ownership.heldByCurrentThread())return solve(equations,initial,settings,checkpoint,new Workspace());
        var workspace=new Workspace(kept);
        try{return solve(equations,initial,settings,checkpoint,workspace);}
        finally{workspace.shared.giveBack();}
    }
    /**
     * An island's kept LU storages for the Newton solves that run on a workspace of their own
     * ({@link #solve(Equations,double[],Settings,Runnable)}): one {@link SparseLuSolver.Storage} per declared Jacobian
     * pattern ({@link Equations#columnRows}), kept across the island's steps and jobs, so a closure of a structure the
     * island has seen opens on the arrays and the kept reach of its last factorization (finding P-17b, batch
     * 2026-11-13-codebase-review: such a solve built a new storage, searched every column and allocated its L and U each
     * time, once per vessel per reconstruction).
     *
     * <p>State, never saved: dropped with the island's solver and rebuilt freely. Bit for bit: a storage carries nothing
     * numeric from one factorization to the next ({@link com.wormzjl.icheme.science.fluid.linalg.UpLookingLu}: only the
     * arrays' capacity and the reach, a function of the pattern and the pivots); each solve has its own workspace (Jacobian,
     * derivative buffers: all new; the pattern with its colouring and ordering is a function of the structure, shared
     * between {@link Equations#dense dense} closures of one size), and the factorizations it makes in the
     * borrowed storage are consumed inside it. A storage is out of the cache while a solve holds it, so a nested solve of
     * the same pattern gets another one. The cache is bound to the worker thread for one job ({@link #around}) and used only
     * while that thread holds the island's latch; elsewhere a solve builds its own storage as before.</p>
     */
    public static final class KeptFactors {
        /** The patterns kept; the least recently used goes first. */
        private static final int RETAINED_PATTERNS=8;
        private static final ThreadLocal<KeptFactors> BOUND=new ThreadLocal<>();
        private final SolverOwnership ownership;
        private final LinkedHashMap<Key,SparseLuSolver.Storage> idle=new LinkedHashMap<>();
        public KeptFactors(SolverOwnership ownership){this.ownership=Objects.requireNonNull(ownership);}
        /** Runs {@code work} on this thread with these storages bound, and restores what was bound before. */
        public <T> T around(java.util.function.Supplier<T> work) {
            var previous=BOUND.get();BOUND.set(this);
            try{return work.get();}
            finally{if(previous==null)BOUND.remove();else BOUND.set(previous);}
        }
        /** A storage for {@code key}: the kept one, out of the cache until given back; a new one owned by the island's
         * latch where none is kept. */
        private SparseLuSolver.Storage borrow(Key key) {
            var storage=idle.remove(key);
            return storage!=null?storage:new SparseLuSolver.Storage(ownership);
        }
        private void giveBack(Key key,SparseLuSolver.Storage storage) {
            idle.remove(key);idle.put(key,storage);
            if(idle.size()>RETAINED_PATTERNS)idle.remove(idle.keySet().iterator().next());
        }
        /** A declared Jacobian pattern, by value: a {@link Pattern}'s arrays, which nothing writes after construction. */
        private static final class Key {
            private final int[] offsets,rows;private final int hash;
            private Key(int[] offsets,int[] rows){this.offsets=offsets;this.rows=rows;hash=31*Arrays.hashCode(offsets)+Arrays.hashCode(rows);}
            @Override public boolean equals(Object other){return other instanceof Key key&&hash==key.hash&&Arrays.equals(offsets,key.offsets)&&Arrays.equals(rows,key.rows);}
            @Override public int hashCode(){return hash;}
        }
    }
    public static Result solve(Equations equations,double[] initial,Settings settings,Runnable checkpoint,Workspace workspace) {
        Objects.requireNonNull(equations);Objects.requireNonNull(settings);Objects.requireNonNull(checkpoint);
        Objects.requireNonNull(workspace).owned();SolverDiagnostics.count(SolverDiagnostics.newtonSolves);
        int n=equations.size();if(n==0||initial.length!=n)throw new IllegalArgumentException("Invalid equation dimension");
        if(workspace.pattern==null)workspace.pattern=equations.dense()?Pattern.dense(n):new Pattern(n,equations.columnRows());
        if(workspace.pattern.offsets.length!=n+1)throw new IllegalArgumentException("Newton workspace structure changed");
        var pattern=workspace.pattern;int calls=1,lastNonzeros=0,iterationsSinceRefresh=0;boolean refresh=!workspace.preconditioned();double[] x=initial.clone();
        boolean openedPreconditioned=!refresh;
        if(openedPreconditioned)SolverDiagnostics.count(SolverDiagnostics.newtonSolvesPreconditioned);
        checkpoint.run();double[] f=evaluate(equations,x,n);double norm=equations.residualNorm(f);
        // The phase hold the current iteration's line search met, if any: when that iteration is the one that fails, the
        // failure is the hold's and says so.
        ThermoHold hold=null;
        for(int iteration=0;iteration<=settings.iterations();iteration++) {
            checkpoint.run();
            if(norm<=settings.tolerance())return new Result(x,norm,iteration,calls,lastNonzeros,pattern.groups.size());
            if(iteration==settings.iterations())break;
            hold=null;
            SolverDiagnostics.count(SolverDiagnostics.newtonIterations);
            if(openedPreconditioned)SolverDiagnostics.count(SolverDiagnostics.newtonIterationsPreconditioned);
            // A chord step reuses the Jacobian only while the equations say it still describes them.
            if(!refresh&&!equations.linearisationHolds(workspace.jacobianPoint,x))refresh=true;
            boolean fresh=refresh;
            SolverDiagnostics.count(fresh?SolverDiagnostics.newtonIterationsFresh:SolverDiagnostics.newtonIterationsStale);
            if(refresh) {
                calls+=differentiate(equations,x,f,settings.differenceStep(),checkpoint,workspace);
                lastNonzeros=workspace.matrix.nonzeroCount();refresh=false;iterationsSinceRefresh=0;
            }
            double[] rhs=new double[n];for(int row=0;row<n;row++)rhs[row]=-f[row];
            double[] direction;
            lastNonzeros=workspace.matrix.nonzeroCount();
            try{direction=workspace.factorization.solve(rhs,SparseLuSolver.Verification.UNTIL_VERIFIED);}
            catch(SparseLuSolver.SolveFailure failure){if(!fresh){SolverDiagnostics.count(SolverDiagnostics.newtonRefreshesFailed);refresh=true;continue;}workspace.invalidate();throw new Nonconvergence("Singular Newton Jacobian: "+failure.getMessage(),x);}
            double alpha=Math.min(1,equations.maximumStep(x,direction));boolean accepted=false;
            if(!Double.isFinite(alpha)||alpha<=0)throw new Nonconvergence("No feasible Newton direction",x);
            for(int backtrack=0;backtrack<settings.backtracks();backtrack++,alpha*=.5) {
                checkpoint.run();if(backtrack>0)SolverDiagnostics.count(SolverDiagnostics.newtonBacktracks);
                double[] candidate=x.clone();for(int i=0;i<n;i++)candidate[i]+=alpha*direction[i];
                equations.project(x,candidate);
                try {
                    calls++;SolverDiagnostics.count(fresh?SolverDiagnostics.newtonStepEvaluationsFresh:SolverDiagnostics.newtonStepEvaluationsStale);
                    double[] next=evaluate(equations,candidate,n);double nextNorm=equations.residualNorm(next);
                    // Natural (affine-invariant) merit prevents a nearly exact hydraulic row from
                    // forcing tiny steps while stiff liquid-volume/material rows still need correction.
                    // Acceptance is measured in the same linearized state coordinates as the Newton step.
                    boolean descent=nextNorm<norm*(1-1e-4*alpha)||nextNorm<=settings.tolerance();
                    double reduction=nextNorm/norm;
                    if(!descent) {
                        double merit=norm(direction),nextMerit;
                        // A merit probe is only compared against the current merit, never committed.
                        SolverDiagnostics.count(SolverDiagnostics.newtonMeritProbes);
                        try{nextMerit=norm(workspace.factorization.solve(next,SparseLuSolver.Verification.NONE));}
                        catch(SparseLuSolver.SolveFailure failure){continue;}
                        descent=nextMerit<merit*(1-1e-4*alpha);reduction=nextMerit/merit;
                    }
                    if(descent) {
                        // Residual evaluation and triangular solves are much cheaper than a new
                        // colored Jacobian. Keep a contracting chord iteration a little longer;
                        // stalled searches still force a fresh Jacobian immediately.
                        refresh=reduction>.8||++iterationsSinceRefresh>=8;
                        if(refresh)SolverDiagnostics.count(reduction>.8?SolverDiagnostics.newtonRefreshesStalled:SolverDiagnostics.newtonRefreshesAged);
                        x=candidate;f=next;norm=nextNorm;accepted=true;if(!(norm<=settings.tolerance()))equations.accepted(x);break;
                    }
                }catch(IllegalArgumentException outsideDomain){
                    // A smaller Newton step may stay in the valid domain.
                    if(outsideDomain instanceof ThermoHold met)hold=met;
                }
            }
            if(!accepted) {
                // A direction that never contracts is the one case where the skipped backward-error
                // check matters: pay it here, so a genuinely bad factorization still refreshes.
                try{workspace.factorization.verify(rhs,direction);}
                catch(SparseLuSolver.SolveFailure failure) {
                    if(!fresh){SolverDiagnostics.count(SolverDiagnostics.newtonRefreshesFailed);refresh=true;continue;}
                    workspace.invalidate();throw new Nonconvergence("Singular Newton Jacobian: "+failure.getMessage(),x);
                }
                if(!fresh){SolverDiagnostics.count(SolverDiagnostics.newtonRefreshesFailed);refresh=true;continue;}
                workspace.invalidate();throw new Nonconvergence("Newton line search stalled at residual "+norm,x,hold);
            }
        }
        workspace.invalidate();
        throw new Nonconvergence("Newton iteration limit at residual "+norm,x,hold);
    }
    /**
     * How the root {@code x} moves with a quantity the equations hold fixed, {@code change} the rows' own slope in it: one solution on the
     * factors {@code workspace} was left with by the solve that found the root. A new Jacobian is built at the root only where those factors are gone, were
     * built by another timestep, or no longer describe the equations there ({@link Equations#linearisationHolds}). Null where neither gives an answer.
     * Nothing but the workspace's factors is written.
     */
    public static double[] response(Equations equations,double[] x,double[] change,Settings settings,Runnable checkpoint,Workspace workspace) {
        Objects.requireNonNull(workspace).owned();
        if(equations.size()!=x.length||change.length!=x.length||workspace.pattern==null)throw new IllegalArgumentException("A response needs the solve it is asked of");
        double[] rhs=new double[x.length];for(int row=0;row<rhs.length;row++)rhs[row]=-change[row];
        boolean stands=!workspace.inherited&&workspace.preconditioned();
        try{stands=stands&&equations.linearisationHolds(workspace.jacobianPoint,x);}catch(IllegalArgumentException outsideDomain){return null;}
        for(boolean fresh=!stands;;fresh=true) {
            if(fresh) {
                SolverDiagnostics.count(SolverDiagnostics.portAnswerJacobians);
                try{differentiate(equations,x,evaluate(equations,x,x.length),settings.differenceStep(),checkpoint,workspace);}
                catch(Nonconvergence|IllegalArgumentException none){return null;}
            }
            try{return workspace.factorization.solve(rhs,SparseLuSolver.Verification.EACH);}
            catch(SparseLuSolver.SolveFailure failure){if(fresh)return null;}
        }
    }
    private static int differentiate(Equations equations,double[] x,double[] f,double differenceStep,Runnable checkpoint,Workspace workspace) {
        if(!SolverDiagnostics.ENABLED)return differentiate0(equations,x,f,differenceStep,checkpoint,workspace);
        boolean outer=SolverDiagnostics.enterJacobian();
        try{return differentiate0(equations,x,f,differenceStep,checkpoint,workspace);}
        finally {
            SolverDiagnostics.leaveJacobian(outer);SolverDiagnostics.jacobianBuilds.increment();
            SolverDiagnostics.jacobianColors.add(workspace.pattern.groups.size());
            if(workspace.matrix!=null){SolverDiagnostics.jacobianNonzeros.add(workspace.matrix.nonzeroCount());SolverDiagnostics.jacobianDeclaredEntries.add(workspace.pattern.rows.length);}
        }
    }
    private static int differentiate0(Equations equations,double[] x,double[] f,double differenceStep,Runnable checkpoint,Workspace workspace) {
        equations.linearising(x);
        try{return differentiate1(equations,x,f,differenceStep,checkpoint,workspace);}
        finally{equations.linearised();}
    }
    private static int differentiate1(Equations equations,double[] x,double[] f,double differenceStep,Runnable checkpoint,Workspace workspace) {
        var pattern=workspace.pattern;int n=x.length,calls=0;
        double[] derivatives=workspace.derivatives(pattern.rows.length),steps=workspace.steps(n);
        int blocks=equations.differentiateEntries(x,f,differenceStep,pattern.offsets,pattern.rows,derivatives,checkpoint);
        if(blocks>=0) {
            SolverDiagnostics.count(SolverDiagnostics.jacobianBlockBuilds);
            return factor(x,derivatives,workspace,pattern,blocks);
        }
        for(int column=0;column<n;column++)steps[column]=equations.differenceSide(column,x[column],differenceStep*equations.differenceScale(column,x[column]));
        for(int[] group:pattern.groups) {
            checkpoint.run();double[] trial=x.clone();for(int column:group)trial[column]+=steps[column];double[] perturbed=null;
            try{calls++;perturbed=evaluate(equations,trial,n);}catch(IllegalArgumentException outsideDomain){ /* Use a bounded one-sided stencil below. */ }
            if(perturbed!=null){for(int column:group)pattern.derivative(column,derivatives,perturbed,f,steps[column]);continue;}
            for(int column:group) {
                boolean found=false;double step=steps[column];
                for(int reduction=0;reduction<16&&!found;reduction++,step*=.5)for(int sign:new int[]{1,-1}) {
                    checkpoint.run();trial=x.clone();trial[column]+=sign*step;if(trial[column]==x[column])continue;calls++;
                    try{perturbed=evaluate(equations,trial,n);pattern.derivative(column,derivatives,perturbed,f,trial[column]-x[column]);found=true;break;}
                    catch(IllegalArgumentException outsideDomain){ /* Try the other side, then a smaller perturbation. */ }
                }
                if(!found)throw new Nonconvergence("No finite Jacobian trial at variable "+column,x);
            }
        }
        equations.exactEntries(x,pattern.offsets,pattern.rows,derivatives);
        return factor(x,derivatives,workspace,pattern,calls);
    }
    /** The ordering, numeric matrix and factorization are the same whichever sweep filled the entries. A Jacobian with a
     * non-finite entry fails the iterate as a singular one does: a {@link Nonconvergence} at {@code x}. */
    private static int factor(double[] x,double[] derivatives,Workspace workspace,Pattern pattern,int calls) {
        SparseMatrix numeric;
        // The pattern is fixed and valid, so the values are all the matrix can refuse.
        try{numeric=pattern.numericMatrix(derivatives);}
        catch(IllegalArgumentException nonFinite){workspace.invalidate();throw new Nonconvergence("Non-finite Newton Jacobian",x);}
        try{workspace.factorization=workspace.shared.factors(pattern).factor(numeric,pattern.ordering());workspace.matrix=numeric;workspace.jacobianPoint=x.clone();workspace.inherited=false;}
        catch(SparseLuSolver.SolveFailure failure){workspace.invalidate();throw new Nonconvergence("Singular Newton Jacobian: "+failure.getMessage(),x);}
        return calls;
    }
    private static double[] evaluate(Equations equations,double[] variables,int size) {
        for(double value:variables)if(!Double.isFinite(value))throw new IllegalArgumentException("Nonfinite trial variable");
        if(SolverDiagnostics.ENABLED) {
            SolverDiagnostics.residualEvaluations.increment();
            if(SolverDiagnostics.inJacobian())SolverDiagnostics.residualEvaluationsInJacobian.increment();
        }
        double[] result=equations.residual(variables);
        if(result.length!=size)throw new IllegalStateException("Equation count changed within a Newton pass");
        for(double value:result)if(!Double.isFinite(value))throw new IllegalArgumentException("Nonfinite trial residual");
        return result;
    }
    private static double norm(double[] f){double maximum=0;for(double value:f)maximum=Math.max(maximum,Math.abs(value));return maximum;}

    /** Greedy structural coloring avoids one full property sweep for each individual unknown. Nothing writes a pattern after
     * its construction but {@link #ordering} and {@link #key}, each formed at its first use from the pattern alone and
     * immutable: threads that share a {@link #dense} pattern at worst form one twice. */
    private static final class Pattern {
        /** The dense patterns formed, by size (batch 2026-12-23-codebase-optimization): every vessel closure formed its own. */
        private static final java.util.concurrent.ConcurrentHashMap<Integer,Pattern> DENSE=new java.util.concurrent.ConcurrentHashMap<>();
        final int[] offsets,rows;
        final List<int[]> groups;
        private SparseLuSolver.Ordering ordering;
        private KeptFactors.Key key;
        /** The pattern of {@code size} rows and columns that declares every entry, one instance for all solves. */
        static Pattern dense(int size) {
            var formed=DENSE.get(size);
            return formed!=null?formed:DENSE.computeIfAbsent(size,n->new Pattern(n,new Equations(){
                @Override public int size(){return n;}
                @Override public double[] residual(double[] variables){throw new UnsupportedOperationException("A pattern alone");}
            }.columnRows()));
        }
        /** The fill-reducing ordering of the declared pattern. */
        SparseLuSolver.Ordering ordering() {
            var formed=ordering;
            if(formed==null)ordering=formed=SparseLuSolver.prepareOrdering(symbolicMatrix());
            return formed;
        }
        /** This pattern by value, for the kept storages. */
        KeptFactors.Key key() {
            var formed=key;
            if(formed==null)key=formed=new KeptFactors.Key(offsets,rows);
            return formed;
        }
        Pattern(int size,int[][] input) {
            if(input.length!=size)throw new IllegalArgumentException("Jacobian pattern dimension mismatch");
            offsets=new int[size+1];var colorRows=new ArrayList<BitSet>();var columns=new ArrayList<List<Integer>>();
            for(int column=0;column<size;column++) {
                int previous=-1;BitSet occupied=new BitSet(size);
                for(int row:input[column]) {
                    if(row<0||row>=size||row<=previous)throw new IllegalArgumentException("Invalid Jacobian sparsity");
                    previous=row;occupied.set(row);
                }
                offsets[column+1]=Math.addExact(offsets[column],input[column].length);
                int color=0;while(color<colorRows.size()&&colorRows.get(color).intersects(occupied))color++;
                if(color==colorRows.size()){colorRows.add(new BitSet(size));columns.add(new ArrayList<>());}
                colorRows.get(color).or(occupied);columns.get(color).add(column);
            }
            rows=new int[offsets[size]];for(int c=0;c<size;c++)System.arraycopy(input[c],0,rows,offsets[c],input[c].length);
            groups=columns.stream().map(list->list.stream().mapToInt(Integer::intValue).toArray()).toList();
        }
        void derivative(int column,double[] values,double[] perturbed,double[] base,double step) {
            for(int entry=offsets[column];entry<offsets[column+1];entry++)values[entry]=(perturbed[rows[entry]]-base[rows[entry]])/step;
        }
        SparseMatrix numericMatrix(double[] values) {
            // Coloring retains the full structural pattern. Numeric LU must not interpret thousands
            // of exact zero derivatives as actual graph connections and introduce unnecessary fill.
            int[] starts=new int[offsets.length];int count=0;
            for(int c=0;c<offsets.length-1;c++){for(int e=offsets[c];e<offsets[c+1];e++)if(values[e]!=0)count++;starts[c+1]=count;}
            int[] numericRows=new int[count];double[] numericValues=new double[count];int at=0;
            for(int e=0;e<values.length;e++)if(values[e]!=0){numericRows[at]=rows[e];numericValues[at++]=values[e];}
            return SparseMatrix.adopting(offsets.length-1,starts,numericRows,numericValues);
        }
        SparseMatrix symbolicMatrix() {
            // A zero-flow startup hides couplings that become nonzero as transport starts.
            // Order using the stable dependency graph; numeric LU still receives only nonzeros.
            double[] entries=new double[rows.length];Arrays.fill(entries,1);
            return SparseMatrix.adopting(offsets.length-1,offsets.clone(),rows.clone(),entries);
        }
    }
}
