package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.SolverOwnership;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.solver.SparseNewton;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.*;

/**
 * Adaptive internal substeps; the requested simulated interval is independent of the caller's limits on a job. Every
 * step is one backward-Euler step, {@link PassiveStepSolver#solve}: one Newton with its active-set passes, one exact
 * conservative reconstruction, the equation gate and the conservation audit. A converged step is accepted when no
 * vessel's pressure or mass changed by more than {@link #STATE_CAP} of itself. Against the second-order TR-BDF2 it
 * replaced: one Newton solve per step instead of two plus an embedded companion, no rate solve per step, and zero
 * nonconvergence on the mixed-gas junction matrices; trajectories are first order (a decay lags by up to one 5 s
 * cycle), which the owner accepted (decision D4).
 */
public final class PassiveIntervalSolver {
    /**
     * The largest relative change of a vessel's (a {@code RESERVOIR} node's) pressure, over max(100 Pa, P0), or mass an
     * accepted step may make. Junctions are not in the measure: their pressure is algebraic (the Newton's net-mass row)
     * and their mass is pinned. 0.02 and 0.05 gave the same zero nonconvergence; 0.05 takes fewer steps (review 8.6 (e)).
     */
    static final double STATE_CAP=.05;
    final PassiveStepSolver implicit;
    private final FluidThermodynamics model;
    /** The island's kept LU storages of the solves that run on a workspace of their own (vessel closures, junction splits;
     * P-17b), bound to the worker for each interval solve; they answer to the same latch as the step solver. */
    private final SparseNewton.KeptFactors kept;
    private final SolveTally tally;
    /** A converged step the state-change controller refused. */
    private static final class StateChangeRejection extends RuntimeException {
        private StateChangeRejection(String message){super(message);}
    }
    public PassiveIntervalSolver(FluidThermodynamics model){this(model,SolverOwnership.confinedToCurrentThread());}
    /** Retained across island jobs: every nested workspace answers to the supplied latch. */
    public PassiveIntervalSolver(FluidThermodynamics model,SolverOwnership ownership){this(model,ownership,new SolveTally());}
    /** {@code tally}: the counters of the job under way, which its owner begins ({@link SolveTally#begin}). */
    public PassiveIntervalSolver(FluidThermodynamics model,SolverOwnership ownership,SolveTally tally) {
        this.model=Objects.requireNonNull(model);this.tally=Objects.requireNonNull(tally);implicit=new PassiveStepSolver(model,Objects.requireNonNull(ownership));implicit.tally=tally;
        kept=new SparseNewton.KeptFactors(ownership);
    }
    /** The step bounds and the attempt cap of an interval. There is no tolerance: the backward-Euler controller's step
     * bound is {@link #STATE_CAP} (the relative tolerance of the TR-BDF2 error estimate went with it). */
    public record Settings(double initialStep,double maximumStep,int maximumAttempts) {
        public Settings {
            if(!Double.isFinite(initialStep)||initialStep<=0||!Double.isFinite(maximumStep)||maximumStep<initialStep
                    ||maximumAttempts<1)throw new IllegalArgumentException("Invalid interval settings");
        }
        /** The engine's own default, factor 1: a first step of 1 s, steps of at most 20 s. */
        public static Settings defaults(){return new Settings(1,20,1024);}
        /**
         * The world's settings under {@code time} (batch 2026-11-11-minecraft-time-delta, W2): the first step and the step cap
         * scale with the factor, so a slice crosses its rest in the same number of steps as at factor 1 (4 s and 80 s at 4,
         * 72 s and 1440 s at 72); the attempt cap stays. Factor 1 is {@link #defaults()}.
         */
        public static Settings defaults(com.wormzjl.icheme.science.fluid.SimulationTime time) {
            return time.factor()==1?defaults():new Settings(time.perPlaySecond(),20*time.perPlaySecond(),1024);
        }
    }
    public record Result(PassiveNetwork graph,double advancedSeconds,double[] averageMassFlows,int acceptedSubsteps,int rejectedSubsteps,
                         double pumpWorkJoule,List<ConservativeTransport.BoundaryTransfer> boundaries,Map<String,Integer> rejectionReasons,
                         List<FlowControl.Mode> endpointModes,double[] endpointHeads,double[] endpointFlows,List<PipeTransfer> pipeTransfers,List<PassiveStepSolver.PipeObservation> observations,Map<Long,TowerExchange.Rates> towers,
                         List<TagTransport.Boundary> tagBoundaries,double[] startStates,Map<Long,PortAnswer> portAnswers) {
        /** Without port answers ({@link PortAnswer}): the record's parameter list before {@code portAnswers}. */
        public Result(PassiveNetwork graph,double advancedSeconds,double[] averageMassFlows,int acceptedSubsteps,int rejectedSubsteps,double pumpWorkJoule,List<ConservativeTransport.BoundaryTransfer> boundaries,Map<String,Integer> rejectionReasons,List<FlowControl.Mode> endpointModes,double[] endpointHeads,double[] endpointFlows,List<PipeTransfer> pipeTransfers,List<PassiveStepSolver.PipeObservation> observations,Map<Long,TowerExchange.Rates> towers,List<TagTransport.Boundary> tagBoundaries,double[] startStates){this(graph,advancedSeconds,averageMassFlows,acceptedSubsteps,rejectedSubsteps,pumpWorkJoule,boundaries,rejectionReasons,endpointModes,endpointHeads,endpointFlows,pipeTransfers,observations,towers,tagBoundaries,startStates,Map.of());}
        /**
         * {@code startStates}: per node of {@code graph}, in its order, the temperature (K) and pressure (Pa) the interval
         * started from after its start refresh ({@code InventoryEquilibrium.Refreshed}), {@code 2 n} values; empty where the
         * interval does not record them (a replayed span, a rest interval, a result built elsewhere). A certificate reads an
         * interval's own state drift against them (slow-drift plan T1), never against a replayed graph's stale base states.
         */
        public Result(PassiveNetwork graph,double advancedSeconds,double[] averageMassFlows,int acceptedSubsteps,int rejectedSubsteps,double pumpWorkJoule,List<ConservativeTransport.BoundaryTransfer> boundaries,Map<String,Integer> rejectionReasons,List<FlowControl.Mode> endpointModes,double[] endpointHeads,double[] endpointFlows,List<PipeTransfer> pipeTransfers,List<PassiveStepSolver.PipeObservation> observations,Map<Long,TowerExchange.Rates> towers,List<TagTransport.Boundary> tagBoundaries){this(graph,advancedSeconds,averageMassFlows,acceptedSubsteps,rejectedSubsteps,pumpWorkJoule,boundaries,rejectionReasons,endpointModes,endpointHeads,endpointFlows,pipeTransfers,observations,towers,tagBoundaries,NO_START_STATES);}
        /** An interval whose tags crossed no boundary ({@link TagTransport}): the record's parameter list before {@code tagBoundaries}. */
        public Result(PassiveNetwork graph,double advancedSeconds,double[] averageMassFlows,int acceptedSubsteps,int rejectedSubsteps,double pumpWorkJoule,List<ConservativeTransport.BoundaryTransfer> boundaries,Map<String,Integer> rejectionReasons,List<FlowControl.Mode> endpointModes,double[] endpointHeads,double[] endpointFlows,List<PipeTransfer> pipeTransfers,List<PassiveStepSolver.PipeObservation> observations,Map<Long,TowerExchange.Rates> towers){this(graph,advancedSeconds,averageMassFlows,acceptedSubsteps,rejectedSubsteps,pumpWorkJoule,boundaries,rejectionReasons,endpointModes,endpointHeads,endpointFlows,pipeTransfers,observations,towers,List.of());}
        public Result(PassiveNetwork graph,double advancedSeconds,double[] averageMassFlows,int acceptedSubsteps,int rejectedSubsteps,double pumpWorkJoule,List<ConservativeTransport.BoundaryTransfer> boundaries,Map<String,Integer> rejectionReasons,List<FlowControl.Mode> endpointModes,double[] endpointHeads,double[] endpointFlows,List<PipeTransfer> pipeTransfers){this(graph,advancedSeconds,averageMassFlows,acceptedSubsteps,rejectedSubsteps,pumpWorkJoule,boundaries,rejectionReasons,endpointModes,endpointHeads,endpointFlows,pipeTransfers,List.of(),Map.of());}
        public Result {towers=Map.copyOf(towers);observations=List.copyOf(observations);averageMassFlows=averageMassFlows.clone();boundaries=List.copyOf(boundaries);rejectionReasons=Collections.unmodifiableMap(new LinkedHashMap<>(rejectionReasons));endpointModes=List.copyOf(endpointModes);endpointHeads=endpointHeads.clone();endpointFlows=endpointFlows.clone();pipeTransfers=List.copyOf(pipeTransfers);tagBoundaries=List.copyOf(tagBoundaries);portAnswers=Map.copyOf(portAnswers);
            startStates=startStates.clone();
            if(startStates.length!=0&&startStates.length!=2*graph.reservoirs().size())throw new IllegalArgumentException("An interval's start states hold "+startStates.length+" values for "+graph.reservoirs().size()+" nodes");
            for(double v:startStates)if(!(v>0)||!Double.isFinite(v))throw new IllegalArgumentException("Invalid start state "+v);
        }
        /** No start states recorded. */
        static final double[] NO_START_STATES=new double[0];
        @Override public double[] startStates(){return startStates.clone();}
        /** This interval with the start states read from {@code start}, the graph its steps started from (same nodes, same order). */
        public Result withStartStates(PassiveNetwork start) {
            if(start.reservoirs().size()!=graph.reservoirs().size())throw new IllegalArgumentException("Start graph of another structure");
            var values=new double[2*start.reservoirs().size()];
            for(int n=0;n<start.reservoirs().size();n++){var state=start.reservoirs().get(n).state();values[2*n]=state.temperature();values[2*n+1]=state.pressure();}
            return withStartStates(values);
        }
        /** This interval with {@code values} as its start states ({@link #startStates}). */
        public Result withStartStates(double[] values){return new Result(graph,advancedSeconds,averageMassFlows,acceptedSubsteps,rejectedSubsteps,pumpWorkJoule,boundaries,rejectionReasons,endpointModes,endpointHeads,endpointFlows,pipeTransfers,observations,towers,tagBoundaries,values,portAnswers);}
        /** This interval with what its ports told ({@link PortAnswer}), by port id. */
        public Result withPortAnswers(Map<Long,PortAnswer> answers){return answers.isEmpty()&&portAnswers.isEmpty()?this:new Result(graph,advancedSeconds,averageMassFlows,acceptedSubsteps,rejectedSubsteps,pumpWorkJoule,boundaries,rejectionReasons,endpointModes,endpointHeads,endpointFlows,pipeTransfers,observations,towers,tagBoundaries,startStates,answers);}
        @Override public double[] averageMassFlows(){return averageMassFlows.clone();}
        @Override public double[] endpointHeads(){return endpointHeads.clone();}
        /** This interval with {@code records} and {@code tags}, booked at the instant it started from, ahead of its own. */
        public Result withRecords(List<ConservativeTransport.BoundaryTransfer> records,List<TagTransport.Boundary> tags) {
            var all=new ArrayList<>(records);all.addAll(boundaries);var allTags=new ArrayList<>(tags);allTags.addAll(tagBoundaries);
            return new Result(graph,advancedSeconds,averageMassFlows,acceptedSubsteps,rejectedSubsteps,pumpWorkJoule,all,rejectionReasons,endpointModes,endpointHeads,endpointFlows,pipeTransfers,observations,towers,allTags,startStates,portAnswers);
        }
        /** This interval with its request-scoped transfers resolved: its graph without them, what they moved kept in its boundaries. */
        public Result resolved() {
            if(graph.scheduledTransfers().isEmpty())return this;
            return new Result(new PassiveNetwork(graph.reservoirs(),graph.pipes(),List.of()),advancedSeconds,averageMassFlows,acceptedSubsteps,rejectedSubsteps,pumpWorkJoule,boundaries,rejectionReasons,endpointModes,endpointHeads,endpointFlows,pipeTransfers,observations,towers,tagBoundaries,startStates,portAnswers);
        }
        /** This interval with its graph's pipes of {@code ids} taken from {@code from} ({@link PassiveNetwork#onPipes}), everything
         * else as it is: a restated heat side's committed interval carried onto its new pipe (batch 2026-12-01-fouling-step-cold-restart). */
        public Result onPipes(PassiveNetwork from,Set<Long> ids) {
            var swapped=PassiveNetwork.onPipes(graph,from,ids);
            return on(swapped);
        }
        /** This interval on {@code swapped}, the same graph with another part restated; itself on its own. */
        public Result on(PassiveNetwork swapped) {
            if(swapped==graph)return this;
            return new Result(swapped,advancedSeconds,averageMassFlows,acceptedSubsteps,rejectedSubsteps,pumpWorkJoule,boundaries,rejectionReasons,endpointModes,endpointHeads,endpointFlows,pipeTransfers,observations,towers,tagBoundaries,startStates,portAnswers);
        }
        /** The mass flows (kg/s) of the interval's last accepted step: the flows at its end state, which the next job's first
         * step starts from ({@link #replayStart}). The mass the interval transported is {@link #averageMassFlows}. */
        @Override public double[] endpointFlows(){return endpointFlows.clone();}
    }
    public Result solve(PassiveNetwork initial,double duration,Settings settings,Runnable checkpoint) {
        return solve(initial,duration,settings,checkpoint,settings.initialStep());
    }
    /**
     * Starts the adaptive controller from {@code startingStep} instead of {@code initialStep},
     * bounded by the interval and by {@code maximumStep}. A caller that solves the same island
     * repeatedly may pass {@link #nextStepEstimate()} of the previous interval. The island runtime
     * does not: it starts every ordinary interval at {@code min(initialStep, duration)}, a function
     * of the interval alone, so that a certified replay is bitwise (see {@link #replayStart}).
     */
    public Result solve(PassiveNetwork initial,double duration,Settings settings,Runnable checkpoint,double startingStep) {
        return solve(initial,duration,settings,checkpoint,startingStep,Map.of());
    }
    /**
     * {@link #solve(PassiveNetwork,double,Settings,Runnable,double)} with each coupled exchanger side planned at the
     * interval's start from its read in {@code reads} (by connection id; batch 2026-10-27-heat-exchanger-design, plan
     * section 5.2): its wall and give-back stay fixed for the interval ({@link PassiveStepSolver#couple}). A coupled side
     * without a read moves no heat.
     */
    public Result solve(PassiveNetwork initial,double duration,Settings settings,Runnable checkpoint,double startingStep,Map<Long,ExchangerRelay.Read> reads) {
        return solve(initial,duration,settings,checkpoint,startingStep,reads,Map.of());
    }
    /**
     * That solve with each running column's port planned for the interval first ({@link PassiveStepSolver#ports}, batch
     * 2026-10-28-column-operation). The one exit every overload reaches: its result's tags are moved by the interval's
     * transfers ({@link TagTransport#apply}, batch 2026-11-16-solute-reaction-system), read from {@code initial}; an island
     * without tags gets the solve's result itself.
     */
    public Result solve(PassiveNetwork initial,double duration,Settings settings,Runnable checkpoint,double startingStep,Map<Long,ExchangerRelay.Read> reads,Map<Long,PortPlan> ports) {
        return solve(initial,duration,settings,checkpoint,startingStep,reads,ports,com.wormzjl.icheme.science.reaction.TagPlan.EMPTY);
    }
    /**
     * That solve with the island's transformations ({@code plan}, batch 2026-11-16-solute-reaction-system, WP4r): the one exit
     * every overload reaches, where the tag pass applies the plan over the interval ({@link TagTransport#apply}).
     */
    public Result solve(PassiveNetwork initial,double duration,Settings settings,Runnable checkpoint,double startingStep,Map<Long,ExchangerRelay.Read> reads,Map<Long,PortPlan> ports,
                        com.wormzjl.icheme.science.reaction.TagPlan plan) {
        Objects.requireNonNull(plan);
        var waters=new WaterReadings.Reading[1][];
        var result=kept.around(()->solveKept(initial,duration,settings,checkpoint,startingStep,reads,ports,waters));
        var tagged=TagTransport.apply(model.tagModel(),planned(initial,result.graph(),ports),result,plan);
        return tagged.on(WaterReadings.on(tagged.graph(),waters[0],model)).withPortAnswers(implicit.answers());
    }
    /**
     * {@code initial} with each planned outlet's generator holding the tags its plan gave it ({@link PassiveStepSolver#ports},
     * WP7a of batch 2026-11-16-solute-reaction-system): the moles it gives over the interval are the planned ones, so what it
     * supplies of each tag is the plan's contents on them, never the last interval's. A generator is a fixed node, so the
     * result holds it as the plan left it. Without an outlet whose tags changed, {@code initial} itself.
     */
    private static PassiveNetwork planned(PassiveNetwork initial,PassiveNetwork result,Map<Long,PortPlan> ports) {
        if(ports.isEmpty())return initial;
        List<PassiveNetwork.Reservoir> nodes=null;
        for(int i=0;i<initial.reservoirs().size();i++) {
            var n=initial.reservoirs().get(i);var plan=ports.get(n.id());
            if(plan==null||plan.moles()==null||!n.fixed())continue;
            PassiveNetwork.Reservoir after=null;for(var m:result.reservoirs())if(m.id()==n.id()){after=m;break;}
            if(after==null||Objects.equals(after.inventory().tags(),n.inventory().tags()))continue;
            if(nodes==null)nodes=new ArrayList<>(initial.reservoirs());
            nodes.set(i,new PassiveNetwork.Reservoir(n.id(),n.elevation(),after.state(),n.kind(),after.inventory()));
        }
        return nodes==null?initial:new PassiveNetwork(nodes,initial.pipes(),initial.scheduledTransfers());
    }
    /** {@code waters[0]} is set to the readings of the waters the interval starts from ({@link WaterReadings}). */
    private Result solveKept(PassiveNetwork initial,double duration,Settings settings,Runnable checkpoint,double startingStep,Map<Long,ExchangerRelay.Read> reads,Map<Long,PortPlan> ports,WaterReadings.Reading[][] waters) {
        implicit.startInterval();gasRose=false;
        // WP5v: each node's particle vector from its own contents at the interval's start; every stream leaving it reads it.
        implicit.particles(NetworkReduction.particles(model,initial));
        var committed=PassiveNetwork.sizeJunctionHoldups(initial,model);
        committed=implicit.ports(committed,ports,checkpoint);implicit.ask(ports);
        committed=implicit.couple(committed,reads,carriedFlows(committed),duration,checkpoint);
        // Owner decision D33, amended by D62: a transport closure is reconsidered at each interval start, so the interval
        // starts with every one read open, and every path reads that start: the rest test, the slice's inlet decision, the
        // refresh, the solid events and the plain integrate of an island with no filter, solids or liquid, where nothing decides
        // one again (a gas carries no solid). The solid events decide the closures again at t0 on the committed ones: a closure
        // nothing moves keeps (SolidEventIntegrator.carried). A rest interval changes nothing: it keeps the committed graph.
        initial=NetworkReduction.reopened(committed);
        // Plan 7.4 (WP4b-2): each vessel's acids and bases split between the compound and its ion tag, once, at the start; the
        // exchanged graph is what the inlet decision, the conversions, the rest test and the steps see, its boundaries first.
        waters[0]=WaterReadings.none(initial);
        var exchange=SoluteExchange.exchange(initial,model,checkpoint,waters[0]);
        WaterReadings.complete(exchange.graph(),model,waters[0]);
        if(exchange.converted()){initial=exchange.graph();implicit.particles(NetworkReduction.particles(model,initial));}
        // S48: liquid runs down into the still lines under its vessels, after the vessels' own exchanges, for its contents move with
        // the interval's flows; an island where it did is solved from there.
        var fallen=StillLines.exchange(initial,committed,model,implicit.devices.shut(initial),carriedFlows(committed),checkpoint);
        if(fallen.moved()){initial=fallen.graph();implicit.particles(NetworkReduction.particles(model,initial));}
        // Owner decisions D19, D42 and D58: an island nothing can drive by more than the gauge reads is at rest and is not
        // solved (NetworkReduction step 6); a mover refused for the slice moves nothing.
        boolean[] refused=decideInlets(initial,duration);
        // Owner decision D23 (6): the refresh runs before the rest test, because a supersaturated closed tank is not at rest:
        // an island whose refresh froze or melted a crystal (or merged a stock's sizes) is solved from the refreshed state,
        // its boundaries kept. Every package has a crystal, the free water's ice (WP4), so only the stocks that may convert
        // are refreshed here: an island where none may (no solids, no crystal able to form) reaches its rest test with no
        // closure and no checkpoint, as on a package without crystals before the ice.
        var conversions=InventoryEquilibrium.conversions(initial,model,checkpoint);
        if(Double.isFinite(duration)&&duration>0&&!conversions.converted()&&!exchange.converted()&&!fallen.moved()&&NetworkReduction.atRest(initial,model,null,refused)){SolverDiagnostics.count(SolverDiagnostics.restIntervals);return committedInlets(NetworkReduction.observedRestInterval(committed,duration,refused,model));}
        // Owner decision D37 (S3): the interval's one refresh completes the rest test's (InventoryEquilibrium.completed), and
        // the steps or the solid events start from it, its boundaries first. Whether the solid events run is read where the
        // rest test's refresh left the island when a stock converted, and on the island as it came otherwise.
        var monitored=conversions.converted()?conversions.graph():initial;
        var start=InventoryEquilibrium.completed(initial,conversions,model,checkpoint);
        if(exchange.converted()){var led=new ArrayList<>(exchange.boundaries());led.addAll(start.boundaries());start=new InventoryEquilibrium.Refreshed(start.graph(),led,true);}
        Result result;
        if(com.wormzjl.icheme.science.fluid.transport.SolidMobility.monitored(monitored)||model.solidSettings.immobileViscosity()<.002&&monitored.reservoirs().stream().anyMatch(n->FluidThermodynamics.holdsPhase(n.state(),FluidThermodynamics.AQUEOUS)))result=new SolidEventIntegrator(model,this).solve(start,committed,duration,settings,checkpoint,startingStep);
        else result=integrate(start,duration,settings,checkpoint,StageGuard.NONE,startingStep);
        // An interval that moved nothing a gauge reads was a rest interval: the island stands as it was, and certifies as at rest.
        if(Double.isFinite(duration)&&duration>0&&!conversions.converted()&&!exchange.converted()&&!fallen.moved()&&!gasRose&&NetworkReduction.movedNothing(committed,model,result,duration,refused)){SolverDiagnostics.count(SolverDiagnostics.restIntervals);return committedInlets(NetworkReduction.observedRestInterval(committed,duration,refused,model));}
        // Slow-drift plan T1: the states the interval started from after its refresh, on both paths, so a certificate reads the
        // interval's own state drift (a replayed graph's states are its base's, stale by the replayed span).
        if(result.graph().reservoirs().size()==start.graph().reservoirs().size())result=result.withStartStates(start.graph());
        return committedInlets(fallen.on(result));
    }
    /**
     * The endpoint modes of the island's committed interval and the pipe ids they belong to: the hysteresis input of the
     * inlet phase check (decision D6). Restated by {@link #replayStart} from the committed interval, and advanced to each
     * interval this solver returns (a re-solve of the same start state decides the same, since the rule is idempotent on
     * one state: refused-after = refuse(share, refused-before) is a fixed point of itself).
     */
    private List<FlowControl.Mode> inletModes;
    private List<Long> inletKey=List.of();
    private static List<Long> pipeIds(PassiveNetwork graph){var ids=new ArrayList<Long>(graph.pipes().size());for(var pipe:graph.pipes())ids.add(pipe.id());return ids;}
    /**
     * Decision D6: at a slice's start, on its committed state {@code initial} and the committed endpoint modes, which
     * pumps and compressors are refused for the whole slice because their supply is the wrong phase
     * ({@link InletPhase#decide} over the slice {@code duration}); the step solver holds them in
     * {@link FlowControl.Mode#INLET_WRONG_PHASE} in every step, rate seed and segment of the slice. The input is the
     * committed endpoint mode, never solver-local history, so a certified island woken with a fresh solver decides
     * exactly as the island that solved every interval. {@code initial} is the interval start with its transport closures
     * read open (owner decision D33, {@link NetworkReduction#reopened}): read as they stood, a suction line the last
     * interval closed left its pump "inlet dry", and a refused pump cannot drive the flow that would suspend the crystals.
     */
    private boolean[] decideInlets(PassiveNetwork initial,double duration) {
        var modes=inletKey.equals(pipeIds(initial))?inletModes:null;
        boolean[] refused=InletPhase.decide(model,initial,modes,duration);
        var ids=new HashSet<Long>();for(int i=0;i<refused.length;i++)if(refused[i])ids.add(initial.pipes().get(i).id());
        implicit.refuseInlets(ids);
        return refused;
    }
    private Result committedInlets(Result result) {
        inletModes=result.endpointModes();inletKey=pipeIds(result.graph());
        return result;
    }
    /** The step the controller would try next after the last successful interval, before the
     * interval boundary truncated it; 0 until an interval has been integrated. */
    public double nextStepEstimate(){return nextStepEstimate;}
    private double nextStepEstimate;

    /**
     * An interval that a stage guard cut short, as the accepted prefix plus the transition that
     * stopped it. {@code result} is {@code null} when the transition was already there at the
     * interval's own t0 and nothing advanced, and its {@code advancedSeconds} is below the
     * requested duration otherwise, with {@code averageMassFlows} averaged over what it did
     * advance. No public path returns one: a partial interval may not commit, and the only caller
     * is {@link SolidEventIntegrator}, which closes the connection and integrates the remainder.
     */
    record Prefix(Result result,SolidEventIntegrator.Transition transition) {}
    /** Transition rejections spent refining one segment towards a single event. Each one halves the
     * step, so this is a bound on how far below the controller's own estimate the search may go
     * before the event is simply declared where the integration currently stands. */
    private static final int MAXIMUM_TRANSITION_REJECTIONS=40;
    /**
     * The step sizes a failed solve refused within one interval (batch 2026-11-23-drum-island-hold, H1). The controller
     * doubles after an accepted step whose state change is small, whatever was refused before. A size refused once may
     * have met a passing event, and is tried again at once, as before. A size refused again after steps were accepted
     * below it is the island's own limit there: the step is then held at half that size or below for {@link #FIRST}
     * accepted steps before the limit is tried again, and for twice as many after each further refusal, up to
     * {@link #MAXIMUM}. A smaller size refused once meanwhile leaves the limit standing. A steady
     * vent whose 4 s step failed and whose 2 s step converged was refused at 4 s after every accepted step, 10 times in
     * a 20 s interval, with two thirds of its Newton iterations in those attempts. The hold only delays growth, so no
     * interval is kept at a small step for good, and it reads the interval's own attempts alone, so a replay repeats it.
     * A step refused for its state change is the controller's own estimate and is not counted here.
     */
    static final class GrowthHold {
        static final int FIRST=4,MAXIMUM=64;
        /** The smallest size refused once, and the limit: a size refused again after steps were accepted below it. */
        private double refused=Double.POSITIVE_INFINITY,limit=Double.POSITIVE_INFINITY;
        private int holdFor,held;private boolean acceptedBelow;
        /** A failed solve refused a step of {@code step} seconds. */
        void refused(double step) {
            if(step>=limit){holdFor=Math.min(2*holdFor,MAXIMUM);held=holdFor;return;}
            if(step>=refused&&acceptedBelow){limit=step;holdFor=FIRST;held=FIRST;refused=Double.POSITIVE_INFINITY;acceptedBelow=false;return;}
            refused=Math.min(refused,step);acceptedBelow=false;
        }
        /** A step of {@code step} seconds was accepted: the largest step the next attempt may take, half the limit while
         * it is held and no bound otherwise. A step at a recorded size or above shows the size passes now and clears
         * that record. */
        double cap(double step) {
            if(step>=limit){limit=Double.POSITIVE_INFINITY;holdFor=0;held=0;}
            if(step>=refused)refused=Double.POSITIVE_INFINITY;else if(refused<Double.POSITIVE_INFINITY)acceptedBelow=true;
            if(held>0){held--;return .5*limit;}
            return Double.POSITIVE_INFINITY;
        }
    }
    private static final String TRANSITION_REJECTION="Solid transport transition inside the step";
    private static final String REOPEN_REJECTION="Backward-Euler boundary reopened";
    /**
     * The reason an interval counts its steps taken on the pressure and flow model under ({@link PassiveStepSolver#modelStep}), each in place of an exact step that
     * failed. It is never folded into "Other": the certificate reads it as a transition ({@code IslandCertificate.transitionFree}) and the player is told.
     */
    public static final String MODEL_STEP="Step on the pressure and flow model";

    /** The interval from {@code start}, the island's refresh at the interval's start (its graph and the boundaries the
     * refresh booked, which the result's boundaries begin with). */
    Result integrate(InventoryEquilibrium.Refreshed start,double duration,Settings settings,Runnable checkpoint,StageGuard guard,double startingStep) {
        var prefix=run(start,duration,settings,checkpoint,guard,startingStep);
        // No caller of the public contract can handle a prefix, so a guard that declares a
        // transition on this path escapes exactly as it did before there was a prefix at all.
        if(prefix.transition()!=null)throw prefix.transition();
        return prefix.result();
    }
    /** {@link #integrate} with the prefix returned rather than thrown; see {@link Prefix}. */
    Prefix integrateToTransition(InventoryEquilibrium.Refreshed start,double duration,Settings settings,Runnable checkpoint,StageGuard guard,double startingStep) {
        return run(start,duration,settings,checkpoint,guard,startingStep);
    }
    /**
     * The interval, stepped by backward Euler under the state-change controller.
     * <ul>
     * <li>Acceptance: a converged step is accepted when the largest relative change of a vessel's pressure (over
     * max(100 Pa, P0)) or mass (over m0) is at most {@link #STATE_CAP}; otherwise it is refused and the step halved. A
     * change that halving did not reduce (at least 0.9 of the refused change at twice the step) is an algebraic jump of
     * the node's state, not a trajectory error, and the step that shows it is accepted (water entering a dry gas tank
     * drops its pressure about 5 % at any step size). Two refused changes, one at half the other's step, say how the change falls with the step: the
     * halvings that they say are refused too are not tried ({@link #halvings}). A step at or below the transition floor is accepted whatever its
     * change. No rule on accepted-mode transitions: a symmetric pair of void edges opens and closes together, and a
     * one-transition rule halved every event to the floor.</li>
     * <li>Growth: after an accepted step the estimate grows by {@code clamp(0.9 sqrt(cap/change), 0.5, 2)} (2 at zero
     * change), bounded by the maximum step; a Newton, equation-gate or conservation failure halves.</li>
     * <li>Boundary reopen: a converged step that holds a passive run closed although its own end states drive the run in
     * an allowed direction ({@link PassiveStepSolver#reopenable}) is refused and solved again with that run exempt from
     * the start-of-solve closures, each run at most once per attempted step.</li>
     * <li>Cold start: while no step of this structure has been accepted, one rate solve of the port graph, started from the
     * island's balance ({@code PassiveStepSolver.balanceStart}), supplies the junctions' starting states; when it fails, the
     * step starts from the balance itself.</li>
     * <li>Events: the stage guard's {@code checkRate} runs at every step start, on the previous accepted endpoint, else on
     * the endpoint carried from the last interval while no connection's identity or closure changed, else on one rate
     * solve of the port graph; {@code checkFilters} runs on every step's end. A declared transition is searched onto by
     * halving, except a deposition within its bound ({@link #settlesWithin}), which closes at the end of the accepted
     * step that shows it.</li>
     * <li>Limits: the attempt cap and the twenty-consecutive-rejection limit; transition refusals have their own bound.
     * An exhausted interval states its rejection map.</li>
     * </ul>
     */
    private Prefix run(InventoryEquilibrium.Refreshed refreshed,double duration,Settings settings,Runnable checkpoint,StageGuard guard,double startingStep) {
        if(!Double.isFinite(duration)||duration<=0)throw new IllegalArgumentException("Positive finite interval required");
        if(!Double.isFinite(startingStep)||startingStep<=0)throw new IllegalArgumentException("Positive finite starting step required");
        PassiveNetwork accepted=refreshed.graph();
        // h is the controller's estimate; each attempt uses it truncated to the rest of the interval.
        double elapsed=0,h=Math.min(startingStep,settings.maximumStep),lastStep=0;int acceptedCount=0,rejectedCount=0,consecutiveRejects=0;PassiveStepSolver.Result last=null;
        double[] transferred=new double[accepted.pipes().size()];
        double work=0;var boundaries=new ArrayList<ConservativeTransport.BoundaryTransfer>(refreshed.boundaries());
        var pipeTransfers=new PipeTransfer.Accumulator();
        var rejectionReasons=new LinkedHashMap<String,Integer>();
        String lastRejection="";
        // A transition is declared rather than refined once the step that would contain it is this
        // short, so it is located to within one such step of where it physically is.
        double transitionFloor=Math.max(1e-6,1e-9*duration);
        // The controller's own estimate at the moment the search onto an event began. Refining onto
        // a transition halves the step down to the floor, and that final micro-step is a statement
        // about where the event is, not about what the trajectory can take: handing it to the next
        // segment made every closure cost another twenty accepted substeps climbing back out.
        int transitionRejects=0;double beforeTransition=0;SolidEventIntegrator.Transition declared=null;
        // The last refused state change and its step, for the algebraic-jump test.
        double previousStateChange=0,previousStateStep=0;
        // How often the next refused step is halved.
        int halvings=1;
        // Runs already reopened for the attempted step (same t0 and step).
        var reopened=new HashSet<PassiveNetwork.Pipe.Identity>();double reopenElapsed=-1,reopenStep=-1;
        // The start time whose junction buffers were last settled ({@link JunctionCrystals#settle}): once per start time; and
        // the size the refinement under way began at, where the step loop starts again after a settle.
        double settledAt=Double.NaN,beforeRejects=0;
        // Rejections a phase hold decided: the last one, how many, and whether the latest rejection was one.
        com.wormzjl.icheme.science.fluid.thermo.ThermoHold lastHold=null;int holdRejections=0;boolean lastWasHold=false;
        // The t0 flows of one rate solve, for a segment that starts with none known and plans heat actuators (below).
        double[] rateFlows=null;
        // The sizes the Newton refused in this interval, and how long the step is held below them ({@link GrowthHold}).
        var growth=new GrowthHold();
        for(int attempt=0;attempt<settings.maximumAttempts&&elapsed<duration&&declared==null;attempt++) {
            checkpoint.run();double step=Math.min(h,duration-elapsed);tally.step(step);
            try {
                if(accepted.reservoirs().stream().anyMatch(n->n.kind()==PassiveNetwork.NodeKind.PORT))throw new IllegalArgumentException("Internal ports cannot be integrated");
                // The start-of-step guard reads the previous accepted endpoint, which is this step's t0.
                if(last!=null)guard.checkRate(liveFilters(accepted),last.states(),last.modes(),last.massFlows());
                // The first step of an interval or segment reads the endpoint the last accepted step left, carried
                // across the call while no connection's identity or closure changed: without it a cake left a hair
                // below capacity at an interval boundary was never declared clogged (review 8.6 (f), 8.8 (a)).
                else if(carriedFlows(accepted)!=null)guard.checkRate(liveFilters(accepted),accepted.reservoirs().stream().map(PassiveNetwork.Reservoir::state).toList(),carriedModes,carriedFlows.clone());
                // With nothing carried (a new segment whose closures changed, or a fresh solver) and a guard that can
                // declare something (the solid event integrator's), one rate solve of the port graph supplies the t0
                // flows; a failed rate solve skips the t0 check (PassiveStepSolver.portRate).
                else if(guard!=StageGuard.NONE&&attempt==0) {
                    var rate=implicit.portRate(accepted,checkpoint);
                    if(rate!=null){guard.checkRate(liveFilters(accepted),rate.states(),rate.modes(),rate.massFlows());rateFlows=rate.massFlows();}
                }
                // The cold rate seed (owner decision of 2026-10-19, the plan's fallback): a structure no step has been accepted on
                // starts from one rate solve's converged point, itself started from the balance; see {@link #coldRateSeed}.
                // Each fired coil's firing share and controlled air cooler's fans for this step, planned from its start (batch
                // 2026-10-27-heat-exchanger-design, W6 and W4): the previous accepted step's flows, else the endpoint carried
                // from the last interval, else one rate solve's (batch 2026-11-09-furnace-fuel-power, open item O2): planned at
                // no flow, a fired coil fires fully and overshoots its duty and the fuel its burners fired for the whole step.
                double[] startFlows=last!=null?last.massFlows():carriedFlows(accepted);
                if(startFlows==null&&PassiveStepSolver.plansHeat(accepted)) {
                    if(rateFlows==null){var rate=implicit.portRate(accepted,checkpoint);if(rate!=null)rateFlows=rate.massFlows();}
                    startFlows=rateFlows;
                }
                // Each gas blanketing valve's pad and vent for this step (batch 2026-11-11-gas-blanketing; one law for both,
                // 2026-11-11-valve-followups), from its vessel's state at the step's start and its liquid's rate over the step
                // before; at an interval's first step, over the committed interval, carried as its endpoint flows are.
                boolean carried=last==null&&carriedFlows(accepted)!=null;
                var inflows=GasBlanket.inflows(accepted,last!=null?last.pipeTransfers():carried?carriedTransfers:null,last!=null?lastStep:carried?carriedSeconds:0);
                accepted=GasBlanket.plan(implicit.plan(accepted,startFlows,checkpoint),model,step,inflows);
                implicit.blanketInflows(inflows);
                PassiveNetwork start=accepted;
                if(implicit.backwardEulerCold(accepted)) {
                    if(coldSeedFor!=accepted){coldSeed=coldRateSeed(accepted,checkpoint);coldSeedFor=accepted;}
                    start=coldSeed;
                }
                implicit.refusals(last==null,consecutiveRejects);
                var result=implicit.solve(start,step,checkpoint,carriedFlows(accepted)!=null?carriedModes:null);
                if(elapsed!=reopenElapsed||step!=reopenStep){reopened.clear();reopenElapsed=elapsed;reopenStep=step;}
                var candidates=new LinkedHashSet<>(implicit.reopenable(start,result));candidates.removeAll(reopened);
                if(!candidates.isEmpty()) {
                    reopened.addAll(candidates);implicit.reopenNext(candidates);rejectedCount++;tally.ended(false);
                    SolverDiagnostics.attempt(attempt,step,false,"be-reopen",candidates.size());
                    count(rejectionReasons,REOPEN_REJECTION);
                    continue;
                }
                SolidEventIntegrator.Transition settled=null;
                try{guard.checkFilters(result.filters(),result.states(),result.modes(),result.massFlows());}
                catch(SolidEventIntegrator.Transition found){if(!settlesWithin(accepted,found,step))throw found;settled=found;}
                double change=stateChange(accepted,result.states(),result.inventories());
                boolean jump=change>STATE_CAP&&previousStateChange>0&&step<=.51*previousStateStep&&change>=.9*previousStateChange;
                boolean ok=step<=transitionFloor||change<=STATE_CAP||jump;
                SolverDiagnostics.attempt(attempt,step,ok,ok&&jump&&step>transitionFloor?"be-jump":ok&&step<=transitionFloor&&change>STATE_CAP?"be-floor":"be-state",change);
                if(!ok){halvings=halvings(previousStateChange,previousStateStep,change,step);previousStateChange=change;previousStateStep=step;throw new StateChangeRejection("Backward-Euler state change "+change);}
                // HEAT_CONTROL_PLAN.md section 9: an air cooler holding an outlet temperature carries the air share that made its booked
                // heat; section 10: a fitted bypass's regulating valve the flow it booked.
                if(SolverDiagnostics.ENABLED){var valves=new HashMap<Long,String>();
                    for(int e=0;e<accepted.pipes().size()&&e<result.modes().size();e++)if(accepted.pipes().get(e).control() instanceof FlowControl.ControlValve)valves.put(accepted.pipes().get(e).id(),result.modes().get(e).name());
                    SolverDiagnostics.stepModes(valves);}
                accepted=implicit.readBack(replace(accepted,result),result);last=result;lastStep=step;elapsed+=step;tally.ended(true);acceptedCount++;consecutiveRejects=0;previousStateChange=0;
                if(result.modelled())rejectionReasons.merge(MODEL_STEP,1,Integer::sum);
                var flush=flushTraces(accepted,checkpoint);if(flush!=null)accepted=flush.graph();
                // What moves with no drive: gas up through the lines at rest, and as much liquid down.
                var risen=RisingGas.after(accepted,result.massFlows(),step,model,checkpoint);if(risen!=null){accepted=risen.graph();gasRose=true;}
                declared=settled;
                implicit.markBackwardEulerAccepted(accepted,result);
                carriedModes=result.modes();carriedFlows=result.massFlows();carriedKey=flowKey(accepted);carriedTransfers=result.pipeTransfers();carriedSeconds=step;
                // The cold-start graphs are read only while the structure is cold, and the step solver's last solve only
                // by a test of the Jacobian; a retained island keeps neither (review 8.7 (c) E2). The step solver keeps
                // its last pass's node bundles, retired (PassiveStepSolver.preparedPass; batch 2026-11-15-fluid-step-cost, S2).
                coldSeed=null;coldSeedFor=null;
                work+=result.pumpWorkJoule();boundaries.addAll(result.boundaries());pipeTransfers.add(result.pipeTransfers(),1);
                if(flush!=null)boundaries.addAll(flush.boundaries());
                if(risen!=null){pipeTransfers.add(risen.transfers(),1);boundaries.addAll(risen.boundaries());}
                var flows=result.massFlows();for(int i=0;i<transferred.length;i++)transferred[i]+=step*flows[i];
                double factor=change>0?Math.clamp(.9*Math.sqrt(STATE_CAP/change),.5,2):2;
                h=Math.min(Math.min(settings.maximumStep,Math.max(h,step)*factor),growth.cap(step));
                // Owner decision D42: an island the gauge reads at rest at this accepted step (NetworkReduction step 6 on its
                // end state and its flows) is no longer stepped. The rest of the interval is the identity: nothing moves, so
                // the step's transfers stand as booked and the interval's averages are what the steps moved.
                if(elapsed<duration&&NetworkReduction.atRest(accepted,model,flows,implicit.sliceRefused(accepted))) {
                    SolverDiagnostics.count(SolverDiagnostics.restStops);elapsed=duration;
                }
                // What the interval's end tells of the ports asked for is read while the last solve still stands.
                if(elapsed>=duration)implicit.answer(result,checkpoint);
                implicit.releaseLastSolve();
            }catch(SolidEventIntegrator.Transition transition) {
                // A rejection kind of its own. The step is not accepted, so no accepted step contains a
                // state past the transition, a deposition within its bound aside ({@link #settlesWithin});
                // the search is a plain halving onto the event, and it is separate from the other
                // rejections both in the substep counts and in the consecutive-rejection limit, which
                // answers for a step size the controller could not make work rather than for a physical
                // regime boundary.
                SolverDiagnostics.count(SolverDiagnostics.solidTransitionRejections);
                SolverDiagnostics.attempt(attempt,step,false,"transition",Double.NaN);tally.ended(false);
                if(transition.atStart||step<=transitionFloor||transitionRejects>=MAXIMUM_TRANSITION_REJECTIONS){declared=transition;break;}
                if(transitionRejects==0)beforeTransition=h;
                transitionRejects++;
                if(rejectionReasons.size()<8||rejectionReasons.containsKey(TRANSITION_REJECTION))rejectionReasons.merge(TRANSITION_REJECTION,1,Integer::sum);
                h=step*.5;
            }catch(SparseNewton.Nonconvergence|IllegalArgumentException|StateChangeRejection rejected) {
                lastRejection=String.valueOf(rejected.getMessage());tally.ended(false);
                if(!(rejected instanceof StateChangeRejection)){SolverDiagnostics.attempt(attempt,step,false,diagnosticReason(rejected),Double.NaN);growth.refused(step);}
                // A trial a phase hold refused - directly, or a Newton pass whose failing line search it stopped - is
                // counted under its own key (one per phase set; never folded into "Other"), so a checkpoint, a view and the
                // certificate's transition check all see it.
                var hold=SparseNewton.phaseHold(rejected);
                if(hold!=null){rejectionReasons.merge(hold.reasonKey(),1,Integer::sum);lastHold=hold;holdRejections++;}
                else count(rejectionReasons,String.valueOf(rejected.getMessage()).replaceAll("[-+]?[0-9]+(?:\\.[0-9]+)?(?:[Ee][-+]?[0-9]+)?","#"));
                lastWasHold=hold!=null;
                rejectedCount++;consecutiveRejects++;h=Math.scalb(step,-halvings);halvings=1;
                if(consecutiveRejects==1)beforeRejects=step;
                if(consecutiveRejects>=20||elapsed+h==elapsed) {
                    // Refinement exhausted: no step can be solved from this start. Once per start time the junction buffers
                    // settle at their crystal equilibrium (JunctionCrystals#settle; owner, 2026-11-30, amending D23 and D61) and
                    // the step loop starts again from the settled graph, at the size the refinement began at; a second
                    // exhaustion at the same start time holds as before.
                    var deposited=elapsed!=settledAt?JunctionCrystals.settle(accepted,model,checkpoint):null;
                    settledAt=elapsed;
                    if(deposited==null)throw new SparseNewton.Nonconvergence("Substep refinement exhausted: "+rejected.getMessage()+"; reasons="+rejectionReasons,null,phaseHoldCause(lastWasHold,lastHold,holdRejections,rejectedCount));
                    // The settled buffers' particle vectors (WP5v) are read from their own contents again; the refused sizes
                    // and the jump test's memory were of the unsettled state.
                    accepted=deposited;implicit.particles(NetworkReduction.particles(model,accepted));
                    SolverDiagnostics.count(SolverDiagnostics.junctionCrystalSettles);
                    consecutiveRejects=0;h=beforeRejects;growth=new GrowthHold();implicit.startsAnew();previousStateChange=0;
                }
            }
        }
        if(declared==null&&elapsed<duration)throw new SparseNewton.Nonconvergence("Interval substep limit; no partial interval may commit: advanced="+elapsed+" of "+duration+" s, accepted="+acceptedCount+", rejected="+rejectedCount+", reasons="+rejectionReasons+", last="+lastRejection,
                null,phaseHoldCause(lastWasHold,lastHold,holdRejections,rejectedCount));
        // A segment that ended on a declared transition hands the next one the estimate it held
        // before the search, not the micro-step the search finished on.
        nextStepEstimate=declared!=null&&transitionRejects>0?beforeTransition:h;
        if(last==null)return new Prefix(null,Objects.requireNonNull(declared,"A completed interval always has a last substep"));
        // An unbroken interval advanced exactly what was requested and normalizes by it; a prefix
        // normalizes by what it did advance, so the caller's advanced*averageMassFlows is still the
        // transported mass.
        double normalizer=declared==null?duration:elapsed;
        for(int i=0;i<transferred.length;i++)transferred[i]/=normalizer;
        return new Prefix(new Result(accepted,elapsed,transferred,acceptedCount,rejectedCount,work,boundaries,rejectionReasons,last.modes(),last.devicePressureChanges(),last.massFlows(),pipeTransfers.snapshot(),last.observations(),last.towers()),declared);
    }
    /**
     * How often a step of {@code step} seconds, refused for its state {@code change}, is halved: once, or, where the refusal before it was {@code before} at twice the
     * step ({@code beforeStep}), as often as the change needs to come under {@link #STATE_CAP} if it goes on falling as it did (batch 2026-12-25-amine-absorption). A 21 m3 drum
     * filled at 0.25 bar a second changes by 5 % in 0.24 s, and halving from 4 s asked six solves of a network of three hundred connections for the one that passed.
     */
    private static int halvings(double before,double beforeStep,double change,double step) {
        if(!(before>change)||step!=.5*beforeStep)return 1;
        double falls=before/change;int n=1;
        for(double next=change/falls;next>STATE_CAP&&n<30;next/=falls)n++;
        return n;
    }
    /**
     * Whether {@code found}, seen at the end of a step of {@code step} seconds, closes at that end without a search (owner
     * decision of 2026-11-03, form G): a deposition, and a step no longer than a particle takes to settle across the bore,
     * {@code D/v_s}, with {@code v_s} the settling speed behind the deposition velocity. A flow that falls below the
     * deposition velocity keeps its solids that long anyway, so locating the crossing closer is no physics. Filter and
     * viscosity events keep their search.
     */
    private boolean settlesWithin(PassiveNetwork graph,SolidEventIntegrator.Transition found,double step) {
        if(found.reason()!=com.wormzjl.icheme.science.fluid.transport.SolidMobility.Reason.DEPOSITION)return false;
        double settling=found.check.minimumVelocity()/model.solidSettings.suspensionMultiplier();
        return step*settling<=Math.sqrt(4*graph.pipes().get(found.edge).maximumArea()/Math.PI);
    }
    /**
     * The share of a node's total amount below which a component is flushed at an accepted step (owner decision
     * 2026-09-27, option T1 of the phase-ports review's "Island holds F1 and F2"). A component that cannot leave a node
     * through any phase the node still exchanges (nitrogen left in a water-full node: it does not dissolve in free
     * water) shrinks geometrically and never reaches zero; near 1e-303 mol the Jacobian's 1/x entries overflow and the
     * island holds. The threshold is far below every tolerance of the solver and below the last bit of the node's
     * total, so the flush changes no other number of the node. The rule covers what a node holds, fluid and solid: a solid
     * population decays the same way out of a fitting it washes through, and is flushed below the same share of the node's
     * mass, its fluid's and its solids' (owner, 2026-11-30, batch 2026-11-30-trace-floor; coking random seed 441's junctions
     * carried 1.5e-74 to 2.5e-28 kg).
     */
    static final double TRACE_FLUSH_FRACTION=1e-24;
    /** The graph after a flush and what the flush removed, as boundary transfers at the flushed nodes themselves. */
    private record Flush(PassiveNetwork graph,List<ConservativeTransport.BoundaryTransfer> boundaries) {}
    /**
     * Removes every component below {@link #TRACE_FLUSH_FRACTION} of its vessel's or junction's total amount, and every
     * solid population below that share of the node's mass (its fluid's and its solids', {@link PassiveNetwork#bufferMass}),
     * restates the node on the phases it has less what left ({@link #without(FluidThermodynamics,FluidThermodynamics.State,double[])};
     * the state's solids lose the same populations by key), and books exactly what it removed: a boundary transfer at the node's own id, signed
     * like a port's (the removed moles negative, the removed solids leaving the node), with no energy (no stream carries
     * potential energy, owner decision D37); the inventory keeps its energy field, as the removed share is under its last bit. The interval's ledger therefore closes by construction and a checkpoint sees the flush as any
     * other boundary transfer; a certificate is not issued on an interval that contains one, since a one-time removal
     * is not a rate. Returns null when nothing was flushed.
     */
    private Flush flushTraces(PassiveNetwork graph,Runnable checkpoint) {
        List<PassiveNetwork.Reservoir> nodes=null;List<ConservativeTransport.BoundaryTransfer> booked=null;
        for(int i=0;i<graph.reservoirs().size();i++) {
            var node=graph.reservoirs().get(i);if(node.fixed())continue;
            var held=node.inventory().moles();double total=0;for(double amount:held)total+=amount;
            double[] kept=null;
            for(int c=0;c<held.length;c++)if(held[c]>0&&held[c]<TRACE_FLUSH_FRACTION*total){if(kept==null)kept=held.clone();kept[c]=0;}
            var solids=node.inventory().solids();List<com.wormzjl.icheme.science.fluid.state.SolidInventory.Population> gone=null;
            if(!solids.empty()) {
                double mass=PassiveNetwork.bufferMass(node,model);
                for(var population:solids.populations())if(population.massKg()>0&&population.massKg()<TRACE_FLUSH_FRACTION*mass){if(gone==null)gone=new ArrayList<>();gone.add(population);}
            }
            if(kept==null&&gone==null)continue;
            checkpoint.run();
            var removed=new double[held.length];
            if(kept!=null)for(int c=0;c<held.length;c++)removed[c]=kept[c]-held[c];
            var removedSolids=gone==null?com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY:new com.wormzjl.icheme.science.fluid.state.SolidInventory(gone);
            var keptSolids=gone==null?solids:without(solids,removedSolids);
            var old=node.state();var stateSolids=gone==null?old.solids():without(old.solids(),removedSolids);
            FluidThermodynamics.State state;
            if(kept!=null){state=without(model,old,kept);if(!stateSolids.empty())state=state.withSolids(stateSolids);}
            else state=old.withSolids(stateSolids);
            if(nodes==null){nodes=new ArrayList<>(graph.reservoirs());booked=new ArrayList<>();}
            nodes.set(i,new PassiveNetwork.Reservoir(node.id(),node.elevation(),state,node.kind(),
                    node.inventory().with(kept==null?held:kept,node.inventory().internalEnergy(),keptSolids)));
            booked.add(new ConservativeTransport.BoundaryTransfer(node.id(),removed,0,removedSolids,removedSolids.empty()?0:-1,ConservativeTransport.BoundaryTransfer.Kind.FLUSH));
            SolverDiagnostics.count(SolverDiagnostics.traceFlushes);
        }
        return nodes==null?null:new Flush(new PassiveNetwork(nodes,graph.pipes(),graph.scheduledTransfers()),booked);
    }
    /**
     * {@code state} without the compounds {@code kept} holds none of, each phase's other amounts as they are: a removal under the
     * last bit changes no split, and a phase that held nothing else goes with them. Never a flash: at a pure fluid's boiling
     * point its temperature and pressure state no split, and wet steam came back all steam on a stock still wet (fault 19 of
     * batch 2026-12-23-test-world-hydroprocessing). A compound the state holds more than a trace of stays: the gas that passes a fitting whose
     * liquid stands is not what that holds ({@link PhaseActiveSet#full}).
     */
    static FluidThermodynamics.State without(FluidThermodynamics model,FluidThermodynamics.State state,double[] kept) {
        var vapour=state.vaporAmounts();var liquid=state.liquidAmounts();var aqueous=state.aqueousAmounts();var total=state.totals();double passes=PhaseActiveSet.APART*com.wormzjl.icheme.science.fluid.solver.PhaseLayout.sum(total);
        for(int c=0;c<kept.length;c++)if(kept[c]==0&&!(total[c]>passes)){vapour[c]=0;liquid[c]=0;aqueous[c]=0;}
        return model.state(state.temperature(),state.pressure(),vapour,liquid,aqueous);
    }
    /** {@code stock} without the populations of {@code flushed}, by key. */
    private static com.wormzjl.icheme.science.fluid.state.SolidInventory without(com.wormzjl.icheme.science.fluid.state.SolidInventory stock,com.wormzjl.icheme.science.fluid.state.SolidInventory flushed) {
        var left=new ArrayList<com.wormzjl.icheme.science.fluid.state.SolidInventory.Population>();
        for(var population:stock.populations())if(flushed.mass(population.key())==0)left.add(population);
        return left.size()==stock.populations().size()?stock:new com.wormzjl.icheme.science.fluid.state.SolidInventory(left);
    }
    private static void count(Map<String,Integer> reasons,String reason) {
        if(reasons.size()<8||reasons.containsKey(reason))reasons.merge(reason,1,Integer::sum);else reasons.merge("Other",1,Integer::sum);
    }
    /**
     * The phase hold an interval that could not commit failed on, or null: its last rejection was a phase hold, or phase
     * holds were the dominant reason (more than half of the interval's rejections). An interval that only met one on
     * the way, and failed for another reason, is a numerical failure.
     */
    static com.wormzjl.icheme.science.fluid.thermo.ThermoHold phaseHoldCause(boolean lastWasHold,
            com.wormzjl.icheme.science.fluid.thermo.ThermoHold lastHold,int holdRejections,int rejected) {
        return lastWasHold||2*holdRejections>rejected?lastHold:null;
    }
    /** The diagnostic reason of an attempt that threw ("newton|message" with numbers masked). */
    private static String diagnosticReason(RuntimeException rejected) {
        String message=String.valueOf(rejected.getMessage()).replaceAll("[-+]?[0-9]+(?:\\.[0-9]+)?(?:[Ee][-+]?[0-9]+)?","#");
        if(message.length()>90)message=message.substring(0,90);
        return (rejected instanceof SparseNewton.Nonconvergence?"newton":"other")+"|"+message;
    }
    /** The cold-start graph with its junction states replaced by one rate solve's, and the graph it was built for. */
    private PassiveNetwork coldSeed,coldSeedFor;
    /**
     * The cold-start graph (owner decision of 2026-10-19, the junction seeding plan's fallback): the junctions' states
     * replaced by one rate solve's of the port graph, a rate solve that starts from the island's balance
     * ({@code PassiveStepSolver.balanceStart}); the step then starts from the rate solve's converged point, its flows carried
     * ({@code PassiveStepSolver.carriedPoint}). The graph unchanged if it has no junction or the rate solve fails: the step
     * then starts from the balance itself. Measured on the balance alone (t44b): a new structure's first steps cost 4 to 10
     * Newton iterations where the converged rate point costs 1, and on a multistable island the start picked the branch
     * (cold fuzz seed 197 never certified STEADY).
     */
    PassiveNetwork coldRateSeed(PassiveNetwork graph,Runnable checkpoint) {
        if(graph.pipes().isEmpty()||graph.reservoirs().stream().noneMatch(PassiveNetwork.Reservoir::junction))return graph;
        var rate=implicit.portRate(graph,checkpoint);
        if(rate==null)return graph;
        var nodes=new ArrayList<PassiveNetwork.Reservoir>();
        for(int i=0;i<graph.reservoirs().size();i++){var node=graph.reservoirs().get(i);
            if(!node.junction()){nodes.add(node);continue;}
            // The rate solve's fluid state; the junction's own solids ride it, their moments scaled with the fluid mass (the rate
            // solve transported a second of slurry into the junction, which the step's inventory never received).
            var old=node.state();var rs=rate.states().get(i);var m=old.solidMoments();
            double oldFluid=old.mass()-m.mass(),ratio=oldFluid>0?(rs.mass()-rs.solidMoments().mass())/oldFluid:1;
            var written=rs.withSolidState(old.solids(),new com.wormzjl.icheme.science.fluid.state.SolidInventory.Moments(m.mass()*ratio,m.volume()*ratio,m.heatCapacity()*ratio));
            nodes.add(new PassiveNetwork.Reservoir(node.id(),node.elevation(),written,node.kind(),node.inventory()));}
        return new PassiveNetwork(nodes,graph.pipes(),graph.scheduledTransfers());
    }
    /**
     * The start of an island job ({@code graph}, the island's committed state) given the island's committed interval
     * ({@code committed}; null for an island with none). Afterwards this solver holds exactly what a fresh solver derives
     * from the committed interval: when the job's island is the committed interval's (the same pipe identities and node
     * ids), its endpoint (modes, heads and flows) is carried into the job as every accepted step's endpoint is carried
     * into the next step ({@link PassiveStepSolver#replayStart}, {@link #carriedFlows}); otherwise nothing is carried, and
     * the cold-start seed graphs are dropped. Committed state only, because a certified island is woken with a fresh
     * solver and a replay must reproduce the island that solved every interval bit for bit: a Newton workspace carried
     * across a job boundary opened the next job's first solve on an older factorization, and through the controller's
     * step growth the last-digit difference reached the committed inventories (decision D8). The endpoint is carried
     * because flows are continuous in time: started from the static per-connection estimate instead, a riser at rest
     * restarted at its velocity cap and the Newton walked it back by halving until it ran out of iterations.
     */
    public void replayStart(PassiveNetwork graph,Result committed) {
        graph=PassiveNetwork.sizeJunctionHoldups(graph,model);
        coldSeed=null;coldSeedFor=null;
        boolean continued=committed!=null&&PassiveStepSolver.sameLines(graph,committed.graph())
                &&committed.endpointModes().size()==graph.pipes().size()&&committed.endpointFlows().length==graph.pipes().size();
        implicit.replayStart(graph,continued?committed:null);
        // The start-of-step guard and the inlet check's hysteresis (decision D6) read the committed endpoint.
        carriedModes=continued?committed.endpointModes():null;carriedFlows=continued?committed.endpointFlows():null;carriedKey=continued?flowKey(committed.graph()):List.of();
        carriedTransfers=continued?committed.pipeTransfers():null;carriedSeconds=continued?committed.advancedSeconds():0;
        inletModes=continued?committed.endpointModes():null;
        inletKey=continued?pipeIds(graph):List.of();
    }
    /** Ends an island job: this solver keeps nothing of the job's graph and command ({@link PassiveStepSolver#rest}). */
    public void rest(){coldSeed=null;coldSeedFor=null;implicit.rest();}
    /** The accepted modes and flows of the last accepted step, carried across intervals for the first step's guard;
     * used only while no connection's identity or closure changed ({@link #flowKey}). */
    private List<FlowControl.Mode> carriedModes;
    private double[] carriedFlows;
    private List<Long> carriedKey=List.of();
    /** What moved through each connection over the last accepted step, or over the committed interval at a job's start,
     * and its seconds: the rate a gas blanketing valve's pad reads its vessel's liquid at ({@link GasBlanket#plan}). */
    private List<PipeTransfer> carriedTransfers;
    /** Whether gas rose through a line at rest in this interval ({@link RisingGas}): it was then no rest interval. */
    private boolean gasRose;
    private double carriedSeconds;
    private static List<Long> flowKey(PassiveNetwork graph) {
        var key=new ArrayList<Long>();for(var pipe:graph.pipes()){key.add(pipe.id());key.add((long)pipe.blockedDirections());key.add((long)pipe.forbiddenDirections());}
        return key;
    }
    /** The flows the last accepted step left, where {@code graph} keeps their structure; null otherwise. The island's own flows
     * at an interval's start: this solver's first guard reads them, and the solid event integrator's still pipes where its
     * rate solve fails. */
    double[] carriedFlows(PassiveNetwork graph) {
        return carriedFlows!=null&&carriedModes!=null&&carriedKey.equals(flowKey(graph))?carriedFlows:null;
    }
    /** Reference density for a vessel's mass change, kg/m3 (owner decision 2026-09-27: liquid hydrocarbon service). A
     * vessel's mass change is measured against at least the mass it holds liquid-full at this density, so a nearly
     * empty vessel with a through-flow cannot lock the step controller (hold F7). The pressure check and the cap are
     * unchanged. */
    static final double STATE_MASS_REFERENCE_DENSITY=900;
    /** The largest relative pressure or mass change of a vessel (a RESERVOIR node); the mass change is relative to the
     * larger of the vessel's mass and {@link #STATE_MASS_REFERENCE_DENSITY} times its volume: the state's while the wall
     * carries it, the capacity while it is slack or empty (decision D54: a slack bag's own volume is its contents', which
     * would make a nearly empty bag with a through-flow the step controller's lock again). An empty vessel holds no mass,
     * before the step and after it: its mass is its inventory's, never its state's, which is the ambient's (a 1 m3 state,
     * 1.1454 kg of nitrogen; batch 2026-11-27-port-lines-and-desalter-unit, FILL-0: read as the vessel's mass it made
     * 1.1454/(900 V) the change of every vessel that stays empty, whatever the step, above the cap under 0.0255 m3). */
    private static double stateChange(PassiveNetwork before,List<FluidThermodynamics.State> after,List<PassiveNetwork.Inventory> inventories) {
        double change=0;
        for(int i=0;i<after.size();i++) {
            var node=before.reservoirs().get(i);if(node.kind()!=PassiveNetwork.NodeKind.RESERVOIR)continue;
            var a=node.state();var b=after.get(i);double capacity=node.inventory().volume();
            double mass=node.empty()?0:a.mass(),volume=!node.empty()&&PhaseLayout.taut(a,node.inventory().wallCapacity())?a.volume():capacity;
            change=Math.max(change,Math.abs(b.pressure()-a.pressure())/Math.max(100,a.pressure()));
            double afterMass=holdsNothing(inventories.get(i))?0:b.mass();
            change=Math.max(change,Math.abs(afterMass-mass)/Math.max(1e-12,Math.max(mass,STATE_MASS_REFERENCE_DENSITY*volume)));
        }
        return change;
    }
    /** Whether {@code inventory} holds nothing: no amounts and no solids ({@link PassiveNetwork.Reservoir#empty}'s test on its inventory). */
    private static boolean holdsNothing(PassiveNetwork.Inventory inventory){return inventory.solids().empty()&&inventory.holdsNoAmounts();}
    /** The cake each filter edge of this graph carries right now, for the start-of-step guard. */
    private static Map<Long,InlineFilter> liveFilters(PassiveNetwork graph) {
        Map<Long,InlineFilter> filters=null;
        for(var pipe:graph.pipes())if(pipe.filter()!=null){if(filters==null)filters=new HashMap<>();filters.put(pipe.id(),pipe.filter());}
        return filters==null?Map.of():filters;
    }
    public static PassiveNetwork replace(PassiveNetwork graph,PassiveStepSolver.Result result) {
        var states=result.states();
        if(states.size()!=graph.reservoirs().size())throw new IllegalArgumentException("State count mismatch");
        var reservoirs=new ArrayList<PassiveNetwork.Reservoir>();
        for(int i=0;i<states.size();i++){var old=graph.reservoirs().get(i);reservoirs.add(new PassiveNetwork.Reservoir(old.id(),old.elevation(),states.get(i),old.kind(),result.inventories().get(i)));}
        return new PassiveNetwork(reservoirs,graph.pipes().stream().map(p->result.filters().containsKey(p.id())?p.withFilter(result.filters().get(p.id())):p).toList(),graph.scheduledTransfers());
    }
    /**
     * A check the interval solver runs on every step it takes: {@link #checkRate} on the state a step starts from,
     * {@link #checkFilters} on the step's converged end. It throws to refuse the step: a
     * {@link SolidEventIntegrator.Transition} to declare a solid transport event (the interval solver then searches the
     * step onto it).
     */
    @FunctionalInterface public interface StageGuard {
        StageGuard NONE=(states,modes)->{};
        void check(List<FluidThermodynamics.State> states,List<FlowControl.Mode> modes);
        default void checkFlow(List<FluidThermodynamics.State> states,List<FlowControl.Mode> modes,double[] flows){check(states,modes);}
        default void checkFilters(Map<Long,InlineFilter> filters,List<FluidThermodynamics.State> states,List<FlowControl.Mode> modes,double[] flows){checkFlow(states,modes,flows);}
        /**
         * The state at the start of a step - the previous accepted step's end, the end carried from the last interval, or
         * one rate solve of the port graph when nothing is carried - together with the live cake of the graph being stepped.
         * A transition seen here is at the step's own t0 and is therefore already exactly located: the interval solver
         * declares it at the current elapsed time instead of refining the step towards it.
         */
        default void checkRate(Map<Long,InlineFilter> filters,List<FluidThermodynamics.State> states,List<FlowControl.Mode> modes,double[] flows){checkFlow(states,modes,flows);}
    }
}
