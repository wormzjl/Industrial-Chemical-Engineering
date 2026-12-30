package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.SolverOwnership;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.linalg.SparseLuSolver;
import com.wormzjl.icheme.science.fluid.solver.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.thermo.NumericalBox;
import java.util.*;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import org.jetbrains.annotations.Nullable;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.transport.SlurryTransport;

/** One simultaneous backward-Euler step with a fixed phase regime; no nested TP/UV/PH flash. */
public final class PassiveStepSolver {
    /**
     * Standard gravity, m/s2: the static heads (a connection's column, a vessel's level head) and a solid's settling
     * ({@code SlurryTransport}). No stream or ledger carries potential energy (owner decision D37, simplification S1).
     */
    public static final double GRAVITY=9.80665;
    /**
     * How far below its own difference floor a solid moment unknown stops bounding the Newton step length (the floors are
     * {@code max(1e-6, encoded value)}). Swept at 0, 1e-6, 1e-3 and 1 on the ten- and thirty-reservoir water chains: every
     * nonzero value gives the same accepted and rejected counts, 0 fails the thirty-reservoir chain; the smallest kept.
     */
    static final double SOLID_CLAMP_FRACTION=1e-6;
    /**
     * How far below its stated capacity the saturated filter inlet aims: the committed cake is reconstructed by another
     * summation than the loading row solves, so a law aimed exactly at capacity lands one ULP over it on either side;
     * aiming a hair under makes the landing one-sided, and {@link SolidEventIntegrator} treats a cake this close as full.
     */
    static final double FILTER_CAPACITY_MARGIN=1e-12;
    /**
     * The inline filter's cake law, the one statement of it (S-08): the cake's resistance at {@code loading} (its retained
     * share of capacity) in a carrier of {@code viscosity} (Pa s), the clean resistance scaled from water's 1 mPa s and by
     * 1 + 99 L^2. Its readers finish it on their own operands: per density, the slope at zero flow (the balance's
     * {@link BalanceStart.BalanceNet#prepare}, {@link NetworkReduction#resolutionFlow}); per kilogram of the drawn stream's fluid volume
     * times the law's flow, the row's loss ({@link StepEquations#edgeRows}).
     */
    static double cakeResistance(InlineFilter filter,double viscosity,double loading){return filter.cleanResistance()*(viscosity/.001)*(1+99*loading*loading);}
    /**
     * The share of a row's gap a chord step may leave before it is not worth taking ({@link StepEquations#linearisationHolds}):
     * a reused Jacobian stating slope s where the row's own is t leaves |1 - t/s| of the gap; past one half either way the
     * chord step does no better than the halving a fresh step makes.
     */
    static final double CHORD_CONTRACTION=.5;
    /** Whether a chord step still closes at least half of a row's gap where the Jacobian states the slope {@code stated} and
     * the row's own is {@code own} ({@link #CHORD_CONTRACTION}). */
    static boolean chordHolds(double stated,double own){return Math.abs(1-own/stated)<=CHORD_CONTRACTION;}
    /**
     * The holdup of a junction, in seconds of its largest connection's velocity-cap flow: its buffer holds
     * {@code m_J = HOLDUP_TAU * max over its connections of rho_seed * minimumArea * velocityLimit(seed)}, minted from its
     * seed when first solved ({@link PassiveNetwork#sizeJunctionHoldups}). Without a buffer a junction mixes by a ratio
     * closure that is singular at zero through-flow; with one its mixing and enthalpy rows are the backward-Euler vessel
     * rows {@code (m_J/dt + Q) w = (m_J/dt) w_old + sum q w_e}, regular at Q = 0. A lighter fluid fills the same volume with less:
     * what is displaced goes on with the flow ({@link PhaseActiveSet#full}). The buffer is the row's state, not
     * inventory (owner decision D46): nothing is booked at a mint, and the ledger reports the buffers' change as its own
     * term ({@link StepObservations#checkConservation}). A numerical regularisation sized to the flow: its mixing lag at full flow is tau.
     */
    static final double HOLDUP_TAU=.05;
    /**
     * {@link #HOLDUP_TAU} under the time factor (batch 2026-11-11-minecraft-time-delta, W2; owner "Holdup only"): a time
     * constant of the numerics, so a step carries the same number of buffers through a junction at any factor (5 s over 0.05 s
     * at 1, 360 s over 3.6 s at 72) and its mixing lag stays 1 % of a slice. Exactly {@link #HOLDUP_TAU} at factor 1.
     */
    static double holdupTau(com.wormzjl.icheme.science.fluid.SimulationTime time){return HOLDUP_TAU*time.factor();}
    /** The Newton's relative tolerance on its scaled rows (a taut vessel's weighted by the pressure they imply,
     * {@link StepEquations#rowWeights}); the solid
     * events read a flow within it of the island's largest as roundoff ({@code SolidEventIntegrator.still}). */
    static final double NEWTON_TOLERANCE=1e-9;
    /**
     * The movers (pipe ids) refused for the slice in progress ({@link FlowControl.Mode#INLET_WRONG_PHASE}, decision D6),
     * set by the interval solver at each slice start ({@link #refuseInlets}) and read by every solve until the next;
     * null for a step solver no interval drives, which decides at each solve ({@link #refusedInlets}).
     */
    private Set<Long> sliceRefusals;
    /** The movers (pipe ids) refused for the slice that starts now; see {@link PassiveIntervalSolver} and {@link InletPhase}. */
    void refuseInlets(Set<Long> pipeIds){sliceRefusals=Set.copyOf(pipeIds);}
    /** The movers refused for the slice in progress ({@link #refuseInlets}), one flag per connection of {@code graph}; null
     * when no interval solver set them. */
    boolean[] sliceRefused(PassiveNetwork graph) {
        if(sliceRefusals==null)return null;
        boolean[] refused=new boolean[graph.pipes().size()];
        for(int i=0;i<refused.length;i++)refused[i]=graph.pipes().get(i).control() instanceof FlowControl.Mover&&sliceRefusals.contains(graph.pipes().get(i).id());
        return refused;
    }
    /**
     * Which connections of {@code graph} this solve holds in {@link FlowControl.Mode#INLET_WRONG_PHASE}: the slice's
     * refusals when an interval solver set them ({@link #refuseInlets}, decided once per slice on the committed state so
     * every step and replay of the slice agrees); otherwise {@link InletPhase#decide} on this solve's input states.
     */
    private boolean[] refusedInlets(PassiveNetwork graph,boolean carryModes,double dt) {
        boolean[] refused=new boolean[graph.pipes().size()];
        if(sliceRefusals!=null) {
            for(int i=0;i<refused.length;i++)refused[i]=graph.pipes().get(i).control() instanceof FlowControl.Mover&&sliceRefusals.contains(graph.pipes().get(i).id());
            return refused;
        }
        if(graph.pipes().stream().noneMatch(pipe->pipe.control() instanceof FlowControl.Mover))return refused;
        return InletPhase.decide(model,graph,carryModes?carry.modes():null,rateOnly?0:dt);
    }
    /** Connections the next step solve may not close at its start; set by {@link #reopenNext}, consumed by that solve. */
    private Set<PassiveNetwork.Pipe.Identity> keepOpen=Set.of();
    /** Exempts these connections from the start-of-solve closures ({@link OneWayClosures#closeDeadHeads}, {@link OneWayClosures#closeIllegalStarts})
     * of the next step solve only; the pass loop may still close them on a converged point. */
    void reopenNext(Set<PassiveNetwork.Pipe.Identity> identities){keepOpen=Set.copyOf(identities);}
    /** Each blanketed vessel's forecast condensed inflow over the step solves that follow, m3/s by vessel identity ({@link
     * GasBlanket#inflows}), what its vent reads ({@link GasBlanket#releases}); set by the interval solver's per-step plan. */
    Map<Long,Double> blanketInflows=Map.of();
    void blanketInflows(Map<Long,Double> rates){blanketInflows=Map.copyOf(rates);}
    /** The driving pressure (Pa) a closed run's end states must exceed in an allowed direction to be reopened. */
    static double reopenBand(double pa,double pb){return Math.max(1,1e-6*Math.max(Math.abs(pa),Math.abs(pb)));}
    /** The closed runs a converged step's own end states would reopen ({@link OneWayClosures#reopenable}), for the interval solver. */
    Set<PassiveNetwork.Pipe.Identity> reopenable(PassiveNetwork graph,Result result){return closures.reopenable(graph,result);}
    private final FluidThermodynamics model;
    private final SolverOwnership ownership;
    /** Each heat-exchanging connection's curve per end ({@link #sideCurve}), kept while its law's span and films, its
     * end ({@link PortEnd}) and the donor's state are the ones it was built for: the start balance, the seeds and every pass and retry of a
     * step read one curve, and a slice input (a fired coil's firing share, a wall side's bypass) does not resample it
     * (batch 2026-10-27-heat-exchanger-design). A fired coil's also keeps its set enthalpy's parabola in the outlet's
     * pressure about {@code pressure}, {@code setSlope} (J/kg per Pa) and {@code setCurvature} (J/kg per Pa²); 0 and 0 for
     * every other law ({@link #setLine}, batch 2026-11-23-drum-island-hold, P2). A law with a set point ({@link HeatLaw#setPoint})
     * keeps it for its {@code target} (K, NaN for none), and where the stream's curves hold a plateau about it its {@code ramp}
     * instead ({@link #setRamp}, HEAT_CONTROL_PLAN.md section 9), null elsewhere. */
    private record SideCurve(double coldest,double hottest,HeatCurve.Films films,PortEnd drawn,FluidThermodynamics.State start,double pressure,HeatCurve curve,double[] particles,double setSlope,double setCurvature,
                             double target,@Nullable SetPointRamp ramp,long interval) {
        SideCurve in(long value){return new SideCurve(coldest,hottest,films,drawn,start,pressure,curve,particles,setSlope,setCurvature,target,ramp,value);}
    }
    /** A set point's line along the outlet's pressure ({@link #setParabola}): P2's parabola, or the plateau's ramp. */
    private record SetLine(double slope,double curvature,@Nullable SetPointRamp ramp) {static final SetLine NONE=new SetLine(0,0,null);}
    /**
     * The relative span of a fired coil's set-enthalpy parabola about the pressure its curve is sampled at (P2): the set
     * enthalpy is sampled again at {@code P0 (1 ± CURVE_SPAN)}. On the review plant's crude at 262 kPa the parabola through
     * P0 and P0 ± 50 kPa misses the set temperature by at most 0.05 K over ± 100 kPa (run 52 of batch 2026-11-23-drum-island-hold).
     */
    static final double CURVE_SPAN=.2;
    private final Map<Long,SideCurve[]> sideCurves=new HashMap<>();
    /**
     * The heat curves this solver has sampled ({@link #sideCurve}), and of them those sampled while a pass's residual or
     * Jacobian was evaluated, which is none: a missing curve is sampled between two evaluations ({@link StepEquations#sideHeat};
     * finding D-02, batch 2026-11-13-codebase-review). A test's counters.
     */
    private long heatCurveSamples,heatCurvesInResidual;boolean inResidual;
    long heatCurveSamples(){return heatCurveSamples;}
    long heatCurvesInResidual(){return heatCurvesInResidual;}
    /**
     * The donor states this solve samples its curves on in place of the step's start states, per connection id and end: a heat
     * side takes the stream that leaves in the step, and where that stream's composition moves within the step the start's
     * curve reads its enthalpy at another temperature ({@link #resampledDonors}; fault 11 of batch
     * 2026-12-23-test-world-hydroprocessing: water giving way to hydrogen at 39 °C was read at 63 °C, and an air cooler in
     * 25 °C air sent it out at 7 °C). Empty outside a solve and wherever the compositions stand.
     */
    private final Map<Long,FluidThermodynamics.State[]> movedDonors=new HashMap<>();
    /**
     * How many passes in a row may fail in a step that goes on from an accepted one before it is refused: a shorter step starts closer to its
     * end. The captured steps of batch 2026-12-23-test-world-hydroprocessing that converged had at most 5; those that did not went on for up to 18.
     * The first {@link #SHORT_TRIALS} sizes of an interval have {@link #SHORT_FAILURES}: its first size is a guess, and after an outage, where
     * U-400's flows turn within the step, nine tenths of the solve went into sizes that were refused in the end. A step refused at all of them
     * has the full count again.
     */
    private static final int FAILURES=6,SHORT_FAILURES=3,SHORT_TRIALS=5;
    private int failuresAllowed=FAILURES;
    /** {@code inARow} sizes were refused since the last accepted step, or since the interval's start ({@code opening}). */
    void refusals(boolean opening,int inARow){failuresAllowed=failuresAllowed(opening,inARow);}
    /** How many passes in a row may fail in the next step. */
    static int failuresAllowed(boolean opening,int inARow){return opening&&inARow<SHORT_TRIALS?SHORT_FAILURES:FAILURES;}
    /** How many samples of one solve's curves on its own end states it may take before the step is refused. */
    private static final int DONOR_SAMPLES=3;
    /** The mass share a donor's composition may move, and the temperature (K) its curve may be off by it, without a new sample. */
    private static final double DONOR_SHARE=1e-4,DONOR_KELVIN=.1;
    /** The mass share a donor's composition, and the share of itself its pressure, may move within one interval while its curve stands
     * ({@link #standsFor}): each some 0.01 K of the curve. */
    private static final double CURVE_MOVE=1e-5,CURVE_PRESSURE=1e-4;
    /** The interval at work, counted ({@link #startInterval}). */
    private long interval;
    /** An interval begins: a curve sampled in an earlier one serves only the state it was sampled at ({@link #standsFor}). */
    void startInterval(){interval++;phasesRefused.clear();startsAnew();answers=Map.of();}
    /** The ports of this interval asked how their line answers ({@link PortPlan#asked}), and what the interval's last step told of them. */
    private Set<Long> asked=Set.of();
    private Map<Long,PortAnswer> answers=Map.of();
    void ask(Map<Long,PortPlan> plans) {
        Set<Long> ports=null;
        for(var plan:plans.values())if(plan.asked()){if(ports==null)ports=new HashSet<>();ports.add(plan.node());}
        asked=ports==null?Set.of():ports;
    }
    /** Reads {@link #answers} off the last solve, whose accepted {@code result} ends the interval. */
    void answer(Result result,Runnable checkpoint) {
        if(asked.isEmpty()||lastSolve==null)return;
        var equations=lastSolve.equations();var graph=equations.graph;var found=new HashMap<Long,PortAnswer>();
        double[] flows=result.massFlows(),heads=result.devicePressureChanges();
        for(int e=0;e<graph.pipes().size();e++) {
            var pipe=graph.pipes().get(e);if(!(pipe.control() instanceof FlowControl.Valve))continue;
            for(int end=0;end<2;end++) {
                long port=graph.reservoirs().get(end==0?pipe.first():pipe.second()).id();
                if(asked.contains(port))found.put(port,equations.answer(e,end,lastSolve.variables(),result.modes().get(e),flows[e],heads[e],new SparseNewton.Settings(SparseNewton.ITERATIONS,NEWTON_TOLERANCE,1e-6,24),checkpoint,lastSolve.workspace()));
            }
        }
        answers=Map.copyOf(found);
    }
    /** By port id; empty where the interval solved no step: nothing moved, and what was last told stands. */
    Map<Long,PortAnswer> answers(){return answers;}
    /** The step loop starts again from another state of the same time ({@link JunctionCrystals#settle}): what a second start failed at was of the state before. */
    void startsAnew(){shutFailed=Double.POSITIVE_INFINITY;}
    /** The nodes in which this interval refused a phase its pass's check had proposed: the next step asks what such a fitting holds, however
     * little its mixture has moved ({@link StartSeeds#near}). One that stood on its phase line was refused the same phase in every step. */
    private final Set<Long> phasesRefused=new HashSet<>();
    boolean phaseRefused(long node){return phasesRefused.contains(node);}
    private long donorSamples;
    long donorSamples(){return donorSamples;}
    /**
     * The heat curves this solver's slice plans ({@link #couple}: each coupled side's own and other stream, a paired trim's
     * feed, other and mixer curves, a kettle's tube stream) have asked for where the stream draws something, and of them those
     * sampled; the rest each took the curve an earlier request of the same {@link #couple} call got for the same inputs
     * ({@link #coupledCurve}). A test's counters.
     */
    private long coupledCurveCalls,coupledCurveSamples;
    public long coupledCurveCalls(){return coupledCurveCalls;}
    public long coupledCurveSamples(){return coupledCurveSamples;}
    private final Map<WorkspaceKey,SparseNewton.Workspace> workspaces=new LinkedHashMap<>();
    private final Map<WorkspaceKey,SparseNewton.Workspace> structures=new LinkedHashMap<>();
    /** How many structures' workspaces this solver keeps, at most four: a test's reading. */
    int keptStructures(){return structures.size();}
    /**
     * The point a solve carries to the next (S-04, batch 2026-11-13-codebase-review), set in one statement wherever a pass
     * hands its point on. {@code pipes} and {@code nodeIds}: the structure it was solved on. {@code flows} and {@code heads}:
     * its transported flows and device heads. {@code lawFlows}: the law flows ({@link #saturated}: the edge unknowns) of the
     * point {@code flows} are the transported flows of; a step's Newton starts from them; at a job start the committed
     * endpoint's transported flows stand in for them. {@code inputStates}: the input states {@code flows} were recorded at
     * (a rate-only solve warm-starts only from flows recorded at value-identical input states; see {@link StartSeeds#startPoint}).
     * {@code outputStates} and {@code rateOnly}: the last converged solve's states, and whether it was a rate solve (a rate
     * solve's point starts a step only where it was written back into the step's graph,
     * {@code PassiveIntervalSolver.coldRateSeed}; see {@link #carriedPoint}). {@code modes}: the device active set the last
     * pass of the last solve on this graph settled on; a mover on its suction limit, or closed where its rise at no flow
     * loses to the demand, is a property of the island's state, not of one step, so the next solve opens there; valid only
     * while {@code pipes} and {@code nodeIds} still describe this graph. The arrays and lists are held as the pass handed
     * them: {@code flows}, {@code heads} and {@code modes} are the pass's copies, the others its own references.
     * {@code standIn}: {@code lawFlows} are the job start's stand-in ({@link #replayStart}: the committed transported flows), which
     * the step's start takes through the cap's inverse ({@link #unsaturated}, {@code StepEquations.buildInitial}) on
     * {@code inputStates}, the job's start graph's states; false for the law flows of a pass's own point.
     * {@code taken}: the nodes whose placeholder the point's solve took ({@code StartSeeds.taken}, (z4) of batch
     * 2026-11-26-liquid-high-point), null where it took none: its point stands on what those junctions took, which exists
     * only where the step is accepted ({@link #carriedPoint}).
     */
    record CarriedPoint(List<PassiveNetwork.Pipe.Identity> pipes,long[] nodeIds,List<FluidThermodynamics.State> inputStates,
                                List<FluidThermodynamics.State> outputStates,boolean rateOnly,double[] flows,double[] lawFlows,double[] heads,
                                List<FlowControl.Mode> modes,boolean standIn,boolean[] taken) {
        /** A pass's own point: its law flows are its edge unknowns. */
        CarriedPoint(List<PassiveNetwork.Pipe.Identity> pipes,long[] nodeIds,List<FluidThermodynamics.State> inputStates,List<FluidThermodynamics.State> outputStates,
                     boolean rateOnly,double[] flows,double[] lawFlows,double[] heads,List<FlowControl.Mode> modes){this(pipes,nodeIds,inputStates,outputStates,rateOnly,flows,lawFlows,heads,modes,false,null);}
        /** A pass's own point, found after the solve took the placeholders {@code taken} (null for none). */
        CarriedPoint(List<PassiveNetwork.Pipe.Identity> pipes,long[] nodeIds,List<FluidThermodynamics.State> inputStates,List<FluidThermodynamics.State> outputStates,
                     boolean rateOnly,double[] flows,double[] lawFlows,double[] heads,List<FlowControl.Mode> modes,boolean[] taken){this(pipes,nodeIds,inputStates,outputStates,rateOnly,flows,lawFlows,heads,modes,false,taken);}
        /** No carried point: a fresh solver's, and a job start's without a committed interval. */
        static CarriedPoint none(){return new CarriedPoint(List.of(),new long[0],List.of(),List.of(),false,new double[0],new double[0],new double[0],List.of());}
        /** This point without its structure, flows and heads (a solve that starts from the balance); its states, rate flag and modes kept. */
        CarriedPoint withoutFlows(){return new CarriedPoint(List.of(),new long[0],inputStates,outputStates,rateOnly,new double[0],new double[0],new double[0],modes,taken);}
        /** This point with the device active set {@code next}. */
        CarriedPoint withModes(List<FlowControl.Mode> next){return new CarriedPoint(pipes,nodeIds,inputStates,outputStates,rateOnly,flows,lawFlows,heads,next,standIn,taken);}
    }
    CarriedPoint carry=CarriedPoint.none();
    /**
     * What one pass of the pass loop hands the next pass's start point (S-03, batch 2026-11-13-codebase-review), passed to that
     * pass's equations and read once, as they are built ({@link StepEquations#buildInitial}, {@link StartSeeds#startPoint}).
     * {@code allowedRestart}: the start flows of the connections restarted in their allowed direction ({@link OneWayClosures#allowedRestart}),
     * NaN for the others; null for none. {@code lawFlowsFromBalance}: the next pass takes its law flows from the balance, not
     * from the carried point: a flow valve has just left its open pass; one pass only, so a solve that fails there is retried
     * from the point it was carried, not from the balance's mixture. {@code flashRestated}: the junctions {@link StartSeeds#flashSeeds}
     * restated for the next pass, whose connections start from the restated ends ({@link StartSeeds#restateFlashFlows}); null when none.
     */
    record PassStart(double[] allowedRestart,boolean lawFlowsFromBalance,boolean[] flashRestated) {
        /** Nothing handed on: every start point outside the pass loop's, and a pass's after its equations are built. */
        static final PassStart NONE=new PassStart(null,false,null);
    }
    /** Seeds and the junctions {@link StartSeeds#flashSeeds} restated in them ({@link PassStart#flashRestated}; null for none);
     * where placeholders were taken, the graph that holds their buffers and the take's records at the fittings
     * ({@code StartSeeds.minted}: a take is a mint, booked at the fitting). */
    record Seeded(List<FluidThermodynamics.State> states,boolean[] flashRestated,PassiveNetwork graph,List<ConservativeTransport.BoundaryTransfer> takeRecords) {
        /** Seeds on the graph they were formed on ({@code graph} null). */
        Seeded(List<FluidThermodynamics.State> states,boolean[] flashRestated){this(states,flashRestated,null,List.of());}
    }
    /**
     * What one solve's takes moved (owner, 2026-11-29: a take is a mint, booked at the fitting): the nodes as they stood
     * before the first restatement that changed them, and the take's records. A take restates the step's start; the step's
     * own ledger is read from these nodes with these records merged, so it covers the take. Solve-local: a refused step's
     * retry starts from the unadvanced graph and takes afresh.
     */
    static final class TakeLedger {
        final PassiveNetwork.Reservoir[] before;final List<ConservativeTransport.BoundaryTransfer> records=new ArrayList<>();
        TakeLedger(int nodes){before=new PassiveNetwork.Reservoir[nodes];}
        boolean empty(){return records.isEmpty();}
        /** {@code graph} with every node a take changed as it stood before. */
        PassiveNetwork beforeTake(PassiveNetwork graph) {
            var nodes=new ArrayList<>(graph.reservoirs());for(int i=0;i<before.length;i++)if(before[i]!=null)nodes.set(i,before[i]);
            return new PassiveNetwork(nodes,graph.pipes(),graph.scheduledTransfers());
        }
        /** {@code projection} with the take's records among its boundaries and its external amounts and energy. */
        ConservativeTransport.Projection merged(ConservativeTransport.Projection projection) {
            var boundaries=new ArrayList<>(records);boundaries.addAll(projection.boundaries());
            var external=projection.externalMoles();double energy=projection.externalEnergy();
            for(var record:records){var n=record.moles();for(int c=0;c<external.length;c++)external[c]+=n[c];energy+=record.totalEnergyJoule();}
            return new ConservativeTransport.Projection(projection.inventories(),projection.states(),boundaries,external,energy,projection.pumpWork(),projection.filters(),projection.held(),projection.melted());
        }
    }
    /**
     * What a solve fixes at its start and its equations, mode tests and balance read while a row is evaluated (S-02, batch
     * 2026-11-13-codebase-review): set in one place per solve ({@link #solve}) and per mint ({@link #balanceStarts}), held
     * in {@link #constants}. The arrays are per connection.
     * <ul>
     * <li>{@code inputStates}: the input states of the solve in progress ({@link CarriedPoint#inputStates} are the carried
     * point's). The mint keeps the previous solve's.</li>
     * <li>{@code suctionFloors}: the pressure a pump's suction may not fall below in this solve
     * ({@link MoverSuction#suctionFloors(PassiveNetwork,List,SolveConstants)}): NaN until read, as {@code zoneEdges}.</li>
     * <li>{@code floorSuppliers}: the supplier state each of those floors is read on; null where the pump draws no liquid.</li>
     * <li>{@code zoneEdges}: the clean zone's edge E of what its pump's suction line delivers in this solve
     * (W3B_NETWORK_PLAN.md section 17, {@link MoverSuction#zoneEdge}): NaN until read, positive infinity where none; worked out when
     * first read, in place, on {@code suctionCheckpoint}, the solve's checkpoint.</li>
     * <li>{@code clearFloors}, {@code clearZones}: a pressure at which the liquid of the floor, and that stream, are known to pass,
     * so the floor and E are not above it ({@link MoverSuction#starved}): NaN where none is known.</li>
     * <li>{@code drawnStreams}: what its liquid pump's suction end draws now ({@link InletPhase#drawn} with no slice: the
     * leading phase at a phase port, the bulk at a BULK end), the stream its clean zone's edge is read on; read with the
     * suction readings ({@link MoverSuction#readSuctions}); null where it reads none. The slice's later gas is the head share's only.</li>
     * <li>{@code vapourLocked}: whether its pump is vapour-locked in this solve ({@link MoverSuction#vapourLocks}): one fact per solve,
     * read on the step's start states with the floor.</li>
     * <li>{@code heldOpenings}: the accepted opening a pressure valve that shares its node holds ({@link ControlConstraints#dependent};
     * 1 where none was accepted), NaN for the others. The mint keeps the previous solve's, as {@code standing} and {@code series}.</li>
     * <li>{@code standing}: the flow valves of this solve that stand open behind a lower target ({@link ControlConstraints#standing}).</li>
     * <li>{@code series}: the series of a pressure valve and a flow regulator each connection of this solve stands in
     * ({@link ControlConstraints#series}), null for none.</li>
     * <li>{@code supplyGraph}, {@code supplyDuration}, {@code supplyDensities}: owner decision D11 (A2): this solve's input
     * graph and slice, and the density of each set-flow pump's supply on it ({@link MoverSuction#riseDensity}; -1 where none is
     * measured), NaN until read, then filled in place.</li>
     * <li>{@code readControls}, {@code suctionMovers}, {@code npshDesigns}, {@code liquidDensities}, {@code wetShares},
     * {@code vapourShares}, {@code condensedShares}, {@code bubbleShares}: request 11 (owner decisions D19 and D20): what this solve reads of its
     * mover's suction on the step's start states ({@link MoverSuction#readSuctions}): the control the reading belongs to, the mover as
     * its law runs this solve (a centrifugal pump's head scaled by its gas share), its NPSH design and the density of the
     * liquid it draws, and a centrifugal compressor's wet efficiency as a share of its dry one (one elsewhere); a liquid mover's
     * share of bubbles in its supply, which its gas ratio, churn and GAS word read: its vapour volume share, NaN for one dense
     * fluid, which holds none (S5 of batch 2026-11-15-supercritical-fluids; {@link InletPhase.Supply#bubbleVolumeShare}).</li>
     * </ul>
     * The suction readings and the vapour lock are written into a solve's arrays right after it is built
     * ({@link MoverSuction#suctionFloors(PassiveNetwork,List,SolveConstants)}, {@link MoverSuction#readSuctions}, {@link MoverSuction#vapourLocks}), the
     * zone edges and the supply densities when first read; no array is replaced within a solve.
     */
    static final class SolveConstants {
        final List<FluidThermodynamics.State> inputStates;
        /** {@link #inputStates} as the solve was given them, before it took any placeholder ({@code adopt}). */
        final List<FluidThermodynamics.State> givenStates;
        final double[] suctionFloors,zoneEdges,clearFloors,clearZones;final FluidThermodynamics.State[] floorSuppliers;final InletPhase.Drawn[] drawnStreams;final Runnable suctionCheckpoint;final boolean[] vapourLocked;
        final double[] heldOpenings;final BitSet standing,shutLines;final int[] series;
        final PassiveNetwork supplyGraph;final double supplyDuration;final double[] supplyDensities;
        final FlowControl[] readControls;final FlowControl.Mover[] suctionMovers;final com.wormzjl.icheme.science.machine.Npsh[] npshDesigns;
        final double[] liquidDensities,wetShares,vapourShares,condensedShares,bubbleShares;
        private SolveConstants(List<FluidThermodynamics.State> inputStates,double[] suctionFloors,double[] zoneEdges,double[] clearFloors,double[] clearZones,FluidThermodynamics.State[] floorSuppliers,InletPhase.Drawn[] drawnStreams,Runnable suctionCheckpoint,
                               boolean[] vapourLocked,double[] heldOpenings,BitSet standing,BitSet shutLines,int[] series,PassiveNetwork supplyGraph,double supplyDuration,double[] supplyDensities,
                               FlowControl[] readControls,FlowControl.Mover[] suctionMovers,com.wormzjl.icheme.science.machine.Npsh[] npshDesigns,
                               double[] liquidDensities,double[] wetShares,double[] vapourShares,double[] condensedShares,double[] bubbleShares) {
            this.inputStates=inputStates;givenStates=List.copyOf(inputStates);this.suctionFloors=suctionFloors;this.zoneEdges=zoneEdges;this.clearFloors=clearFloors;this.clearZones=clearZones;this.floorSuppliers=floorSuppliers;this.drawnStreams=drawnStreams;this.suctionCheckpoint=suctionCheckpoint;
            this.vapourLocked=vapourLocked;this.heldOpenings=heldOpenings;this.standing=standing;this.shutLines=shutLines;this.series=series;
            this.supplyGraph=supplyGraph;this.supplyDuration=supplyDuration;this.supplyDensities=supplyDensities;
            this.readControls=readControls;this.suctionMovers=suctionMovers;this.npshDesigns=npshDesigns;
            this.liquidDensities=liquidDensities;this.wetShares=wetShares;this.vapourShares=vapourShares;this.condensedShares=condensedShares;this.bubbleShares=bubbleShares;
        }
        /** A fresh solver's, before any solve: every array empty, no series, no supply graph. */
        static SolveConstants none() {
            return new SolveConstants(List.of(),new double[0],new double[0],new double[0],new double[0],new FluidThermodynamics.State[0],new InletPhase.Drawn[0],()->{},new boolean[0],new double[0],new BitSet(),new BitSet(),null,null,0,new double[0],
                    new FlowControl[0],new FlowControl.Mover[0],new com.wormzjl.icheme.science.machine.Npsh[0],new double[0],new double[0],new double[0],new double[0],new double[0]);
        }
        /** A solve's (or the mint's) on {@code edges} connections, its suction readings and vapour lock not yet written: no
         * floor and no zone edge (positive infinity), no supply density read (NaN), no condensed share and no bubble share (NaN), the rest empty. */
        static SolveConstants of(List<FluidThermodynamics.State> inputStates,int edges,Runnable checkpoint,double[] heldOpenings,BitSet standing,BitSet shutLines,int[] series,
                                 PassiveNetwork supplyGraph,double supplyDuration) {
            double[] floors=new double[edges];Arrays.fill(floors,Double.POSITIVE_INFINITY);double[] zoneEdges=new double[edges];Arrays.fill(zoneEdges,Double.POSITIVE_INFINITY);
            double[] clearFloors=new double[edges],clearZones=new double[edges];Arrays.fill(clearFloors,Double.NaN);Arrays.fill(clearZones,Double.NaN);
            double[] supplyDensities=new double[edges];Arrays.fill(supplyDensities,Double.NaN);double[] condensedShares=new double[edges];Arrays.fill(condensedShares,Double.NaN);
            double[] bubbleShares=new double[edges];Arrays.fill(bubbleShares,Double.NaN);
            return new SolveConstants(inputStates,floors,zoneEdges,clearFloors,clearZones,new FluidThermodynamics.State[edges],new InletPhase.Drawn[edges],checkpoint,new boolean[edges],heldOpenings,standing,shutLines,series,supplyGraph,supplyDuration,supplyDensities,
                    new FlowControl[edges],new FlowControl.Mover[edges],new com.wormzjl.icheme.science.machine.Npsh[edges],new double[edges],new double[edges],new double[edges],condensedShares,bubbleShares);
        }
    }
    /** The constants of the solve in progress, or of the last one ({@link SolveConstants}); a fresh solver's are empty. */
    SolveConstants constants=SolveConstants.none();
    private final Map<PassiveNetwork.Pipe.Identity,Double> acceptedOpenings=new HashMap<>();
    static double boreArea(PassiveNetwork.Pipe pipe){return pipe.controlArea();}
    private void rememberOpenings(PassiveNetwork graph,double[] flows,double[] heads,List<FlowControl.Mode> modes){
        for(int e=0;e<graph.pipes().size();e++){var p=graph.pipes().get(e);if(!(p.control() instanceof FlowControl.Valve))continue;
            double rho=PortStreams.endDensity(model,graph.reservoirs().get(p.first()).state(),PortEnd.first(graph,p));
            acceptedOpenings.put(p.identity(),modes.get(e)==FlowControl.Mode.CLOSED?0:FlowControl.opening(flows[e],Math.max(0,heads[e]),rho,boreArea(p)));
        }
    }

    /** The structure of the last solve this solver accepted; {@link OneWayClosures#closeIllegalStarts} acts only on it. */
    List<PassiveNetwork.Pipe.Identity> acceptedPipes=List.of();
    long[] acceptedNodeIds=new long[0];
    /** The structure of the last step the interval solver's controller accepted (a converged solve it refused does not
     * count): the cold start ({@link #backwardEulerCold}) lasts until then. */
    private List<PassiveNetwork.Pipe.Identity> beAcceptedPipes=List.of();
    private long[] beAcceptedNodeIds=new long[0];
    /** The interval solver accepted a step of this structure. */
    void markBackwardEulerAccepted(PassiveNetwork graph,Result result){fillsFirst=false;beAcceptedPipes=identitiesOf(graph);beAcceptedNodeIds=nodeIds(graph);rememberOpenings(graph,result.massFlows(),result.devicePressureChanges(),result.modes());}
    /** Whether no step of this structure has been accepted yet: the cold start after compile, a topology change, or a job
     * start with no committed interval on this structure. */
    boolean backwardEulerCold(PassiveNetwork graph){return !(sameLines(beAcceptedPipes,identitiesOf(graph))&&Arrays.equals(beAcceptedNodeIds,nodeIds(graph)));}
    /**
     * Puts this solver, at the start of an island job, in the state a fresh solver would be in given only the island's
     * committed interval {@code committed} (null without one on this structure), so a job's solves depend on the committed
     * interval and the slice, not on earlier jobs ({@link PassiveIntervalSolver#replayStart}): every retained numeric
     * Jacobian and LU is dropped (the sparsity pattern, colouring and ordering stay, being functions of the structure);
     * the first step starts from the committed endpoint's flows, heads and modes ({@link StartSeeds#startPoint},
     * {@link CarriedPoint#modes}), or from the balance ({@link BalanceStart#balanceStart}) without a committed interval; "this structure has been
     * accepted" is true exactly when the island has a committed interval on it; the reopen exemption and the retained
     * last solve are dropped.
     */
    void replayStart(PassiveNetwork graph,PassiveIntervalSolver.Result committed) {
        ownership.check("Each executing island job needs its own step workspace");
        // Exactly a fresh solver's numerics: no dt-keyed workspace, and every structure's latest workspace replaced by a
        // fork that keeps its pattern, colouring and ordering (functions of the structure) and no Jacobian or LU. An
        // invalidated workspace left under its dt key would not inherit the chord this job builds on its first step, so a
        // carried job refreshed its Jacobian where a fresh one reused it (RetainedSolverTest).
        workspaces.clear();
        for(var entry:structures.entrySet())entry.setValue(entry.getValue().forkStructure());
        rest();
        keepOpen=Set.of();acceptedOpenings.clear();readBackControls.clear();
        // The committed interval's graph holds each set point cooler's share as its last step read it back.
        if(committed!=null)for(var pipe:committed.graph().pipes())if(pipe.heat() instanceof AirCooled cooled&&cooled.setPoint())readBackControls.put(pipe.id(),cooled.control());
        if(committed!=null) {
            var ids=identitiesOf(graph);long[] nodes=nodeIds(graph);
            beAcceptedPipes=ids;beAcceptedNodeIds=nodes;acceptedPipes=ids;acceptedNodeIds=nodes;
            // The committed endpoint's flows twice (each read a copy), as the law flows' stand-in, marked so the step's start takes
            // a saturating connection's law flow through the cap's inverse (unsaturated); no output states, not a rate solve. The
            // states are the start graph's: the committed ones in this solver's basis (IslandSets.graph re-bases them where the
            // island's compound list and the solver's differ; committed.graph() keeps the island's).
            carry=new CarriedPoint(ids,nodes,graph.reservoirs().stream().map(PassiveNetwork.Reservoir::state).toList(),List.of(),false,
                    committed.endpointFlows(),committed.endpointFlows(),committed.endpointHeads(),committed.endpointModes(),true,null);
            rememberOpenings(graph,carry.flows(),carry.heads(),committed.endpointModes());
        } else {beAcceptedPipes=List.of();beAcceptedNodeIds=new long[0];acceptedPipes=List.of();acceptedNodeIds=new long[0];}
    }
    /**
     * Ends a job: drops what the solver holds of the job's graph and command (its last pass's equations, with their graph,
     * curves and cancellation check, its solve constants, its carried point and its balance), which the next job's
     * {@link #replayStart} replaces or drops, and lends that pass's kernel workspaces back to the model
     * ({@link FluidThermodynamics.Prepared#giveUp}), where the next job on any island takes them. An island's solver waits
     * far longer than it solves, and held its last graph, command and workspaces all that time (batch
     * 2026-12-23-codebase-optimization). The LU storages and the side curves stay.
     */
    void rest() {
        ownership.check("Each executing island job needs its own step workspace");
        if(preparedPass!=null){preparedPass.giveUpPrepared();preparedPass=null;}
        lastSolve=null;carry=CarriedPoint.none();beforeTake=null;fillsFirst=false;constants=SolveConstants.none();
        balanceFor=null;balanceCache=null;balanceClosedFor=null;
    }
    /** The same pipe identities and node ids. */
    static boolean sameStructure(PassiveNetwork a,PassiveNetwork b){return identities(a).equals(identities(b))&&Arrays.equals(nodeIds(a),nodeIds(b));}
    /** {@link #sameStructure} whatever a flow valve's set point: a job on a new target starts from the committed interval too. */
    static boolean sameLines(PassiveNetwork a,PassiveNetwork b){return sameLines(identities(a),identities(b))&&Arrays.equals(nodeIds(a),nodeIds(b));}
    /** The same connections, whatever a flow valve's set point (a column plans one each slice). */
    static boolean sameLines(List<PassiveNetwork.Pipe.Identity> a,List<PassiveNetwork.Pipe.Identity> b) {
        // P-05: one list is the same lines as itself (every identity is its own line), without the copies line() makes.
        if(a==b)return true;
        if(a.size()!=b.size())return false;
        for(int i=0;i<a.size();i++)if(!a.get(i).sameLine(b.get(i)))return false;
        return true;
    }
    /** The last successful solve, for the block Jacobian check; see {@link #acceptedEquations}. */
    record LastSolve(StepEquations equations,double[] variables,SparseNewton.Workspace workspace) {}
    private LastSolve lastSolve;
    /** The pass whose node bundles ({@code StepEquations.cachedPrepared}) the next pass takes over (P-18); null at rest. */
    StepEquations preparedPass;
    /** The node bundles the passes of this solver have built new (P-18): a step's first pass builds them and its later
     * passes refill them; the accepted pass keeps them, retired, so the solver's next step refills them and builds none
     * (batch 2026-11-15-fluid-step-cost, S2). A test's counter. */
    long preparedBuilt;
    long preparedBuilt(){return preparedBuilt;}
    boolean rateOnly;
    /** Owned by this solver, which the ownership latch confines to one worker at a time. */
    final com.wormzjl.icheme.science.fluid.transport.MixtureViscosity.Workspace viscosities=
            new com.wormzjl.icheme.science.fluid.transport.MixtureViscosity.Workspace();
    /** The island's retained transport linear algebra; an island holds exactly one. */
    private final ConservativeTransport.Workspace transport;
    /** The balance start ({@link BalanceStart}): built with the solver, on its own model. */
    final BalanceStart balance;
    /** What a converged step reports and its ledger ({@link StepObservations}): built with the solver, on its own model. */
    final StepObservations observations;
    /** The start of the passes: start points and seeds ({@link StartSeeds}): built with the solver, on its own model. */
    final StartSeeds seeding;
    /** What the solve reads of its movers' suctions ({@link MoverSuction}): built with the solver, on its own model. */
    final MoverSuction suctions;
    /** The one-way closures ({@link OneWayClosures}): built with the solver, on its own model. */
    final OneWayClosures closures;
    /** What a flow valve's line carries while it runs full of liquid ({@link LineCapacity}): built with the solver, on its own model. */
    final LineCapacity lines;
    /** The device active set: start modes and transitions ({@link DeviceModes}): built with the solver, on its own model. */
    final DeviceModes devices;
    /** The phase active set: folds, phase checks, dry and emptying vessels ({@link PhaseActiveSet}): built with the solver, on its own model. */
    final PhaseActiveSet phaseSet;
    /** The job's counters ({@link SolveTally}); the interval solver's, or its own where none owns it. */
    SolveTally tally=new SolveTally();
    public PassiveStepSolver(FluidThermodynamics model){this(model,SolverOwnership.confinedToCurrentThread());}
    public PassiveStepSolver(FluidThermodynamics model,SolverOwnership ownership) {
        this.model=Objects.requireNonNull(model);this.ownership=Objects.requireNonNull(ownership);
        transport=new ConservativeTransport.Workspace(ownership);balance=new BalanceStart(this,this.model);observations=new StepObservations(this,this.model);seeding=new StartSeeds(this,this.model);suctions=new MoverSuction(this,this.model);closures=new OneWayClosures(this,this.model);lines=new LineCapacity(this,this.model);devices=new DeviceModes(this,this.model);phaseSet=new PhaseActiveSet(this,this.model);
    }
    public record Result(List<FluidThermodynamics.State> states,double[] massFlows,double deltaTime,SparseNewton.Result numerical,
                         List<FlowControl.Mode> modes,double[] devicePressureChanges,double pumpWorkJoule,double[] externalMoles,double externalEnergyJoule,
                         List<PassiveNetwork.Inventory> inventories,List<ConservativeTransport.BoundaryTransfer> boundaries,List<PipeTransfer> pipeTransfers,Map<Long,InlineFilter> filters,StepObservations.Readings readings,Map<Long,TowerExchange.Rates> towers,boolean modelled) {
        /** A step of the exact solve; {@code modelled} is one taken on the pressure and flow model in its place ({@link #modelStep}). */
        public Result(List<FluidThermodynamics.State> states,double[] massFlows,double deltaTime,SparseNewton.Result numerical,List<FlowControl.Mode> modes,double[] devicePressureChanges,double pumpWorkJoule,double[] externalMoles,double externalEnergyJoule,List<PassiveNetwork.Inventory> inventories,List<ConservativeTransport.BoundaryTransfer> boundaries,List<PipeTransfer> pipeTransfers,Map<Long,InlineFilter> filters,StepObservations.Readings readings,Map<Long,TowerExchange.Rates> towers){this(states,massFlows,deltaTime,numerical,modes,devicePressureChanges,pumpWorkJoule,externalMoles,externalEnergyJoule,inventories,boundaries,pipeTransfers,filters,readings,towers,false);}
        public Result(List<FluidThermodynamics.State> states,double[] massFlows,double deltaTime,SparseNewton.Result numerical,List<FlowControl.Mode> modes,double[] devicePressureChanges,double pumpWorkJoule,double[] externalMoles,double externalEnergyJoule,List<PassiveNetwork.Inventory> inventories,List<ConservativeTransport.BoundaryTransfer> boundaries,List<PipeTransfer> pipeTransfers,Map<Long,InlineFilter> filters){this(states,massFlows,deltaTime,numerical,modes,devicePressureChanges,pumpWorkJoule,externalMoles,externalEnergyJoule,inventories,boundaries,pipeTransfers,filters,StepObservations.Readings.NONE,Map.of());}
        public Result(List<FluidThermodynamics.State> states,double[] massFlows,double deltaTime,SparseNewton.Result numerical,List<FlowControl.Mode> modes,double[] devicePressureChanges,double pumpWorkJoule,double[] externalMoles,double externalEnergyJoule,List<PassiveNetwork.Inventory> inventories,List<ConservativeTransport.BoundaryTransfer> boundaries,List<PipeTransfer> pipeTransfers){this(states,massFlows,deltaTime,numerical,modes,devicePressureChanges,pumpWorkJoule,externalMoles,externalEnergyJoule,inventories,boundaries,pipeTransfers,Map.of());}
        public Result {towers=Map.copyOf(towers);filters=Map.copyOf(filters);states=List.copyOf(states);massFlows=massFlows.clone();modes=List.copyOf(modes);devicePressureChanges=devicePressureChanges.clone();externalMoles=externalMoles.clone();inventories=List.copyOf(inventories);boundaries=List.copyOf(boundaries);pipeTransfers=List.copyOf(pipeTransfers);}
        @Override public double[] massFlows(){return massFlows.clone();}
        @Override public double[] devicePressureChanges(){return devicePressureChanges.clone();}
        @Override public double[] externalMoles(){return externalMoles.clone();}
        /** A row per connection, finished when first read ({@link StepObservations.Readings}). */
        public List<PipeObservation> observations(){return readings.rows();}
    }
    public Result solve(PassiveNetwork graph,double dt,Runnable checkpoint){return solve(graph,dt,checkpoint,false,null);}
    /**
     * One step. Where its exact solve fails, the step is taken on the pressure and flow model ({@link #modelStep}; owner decision of 2026-12-30): halving it instead asked
     * a held island for tens of solves, each of which failed for the reason of the first. A failure a phase hold decided stays a hold. Where the model's step does not
     * stand either, the first failure is thrown and all is as the exact solve left it, so the shorter step that follows is the one it always was. A rate solve moves
     * nothing and is never taken so.
     */
    private Result solve(PassiveNetwork inputGraph,double dt,Runnable checkpoint,boolean rateOnly,List<FlowControl.Mode> acceptedEndpointModes) {
        if(rateOnly)return solveExact(inputGraph,dt,checkpoint,true,acceptedEndpointModes);
        var start=marks();
        try{return solveExact(inputGraph,dt,checkpoint,false,acceptedEndpointModes);}
        catch(SparseNewton.Nonconvergence failed) {
            if(SparseNewton.phaseHold(failed)!=null)throw failed;
            var left=marks();stand(start);
            try{return modelStep(inputGraph,dt,checkpoint,acceptedEndpointModes);}
            // A refusal is what the interval's controller takes for a rejected trial of the exact step: no answer, or a state the thermodynamics refuse, whose refusals and
            // phase holds are IllegalArgumentExceptions too. The one refusal of the passes that is neither, StepEquations.PhaseLeaves, is thrown at a Newton's accepted point,
            // which this step has not. Anything else is no refusal and passes through as it is: the job's deadline, a cancellation, a defect.
            catch(SparseNewton.Nonconvergence|IllegalArgumentException refused){SolverDiagnostics.count(SolverDiagnostics.modelStepsRefused);stand(left);throw failed;}
            catch(RuntimeException|Error other){stand(left);throw other;}
        }
    }
    /** What a solve takes up at its start and leaves for the next: the point, the lines just reopened, the first fill, the take, the balance it started from. */
    private record Marks(CarriedPoint carry,Set<PassiveNetwork.Pipe.Identity> keepOpen,boolean fillsFirst,CarriedPoint beforeTake,boolean stepTooLong,
                         PassiveNetwork balanceFor,BalanceStart.Start balance,boolean[] balanceClosed) {}
    private Marks marks(){return new Marks(carry,keepOpen,fillsFirst,beforeTake,stepTooLong,balanceFor,balanceCache,balanceClosedFor);}
    private void stand(Marks marks) {
        carry=marks.carry;keepOpen=marks.keepOpen;fillsFirst=marks.fillsFirst;beforeTake=marks.beforeTake;stepTooLong=marks.stepTooLong;
        balanceFor=marks.balanceFor;balanceCache=marks.balance;balanceClosedFor=marks.balanceClosed;
    }
    /** Whether the solve in progress takes its step on the pressure and flow model ({@link #modelStep}). */
    private boolean onModel;
    /**
     * The step on the pressure and flow model: its flows, booked by the engine's own booking from the step's start ({@link #modelPass}). It has no converged point, so
     * nothing reads an accepted solve after it. Refused with solids or a filter, whose laws the model does not state.
     */
    Result modelStep(PassiveNetwork inputGraph,double dt,Runnable checkpoint,List<FlowControl.Mode> acceptedEndpointModes) {
        for(var pipe:inputGraph.pipes())if(pipe.filter()!=null)throw noModelStep("a filter is in the network");
        for(var node:inputGraph.reservoirs())if(!node.inventory().solids().empty()||!node.state().solids().empty())throw noModelStep("solids are in the network");
        onModel=true;
        try{var step=solvePasses(inputGraph,dt,checkpoint,false,acceptedEndpointModes);SolverDiagnostics.count(SolverDiagnostics.modelSteps);return step;}
        finally{onModel=false;movedDonors.clear();}
    }
    private static SparseNewton.Nonconvergence noModelStep(String why){return new SparseNewton.Nonconvergence("No step on the pressure and flow model: "+why);}
    /**
     * The pass of a model step, on the closures, seeds and equations the exact solve's first pass has. The model answers the flows and pressures on the fluid the step
     * starts with; they are booked from that start; the model is stated again on the booked end, until flows, pressures and full fittings stand
     * ({@link PressureFlowModel#again}). Each booking is conservative by itself. {@code entered}: the modes before the start pressures shut a mover, which the model
     * finds for itself.
     */
    private Result modelPass(PassiveNetwork graph,double dt,List<FlowControl.Mode> modes,List<FlowControl.Mode> entered,boolean[] boundaryClosed,List<FluidThermodynamics.State> seeds,
                             boolean[][] reachable,byte[][] supports,StepEquations equations,List<PassiveNetwork.Pipe.Identity> pipeIdentities,long[] nodeIds,
                             List<FluidThermodynamics.State> inputStates,ConservativeTransport.Emptying[] full,boolean[] settled,Runnable checkpoint) {
        for(int i=0;i<seeds.size();i++)if(dry(graph.reservoirs().get(i),seeds.get(i)))throw noModelStep("a dry vessel is in the network");
        var open=new ArrayList<>(modes);for(int e=0;e<open.size();e++)if(open.get(e)==FlowControl.Mode.CLOSED)open.set(e,entered.get(e));
        var rows=new PressureFlowModel(this,model,graph,dt,checkpoint);if(!rows.start(open,carry.flows()))throw noModelStep("it has no answer");
        int edges=graph.pipes().size(),donors=0;List<FluidThermodynamics.State> guide=null;boolean resampled=false;
        for(int round=0;;round++) {
            checkpoint.run();var stoodModes=List.copyOf(modes);var stoodClosed=boundaryClosed.clone();rows.state(modes,boundaryClosed);
            if(resampled||!stoodModes.equals(modes)||!Arrays.equals(stoodClosed,boundaryClosed))
                equations=new StepEquations(this,model,graph,dt,modes,boundaryClosed,seeds,reachable,supports,pipeIdentities,checkpoint,PassStart.NONE);
            final var stated=equations;double[] x=rows.point(stated,modes,boundaryClosed);stated.residual(x);var states=stated.states(x);
            double[] flows=PressureFlowModel.balanced(graph,rows.flows(),rows.gives()),lawFlows=Arrays.copyOfRange(x,stated.edgeOffset,stated.edgeOffset+edges),heads=new double[edges];
            for(int e=0;e<edges;e++)if(stated.controlOffsets[e]>=0)heads[e]=x[stated.controlOffsets[e]]*1e5;
            var booking=ConservativeTransport.bookFromStart(graph,guide==null?states:guide,flows,heads,dt,model,checkpoint,transport,at->stated.draws(flows,at),stated.supports,emptyings,
                    stated.releases,stated::bookedHeat,stated::moverPower,rows.pressures(),PressureFlowModel.BOOKINGS);
            var projection=booking.projection();var ends=projection.states();guide=ends;resampled=false;
            boolean again=rows.again(projection,flows,round,emptyings,false);
            // Where the rounds stand: the fittings that ended full and the heat sides whose donors changed, as at an exact pass's converged point.
            if(!again&&round<PressureFlowModel.ROUNDS) {
                var fuller=phaseSet.full(graph,ends,flows,full,settled,dt,checkpoint);if(fuller!=null){full=fuller;emptyings=phaseSet.emptyings(graph,null,full,dt);}
                if(donors<DONOR_SAMPLES&&resampledDonors(graph,stated,flows,ends)){donors++;resampled=true;}
                if(fuller!=null||resampled)again=rows.again(projection,flows,round,emptyings,true);
            }
            if(again)continue;
            if(rows.refusal()!=null)throw noModelStep(rows.refusal());
            // What the streams left with is then no answer: the next booking would say something else.
            if(!booking.settled())throw noModelStep("its booking does not settle");
            for(int e=0;e<edges;e++)if(flows[e]!=0) {
                var pipe=graph.pipes().get(e);
                if(graph.reservoirs().get(pipe.first()).inventory().placeholder()||graph.reservoirs().get(pipe.second()).inventory().placeholder())throw noModelStep("an empty line is first reached");
            }
            for(int i=0;i<ends.size();i++) {
                var node=graph.reservoirs().get(i);var end=projection.inventories().get(i);if(node.kind()!=PassiveNetwork.NodeKind.RESERVOIR||end.equals(node.inventory()))continue;
                if(new PassiveNetwork.Reservoir(node.id(),node.elevation(),ends.get(i),node.kind(),end).empty())throw noModelStep("a vessel runs dry");
            }
            observations.checkConservation(graph,projection);rows.movers(modes);
            carry=new CarriedPoint(pipeIdentities,nodeIds,inputStates,ends,false,flows.clone(),lawFlows,heads.clone(),List.copyOf(modes),null);
            acceptedPipes=pipeIdentities;acceptedNodeIds=nodeIds;
            var shown=new ArrayList<>(modes);
            for(int e=0;e<edges;e++)if(boundaryClosed[e]&&graph.pipes().get(e).control() instanceof FlowControl.Passive)shown.set(e,FlowControl.Mode.CLOSED);
            devices.askEmptyLines(graph,modes,states,heads);
            var accepted=new Result(ends,flows,dt,new SparseNewton.Result(x,0,0,1,0,0),shown,heads,projection.pumpWork(),projection.externalMoles(),projection.externalEnergy(),projection.inventories(),projection.boundaries(),
                    PipeTransfer.sample(model,graph,ends,flows,dt,booking.draws()),projection.filters(),observations.observe(stated,states,flows,lawFlows,heads,shown,checkpoint),TowerExchange.readings(graph,states,flows,booking.draws(),model),true);
            stated.releaseDecodeCache();return accepted;
        }
    }
    /** The interval controller supplies only modes of its matching accepted endpoint, never a rejected attempt. */
    Result solve(PassiveNetwork graph,double dt,Runnable checkpoint,List<FlowControl.Mode> acceptedEndpointModes){return solve(graph,dt,checkpoint,false,acceptedEndpointModes);}
    public Result solveRate(PassiveNetwork graph,Runnable checkpoint){return solve(graph,1,checkpoint,true,null);}
    /**
     * One rate solve of {@code graph} with its vessels held as ports ({@link PassiveNetwork.NodeKind#PORT}, dt = 1), or
     * null when it has no connection or does not converge: the interval solver's guard and the solid closure check
     * ({@link SolidEventIntegrator}) read the island through it. It only pre-empts a closure the steps would find, so a
     * failed rate solve declares nothing and the steps decide (hold class E1).
     */
    Result portRate(PassiveNetwork graph,Runnable checkpoint) {
        if(graph.pipes().isEmpty())return null;
        var ports=new ArrayList<PassiveNetwork.Reservoir>();
        for(var node:graph.reservoirs())ports.add(new PassiveNetwork.Reservoir(node.id(),node.elevation(),node.state(),
                node.kind()==PassiveNetwork.NodeKind.RESERVOIR?PassiveNetwork.NodeKind.PORT:node.kind(),node.inventory()));
        try{return solveRate(new PassiveNetwork(ports,graph.pipes()),checkpoint);}
        catch(SparseNewton.Nonconvergence|IllegalArgumentException failed){return null;}
    }
    /**
     * A solve that fails hands the next solve the point it started from (option S2 of START_HOLD_REVIEW.md, batch
     * 2026-11-16-review-plant-sizing): its passes write {@link #carry} as they converge, and a retry at a shorter interval
     * that read the failed attempt's would start from a mode set no accepted point holds (a pump left on its suction limit
     * by the failed attempt before a valve the committed interval holds closed: no root at any step size).
     *
     * <p>A solve with a flow valve that asks for flow has a second start where the first fails (batch
     * 2026-12-22-test-world-vacuum-unit): the order an operator opens a line in. It starts with no carried point and those
     * valves closed ({@link DeviceModes#initialModes}), so its first pass is the line at rest, pressed by its pump, and the
     * valve opens from there onto its target. The first start lays the line out wide open, at 151 to 168 kg/s for a vacuum
     * column's feed set to 64, with its high point boiled empty: from there some fills reached no root at any step size.
     *
     * <p>A second start that failed is not made again in the interval before the step is {@link #SHUT_AGAIN} times smaller
     * (batch 2026-12-23-test-world-hydroprocessing): where the oil's front needs a short step, the line at rest does too. The
     * first oil of a hydrotreater's second reactor, 88 nodes, failed both starts at six sizes; the second ones were half of its 45 s.
     * Nor is it made at first in a step that goes on from an accepted one: that step's end is closer to it than any line at rest, and a shorter
     * step comes closer still. Nor where the first start found the step itself too long ({@link #stepTooLong}).
     */
    Result solveExact(PassiveNetwork inputGraph,double dt,Runnable checkpoint,boolean rateOnly,List<FlowControl.Mode> acceptedEndpointModes) {
        if(beforeTake!=null&&untaken(carry,inputGraph))carry=beforeTake;
        var entry=carry;var kept=keepOpen;
        try{var solved=solvePasses(inputGraph,dt,checkpoint,rateOnly,acceptedEndpointModes);if(carry.taken()!=null)beforeTake=entry;return solved;}
        catch(SparseNewton.Nonconvergence failed) {
            carry=entry;
            if(acceptedEndpointModes!=null&&!rateOnly&&!stepTooLong&&Double.isInfinite(shutFailed)){shutFailed=dt;throw failed;}
            if(stepTooLong||!devices.opensValves(inputGraph)||!rateOnly&&dt>shutFailed/SHUT_AGAIN)throw failed;
            carry=CarriedPoint.none();keepOpen=kept;balanceFor=null;valvesShut=true;
            try{return solvePasses(inputGraph,dt,checkpoint,rateOnly,null);}
            catch(RuntimeException again){carry=entry;if(!rateOnly)shutFailed=dt;throw failed;}
            finally{valvesShut=false;balanceFor=null;}
        }
        catch(RuntimeException failed){carry=entry;throw failed;}
        finally{movedDonors.clear();}
    }
    /**
     * The point the last solve that took placeholders started from. A step refused after it converged never filled them, and its point stands on what they took: the
     * next, shorter try starts where the refused one did. It started from the island's balance instead, which may have no answer on a network of hundreds of
     * connections; its last flows shut the line behind a pump, and no step size passed (batch 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md section 21).
     */
    private CarriedPoint beforeTake;
    /** Whether the last try from this start filled the empty line behind a starting pump and converged: refused for its size, the next, shorter one fills it first. */
    private boolean fillsFirst;
    /** Whether {@code point} stands on a placeholder's take that {@code graph}, the step's start, does not hold. */
    private static boolean untaken(CarriedPoint point,PassiveNetwork graph) {
        var taken=point.taken();
        if(taken!=null)for(int i=0;i<taken.length&&i<graph.reservoirs().size();i++)if(taken[i]&&graph.reservoirs().get(i).inventory().placeholder())return true;
        return false;
    }
    /** {@code graph} with its vessels at {@code states}, the end a pass of this step converged to: a valve that opened there opened on those pressures. */
    private static PassiveNetwork standing(PassiveNetwork graph,List<FluidThermodynamics.State> states) {
        var nodes=new ArrayList<PassiveNetwork.Reservoir>(states.size());
        for(int i=0;i<states.size();i++){var node=graph.reservoirs().get(i);nodes.add(node.kind()!=PassiveNetwork.NodeKind.RESERVOIR||node.empty()?node:new PassiveNetwork.Reservoir(node.id(),node.elevation(),states.get(i),node.kind(),node.inventory()));}
        return new PassiveNetwork(nodes,graph.pipes(),graph.scheduledTransfers());
    }
    /** Whether the last solve found its step too long: no other start makes it shorter ({@link #solve}). */
    private boolean stepTooLong;
    /** Whether the solve in progress is a second start that closes its flow valves at first ({@link #solve}). */
    boolean valvesShut;
    /** How many times smaller a step is before a second start that failed is made again. */
    private static final double SHUT_AGAIN=16;
    /** The size at which a second start last failed in this interval, infinite while none has. */
    private double shutFailed=Double.POSITIVE_INFINITY;
    private Result solvePasses(PassiveNetwork inputGraph,double dt,Runnable checkpoint,boolean rateOnly,List<FlowControl.Mode> acceptedEndpointModes) {
        // A junction minted by its constructor and not yet sized to its connections is sized here (no-op otherwise).
        inputGraph=PassiveNetwork.sizeJunctionHoldups(inputGraph,model);
        this.rateOnly=rateOnly;movedDonors.clear();stepTooLong=false;int donorRounds=0,failures=0;boolean goesOn=acceptedEndpointModes!=null&&!rateOnly;
        // The solve's constants (S-02), set here once: its input states, the valves' held openings, standing set and series
        // (functions of the graph and the accepted openings alone), its supply graph and slice; then, written into them, the
        // suction readings before the lock: the zone edge the lock reads is read on the stream they find (InletPhase.drawn).
        // A placeholder that takes what reaches it stands as that from the solve's start ({@link #adopt}).
        var inputStates=new ArrayList<>(inputGraph.reservoirs().stream().map(PassiveNetwork.Reservoir::state).toList());
        double[] heldOpenings=new double[inputGraph.pipes().size()];Arrays.fill(heldOpenings,Double.NaN);
        var conflicts=ControlConstraints.dependent(inputGraph);
        for(int e=conflicts.nextSetBit(0);e>=0;e=conflicts.nextSetBit(e+1))heldOpenings[e]=acceptedOpenings.getOrDefault(inputGraph.pipes().get(e).identity(),1.0);
        constants=SolveConstants.of(inputStates,inputGraph.pipes().size(),checkpoint,heldOpenings,ControlConstraints.standing(inputGraph),ControlConstraints.shutLines(inputGraph),ControlConstraints.series(inputGraph),inputGraph,rateOnly?0:dt);
        suctions.suctionFloors(inputGraph,inputStates,constants);suctions.readSuctions(inputGraph,rateOnly?0:dt,constants);suctions.vapourLocks(inputGraph,inputStates,constants.vapourLocked);
        lines.begin(inputGraph.pipes().size());
        SolverDiagnostics.count(SolverDiagnostics.implicitSolves);
        // Diagnostics only (batch 2026-12-08-valve-law, step 0d): whether this solve's graph holds a flow valve; scanned only when enabled.
        final boolean flowValveSolve=SolverDiagnostics.ENABLED&&inputGraph.pipes().stream().anyMatch(PassiveStepSolver::flowValve);
        if(flowValveSolve)SolverDiagnostics.count(SolverDiagnostics.flowValveSolves);
        ownership.check("Each executing island job needs its own step workspace");
        lastSolve=null;
        if(!Double.isFinite(dt)||dt<=0)throw new IllegalArgumentException("Positive finite substep required");
        var graph=inputGraph;
        // An island of unconnected nodes changes nothing in a step, unless an open vessel in it gives the atmosphere its gas
        // or its spill (OpenVessel).
        if(graph.pipes().isEmpty()&&graph.scheduledTransfers().isEmpty()&&(rateOnly||graph.reservoirs().stream().noneMatch(node->OpenVessel.releasing(node)||poolHeat(node)!=0||node.inventory().tower()!=null&&!node.empty())))return new Result(graph.reservoirs().stream().map(PassiveNetwork.Reservoir::state).toList(),new double[0],dt,
                new SparseNewton.Result(new double[0],0,0,0,0,0),List.of(),new double[0],0,new double[model.hydrocarbon.componentCount()+1],0,
                graph.reservoirs().stream().map(PassiveNetwork.Reservoir::inventory).toList(),List.of(),List.of());
        var modes=new ArrayList<FlowControl.Mode>();
        boolean carryModes=carry.modes().size()==graph.pipes().size()&&sameLines(carry.pipes(),identitiesOf(graph))&&Arrays.equals(carry.nodeIds(),nodeIds(graph));
        // A mover's start mode reads its own lines only (owner decision D40 A): its setting, and the sealed sides of it
        // (relieveSealedPockets). A connection blocked elsewhere in the island changes neither.
        modes.addAll(devices.initialModes(graph));
        // At exactly its setpoint a regulating valve may carry positive flow and throttling head. Re-closing it at
        // every substep creates a different branch that must converge before it can reopen, coupled to phase draws.
        // This seed is passed per attempt by the interval controller; the carried modes can include failed trials.
        // A point carried without modes to go with it is the rate-only solve's of a cold start: its valves come along with its flows. Laid out open at
        // flows that had them on their sets, 13 of them went back one pass at a time (batch 2026-12-23-test-world-hydroprocessing, fault 60).
        if(acceptedEndpointModes==null&&carryModes&&!needsBalance(graph))acceptedEndpointModes=carry.modes();
        if(acceptedEndpointModes!=null) {
            if(acceptedEndpointModes.size()!=graph.pipes().size())throw new IllegalArgumentException("Accepted endpoint mode count differs from graph");
            double[] bound=null;Boolean setsHold=null;
            for(int edge=0;edge<modes.size();edge++)if(graph.pipes().get(edge).control() instanceof FlowControl.Valve valve&&!valve.bare()) {
                var accepted=acceptedEndpointModes.get(edge);
                if(accepted!=FlowControl.Mode.CLOSED&&accepted!=FlowControl.Mode.VALVE_OPEN&&accepted!=FlowControl.Mode.VALVE_REGULATING&&accepted!=FlowControl.Mode.VALVE_CONFLICT)
                    throw new IllegalArgumentException("Invalid accepted valve mode");
                // Owner decisions P3 (a) and P4 (a) (batch 2026-11-27-port-lines-and-desalter-unit, WP3): a standing valve with no held
                // opening that its accepted mode holds CLOSED starts open where its line is not shut (ControlConstraints.shutLines).
                // Shut there, it leaves the line's regulator a dead end its junctions cannot buffer: island 1587's oil valve regulated
                // onto a feed valve still shut. No start pressure is read: the valve's end toward the line's regulator is a junction,
                // whose pressure the hydraulics decide, and a placeholder holds only the pressure of its mint. Island 1597 (batch
                // 2026-12-01-fouling-step-cold-restart) kept its feed valve shut because the column's void stood above such a
                // placeholder, and the crude valve regulated into the dead end at every attempt.
                // One of them that regulated goes on where the valves left open still get no more than their sets ({@link DeviceModes#setsHold}).
                boolean stands=constants.standing.get(edge);
                if(stands&&accepted==FlowControl.Mode.VALVE_REGULATING){if(setsHold==null)setsHold=devices.setsHold(graph,acceptedEndpointModes,new boolean[modes.size()]);stands=!setsHold;}
                if(stands||accepted==FlowControl.Mode.VALVE_CONFLICT&&Double.isNaN(heldOpenings[edge])){
                    boolean kept=accepted==FlowControl.Mode.CLOSED&&!(constants.standing.get(edge)&&Double.isNaN(heldOpenings[edge])&&!constants.shutLines.get(edge));
                    modes.set(edge,kept?accepted:FlowControl.Mode.VALVE_OPEN);continue;
                }
                if(!Double.isNaN(heldOpenings[edge]))continue;
                var start=accepted;
                // A flow valve whose target went to zero is closed: its regulation row would state a zero flow through its open line, and an open one closes at the first
                // point that converges ({@link DeviceModes#nextMode}).
                if(!valve.pressureControl()&&valve.targetMassFlow(1)==0)start=FlowControl.Mode.CLOSED;
                // Owner decision D11 (A1): one whose target lies above what a set-flow mover in its series moves starts open, the
                // mover setting the flow, as an open valve's first pass would find; the pass loop regulates again where the open line
                // passes more. Regulating there asked the mover for its target: 50 kg/s of a 10 kg/s pump stood a thousand relief
                // rises below its suction, where the thermo failed. Owner option 1 of FEED_STEP_HOLD_REVIEW.md: one whose supply holds
                // nothing ({@link InletPhase#starved}, a drained drum) starts open too, as {@link DeviceModes#openStarved} opens it in a pass.
                else if(accepted==FlowControl.Mode.VALVE_REGULATING&&!valve.pressureControl()) {
                    if(bound==null)bound=devices.moverBounds(graph);
                    var pipe=graph.pipes().get(edge);
                    if(valve.targetMassFlow(PortStreams.endDensity(model,graph.reservoirs().get(pipe.first()).state(),PortEnd.first(graph,pipe)))>bound[edge]
                            ||InletPhase.starved(graph,edge,node->false))start=FlowControl.Mode.VALVE_OPEN;
                }
                modes.set(edge,start);
            }
        }
        // The modes the model's step asks for before the start pressures close a mover ({@link #modelPass}).
        var enteredModes=onModel?List.copyOf(modes):null;
        // A mover the previous point left on its suction limit opens there where this step's suction has a vapour pressure to
        // stand at ({@link MoverSuction#suctionFloors}, the water its first node holds); one it left closed stays closed while its rise at no
        // flow ({@link MoverSuction#riseDensity}) still loses to the demand; see {@link CarriedPoint#modes}.
        // Its law states the rest, and the velocity cap is part of every line's law ({@link #saturated}).
        // Owner decision D16 A: a vapour-locked pump ({@link MoverSuction#vapourLocks}) already starts closed ({@link DeviceModes#initialModes}) and
        // the carry leaves it so; the carry reads no suction head of its own. The rise reads this solve's supply densities
        // ({@link SolveConstants}: the input graph and slice, NaN until read).
        if(carryModes)for(int i=0;i<modes.size();i++) {
            var pipe=graph.pipes().get(i);
            if(!(pipe.control() instanceof FlowControl.Mover pump)||pump.targetVolumeFlow()==0||suctions.vapourLocked(i))continue;
            var carried=carry.modes().get(i);
            double band=DeviceModes.shutoffBand(Math.max(graph.reservoirs().get(pipe.first()).state().pressure(),graph.reservoirs().get(pipe.second()).state().pressure()),NEWTON_TOLERANCE);
            if(carried==FlowControl.Mode.PUMP_SUCTION_LIMIT&&suctions.suctionLimitPressure(graph,i,0)<Double.POSITIVE_INFINITY)
                modes.set(i,carried);
            else if(carried==FlowControl.Mode.CLOSED&&!(devices.shutoffMargin(graph,i)>band))
                modes.set(i,carried);
        }
        // A connection closed to all transport before the solve starts is in the active-set state the pass-by-pass closure
        // produces, actuator included: an actuator left on its setpoint across a closed edge is a second equation for a
        // flow the closure has decided, and on a junction whose other edges are closed the factorization is singular.
        boolean[] boundaryClosed=new boolean[graph.pipes().size()];
        for(int i=0;i<boundaryClosed.length;i++)if(graph.pipes().get(i).effectiveBlockedDirections()==3) {
            boundaryClosed[i]=true;
            if(!(graph.pipes().get(i).control() instanceof FlowControl.Passive))modes.set(i,FlowControl.Mode.CLOSED);
        }
        // Decision D6: a pump or compressor refused for this slice because its supply is the wrong phase is closed for the
        // whole solve like a connection blocked both ways (its flow is exactly zero, no pass reopens it, nothing reaches
        // its discharge through it), and holds the mode INLET_WRONG_PHASE, which the carry never restates; see
        // {@link #refusedInlets}.
        boolean[] refused=refusedInlets(inputGraph,carryModes,dt);
        for(int i=0;i<refused.length;i++)if(refused[i]){boundaryClosed[i]=true;modes.set(i,FlowControl.Mode.INLET_WRONG_PHASE);}
        // A run the interval solver reopened is exempt from the start-of-solve closures of this one solve; the pass loop
        // may still close it on a converged point. See {@link #reopenable}.
        boolean[] keep=null;
        if(!keepOpen.isEmpty()&&!rateOnly){var ids=identitiesOf(graph);keep=new boolean[ids.size()];for(int i=0;i<keep.length;i++)keep[i]=keepOpen.contains(ids.get(i));keepOpen=Set.of();}
        keep=devices.suppliesOfOpening(graph,modes,boundaryClosed,keep);
        closures.closeDeadHeads(graph,boundaryClosed,keep);
        balanceLawFlows=null;var beforeStart=boundaryClosed.clone();
        if(needsBalance(graph)) {
            // Owner decision of 2026-10-19 (junction seeding): a solve without a carried point ({@link #carriedPoint}) starts from
            // the island's quasi-steady balance ({@link BalanceStart#balanceStart}), the pump modes it decides included: the cold rate seed's
            // rate solve, whose converged point then starts the step (the plan's fallback), and a step whose rate seed failed.
            // A point carried from a solve on other states is dropped; the pass loop carries within the solve.
            relieveSealedPockets(graph,modes,boundaryClosed);
            BalanceStart.Start start;
            if(balanceFor==inputGraph&&balanceCache!=null&&Arrays.equals(balanceClosedFor,boundaryClosed))start=balanceCache;
            else{start=balancedOnSets(graph,modes,boundaryClosed,keep,checkpoint);balanceFor=inputGraph;balanceCache=start;balanceClosedFor=boundaryClosed.clone();}
            graph=start.graph();balanceLawFlows=start.lawFlows();
            for(int i=0;i<modes.size();i++)modes.set(i,start.modes().get(i));
            carry=carry.withoutFlows();
            for(int i=0;i<boundaryClosed.length;i++)if(start.closed()[i])boundaryClosed[i]=true;
        }
        closures.closeIllegalStarts(graph,modes,boundaryClosed,keep);
        // The connections closed on the pressures this solve starts from; a valve that opens takes back those of its line ({@link OneWayClosures#reopenLine}).
        boolean[] startClosed=boundaryClosed.clone();for(int i=0;i<startClosed.length;i++)startClosed[i]&=!beforeStart[i];
        OneWayClosures.openSealedOutlets(graph,startClosed,boundaryClosed,modes);
        // Owner decision D58: a running mover with a sealed side carries nothing and starts closed.
        relieveSealedPockets(graph,modes,boundaryClosed);
        // The species this island can carry, and the trial states built from them, are read off the connections this pass
        // leaves open, so they are stated after the closure above: a connection the closure has taken delivers nothing,
        // and an entry trace seeded behind it for a component only it could bring puts an unknown on a nonnegativity
        // boundary whose only root is zero, which refused the whole Newton step ({@link OneWayClosures#closeDeadHeads}).
        var reachable=reachableComponents(graph,boundaryClosed);
        // The fittings that end the step full ({@link PhaseActiveSet#full}); at first those the step before left standing, null while there is none.
        ConservativeTransport.Emptying[] full=rateOnly?null:phaseSet.standing(graph,dt);boolean[] settled=new boolean[graph.reservoirs().size()];var stoodOn=new PhaseActiveSet.Overtaken[settled.length];emptyings=full;
        var seeded=seeding.initialPhaseSeeds(graph,dt,checkpoint,reachable,modes,boundaryClosed);var seeds=seeded.states();
        // The placeholders this solve has taken (null while none): the carried points it writes stand on them (CarriedPoint#taken).
        boolean[] taken=seeded.graph()==null?null:new boolean[graph.reservoirs().size()];
        var takes=new TakeLedger(graph.reservoirs().size());
        graph=adopt(graph,graph,seeded,inputStates,taken,takes);
        var seen=new HashMap<PassKey,PassRecord>();
        // Constant for this solve: every pass keys on the same graph identity and component support.
        var pipeIdentities=identitiesOf(graph);int pipesHash=pipeIdentities.hashCode();
        long[] nodeIds=nodeIds(graph);byte[] kinds=new byte[nodeIds.length];
        for(int i=0;i<kinds.length;i++)kinds[i]=(byte)graph.reservoirs().get(i).kind().ordinal();
        boolean[] componentMask=componentMask(graph);
        // Components this solve has reactivated, per node. Reactivation is monotone within one solve
        // - a later pass's seed may not undo it - which is what keeps the support half of the cycle
        // key monotone and the pass sequence finite; demotion happens at the next solve's seed.
        boolean[][] promoted=new boolean[seeds.size()][];
        // Decision D34 with A85: the phases (phaseCode bits) the trace rule removed at each node in this solve, those a
        // node's own split refused at a converged point (the D26 amendment) and those the pass after a proposal refuted
        // (owner decision D39 B, {@link Proposal}). Monotone within the solve: the phase correction does not give such a
        // phase back, else a condensate just below the trace share is folded, the gas left behind is cooler, its flash
        // condenses more than the share again, and the pass sequence repeats (1.0e-9 folded, 2.4e-9 given back).
        int[] foldedPhases=new int[seeds.size()];
        // The phases a pass emptied at a fitting and the passes after it do without ({@link StepEquations.PhaseLeaves}). Not of the record above: the check of a
        // converged point may give such a phase back; it stands from there on, and no later pass of the solve ends for it ({@link PhaseActiveSet#givenBack}), so each
        // phase of a fitting is struck and given back once at most. A strike is a guess until a pass converges without the phase: the first pass that fails before that
        // gives back all that was struck since, each fitting from {@code beforeStrike}, where the first struck pass began. A fitting that is nearly all water, held as
        // gas by one trial, has no root without its water. Waiting for the converged point's phase check instead gave phases back to passes that failed for a reason of
        // their own after a valve had moved, and cost the hydrogen network several times the work.
        int[] struck=new int[seeds.size()],standing=new int[seeds.size()];
        List<FluidThermodynamics.State> beforeStrike=null;
        // The pump the last converged pass took off its suction limit onto its law, -1 for none ({@link DeviceModes#cavitates}).
        int offLimit=-1;
        // Owner decision D39 B: the phase the last converged point's check added to one node, until a pass converges again.
        Proposal proposal=null;
        int maximumPasses=Math.min(512,16+2*graph.reservoirs().size()+2*graph.pipes().size());
        // Decision D54: the vessels this solve has found running dry within the step (a failed Newton drove what they hold to
        // nothing); each pass solves them as junctions holding their stock (emptyingGraph), null while there is none.
        // A vessel a converged pass has confirmed as emptying is not released again within the solve ({@link PhaseActiveSet#keptEmptying}).
        var original=graph;boolean[] emptying=null,emptied=new boolean[graph.reservoirs().size()],flashedNodes=new boolean[graph.reservoirs().size()],relaid=new boolean[graph.reservoirs().size()];
        // Owner decision of 2026-11-10 (option A, batch 2026-11-10-custom-shader-system): the connections at a void or generator
        // end this solve has restarted in their allowed direction ({@link OneWayClosures#allowedRestart}), and how many restarts it took.
        boolean[] restarted=new boolean[graph.pipes().size()];int restarts=0;
        // What ran back into each supply when full fittings were last told to keep it ({@link PhaseActiveSet#untaken}).
        double[] ranBack=new double[graph.pipes().size()];Arrays.fill(ranBack,Double.POSITIVE_INFINITY);
        // The one-way ends a converged point of this solve shut, each with the mode it had: a new statement of the step takes them back.
        var shutHere=new FlowControl.Mode[graph.pipes().size()];
        // The flow valves a failed pass has opened in this solve ({@link DeviceModes#openFailedRegulators}).
        // The pressure valves a failed pass has shut in this solve ({@link DeviceModes#shutReversed}).
        boolean[] shutOnFailure=new boolean[graph.pipes().size()],liftedOnFailure=new boolean[graph.pipes().size()];
        boolean filledOnFailure=false,fillFirst=fillsFirst&&!rateOnly,filledLine=false;if(!rateOnly)fillsFirst=false;
        // A try that needed the empty line behind a starting pump filled was refused for its size: the next one fills it before its first pass.
        if(fillFirst) {
            filledOnFailure=true;
            var point=new StepEquations(this,model,graph,dt,modes,boundaryClosed,seeds,reachable,supports(graph,seeds,reachable,promoted),pipeIdentities,checkpoint,new PassStart(null,false,seeded.flashRestated()));
            var filled=seeding.startedPumps(graph,seeds,Arrays.copyOfRange(point.initial(),point.edgeOffset,point.edgeOffset+graph.pipes().size()),modes,boundaryClosed,dt,checkpoint);
            if(filled!=null) {
                if(taken==null)taken=new boolean[original.reservoirs().size()];
                original=adopt(original,graph,filled,inputStates,taken,takes);graph=original;
                seeds=filled.states();seeded=filled;filledLine=true;
            }
        }
        boolean[] openedOnFailure=new boolean[graph.pipes().size()],unstalled=new boolean[graph.reservoirs().size()];
        // What the next pass's start point is handed (S-03): the first pass the junctions the seeds restated; each pass consumes it.
        var passStart=new PassStart(null,false,seeded.flashRestated());
        // The point this solve entered its passes with (the step's start: none, the committed stand-in or the previous step's
        // end); a pass that carries another is this solve's own (see the carry after the converged point's flows).
        final CarriedPoint entered=carry;
        for(int pass=0;pass<maximumPasses;pass++) {
            checkpoint.run();tally.pass();SolverDiagnostics.count(SolverDiagnostics.activeSetPasses);if(flowValveSolve)SolverDiagnostics.count(SolverDiagnostics.flowValvePasses);
            graph=emptying==null?original:PhaseActiveSet.emptyingGraph(original,emptying);emptyings=phaseSet.emptyings(original,emptying,full,dt);
            // New for each pass: the keys of the passes before hold theirs ({@link WorkspaceKey}).
            kinds=new byte[nodeIds.length];for(int i=0;i<kinds.length;i++)kinds[i]=(byte)graph.reservoirs().get(i).kind().ordinal();
            // Decision D34: the phases a pass is laid out for are the flash's, decided here once per pass and never inside a
            // residual or a Jacobian probe; a seed taken from a converged point of an earlier pass may still hold a phase its
            // Newton drove below the trace share.
            seeds=phaseSet.foldedSeeds(graph,seeds);
            // Not from a failed pass's iterate, which no stream need hold: such a pass keeps the curves it had.
            if(!rateOnly&&failures==0)startingDonors(graph,seeds);
            // A junction owns stock like a vessel: it keeps the undirected composition basis
            // {@link #reachableComponents} gives every node and its own state as its seed.
            // A dry vessel (decision D54: empty, nothing laid out for it yet) has its own code: it carries no unknowns.
            int[] phases=new int[seeds.size()];for(int i=0;i<phases.length;i++)phases[i]=dry(graph.reservoirs().get(i),seeds.get(i))?DRY:phaseCode(seeds.get(i));
            byte[] modeCodes=new byte[modes.size()];for(int i=0;i<modeCodes.length;i++)modeCodes[i]=(byte)modes.get(i).ordinal();
            var supports=supports(graph,seeds,reachable,promoted);
            var origin=new PassOrigin(carry,seeds,balanceLawFlows,passStart);
            var equations=new StepEquations(this,model,graph,dt,modes,boundaryClosed,seeds,reachable,supports,pipeIdentities,checkpoint,passStart);passStart=PassStart.NONE;
            if(onModel) {
                if(taken!=null||filledLine)throw noModelStep("an empty line is first reached");
                return modelPass(graph,dt,modes,enteredModes,boundaryClosed,seeds,reachable,supports,equations,pipeIdentities,nodeIds,inputStates,full,settled,checkpoint);
            }
            // Valves that regulate every flow of a set of junctions, and do not balance: no root, whatever the pass starts from.
            if(devices.levelHasNoRoot(equations,modes,boundaryClosed,startClosed)){if(flowValveSolve)SolverDiagnostics.count(SolverDiagnostics.valveFailureOpenings);passStart=origin.start();continue;}
            // A phase the last converged point's check proposed is not struck: the pass laid out with it goes to its end, which is what confirms or refutes it (D39 B, below).
            equations.standing=standing;
            if(proposal!=null){equations.standing=standing.clone();equations.standing[proposal.node()]|=proposal.phases();}
            // The active-set state is what varies between passes, so the structure key is also the cycle key: repeating one
            // means the pass sequence cannot make progress. The frozen junction donors, the phase-port segments and the static
            // columns belong to it for the same reason the modes do: they decide which equations this pass states (see
            // {@link PassKey}).
            var structure=new WorkspaceKey(0,nodeIds,kinds,pipeIdentities,pipesHash,phases,componentMask,supportCodes(supports),modeCodes,boundaryClosed.clone(),equations.junctionDonorFirst,equations.gasAlone);
            var passKey=new PassKey(structure,equations.segmentCodes(),equations.columnCodes(),PhaseActiveSet.verdicts(foldedPhases,standing),proposal==null?-1:proposal.node(),proposal==null?0:proposal.phases(),restarts);
            // Hold fix 4 of 2026-11-24 (bundled seed 116): a repeated key is a cycle only where its earlier pass converged or this
            // one starts from where that one started (PassRecord); a failed pass gave no verdict on its active set.
            var passRecord=seen.get(passKey);
            if(passRecord==null)seen.put(passKey,passRecord=new PassRecord(origin));
            else if(!passRecord.solvedAgainFrom(origin))throw new SparseNewton.Nonconvergence("Phase/device active-set cycle");
            var key=new WorkspaceKey(Double.doubleToLongBits(dt),nodeIds,kinds,pipeIdentities,pipesHash,phases,componentMask,structure.supports,modeCodes,structure.boundaryClosed,structure.junctionDonors,structure.gasAlone);
            var workspace=workspaces.get(key);
            SolverDiagnostics.count(workspace==null?SolverDiagnostics.workspaceBuilds:SolverDiagnostics.workspaceReuses);
            if(workspace==null){if(workspaces.size()>=4)workspaces.remove(workspaces.keySet().iterator().next());var previous=structures.get(structure);workspace=previous==null?new SparseNewton.Workspace(ownership):previous.forkPreconditioner();workspaces.put(key,workspace);}
            if(structures.size()>=4&&!structures.containsKey(structure))structures.remove(structures.keySet().iterator().next());structures.put(structure,workspace);
            SparseNewton.Result numerical;
            // One tolerance for every island: a taut vessel's rows carry the precision its pressure needs as weights in the
            // norm the Newton converges on (owner decision D12, {@link StepEquations#rowWeights}), in place of the tenth of
            // the tolerance a small headspace used to impose on the whole island.
            double tolerance=NEWTON_TOLERANCE;
            try{numerical=SparseNewton.solve(equations,equations.initial(),new SparseNewton.Settings(SparseNewton.ITERATIONS,tolerance,1e-6,24),checkpoint,workspace);}
            // Batch 2026-12-23-test-world-hydroprocessing, fault 43: a refusal that leaves the Newton is its first evaluation's (a
            // trial's or a column's only backtracks). The start asks a node for a liquid the equation of state does not have: a drum
            // of hydrogen reached by its first oil converged, the oil's heavy components held out of the gas, on 3.8 mol of a "liquid"
            // 99 % hydrogen, and the components let back into the gas left that liquid hydrogen alone. Such a node starts at the flash
            // of what it holds, once in a solve ({@link PhaseActiveSet#rootless}).
            catch(com.wormzjl.icheme.science.fluid.thermo.HydrocarbonModel.RootAbsent absent) {
                var laid=phaseSet.rootless(graph,seeds,equations.rootless(),relaid,checkpoint);
                if(laid==null){if(beforeStrike==null)throw absent;laid=PhaseActiveSet.unstruck(seeds,beforeStrike,struck,standing);beforeStrike=null;passStart=origin.start();}
                seeds=laid;continue;
            }
            catch(StepEquations.PhaseLeaves leaves) {
                SolverDiagnostics.count(SolverDiagnostics.phasesLeft);
                for(int i=0;i<struck.length;i++)struck[i]|=leaves.phases[i];
                // From where the pass began: the point that emptied the phase is a trial, and can stand far from any state the fitting takes (steam at 1 kPa).
                if(beforeStrike==null)beforeStrike=seeds;
                seeds=phaseSet.without(seeds,leaves.phases);passStart=origin.start();continue;
            }
            catch(SparseNewton.Nonconvergence failure) {
                tally.failed();
                if(beforeStrike!=null){seeds=PhaseActiveSet.unstruck(seeds,beforeStrike,struck,standing);beforeStrike=null;passStart=origin.start();continue;}
                if(failure.lastVariables()==null)throw failure;
                if(goesOn&&++failures>failuresAllowed)throw failure;
                double[] trialFlows=Arrays.copyOfRange(failure.lastVariables(),equations.edgeOffset,equations.edgeOffset+graph.pipes().size());
                // The empty line behind a pump that starts in this step is filled, once in a solve ({@link StartSeeds#startedPumps}).
                if(!rateOnly&&!filledOnFailure) {
                    filledOnFailure=true;var filled=seeding.startedPumps(graph,seeds,Arrays.copyOfRange(equations.initial(),equations.edgeOffset,equations.edgeOffset+graph.pipes().size()),modes,boundaryClosed,dt,checkpoint);
                    if(filled!=null) {
                        if(taken==null)taken=new boolean[original.reservoirs().size()];
                        original=adopt(original,graph,filled,inputStates,taken,takes);
                        seeds=filled.states();passStart=new PassStart(null,false,filled.flashRestated());filledLine=true;continue;
                    }
                }
                // A pressure valve whose set asks for gas back is shut before any flow valve is taken for what has no root.
                if(DeviceModes.shutReversed(graph,modes,boundaryClosed,trialFlows,shutOnFailure)){SolverDiagnostics.count(SolverDiagnostics.reversedValvesShut);continue;}
                // Junctions between regulating flow valves alone, whose set flows do not balance, have no root: one valve stands open.
                if(devices.openForLevel(equations,failure.lastVariables(),modes,boundaryClosed,startClosed)){if(flowValveSolve)SolverDiagnostics.count(SolverDiagnostics.valveFailureOpenings);continue;}
                // Where they balance, a pocket's pressure past the set of a shut pressure valve opens it.
                if(DeviceModes.liftForLevel(graph,()->equations.states(failure.lastVariables()),modes,boundaryClosed,startClosed,liftedOnFailure))continue;
                // Owner decisions D59 (4) and D14: a pump whose law pulled its suction below the vapour pressure of the liquid
                // it draws cavitates; the pass is solved again with it on its suction limit.
                if(devices.cavitates(equations,failure.lastVariables(),modes,boundaryClosed,tolerance,offLimit))continue;
                // Batch 2026-11-10-rigid-reservoir: a rigid vessel holding no gas whose draw the iterate holds below its
                // vapour pressure flashes; the pass is solved again with it laid out at its fixed-volume equilibrium.
                var flashed=phaseSet.flashes(equations,failure.lastVariables(),seeds,flashedNodes,checkpoint);
                if(flashed!=null){seeds=flashed;continue;}
                // Decision D54: a vessel the failed iterate drained to nothing runs dry within the step. Its end state has no
                // contents, so the pass laid out with them has no root (every step size fails the same way); it is solved
                // again with the vessel as a junction holding its stock, which ends the step empty (emptyingGraph).
                // The junction is laid out on its stock, the vessel's own start state (stockSeeds), not on what the failed
                // passes folded out of it.
                var drained=equations.runsDry(failure.lastVariables(),emptying);
                if(drained!=null){seeds=PhaseActiveSet.stockSeeds(original,seeds,drained,emptying);emptying=drained;continue;}
                // Owner option 1 of FEED_STEP_HOLD_REVIEW.md: a regulating flow valve fed only by vessels that hold nothing or that
                // this pass runs dry cannot hold a target above what reaches it; its regulation row has no root at any step size
                // (a drained level-loop drum held its island at residual = the valve's flow). It is solved again open, passing
                // what reaches it; the converged open point regulates again where it passes more than the target.
                if(DeviceModes.openStarved(original,modes,emptying)){if(flowValveSolve)SolverDiagnostics.count(SolverDiagnostics.valveFailureOpenings);continue;}
                // A point the Newton never reached is not read as evidence about this pass's frozen junction donors or the
                // junction basis they state (unlike the converged tests below): a diverged trial's flow sign handed a
                // junction the tank's nitrogen as a seeded trace nothing delivers, and every swept pressure lost an interval
                // by it (a tank settled at 399999.99971 Pa went to 399998.24 Pa). Owner decisions D28 A' and D39: the same
                // holds for its phases; the iterate's check folds what the iterate empties and proposes nothing.
                var iterate=equations.states(failure.lastVariables());
                // Owner decision D39 B: the iterate is read for one thing more, the solve's own proposal. This pass is the
                // network's closure of the layout the last converged point's check proposed, and a proposed phase it drives
                // to nothing (vanishing from the proposal's seed, FluidThermodynamics.vanishing) is refuted: the pass is
                // solved again from the point it was proposed at, the node laid out without it, and the refusal recorded
                // (a tank on its bubble point proposed 3.4e-6 of its moles as vapour and stalled at every step size).
                if(proposal!=null) {
                    int refuted=proposal.phases()&FluidThermodynamics.collapsing(proposal.seed(),iterate.get(proposal.node()),PhaseActiveSet.rigid(graph.reservoirs().get(proposal.node())),PhaseActiveSet.open(graph.reservoirs().get(proposal.node())));
                    if(refuted!=0){foldedPhases[proposal.node()]|=refuted;phasesRefused.add(graph.reservoirs().get(proposal.node()).id());SolverDiagnostics.count(SolverDiagnostics.phaseRefusals);seeds=proposal.point();proposal=null;continue;}
                }
                var changedSeeds=phaseSet.foldedIterate(graph,seeds,iterate);
                // A flow valve that the iterate asks to pump is opened first, from this pass's own point (fault 96).
                if(changedSeeds!=null&&devices.openPumping(graph,modes,boundaryClosed,openedOnFailure,iterate)){tally.openedShort();if(flowValveSolve)SolverDiagnostics.count(SolverDiagnostics.valveFailureOpenings);continue;}
                // Decision D11: a phase a vessel's ports draw at their full capacity leaves the vessel within the step; a
                // pass whose seed still holds it may have no root (see drainedSeeds).
                if(changedSeeds==null)changedSeeds=equations.drainedSeeds(checkpoint);
                // Batch 2026-12-22-test-world-vacuum-unit: where nothing else changed and the iterate drove a junction of a flow
                // valve's line to the box's pressure floor, the valve asked for more than the line carries full of liquid; it
                // regulates what the line carries (LineCapacity). The restart is counted in the pass's key: its modes may be the same.
                if(changedSeeds==null) {
                    var carried=lines.throttle(equations,modes,boundaryClosed,seeds,iterate,trialFlows,checkpoint);
                    if(carried!=null){balanceLawFlows=carried.flows();seeds=carried.seeds();restarts++;passStart=new PassStart(null,true,null);continue;}
                }
                // Batch 2026-11-26-liquid-high-point (c1): where nothing else changed, a junction laid out without a vapour that
                // the iterate drove to the box's pressure floor has no root as a liquid (a line's high point that its down leg
                // pulls below the vapour pressure). It is laid out with its vapour at the root of its own balance under its
                // bubble pressure, its connections restarted there, once per node per solve (StartSeeds.bubbleFlashes;
                // flashedNodes holds the rigid vessels' flashes too).
                if(changedSeeds==null) {
                    var bubbled=seeding.bubbleFlashes(equations.graph,equations.modes,equations.boundaryClosed,seeds,iterate,flashedNodes,checkpoint);
                    if(bubbled!=null){seeds=bubbled.states();passStart=new PassStart(null,false,bubbled.flashRestated());continue;}
                }
                // Option B of VALVE_HOLD_TRACE.md (batch 2026-11-16-review-plant-sizing): where nothing else changed, a flow valve
                // regulating in this pass is solved open, once per solve; asked for more than its line passes it has no root.
                // The regulated pass that failed has not been decided (a column outlet's valve planned from 2 kg/s down to 0.148
                // kg/s started from the old plan's flows and stalled with its void line reversed): the open pass may hand it back
                // to regulation from its own point or the balance's, a new start for its key (PassRecord).
                // Fault 58 of batch 2026-12-23-test-world-hydroprocessing: a fitting whose phases' equilibrium Newton stalled on starts
                // again from its own flash (PhaseActiveSet.stalled), before a flow valve is taken for what has no root.
                // A pass of its own key, as an allowed restart is: under the failed pass's it would take the one retry that key has.
                if(changedSeeds==null){changedSeeds=phaseSet.stalled(equations,failure.lastVariables(),seeds,unstalled,checkpoint);if(changedSeeds!=null)restarts++;}
                // The valve that is short is opened first: its line brings less than its set, so the iterate has its inlet under its
                // outlet. Every other valve goes on regulating. A network of four units had one such valve, a column's feed asked for
                // 30 kg/s, and all 16 opened with it, a let-down from 142 bar to 6 among them; no step size passed that point.
                if(changedSeeds==null&&devices.openPumping(graph,modes,boundaryClosed,openedOnFailure,iterate)){tally.openedShort();if(flowValveSolve)SolverDiagnostics.count(SolverDiagnostics.valveFailureOpenings);continue;}
                if(changedSeeds==null&&DeviceModes.openFailedRegulators(original,modes,openedOnFailure,failuresAllowed==SHORT_FAILURES)){tally.openedAll();if(flowValveSolve)SolverDiagnostics.count(SolverDiagnostics.valveFailureOpenings);continue;}
                if(changedSeeds==null)throw new SparseNewton.Nonconvergence(failure.getMessage()+"; active-set pass="+pass,failure.lastVariables(),failure.phaseHold());
                seeds=changedSeeds;continue;
            }
            // A pass that converges ends the proposal it was laid out with (D39 B): the network's closure kept it.
            proposal=null;passRecord.converged=true;failures=0;beforeStrike=null;offLimit=-1;
            double[] x=numerical.variables();var states=equations.states(x);double[] flows=new double[graph.pipes().size()],heads=new double[flows.length];
            // The edge unknowns are the law flows; the transported flows are their saturation at the caps (saturated).
            double[] lawFlows=Arrays.copyOfRange(x,equations.edgeOffset,equations.edgeOffset+flows.length);
            // The converged Newton point is not phase-checked here: the reconstructed point below, which an accepted step
            // commits, is, and the two agree to the Newton tolerance (checking both cost 43 % of a flowing island's wall
            // time). The reactivation asks the same stability question per component of the frozen trace support.
            if(reactivate(equations,states,promoted)>0){seeds=states;continue;}
            // Decision D54: an emptying vessel whose outlet pressure the converged point puts above the ambient does not run
            // dry (what reaches it is more than its outlets take at the ambient): it holds contents at the step's end and is
            // solved again as the vessel it is, unless an earlier converged pass of this solve has confirmed it emptying.
            if(emptying!=null){var kept=PhaseActiveSet.keptEmptying(original,states,emptying,emptied);if(kept!=null){emptying=kept;continue;}}
            boolean changed=false;int illegalDirection=-1,deviceChange=-1,pressureEntry=-1,reversed=-1;FlowControl.Mode deviceNext=null,changedFrom=null;boolean[] reopened=null;
            for(int i=0;i<flows.length;i++) {
                flows[i]=equations.flow(i,x[equations.edgeOffset+i],equations.cachedTransport);heads[i]=equations.controlOffsets[i]<0?0:x[equations.controlOffsets[i]]*1e5;
                if(boundaryClosed[i]||modes.get(i)==FlowControl.Mode.CLOSED){flows[i]=0;x[equations.edgeOffset+i]=0;lawFlows[i]=0;}
                // Decision D54: a dry end has nothing to give; an outflow from it within the forbidden-direction tolerance
                // below is no flow ({@link #outOfDryEnd}).
                var pipe=graph.pipes().get(i);
                if(flows[i]!=0&&Math.abs(flows[i])<=1e-10&&outOfDryEnd(graph,pipe,flows[i])){flows[i]=0;x[equations.edgeOffset+i]=0;lawFlows[i]=0;}
                // What the first (suction) end draws at this flow: its bulk at a BULK end, the priority stream at a phase port.
                var up=states.get(pipe.first());var suction=equations.drawn(i,0,equations.cachedTransport[pipe.first()],flows[i]);
                var mode=modes.get(i);var next=mode;
                // Of several, the one that carries most: a weak supply that swallows a header's flow draws its outlets backwards, and
                // the closure taken stands for the step (batch 2026-12-23-test-world-hydroprocessing, fault 42).
                if(!boundaryAllowed(graph,pipe,flows[i])&&Math.abs(flows[i])>1e-10){if(reversed<0&&DeviceModes.letsBack(graph,modes,boundaryClosed,i,flows[i],states))reversed=i;if(illegalDirection<0||Math.abs(flows[i])>Math.abs(flows[illegalDirection]))illegalDirection=i;continue;}
                if(boundaryClosed[i])continue;
                next=devices.nextMode(equations,x,modes,i,mode,flows[i],heads[i],states,up,suction,tolerance);
                // Owner decision of 2026-11-02 ("Lower target wins") in a series of a pressure valve and a flow regulator (batch
                // 2026-11-11-valve-followups, item 3): a flow regulator that would regulate goes before the pressure valve of its
                // series, and one that would regulate while the other regulates opens the other in its place, the change of this
                // pass ({@link DeviceModes#regulatesInSeries}).
                int[] series=constants.series;
                boolean flowEntry=next!=mode&&series!=null&&series.length==modes.size()&&series[i]>=0&&series[i]==pressureEntry&&!ControlConstraints.pressureRegulator(graph,i)&&DeviceModes.regulating(graph,i,next);
                if(next!=mode&&(deviceChange<0||flowEntry)) {
                    int other=devices.regulatesInSeries(graph,modes,i,next);pressureEntry=-1;
                    if(other<0){deviceChange=i;deviceNext=next;if(series!=null&&series.length==modes.size()&&series[i]>=0&&ControlConstraints.pressureRegulator(graph,i)&&DeviceModes.regulating(graph,i,next))pressureEntry=series[i];}
                    else if(other!=i){deviceChange=other;deviceNext=FlowControl.Mode.VALVE_OPEN;}
                    else {
                        // A pressure valve beside a running set-flow mover, which cannot stand open: it stands open in place of
                        // regulating, or reseats where its first node fell below its set pressure.
                        var stands=mode==FlowControl.Mode.CLOSED?FlowControl.Mode.VALVE_OPEN:FlowControl.Mode.CLOSED;
                        if(stands!=mode){deviceChange=i;deviceNext=stands;}
                    }
                }
            }
            // A pressure valve under its set that lets back what lies beyond it shuts before a pump leaves its suction limit: the pump is judged on the fluid that comes to it.
            if(reversed>=0&&deviceChange>=0&&modes.get(deviceChange)==FlowControl.Mode.PUMP_SUCTION_LIMIT){deviceChange=reversed;deviceNext=FlowControl.Mode.CLOSED;illegalDirection=-1;}
            // Once a pass of this solve has carried its point (a mode change, a closure, the segments, what arrives), that point
            // starts the passes after it, so each later converged pass replaces it with its own: a phase proposal after a flow
            // valve's change to regulation started from the open pass's flows (677 kg/s) on states laid out for the regulated
            // 161 kg/s, stalled with the heater's outlet reversed, and the solve repeated the open pass; island 1801 of the owner's
            // test world held for good (batch 2026-12-04-test-world-pump-control, FEED_STOP_REVIEW.md section 9). The step's own
            // start stands until then: a phase proposal on it starts from its seeds' law flows or the committed point, as before.
            // Handing every converged point on failed SlotRatioStepTest's settled tank (iteration limit at pass 2); the cause is
            // not diagnosed. A failed solve restores the carry it entered with.
            if(carry!=entered)carry=new CarriedPoint(pipeIdentities,nodeIds,inputStates,states,rateOnly,flows.clone(),lawFlows,heads.clone(),List.copyOf(modes),taken);
            // Decision A272: one active-set change per pass, a device's mode first, then a boundary closure. A boundary
            // closure is never taken back within a solve, and a forbidden direction can be the symptom of a wrong device
            // mode, so the reversible correction comes first.
            // A flow valve that gets less than its set draws the rest out of a one-way end: it opens, and the end is shut with it ({@link
            // DeviceModes#starvedBehind}). It goes before any other change, for the flows that end lends say nothing of the devices behind it.
            if(illegalDirection>=0)illegalDirection=plainBeside(graph,flows,boundaryClosed,illegalDirection);
            int starved=illegalDirection<0?-1:DeviceModes.starvedBehind(graph,modes,boundaryClosed,illegalDirection,flows);
            if(starved>=0) {
                deviceChange=-1;deviceNext=null;modes.set(starved,FlowControl.Mode.VALVE_OPEN);
                shutHere[illegalDirection]=modes.get(illegalDirection);OneWayClosures.closeBoundary(graph,illegalDirection,boundaryClosed,modes);changed=true;
            }
            if(deviceChange>=0) {
                var deviceBefore=modes.get(deviceChange);changedFrom=deviceBefore;
                if(deviceBefore==FlowControl.Mode.PUMP_SUCTION_LIMIT&&deviceNext==FlowControl.Mode.MOVER_LAW)offLimit=deviceChange;
                if(SolverDiagnostics.ENABLED&&flowValve(graph.pipes().get(deviceChange))
                        &&(deviceBefore==FlowControl.Mode.VALVE_OPEN&&deviceNext==FlowControl.Mode.VALVE_REGULATING||deviceBefore==FlowControl.Mode.VALVE_REGULATING&&deviceNext==FlowControl.Mode.VALVE_OPEN))
                    SolverDiagnostics.count(SolverDiagnostics.valveModeChanges);
                modes.set(deviceChange,deviceNext);changed=true;
                if(deviceBefore==FlowControl.Mode.CLOSED&&graph.pipes().get(deviceChange).control() instanceof FlowControl.Valve)reopened=OneWayClosures.reopenLine(graph,deviceChange,startClosed,boundaryClosed,modes);
                // Option E1 (START_HOLD_REVIEW.md): a flow valve regulating below a pump on its suction limit puts the pump on its law.
                if(deviceNext==FlowControl.Mode.VALVE_REGULATING){var dp=graph.pipes().get(deviceChange);int law=DeviceModes.lawBelowSuctionLimit(graph,modes,deviceChange,deviceNext,flows,equations.drawn(deviceChange,0,equations.cachedTransport[dp.first()],flows[deviceChange]).density());if(law>=0)modes.set(law,FlowControl.Mode.MOVER_LAW);}
                // A flow valve that opens takes the pumps its shut line held closed back onto their law.
                if(deviceBefore==FlowControl.Mode.CLOSED&&flowValve(graph.pipes().get(deviceChange)))devices.lawBehindOpening(graph,modes,boundaryClosed,deviceChange);
                // A flow valve that closes can seal a mover's side (owner decision D58). One that regulates or opens seals none: asked after its change too, the rule closed a pump
                // before a check valve that points back at it each time the valve behind regulated, the next pass opened the pump, and the search came back to its first pass
                // (batch 2026-12-25-amine-absorption, CHECK_VALVE_CUT_PLAN.md section 18).
                if(deviceNext==FlowControl.Mode.CLOSED&&flowValve(graph.pipes().get(deviceChange)))relieveSealedPockets(graph,modes,boundaryClosed);
            }
            // A passive connection showing a direction its own boundary forbids, next to a device that has just decided it
            // cannot run in its current mode, is that device's symptom: a pump held above its shutoff head pushes its whole
            // suction line backwards. {@code boundaryClosed} is never cleared within a solve, so taking the symptom first
            // pins the wrong active set for good (the closed suction edge forces the pump's flow to zero, the reverse-flow
            // test never fires again, and the pump is left running where the Newton cannot converge). The device
            // is decided first; the boundary closure waits for a pass where every device holds a mode it can.
            // Owner decision of 2026-11-10 (batch 2026-11-10-rigid-reservoir, amending A272): a boundary closure is never taken
            // back within the solve, so it is taken only on a pass whose phases stand. A converged point that shows a forbidden
            // direction is phase-checked first ({@link PhaseActiveSet#phaseCorrection}); where the check changes a node's phases the pass is
            // solved again from them. A rigid tank at the gas breakthrough of its bottom port (108.5 kPa, the void at 1 atm)
            // had its last water folded off a failed iterate; the pass after it held that water as steam, at 174 K and 67 kPa,
            // and drew from the void, and the closure stood the drain still for good, before the check that lays the water out
            // again. A bag hid it: its slack wall held the ambient there.
            if(!changed&&illegalDirection>=0) {
                var corrected=phaseSet.phaseCorrection(graph,states,checkpoint,equations.cachedPrepared,foldedPhases);
                // The correction is the solve's proposal here too (owner decision D39 B): the pass after it is the network's
                // closure of that layout and may refute it. Without the record, a junction given a trace of gas here, whose
                // pass then had no root, was folded off the failed iterate back to the active set of the converged pass, and
                // the check added the gas again: a cycle at every step size (cold seed 431, batch 2026-11-11-aqueous-solvents,
                // FINAL_LANE_2_REVIEW.md).
                if(corrected!=null){PhaseActiveSet.givenBack(corrected,struck,standing);proposal=Proposal.of(states,corrected);seeds=corrected;continue;}
                // What full fittings displace and no end takes stays in them; the end is not shut for it ({@link PhaseActiveSet#untaken}).
                var taking=phaseSet.untaken(graph,states,flows,full,illegalDirection,ranBack[illegalDirection]);
                if(taking!=null) {
                    ranBack[illegalDirection]=Math.abs(flows[illegalDirection]);full=taking;restarts++;seeds=states;
                    carry=new CarriedPoint(pipeIdentities,nodeIds,inputStates,states,rateOnly,flows.clone(),lawFlows,heads.clone(),List.copyOf(modes),taken);continue;
                }
                // Owner decision of 2026-11-10 (option A): a converged point can flow the way a void or generator end forbids
                // where the network has a second root. A rigid kettle shell boiling at 101.6 kPa into a void at 1 atm converged
                // from rest on 29 kg/s drawn from the void at 101.320 kPa; the closure held its vapour line shut for the step,
                // and the next step started from rest again, so the line stayed shut for good while the shell rose to 231 kPa.
                // Before such a closure, the pass is solved once more from the same seeds with that connection started at its
                // own law's flow on the step-start states, where that flow goes the allowed way.
                var restart=restarted[illegalDirection]?null:closures.allowedRestart(graph,illegalDirection);
                if(restart!=null){restarted[illegalDirection]=true;restarts++;passStart=new PassStart(restart,false,null);continue;}
                shutHere[illegalDirection]=modes.get(illegalDirection);OneWayClosures.closeBoundary(graph,illegalDirection,boundaryClosed,modes);changed=true;
            }
            // A confirmed emptying (keptEmptying) was decided on the network this active set states, so a mode or closure
            // change decides it again.
            if(changed)Arrays.fill(emptied,false);
            // A flow valve leaving its open pass for regulation leaves that pass's flows behind: a choked line's law flow stands on the
            // saturated law's plateau, where the full Newton step to the target crosses zero and lands further out (steam at 3.65 kg/s
            // through a valve set to 0.75: law flow 5.25, -75.9, then 48, slope 1e-11, at every step size). The regulated pass takes its
            // law flows from the balance on these modes ({@link BalanceStart#balanceStart}) and keeps its seeds' stock: a junction still holding
            // its old charge is laid out for that charge and what those flows deliver over the step ({@link StartSeeds#changedArrivals}), not
            // on the mixture the balance sends it (a liquid reaching a gas junction went singular).
            // An unconverged balance states no point of the island (VALVE_HOLD_TRACE.md of batch 2026-11-16-review-plant-sizing,
            // option C3: one left at 1 kPa behind a one-way inlet started that inlet 8.5 times past its reverse cap and the pass
            // never took a step): the regulated pass then starts from this pass's own flows, as every other change does (below),
            // each law flow past its cap at its transported flow ({@link #offPlateau}), and where that fails too the failure goes to the
            // failure branch like any other. After any device change the next pass
            // is laid out for what its flows deliver, the changed connection at the flow its new mode states (owner, 2026-11-25,
            // option (v1) of batch 2026-11-24-test-world-desalter, {@link StartSeeds#changedArrivals}, brought by batch
            // 2026-11-27-port-lines-and-desalter-unit); a placeholder that takes what they bring stands as that from here ({@link #adopt}).
            // A valve that opens, of flow or of pressure, takes this branch whatever mode it opens to (batch
            // 2026-12-23-test-world-hydroprocessing, faults 17 and 22): the pass that ends with it shut holds no flow behind it,
            // and a line's rows at no flow say nothing of the pressures that carry one. Its balance stands on the vessels' pressures at
            // that pass's end, which opened it, and on the line without the closures those pressures no longer give (reopenLine); a
            // pressure valve passes what the vessels behind it hold above its set ({@link DeviceModes#relief}). The valve's own sets
            // decide whether the balance states it; a connection of a set that did not converge keeps this pass's flow.
            // The law flows the next pass starts from: this pass's own; after a flow valve's change to regulation, each connection
            // whose law flow stands past its cap starts at its transported flow, off the plateau ({@link #offPlateau}).
            // The inverse of openStarved: a flow valve that regulates passes less than the pass that ran its vessels dry gave it, so they keep stock.
            if(emptying!=null&&deviceChange>=0&&deviceNext==FlowControl.Mode.VALVE_REGULATING&&flowValve(graph.pipes().get(deviceChange))) {
                var held=PhaseActiveSet.heldBack(original,deviceChange,emptying);
                if(held!=null) {
                    states=new ArrayList<>(states);for(int i=0;i<held.length;i++)if(emptying[i]&&!held[i])states.set(i,original.reservoirs().get(i).state());
                    emptying=held;graph=PhaseActiveSet.emptyingGraph(original,emptying);
                }
            }
            double[] startLaw=lawFlows;
            boolean opened=deviceChange>=0&&changedFrom==FlowControl.Mode.CLOSED&&deviceNext!=FlowControl.Mode.CLOSED;
            if(deviceChange>=0&&graph.pipes().get(deviceChange).control() instanceof FlowControl.Valve valve&&(opened||deviceNext==FlowControl.Mode.VALVE_REGULATING&&!valve.pressureControl())) {
                if(flowValveSolve)SolverDiagnostics.count(SolverDiagnostics.valveBalanceRestarts);
                double relieved=opened&&valve.pressureControl()&&!rateOnly?DeviceModes.relief(graph,states,modes,boundaryClosed,deviceChange,dt):Double.NaN;
                var from=opened?standing(graph,states):graph;var regulated=balance.balanceStart(from,new ArrayList<>(modes),boundaryClosed,keep,checkpoint,from,deviceChange,relieved,deviceChange);
                // Asked for more than its line passes, a flow valve has no balance at its target: it opens wide, and the line passes what it can.
                // One that passes more than its target there is not such a valve: its balance failed for another reason, and it regulates from this
                // pass's own flows, as every other change does. A stripper's steam valve, set for 0.7 g/s, started at 13 kg/s, and no pass from
                // there had a root at any step size (batch 2026-12-23-test-world-hydroprocessing, fault 104).
                if(opened&&!valve.pressureControl()&&!regulated.balanced()[deviceChange]&&deviceNext==FlowControl.Mode.VALVE_REGULATING) {
                    var modesWide=new ArrayList<>(modes);modesWide.set(deviceChange,FlowControl.Mode.VALVE_OPEN);
                    var wide=balance.balanceStart(from,modesWide,boundaryClosed,keep,checkpoint,from,-1,Double.NaN,deviceChange);
                    var pipe=graph.pipes().get(deviceChange);
                    double target=lines.target(deviceChange,valve,PortStreams.endDensity(model,states.get(pipe.first()),PortEnd.first(graph,pipe)));
                    if(!(wide.balanced()[deviceChange]&&wide.transported()[deviceChange]>target))regulated=wide;
                }
                if(regulated.balanced()[deviceChange]){
                    if(opened) {
                        // A valve that cannot hold its set stands open in the balance; the pass takes that mode with its flows.
                        if(regulated.modes().get(deviceChange)!=FlowControl.Mode.CLOSED)modes.set(deviceChange,regulated.modes().get(deviceChange));
                        var again=boundaryClosed.clone();closures.closeIllegalStarts(regulated.graph(),modes,again,keep);
                        for(int e=0;e<again.length;e++)if(reopened[e]&&(again[e]||regulated.closed()[e]))OneWayClosures.closeBoundary(graph,e,boundaryClosed,modes);
                        OneWayClosures.openSealedOutlets(graph,startClosed,boundaryClosed,modes);
                    }
                    balanceLawFlows=opened?regulated.lawFlows().clone():offPlateau(regulated.lawFlows(),regulated.transported());for(int e=0;e<balanceLawFlows.length;e++)if(!regulated.balanced()[e])balanceLawFlows[e]=lawFlows[e];
                    // Its flows and its pressures are one point: behind a valve that was shut the fittings stand where the balance has them,
                    // not where that pass left them, and a line at its cap keeps the law flow of those pressures. A 25 mm fitting at 1 bar,
                    // laid out for the 0.22 kg/s it passes at 16, had no step in reach.
                    var laidOut=states;boolean[] balanced=null;
                    if(opened){laidOut=new ArrayList<>(states);balanced=new boolean[states.size()];for(int i=0;i<balanced.length;i++)if(regulated.stated()[i]&&regulated.settled()[i]){laidOut.set(i,regulated.graph().reservoirs().get(i).state());balanced[i]=true;}}
                    var laid=seeding.changedArrivals(graph,laidOut,balanceLawFlows,-1,balanced,modes,boundaryClosed,dt,checkpoint);
                    seeds=laid.states();passStart=new PassStart(null,true,laid.flashRestated());
                    // A vessel that holds nothing is laid out from the flows a pass converged to (below), not from the balance's.
                    if(opened){var kept=new ArrayList<>(seeds);for(int i=0;i<kept.size();i++)if(equations.dry[i])kept.set(i,graph.reservoirs().get(i).state());seeds=kept;}
                    if(laid.graph()!=null){if(taken==null)taken=new boolean[original.reservoirs().size()];original=adopt(original,graph,laid,inputStates,taken,takes);}
                    carry=carry.withModes(List.copyOf(modes));continue;
                }
                startLaw=offPlateau(lawFlows,flows);
            }
            if(changed){
                seeds=states;
                if(deviceChange>=0){var laid=seeding.changedArrivals(graph,states,startLaw,deviceChange,null,modes,boundaryClosed,dt,checkpoint);seeds=laid.states();if(laid.flashRestated()!=null)passStart=new PassStart(null,false,laid.flashRestated());
                    if(laid.graph()!=null){if(taken==null)taken=new boolean[original.reservoirs().size()];original=adopt(original,graph,laid,inputStates,taken,takes);}}
                carry=new CarriedPoint(pipeIdentities,nodeIds,inputStates,states,rateOnly,flows.clone(),startLaw,heads.clone(),List.copyOf(modes),taken);continue;
            }
            // Decision D11: the phase-port segments this pass froze must be the ones its own converged flows land in
            // (which phases a port draws at its capacity and which one carries the rest); otherwise the pass is solved
            // again, starting from these flows, under the segments they decide (see PhaseDraw). Like an active-set change,
            // and the cycle key carries the segments, so the sequence stays finite. An island without a phase port has none.
            if(equations.segmentsMoved(flows,lawFlows)){seeds=states;carry=new CarriedPoint(pipeIdentities,nodeIds,inputStates,states,rateOnly,flows.clone(),lawFlows,heads.clone(),List.copyOf(modes),taken);continue;}
            // What each phase-port outflow drew, phase by phase, at these flows on this candidate: the reconstruction books it
            // and the transfer samples it (decision D11).
            var draws=equations.draws(flows,states);
            // Decision D54: a dry vessel this pass's flows reach is laid out from what they deliver ({@link StartSeeds#arrivingPhases}), the
            // phases they draw included (what the booking books), and the pass is solved again, its end the step's implicit end
            // like every vessel's. The start flows may miss it: a rate
            // point carries none into a vessel it left dry, and the booking below states the delivered LNG at the tank's own
            // 298 K, as vapour, from which no closure reaches a liquid's enthalpy (cold seeds 181 and 397 stalled at 47 K at
            // every step size, down to 1e-21 s).
            // A placeholder this pass's flows reach takes what they bring the same way ({@link StartSeeds#taken}, (z4) of batch
            // 2026-11-26-liquid-high-point, brought by batch 2026-11-27-port-lines-and-desalter-unit): the step's start flows
            // bring nothing into the line behind a pump that starts in the step, and the pass carried the placeholder's ambient
            // nitrogen, compressed to 500 to 730 kPa, into the vessel downstream.
            if(!rateOnly&&(PhaseActiveSet.anyDry(equations)||graph.reservoirs().stream().anyMatch(node->node.junction()&&node.inventory().placeholder()))) {
                var point=new ArrayList<>(states);for(int i=0;i<point.size();i++)if(equations.dry[i])point.set(i,seeds.get(i));
                var arrived=seeding.arrivingPhases(graph,point,lawFlows,draws,true,modes,boundaryClosed,dt,checkpoint);
                if(arrived.states()!=point){
                    seeds=arrived.states();passStart=new PassStart(null,false,arrived.flashRestated());
                    carry=new CarriedPoint(pipeIdentities,nodeIds,inputStates,states,rateOnly,flows.clone(),lawFlows,heads.clone(),List.copyOf(modes),taken);
                    if(arrived.graph()!=null) {
                        // The placeholders that took what reached them stand at the pressures of the ambient this pass carried
                        // (the nitrogen compressed to 500 to 730 kPa): the line is laid out afresh, and its next pass starts from
                        // the balance on what they took, as a solve with no carried point does (BalanceStart#balanceStart).
                        if(taken==null)taken=new boolean[original.reservoirs().size()];
                        original=adopt(original,graph,arrived,inputStates,taken,takes);
                        var adopted=emptying==null?original:PhaseActiveSet.emptyingGraph(original,emptying);
                        var start=balance.balanceStart(adopted,new ArrayList<>(modes),boundaryClosed,keep,checkpoint);
                        if(start.converged()) {
                            var restated=new ArrayList<>(seeds);
                            for(int i=0;i<restated.size();i++)if(adopted.reservoirs().get(i)!=graph.reservoirs().get(i)&&start.stated()[i])restated.set(i,start.graph().reservoirs().get(i).state());
                            balanceLawFlows=start.lawFlows();seeds=restated;passStart=new PassStart(null,true,null);
                        }
                    }
                    continue;
                }
            }
            var projection=ConservativeTransport.reconstruct(graph,states,flows,heads,dt,model,checkpoint,transport,rateOnly,draws,equations.supports,emptyings,equations.releases,equations::bookedHeat,equations::moverPower);
            // Decision D54: what the booking fills past the bag's resolution though the flows delivered nothing at it (the
            // delivered amounts stated warmer) is laid out from that state.
            if(PhaseActiveSet.filled(equations,projection)){seeds=projection.states();continue;}
            // Hold class E3: a node this pass solved with no hydrocarbon phase, to which the booked flows deliver a
            // hydrocarbon its layout omitted, was restated by the reconstruction as its flash (ConservativeTransport
            // .repartition); the pass is solved again from it, as from any phase appearance. Before, that restatement
            // failed and every step size was refused.
            if(PhaseActiveSet.phaseAppeared(graph,states,projection.states())){seeds=projection.states();continue;}
            // Decision D34: the reconstruction folded a phase this pass solved (its booked share fell below the trace share),
            // so the pass is solved again from the folded states: the Newton, the reconstruction and the equation gate then
            // read the same phases. A vessel the pass laid out dry solved no phase: its state is its placeholder, and what
            // is booked into it is judged by `filled` alone.
            if(PhaseActiveSet.recordFolds(graph,states,projection.states(),foldedPhases,equations.dry)){SolverDiagnostics.count(SolverDiagnostics.traceFoldPasses);seeds=projection.states();continue;}
            var changedSeeds=phaseSet.phaseCorrection(graph,projection.states(),checkpoint,equations.cachedPrepared,foldedPhases);
            if(changedSeeds!=null){PhaseActiveSet.givenBack(changedSeeds,struck,standing);var flashed=seeding.flashSeeds(graph,modes,boundaryClosed,projection.states(),changedSeeds,checkpoint);changedSeeds=flashed.states();passStart=new PassStart(null,false,flashed.flashRestated());proposal=Proposal.of(projection.states(),changedSeeds);seeds=changedSeeds;continue;}
            // Two things the converged point can ask to be solved again for, from its own point. A fitting in which a lighter fluid replaces another
            // ends the step with its volume of it ({@link PhaseActiveSet#full}). And a heat side's curve belongs to the stream that leaves in this step:
            // where a donor's composition moved, the curve is taken of the composition it ended with. The restart is counted in the pass's key.
            if(!rateOnly) {
                var ends=projection.states();var fuller=phaseSet.full(graph,ends,flows,full,settled,dt,checkpoint);
                // A liquid that stands lets its gas through to the next fitting, which is judged on that: a line of them in one pass.
                for(var more=fuller;more!=null;) {
                    var passing=phaseSet.passing(graph,ends,flows,more,full,checkpoint);if(passing.equals(ends))break;
                    ends=passing;full=more;more=phaseSet.full(graph,ends,flows,full,settled,dt,checkpoint);if(more!=null)fuller=more;
                }
                boolean moved=resampledDonors(graph,equations,flows,projection.states());
                // What a fitting just stated full brings the heat sides is counted anew.
                if(fuller!=null){full=fuller;donorRounds=0;}
                else if(moved&&++donorRounds>DONOR_SAMPLES){stepTooLong=true;throw new SparseNewton.Nonconvergence("A heat side's inlet changes its composition too fast for the step");}
                if(fuller!=null||moved) {
                    restarts++;seeds=ends;
                    // The step is stated anew: what a converged point of the old statement shut may carry flow in this one.
                    for(int e=0;e<shutHere.length;e++)if(shutHere[e]!=null){boundaryClosed[e]=false;modes.set(e,shutHere[e]);shutHere[e]=null;}
                    carry=new CarriedPoint(pipeIdentities,nodeIds,inputStates,projection.states(),rateOnly,flows.clone(),lawFlows,heads.clone(),List.copyOf(modes),taken);continue;
                }
            }
            var reconstructed=x.clone();
            for(int node=0;node<projection.states().size();node++)if(equations.layout[node]!=null){var encoded=equations.layout[node].encode(projection.states().get(node));System.arraycopy(encoded,0,reconstructed,equations.offsets[node],encoded.length);}
            var stated=full==null?null:full.clone();
            // What was booked over a standing liquid is what last passed it: the rows are asked with that, and a polish solved on it.
            if(emptyings!=null)for(int node=0;node<emptyings.length;node++)if(ConservativeTransport.Emptying.stands(emptyings,node))emptyings[node]=emptyings[node].standing(projection.states().get(node),emptyings[node].least());
            SolverDiagnostics.count(SolverDiagnostics.verificationResiduals);
            double maximumResidual=0;for(double residual:equations.residual(reconstructed))maximumResidual=Math.max(maximumResidual,Math.abs(residual));
            double gate=1e-8;
            var overtaken=maximumResidual>gate?PhaseActiveSet.overtaken(graph,flows,full,stated,stoodOn):null;
            if(overtaken!=null) {
                full=full.clone();seeds=phaseSet.passing(graph,projection.states(),flows,full,overtaken,checkpoint);restarts++;
                carry=new CarriedPoint(pipeIdentities,nodeIds,inputStates,projection.states(),rateOnly,flows.clone(),lawFlows,heads.clone(),List.copyOf(modes),taken);continue;
            }
            // Stated so and refused again, with the gas now from the other side: nothing flows there in this step.
            var turned=maximumResidual>gate?PhaseActiveSet.turned(graph,flows,full,stoodOn):null;
            if(turned!=null) {
                for(int e=0;e<turned.length;e++)if(turned[e])OneWayClosures.closeBoundary(graph,e,boundaryClosed,modes);
                var shown=new ArrayList<>(projection.states());for(int i=0;i<stoodOn.length;i++)if(stoodOn[i]!=null&&full[i]==stoodOn[i].stood())shown.set(i,full[i].passed());
                seeds=shown;carry=new CarriedPoint(pipeIdentities,nodeIds,inputStates,projection.states(),rateOnly,flows.clone(),lawFlows,heads.clone(),List.copyOf(modes),taken);continue;
            }
            if(maximumResidual>gate) {
                // Decision D13: a refused point gets one polish on a fresh Jacobian before the step is refused; see
                // {@link #polishRefusedPoint}. Reached only after the gate has refused, so every point it accepts is untouched.
                var polished=polishRefusedPoint(graph,equations,reconstructed,dt,modes,boundaryClosed,promoted,foldedPhases,tolerance,gate,checkpoint);
                if(polished!=null&&polished.closure()>=0) {
                    // The booked states show a drive the converged point did not state: a one-way end that would receive
                    // (a tank full of water 0.01 Pa above its generator, pushed back into it by the polish). The boundary
                    // is closed as at a converged point, and the pass is solved again from the reconstruction.
                    OneWayClosures.closeBoundary(graph,polished.closure(),boundaryClosed,modes);Arrays.fill(emptied,false);
                    seeds=projection.states();carry=new CarriedPoint(pipeIdentities,nodeIds,inputStates,projection.states(),rateOnly,flows.clone(),lawFlows,heads.clone(),List.copyOf(modes),taken);continue;
                }
                if(polished!=null){numerical=polished.numerical();x=polished.variables();states=polished.states();System.arraycopy(polished.flows(),0,flows,0,flows.length);lawFlows=Arrays.copyOfRange(x,equations.edgeOffset,equations.edgeOffset+flows.length);
                    System.arraycopy(polished.heads(),0,heads,0,heads.length);draws=polished.draws();
                    projection=polished.projection();reconstructed=polished.reconstructed();maximumResidual=polished.residual();}
            }
            if(maximumResidual>gate){SolverDiagnostics.count(SolverDiagnostics.equationGateRejections);throw new SparseNewton.Nonconvergence("Conservative reconstruction fails equation gate: "+maximumResidual);}
            // The ledger reads the island as it is: an emptying vessel is a vessel that ends empty, not the junction it stood
            // as in this pass.
            // A take is a mint booked at the fitting (owner, 2026-11-29): where this solve took placeholders, the ledger reads
            // the nodes as they stood before the take, its records merged.
            if(!takes.empty())projection=takes.merged(projection);
            observations.checkConservation(takes.empty()?original:takes.beforeTake(original),projection);
            carry=new CarriedPoint(pipeIdentities,nodeIds,inputStates,projection.states(),rateOnly,flows.clone(),lawFlows,heads.clone(),List.copyOf(modes),taken);
            acceptedPipes=pipeIdentities;acceptedNodeIds=nodeIds;
            var acceptedModes=new ArrayList<>(modes);
            for(int edge=0;edge<flows.length;edge++)if(boundaryClosed[edge]&&graph.pipes().get(edge).control() instanceof FlowControl.Passive)acceptedModes.set(edge,FlowControl.Mode.CLOSED);
            if(SolverDiagnostics.ENABLED)SolverDiagnostics.count(SolverDiagnostics.solidMomentProjectionsAtAcceptedPoints,
                    equations.negativeSolidUnknowns(x)+equations.negativeSolidUnknowns(reconstructed));
            lastSolve=new LastSolve(equations,x,workspace);if(!rateOnly)fillsFirst=filledLine;
            // A vessel that ran dry within the step, or an open one that vented all it held (owner rule of 2026-10-21), holds
            // nothing at its end and shows the ambient outside its own wall (decision D54; an open vessel's surface, C1 B).
            var endStates=projection.states();List<FluidThermodynamics.State> shown=null;
            for(int i=0;i<endStates.size();i++) {
                var node=original.reservoirs().get(i);var end=projection.inventories().get(i);
                boolean dry=emptying!=null&&emptying[i]||node.kind()==PassiveNetwork.NodeKind.RESERVOIR&&!end.equals(node.inventory())
                        &&new PassiveNetwork.Reservoir(node.id(),node.elevation(),endStates.get(i),node.kind(),end).empty();
                if(!dry)continue;
                if(shown==null)shown=new ArrayList<>(endStates);
                shown.set(i,end.ambient()==PhaseLayout.AMBIENT_PRESSURE?ambient():NetworkReduction.ambient(model,end.ambient()));
            }
            if(shown!=null)endStates=shown;
            if(!rateOnly)devices.askEmptyLines(graph,modes,states,heads);
            var accepted=new Result(endStates,flows,dt,numerical,acceptedModes,heads,projection.pumpWork(),projection.externalMoles(),projection.externalEnergy(),projection.inventories(),projection.boundaries(),PipeTransfer.sample(model,graph,projection.states(),flows,dt,draws),projection.filters(),observations.observe(equations,states,flows,lawFlows,heads,acceptedModes,checkpoint),TowerExchange.readings(original,states,flows,draws,model));
            // The retained last solve keeps its equations and point, not their per-node decode caches (states, transport
            // rows): a later reader re-decodes (review 8.7 (c) E2). The node bundles stay, retired, with their kernel
            // workspaces, for the next step (batch 2026-11-15-fluid-step-cost, S2).
            equations.releaseDecodeCache();
            return accepted;
        }
        throw new SparseNewton.Nonconvergence("Device active-set limit");
    }
    /** A point the equation gate refused, re-solved once and passing the gate, or the boundary its point shows must close
     * ({@code closure}, -1 for none); see {@link #polishRefusedPoint}. */
    private record Polished(SparseNewton.Result numerical,double[] variables,List<FluidThermodynamics.State> states,double[] flows,double[] heads,
                            double[][] draws,ConservativeTransport.Projection projection,double[] reconstructed,double residual,int closure) {
        /** A polished point that flows the way connection {@code edge}'s boundary forbids: no point to accept, a closure to take. */
        static Polished closing(int edge){return new Polished(null,null,null,null,null,null,null,null,Double.NaN,edge);}
    }
    /**
     * Decision D13: one re-solve of a point the reconstruction's equation gate refused, from its reconstruction ({@code x}:
     * the converged point with every node at its reconstructed state, the flows the Newton's), on a fresh Jacobian of this
     * step's own dt at 1e-2 times the pass's Newton tolerance; checked exactly as the pass loop checks a converged point
     * (no trace reactivation due, no device mode change ({@link DeviceModes#nextMode}), no illegal direction, the segments its flows
     * land in the ones the pass froze, the reconstruction with its own draws, the phase correction) and gated again.
     * Returns it only if all of that holds; a point that flows the way a boundary forbids
     * returns that boundary ({@link Polished#closing}); otherwise null and the step is refused as before.
     *
     * <p>Why: the Newton's last iterates run on a chord Jacobian inherited from another step, so a balance row closes only
     * to the tolerance, stated over the node's total amount; a vessel whose gas is a small share of its amounts (a nitrogen
     * cushion over water, 0.1 to 0.2 %) sees that residual magnified by n_total/n_gas (about 500) in its cushion's pressure.
     * A fresh Jacobian closes such a row in one iteration (1.6e-14 to 1.5e-12). It starts from the reconstruction because
     * the converged point itself may already meet the tolerance (9.2e-12) and a re-solve from there sees nothing. Only a
     * refused point reaches this method, and the fresh workspace is never retained, so every accepted step is bitwise what
     * it was.
     */
    private Polished polishRefusedPoint(PassiveNetwork graph,StepEquations equations,double[] x,double dt,List<FlowControl.Mode> modes,
                                        boolean[] boundaryClosed,boolean[][] promoted,int[] foldedPhases,double tolerance,double gate,Runnable checkpoint) {
        SolverDiagnostics.count(SolverDiagnostics.equationGatePolishes);
        SparseNewton.Result numerical;
        try{numerical=SparseNewton.solve(equations,x,new SparseNewton.Settings(SparseNewton.ITERATIONS,tolerance*1e-2,1e-6,24),checkpoint,new SparseNewton.Workspace(ownership));}
        catch(SparseNewton.Nonconvergence|StepEquations.PhaseLeaves failure){return null;}
        double[] variables=numerical.variables();var states=equations.states(variables);
        // A trace the polished point would reactivate is an active-set change the pass loop would take (reactivate), not an
        // accepted point: asked on copies, so nothing of the pass's own state moves.
        if(model.traceTruncation().enabled())for(int node=0;node<states.size();node++) {
            var layout=equations.layout[node];
            if(layout==null||layout.singlePhaseComponentCount()==0)continue;
            boolean[] flags=promoted[node]==null?new boolean[model.componentCount()]:promoted[node].clone();
            if(layout.reactivate(states.get(node),model.traceTruncation(),flags)>0)return null;
        }
        double[] flows=new double[graph.pipes().size()],heads=new double[flows.length];
        for(int edge=0;edge<flows.length;edge++) {
            flows[edge]=equations.flow(edge,variables[equations.edgeOffset+edge],equations.cachedTransport);heads[edge]=equations.controlOffsets[edge]<0?0:variables[equations.controlOffsets[edge]]*1e5;
            if(boundaryClosed[edge]||modes.get(edge)==FlowControl.Mode.CLOSED){flows[edge]=0;variables[equations.edgeOffset+edge]=0;}
            var pipe=graph.pipes().get(edge);
            if(flows[edge]!=0&&Math.abs(flows[edge])<=1e-10&&outOfDryEnd(graph,pipe,flows[edge])){flows[edge]=0;variables[equations.edgeOffset+edge]=0;}
            if(!boundaryAllowed(graph,pipe,flows[edge])&&Math.abs(flows[edge])>1e-10)return Polished.closing(edge);
            if(boundaryClosed[edge])continue;
            var suction=equations.drawn(edge,0,equations.cachedTransport[pipe.first()],flows[edge]);
            if(devices.nextMode(equations,variables,modes,edge,modes.get(edge),flows[edge],heads[edge],states,states.get(pipe.first()),suction,tolerance)!=modes.get(edge))return null;
        }
        if(equations.segmentsMoved(flows,Arrays.copyOfRange(variables,equations.edgeOffset,equations.edgeOffset+flows.length)))return null;
        var draws=equations.draws(flows,states);
        var projection=ConservativeTransport.reconstruct(graph,states,flows,heads,dt,model,checkpoint,transport,rateOnly,draws,equations.supports,emptyings,equations.releases,equations::bookedHeat,equations::moverPower);
        if(PhaseActiveSet.phaseAppeared(graph,states,projection.states())||PhaseActiveSet.phaseFolded(graph,states,projection.states(),equations.dry)
                ||phaseSet.phaseCorrection(graph,projection.states(),checkpoint,equations.cachedPrepared,foldedPhases.clone())!=null)return null;
        var reconstructed=variables.clone();
        for(int node=0;node<projection.states().size();node++)if(equations.layout[node]!=null){var encoded=equations.layout[node].encode(projection.states().get(node));System.arraycopy(encoded,0,reconstructed,equations.offsets[node],encoded.length);}
        SolverDiagnostics.count(SolverDiagnostics.verificationResiduals);
        double residual=0;for(double value:equations.residual(reconstructed))residual=Math.max(residual,Math.abs(value));
        if(residual>gate)return null;
        SolverDiagnostics.count(SolverDiagnostics.equationGatePolishesAccepted);
        return new Polished(numerical,variables,states,flows,heads,draws,projection,reconstructed,residual,-1);
    }
    /** The answers of {@link #liquidPH}: liquid alone, a vapour beside the liquid, or anything else (a refusal, a phase set
     * the network cannot carry, no liquid). */
    static final int PH_LIQUID=1,PH_VAPOUR=0,PH_OTHER=-1;
    /** The PH equilibrium of the liquid {@code x} of supplier {@code s} at its enthalpy {@code h} (J) and pressure
     * {@code p}, warm-started at the supplier's temperature, as {@link MoverSuction#releasePressure} reads it. W3b: any liquid counts,
     * water's among them (a single liquid of half water or more is labelled aqueous, so the oil label alone left a water
     * pump with no floor and a water valve with no cavitation). */
    int liquidPH(FluidThermodynamics.State s,double[] x,double h,double p,Runnable checkpoint) {
        FluidThermodynamics.State at;
        try{at=model.equilibriumPH(s.temperature(),p,h,x.clone(),checkpoint);}catch(IllegalArgumentException refused){return PH_OTHER;}
        if(at==null||!(FluidThermodynamics.holdsPhase(at,FluidThermodynamics.OIL)||FluidThermodynamics.holdsPhase(at,FluidThermodynamics.AQUEOUS)))return PH_OTHER;
        return FluidThermodynamics.holdsPhase(at,FluidThermodynamics.GAS)?PH_VAPOUR:PH_LIQUID;
    }
    /** Value key over compact codes instead of rendered strings and boxed lists; the arrays belong
     * to the key from construction on, so a caller must hand over a snapshot of anything it mutates.
     * {@code supports} is the per-node, per-component phase support flattened in node order: it
     * decides how many unknowns and rows each node block has, so the sparsity pattern, the colouring,
     * the ordering and every retained factorization belong to it as much as to the phase code. */
    private record WorkspaceKey(long stepBits,long[] nodeIds,byte[] kinds,List<PassiveNetwork.Pipe.Identity> pipes,int pipesHash,
                                int[] phases,boolean[] componentMask,byte[] supports,byte[] modes,boolean[] boundaryClosed,
                                boolean[] junctionDonors,boolean[] gasAlone) {
        @Override public boolean equals(Object other) {
            return other instanceof WorkspaceKey key&&stepBits==key.stepBits&&Arrays.equals(nodeIds,key.nodeIds)
                    &&Arrays.equals(kinds,key.kinds)&&pipesHash==key.pipesHash&&(pipes==key.pipes||pipes.equals(key.pipes))&&Arrays.equals(phases,key.phases)
                    &&Arrays.equals(componentMask,key.componentMask)&&Arrays.equals(supports,key.supports)
                    &&Arrays.equals(modes,key.modes)&&Arrays.equals(boundaryClosed,key.boundaryClosed)
                    &&Arrays.equals(junctionDonors,key.junctionDonors)&&Arrays.equals(gasAlone,key.gasAlone);
        }
        @Override public int hashCode() {
            int hash=31*Long.hashCode(stepBits)+Arrays.hashCode(nodeIds);
            hash=31*(31*hash+Arrays.hashCode(kinds))+pipesHash;
            hash=31*(31*hash+Arrays.hashCode(phases))+Arrays.hashCode(componentMask);
            hash=31*hash+Arrays.hashCode(supports);
            hash=31*(31*hash+Arrays.hashCode(modes))+Arrays.hashCode(boundaryClosed);
            return 31*(31*hash+Arrays.hashCode(junctionDonors))+Arrays.hashCode(gasAlone);
        }
    }
    /**
     * The cycle key of one active-set pass: its structure and the phase-port segments it froze ({@link PhaseDraw.Segment},
     * which change a port stream's values but no structural entry, so they are not part of the workspace key), plus the
     * phases the trace rule has removed and the own splits and refuted proposals have refused so far in the solve (D34,
     * A85, D26 amendment, D39 B): that record only grows, so a pass that returns to an earlier structure after a fold or
     * a refusal is a pass under a different phase-correction rule, not a cycle. The proposal the pass is laid out under
     * ({@link Proposal}: its node and phases, none as -1 and 0) belongs to the key too (t38 form B, 2026-10-18): a pass
     * whose seed a failed iterate's fold trimmed, re-proposed by the converged point's check, is the pass that refutes or
     * keeps the proposal (D39 B), not a cycle with the pass that failed before the fold; the record of refusals still
     * grows at every refutation, so the sequence stays finite (CO2 gas mixed into LNG near its critical region: the check
     * and the Newton disagreed, the fold and the proposal alternated, and the guard fired before the refutation could).
     *
     * <p>The static column of each connection ({@link StepEquations#columnEnds}) belongs to the key as well (batch
     * 2026-10-15-custom-equipment-rendering, OD4 holds): like a segment it changes a row's value and no structural entry,
     * and each pass states it from its own seed, so two passes with the same modes can state different equations. A
     * junction holding gas under a liquid-full tank stands at the tank's bottom pressure under its gas column and one
     * metre of water higher under the water column: a 150 kPa pressure valve on it was closed at 152.5 kPa (water column),
     * regulated to 150 kPa with -0.0027 kg/s (gas column), and the closed pass under the gas column, which converges at
     * 143.0 kPa, was refused as a repeat of the first (bundled fuzz seed 145, hold E7). The columns are a finite record, so
     * the sequence stays finite; a pair of passes that alternates its columns repeats a key one pass later.
     */
    private record PassKey(WorkspaceKey structure,byte[] segments,byte[] columns,int[] folded,int proposalNode,int proposalPhases,int restarts) {
        @Override public boolean equals(Object other){return other instanceof PassKey key&&structure.equals(key.structure)&&Arrays.equals(segments,key.segments)&&Arrays.equals(columns,key.columns)&&Arrays.equals(folded,key.folded)&&proposalNode==key.proposalNode&&proposalPhases==key.proposalPhases&&restarts==key.restarts;}
        @Override public int hashCode(){return 31*(31*(31*(31*(31*(31*structure.hashCode()+Arrays.hashCode(segments))+Arrays.hashCode(columns))+Arrays.hashCode(folded))+proposalNode)+proposalPhases)+restarts;}
    }
    /**
     * What one pass starts from (hold fix 4, 2026-11-24): the carried point, the seeds, the balance's law flows and the start
     * handed to it ({@link PassStart}), compared by identity. Each is replaced, never changed in place, when a pass converges,
     * a failure changes the seeds or the balance starts a pass, so two passes with the same origin start from the same vector.
     */
    record PassOrigin(CarriedPoint carry,List<FluidThermodynamics.State> seeds,double[] balance,PassStart start) {
        boolean same(PassOrigin other){return carry==other.carry&&seeds==other.seeds&&balance==other.balance&&start==other.start;}
    }
    /**
     * The record of a cycle key in one solve (hold fix 4, 2026-11-24; bundled seed 116). A pass that repeats a key is a cycle
     * only where the earlier pass with that key converged, or where it would start from the earlier one's origin: a pass that
     * failed gave no verdict on its active set, and started from another pass's converged point it is a new solve. A set-flow
     * pump's law pass failed from a start of 7.8 kg/s that pulled its suction to nothing; the suction-limit pass converged at
     * 1.13 kg/s; the law pass from that point was refused as a repeat before it was solved. Bound: one further solve per key
     * from a new start; a second failure of the key, or a repeat from the same origin, is the cycle, so the sequence stays
     * finite. The same rule hands a failed regulated pass, its valve solved open, back to regulation (batch
     * 2026-11-23-drum-island-hold).
     */
    static final class PassRecord {
        private PassOrigin origin;private boolean retried;boolean converged;
        PassRecord(PassOrigin origin){this.origin=origin;}
        /** Whether the key may be solved again from {@code next}; if so, it is recorded as solved again from it. */
        boolean solvedAgainFrom(PassOrigin next) {
            if(converged||retried||next.same(origin))return false;
            retried=true;origin=next;return true;
        }
    }
    /**
     * A proposal (owner decision D39 B): the phases ({@link FluidThermodynamics#phaseBits} bits) the check of a converged
     * pass's point added to one node ({@link PhaseActiveSet#phaseCorrection}), the node's seed holding them and the point they were
     * added at. The passes after it are the network's own closure of that layout; one that fails with a proposed phase
     * vanishing from the seed refutes it.
     */
    private record Proposal(int node,int phases,FluidThermodynamics.State seed,List<FluidThermodynamics.State> point) {
        /** The proposal of the phase correction from {@code point} to {@code corrected}, which changes one node; null where
         * it adds no phase (a fold). */
        static Proposal of(List<FluidThermodynamics.State> point,List<FluidThermodynamics.State> corrected) {
            for(int i=0;i<point.size();i++) {
                if(corrected.get(i)==point.get(i))continue;
                int added=FluidThermodynamics.phaseBits(corrected.get(i))&~FluidThermodynamics.phaseBits(point.get(i));
                return added==0?null:new Proposal(i,added,corrected.get(i),point);
            }
            return null;
        }
    }
    /** Every node's frozen per-component phase support for one pass, from that pass's seeds and never from a Newton iterate,
     * with the components this solve has already reactivated kept in both phases. A fixed node owns no unknowns. */
    private byte[][] supports(PassiveNetwork graph,List<FluidThermodynamics.State> seeds,boolean[][] reachable,boolean[][] promoted) {
        var supports=new byte[seeds.size()][];
        for(int node=0;node<supports.length;node++)
            if(!graph.reservoirs().get(node).fixed()&&!dry(graph.reservoirs().get(node),seeds.get(node)))
                supports[node]=PhaseLayout.support(model,seeds.get(node),reachable[node],promoted[node]);
        return supports;
    }
    /**
     * Components whose omitted phase the converged point no longer supports omitting, marked for the next pass; returns
     * how many. The test runs on the Newton solution of the reduced system, where both phases' fugacity coefficients are
     * converged and {@code ln phi_i} of the omitted phase is filled at infinite dilution. Every node is swept before any
     * pass is repeated, so one reactivation pass restores everything the state asks for.
     */
    private int reactivate(StepEquations equations,List<FluidThermodynamics.State> states,boolean[][] promoted) {
        if(!model.traceTruncation().enabled())return 0;
        int components=model.componentCount(),restored=0;
        for(int node=0;node<states.size();node++) {
            var layout=equations.layout[node];
            if(layout==null||layout.singlePhaseComponentCount()==0)continue;
            boolean[] flags=promoted[node]==null?new boolean[components]:promoted[node];
            int added=layout.reactivate(states.get(node),model.traceTruncation(),flags);
            if(added>0){promoted[node]=flags;restored+=added;}
        }
        if(restored>0)SolverDiagnostics.count(SolverDiagnostics.traceReactivations,restored);
        return restored;
    }
    /** The support arrays as one flat byte array for the workspace and cycle keys. */
    private byte[] supportCodes(byte[][] supports) {
        int components=model.componentCount();
        byte[] codes=new byte[supports.length*components];
        for(int node=0;node<supports.length;node++) {
            if(supports[node]==null){Arrays.fill(codes,node*components,(node+1)*components,(byte)-1);continue;}
            System.arraycopy(supports[node],0,codes,node*components,components);
        }
        return codes;
    }
    /** This graph's connections as the part of themselves the retained solver state may key on. */
    private static List<PassiveNetwork.Pipe.Identity> identities(PassiveNetwork graph) {
        var identities=new ArrayList<PassiveNetwork.Pipe.Identity>(graph.pipes().size());
        for(var pipe:graph.pipes())identities.add(pipe.identity());
        return List.copyOf(identities);
    }
    /** {@link #identities} of {@code graph}, built once per graph object (P-05): a solve and its passes ask for the same
     * graph's identities a dozen times. A graph is immutable, so the list is its own for as long as it is the one asked about;
     * an equal list is the same list. */
    List<PassiveNetwork.Pipe.Identity> identitiesOf(PassiveNetwork graph) {
        if(graph!=identityGraph) {
            // A graph of the same connections as the last one (every step's) keeps the last list object, so the workspace keys
            // stored from earlier solves compare by reference: one list comparison per new graph in place of one per lookup.
            var list=identities(graph);identityList=list.equals(identityList)?identityList:list;identityGraph=graph;
        }
        return identityList;
    }
    private PassiveNetwork identityGraph;private List<PassiveNetwork.Pipe.Identity> identityList;
    static long[] nodeIds(PassiveNetwork graph) {
        long[] ids=new long[graph.reservoirs().size()];
        for(int i=0;i<ids.length;i++)ids[i]=graph.reservoirs().get(i).id();
        return ids;
    }
    /** Components any vessel or scheduled injection can supply; a Newton pass carries unknowns for
     * all of them, so an absent component can still arrive through a pipe. Depends on the graph
     * only, so it is evaluated once per solve rather than once per active-set pass. */
    private boolean[] componentMask(PassiveNetwork graph) {
        boolean[] mask=new boolean[model.componentCount()];
        for(var node:graph.reservoirs())if(node.kind()!=PassiveNetwork.NodeKind.VOID){var amounts=node.inventory().moles();for(int c=0;c<mask.length;c++)mask[c]|=amounts[c]>0;}
        for(var transfer:graph.scheduledTransfers())if(transfer instanceof ScheduledTransfer.Injection input){var amounts=input.molesPerSecond();for(int c=0;c<mask.length;c++)mask[c]|=amounts[c]>0;}
        // A tower's fill takes up the air's own gases and water (W3B_NETWORK_PLAN.md section 20).
        for(var node:graph.reservoirs())if(node.inventory().tower()!=null)for(int c:TowerTransfer.airComponents(model))mask[c]=true;
        // What a contact vessel's solvent gives (ContactExchange).
        for(var node:graph.reservoirs()){var contact=node.inventory().contact();if(contact!=null){var given=contact.given();for(int c=0;c<mask.length;c++)mask[c]|=given[c]>0;}}
        return mask;
    }
    /** Physical species can traverse passive pipes in either direction, actuators only downstream.
     * Junction property guesses own no inventory and therefore cannot introduce a species. {@code closed} names the connections this pass has already pinned to a flow of exactly zero;
     * they carry no species in either direction. {@code null} is no closure at all. */
    private boolean[][] reachableComponents(PassiveNetwork graph,boolean[] closed) {
        int count=model.hydrocarbon.componentCount()+1,nodes=graph.reservoirs().size();
        var possible=new BitSet[nodes];var outgoing=new ArrayList<List<Integer>>(nodes);
        for(int i=0;i<nodes;i++) {
            possible[i]=new BitSet(count);outgoing.add(new ArrayList<>());
            var node=graph.reservoirs().get(i);
            if(node.kind()!=PassiveNetwork.NodeKind.VOID) {
                var amounts=node.inventory().moles();for(int c=0;c<count;c++)if(amounts[c]>0)possible[i].set(c);
            }
        }
        for(var transfer:graph.scheduledTransfers())if(transfer instanceof ScheduledTransfer.Injection injection) {
            var amounts=injection.molesPerSecond();for(int c=0;c<count;c++)if(amounts[c]>0)possible[injection.node()].set(c);
        }
        // A tower's fill takes up the air's own gases and water (W3B_NETWORK_PLAN.md section 20).
        for(int i=0;i<nodes;i++)if(graph.reservoirs().get(i).inventory().tower()!=null)for(int c:TowerTransfer.airComponents(model))possible[i].set(c);
        // What a contact vessel's solvent gives (ContactExchange).
        for(int i=0;i<nodes;i++){var contact=graph.reservoirs().get(i).inventory().contact();if(contact!=null){var given=contact.given();for(int c=0;c<count;c++)if(given[c]>0)possible[i].set(c);}}
        // Owner decision D61: where a junction melts crystals, a crystal can bring its component.
        if(!rateOnly&&JunctionCrystals.of(graph,model)!=null)for(int i=0;i<nodes;i++)
            for(var p:graph.reservoirs().get(i).inventory().solids().crystals())possible[i].set(model.crystalSolids().of(p.material()).component());
        for(int edge=0;edge<graph.pipes().size();edge++) {var pipe=graph.pipes().get(edge);
            if(closed!=null&&closed[edge])continue;
            if(!(pipe.control() instanceof FlowControl.Mover pump)||pump.targetVolumeFlow()>0) {
                if(boundaryAllowed(graph,pipe,1))outgoing.get(pipe.first()).add(pipe.second());
                if(pipe.control() instanceof FlowControl.Passive&&boundaryAllowed(graph,pipe,-1))outgoing.get(pipe.second()).add(pipe.first());
            }
        }
        var queue=new ArrayDeque<Integer>();var queued=new boolean[nodes];
        for(int i=0;i<nodes;i++){queue.add(i);queued[i]=true;}
        while(!queue.isEmpty()) {
            int from=queue.remove();queued[from]=false;
            for(int to:outgoing.get(from)) {
                int before=possible[to].cardinality();possible[to].or(possible[from]);
                if(before!=possible[to].cardinality()&&!queued[to]){queued[to]=true;queue.add(to);}
            }
        }
        var result=new boolean[nodes][count];
        for(int i=0;i<nodes;i++) {
            // A hydraulically isolated junction retains only its arbitrary property guess.
            if(possible[i].isEmpty()&&graph.reservoirs().get(i).junction()) {
                var amounts=PhaseLayout.totalAmounts(graph.reservoirs().get(i).state());for(int c=0;c<count;c++)if(amounts[c]>0)possible[i].set(c);
            }
            for(int c=possible[i].nextSetBit(0);c>=0;c=possible[i].nextSetBit(c+1))result[i][c]=true;
        }
        return result;
    }
    /** Value identity of the fluid of two node-state lists (T, P, amounts, water): a rate solve's point written back
     * carries the junction's own solids, so mass, volume and enthalpy (the moments' share) are not compared. */
    private static boolean sameFluidStates(List<FluidThermodynamics.State> a,List<FluidThermodynamics.State> b) {
        if(a.size()!=b.size())return false;
        for(int i=0;i<a.size();i++) {
            var x=a.get(i);var y=b.get(i);if(x==y)continue;
            if(Double.doubleToLongBits(x.temperature())!=Double.doubleToLongBits(y.temperature())||Double.doubleToLongBits(x.pressure())!=Double.doubleToLongBits(y.pressure())
                    ||!sameSlots(x,y))return false;
        }
        return true;
    }
    /** Whether two states hold the same amounts in each slot, to the bit. */
    private static boolean sameSlots(FluidThermodynamics.State x,FluidThermodynamics.State y) {
        return Arrays.equals(x.vaporAmountsView(),y.vaporAmountsView())&&Arrays.equals(x.liquidAmountsView(),y.liquidAmountsView())
                &&Arrays.equals(x.aqueousAmountsView(),y.aqueousAmountsView());
    }
    /** {@code state} with its extensive quantities (amounts, volumes, mass, energies, solid moments) scaled by {@code f}: a
     * per-kilogram mixture restated at a junction's own scale. */
    static FluidThermodynamics.State scaled(FluidThermodynamics.State s,double f) {
        double[] v=s.vaporAmounts(),l=s.liquidAmounts(),a=s.aqueousAmounts();for(int c=0;c<l.length;c++){v[c]*=f;l[c]*=f;a[c]*=f;}
        var m=s.solidMoments();
        return new FluidThermodynamics.State(s.temperature(),s.pressure(),v,l,a,
                s.volume()*f,s.enthalpy()*f,s.internalEnergy()*f,s.mass()*f,s.vaporVolume()*f,s.liquidSlotVolume()*f,s.aqueousSlotVolume()*f,
                s.vaporPhase(),s.liquidPhase(),s.aqueousPhase(),s.solids(),new SolidInventory.Moments(m.mass()*f,m.volume()*f,m.heatCapacity()*f));
    }
    /** Value identity of two node-state lists (T, P, amounts, mass, volume, enthalpy). */
    static boolean sameStates(List<FluidThermodynamics.State> a,List<FluidThermodynamics.State> b) {
        if(a.size()!=b.size())return false;
        for(int i=0;i<a.size();i++) {
            var x=a.get(i);var y=b.get(i);if(x==y)continue;
            if(Double.doubleToLongBits(x.temperature())!=Double.doubleToLongBits(y.temperature())||Double.doubleToLongBits(x.pressure())!=Double.doubleToLongBits(y.pressure())
                    ||Double.doubleToLongBits(x.mass())!=Double.doubleToLongBits(y.mass())||Double.doubleToLongBits(x.volume())!=Double.doubleToLongBits(y.volume())
                    ||Double.doubleToLongBits(x.enthalpy())!=Double.doubleToLongBits(y.enthalpy())
                    ||!sameSlots(x,y))return false;
        }
        return true;
    }
    /** The mass of a conserved amount vector, water last. */
    double molarMass(double[] amounts) {
        double mass=0;for(int c=0;c<amounts.length;c++)mass+=amounts[c]*model.molecularWeight(c);
        return mass;
    }
    /** Each connection's own law on its ends' states ({@link #initialMassFlow}), one per connection. */
    double[] lawFlows(PassiveNetwork graph) {
        double[] q=new double[graph.pipes().size()];
        for(int edge=0;edge<q.length;edge++)q[edge]=initialMassFlow(graph,graph.pipes().get(edge));
        return q;
    }
    /** The law's flow of one connection on its ends' states (the edge unknown's start, {@link #lawFlow}); a mover's its target. */
    double initialMassFlow(PassiveNetwork graph,PassiveNetwork.Pipe pipe) {
        return lawFlow(graph,pipe,PortStreams.endPressure(model,graph,pipe,pipe.first()),PortStreams.endPressure(model,graph,pipe,pipe.second()));
    }
    /** The law's flow of one connection at the end pressures given: a mover's suction target, else the loss inverted on the
     * static drive in the stream of the end the drive leaves (as the row's loss reads its flow's donor), with no cap. */
    double lawFlow(PassiveNetwork graph,PassiveNetwork.Pipe pipe,double firstPressure,double secondPressure) {
        var a=graph.reservoirs().get(pipe.first());var b=graph.reservoirs().get(pipe.second());
        if(pipe.control() instanceof FlowControl.Mover pump)
            return Math.min(PortStreams.suctionMassFlow(model,pump.targetVolumeFlow(),a.state(),PortEnd.first(graph,pipe)),massFlowLimit(pipe,a.state(),PortEnd.first(graph,pipe)));
        double driving=staticDrive(graph,pipe,firstPressure-secondPressure);
        var donor=(driving>=0?a:b).state();var donorEnd=PortEnd.drawn(graph,pipe,driving);
        double rho=PortStreams.endDensity(model,donor,donorEnd),mu=endViscosity(driving>=0?pipe.first():pipe.second(),donor,donorEnd);
        double lo=0,hi=1;while(pipe.pressureDrop(hi,rho,mu)<Math.abs(driving)&&hi<1e6)hi*=2;
        for(int j=0;j<50;j++){double mid=(lo+hi)/2;if(pipe.pressureDrop(mid,rho,mu)>Math.abs(driving))hi=mid;else lo=mid;}
        return Math.copySign((lo+hi)/2,driving);
    }
    /**
     * The static driving pressure of one passive connection from end {@code a} to end {@code b}, given their end
     * pressures' {@code difference}, with the
     * column {@link #columnFromFirst} states and each end's {@link PortStreams#columnDensity}. Its start sign, where both columns are
     * admissible, is the sign of {@code difference}. An end that may not donate has no column of its own ({@link #donates}).
     */
    double staticDrive(PassiveNetwork graph,PassiveNetwork.Pipe pipe,double difference) {
        var a=graph.reservoirs().get(pipe.first());var b=graph.reservoirs().get(pipe.second());
        double first=PortStreams.columnDensity(model,a.state(),PortEnd.first(graph,pipe)),second=PortStreams.columnDensity(model,b.state(),PortEnd.second(graph,pipe)),dz=b.elevation()-a.elevation();
        if(!donates(graph,pipe,pipe.first()))first=second;else if(!donates(graph,pipe,pipe.second()))second=first;
        return difference-(columnFromFirst(first,second,difference,dz,difference>=0)?first:second)*GRAVITY*dz;
    }
    /**
     * Owner decision D59 (5): whether end {@code node} of {@code pipe} may fill the connection, that is, whether the
     * connection may carry flow out of that end ({@link #boundaryAllowed}). A void only receives, a generator's far end
     * never sends into it, a blocked way and a dry end (decision D54) send nothing: such an end's fluid never stands in
     * the connection, so the connection stands in what the other end sends. The one statement of that fact for every
     * static column (the row's {@link StepEquations#columnEnds}, {@link #staticDrive} and the balance's {@link BalanceStart.BalanceNet#flow});
     * before, a void line whose junction stood below the ambient was given the void's air column and closed for good.
     * Nor does the far end of a valve that controls anything: such a valve shuts on a flow from there ({@link DeviceModes#nextMode}), so its line stands
     * in what comes to it. With heavy oil before it and light gas behind and under it the line could stand full of either: the shut valve read the oil,
     * which falls through it, and opened, the open one read the gas, which rises, and shut, at every step size (batch 2026-12-25-amine-absorption).
     */
    static boolean donates(PassiveNetwork graph,PassiveNetwork.Pipe pipe,int node) {
        if(node!=pipe.first()&&pipe.control() instanceof FlowControl.Valve valve&&!valve.bare())return false;
        return boundaryAllowed(graph,pipe,node==pipe.first()?1:-1);
    }
    /**
     * The one column rule of a vertical connection: whether its static head is stated in the first end's column
     * ({@code first}, the density of what that end's port stands in the connection) rather than the second's, given the
     * end pressures' {@code difference} (actuator included) and {@code dz = z_second - z_first}. The flow row states it
     * once per pass ({@link StepEquations#columnEnds}) and the start estimate on the same question ({@link #staticDrive}).
     * <ul>
     * <li>Both columns drive one way: the column of the end that drive leaves (the only admissible one).</li>
     * <li>The two drives point towards each other (neither column admissible, where a settled line lives): the column
     * nearest its own rest.</li>
     * <li>Both admissible (the pipe can stand full of either fluid): the start's direction {@code forwardStart}, the
     * history of which fluid is in the pipe.</li>
     * </ul>
     */
    static boolean columnFromFirst(double first,double second,double difference,double dz,boolean forwardStart) {
        double drivingFirst=difference-first*GRAVITY*dz,drivingSecond=difference-second*GRAVITY*dz;
        if(drivingFirst>=0&&drivingSecond>=0)return true;
        if(drivingFirst<=0&&drivingSecond<=0)return false;
        if(drivingFirst<0)return Math.abs(drivingFirst)<=Math.abs(drivingSecond);
        return forwardStart;
    }
    /**
     * A mover's pressure-rise limit ({@link FlowControl.Mover#riseLimit}); a compressor's is {@code (r_max - 1) P_s} on its
     * suction pressure. A pump's is the setting, the rise for water at 298.15 K and 1 atm
     * ({@link FluidThermodynamics#pumpReferenceDensity()}), scaled by the suction's density over water's: a head, the one
     * quantity a real pump fixes. On nitrogen at 1 atm the limit is about 1/870 of the setting, so a pump moving gas
     * between closed vessels reaches its limit and its shutoff within a second instead of evacuating the suction vessel.
     * The density is {@link MoverSuction#riseDensity}'s: a set-flow pump's supply, constant over the solve (owner decision D11, A2), any
     * other mover's trial suction stream ({@link PortStreams#endDensity}: the bulk at a BULK end, the drawn phase's at a phase port),
     * so every mode test reads the density its law row reads; the start balance reads the suction stream. It is the law's
     * rise at no flow: a set-flow mover's relief rise, a machine's shutoff rise (a centrifugal pump's times its gas share,
     * {@link MoverSuction#readSuctions}).
     */
    double riseLimit(PassiveNetwork graph,int edge,double suctionDensity,double suctionPressure) {
        return suctions.mover(graph,edge).riseLimit(suctionDensity,suctionPressure,model.pumpReferenceDensity(),kappa(graph,graph.pipes().get(edge)));
    }
    /** The rise (Pa) of the mover on connection {@code edge} at suction volume flow {@code flow} on its own law
     * ({@code MOVER_LAW}), as this solve reads it ({@link MoverSuction#mover}). */
    double lawRise(PassiveNetwork graph,int edge,double flow,double suctionDensity,double suctionPressure) {
        return suctions.mover(graph,edge).lawRise(flow,suctionDensity,suctionPressure,model.pumpReferenceDensity(),kappa(graph,graph.pipes().get(edge)));
    }
    /** The rise (Pa) a pass starts the mover on connection {@code edge} at, for its start flow {@code massFlow} (kg/s) out of suction state {@code suction}
     * ({@link FlowControl.Mover#startRise}), on the densities its law row reads. */
    double startRise(PassiveNetwork graph,int edge,double massFlow,FluidThermodynamics.State suction) {
        var pipe=graph.pipes().get(edge);double density=PortStreams.endDensity(model,suction,PortEnd.first(graph,pipe));
        return suctions.mover(graph,edge).startRise(massFlow/density,suctions.riseDensity(edge,density),suction.pressure(),model.pumpReferenceDensity(),kappa(graph,pipe));
    }
    double lawRiseSlope(PassiveNetwork graph,int edge,double flow,double suctionDensity,double suctionPressure) {
        return suctions.mover(graph,edge).lawRiseSlope(flow,suctionDensity,suctionPressure,model.pumpReferenceDensity(),kappa(graph,graph.pipes().get(edge)));
    }
    double lawResidual(PassiveNetwork graph,int edge,double flow,double head,double suctionDensity,double suctionPressure) {
        return suctions.mover(graph,edge).lawResidual(flow,head,suctionDensity,suctionPressure,model.pumpReferenceDensity(),kappa(graph,graph.pipes().get(edge)));
    }
    /** The power (W) the mover on connection {@code edge} gives what it moves ({@link FlowControl.Mover#power}): a centrifugal
     * compressor's over its wet efficiency's share of its dry one ({@link MoverSuction#readSuctions}), the one function the Newton's
     * energy rows and the transport's booking read ({@link ConservativeTransport.MoverWork}). A steam turbine's is negative,
     * its shaft power out of the stream ({@link FlowControl.Turbine#shaftPower}) from its inlet's density and pressure to
     * {@code dischargePressure}, its exhaust node's pressure, on {@link #kappa}; a mover's reads no discharge pressure. */
    double moverPower(PassiveNetwork graph,int edge,double massFlow,double head,double suctionDensity,double suctionPressure,double dischargePressure) {
        var pipe=graph.pipes().get(edge);
        if(pipe.control() instanceof FlowControl.Turbine turbine)return -turbine.shaftPower(massFlow,suctionDensity,suctionPressure,dischargePressure,kappa(graph,pipe));
        double power=suctions.mover(graph,edge).power(massFlow,head,suctionDensity,suctionPressure,kappa(graph,graph.pipes().get(edge)));
        return suctions.read(graph,edge)?power/constants.wetShares[edge]:power;
    }
    private final FluidThermodynamics.State[] kappaStates=new FluidThermodynamics.State[16];
    private final double[] kappaValues=new double[16];
    /**
     * The heat capacity ratio of the gas the mover on {@code pipe} draws, on its suction node's state at the step's start
     * ({@link FluidThermodynamics#heatCapacityRatio}; batch 2026-11-03-rotating-machinery, plan section 3.2): one value
     * for the whole step, so every row, every mode test and the transport's booking read the same polytropic exponent.
     * A liquid mover does not use it, except a plunger pump, which reads its suction's isentropic exponent instead
     * ({@link #suctionKappa}). A steam turbine reads its inlet's the same way (plan section 3.4). Cached by the
     * state's identity: a state is immutable.
     */
    private double kappa(PassiveNetwork graph,PassiveNetwork.Pipe pipe) {
        if(pipe.control() instanceof FlowControl.Mover mover&&mover.liquid()&&!plunger(mover))return 1.4;
        var state=graph.reservoirs().get(pipe.first()).state();int slot=System.identityHashCode(state)&15;
        if(kappaStates[slot]!=state){kappaValues[slot]=suctionKappa(model,pipe.control(),state);kappaStates[slot]=state;}
        return kappaValues[slot];
    }
    /**
     * The heat capacity ratio the solve reads for the mover or turbine {@code control} drawing from {@code suction}: a plunger
     * pump's suction's isentropic exponent ({@link FluidThermodynamics#isentropicExponent}: its clearance's re-expansion and
     * its isentropic work, batch 2026-11-16-supercritical-followups, P1); 1.4 for any other liquid mover (its law does not
     * use it); else the gas's on that state ({@link FluidThermodynamics#heatCapacityRatio}).
     * The one function the solve ({@link #kappa}), a driver's charge and its speed control read (code base review M-01, M-07).
     */
    public static double suctionKappa(FluidThermodynamics model,FlowControl control,FluidThermodynamics.State suction) {
        if(control instanceof FlowControl.Mover mover&&mover.liquid())return plunger(mover)?model.isentropicExponent(suction):1.4;
        return model.heatCapacityRatio(suction);
    }
    /** Whether {@code mover} is a plunger pump on its shaft, whose law reads the suction's isentropic exponent. */
    private static boolean plunger(FlowControl.Mover mover) {
        return mover instanceof FlowControl.Machine machine&&machine.law() instanceof com.wormzjl.icheme.science.machine.PlungerPump;
    }
    /**
     * The share of its dry efficiency a centrifugal compressor on connection {@code edge} of {@code graph} keeps on its wet
     * suction over a slice of {@code duration} s (zero for a rate solve), as {@link MoverSuction#readSuctions} reads it: the wet efficiency
     * of the supply's condensed mass share ({@link com.wormzjl.icheme.science.machine.CentrifugalCompressor#wetEfficiency}); 1 for
     * every other connection (a liquid machine, a vacuum pump, a stopped mover, a set-flow mover, no mover). A driver's charge
     * reads the same function (code base review M-01).
     */
    public static double wetShare(FluidThermodynamics model,PassiveNetwork graph,int edge,double duration) {
        if(!(graph.pipes().get(edge).control() instanceof FlowControl.Machine machine)||machine.liquid()||machine.targetVolumeFlow()==0
                ||machine.law() instanceof com.wormzjl.icheme.science.machine.VacuumPump)return 1;
        return wetShare(InletPhase.supply(model,graph,edge,machine.targetVolumeFlow(),duration));
    }
    /** {@link #wetShare} of the supply a compressor's suction line delivers. */
    static double wetShare(InletPhase.Supply supply){return com.wormzjl.icheme.science.machine.CentrifugalCompressor.wetEfficiency(1,supply.condensedMassShare());}
    /** The velocity cap's mass flow of what leaves {@code donor} through {@code end} at a vanishing flow (the stream
     * {@link PortStreams#endDensity} names): its density, area and velocity limit, multiplied in the order the bulk form
     * {@code mass/volume*area*velocityLimit} always was, so a BULK end is that form to the bit. The cap a pass imposes on
     * a priority mixture is {@link StepEquations#capLimit}. */
    double massFlowLimit(PassiveNetwork.Pipe pipe,FluidThermodynamics.State donor,PortEnd end) {
        return PortStreams.endDensity(model,donor,end)*pipe.minimumArea()*PortStreams.endVelocityLimit(model,donor,end);
    }
    /**
     * The velocity cap as part of every line's law (M7 and M8 option C, 2026-10-18; it replaces the cap active set of
     * decision A270): a choked line passes at most the cap flow {@code q_cap} of the end it leaves, and the flow its law
     * gives at a driving pressure, {@code q_law}, is reached only far under it,
     * {@code q = q_law (1 + (q_law/q_cap)^8)^(-1/8)}, odd in {@code q_law}: 8.3 % under the cap where the drive equals the
     * cap's own pressure drop, within 0.06 % of it at twice that drive and bitwise the law at a tenth of it. The edge
     * unknown is the law's flow {@code q_law}, unbounded, so the hydraulic row stays the plain law
     * {@code driving = loss(q_law)}; what the connection carries, {@code q}, is read from it wherever a flow is booked
     * ({@link StepEquations#flow}: the node rows, the actuator rows, the step's transfers). A flow deep in saturation moves
     * nothing by its own drive, and a junction between choked lines balances by its pressure, as it does in a pipe. One
     * law for every mode that throttles ({@link #saturates}: passive, a mover on its law or its suction limit, an open
     * valve); a regulating valve states its own flow or pressure and is not saturated.
     */
    static final double CAP_EXPONENT=8;
    /**
     * The start law flows of a flow valve's regulated pass (batch 2026-12-04-test-world-pump-control, STOPPED_PARTNER_REVIEW.md
     * section 7): {@code law}, each connection's law flow as handed over (the open pass's own where the regulated balance did not
     * converge, VALVE_HOLD_TRACE.md option C3; the regulated balance's where it did), except that a connection whose law flow
     * stands past its cap starts at its {@code transported} flow. A start value only. Under {@link #saturated} a law flow stands
     * past its cap exactly where it exceeds its transported flow 2^(1/8) times, so no cap is needed here. On the plateau the law
     * flow's slope is nil (1.1e-9 at ten caps), so the Newton step to a far lower target crosses zero and lands further out:
     * island 1808 of the test world, whose outlet valve the open pass choked at 674.02 kg/s on a law flow of 6 686, started its
     * regulated pass there for a target of 63.40 kg/s, went to -3 285 kg/s out of the column's void and held at every step size.
     * Started at a law flow of 674 it carries 618 kg/s at a slope of 0.46. Not {@link #unsaturated}: that inverts the saturation,
     * and at the cap its floor gives 5.62 caps, still on the plateau.
     */
    static double[] offPlateau(double[] law,double[] transported) {
        double[] start=law.clone();
        for(int i=0;i<start.length;i++)if(Math.abs(law[i])>PAST_CAP*Math.abs(transported[i]))start[i]=transported[i];
        return start;
    }
    /** {@code 2^(1/8)}: the ratio of a law flow at its cap to its transported flow under {@link #saturated}. */
    static final double PAST_CAP=DeterministicMath.pow(2,1/CAP_EXPONENT);
    /** The transported flow of the law's flow {@code qLaw} under the cap {@code qCap}; {@code qLaw} itself without a cap. */
    static double saturated(double qLaw,double qCap) {
        if(!(qCap>0)||!(qCap<Double.POSITIVE_INFINITY))return qLaw;
        double r=Math.abs(qLaw)/qCap,r2=r*r,r4=r2*r2,r8=r4*r4;
        return qLaw*DeterministicMath.pow(1+r8,-1/CAP_EXPONENT);
    }
    /** The share of the law's flow {@code qLaw} the cap {@code qCap} takes, {@code 1 - q/q_law} ({@link #saturated}): 0 without a
     * cap, and bit for bit where {@code (|q_law|/q_cap)^8} rounds away against 1. */
    static double saturationGap(double qLaw,double qCap){return qLaw==0?0:1-saturated(qLaw,qCap)/qLaw;}
    /**
     * The floor of {@code 1 - (|q|/q_cap)^8} in {@link #unsaturated}: a law flow at most {@code 1e-6^(-1/8)} = 5.62 times the
     * cap. Near the cap the difference loses its digits (the cap itself is recomputed from the states), and there
     * {@link #saturated} of 5.62 caps is within 1.3e-7 of the cap with a slope dq/dq_law of about 2e-7: the node balances
     * start right and only the plain hydraulic row keeps a gap, along the flat direction.
     */
    static final double SATURATION_FLOOR=1e-6;
    /**
     * The law flow that {@link #saturated} carries as {@code q} under the cap {@code qCap}: its inverse,
     * {@code q_law = q (1 - (|q|/q_cap)^8)^(-1/8)}, the difference floored at {@link #SATURATION_FLOOR}; {@code q} itself without a
     * cap, and bit for bit where {@code (|q|/q_cap)^8} rounds away against 1 (a hundredth of the cap). A job start's stand-in
     * law flows are the committed transported ones ({@link #replayStart}); the step's start takes them through this.
     */
    static double unsaturated(double q,double qCap) {
        if(!(qCap>0)||!(qCap<Double.POSITIVE_INFINITY))return q;
        double r=Math.abs(q)/qCap,r2=r*r,r4=r2*r2,r8=r4*r4;
        return q*DeterministicMath.pow(Math.max(1-r8,SATURATION_FLOOR),-1/CAP_EXPONENT);
    }
    /** {@code dq / dq_law} of {@link #saturated} at {@code qLaw}: {@code (1 + (q_law/q_cap)^8)^(-9/8)}, 1 without a cap. */
    static double saturationSlope(double qLaw,double qCap) {
        if(!(qCap>0)||!(qCap<Double.POSITIVE_INFINITY))return 1;
        double r=Math.abs(qLaw)/qCap,r2=r*r,r4=r2*r2,r8=r4*r4;
        return DeterministicMath.pow(1+r8,-(CAP_EXPONENT+1)/CAP_EXPONENT);
    }
    /**
     * The driving pressure of one end of a connection: the node's pressure plus the static offset of the port at that
     * end ({@link PortStreams#portHead}: the level head at a vessel's LIQUID port, zero elsewhere). Every static driving pressure the
     * solver states (the hydraulic row, the pass's column choice, the start-of-solve closures, the start flows, the valve
     * start head, a mover's carry and shutoff margin ({@link DeviceModes#demand}) and the reopen test)
     * reads an end's pressure through here and nowhere else, because they must agree: a closure decided on one pressure
     * and reopened on another bottles a line for good. The offset is a pressure, so it applies in both directions.
     */
    /**
     * The height a one-block tank's level head is stated over (decision D9, option B): one metre, its own height at the
     * default 1 m3 volume; a prismatic tank of this height over the footprint {@code V/H}. A drum states its own height in
     * its inventory ({@link PassiveNetwork.Inventory#levelHeight}; batch 2026-10-15-custom-equipment-rendering): its
     * apex-to-apex length standing, its diameter lying.
     */
    public static final double LEVEL_HEAD_HEIGHT=1;
    /** The viscosity of what leaves a node through {@code end} at a vanishing flow; the bulk's at a BULK end and when the
     * state holds none of the phases. */
    double endViscosity(int node,FluidThermodynamics.State s,PortEnd end) {
        var particles=particles(node);double oil=PhaseDraw.oilShare(model,s,end);
        if(PhaseDraw.mixed(oil))return PortStreams.mixedViscosity(model,s,oil,viscosities,particles);
        int phase=PhaseDraw.leading(model,s,end,oil);
        return phase<0?viscosity(s,null,particles):model.phaseViscosity(s,phase,viscosities,null,particles);
    }
    /**
     * Each node's particle vector for the interval (batch 2026-11-16-solute-reaction-system, WP5v): kg of the particle
     * factor's tags per kg of each component, from the node's own contents on the interval's initial graph
     * ({@link NetworkReduction#particles(FluidThermodynamics, PassiveNetwork)}); every stream leaving a node reads its
     * node's. Null, or a node past its end: the model's default. State the solver computes again each interval.
     */
    private double[][] particles;
    /** Sets the nodes' particle vectors for the interval to come ({@link PassiveIntervalSolver}); null reads the default. */
    void particles(double[][] value){particles=value;}
    /** Node {@code node}'s particle vector ({@link #particles}). */
    double[] particles(int node) {
        var p=particles;
        return p==null||node<0||node>=p.length||p[node]==null?model.defaultParticles():p[node];
    }
    /** The nodes' particle vectors the interval was solved with, null where none was set. */
    double[][] particleVectors(){return particles;}
    /** What a stream drawn at {@code specificEnthalpy} (J/kg) and {@code temperature} arrives as through {@code pipe} at
     * {@code flow}: its specific enthalpy and temperature after the side ({@link StepEquations#sideHeat}, the temperature off the same
     * curve); unchanged through a plain connection. A seed's reading: a junction a heater boils is seeded with its vapour. */
    double[] delivered(PassiveNetwork graph,PassiveNetwork.Pipe pipe,double specificEnthalpy,double temperature,double flow,Runnable checkpoint) {
        return delivered(graph,pipe,specificEnthalpy,temperature,flow,Double.NaN,checkpoint);
    }
    /** The same, with the receiving end at {@code receiverPressure} (Pa; NaN for the pressure the curve was sampled at): a
     * fired coil's stream is delivered on its set enthalpy at that pressure (P2), without its fitting's heat, and its
     * temperature is read on the curve shifted by the set enthalpy's move, so the set enthalpy at that pressure reads the
     * set temperature. */
    double[] delivered(PassiveNetwork graph,PassiveNetwork.Pipe pipe,double specificEnthalpy,double temperature,double flow,double receiverPressure,Runnable checkpoint) {
        int donor=flow>0?pipe.first():pipe.second();
        return through(pipe,donor,pipe.heat()==null||flow==0?null:sideCurve(graph,pipe,donor,checkpoint),specificEnthalpy,temperature,flow,receiverPressure);
    }
    /**
     * The same for {@code stream}, which a balance states at the donor as it goes: its curve is the one of the state {@code sampled}
     * keeps for the connection's end (the donor's own where it keeps none), or a new one where that misreads the stream
     * ({@link #misreads}). On the old stream's curve an air cooler that hydrogen reached first and oil after it gave gas at its set
     * temperature with 212 kJ/kg too little: no state of that gas, and each search for it took 75,000 evaluations to say so
     * (batch 2026-12-23-test-world-hydroprocessing, fault 33).
     */
    double[] delivered(PassiveNetwork graph,PassiveNetwork.Pipe pipe,FluidThermodynamics.State stream,FluidThermodynamics.State[] sampled,double flow,double receiverPressure,Runnable checkpoint) {
        int end=flow>0?0:1,donor=end==0?pipe.first():pipe.second();
        double specificEnthalpy=PortStreams.endSpecificEnthalpy(model,stream,PortEnd.drawn(graph,pipe,flow));HeatCurve curve=null;
        if(pipe.heat()!=null&&flow!=0) {
            var base=sampled[end]!=null?sampled[end]:curveState(graph,pipe,donor);curve=sideCurve(graph,pipe,donor,base,checkpoint);
            if(base!=stream&&(curve==null||misreads(curve,graph,pipe,donor,base,stream))){sampled[end]=stream;curve=sideCurve(graph,pipe,donor,stream,checkpoint);}
        }
        return through(pipe,donor,curve,specificEnthalpy,stream.temperature(),flow,receiverPressure);
    }
    private double[] through(PassiveNetwork.Pipe pipe,int donor,@Nullable HeatCurve curve,double specificEnthalpy,double temperature,double flow,double receiverPressure) {
        if(curve==null)return new double[]{specificEnthalpy,temperature};
        var line=pipe.heat().setPoint()&&Double.isFinite(receiverPressure)?setLine(pipe,donor):null;
        if(line==null) {
            double out=specificEnthalpy+pipe.heat().heat(curve,specificEnthalpy,flow)/Math.abs(flow);
            return new double[]{out,curve.temperatureAt(out)};
        }
        // Section 9: a set point on a plateau's ramp delivers a part condensed or boiled at the saturation temperature there.
        var ramp=setRamp(pipe,donor);
        if(ramp!=null||!(pipe.heat() instanceof FiredCoil)) {
            var law=pipe.heat();double move=receiverPressure-line[0];
            double out=specificEnthalpy+law.heat(curve,specificEnthalpy,flow,line[1],line[2],move,0,0,0,ramp)/Math.abs(flow);
            if(ramp!=null)return new double[]{out,ramp.temperatureAt(out,move)};
            return new double[]{out,curve.temperatureAt(out-(line[1]*move+line[2]*move*move))};
        }
        var coil=(FiredCoil)pipe.heat();double move=receiverPressure-line[0];
        double out=specificEnthalpy+coil.heat(curve,specificEnthalpy,flow,line[1],line[2],move,0,0,0)/Math.abs(flow);
        double shift=coil.setEnthalpy(curve,line[1],line[2],move)-curve.enthalpyAt(coil.setTemperature());
        return new double[]{out,curve.temperatureAt(out-shift)};
    }
    /**
     * The heat curve (plan section 5.1) of the stream {@code pipe} draws from {@code node} in {@code graph}: the amounts its
     * end's port draws at the node's state ({@link PortStreams#endMoles}; a drum's liquid draw has its own bubble point, not the
     * drum's whole mixture's), at the node's pressure ({@link #curvePressure}: a fired coil's at its outlet's), over the node's temperature and the side's wall temperatures, 10 K
     * beyond each, inside the numerical box. Past that span the curve extends its end lines (AGENTS.md "Thermo validity").
     * Null where the end draws nothing. A curve kept for the same stream and span takes new films without a flash (an air
     * cooler's planned fans, W4).
     */
    HeatCurve sideCurve(PassiveNetwork graph,PassiveNetwork.Pipe pipe,int node,Runnable checkpoint){return sideCurve(graph,pipe,node,curveState(graph,pipe,node),checkpoint);}
    private HeatCurve sideCurve(PassiveNetwork graph,PassiveNetwork.Pipe pipe,int node,FluidThermodynamics.State start,Runnable checkpoint) {
        int end=node==pipe.first()?0:1;var drawn=PortEnd.at(graph,pipe,node);
        var kept=sideCurves.computeIfAbsent(pipe.id(),id->new SideCurve[2]);var old=kept[end];var law=pipe.heat();double pressure=curvePressure(graph,pipe,node,start);var particles=particles(node);
        if(keeps(old,start,pressure,drawn,law)&&Arrays.equals(old.particles(),particles)) {
            // From here on the curve is this interval's: a fresh solver samples it at this very state.
            if(old.interval()!=interval)kept[end]=old=old.in(interval);
            if(old.films().equals(law.films())||old.curve()==null)return old.curve();
            var curve=old.curve().withFilms(law.films());kept[end]=new SideCurve(old.coldest(),old.hottest(),law.films(),drawn,old.start(),old.pressure(),curve,particles,old.setSlope(),old.setCurvature(),old.target(),old.ramp(),interval);return curve;
        }
        double[] amounts=PortStreams.endMoles(model,start,drawn);double total=0;for(double n:amounts)total+=n;
        HeatCurve curve=null;var line=SetLine.NONE;
        if(total>0&&PortStreams.endMass(model,start,drawn)>0) {
            double low=Math.max(NumericalBox.MINIMUM_TEMPERATURE,Math.min(start.temperature(),law.coldest())-10);
            double high=Math.min(NumericalBox.MAXIMUM_TEMPERATURE,Math.max(start.temperature(),law.hottest())+10);
            heatCurveSamples++;if(inResidual)heatCurvesInResidual++;
            curve=HeatCurve.sample(model,amounts,pressure,low,high,law.films(),particles,checkpoint);
            if(law.setPoint())line=setParabola(law,curve,amounts,pressure,particles,checkpoint);
        }
        kept[end]=new SideCurve(law.coldest(),law.hottest(),law.films(),drawn,start,pressure,curve,particles,line.slope(),line.curvature(),law.setPointTemperature(),line.ramp(),interval);
        return curve;
    }
    /** The state {@code node}'s end of {@code pipe} is sampled at: the donor's as the step starts, or the one this solve moved it to. */
    private FluidThermodynamics.State curveState(PassiveNetwork graph,PassiveNetwork.Pipe pipe,int node) {
        var moved=movedDonors.get(pipe.id());var state=moved==null?null:moved[node==pipe.first()?0:1];
        return state!=null?state:graph.reservoirs().get(node).state();
    }
    /**
     * As a pass begins, the curve of a heat side's end at a fitting is of the stream the pass starts with there ({@code seeds}: what comes in, mixed with the stock), where that is
     * of another make than the step's start ({@link #misreads}, on the curve kept; an end without one takes its first there). Waiting for a converged pass to say so
     * ({@link #resampledDonors}), a gas with 4 % of oil at 435 K left a wall of 474 K at 760 K on the curve of the hydrogen the fitting had held, and no pass converged
     * (batch 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md section 14). A composition that stands keeps its curve.
     */
    private void startingDonors(PassiveNetwork graph,List<FluidThermodynamics.State> seeds) {
        for(var pipe:graph.pipes()) {
            if(pipe.heat()==null)continue;
            for(int end=0;end<2;end++) {
                int node=end==0?pipe.first():pipe.second();var fitting=graph.reservoirs().get(node);if(!fitting.junction()||fitting.fixed())continue;
                var base=curveState(graph,pipe,node);var seed=seeds.get(node);var drawn=PortEnd.at(graph,pipe,node);
                if(base==seed||!(PortStreams.endMass(model,base,drawn)>0)||!(PortStreams.endMass(model,seed,drawn)>0)
                        ||!(shareMoved(PortStreams.endMoles(model,base,drawn),PortStreams.endMoles(model,seed,drawn))>DONOR_SHARE))continue;
                if(curveKept(graph,pipe,node)&&!misreads(sideCurves.get(pipe.id())[end].curve(),graph,pipe,node,base,seed))continue;
                movedDonors.computeIfAbsent(pipe.id(),id->new FluidThermodynamics.State[2])[end]=seed;
            }
        }
    }
    /**
     * Whether a converged pass's heat sides drew a stream of another composition than their curves': each such donor's curve is
     * then sampled on {@code states}, the pass's own ({@link #misreads}). A composition that stands never samples again.
     */
    private boolean resampledDonors(PassiveNetwork graph,StepEquations equations,double[] flows,List<FluidThermodynamics.State> states) {
        boolean any=false;
        for(int edge=0;edge<flows.length;edge++) {
            var pipe=graph.pipes().get(edge);if(pipe.heat()==null||flows[edge]==0)continue;
            int end=flows[edge]>0?0:1,node=end==0?pipe.first():pipe.second();if(graph.reservoirs().get(node).fixed())continue;
            var curve=equations.passCurve(edge,end);if(curve==null)continue;
            var now=states.get(node);if(!misreads(curve,graph,pipe,node,curveState(graph,pipe,node),now))continue;
            movedDonors.computeIfAbsent(pipe.id(),id->new FluidThermodynamics.State[2])[end]=now;donorSamples++;any=true;
        }
        return any;
    }
    /**
     * Whether {@code curve}, sampled on the stream {@code pipe} draws from {@code node} at {@code base}, is not the curve of the one it
     * draws at {@code now}: a mass share moved by more than {@link #DONOR_SHARE}, and that puts the temperature the curve reads more
     * than {@link #DONOR_KELVIN} further off the state's than on {@code base} (the curve's own interpolation is not the composition's error).
     */
    private boolean misreads(HeatCurve curve,PassiveNetwork graph,PassiveNetwork.Pipe pipe,int node,FluidThermodynamics.State base,FluidThermodynamics.State now) {
        var drawn=PortEnd.at(graph,pipe,node);
        if(!(PortStreams.endMass(model,base,drawn)>0)||!(PortStreams.endMass(model,now,drawn)>0))return false;
        if(!(shareMoved(PortStreams.endMoles(model,base,drawn),PortStreams.endMoles(model,now,drawn))>DONOR_SHARE))return false;
        double read=curve.temperatureAt(PortStreams.endSpecificEnthalpy(model,now,drawn))-now.temperature();
        double own=curve.temperatureAt(PortStreams.endSpecificEnthalpy(model,base,drawn))-base.temperature();
        return Math.abs(read-own)>DONOR_KELVIN;
    }
    /** The largest change of a compound's mass share between two streams, by their moles. */
    double shareMoved(double[] a,double[] b){return shareMoved(model,a,b);}
    static double shareMoved(FluidThermodynamics model,double[] a,double[] b) {
        double ma=0,mb=0,moved=0;for(int c=0;c<a.length;c++){double w=model.molecularWeight(c);ma+=a[c]*w;mb+=b[c]*w;}
        for(int c=0;c<a.length;c++){double w=model.molecularWeight(c);moved=Math.max(moved,Math.abs(a[c]*w/ma-b[c]*w/mb));}
        return moved;
    }
    /**
     * A set point's enthalpy along its outlet's pressure (P2 for a fired coil; HEAT_CONTROL_PLAN.md section 9 for an air cooler
     * on an outlet temperature): {@code {b, c}} of {@code h_set(P) = h0 + b (P − P0) + c (P − P0)²} through {@code P0}
     * ({@code curve}'s pressure) and {@code P0 (1 ± CURVE_SPAN)}, each the enthalpy at the set temperature (the plateau's
     * liquid end for a cooled side, {@link HeatCurve#lowestEnthalpyAt}; its vapour end for a heated one), off P0 from one flash
     * at that temperature on the same amounts ({@link HeatCurve#specificEnthalpy}). {0, 0}, the set enthalpy at P0 alone, where
     * a flash fails or a pressure leaves the numerical box.
     *
     * <p>Section 9: where {@code curve} holds a plateau ({@link HeatCurve#plateau}), the plateau is sampled again a factor
     * {@link SetPointRamp#PLATEAU_SPAN} off P0 each way ({@link #plateauRamp}). Where both hold one and the set temperature
     * lies within {@link SetPointRamp#BAND} of the saturation temperatures they span, the line is the plateau's ramp
     * ({@link SetPointRamp}, quadratics in ln P through the three plateaus). Elsewhere the parabola above.</p>
     */
    private SetLine setParabola(HeatLaw law,HeatCurve curve,double[] amounts,double pressure,double[] particles,Runnable checkpoint) {
        return setParabola(law.setPointTemperature(),law.cools(),law.films(),curve,amounts,pressure,particles,checkpoint);
    }
    /** {@link #setParabola(HeatLaw,HeatCurve,double[],double,double[],Runnable)} for the set temperature {@code t}, K, on a cooled
     * side where {@code cools} (the plateau's liquid end), with {@code films}: a fitted bypass's target too ({@link #bypassRow}). */
    private SetLine setParabola(double t,boolean cools,HeatCurve.Films films,HeatCurve curve,double[] amounts,double pressure,double[] particles,Runnable checkpoint) {
        double d=CURVE_SPAN*pressure,below=pressure-d,above=pressure+d;
        if(!(d>0))return SetLine.NONE;
        RuntimeException[] cancelled={null};
        Runnable guarded=()->{try{checkpoint.run();}catch(RuntimeException cancel){cancelled[0]=cancel;throw cancel;}};
        var ramp=plateauRamp(curve,amounts,pressure,films,particles,guarded,cancelled);
        if(ramp!=null) {
            double under=ramp.saturationAt(ramp.below()-pressure),over=ramp.saturationAt(ramp.above()-pressure);
            if(t>=Math.min(under,over)-SetPointRamp.BAND&&t<=Math.max(under,over)+SetPointRamp.BAND)return new SetLine(0,0,ramp);
        }
        if(!NumericalBox.contains(t-2,below)||!NumericalBox.contains(t+2,above))return SetLine.NONE;
        double lo,hi;
        try {
            lo=HeatCurve.specificEnthalpy(model,amounts,below,t,guarded);hi=HeatCurve.specificEnthalpy(model,amounts,above,t,guarded);
        } catch(RuntimeException refusal) {
            if(refusal==cancelled[0])throw refusal;
            return SetLine.NONE;
        }
        double mid=cools?curve.lowestEnthalpyAt(t):curve.enthalpyAt(t),b=(hi-lo)/(2*d),c=(hi-2*mid+lo)/(2*d*d);
        return Double.isFinite(b)&&Double.isFinite(c)?new SetLine(b,c,null):SetLine.NONE;
    }
    /**
     * The plateau ramp of the stream {@code amounts} whose curve at {@code pressure} Pa is {@code curve} (section 9 with the
     * owner's amendment of 2026-11-23), or null where {@code curve} holds no plateau, a sample fails or holds none, or the
     * fit is invalid. The plateau is sampled again at {@code P0 / PLATEAU_SPAN} and {@code P0 PLATEAU_SPAN}, each clamped into
     * the numerical box, each over 10 K about the saturation temperature Clausius-Clapeyron puts it at from P0's plateau,
     * {@code 1/T = 1/T0 − R ln(P/P0) / (M L)}, M the stream's molar mass and L its latent heat (J/kg) at P0: the plateau of
     * steam at 190 kPa moves 23 K to 2 P0, beyond {@code curve}'s own span. A refusal the checkpoint threw is rethrown.
     */
    @Nullable SetPointRamp plateauRamp(HeatCurve curve,double[] amounts,double pressure,HeatCurve.Films films,double[] particles,Runnable checkpoint) {
        RuntimeException[] cancelled={null};
        Runnable guarded=()->{try{checkpoint.run();}catch(RuntimeException cancel){cancelled[0]=cancel;throw cancel;}};
        return plateauRamp(curve,amounts,pressure,films,particles,guarded,cancelled);
    }
    private @Nullable SetPointRamp plateauRamp(HeatCurve curve,double[] amounts,double pressure,HeatCurve.Films films,double[] particles,Runnable guarded,RuntimeException[] cancelled) {
        var centre=curve.plateau(SetPointRamp.BAND);
        if(centre==null)return null;
        double moles=0,mass=0;
        for(int c=0;c<amounts.length;c++){moles+=amounts[c];mass+=amounts[c]*model.molecularWeight(c);}
        double latent=SetPointRamp.saturatedVapour(centre)-SetPointRamp.saturatedLiquid(centre),molar=mass/moles;
        double below=Math.max(pressure/SetPointRamp.PLATEAU_SPAN,NumericalBox.MINIMUM_PRESSURE),above=Math.min(pressure*SetPointRamp.PLATEAU_SPAN,NumericalBox.MAXIMUM_PRESSURE);
        if(!(latent>0)||!(molar>0)||!(below<pressure)||!(above>pressure))return null;
        double[] low,high;
        try {
            low=plateauAt(amounts,pressure,below,centre[0],molar*latent,films,particles,guarded);
            high=plateauAt(amounts,pressure,above,centre[0],molar*latent,films,particles,guarded);
        } catch(RuntimeException refusal) {
            if(refusal==cancelled[0])throw refusal;
            return null;
        }
        if(low==null||high==null)return null;
        try{return SetPointRamp.fit(pressure,centre,below,low,above,high);}
        catch(IllegalArgumentException invalid){return null;}
    }
    /** The plateau of {@code amounts} at {@code at} Pa, sampled over 10 K about Clausius-Clapeyron's saturation temperature
     * from {@code saturation} K at {@code pressure} Pa and the molar latent heat {@code latent} J/mol ({@link #plateauRamp}). */
    private double @Nullable [] plateauAt(double[] amounts,double pressure,double at,double saturation,double latent,HeatCurve.Films films,double[] particles,Runnable guarded) {
        double inverse=1/saturation-com.wormzjl.icheme.science.thermo.PengRobinsonKernel.GAS_CONSTANT*DeterministicMath.log(at/pressure)/latent;
        if(!(inverse>0))return null;
        double estimate=1/inverse,low=Math.max(NumericalBox.MINIMUM_TEMPERATURE,estimate-10),high=Math.min(NumericalBox.MAXIMUM_TEMPERATURE,estimate+10);
        if(!(low<high)||!NumericalBox.contains(low,at)||!NumericalBox.contains(high,at))return null;
        return HeatCurve.sample(model,amounts,at,low,high,films,particles,guarded).plateau(SetPointRamp.BAND);
    }
    /** The pressure (Pa) {@code node}'s end of {@code pipe}'s kept curve was sampled at and its set-enthalpy parabola
     * ({@link SideCurve#setSlope}, {@link SideCurve#setCurvature}), {@code {P0, b, c}}; null where none is kept (P2). */
    double @Nullable [] setLine(PassiveNetwork.Pipe pipe,int node) {
        var kept=sideCurves.get(pipe.id());var old=kept==null?null:kept[node==pipe.first()?0:1];
        return old==null||old.curve()==null?null:new double[]{old.pressure(),old.setSlope(),old.setCurvature()};
    }
    /** {@code node}'s end of {@code pipe}'s set point ramp (section 9), null where its curves hold no plateau about the set point. */
    @Nullable SetPointRamp setRamp(PassiveNetwork.Pipe pipe,int node) {
        var kept=sideCurves.get(pipe.id());var old=kept==null?null:kept[node==pipe.first()?0:1];
        return old==null||old.curve()==null?null:old.ramp();
    }
    /**
     * What a fired coil delivering into {@code receiver} puts on its set point over a step of {@code dt} s (P2): the
     * receiving fitting's buffer over the step, m_J/dt (kg/s, {@link PassiveNetwork#bufferMass}, the mass its junction row
     * mixes), and its specific enthalpy as the step starts, E/m_J (J/kg; a junction's energy field is in enthalpy form,
     * {@link PassiveNetwork#mintedJunction}). Null for a receiver that is not a sized junction, or {@code dt} 0.
     */
    double @Nullable [] fitting(PassiveNetwork graph,PassiveNetwork.Reservoir receiver,double dt) {
        if(!(dt>0)||!receiver.junction()||PassiveNetwork.unsized(receiver))return null;
        double mass=PassiveNetwork.bufferMass(receiver,model);
        return mass>0?new double[]{mass/dt,receiver.inventory().internalEnergy()/mass}:null;
    }
    /** Per fired coil, by connection id, what its duty left over its stream's own demand as {@link #plan} planned the step
     * (W, {@link FiredCoil#headroom}): the bound of its fitting's heat in that step (P2). State of the step, refilled by
     * every plan. */
    private final Map<Long,Double> headrooms=new HashMap<>();
    /**
     * The control each air cooler on an outlet temperature last had its share read back under, by connection id
     * ({@link #readBack}; a job start takes them from the committed interval's graph, {@link #replayStart}): {@link #plan}
     * leaves such a share standing and forecasts the share of a cooler not read back under its control yet.
     */
    private final Map<Long,HeatControl> readBackControls=new HashMap<>();
    /** {@code pipe}'s planned headroom ({@link #headrooms}); unbounded for a step no plan set it for. */
    double headroom(long pipe){return headrooms.getOrDefault(pipe,Double.POSITIVE_INFINITY);}
    /**
     * The pressure {@code pipe}'s curve from {@code node} is sampled at: the node's, except a fired coil's, whose set point is
     * its outlet's temperature (owner, 2026-11-18: the controller reads the coil outlet). There the stream leaves at the
     * pressure of the end it delivers to, below its inlet's by the coil's drop, and the same enthalpy at that lower pressure
     * flashes colder: on the inlet's curve the review plant's coil read 620 K at full firing against its 638 K set point,
     * 300 kPa in and 262 kPa out. An outlet with no pressure yet takes the inlet's. That is the outlet's pressure as the step
     * starts; the step reads the set enthalpy at the outlet's pressure in its own iterate, on the parabola sampled about this
     * one ({@link #setParabola}, P2 of batch 2026-11-23-drum-island-hold).
     */
    double curvePressure(PassiveNetwork graph,PassiveNetwork.Pipe pipe,int node){return curvePressure(graph,pipe,node,curveState(graph,pipe,node));}
    private static double curvePressure(PassiveNetwork graph,PassiveNetwork.Pipe pipe,int node,FluidThermodynamics.State start) {
        double inlet=start.pressure();
        if(!(pipe.heat() instanceof FiredCoil))return inlet;
        double outlet=graph.reservoirs().get(node==pipe.first()?pipe.second():pipe.first()).state().pressure();
        return outlet>0&&Double.isFinite(outlet)?outlet:inlet;
    }
    private boolean keeps(SideCurve old,FluidThermodynamics.State start,double pressure,PortEnd drawn,HeatLaw law) {
        return old!=null&&old.drawn().equals(drawn)&&old.coldest()==law.coldest()&&old.hottest()==law.hottest()
                &&Double.compare(old.target(),law.setPointTemperature())==0&&(old.start()==start&&old.pressure()==pressure||standsFor(old,start,pressure));
    }
    /**
     * Whether curve {@code old}, sampled in this interval, serves the stream of {@code now} at {@code pressure} as well: a steady line's steps
     * each end on a new state of the same stream, and each took a curve of its own, some twenty flashes (batch
     * 2026-12-23-test-world-hydroprocessing: four in five of a settled unit's curves). An interval's first curve is always sampled on the
     * committed state, so a retained solver and a fresh one read the same.
     */
    private boolean standsFor(SideCurve old,FluidThermodynamics.State now,double pressure) {
        if(old.interval()!=interval||old.curve()==null||!(Math.abs(pressure-old.pressure())<=CURVE_PRESSURE*old.pressure()))return false;
        // The curve spans the stream's temperature and the wall's, 10 K beyond each.
        if(!(Math.abs(now.temperature()-old.start().temperature())<=5))return false;
        double[] was=PortStreams.endMoles(model,old.start(),old.drawn()),is=PortStreams.endMoles(model,now,old.drawn());
        return PortStreams.endMass(model,now,old.drawn())>0&&shareMoved(was,is)<=CURVE_MOVE;
    }
    /** Whether {@link #sideCurve} gives {@code node}'s end of {@code pipe} without a flash march: a curve kept for its
     * stream and span (new films are applied without one), or an end that draws nothing. */
    boolean curveKept(PassiveNetwork graph,PassiveNetwork.Pipe pipe,int node) {
        var start=curveState(graph,pipe,node);int end=node==pipe.first()?0:1;var drawn=PortEnd.at(graph,pipe,node);
        var kept=sideCurves.get(pipe.id());
        if(keeps(kept==null?null:kept[end],start,curvePressure(graph,pipe,node),drawn,pipe.heat()))return true;
        double[] amounts=PortStreams.endMoles(model,start,drawn);double total=0;for(double n:amounts)total+=n;
        return !(total>0&&PortStreams.endMass(model,start,drawn)>0);
    }
    /** A stream's curve and the specific enthalpy (J/kg) it arrives at. */
    record KeptCurve(HeatCurve curve,double inlet) {}
    /**
     * The curve of {@code node}'s end of {@code pipe} without a flash march (D16): {@link #sideCurve} where it keeps one for
     * the end's stream as it stands ({@link #curveKept}), else the curve it sampled last for that end, at the state it was
     * sampled from; null where it keeps none or the end draws nothing.
     */
    @org.jetbrains.annotations.Nullable KeptCurve keptCurve(PassiveNetwork graph,PassiveNetwork.Pipe pipe,int node,Runnable checkpoint) {
        if(curveKept(graph,pipe,node)) {
            var curve=sideCurve(graph,pipe,node,checkpoint);
            return curve==null?null:new KeptCurve(curve,PortStreams.endSpecificEnthalpy(model,graph.reservoirs().get(node).state(),PortEnd.at(graph,pipe,node)));
        }
        var kept=sideCurves.get(pipe.id());var old=kept==null?null:kept[node==pipe.first()?0:1];
        return old==null||old.curve()==null?null:new KeptCurve(old.curve(),PortStreams.endSpecificEnthalpy(model,old.start(),old.drawn()));
    }
    /**
     * {@code graph} with each local heat actuator planned for a step that starts with {@code flows} (kg/s per connection, in
     * {@code graph}'s order; null where none is known) on its donor's curve (batch 2026-10-27-heat-exchanger-design): a fired
     * coil's firing share ({@link FiredCoil#planned}, W6; it fires fully where its end draws nothing), a controlled air
     * cooler's louvers and fans ({@link AirCooled#planned}, W4; one on an outlet temperature keeps the share {@link #readBack}
     * left under the same control, {@link #readBackControls}), and the flue gas of a convection coil whose radiant coil is
     * in this island: the radiant coil's planned heat at the step's start ({@link ConvectionCoil#flueOf}). Each stays fixed
     * inside the step's Newton; the next step plans it again from where this one ended. An exchanger side's bypass needs its
     * partner and is planned per slice ({@link #couple}), as is a convection coil's flue gas from another island's radiant
     * coil. {@code graph} itself where nothing changes.
     *
     * <p>Every air cooler's bank also takes its UA for the heat page (decision D16 of batch 2026-11-16-fouling-corrosion,
     * {@link AirCooled#conductance(HeatCurve,double,double)}), on its planned air: a controlled one's on the curve it is
     * planned on, another's on a curve kept without a flash ({@link #keptCurve}); none where the step starts with no flow.
     * A reading within {@link ExchangerRelay.Conductance#DEADBAND} of the last stands.</p>
     */
    /** Whether {@code graph} has a heat actuator {@link #plan} sets from the step's start flows: a fired coil or a controlled air cooler. */
    static boolean plansHeat(PassiveNetwork graph) {
        for(var pipe:graph.pipes())if(pipe.heat() instanceof FiredCoil||pipe.heat() instanceof AirCooled cooled&&cooled.control()!=null)return true;
        return false;
    }
    public PassiveNetwork plan(PassiveNetwork graph,double[] flows,Runnable checkpoint) {
        List<PassiveNetwork.Pipe> pipes=null;
        Map<Long,Double> radiant=null;
        headrooms.clear();
        for(int e=0;e<graph.pipes().size();e++) {
            var pipe=graph.pipes().get(e);
            if(!(pipe.heat() instanceof FiredCoil)&&!(pipe.heat() instanceof AirCooled))continue;
            boolean known=flows!=null&&flows.length==graph.pipes().size();double flow=known?flows[e]:0;
            if(pipe.heat() instanceof AirCooled cooled&&cooled.control()==null) {
                // An air cooler without a controller plans nothing: only its UA, where the step's start flow is known.
                if(!known)continue;
                var read=flow==0?null:keptCurve(graph,pipe,flow>=0?pipe.first():pipe.second(),checkpoint);
                var value=flow==0?null:read==null?cooled.conductance():cooled.conductance(read.curve(),read.inlet(),flow);
                if(ExchangerRelay.Conductance.same(value,cooled.conductance()))continue;
                if(pipes==null)pipes=new ArrayList<>(graph.pipes());
                pipes.set(e,pipe.withHeat(cooled.withConductance(value)));
                continue;
            }
            int donor=flow>=0?pipe.first():pipe.second();var curve=sideCurve(graph,pipe,donor,checkpoint);
            double inlet=curve==null?0:PortStreams.endSpecificEnthalpy(model,graph.reservoirs().get(donor).state(),PortEnd.at(graph,pipe,donor));
            HeatLaw planned=switch(pipe.heat()) {
                case FiredCoil coil->{
                    // P2: what the duty leaves over the stream's own demand bounds the heat its fitting may take in the step.
                    headrooms.put(pipe.id(),curve==null?coil.available():coil.headroom(curve,inlet,flow));
                    yield curve==null?coil.unplanned():coil.planned(curve,inlet,flow);
                }
                // A set point (section 9) solves its heat in the step and reads its share back after it: a share read back under
                // the same control stands (it seeds the step's start, delivered without the receiver's pressure), so a steady
                // plant keeps its graph; one not read back yet (a fresh solver, a new target) is forecast for the first step.
                case AirCooled cooled->curve==null?cooled.withConductance(null)
                        :(cooled.setPoint()&&java.util.Objects.equals(readBackControls.get(pipe.id()),cooled.control())?cooled:cooled.planned(curve,inlet,flow)).withConductance(null);
                default->pipe.heat();
            };
            if(planned instanceof AirCooled cooled&&curve!=null) {
                var value=cooled.conductance(curve,inlet,flow);var last=((AirCooled)pipe.heat()).conductance();
                planned=cooled.withConductance(ExchangerRelay.Conductance.same(value,last)?last:value);
            }
            if(planned instanceof FiredCoil){if(radiant==null)radiant=new HashMap<>();radiant.put(pipe.id(),curve==null?0:planned.heat(curve,inlet,flow));}
            if(planned.equals(pipe.heat())&&!(planned instanceof AirCooled cooled&&cooled.conductance()!=((AirCooled)pipe.heat()).conductance()))continue;
            if(pipes==null)pipes=new ArrayList<>(graph.pipes());
            pipes.set(e,pipe.withHeat(planned));
        }
        if(radiant!=null)for(int e=0;e<graph.pipes().size();e++) {
            var pipe=pipes==null?graph.pipes().get(e):pipes.get(e);
            if(!(pipe.heat() instanceof ConvectionCoil coil)||!radiant.containsKey(coil.radiant()))continue;
            var planned=coil.withFlue(ConvectionCoil.flueOf(radiant.get(coil.radiant())));
            if(planned.equals(coil))continue;
            if(pipes==null)pipes=new ArrayList<>(graph.pipes());
            pipes.set(e,pipe.withHeat(planned));
        }
        return pipes==null?graph:new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());
    }
    /**
     * {@code graph} with the flue gas of each convection coil whose radiant coil is in another island (the owner's test of
     * 2026-10-28, proposal F1): the radiant coil's heat as its island committed it as of the slice start, from the coil's
     * read ({@link ExchangerRelay.Read#heatRate}); none without a read. A radiant coil in this island plans it at each step
     * instead ({@link #plan}). {@code graph} itself where nothing changes.
     */
    private static PassiveNetwork flueGas(PassiveNetwork graph,Map<Long,ExchangerRelay.Read> reads) {
        List<PassiveNetwork.Pipe> pipes=null;
        for(int e=0;e<graph.pipes().size();e++) {
            var pipe=graph.pipes().get(e);if(!(pipe.heat() instanceof ConvectionCoil coil))continue;
            boolean local=false;for(var other:graph.pipes())if(other.id()==coil.radiant()&&other.heat() instanceof FiredCoil)local=true;
            if(local)continue;
            var read=reads.get(pipe.id());
            var planned=coil.withFlue(ConvectionCoil.flueOf(read==null?0:read.heatRate()));
            if(planned.equals(coil))continue;
            if(pipes==null)pipes=new ArrayList<>(graph.pipes());
            pipes.set(e,pipe.withHeat(planned));
        }
        return pipes==null?graph:new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());
    }
    /**
     * {@code graph} with each coupled exchanger side planned for a slice of {@code seconds} s (batch
     * 2026-10-27-heat-exchanger-design, plan section 5.2, W3; {@link ExchangerRelay#plan}): its wall, give-back and sit-out,
     * from its read in {@code reads} (by connection id) and its own stream at the slice start, drawn at {@code flows} (kg/s
     * per connection in {@code graph}'s order; null where none is known, which plans with no flow). Both streams' curves
     * span both inlets, 10 K beyond on a grid of {@link #SPAN_GRID}, at each stream's own pressure. A side without a read, or whose end draws nothing,
     * gets a flat wall at its own temperature and moves no heat. {@code graph} itself where no side is coupled.
     *
     * <p>A side whose read names an operation (W8, plan section 7) works a real valve. A bypass valve: the side is planned on
     * its stream and the bypass's together, its controller's bypass share goes to the valve as a mass flow target, and the
     * side's own bypass stays shut (its give-back on the flow that crosses it). A feed valve: its target is the operation's
     * ratio times the other side's flow as read. A target within {@link #VALVE_DEADBAND} of the valve's stands, so a steady
     * plant keeps its graph.
     */
    public PassiveNetwork couple(PassiveNetwork graph,Map<Long,ExchangerRelay.Read> reads,double[] flows,double seconds,Runnable checkpoint) {
        bypassRows.clear();
        graph=pools(graph,reads,seconds,checkpoint);
        graph=flueGas(graph,reads);
        List<PassiveNetwork.Pipe> pipes=null;
        boolean known=flows!=null&&flows.length==graph.pipes().size();
        for(int e=0;e<graph.pipes().size();e++) {
            var pipe=graph.pipes().get(e);if(!(pipe.heat() instanceof HeatSide law)||!law.coupled())continue;
            var side=law;
            double flow=known?flows[e]:0;
            int donor=flow>=0?pipe.first():pipe.second();var start=graph.reservoirs().get(donor).state();var end=PortEnd.at(graph,pipe,donor);
            var read=reads.getOrDefault(pipe.id(),ExchangerRelay.Read.NONE);var partner=read.partner();
            var operation=read.operation();int valve=operation==null?-1:valvePipe(graph,operation.valve());
            boolean bypassed=valve>=0&&!operation.feed()&&flow>=0;
            var physical=operation==null?null:operation.physicalBypass();
            var trim=physical==null?null:physical.controller();
            int trimValve=trim==null?-1:valvePipe(graph,physical.valve());
            int exchangerValve=trim==null?-1:valvePipe(graph,physical.exchangerValve());
            // Leave the branches to their hydraulic laws until an accepted forward flow supplies a trim basis. A controlled
            // station has both taps (ExchangerRelay.PhysicalBypass).
            double around=trimValve>=0&&known?flows[trimValve]:0;
            double feed=physical==null?flow+around:physical.feed().flow(graph,flows);
            boolean trimValid=trimValve>=0&&known&&flow>=0&&around>=0&&feed>0&&physical.product().flow(graph,flows)>=0
                    &&exchangerValve>=0&&flows[exchangerValve]>=0
                    &&!((FlowControl.ControlValve)graph.pipes().get(trimValve).control()).bare()
                    &&!((FlowControl.ControlValve)graph.pipes().get(exchangerValve).control()).bare();
            double trimTarget=Double.NaN;
            if(bypassed) {
                // The side's stream as its controller sees it: what crosses it and what the bypass valve passes.
                double legacyAround=known?Math.max(0,flows[valve]):0;flow+=legacyAround;
                side=side.withInputs(side.wall(),flow>0?legacyAround/flow:0,side.giveBack(),side.active(),side.limit());
            }
            double[] flat=new double[side.cells()];Arrays.fill(flat,start.temperature());
            var planned=side.withInputs(flat,side.bypass(),0,1).withConductance(null);
            double regulated=Double.NaN;
            if(PortStreams.endMass(model,start,end)>0) {
                double own=PortStreams.endSpecificEnthalpy(model,start,end),low=start.temperature(),high=low;
                // A kettle's tube side reads its pool (W7): the vessel's contents, isothermal, no stream.
                boolean pool=partner!=null&&partner.pool();
                boolean drawn=partner!=null&&(pool||PortStreams.endMass(partnerModel(partner),partner.donor(),partner.end())>0);
                if(drawn){low=Math.min(low,partner.donor().temperature());high=Math.max(high,partner.donor().temperature());}
                // A column's side gives or takes its heat to the column's floor or ceiling, through its change of phase: the curve spans it.
                if(read.ceiling()>0){low=Math.min(low,read.ceiling());high=Math.max(high,read.ceiling());}
                // On a grid, so that a stream that stands keeps its curve while the other's temperature creeps.
                low=Math.max(NumericalBox.MINIMUM_TEMPERATURE,SPAN_GRID*Math.floor((low-10)/SPAN_GRID));high=Math.min(NumericalBox.MAXIMUM_TEMPERATURE,SPAN_GRID*Math.ceil((high+10)/SPAN_GRID));
                var curve=spannedCurve(model,start,end,low,high,side.films(),particles(donor),checkpoint);
                var other=!drawn||pool?null:spannedCurve(partnerModel(partner),partner.donor(),partner.end(),low,high,partner.law().films(),partner.particlesOn(partnerModel(partner)),checkpoint);
                var stream=curve==null?null:new ExchangerRelay.Stream(curve,own,flow,side,true);
                var remote=other==null?null:new ExchangerRelay.Stream(other,PortStreams.endSpecificEnthalpy(partnerModel(partner),partner.donor(),partner.end()),partner.massFlow(),partner.law(),false);
                if(stream!=null&&pool)planned=ExchangerRelay.plan(side,stream,partner.bath(),read);
                else if(stream!=null)planned=ExchangerRelay.plan(side,stream,remote,read,seconds);
                // The step reads the side's heat on the curve its wall was planned on: the walls lie between the two inlets.
                if(curve!=null&&planned.coldest()-10>=low&&planned.hottest()+10<=high)
                    sideCurves.computeIfAbsent(pipe.id(),id->new SideCurve[2])[donor==pipe.first()?0:1]=new SideCurve(planned.coldest(),planned.hottest(),side.films(),end,start,start.pressure(),curve,
                            particles(donor),0,0,planned.setPointTemperature(),null,interval);
                // A column's water side (U2): the flow that carries the heat the column asks for, the water rising its range but
                // staying under the ceiling; water at or over the ceiling can take nothing, and its valve holds. A column's heating
                // side (W4, a reboiler's tubes) gives its heat down to the floor: the flow is the heat rate over h(inlet) − h(floor);
                // a stream at or under the floor can give nothing, and its valve holds.
                if(curve!=null&&valve>=0&&operation.column()&&read.ceiling()>0) {
                    if(read.gives()) {
                        double fall=own-curve.enthalpyAt(read.ceiling());
                        if(fall>0)regulated=-read.heatRate()/fall;
                    } else {
                        double outlet=Math.min(curve.temperatureAt(own)+operation.rise(),read.ceiling()),rise=curve.enthalpyAt(outlet)-own;
                        if(rise>0)regulated=read.heatRate()/rise;
                    }
                }
            }
            double target=Double.NaN;
            if(bypassed) {
                double share=planned.bypass();target=share*flow;
                planned=planned.withInputs(planned.wall(),0,share<.99?planned.giveBack()/(1-share):planned.giveBack(),planned.active(),planned.limit());
            } else if(valve>=0&&operation.column())target=regulated;
            else if(valve>=0&&operation.feed()&&partner!=null)target=operation.ratio()*Math.abs(partner.feedMassFlow());
            pipes=withValveTarget(graph,pipes,valve,target,false);
            // A fitted bypass (HEAT_CONTROL_PLAN.md section 10): the share of the feed through the exchanger is mixing arithmetic on
            // the legs' own outflows as the slice starts (ExchangerRelay.mixing): one leg regulates to its part of the feed, the
            // other stands open, so the feed follows the line (paired).
            var legs=trimValid?mixing(graph,pipe,flow,physical,trimValve,feed,flows,side,checkpoint):null;var mixing=legs==null?null:legs.mixing();
            if(mixing!=null){trimTarget=paired(graph,pipes,exchangerValve,trimValve,mixing.share(),feed,flows);pipes=withValveTarget(graph,pipes,exchangerValve,pairedPassage,true);}
            pipes=withValveTarget(graph,pipes,trimValve,trimTarget,true);
            // Stage 2: the regulating leg holds the target by the legs' energy balance in the step (bypassRow). Legs always carry
            // a mixing, so paired set pairedRegulates just above.
            if(legs!=null)bypassRow(graph,pipe,flow,physical,pairedRegulates?exchangerValve:trimValve,trimValve,flows,legs,side,checkpoint);
            // The side's limit: a share at its end short of the target, or held back by the low limit, shows on its status.
            if(mixing!=null)planned=planned.withInputs(planned.wall(),planned.bypass(),planned.giveBack(),planned.active(),mixing.limit());
            // The unit's UA (D16) is a reading: one within its deadband of the last stands, so a steady plant keeps its graph.
            if(planned.equals(law)&&ExchangerRelay.Conductance.same(planned.conductance(),law.conductance()))continue;
            if(pipes==null)pipes=new ArrayList<>(graph.pipes());
            pipes.set(e,pipe.withHeat(planned));
        }
        return pipes==null?graph:new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());
    }
    /** The exchanger valve's target {@link #paired} set last: the passage leg's part, or its open target; and whether that leg
     * regulates. */
    private double pairedPassage;private boolean pairedRegulates;
    /**
     * A fitted pair's valve targets for {@code share} of {@code feed} (kg/s, as the slice starts) through the exchanger: one leg
     * regulates to its part of the feed and the other stands open ({@link #openTarget}), so the line's hydraulics set the feed.
     * The bypass leg regulates first; a regulating leg that ended the last slice under its target with a forward flow (it stood
     * open, short of it: it cannot pass more) hands the regulation to the other, and one shut at its lower stop keeps it; a part of zero shuts its leg exactly. The bypass valve's target is returned, the exchanger
     * valve's left in {@link #pairedPassage}.
     */
    private double paired(PassiveNetwork graph,@Nullable List<PassiveNetwork.Pipe> pipes,int exchangerValve,int bypassValve,double share,double feed,double[] flows) {
        var lines=pipes==null?graph.pipes():pipes;
        var passageLaw=(FlowControl.ControlValve)lines.get(exchangerValve).control();var bypassLaw=(FlowControl.ControlValve)lines.get(bypassValve).control();
        double passage=share*feed,around=feed-passage;
        // The leg standing open carries a target above the whole feed; with none, the bypass regulates.
        boolean passageRegulates=bypassLaw.massTarget()>feed&&passageLaw.massTarget()<=feed;
        double last=passageRegulates?passageLaw.massTarget():bypassLaw.massTarget(),carried=passageRegulates?flows[exchangerValve]:flows[bypassValve];
        if(last>0&&carried>0&&carried<last*(1-VALVE_DEADBAND)-1e-6)passageRegulates=!passageRegulates;
        if(passage==0)passageRegulates=true;else if(around==0)passageRegulates=false;
        pairedPassage=passageRegulates?passage:openTarget(graph,exchangerValve);pairedRegulates=passageRegulates;
        return passageRegulates?openTarget(graph,bypassValve):around;
    }
    /**
     * A flow valve's target that stands it open by its own law (a flow valve asked for more than its line passes stands open,
     * {@code DeviceModes}): the velocity cap's mass flow through its connection on the donor's state as the slice starts,
     * {@code rho A_min v_cap}, which its saturated flow never reaches.
     */
    private double openTarget(PassiveNetwork graph,int valve) {
        var pipe=graph.pipes().get(valve);double most=0;
        for(int node:new int[]{pipe.first(),pipe.second()}){var s=graph.reservoirs().get(node).state();if(s.volume()>0)most=Math.max(most,s.mass()/s.volume()*pipe.minimumArea()*model.velocityLimit(s));}
        return most;
    }
    /**
     * A fitted bypass's share for the slice ({@link ExchangerRelay#mixing}): the stream leaving the exchanger's body (the side's
     * receiving end, at {@code sideFlow}) and the bypass valve's outflow (its donor's end), both as the slice starts, against the
     * target on the feed's curve at the mixer's pressure (the split's stream; the side's donor and receiving end where a tap's
     * connection is not in the island). The region between the valves and the product tap holds no heat, so their mix is the product's at steady state for
     * any layout of the legs.
     */
    private @Nullable Legs mixing(PassiveNetwork graph,PassiveNetwork.Pipe pipe,double sideFlow,ExchangerRelay.PhysicalBypass physical,int bypassValve,
                                                   double feed,double[] flows,HeatSide side,Runnable checkpoint) {
        var control=physical.controller();
        int donor=sideFlow>=0?pipe.first():pipe.second(),out=sideFlow>=0?pipe.second():pipe.first();
        var bypass=graph.pipes().get(bypassValve);int from=flows[bypassValve]>=0?bypass.first():bypass.second();
        var leaving=graph.reservoirs().get(out).state();var around=graph.reservoirs().get(from).state();
        if(PortStreams.endMass(model,leaving,PortEnd.at(graph,pipe,out))<=0||PortStreams.endMass(model,around,PortEnd.at(graph,bypass,from))<=0)return null;
        double passage=PortStreams.endSpecificEnthalpy(model,leaving,PortEnd.at(graph,pipe,out));
        double bypassed=PortStreams.endSpecificEnthalpy(model,around,PortEnd.at(graph,bypass,from));
        HeatCurve product=null;
        int split=donor,mixer=out;var feedPipe=pipe;
        if(physical.feed().index(graph)>=0){feedPipe=graph.pipes().get(physical.feed().index(graph));split=physical.feed().forward()?feedPipe.second():feedPipe.first();}
        if(physical.product().index(graph)>=0){var productPipe=graph.pipes().get(physical.product().index(graph));mixer=physical.product().forward()?productPipe.first():productPipe.second();}
        var start=graph.reservoirs().get(split).state();double pressure=graph.reservoirs().get(mixer).state().pressure();
        if(control.target()==HeatControl.Target.OUTLET_TEMPERATURE||control.lowLimit()>0) {
            double low=Math.min(Math.min(start.temperature(),leaving.temperature()),around.temperature()),high=Math.max(Math.max(start.temperature(),leaving.temperature()),around.temperature());
            if(control.target()==HeatControl.Target.OUTLET_TEMPERATURE){low=Math.min(low,control.value());high=Math.max(high,control.value());}
            if(control.lowLimit()>0){low=Math.min(low,control.lowLimit());high=Math.max(high,control.lowLimit());}
            low=Math.max(NumericalBox.MINIMUM_TEMPERATURE,low-10);high=Math.min(NumericalBox.MAXIMUM_TEMPERATURE,high+10);
            // The same feed recombines downstream: the target and the low limit on its curve at the mixer's pressure.
            product=coupledCurve(model,start,PortEnd.at(graph,feedPipe,split),pressure,low,high,side.films(),particles(split),checkpoint);
            if(product==null)return null;
        }
        return new Legs(ExchangerRelay.mixing(control,passage,bypassed,feed,product,Math.clamp(sideFlow/feed,0,1)),passage,bypassed,mixer,product,
                PortStreams.endMoles(model,start,PortEnd.at(graph,feedPipe,split)),pressure,particles(split));
    }
    /** A fitted bypass's legs as the slice starts ({@link #mixing}): its share, the body's and the bypass valve's outflows (J/kg),
     * the mixer's node, and the feed's curve at the mixer's pressure (Pa) with the amounts and particles it was sampled on
     * (null where no target needs it). */
    private record Legs(ExchangerRelay.Mixing mixing,double passage,double bypassed,int mixer,@Nullable HeatCurve product,double[] amounts,double pressure,double[] particles) {}
    /**
     * The smallest spread of the enthalpies (J/kg) a fitted bypass's row in the step is formed on ({@link #bypassRow}): of the
     * streams arriving at the mixer. A numerical guard on the row's
     * conditioning, not physics: the row's slope in an inflow is that stream's distance from the target, at most this spread;
     * under it the slice keeps its mass target.
     */
    static final double MIX_AUTHORITY=1000;
    /**
     * A fitted bypass's row in the step (HEAT_CONTROL_PLAN.md section 10, stage 2): on the regulating valve, in place of its
     * mass target, what the target means at the step's point. An outlet temperature: the streams arriving at the mixer mix to
     * it, {@code sum q_i (h_i − h_T) = 0} over the connections that flowed into the mixer as the slice started ({@code inflows}),
     * {@code q_i} its flow into the mixer and {@code h_i} its donor's specific enthalpy, {@code h_T} the target's enthalpy at the
     * mixer's pressure ({@link BypassRow#target}). The fittings between the legs and the mixer, which hold the old fluid as the
     * flows change, are inside what the row sees, and a mixer whose inflow stays on the target stays on it. Over the arriving
     * streams' enthalpy spread as the slice starts, so it reads in kg/s.
     *
     * @param side        the exchanger side's connection id
     * @param bypass      the bypass valve's connection id
     * @param mixer       the mixer's node id
     * @param inflows     the connections (ids) of the mixer whose flow into it was zero or more as the slice started: an outlet
     *                    temperature's sum
     * @param limit       the side's limit as the slice planned it ({@link ExchangerRelay#mixing}): the status while the valve regulates
     * @param passage     whether the row stands on the exchanger valve (a pair's passage leg regulating), else on the bypass valve
     * @param enthalpy    h_T at {@code pressure}, J/kg (the plateau's liquid end on a cooled side, its vapour end on a heated one)
     * @param pressure    the pressure the feed's curve was sampled at, Pa: the mixer's as the slice starts
     * @param slope       h_T's slope in the mixer's pressure, J/kg per Pa ({@link #setParabola})
     * @param curvature   its curvature, J/kg per Pa²
     * @param ramp        the plateau's ramp where the feed's curve holds one about the target (section 9), else null
     * @param temperature the target, K
     * @param scale       the arriving streams' enthalpy spread, J/kg
     */
    record BypassRow(long side,long bypass,long mixer,long[] inflows,HeatControl.Limit limit,boolean passage,double enthalpy,double pressure,double slope,double curvature,
                     @Nullable SetPointRamp ramp,double temperature,double scale) {
        /** h_T at the mixer's pressure {@code mixerPressure} Pa, J/kg: section 9's parabola, or its ramp on a plateau. */
        double target(double mixerPressure) {
            double move=mixerPressure-pressure;
            return ramp!=null?ramp.enthalpy(temperature,move):enthalpy+move*(slope+move*curvature);
        }
    }
    /** Per regulating valve of a fitted bypass on a target, by its connection id, its row in the step ({@link BypassRow}). State
     * of the slice, refilled by every {@link #couple}, as {@link #headrooms} by {@link #plan}. */
    private final Map<Long,BypassRow> bypassRows=new HashMap<>();
    /** The row valve connection {@code valve} holds in the step, null for none ({@link #bypassRows}). */
    @Nullable BypassRow bypassRow(long valve){return bypassRows.get(valve);}
    /** Whether any valve holds a {@link BypassRow} this slice. */
    boolean bypassRows(){return !bypassRows.isEmpty();}
    /**
     * Forms {@code regulating}'s {@link BypassRow} for the slice where the target names one: an outlet temperature, or a low
     * limit holding the mix (its temperature's row). Only where the slice's share lies strictly inside 0 to 1 and the
     * enthalpies the row weighs spread {@link #MIX_AUTHORITY} or more: the streams of the mixer's connections that flow into
     * it or not at all as the slice starts (a leg shut at its stop is a stop of its valve, not a degenerate row). Elsewhere, and in manual, the mass
     * target stands.
     */
    private void bypassRow(PassiveNetwork graph,PassiveNetwork.Pipe pipe,double sideFlow,ExchangerRelay.PhysicalBypass physical,int regulating,int bypassValve,
                           double[] flows,Legs legs,HeatSide side,Runnable checkpoint) {
        var control=physical.controller();var mixing=legs.mixing();double span=legs.passage()-legs.bypassed();
        if(!(mixing.share()>0&&mixing.share()<1))return;
        boolean low=mixing.limit()==HeatControl.Limit.LOW_LIMIT;
        if(control.target()==HeatControl.Target.MANUAL&&!low)return;
        long valve=graph.pipes().get(regulating).id(),around=graph.pipes().get(bypassValve).id(),mixer=graph.reservoirs().get(legs.mixer()).id();
        var product=legs.product();if(product==null)return;
        // The streams arriving at the mixer as the slice starts, and their spread.
        var inflows=new ArrayList<Long>();double lowest=Double.POSITIVE_INFINITY,highest=Double.NEGATIVE_INFINITY;
        for(int e=0;e<graph.pipes().size();e++) {
            var p=graph.pipes().get(e);int m=legs.mixer();
            if(p.first()!=m&&p.second()!=m||(p.second()==m?flows[e]:-flows[e])<0)continue;
            int from=p.second()==m?p.first():p.second();var donor=graph.reservoirs().get(from).state();
            if(PortStreams.endMass(model,donor,PortEnd.at(graph,p,from))<=0)continue;
            double h=PortStreams.endSpecificEnthalpy(model,donor,PortEnd.at(graph,p,from));
            inflows.add(p.id());lowest=Math.min(lowest,h);highest=Math.max(highest,h);
        }
        if(!(highest-lowest>=MIX_AUTHORITY))return;
        double t=low?control.lowLimit():control.value();boolean cools=span<0;
        var line=setParabola(t,cools,side.films(),product,legs.amounts(),legs.pressure(),legs.particles(),checkpoint);
        bypassRows.put(valve,new BypassRow(pipe.id(),around,mixer,inflows.stream().mapToLong(Long::longValue).toArray(),mixing.limit(),regulating!=bypassValve,
                cools?product.lowestEnthalpyAt(t):product.enthalpyAt(t),legs.pressure(),line.slope(),line.curvature(),line.ramp(),t,highest-lowest));
    }
    /** The curve of the stream drawn through {@code end} from {@code state} on {@code on}, at the state's own pressure ({@link #coupledCurve}). */
    private @Nullable HeatCurve spannedCurve(FluidThermodynamics on,FluidThermodynamics.State state,PortEnd end,double low,double high,HeatCurve.Films films,double[] particles,Runnable checkpoint) {
        return coupledCurve(on,state,end,state.pressure(),low,high,films,particles,checkpoint);
    }
    /**
     * A heat curve for a slice's plan: {@link HeatCurve#sample} of the stream's {@link PortStreams#endMoles} at {@code pressure}, null where the end
     * draws nothing; the one kept for that request where this side, its partner's or another solver has asked for it ({@link SharedCurves}).
     */
    private @Nullable HeatCurve coupledCurve(FluidThermodynamics on,FluidThermodynamics.State state,PortEnd end,double pressure,double low,double high,HeatCurve.Films films,
                                             double[] particles,Runnable checkpoint) {
        var kept=SharedCurves.kept(on,state,end,pressure,low,high,films,particles);
        if(kept!=null){coupledCurveCalls++;return kept;}
        double[] amounts=PortStreams.endMoles(on,state,end);
        if(!(PhaseLayout.sum(amounts)>0)||!(PortStreams.endMass(on,state,end)>0))return null;
        var curve=HeatCurve.sample(on,amounts,pressure,low,high,films,particles,checkpoint);
        coupledCurveCalls++;coupledCurveSamples++;
        SharedCurves.keep(on,state,end,pressure,low,high,films,particles,curve);
        return curve;
    }
    private static @Nullable List<PassiveNetwork.Pipe> withValveTarget(PassiveNetwork graph,
            @Nullable List<PassiveNetwork.Pipe> pipes,int valve,double target,boolean exactShutoff) {
        if(Double.isNaN(target))return pipes;
        var driven=(pipes==null?graph.pipes():pipes).get(valve);
        var law=(FlowControl.ControlValve)driven.control();
        // Even a small positive leg target must reopen a shut leg, and the end limits must close it exactly.
        if(law.source()==FlowControl.ValveSource.MASS_FLOW&&(!exactShutoff||(target==0)==(law.massTarget()==0))
                &&Math.abs(target-law.massTarget())<=VALVE_DEADBAND*Math.max(law.massTarget(),target)+1e-6)return pipes;
        if(pipes==null)pipes=new ArrayList<>(graph.pipes());
        pipes.set(valve,driven.withControl(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,
                law.targetPressure(),Math.max(0,target),law.volumeTarget(),law.sensor(),law.revision())));
        return pipes;
    }
    /** The grid (K) the ends of a coupled side's curves lie on ({@link #couple}). */
    private static final double SPAN_GRID=5;
    /** A planned valve target within this share of the valve's stands (W8): a steady plant keeps its graph, so it certifies. */
    public static final double VALVE_DEADBAND=1e-3;
    /**
     * The same for a unit port's valve while its line is solved ({@link #ports}). A line at rest stands within {@link #VALVE_DEADBAND}
     * (its unit's own question, {@code IslandCoordinator.portPlanned}); a line that is awake took its target in steps of a thousandth
     * too, and a gas loop, which adds such a step up, swung on it for good (batch 2026-12-23-test-world-hydroprocessing).
     */
    static final double PORT_DEADBAND=1e-5;
    /**
     * Batch 2026-10-28-column-operation (plan 4.2 and 4.3): {@code graph} with each running column's port planned for the
     * slice ({@link PortPlan}). An outlet's generator stands at its account's composition and the planned temperature, at
     * the port's pressure and its own volume, holding the account's solids in their ratio to the moles; each port's boundary valve regulates the mass flow planned for it, measured
     * by the column ({@link PortPlan#COLUMN_SENSOR}; a valve the column works is never bare). A generator already at the
     * planned state and a target within {@link #PORT_DEADBAND} of the valve's stand, so a steady plant keeps its graph; a
     * standing target above the plan's bound ({@link PortPlan#most}, what the slice may ask of the account) does not, so a
     * valve never takes more than its account (batch 2026-11-26-desalter-unit: a desalter unit plans its whole account, and its valve kept a
     * target up to 0.1 % above it). A valve that bounds two columns takes the lower plan and the lower bound. Whether a
     * generator is already at the planned state is {@link #stands}. A plan that states its node's pressure ({@link PortPlan#pressure}) moves
     * the node there: an outlet's fluid at that pressure, an inlet's stand-in, the ambient, as its compile makes it.
     */
    public PassiveNetwork ports(PassiveNetwork graph,Map<Long,PortPlan> plans,Runnable checkpoint) {
        if(plans.isEmpty())return graph;
        List<PassiveNetwork.Reservoir> nodes=null;List<PassiveNetwork.Pipe> pipes=null;
        var lowest=new HashMap<Long,Double>();var most=new HashMap<Long,Double>();
        for(var plan:plans.values()){lowest.merge(plan.valve(),plan.massTarget(),Math::min);most.merge(plan.valve(),plan.most(),Math::min);}
        for(var plan:plans.values()) {
            int node=-1;for(int i=0;i<graph.reservoirs().size();i++)if(graph.reservoirs().get(i).id()==plan.node()){node=i;break;}
            if(node<0)continue;
            var n=graph.reservoirs().get(node);
            if(plan.moles()==null&&!plan.holds(n)) {
                if(nodes==null)nodes=new ArrayList<>(graph.reservoirs());
                var state=NetworkReduction.ambient(model,plan.pressure());
                // The node keeps its volume to the bit: the stand-in's cubic metre comes back a rounding off at some pressures.
                nodes.set(node,new PassiveNetwork.Reservoir(n.id(),n.elevation(),state,n.kind(),new PassiveNetwork.Inventory(n.inventory().volume(),PhaseLayout.totalAmounts(state),state.internalEnergy(),state.solids())));
            }
            if(plan.moles()!=null) {
                if(n.kind()!=PassiveNetwork.NodeKind.GENERATOR)throw new IllegalArgumentException("An outlet port is a generator");
                double t=plan.temperature(),p=plan.holds(n)?n.state().pressure():plan.pressure();var x=plan.moles();
                // An outlet at its account's enthalpy (L0 of batch 2026-11-17-column-cold-feed): already there within the deadband,
                // else the temperature whose flash holds it, the planned one where the PH equilibrium does not converge.
                if(!plan.holds(n)||!stateStands(n,plan)) {
                    if(plan.byEnthalpy())t=enthalpyTemperature(plan,p,x,checkpoint);
                    var unit=model.flashTP(t,p,x,checkpoint);double factor=n.inventory().volume()/unit.volume();
                    for(int c=0;c<x.length;c++)x[c]*=factor;
                    var state=model.flashTP(t,p,x,checkpoint);
                    // A pure fluid on its saturation line: T and P do not fix the state, the enthalpy does, and the T,P flash picks
                    // a phase (a steam account 0.085 J/mol under the dew point at the port's 10 bar came back as 49 kmol of
                    // saturated liquid; follow-up "cut-unit outlets certify"). Where that flash misses the account's enthalpy,
                    // the generator holds the PH equilibrium's state, its phase split kept, scaled to the generator's volume.
                    if(plan.byEnthalpy()&&!atEnthalpy(state,plan.enthalpy(),t)) {
                        var unitPH=equilibriumState(plan,t,p,plan.moles(),checkpoint);
                        if(unitPH!=null&&unitPH.volume()>0) {
                            double scale=n.inventory().volume()/unitPH.volume();
                            var scaledMoles=plan.moles();for(int c=0;c<scaledMoles.length;c++)scaledMoles[c]*=scale;
                            var scaled=equilibriumState(plan,unitPH.temperature(),p,scaledMoles,checkpoint);
                            if(scaled!=null&&atEnthalpy(scaled,plan.enthalpy(),t)){state=scaled;factor=scale;}
                        }
                    }
                    if(!plan.solids().empty())state=state.withSolids(plan.solids().scale(factor));
                    if(nodes==null)nodes=new ArrayList<>(graph.reservoirs());
                    var amounts=PhaseLayout.totalAmounts(state);
                    // WP7a: the account's tags in the same ratio to the generator's moles as the plan's to its own.
                    var tags=plan.tags()==null?null:plan.tags().rescaled(plan.moles(),amounts);
                    nodes.set(node,new PassiveNetwork.Reservoir(n.id(),n.elevation(),state,n.kind(),new PassiveNetwork.Inventory(n.inventory().volume(),amounts,state.internalEnergy(),state.solids()).withTags(tags)));
                }
                else {
                    // WP7a: a generator that stands keeps no tags the account no longer has (the debit is what the pass books): its
                    // tags are the plan's on its own moles, replaced alone (no flash) unless they stand too.
                    var tags=ownTags(n,plan);
                    if(!tagsStand(n,plan)) {
                        if(nodes==null)nodes=new ArrayList<>(graph.reservoirs());
                        nodes.set(node,new PassiveNetwork.Reservoir(n.id(),n.elevation(),n.state(),n.kind(),n.inventory().withTags(tags)));
                    }
                }
            }
            int valve=-1;
            // A port's valve is on the run out of its node; a void that is its own valve's port (a converter's drain) has it on the run into it.
            boolean into=plan.valve()==plan.node()&&n.kind()==PassiveNetwork.NodeKind.VOID;
            for(int e=0;e<graph.pipes().size();e++){var pipe=graph.pipes().get(e);if(pipe.control() instanceof FlowControl.Valve&&graph.reservoirs().get(into?pipe.second():pipe.first()).id()==plan.valve()){valve=e;break;}}
            if(valve<0)continue;
            var driven=pipes==null?graph.pipes().get(valve):pipes.get(valve);var law=(FlowControl.Valve)driven.control();
            double target=lowest.get(plan.valve());
            if(law instanceof FlowControl.ControlValve c&&c.source()==FlowControl.ValveSource.MASS_FLOW&&PortPlan.COLUMN_SENSOR.equals(c.sensor())
                    &&(target>0||c.massTarget()==0)&&Math.abs(target-c.massTarget())<=PORT_DEADBAND*Math.max(c.massTarget(),target)+1e-6
                    &&c.massTarget()<=most.get(plan.valve()))continue;
            var volume=law instanceof FlowControl.ControlValve c?c.volumeTarget():.01;long revision=law instanceof FlowControl.ControlValve c?c.revision():0;
            if(pipes==null)pipes=new ArrayList<>(graph.pipes());
            pipes.set(valve,driven.withControl(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,law.targetPressure(),target,volume,PortPlan.COLUMN_SENSOR,revision)));
        }
        return nodes==null&&pipes==null?graph:new PassiveNetwork(nodes==null?graph.reservoirs():nodes,pipes==null?graph.pipes():pipes,graph.scheduledTransfers());
    }
    /**
     * A generator at a planned enthalpy stands still while its own enthalpy per mole is within this many of the PH
     * equilibrium's tolerance ({@code FluidTpEquilibrium.SPECIFICATION_TOLERANCE}, per mole R T) of the plan's: ten, so a
     * generator set by a converged flash keeps its graph at the next slice. About 0.05 J/mol at 600 K, a millikelvin of oil.
     */
    public static final double ENTHALPY_DEADBAND=10*com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium.SPECIFICATION_TOLERANCE;
    /**
     * What {@link #stands} takes for a trace: a component under one part in a million of its stream's moles, and a tag on a
     * carrier under one part in a thousand million of its mass ({@link com.wormzjl.icheme.science.solute.StockContents#TRACE},
     * what a reading counts as none). What a column's start left in its accounts washes out at 8 % of itself a cycle down to
     * nothing: without a floor a steady column's products never stand still.
     */
    public static final double TRACE_SHARE=1e-6;
    /**
     * Whether outlet port {@code n}'s generator may stand as it is for {@code plan} (batch 2026-12-23-engine-rest-rhythm), so
     * that a steady plant keeps its graph and its islands rest: its composition, its enthalpy or temperature and its tags are
     * the plan's. Exactly (1e-12; {@link #ENTHALPY_DEADBAND}) for a plan that takes its whole account or that nobody asks
     * again ({@link PortPlan#taken}). For any other within the valves' own deadband ({@link #VALVE_DEADBAND}): each
     * component's share of the moles and each tag on each carrier within a thousandth of itself or a trace ({@link
     * #TRACE_SHARE}), the enthalpy within a thousandth of R T (5 J/mol at 600 K, 0.01 to 0.07 K of a liquid); but only where the
     * account covers the slice's take part by part, the valve's deadband on top and {@link PortPlan#DUST} aside, so the
     * generator never gives more than the account has. The account is debited by what the island books, so what the two makeups
     * differ by stays in the account and moves it, until this says no.
     */
    public static boolean stands(PassiveNetwork.Reservoir n,PortPlan plan) {
        return plan.holds(n)&&(plan.moles()==null||stateStands(n,plan)&&tagsStand(n,plan));
    }
    /** As {@link #stands(PassiveNetwork.Reservoir, PortPlan)}, for a generator set to {@code given}, an outlet's plan of another makeup, whose moles weigh {@code mass} kg. */
    public static boolean stands(PortPlan given,double mass,PortPlan plan) {
        return plan.moles()==null||given.solids().empty()&&makeupStands(given.moles(),given.enthalpy(),given.temperature(),plan)&&tagsStand(given.moles(),given.tags(),mass,plan);
    }
    private static boolean stateStands(PassiveNetwork.Reservoir n,PortPlan plan) {
        if(!n.state().solids().empty())return false;
        var x=PhaseLayout.totalAmounts(n.state());
        return makeupStands(x,n.state().enthalpy()/total(x),n.state().temperature(),plan);
    }
    /** Whether {@code moles} of {@code h} J/mol at {@code t} K, no solids among them, may stand for {@code plan} ({@link #stands}). */
    private static boolean makeupStands(double[] moles,double h,double t,PortPlan plan) {
        if(!plan.solids().empty()||!sameShares(moles,plan.moles(),plan.taken()))return false;
        return plan.byEnthalpy()?nearEnthalpy(h,plan.enthalpy(),Math.max(plan.temperature(),t),spared(plan.taken())<=1?VALVE_DEADBAND:ENTHALPY_DEADBAND):plan.temperature()==t;
    }
    /** The plan's tags on generator {@code n}'s own moles; null untagged. */
    private static @Nullable com.wormzjl.icheme.science.solute.TagSet ownTags(PassiveNetwork.Reservoir n,PortPlan plan){return plan.tags()==null?null:plan.tags().rescaled(plan.moles(),n.inventory().moles());}
    private static boolean tagsStand(PassiveNetwork.Reservoir n,PortPlan plan){return tagsStand(n.inventory().moles(),n.inventory().tags(),n.state().mass(),plan);}
    /** Whether {@code tags} on {@code moles} of {@code mass} kg may stand for the plan's ({@link #stands}). */
    private static boolean tagsStand(double[] moles,@Nullable com.wormzjl.icheme.science.solute.TagSet tags,double mass,PortPlan plan) {
        return sameTags(tags,plan.tags()==null?null:plan.tags().rescaled(plan.moles(),moles),com.wormzjl.icheme.science.solute.StockContents.TRACE*mass,plan.taken(),PortPlan.DUST*total(moles)/total(plan.moles()));
    }
    private static double total(double[] n){double sum=0;for(double v:n)sum+=v;return sum;}
    /** The share {@code taken} of an account with the deadband a valve may stand above its target: over 1 for a whole account. */
    private static double spared(double taken){return taken*(1+VALVE_DEADBAND);}
    /** Whether a part of which the generator holds {@code held} and the account, on the same amount, {@code planned} may stand, {@code take} of the account given and {@code dust} of it no matter ({@link #stands}). */
    private static boolean stands(double held,double planned,double trace,double take,double dust) {
        return spared(take)<=1&&Math.abs(held-planned)<=VALVE_DEADBAND*Math.max(Math.abs(held),Math.abs(planned))+trace&&spared(take)*Math.abs(held)-planned*Math.signum(held)<=dust;
    }
    /** Whether {@code state}'s enthalpy per mole is the plan's {@code enthalpy} (J/mol) within {@link #ENTHALPY_DEADBAND} at {@code t}. */
    private static boolean atEnthalpy(FluidThermodynamics.State state,double enthalpy,double t) {
        double total=total(PhaseLayout.totalAmounts(state));
        return total>0&&nearEnthalpy(state.enthalpy()/total,enthalpy,Math.max(t,state.temperature()),ENTHALPY_DEADBAND);
    }
    /** Whether two enthalpies, J/mol, agree within {@code deadband} of R {@code t}. */
    private static boolean nearEnthalpy(double a,double b,double t,double deadband){return Math.abs(a-b)<=deadband*com.wormzjl.icheme.science.thermo.PengRobinsonKernel.GAS_CONSTANT*t;}
    /**
     * The temperature at which {@code x} holds the plan's enthalpy per mole at pressure {@code p}: the PH equilibrium's,
     * guessed at the plan's temperature; the plan's temperature where it does not converge (a rejected trial, never a hold: the
     * column books the residual).
     */
    private double enthalpyTemperature(PortPlan plan,double p,double[] x,Runnable checkpoint) {
        double total=0;for(double n:x)total+=n;
        FluidThermodynamics.State at;
        try{at=model.equilibriumPH(plan.temperature(),p,plan.enthalpy()*total,x.clone(),checkpoint);}catch(IllegalArgumentException refused){at=null;}
        return at!=null&&at.temperature()>0&&Double.isFinite(at.temperature())?at.temperature():plan.temperature();
    }
    /** The PH equilibrium of {@code x} at {@code p} holding the plan's enthalpy per mole, guessed at {@code t}; null where it does
     * not converge (a rejected trial, never a hold: the T,P flash's state then stands). */
    private FluidThermodynamics.State equilibriumState(PortPlan plan,double t,double p,double[] x,Runnable checkpoint) {
        double total=0;for(double n:x)total+=n;
        try{var at=model.equilibriumPH(t,p,plan.enthalpy()*total,x.clone(),checkpoint);return at!=null&&at.temperature()>0&&Double.isFinite(at.temperature())?at:null;}
        catch(IllegalArgumentException refused){return null;}
    }
    /** Whether two generators' tags agree to 1e-12 relative per (tag, carrier), both null included (WP7a), or stand: {@code trace} kg, {@code take}, {@code dust} kg ({@link #stands}). */
    static boolean sameTags(com.wormzjl.icheme.science.solute.TagSet a,com.wormzjl.icheme.science.solute.TagSet b,double trace,double take,double dust) {
        if(a==null||b==null)return a==b;
        if(a.tags()!=b.tags()||a.carriers()!=b.carriers())return false;
        for(int t=0;t<a.tags();t++)for(int c=0;c<a.carriers();c++){double x=a.get(t,c),y=b.get(t,c);if(Math.abs(x-y)>1e-12*Math.max(Math.abs(x),Math.abs(y))&&!stands(x,y,trace,take,dust))return false;}
        return true;
    }
    /** Whether {@code a} and {@code b} hold the same shares of their totals, to 1e-12, or {@code a} stands for {@code take} of {@code b} ({@link #stands}). */
    private static boolean sameShares(double[] a,double[] b,double take) {
        double ta=0,tb=0;for(double v:a)ta+=v;for(double v:b)tb+=v;
        if(!(ta>0)||!(tb>0)||a.length!=b.length)return false;
        for(int c=0;c<a.length;c++)if(spared(take)>1?Math.abs(a[c]/ta-b[c]/tb)>1e-12:!stands(a[c]/ta,b[c]/tb,TRACE_SHARE,take,PortPlan.DUST/tb))return false;
        return true;
    }
    /** The index of the connection the control valve at node {@code valve} drives, or -1 where the island has none. */
    private static int valvePipe(PassiveNetwork graph,long valve) {
        for(int e=0;e<graph.pipes().size();e++) {
            var pipe=graph.pipes().get(e);
            if(pipe.control() instanceof FlowControl.ControlValve&&graph.reservoirs().get(pipe.first()).id()==valve)return e;
        }
        return -1;
    }
    /**
     * {@code graph} with each kettle's pool planned for a slice of {@code seconds} s (W7, plan section 8;
     * {@link ExchangerRelay#planPool}) from its read in {@code reads} (by its key): the wall the tube side's stream as read
     * makes against the pool as it stands, the give-back and the sit-out. A pool that holds no fluid, or whose tubes draw
     * nothing, moves no heat. {@code graph} itself where it has no pool.
     */
    private PassiveNetwork pools(PassiveNetwork graph,Map<Long,ExchangerRelay.Read> reads,double seconds,Runnable checkpoint) {
        List<PassiveNetwork.Reservoir> nodes=null;
        for(int i=0;i<graph.reservoirs().size();i++) {
            // A still's fired pot (batch 2026-11-09-batch-distiller, W3) has no tubes: the still plans its firing and head at dispatch.
            var node=graph.reservoirs().get(i);var pool=node.inventory().pool();if(pool==null||pool.fired())continue;
            var read=reads.getOrDefault(pool.id(),ExchangerRelay.Read.NONE);var tube=read.partner();
            var contents=node.state();
            Pool planned;
            if(node.kind()!=PassiveNetwork.NodeKind.RESERVOIR||holdsNoFluid(node))planned=Pool.idle(pool.id(),pool.partner(),pool.area(),pool.bottom(),pool.bundle(),pool.cells(),contents.temperature());
            else {
                var bath=new ExchangerRelay.Bath(contents.temperature(),pool.film(contents,node.inventory().geometry()));
                ExchangerRelay.Stream stream=null;
                if(tube!=null&&!tube.pool()&&PortStreams.endMass(partnerModel(tube),tube.donor(),tube.end())>0) {
                    double low=Math.max(NumericalBox.MINIMUM_TEMPERATURE,Math.min(contents.temperature(),tube.donor().temperature())-10);
                    double high=Math.min(NumericalBox.MAXIMUM_TEMPERATURE,Math.max(contents.temperature(),tube.donor().temperature())+10);
                    var curve=spannedCurve(partnerModel(tube),tube.donor(),tube.end(),low,high,tube.law().films(),tube.particlesOn(partnerModel(tube)),checkpoint);
                    if(curve!=null)stream=new ExchangerRelay.Stream(curve,PortStreams.endSpecificEnthalpy(partnerModel(tube),tube.donor(),tube.end()),tube.massFlow(),tube.law(),true);
                }
                planned=ExchangerRelay.planPool(pool,bath,stream,read,seconds);
            }
            if(planned.equals(pool))continue;
            if(nodes==null)nodes=new ArrayList<>(graph.reservoirs());
            nodes.set(i,new PassiveNetwork.Reservoir(node.id(),node.elevation(),contents,node.kind(),node.inventory().withPool(planned)));
        }
        return nodes==null?graph:new PassiveNetwork(nodes,graph.pipes(),graph.scheduledTransfers());
    }
    /** The model a coupled side's other stream is read on ({@link PortStreams#spanned}, {@link PortStreams#endMass}): this
     * solver's, or that of the island that stream is in (batch 2026-11-04-refinery-compounds, V2: each island carries its own
     * compound list). The stream functions read nothing else, so no second solver is built to read it (S-06). */
    private FluidThermodynamics partnerModel(ExchangerRelay.Partner partner) {
        var other=partner.model();
        return other==null?model:other;
    }
    /** The modes whose law the velocity cap saturates ({@link #saturated}): the throttling ones, and a mover on its own law,
     * whose rise reads the flow the cap lets through. */
    static boolean saturates(FlowControl.Mode mode) {
        return mode==FlowControl.Mode.PASSIVE||mode==FlowControl.Mode.PUMP_SUCTION_LIMIT||mode==FlowControl.Mode.VALVE_OPEN||mode==FlowControl.Mode.VALVE_CONFLICT
                ||mode==FlowControl.Mode.MOVER_LAW;
    }
    /** Which phases this state carries: the four fluid flags of {@link FluidThermodynamics#phaseBits} (hydrocarbon liquid 1,
     * hydrocarbon vapour 2, free water 4, steam 8) and 16 for solids. */
    static int phaseCode(FluidThermodynamics.State state) {
        return (state.solidMoments().mass()>0?16:0)|FluidThermodynamics.phaseBits(state);
    }
    /**
     * Whether a connection in {@code mode} relates the pressures of its two ends: every open connection except one whose
     * flow is prescribed (closed, refused) or whose row fixes its first end's pressure outright
     * (a regulating valve, or a pump on its suction limit, which anchors that end instead; see {@link #pockets}).
     */
    private static boolean couples(FlowControl.Mode mode,boolean closed) {
        return !closed&&switch(mode){case CLOSED,INLET_WRONG_PHASE,VALVE_REGULATING,PUMP_SUCTION_LIMIT->false;default->true;};
    }
    /** Whether a connection in {@code mode} fixes its first end's pressure by its own row: a regulating pressure valve (its
     * set point) and a pump on its suction limit (the vapour pressure, owner decision D59 (4)). A regulating flow valve's
     * row prescribes a flow. */
    private static boolean anchors(PassiveNetwork.Pipe pipe,FlowControl.Mode mode){return mode==FlowControl.Mode.VALVE_REGULATING&&!flowValve(pipe)||mode==FlowControl.Mode.PUMP_SUCTION_LIMIT;}
    /** Whether {@code pipe} is a set-flow pump or compressor on its law: no machine on a curve, whose flow follows its rise. */
    static boolean displaces(PassiveNetwork.Pipe pipe,FlowControl.Mode mode,boolean closed) {
        return !closed&&mode==FlowControl.Mode.MOVER_LAW&&pipe.control() instanceof FlowControl.Mover&&!(pipe.control() instanceof FlowControl.Machine);
    }
    /** Whether {@code pipe} is a configured valve on a flow target. */
    private static boolean flowValve(PassiveNetwork.Pipe pipe){return pipe.control() instanceof FlowControl.Valve valve&&!valve.bare()&&!valve.pressureControl();}
    static boolean closedEdge(FlowControl.Mode mode,boolean closed){return closed||mode==FlowControl.Mode.CLOSED||mode==FlowControl.Mode.INLET_WRONG_PHASE;}
    private static int root(int[] parent,int node){while(parent[node]!=node){parent[node]=parent[parent[node]];node=parent[node];}return node;}
    /**
     * The pockets of a pass (hold F8): for every node, the pocket it belongs to (the index of a member), or -1. A pocket
     * is a set of junctions joined by pressure-coupling connections ({@link #couples}) with no pressure anchor: no coupling
     * connection to a node that is not a junction and no regulating valve drawing from it. A junction's pressure is
     * algebraic, and nothing places a pocket's level: shifting every member's pressure together changes no row but those
     * of the connections on its boundary, all prescribed-flow rows with a free head or none.
     */
    static int[] pockets(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed){return pockets(graph,modes,boundaryClosed,false);}
    /**
     * {@link #pockets(PassiveNetwork, List, boolean[])}; with {@code displaced}, a set-flow mover on its law ({@link #displaces}) joins no
     * pressures: it gives its discharge the flow its displacement takes at its suction's density, and so its suction a level.
     */
    static int[] pockets(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,boolean displaced) {
        int nodes=graph.reservoirs().size();int[] parent=new int[nodes];for(int i=0;i<nodes;i++)parent[i]=i;
        boolean[] anchored=new boolean[nodes];
        for(int i=0;i<nodes;i++)anchored[i]=!graph.reservoirs().get(i).junction();
        for(int e=0;e<graph.pipes().size();e++) {
            var pipe=graph.pipes().get(e);var mode=modes.get(e);
            if(displaced&&displaces(pipe,mode,boundaryClosed[e])){anchored[pipe.first()]=true;continue;}
            if(!boundaryClosed[e]&&anchors(pipe,mode))anchored[pipe.first()]=true;
            if(couples(mode,boundaryClosed[e])){int a=root(parent,pipe.first()),b=root(parent,pipe.second());if(a!=b)parent[Math.max(a,b)]=Math.min(a,b);}
        }
        boolean[] rootAnchored=new boolean[nodes];for(int i=0;i<nodes;i++)if(anchored[i])rootAnchored[root(parent,i)]=true;
        int[] pocket=new int[nodes];for(int i=0;i<nodes;i++){int r=root(parent,i);pocket[i]=rootAnchored[r]?-1:r;}
        return pocket;
    }
    /**
     * Owner decision D58 (A4): what feeds a mover's suction must reach it, and what relieves its discharge must carry flow
     * away from it; a connection whose one-way rules forbid that direction relieves nothing. The mover's own ends first
     * (D59 (4), world defaults 826): a discharge that is a generator, or a suction that is a void, is a pocket of one node
     * that only supplies or only receives. A running mover with a sealed side ({@link #sealedWithout}) can carry nothing
     * and starts closed for this solve, the pocket isolated at its pressure ({@code StepEquations.retainedPressures}): on its
     * law it would stand at its rise at no flow, which places a sealed discharge at the mover's shutoff pressure and a
     * sealed suction that far below its discharge, outside the package's range for a compressor or a strong pump. Repeated
     * until no running mover has a sealed side, since one closing can seal another; an island without one keeps its modes
     * exactly. Decided at the start of the solve and when a flow valve closes. A mover on its law prescribes no flow, so
     * every pocket's level keeps a row (hold F8 was a mover at its target flow into a sealed pocket).
     */
    private static void relieveSealedPockets(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed) {
        int edges=graph.pipes().size();int[][] nodeEdges=incidence(graph);
        for(int round=0;round<=edges;round++) {
            boolean changed=false;
            for(int e=0;e<edges;e++) {
                var pipe=graph.pipes().get(e);var mode=modes.get(e);
                if(boundaryClosed[e]||mode!=FlowControl.Mode.MOVER_LAW&&mode!=FlowControl.Mode.PUMP_SUCTION_LIMIT)continue;
                if(!boundaryAllowed(graph,pipe,1)||sealedWithout(graph,nodeEdges,modes,boundaryClosed,pipe.first(),e,-1)||sealedWithout(graph,nodeEdges,modes,boundaryClosed,pipe.second(),e,1))
                    {modes.set(e,FlowControl.Mode.CLOSED);changed=true;}
            }
            if(!changed)return;
        }
    }
    // ======== The balanced start: owner decision of 2026-10-19 (batch 2026-10-19-junction-seeding, JUNCTION_SEEDING_PLAN.md) ========
    /** The balance's law flows for the solve in progress; null where none was run (the static estimate stands in). */
    double[] balanceLawFlows;
    /** The last balance and the input graph it was computed for: every attempt of one step starts from the same graph. */
    private PassiveNetwork balanceFor;private BalanceStart.Start balanceCache;private boolean[] balanceClosedFor;
    /** Whether this solve starts from a carried point ({@link StartSeeds#startPoint}'s test) or needs the balance. */
    private boolean needsBalance(PassiveNetwork graph){return !graph.pipes().isEmpty()&&!carriedPoint(graph,identitiesOf(graph));}
    /**
     * Whether this solve starts from a carried point: the previous converged solve's structure is this one's (pipe
     * identities, node ids, a flow per connection) and its point is this solve's own. A rate solve warm-starts only on
     * value-identical input states (review 7.7); a rate solve's point starts a step only where it was written back into the
     * step's graph (the cold rate seed, {@code PassiveIntervalSolver.coldRateSeed}: owner decision of 2026-10-19, the plan's
     * fallback), so a step whose rate seed failed, or any solve on other states, starts from the balance instead. The test reads
     * the states the solve was given: read again once its placeholders held what reached them, it took back the answer that had
     * spared the solve its balance, and every line started on its own wide-open law (813 kg/s through a make-up valve set for
     * 3.17: fault 101 of batch 2026-12-23-test-world-hydroprocessing). A point found after a solve took a placeholder ({@link CarriedPoint#taken}) is this solve's own only where the junctions it took
     * are no longer placeholders in this input: the interval retries a step it refused from the same unadvanced start, where
     * they still are, and the point found on what they took has no root there (a fill valve's 4.985 kg/s regulated onto
     * water, laid onto the line's ambient nitrogen with the valve shut: residual 0.3156 at every step size, batch
     * 2026-11-27-port-lines-and-desalter-unit).
     */
    boolean carriedPoint(PassiveNetwork graph,List<PassiveNetwork.Pipe.Identity> pipeIdentities) {
        if(!(sameLines(carry.pipes(),pipeIdentities)&&Arrays.equals(carry.nodeIds(),nodeIds(graph))&&carry.flows().length==graph.pipes().size()&&carry.lawFlows().length==graph.pipes().size()))return false;
        if(rateOnly&&!sameStates(carry.inputStates(),constants.inputStates))return false;
        if(carry.rateOnly()&&!rateOnly&&!sameFluidStates(carry.outputStates(),constants.givenStates))return false;
        return !untaken(carry,graph);
    }
    /**
     * {@code into} with each junction that the arrivals stage restated in {@code seeded}'s graph from {@code from} (a placeholder that
     * took what reached it, {@code StartSeeds.taken}), and that junction's input state in {@code inputStates}: the step starts
     * from that buffer, so its rows, its booking and its targets read it. A take is a mint (owner, 2026-11-29), booked at
     * the fitting and charged to no source: its records ({@code StartSeeds.minted}) go into {@code takes}, and each junction
     * it restates is kept there as it stood before, from which the step's ledger is read. {@code into} itself where
     * {@code seeded} restates nothing; {@code from} is the graph the stage read, the pass's own where a vessel empties
     * ({@link PhaseActiveSet#emptyingGraph}). Each junction it restates is marked in {@code taken} (non-null where the
     * graph is), and what the movers read of their suctions is read again there ({@link MoverSuction#filled}).
     */
    private PassiveNetwork adopt(PassiveNetwork into,PassiveNetwork from,Seeded seeded,List<FluidThermodynamics.State> inputStates,boolean[] taken,TakeLedger takes) {
        var laid=seeded.graph();if(laid==null)return into;
        List<PassiveNetwork.Reservoir> nodes=null;var filled=new BitSet();
        for(int i=0;i<laid.reservoirs().size();i++) {
            var node=laid.reservoirs().get(i);if(node==from.reservoirs().get(i)||!node.junction())continue;
            if(nodes==null)nodes=new ArrayList<>(into.reservoirs());
            if(takes.before[i]==null)takes.before[i]=into.reservoirs().get(i);
            nodes.set(i,node);inputStates.set(i,node.state());taken[i]=true;filled.set(i);
        }
        takes.records.addAll(seeded.takeRecords());
        if(nodes==null)return into;
        var result=new PassiveNetwork(nodes,into.pipes(),into.scheduledTransfers());suctions.filled(result,inputStates,constants,filled);return result;
    }
    /** The balances the mint takes again at most as its flow valves are held to their sets ({@link #balanceStarts}). */
    private static final int MINT_ROUNDS=4;
    private static final System.Logger LOGGER=System.getLogger(PassiveStepSolver.class.getName());
    /** The mint's junction states ({@link #balanceStarts}, null at a node that is not a junction) and which of them are
     * placeholders: no source drives them and the balance states them nowhere, so they hold the ambient ({@link PassiveNetwork#mintJunctions}).
     * {@code flows}: the balance's flow on every connection, kg/s, NaN where its coupled set never converged. {@code shut}: the
     * connections nothing comes through ({@link DeviceModes#shut}). */
    record Mint(List<FluidThermodynamics.State> states,boolean[] placeholders,double[] flows,boolean[] shut){}
    /** The mint ({@link PassiveNetwork#mintJunctions}): every junction's state from the balance on the island's own states
     * under the start modes, its round 0 the supplier composition ({@link BalanceStart#supplierSeeds}); null for every other node.
     * Round 0's seed is a start for the balance's pressures, not an answer: a junction nothing reaches keeps the state it was
     * built with, and one in a set no source drives is its built content at its rest pressure ({@link BalanceStart.Start#rest},
     * the top of the range its balance allows; PT at its built temperature, as the balance restates a junction with no buffer),
     * or its built state where that stands at or below its rest. A rest the head takes to 0 or below is no rest: the junction
     * takes the balance's state. A junction built on a fluid is decided as if built on the ambient ({@link NetworkReduction#ambient};
     * batch 2026-12-08-flow-valve-pocket-hold, O4): every undriven junction is a placeholder on the ambient.
     * The test world's crude train at the crude's opening (batch 2026-11-24-test-world-desalter, F6) stood at the range's
     * floor, 400 Pa, and kept at round 0, its lines behind a stopped pump held the wash supply's 4 bar water.
     *
     * <p>The start modes leave every flow valve open, and a solve's passes then regulate those that pass more than their set. So
     * does the mint (batch 2026-12-23-test-world-hydroprocessing, fault 16): it takes the balance again with the valves so moved
     * ({@link DeviceModes#heldToTheirSets}) until none moves. Before, a gas loop's feed line was filled with 233 kg/s of oil
     * through a valve set to 22.7, and held 1.5 mol of hydrogen per kg for the 11 it carries. A balance that does not
     * converge moves them too, on the lines' laws between its last ends: wide-open valves can be why it fails. Each junction
     * takes the last balance in which its own coupled set converged, within {@link #MINT_ROUNDS} rounds, and each connection its
     * flow from the last in which the sets at its ends did; where none did, the first, as before: a unit's gas loop held to
     * 0.6 kg/s of make-up ended its second balance with lines at 0.33 bar beside a drum at 47, and its first step stalled there.
     * A set that never converges keeps no other from its own: idle let-down lines had a reactor's effluent filled with its
     * valves wide open, at 149.2 bar for the 145.2 its set flow gives.
     * The balance decides the pressure valves itself. */
    Mint balanceStarts(PassiveNetwork graph) {
        var built=graph;
        // Round 0 from what reaches each junction ({@link BalanceStart#supplierSeeds}); the balance solves the pressures from there.
        var seeds=balance.supplierSeeds(graph,()->{});var seeded=new ArrayList<PassiveNetwork.Reservoir>(graph.reservoirs().size());
        for(int i=0;i<graph.reservoirs().size();i++){var node=graph.reservoirs().get(i);seeded.add(node.junction()&&seeds.get(i)!=null&&seeds.get(i)!=node.state()?new PassiveNetwork.Reservoir(node.id(),node.elevation(),seeds.get(i),node.kind(),node.inventory()):node);}
        graph=new PassiveNetwork(seeded,graph.pipes(),graph.scheduledTransfers());
        var seededStates=graph.reservoirs().stream().map(PassiveNetwork.Reservoir::state).toList();
        // The mint's constants replace the solver's and stay (S-02): its suction readings, vapour lock and supply on the seeded
        // graph with no slice; the input states, held openings, standing set and series are the previous constants' objects.
        var held=constants;
        constants=SolveConstants.of(held.inputStates,graph.pipes().size(),()->{},held.heldOpenings,held.standing,held.shutLines,held.series,graph,0);
        suctions.suctionFloors(graph,seededStates,constants);suctions.readSuctions(graph,0,constants);suctions.vapourLocks(graph,seededStates,constants.vapourLocked);
        var modes=devices.initialModes(graph);boolean[] closed=new boolean[graph.pipes().size()];
        for(int i=0;i<closed.length;i++)if(graph.pipes().get(i).effectiveBlockedDirections()==3){closed[i]=true;if(!(graph.pipes().get(i).control() instanceof FlowControl.Passive))modes.set(i,FlowControl.Mode.CLOSED);}
        if(graph.pipes().stream().anyMatch(pipe->pipe.control() instanceof FlowControl.Mover)){boolean[] refused=InletPhase.decide(model,graph,null,0);for(int i=0;i<refused.length;i++)if(refused[i]){closed[i]=true;modes.set(i,FlowControl.Mode.INLET_WRONG_PHASE);}}
        closures.closeDeadHeads(graph,closed,null);relieveSealedPockets(graph,modes,closed);
        var last=balance.balanceStart(graph,modes,closed,null,()->{},null);var stands=ControlConstraints.standing(graph);
        var stated=new BalanceStart.Start[graph.reservoirs().size()];Arrays.fill(stated,last);var flows=new double[graph.pipes().size()];Arrays.fill(flows,Double.NaN);balancedFlows(last,flows);
        for(int round=0;devices.heldToTheirSets(last,modes,closed,stands);round++) {
            if(round==MINT_ROUNDS){LOGGER.log(System.Logger.Level.WARNING,"A fill's flow valves still move after "+MINT_ROUNDS+" rounds: "+modes);break;}
            last=balance.balanceStart(graph,modes,closed,null,()->{},null);
            for(int i=0;i<stated.length;i++)if(last.settled()[i])stated[i]=last;
            balancedFlows(last,flows);
        }
        var states=new ArrayList<FluidThermodynamics.State>();boolean[] placeholders=new boolean[graph.reservoirs().size()];FluidThermodynamics.State ambient=null;
        for(int i=0;i<graph.reservoirs().size();i++) {
            if(!graph.reservoirs().get(i).junction()){states.add(null);continue;}
            var start=stated[i];
            // One rule for every undriven junction (batch 2026-12-08-flow-valve-pocket-hold, O4, the hold of hold-fuzz seed 156):
            // a junction holds nothing a placement put there, whatever it was built on, so one built on a fluid the island holds
            // is decided on the ambient, as one built on an empty vessel's ambient is: whether it rests (its rest on the ambient's
            // density), and the ambient at that rest. Its built state is read nowhere else: a junction the balance states takes
            // the balance's state. Before, it kept the fluid as its guess, and in a dead end no flow washed it out: 5.85 kg of the
            // generator's crude above a flow valve stood a heavy column on the valve's line. Deciding only the state on the
            // ambient and the rest on the fluid left a line mixed: the 24 m top of LiquidHighPointTest's water-built line had no
            // rest under its water (the head took it below zero) and kept the balance's water while the fittings below it held
            // the ambient, and its first started step stalled.
            var node=built.reservoirs().get(i);
            if(!node.inventory().placeholder()&&ambient==null)ambient=NetworkReduction.ambient(model);
            var own=node.inventory().placeholder()?node.state():ambient;double rest=start.rest(i,own);
            if(Double.isNaN(rest)){placeholders[i]=!start.stated()[i];states.add(start.stated()[i]?start.graph().reservoirs().get(i).state():own);continue;}
            placeholders[i]=true;
            // Built at or below its rest, it is still where it stands: nothing enters, and it has nothing to drain.
            if(!(rest<own.pressure()*(1-1e-9))){states.add(own);continue;}
            FluidThermodynamics.State at;
            try{at=model.flashTP(own.temperature(),rest,PhaseLayout.totalAmounts(own),()->{});}catch(IllegalArgumentException refused){at=null;}
            if(at!=null&&at!=own)at=at.withSolidState(own.solids(),own.solidMoments());
            states.add(at==null?own:at);
        }
        return new Mint(states,placeholders,flows,devices.shut(built));
    }
    /**
     * The balance a cold start takes, its flow valves where it leaves them: one whose balance passes more than its set regulates, one that regulated
     * short of its set stands open, and the network balances again from the point it reached, the mint's rule ({@link #mint}) at a start. All of them
     * wide open, twelve valves of a hydrocracker's first oil stood far over their sets, one at 84 kg/s for 0.0066, and each went back in a pass
     * of its own (batch 2026-12-23-test-world-hydroprocessing, fault 60). A round that does not balance keeps the one before it.
     */
    private BalanceStart.Start balancedOnSets(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,boolean[] keep,Runnable checkpoint) {
        var start=balance.balanceStart(graph,modes,boundaryClosed,keep,checkpoint);
        for(int round=0;round<MINT_ROUNDS;round++) {
            var moved=new ArrayList<>(start.modes());
            if(!devices.heldToTheirSets(start,moved,boundaryClosed,constants.standing))break;
            var next=balance.balanceStart(start.graph(),moved,boundaryClosed,keep,checkpoint,graph);
            if(start.converged()&&!next.converged())break;
            start=next;
        }
        return start;
    }
    /** Writes to {@code flows} what {@code start} carries on each connection whose sets converged. */
    private static void balancedFlows(BalanceStart.Start start,double[] flows){for(int e=0;e<flows.length;e++)if(start.balanced()[e])flows[e]=start.transported()[e];}
    // ======== end of the t44 balance ========
    static int[][] incidence(PassiveNetwork graph) {
        int nodes=graph.reservoirs().size();int[] degree=new int[nodes];
        for(var pipe:graph.pipes()){degree[pipe.first()]++;degree[pipe.second()]++;}
        int[][] nodeEdges=new int[nodes][];for(int i=0;i<nodes;i++)nodeEdges[i]=new int[degree[i]];Arrays.fill(degree,0);
        for(int e=0;e<graph.pipes().size();e++){var pipe=graph.pipes().get(e);nodeEdges[pipe.first()][degree[pipe.first()]++]=e;nodeEdges[pipe.second()][degree[pipe.second()]++]=e;}
        return nodeEdges;
    }
    /**
     * Whether, with connection {@code edge} left out, junction {@code node} lies in a sealed pocket: the junctions it reaches
     * through pressure-coupling connections ({@link #couples}) touch no node that is not a junction, no regulating valve
     * draws from them, and every other connection leaving them is closed. Whatever {@code edge} carries into such a pocket
     * its mass rows send back out through {@code edge} alone, so {@code edge} carries exactly zero at every root.
     */
    static boolean sealedWithout(PassiveNetwork graph,int[][] nodeEdges,List<FlowControl.Mode> modes,boolean[] boundaryClosed,int node,int edge) {
        return sealedWithout(graph,nodeEdges,modes,boundaryClosed,node,edge,0);
    }
    /**
     * {@link #sealedWithout} for a mover's side (owner decision D58, A4): with {@code relief} 1 the pocket must let flow
     * out (a mover's discharge), with -1 it must let flow in (its suction), and a connection whose one-way rules
     * ({@link #boundaryAllowed}) forbid that direction counts as closed. With 0 every open connection counts, either way.
     * A closed connection seals in its current mode, a closed flow valve with a target too: the mover stands closed until a
     * pass opens the valve, and reopens on its rise ({@link DeviceModes#nextMode}); a pump on its suction limit before a shut
     * valve leaves its discharge's pressure in no row (START_HOLD_REVIEW.md, option S2).
     */
    static boolean sealedWithout(PassiveNetwork graph,int[][] nodeEdges,List<FlowControl.Mode> modes,boolean[] boundaryClosed,int node,int edge,int relief) {
        if(!graph.reservoirs().get(node).junction())return false;
        var members=new HashSet<Integer>();var queue=new ArrayDeque<Integer>();members.add(node);queue.add(node);
        while(!queue.isEmpty()) {
            int at=queue.remove();
            for(int e:nodeEdges[at]) {
                if(e==edge)continue;var mode=modes.get(e);var p=graph.pipes().get(e);
                if(closedEdge(mode,boundaryClosed[e]))continue;
                int other=p.first()==at?p.second():p.first();
                if(relief!=0&&other!=at) {
                    double flow=(p.first()==at?1:-1)*relief;
                    if((p.control() instanceof FlowControl.Mover||p.control() instanceof FlowControl.Valve v&&!v.bare())&&flow<0||!boundaryAllowed(graph,p,flow))continue;
                }
                if(!couples(mode,boundaryClosed[e])){if(members.contains(other)&&!anchors(p,mode))continue;return false;}
                if(!graph.reservoirs().get(other).junction())return false;
                if(members.add(other))queue.add(other);
            }
        }
        return true;
    }
    /**
     * Whether a connection may carry {@code flow}'s direction: not blocked that way, not out of a void or into a generator,
     * not out of a dry end ({@link #dryEnd}). A phase port never refuses a direction for want of its first phase (decision
     * D11): a vessel that lacks it draws the next one of the port's priority order ({@link PhaseDraw}).
     */
    /** Whether a device's forward flow (first end to second) is one its ends forbid: into a generator, or out of a void. */
    static boolean forwardForbidden(PassiveNetwork graph,PassiveNetwork.Pipe pipe) {
        return graph.reservoirs().get(pipe.second()).kind()==PassiveNetwork.NodeKind.GENERATOR||graph.reservoirs().get(pipe.first()).kind()==PassiveNetwork.NodeKind.VOID;
    }
    /**
     * The line to shut for the forbidden flow of connection {@code edge}: of two at one junction that carry the same forbidden flow, the plain one, and the device's own stays open; {@code edge}
     * where it is plain or has no such neighbour. Either closure stops the flow, but a device whose own line is shut counts as switched off: a pump would stand at no head, and the next step
     * would start it again into a line that takes nothing. The two flows differ by rounding alone, so the larger says nothing.
     */
    static int plainBeside(PassiveNetwork graph,double[] flows,boolean[] boundaryClosed,int edge) {
        var own=graph.pipes().get(edge);if(own.control() instanceof FlowControl.Passive)return edge;
        for(int e=0;e<flows.length;e++) {
            var pipe=graph.pipes().get(e);if(e==edge||boundaryClosed[e]||!(pipe.control() instanceof FlowControl.Passive))continue;
            if(!meetsAtJunction(graph,pipe,own.first())&&!meetsAtJunction(graph,pipe,own.second()))continue;
            if(!boundaryAllowed(graph,pipe,flows[e])&&Math.abs(Math.abs(flows[e])-Math.abs(flows[edge]))<=1e-6*Math.abs(flows[edge]))return e;
        }
        return edge;
    }
    private static boolean meetsAtJunction(PassiveNetwork graph,PassiveNetwork.Pipe pipe,int node){return graph.reservoirs().get(node).junction()&&(pipe.first()==node||pipe.second()==node);}
    static boolean boundaryAllowed(PassiveNetwork graph,PassiveNetwork.Pipe pipe,double flow) {
        var a=graph.reservoirs().get(pipe.first()).kind();var b=graph.reservoirs().get(pipe.second()).kind();
        return !pipe.blocked(flow)&&!(flow<0&&(a==PassiveNetwork.NodeKind.GENERATOR||b==PassiveNetwork.NodeKind.VOID)
                ||flow>0&&(b==PassiveNetwork.NodeKind.GENERATOR||a==PassiveNetwork.NodeKind.VOID))
                &&!outOfDryEnd(graph,pipe,flow)&&!againstTower(graph,pipe,flow);
    }
    /**
     * The end of passive connection {@code edge}, 0 its first and 1 its second, whose own rule refuses a flow of the sign of {@code drive}; -1 where none does, or where the connection
     * itself is what is blocked (a settled bed). There the whole pressure difference of a shut line stands ({@link PipeObservation#partedAt}): at a void or an empty vessel that gives nothing,
     * at a generator that takes nothing, at a check valve's node. Where both ends refuse it, the first.
     */
    static int shutEnd(PassiveNetwork graph,int edge,double drive) {
        var pipe=graph.pipes().get(edge);if(drive==0||boundaryAllowed(graph,pipe,drive))return -1;
        int donor=drive>0?0:1;var from=graph.reservoirs().get(drive>0?pipe.first():pipe.second());var to=graph.reservoirs().get(drive>0?pipe.second():pipe.first());
        if(from.kind()==PassiveNetwork.NodeKind.VOID||outOfDryEnd(graph,pipe,drive)||PortStreams.spray(from,drive>0?pipe.firstPort():pipe.secondPort()))return donor;
        if(to.kind()==PassiveNetwork.NodeKind.GENERATOR||againstTower(graph,pipe,drive))return 1-donor;
        return checkValveRefuses(graph,edge,pipe.first(),drive<0)?0:checkValveRefuses(graph,edge,pipe.second(),drive>0)?1:-1;
    }
    /**
     * Whether junction {@code node} is a plain check valve's that refuses the flow of connection {@code edge} into it ({@code into}) or out of it: it keeps a node of its own, its rule on the
     * line at each side ({@code PhysicalFluidTopology.checkRestrictions}), so both its connections forbid that way through. A device's node, whose own connection starts there, is none.
     */
    private static boolean checkValveRefuses(PassiveNetwork graph,int edge,int node,boolean into) {
        if(!graph.reservoirs().get(node).junction())return false;
        int lines=0;
        for(int i=0;i<graph.pipes().size();i++) {
            var pipe=graph.pipes().get(i);boolean second=pipe.second()==node;if(!second&&pipe.first()!=node)continue;
            if(++lines>2||!second&&!(pipe.control() instanceof FlowControl.Passive))return false;
            boolean inward=(i==edge)==into;
            if((pipe.forbiddenDirections()&(second==inward?1:2))==0)return false;
        }
        return lines==2;
    }
    /** The line on the far side of the plain check valve that mover connection {@code edge} ends at; -1 where it ends at none. */
    static int behindCheckValve(PassiveNetwork graph,int edge) {
        int node=graph.pipes().get(edge).second();
        if(!checkValveRefuses(graph,edge,node,true)&&!checkValveRefuses(graph,edge,node,false))return -1;
        for(int i=0;i<graph.pipes().size();i++)if(i!=edge&&(graph.pipes().get(i).first()==node||graph.pipes().get(i).second()==node))return i;
        return -1;
    }
    /** A tower's ends are air breaks: water falls in through its spray inlet alone, and never leaves by it. */
    private static boolean againstTower(PassiveNetwork graph,PassiveNetwork.Pipe pipe,double flow) {
        if(flow==0)return false;
        var donor=graph.reservoirs().get(flow>0?pipe.first():pipe.second());var receiver=graph.reservoirs().get(flow>0?pipe.second():pipe.first());
        return PortStreams.spray(donor,flow>0?pipe.firstPort():pipe.secondPort())||receiver.inventory().tower()!=null&&!PortStreams.spray(receiver,flow>0?pipe.secondPort():pipe.firstPort());
    }
    /**
     * Whether {@code flow} leaves its connection through a dry end ({@link #dryEnd}). Such an end gives nothing in the step:
     * a larger flow is a forbidden direction ({@link #boundaryAllowed}), and one within that rule's tolerance, 1e-10 kg/s,
     * is no flow, at a converged point and at a polished one alike (an empty tank looped twice to one junction converged
     * with 1.6e-22 kg/s round the loop, and the booking ended it at zero at every step size).
     */
    static boolean outOfDryEnd(PassiveNetwork graph,PassiveNetwork.Pipe pipe,double flow) {
        return flow>0&&dryEnd(graph.reservoirs().get(pipe.first()),pipe.firstPort())||flow<0&&dryEnd(graph.reservoirs().get(pipe.second()),pipe.secondPort());
    }
    /**
     * Decision D54 (every vessel a bag with a stiff wall): an end with nothing behind it to draw. A vessel that holds no
     * fluid ({@link #holdsNoFluid}: placed empty, or holding only solids, which ride the liquid, decision D33) has nothing
     * to carry anything out, so all its ports are dry; a top (VAPOR) port of a slack vessel that holds no gas is dry too:
     * what is above the liquid is the atmosphere the model does not carry. An OVERFLOW port is dry while the vessel holds
     * no liquid above its fill height at the step start ({@link OpenVessel#overflows}): its nozzle stands above the level.
     */
    static boolean dryEnd(PassiveNetwork.Reservoir node,PassiveNetwork.PhasePort port) {
        if(node.kind()!=PassiveNetwork.NodeKind.RESERVOIR&&node.kind()!=PassiveNetwork.NodeKind.PORT)return false;
        if(holdsNoFluid(node))return true;
        if(port==PassiveNetwork.PhasePort.OVERFLOW)return !OpenVessel.overflows(node);
        if(port==PassiveNetwork.PhasePort.BOOT_HC&&!FluidThermodynamics.holdsPhase(node.state(),FluidThermodynamics.OIL)&&!FluidThermodynamics.holdsPhase(node.state(),FluidThermodynamics.GAS))
            return FluidThermodynamics.phaseVolume(node.state(),FluidThermodynamics.AQUEOUS)<=node.inventory().geometry().weirVolume();
        return port==PassiveNetwork.PhasePort.VAPOR&&!FluidThermodynamics.holdsPhase(node.state(),FluidThermodynamics.GAS)
                &&!PhaseLayout.taut(node.state(),node.inventory().wallCapacity());
    }
    /**
     * A vessel, or its rate-solve copy, that holds no fluid (decision D54): its fluid, the bag less its solids, at most
     * the bag's resolution, {@link #HOLDS_NOTHING} of its capacity (owner decision D59 (2)); below it a vessel's fluid
     * has no pressure of its own, typically a residue a junction's buffer leaves in an emptied tank (1.3e-71 kg,
     * 2.2e-17 kg) or the first drops a trickle delivers (7e-12 kg). Solids ride
     * the liquid and have no fluid to exchange with, so whatever solids it holds such a vessel is neither feed nor stock:
     * an end of it gives nothing ({@link #dryEnd}), its column is the other end's, a junction seed's sweep passes through
     * it, the rest test does not count it, a step lays it out dry ({@link #dry}), and the booking states it at its flash
     * with no closure ({@link InventoryEquilibrium#solve}). The residue stays booked in its inventory (the ledger is exact,
     * D46). A mover's dry suction keeps its port band ({@link InletPhase}).
     */
    /**
     * The heat (W) a kettle's pool takes into vessel {@code node} over a step, on the step's start state ({@link Pool#heat},
     * batch 2026-10-27-heat-exchanger-design, W7): 0 for every node without a pool, for one standing as a junction (an
     * emptying vessel, decision D54) and for a vessel that holds no fluid. The step's energy rows, the reconstruction's
     * booking ({@code ConservativeTransport}) and the rest test all read it.
     */
    public static double poolHeat(PassiveNetwork.Reservoir node) {
        var pool=node.inventory().pool();
        return pool==null||node.kind()!=PassiveNetwork.NodeKind.RESERVOIR||holdsNoFluid(node)?0:pool.heat(node.state(),node.inventory().geometry());
    }
    /**
     * The vapour (kg/s) a kettle's pool boils in vessel {@code node} over a step (W7): its heat ({@link #poolHeat}) over the
     * latent heat of the start state's liquid into its gas; 0 unless the vessel holds gas over its liquid and the pool heats
     * it. The phase draw counts it as gas the vessel holds within the step ({@code capacities}), as it counts an open vessel's
     * release out: a vapour port draws the pool's boil-up, not its liquid.
     */
    double boilUp(PassiveNetwork.Reservoir node) {
        double heat=poolHeat(node);var s=node.state();
        if(!(heat>0)||!FluidThermodynamics.holdsPhase(s,FluidThermodynamics.GAS))return 0;
        double liquid=0,enthalpy=0;
        for(int phase:new int[]{FluidThermodynamics.OIL,FluidThermodynamics.AQUEOUS})if(FluidThermodynamics.holdsPhase(s,phase)){
            double mass=model.phaseMass(s,phase);liquid+=mass;enthalpy+=mass*model.phaseSpecificEnthalpy(s,phase,null);}
        if(!(liquid>0))return 0;
        double latent=model.phaseSpecificEnthalpy(s,FluidThermodynamics.GAS,null)-enthalpy/liquid;
        return latent>0?heat/latent:0;
    }
    static boolean holdsNoFluid(PassiveNetwork.Reservoir node) {
        if(node.kind()!=PassiveNetwork.NodeKind.RESERVOIR&&node.kind()!=PassiveNetwork.NodeKind.PORT)return false;
        return holdsNoFluid(node.inventory(),node.state());
    }
    /** {@link #holdsNoFluid(PassiveNetwork.Reservoir)} for a vessel's {@code inventory} at {@code state}. */
    static boolean holdsNoFluid(PassiveNetwork.Inventory inventory,FluidThermodynamics.State state) {
        if(inventory.holdsNoAmounts())return true;
        // A pure-water basin exchanges at its surface until its actual inventory is empty.
        if(inventory.tower()!=null)return false;
        double capacity=inventory.volume(),bag=PhaseLayout.bagVolume(state,inventory.wallCapacity());
        return (inventory.solids().empty()?bag:bag-inventory.solids().volume())<=HOLDS_NOTHING*capacity;
    }
    /**
     * A vessel a step lays out dry when nothing arrives in it (decision D54) and books nothing for when nothing reaches
     * it: one that holds no fluid at the bag's resolution (owner decision D59 (2)), whatever solids it holds. A residue
     * below it has no phases worth stating (a 4e-33 kg crude residue laid out as two phases stalled the line search at
     * every step size), and solids without a fluid neither move nor change in a step: a bed of them has no unknowns until
     * a fluid arrives.
     */
    static boolean holdsNoFluidVessel(PassiveNetwork.Reservoir node) {
        return node.kind()==PassiveNetwork.NodeKind.RESERVOIR&&holdsNoFluid(node);
    }
    /**
     * The bag's resolution as a share of its capacity: the share below which a vessel holds no fluid (D59 (2), A311).
     * A millilitre in a cubic metre (t38 form C, 2026-10-18; 1e-12 before, the roundoff at which {@link PhaseLayout#bagVolume}
     * snaps): a first arrival of 7e-12 kg in an empty tank was laid out with two phases and stalled the Newton at every
     * step size (cold seed 1); below this resolution a bag's fluid has no pressure of its own, so the vessel stays dry,
     * booked exactly and laid out once it holds a millilitre.
     */
    static final double HOLDS_NOTHING=1e-6;
    /** This pass's emptying vessels ({@link PhaseActiveSet#emptyingGraph}), read by the junction continuity rows; null for none. */
    ConservativeTransport.Emptying[] emptyings;
    /** The phase code of a dry vessel in a pass's structure key: it carries no unknowns. */
    private static final int DRY=32;
    /**
     * Decision D54: whether a pass lays {@code node} out as dry, with no unknowns. A vessel that holds no fluid at the step
     * start ({@link #holdsNoFluidVessel}), whose seed is still its own state, is a receiver at the ambient with no fluid:
     * its state is its pressure and its solids, and it gives nothing. Once the start flows or a
     * converged pass's flows deliver into it ({@link StartSeeds#arrivingPhases}), or the booking fills it ({@link PhaseActiveSet#filled}), it is laid
     * out like every vessel.
     */
    static boolean dry(PassiveNetwork.Reservoir node,FluidThermodynamics.State seed){return holdsNoFluidVessel(node)&&seed==node.state();}
    /** The two liquid storage slots of a state. */
    private static final int[] LIQUID_SLOTS={FluidThermodynamics.State.LIQUID,FluidThermodynamics.State.AQUEOUS};
    /** The amounts of the state's liquids together, water last. */
    static double[] liquidMoles(FluidThermodynamics.State s) {
        double[] x=s.liquidAmounts(),a=s.aqueousAmountsView();for(int c=0;c<x.length;c++)x[c]+=a[c];return x;
    }
    /** The enthalpy of the state's liquids together, J. */
    static double liquidEnthalpy(FluidThermodynamics.State s) {
        double h=0;
        for(int slot:LIQUID_SLOTS){var phase=s.phase(slot);if(phase!=null)h+=PhaseLayout.sum(s.amountsView(slot))*phase.molarEnthalpy();}
        return h;
    }
    double carrierViscosity(FluidThermodynamics.State s,double[] particles) {
        if(!FluidThermodynamics.holdsFluid(s))return carrierViscosity(ambient(),model.defaultParticles());
        double value=0,volume=s.condensedVolume()+s.vaporVolume();
        for(int slot:LIQUID_SLOTS)if(s.slotVolume(slot)>0)value+=s.slotVolume(slot)*model.slotViscosity(s,slot,null,null,particles);
        if(s.vaporVolume()>0)value+=s.vaporVolume()*model.slotViscosity(s,FluidThermodynamics.State.VAPOR,null,null,particles);
        return value/volume;
    }
    static boolean hasSolids(PassiveNetwork graph) {
        return graph.reservoirs().stream().anyMatch(n->n.state().solidMoments().mass()>0||!n.inventory().solids().empty())
                ||graph.scheduledTransfers().stream().anyMatch(t->t instanceof ScheduledTransfer.Injection in&&!in.solidsPerSecond().empty());
    }
    /** The ambient's state ({@link NetworkReduction#ambient}), read for an end that holds no fluid ({@link #viscosity}). */
    private FluidThermodynamics.State ambient;
    private FluidThermodynamics.State ambient(){if(ambient==null)ambient=NetworkReduction.ambient(model);return ambient;}
    /** {@code prepared} must be this state's own temperature bundle, or {@code null} to evaluate the pure-component terms
     * here. A state holding no fluid (a vessel holding only solids, decision D33) has no stream: its ends are dry. The
     * solver still reads a stream at every end where no flow passes (a decode, a closed row, a start estimate, a row's
     * scale), and there it reads an empty vessel's, the ambient's (decision D54), not the 0/0 of no fluid
     * ({@link #carrierViscosity} too). */
    double viscosity(FluidThermodynamics.State s,FluidThermodynamics.Prepared prepared,double[] particles) {
        if(!FluidThermodynamics.holdsFluid(s))return viscosity(ambient(),null,model.defaultParticles());
        var terms=prepared==null?null:prepared.viscosities();
        double value=0;
        for(int slot:LIQUID_SLOTS)if(s.slotVolume(slot)>0)value+=s.slotVolume(slot)*model.slotViscosity(s,slot,viscosities,terms,particles);
        double liquidVolume=s.condensedVolume(),solidVolume=s.solidMoments().volume();
        if(liquidVolume>0&&solidVolume>0){double phi=solidVolume/(liquidVolume+solidVolume);value=SlurryTransport.effectiveViscosity(value/liquidVolume,Math.min(phi,0.62-1e-9))*(liquidVolume+solidVolume);}
        if(s.vaporVolume()>0)value+=s.vaporVolume()*model.slotViscosity(s,FluidThermodynamics.State.VAPOR,viscosities,terms,particles);
        return value/(liquidVolume==0?s.vaporVolume():s.volume());
    }
    /** The equations of the last accepted solve, for the check that the block Jacobian sweep and an
     * independent column-by-column difference of {@link StepEquations#residual} produce the same entries;
     * {@code null} until a solve has been accepted. Nothing in production reads it. */
    /** Drops the retained last solve; the interval solver does after every accepted step. */
    void releaseLastSolve(){lastSolve=null;}
    /**
     * {@code graph}, the accepted step's, with each air cooler that holds an outlet temperature in the step at the air share
     * that made the heat the last solve booked (HEAT_CONTROL_PLAN.md section 9, {@link AirCooled#readBack}): once, outside the
     * Newton, so the page and the fans' power read it; a share within {@link AirCooled#readsAs its deadband} of the standing one
     * stands. {@code graph} itself where none moved or nothing was solved.
     */
    PassiveNetwork readBack(PassiveNetwork graph){return readBack(graph,null);}
    /**
     * {@link #readBack(PassiveNetwork)}, and each valve that regulated on a fitted bypass's row in {@code result}
     * ({@link #bypassRow}, HEAT_CONTROL_PLAN.md section 10, stage 2) at the mass target of the flow it booked: the next step's
     * Newton starts from it, and a target within {@link #VALVE_DEADBAND} of the standing one stands, so a steady plant keeps its
     * graph. A valve open or shut on its row keeps its target, and its side's limit reads the stop
     * ({@link #stopLimit}); one that regulates puts back the limit the slice planned.
     */
    PassiveNetwork readBack(PassiveNetwork graph,@Nullable Result result) {
        var equations=acceptedEquations();
        if(equations==null||equations.graph.pipes().size()!=graph.pipes().size())return graph;
        List<PassiveNetwork.Pipe> pipes=null;
        for(int e=0;e<graph.pipes().size();e++) {
            var pipe=graph.pipes().get(e);
            var row=result==null||bypassRows.isEmpty()||equations.graph.pipes().get(e).id()!=pipe.id()?null:bypassRows.get(pipe.id());
            if(row!=null){
                var mode=result.modes().get(e);
                if(mode==FlowControl.Mode.VALVE_REGULATING&&result.massFlows()[e]>0)pipes=withValveTarget(graph,pipes,e,result.massFlows()[e],false);
                pipes=withSideLimit(graph,pipes,row.side(),mode==FlowControl.Mode.VALVE_REGULATING?row.limit():stopLimit(row,mode));
                continue;
            }
            if(!(pipe.heat() instanceof AirCooled cooled)||!cooled.setPoint()||equations.graph.pipes().get(e).id()!=pipe.id())continue;
            var booking=equations.booking(e);if(booking==null)continue;
            var read=cooled.readBack((HeatCurve)booking[0],(double)booking[1],(double)booking[2],(double)booking[3]);
            readBackControls.put(pipe.id(),cooled.control());
            // A reading within its deadband of the standing one stands, so a steady plant keeps its graph.
            if(read.readsAs(cooled))continue;
            if(pipes==null)pipes=new ArrayList<>(graph.pipes());
            pipes.set(e,pipes.get(e).withHeat(read));
        }
        return pipes==null?graph:new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());
    }
    /** A fitted bypass's limit for its regulating valve standing at a stop in {@code mode}: the exchanger's leg shut or the bypass
     * open passes the least heat ({@code LOWEST}), the bypass shut or the exchanger's leg open the most ({@code HIGHEST}). */
    static HeatControl.Limit stopLimit(BypassRow row,FlowControl.Mode mode) {
        boolean shut=mode==FlowControl.Mode.CLOSED;
        return row.passage()==shut?HeatControl.Limit.LOWEST:HeatControl.Limit.HIGHEST;
    }
    /** {@code pipes} with the heat side of connection id {@code side} at {@code limit} (a status: no heat reads it); as it was where
     * it reads so already or is no {@link HeatSide}. */
    private static @Nullable List<PassiveNetwork.Pipe> withSideLimit(PassiveNetwork graph,@Nullable List<PassiveNetwork.Pipe> pipes,long side,HeatControl.Limit limit) {
        var lines=pipes==null?graph.pipes():pipes;
        for(int e=0;e<lines.size();e++){var p=lines.get(e);if(p.id()!=side)continue;
            if(!(p.heat() instanceof HeatSide law)||law.limit()==limit)return pipes;
            if(pipes==null)pipes=new ArrayList<>(graph.pipes());
            pipes.set(e,p.withHeat(law.withInputs(law.wall(),law.bypass(),law.giveBack(),law.active(),limit)));return pipes;}
        return pipes;
    }
    StepEquations acceptedEquations(){return lastSolve==null?null:lastSolve.equations();}
    /** The point {@link #acceptedEquations} converged to. */
    double[] acceptedPoint(){return lastSolve==null?null:lastSolve.variables().clone();}

    /** Accepted hydraulic row, captured on the solver worker. Observational only; never fed back into the solve. */
    public record FlowSample(long host,double pressure,double massFlow,Double volumeFlow){public FlowSample{if(host<=0||!Double.isFinite(pressure)||!Double.isFinite(massFlow)||volumeFlow!=null&&!Double.isFinite(volumeFlow))throw new IllegalArgumentException("Invalid flow sample");}}
    public record PipeObservation(long pipe,double firstPressure,double secondPressure,double firstElevation,double secondElevation,
                                  double columnDensity,double temperature,boolean flowing,List<Double> lengths,List<Double> losses,double massFlow,double density,List<FlowSample> flowSamples,
                                  double npshRatio,boolean dry,double gasRatio,double npshRequired,double vapourShare,double valveDrop,Cavitation cavitation,
                                  double condensedShare,ValveWear valveWear,int shutEnd) {
        /** Of a line that no end shuts. */
        public PipeObservation(long pipe,double firstPressure,double secondPressure,double firstElevation,double secondElevation,double columnDensity,double temperature,boolean flowing,List<Double> lengths,List<Double> losses,double massFlow,double density,List<FlowSample> flowSamples,double npshRatio,boolean dry,double gasRatio,double npshRequired,double vapourShare,double valveDrop,Cavitation cavitation,double condensedShare,ValveWear valveWear){this(pipe,firstPressure,secondPressure,firstElevation,secondElevation,columnDensity,temperature,flowing,lengths,losses,massFlow,density,flowSamples,npshRatio,dry,gasRatio,npshRequired,vapourShare,valveDrop,cavitation,condensedShare,valveWear,-1);}
        /** A flowing liquid valve's state for its noise (owner 2026-11-10, option A; {@link StepObservations#cavitation}): NONE
         * on every other row and where the thermodynamics cannot say. */
        public enum Cavitation { NONE, PLAIN, CAVITATING, FLASHING }
        /**
         * What wears a flowing valve's trim besides particles (batch 2026-11-28-engine-equipment-tweaks, CONTROL_VALVE_DAMAGE_PLAN.md;
         * {@link StepObservations#valveWear}): a cavitating valve's σ = (P1 − Pv)/(P1 − P2) (NaN where it is not read: not
         * cavitating, no vapour pressure, or σ above the highest incipient damage); a flashing valve's outlet stream: the vapour
         * volume share α and the liquid mass share of the stream it passes at its outlet pressure, and that mixture's speed in
         * its outlet bore (m/s, at most the network's 100 m/s), each 0 where it is not read. Observational only.
         */
        public record ValveWear(double sigma,double vapourShare,double liquidShare,double mixtureSpeed) {
            public static final ValveWear NONE=new ValveWear(Double.NaN,0,0,0);
        }
        /** Without a valve's wear read: {@link ValveWear#NONE}. */
        public PipeObservation(long pipe,double firstPressure,double secondPressure,double firstElevation,double secondElevation,double columnDensity,double temperature,boolean flowing,List<Double> lengths,List<Double> losses,double massFlow,double density,List<FlowSample> flowSamples,double npshRatio,boolean dry,double gasRatio,double npshRequired,double vapourShare,double valveDrop,Cavitation cavitation,double condensedShare){this(pipe,firstPressure,secondPressure,firstElevation,secondElevation,columnDensity,temperature,flowing,lengths,losses,massFlow,density,flowSamples,npshRatio,dry,gasRatio,npshRequired,vapourShare,valveDrop,cavitation,condensedShare,ValveWear.NONE);}
        /** Without a centrifugal compressor's wet suction read (code base review N2): no condensed share (NaN). */
        public PipeObservation(long pipe,double firstPressure,double secondPressure,double firstElevation,double secondElevation,double columnDensity,double temperature,boolean flowing,List<Double> lengths,List<Double> losses,double massFlow,double density,List<FlowSample> flowSamples,double npshRatio,boolean dry,double gasRatio,double npshRequired,double vapourShare,double valveDrop,Cavitation cavitation){this(pipe,firstPressure,secondPressure,firstElevation,secondElevation,columnDensity,temperature,flowing,lengths,losses,massFlow,density,flowSamples,npshRatio,dry,gasRatio,npshRequired,vapourShare,valveDrop,cavitation,Double.NaN);}
        /** Without a valve's read: no valve drop (NaN), no cavitation. The pressures of a valve's row include its drop (the
         * control head): {@code firstPressure} stands after the valve, so the drop is its own component. */
        public PipeObservation(long pipe,double firstPressure,double secondPressure,double firstElevation,double secondElevation,double columnDensity,double temperature,boolean flowing,List<Double> lengths,List<Double> losses,double massFlow,double density,List<FlowSample> flowSamples,double npshRatio,boolean dry,double gasRatio,double npshRequired,double vapourShare){this(pipe,firstPressure,secondPressure,firstElevation,secondElevation,columnDensity,temperature,flowing,lengths,losses,massFlow,density,flowSamples,npshRatio,dry,gasRatio,npshRequired,vapourShare,Double.NaN,Cavitation.NONE);}
        /** Without the pump readings (W10d): no NPSH3 in metres, no vapour share. */
        public PipeObservation(long pipe,double firstPressure,double secondPressure,double firstElevation,double secondElevation,double columnDensity,double temperature,boolean flowing,List<Double> lengths,List<Double> losses,double massFlow,double density,List<FlowSample> flowSamples,double npshRatio,boolean dry,double gasRatio){this(pipe,firstPressure,secondPressure,firstElevation,secondElevation,columnDensity,temperature,flowing,lengths,losses,massFlow,density,flowSamples,npshRatio,dry,gasRatio,Double.NaN,Double.NaN);}
        /** Without a gas read (W10c): no vapour share in onsets. */
        public PipeObservation(long pipe,double firstPressure,double secondPressure,double firstElevation,double secondElevation,double columnDensity,double temperature,boolean flowing,List<Double> lengths,List<Double> losses,double massFlow,double density,List<FlowSample> flowSamples,double npshRatio,boolean dry){this(pipe,firstPressure,secondPressure,firstElevation,secondElevation,columnDensity,temperature,flowing,lengths,losses,massFlow,density,flowSamples,npshRatio,dry,Double.NaN);}
        /** Without a pump's suction read (W10b): no NPSH ratio, not dry. */
        public PipeObservation(long pipe,double firstPressure,double secondPressure,double firstElevation,double secondElevation,double columnDensity,double temperature,boolean flowing,List<Double> lengths,List<Double> losses,double massFlow,double density,List<FlowSample> flowSamples){this(pipe,firstPressure,secondPressure,firstElevation,secondElevation,columnDensity,temperature,flowing,lengths,losses,massFlow,density,flowSamples,Double.NaN,false);}
        public PipeObservation(long pipe,double firstPressure,double secondPressure,double firstElevation,double secondElevation,double columnDensity,double temperature,boolean flowing,List<Double> lengths,List<Double> losses,double massFlow,double density){this(pipe,firstPressure,secondPressure,firstElevation,secondElevation,columnDensity,temperature,flowing,lengths,losses,massFlow,density,List.of());}
        public PipeObservation(long pipe,double firstPressure,double secondPressure,double firstElevation,double secondElevation,double columnDensity,double temperature,boolean flowing,List<Double> lengths,List<Double> losses){this(pipe,firstPressure,secondPressure,firstElevation,secondElevation,columnDensity,temperature,flowing,lengths,losses,0,0);}
        public PipeObservation{flowSamples=List.copyOf(flowSamples);lengths=List.copyOf(lengths);losses=List.copyOf(losses);if(lengths.isEmpty()||lengths.size()!=losses.size())throw new IllegalArgumentException("Missing observed sections");}
        public PipeObservation withFlowSamples(List<FlowSample> samples){return new PipeObservation(pipe,firstPressure,secondPressure,firstElevation,secondElevation,columnDensity,temperature,flowing,lengths,losses,massFlow,density,samples,npshRatio,dry,gasRatio,npshRequired,vapourShare,valveDrop,cavitation,condensedShare,valveWear,shutEnd);}
        /** This row with a liquid pump's suction read (W10b, W10c, W10d): its NPSHA over NPSH3 (NaN: none), whether it runs dry,
         * its suction's vapour share in Turpin onsets, {@code r = α/α_T} (NaN: none), its NPSH3 at the accepted flow (m; NaN:
         * none) and its suction's vapour volume share α (NaN: none). The pump page reads the last two. A liquid pump's ratio is of
         * bubbles: NaN for one dense fluid, which holds none (S5); its α is the head share's, which follows the density. */
        public PipeObservation withSuction(double ratio,boolean value,double gas,double required,double share){return new PipeObservation(pipe,firstPressure,secondPressure,firstElevation,secondElevation,columnDensity,temperature,flowing,lengths,losses,massFlow,density,flowSamples,ratio,value,gas,required,share,valveDrop,cavitation,condensedShare,valveWear,shutEnd);}
        /** This row with a valve's read: its own pressure drop (Pa) and, for a flowing liquid, its cavitation. */
        public PipeObservation withValve(double drop,Cavitation c){return new PipeObservation(pipe,firstPressure,secondPressure,firstElevation,secondElevation,columnDensity,temperature,flowing,lengths,losses,massFlow,density,flowSamples,npshRatio,dry,gasRatio,npshRequired,vapourShare,drop,c,condensedShare,valveWear,shutEnd);}
        /** This row with a valve's read and what wears its trim ({@link ValveWear}). */
        public PipeObservation withValve(double drop,Cavitation c,ValveWear wear){return new PipeObservation(pipe,firstPressure,secondPressure,firstElevation,secondElevation,columnDensity,temperature,flowing,lengths,losses,massFlow,density,flowSamples,npshRatio,dry,gasRatio,npshRequired,vapourShare,drop,c,condensedShare,Objects.requireNonNull(wear),shutEnd);}
        /** This row with a wet read (code base review N2, N4): for a running centrifugal compressor the condensed mass share
         * of the supply its suction line delivers, the number its wet efficiency reads ({@link PassiveStepSolver#readSuctions});
         * for a steam turbine passing steam the condensed mass share of its own exhaust ({@link StepObservations#exhaustMoisture}). */
        public PipeObservation withCondensed(double share){return new PipeObservation(pipe,firstPressure,secondPressure,firstElevation,secondElevation,columnDensity,temperature,flowing,lengths,losses,massFlow,density,flowSamples,npshRatio,dry,gasRatio,npshRequired,vapourShare,valveDrop,cavitation,share,valveWear,shutEnd);}
        /**
         * This row of a line shut at its end {@code end} (0 first, 1 second; {@link #shutEnd}): each place on it reads the pressure of its other end, in that end's column of {@code density}.
         * The loss law shares the difference out along the line, at no flow by length: pipes behind a shut check valve, on a line open to 95 kPa, read 491 (batch 2026-12-25-amine-absorption).
         */
        PipeObservation partedAt(int end,double density){return new PipeObservation(pipe,firstPressure,secondPressure,firstElevation,secondElevation,density,temperature,flowing,lengths,losses,massFlow,this.density,flowSamples,npshRatio,dry,gasRatio,npshRequired,vapourShare,valveDrop,cavitation,condensedShare,valveWear,end);}
        /**
         * This row of a mover's line that ends at a plain check valve and carries nothing, on the mover's own side: from its discharge at {@code own}, Pa, its rise at no flow over its suction. Its head at no flow is whatever
         * stands behind it, so before a shut check valve the pipes read the pressure behind the valve. {@code behindShut}: the line behind its check valve is shut too, and the valve's node
         * between the two says nothing. This row where the valve lets the difference through.
         */
        PipeObservation onItsMover(PassiveNetwork graph,int edge,double own,boolean behindShut){
            var row=new PipeObservation(pipe,own,secondPressure,firstElevation,secondElevation,columnDensity,temperature,flowing,lengths,losses,massFlow,density,flowSamples,npshRatio,dry,gasRatio,npshRequired,vapourShare,valveDrop,cavitation,condensedShare,valveWear,shutEnd);
            double drive=row.drive();
            // The valve's own rule alone: a generator at the mover's suction refuses the same flow and says nothing of the discharge.
            return behindShut||drive!=0&&checkValveRefuses(graph,edge,graph.pipes().get(edge).second(),drive>0)?row.partedAt(1,columnDensity):this;
        }
        /** What drives the line, Pa: its ends' difference less its own column. */
        double drive(){return firstPressure-secondPressure-columnDensity*GRAVITY*(secondElevation-firstElevation);}
        public static List<PipeObservation> atRest(PassiveNetwork graph,com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model){
            var result=new ArrayList<PipeObservation>();
            for(int edge=0;edge<graph.pipes().size();edge++){
                var row=atRest(graph,model,edge);var pipe=graph.pipes().get(edge);
                // Every mover of a network at rest stands or is refused (NetworkReduction.closedMovers): it adds nothing to its suction.
                int behind=pipe.control() instanceof FlowControl.Mover?behindCheckValve(graph,edge):-1;
                if(behind>=0) {
                    var a=graph.reservoirs().get(pipe.first());
                    row=row.onItsMover(graph,edge,a.state().pressure()+PortStreams.portHead(model,a,pipe.firstPort(),a.state()),atRest(graph,model,behind).shutEnd()>=0);
                }
                var points=new ArrayList<FlowSample>();for(var point:pipe.observationPoints())points.add(new FlowSample(point.host(),row.pressure(point.fraction(),point.elevation(),point.reversed()),0,0.0));
                result.add(row.withFlowSamples(points));
            }
            return List.copyOf(result);
        }
        /** Connection {@code edge} at rest, a mover's as if it held what stands behind it. */
        private static PipeObservation atRest(PassiveNetwork graph,com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model,int edge){
                var pipe=graph.pipes().get(edge);
                var a=graph.reservoirs().get(pipe.first());var b=graph.reservoirs().get(pipe.second());
                double density=PortStreams.columnDensity(model,a.state(),PortEnd.first(graph,pipe));
                double pa=a.state().pressure()+PortStreams.portHead(model,a,pipe.firstPort(),a.state()),pb=b.state().pressure()+PortStreams.portHead(model,b,pipe.secondPort(),b.state());
                if(!(pipe.control() instanceof FlowControl.Passive))pa=pb+density*PassiveStepSolver.GRAVITY*(b.elevation()-a.elevation());
                var row=new PipeObservation(pipe.id(),pa,pb,a.elevation(),b.elevation(),density,a.state().temperature(),false,pipe.sections().stream().map(PipeResistance.Geometry::length).toList(),pipe.sections().stream().map(g->0d).toList());
                int shut=pipe.control() instanceof FlowControl.Passive?PassiveStepSolver.shutEnd(graph,edge,row.drive()):-1;
                if(shut>=0)row=row.partedAt(shut,shut==0?PortStreams.columnDensity(model,b.state(),PortEnd.second(graph,pipe)):density);
                return row;
        }

        /** Pressure at a tap's hydraulic datum, including the accepted control/port heads and section loss law; on a line shut at one end, its other end's side ({@link #partedAt}). */
        public double pressure(double fraction,double elevation){return pressure(fraction,elevation,false);}
        public double pressure(double fraction,double elevation,boolean reversed){
            if(shutEnd==0)return secondPressure-columnDensity*GRAVITY*(elevation-secondElevation);
            if(shutEnd==1)return firstPressure-columnDensity*GRAVITY*(elevation-firstElevation);
            double total=lengths.stream().mapToDouble(Double::doubleValue).sum();double distance=Math.clamp(fraction,0,1)*total,passed=0,loss=0,totalLoss=0;for(int i=0;i<lengths.size();i++){int section=reversed?lengths.size()-1-i:i;double length=lengths.get(section),drop=Math.abs(losses.get(section));loss+=drop*Math.clamp((distance-passed)/length,0,1);totalLoss+=drop;passed+=length;}double share=totalLoss>0?loss/totalLoss:Math.clamp(fraction,0,1);double driving=firstPressure-secondPressure-columnDensity*9.80665*(secondElevation-firstElevation);return firstPressure-columnDensity*9.80665*(elevation-firstElevation)-share*driving;}
    }
}
