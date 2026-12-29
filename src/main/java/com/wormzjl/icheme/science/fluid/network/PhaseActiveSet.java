package com.wormzjl.icheme.science.fluid.network;

import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.holdsNoFluid;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.phaseCode;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.solver.StepPhaseRules;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.*;
import org.jetbrains.annotations.Nullable;

/**
 * The phase active set of a step solve's passes: the outer phase check of a converged point ({@link #phaseCorrection},
 * a vessel's own split {@link #vesselSplit}) and of a failed pass's iterate ({@link #foldedIterate}), the seeds' trace
 * folds ({@link #foldedSeeds}) and the reconstruction's ({@link #phaseFolded}, {@link #recordFolds},
 * {@link #phaseAppeared}), a rigid vessel flashed at its volume on a failed Newton ({@link #flashes}), the vessels a
 * pass runs dry ({@link #emptyingGraph}, {@link #emptyings}, {@link #stockSeeds}, {@link #keptEmptying}, {@link #heldBack}) and the
 * vessels it lays out dry ({@link #anyDry}, {@link #filled}). One per solver ({@code PassiveStepSolver.phaseSet}), built
 * with it; it reads the solve's input states through {@code solver} and holds no state of its own: the pass's emptying
 * vessels and folded phases are the solve's (S-01, batch 2026-11-13-codebase-review, D-S5: moved out of the solver with
 * every body unchanged but its qualifiers).
 */
final class PhaseActiveSet {
    /** The solver whose passes these are: its solve constants (the input states) and its molar masses. */
    private final PassiveStepSolver solver;
    /** The solver's thermodynamics, the same object. */
    private final FluidThermodynamics model;
    PhaseActiveSet(PassiveStepSolver solver,FluidThermodynamics model){this.solver=solver;this.model=model;}
    /**
     * Batch 2026-11-10-rigid-reservoir (RIGID_RESERVOIR_PLAN.md 4.2) on a failed Newton: a rigid vessel whose seed holds no gas
     * cannot give up volume as a liquid alone below its vapour pressure (a liquid-full tank drained below its bubble point has
     * no liquid-only root). Each such vessel whose iterate holds less than its seed, or none the network can state, is seeded
     * at the engine's fixed-volume equilibrium of the iterate's amounts and energy, once per solve ({@code flashed}); null
     * where none is. The seed list is otherwise the pass's own.
     */
    List<FluidThermodynamics.State> flashes(StepEquations equations,double[] last,List<FluidThermodynamics.State> seeds,boolean[] flashed,Runnable checkpoint) {
        List<FluidThermodynamics.State> states;
        try{states=equations.states(last);}catch(IllegalArgumentException outsideDomain){return null;}
        List<FluidThermodynamics.State> result=null;
        for(int i=0;i<seeds.size();i++) {
            var node=equations.graph.reservoirs().get(i);var seed=seeds.get(i);
            if(flashed[i]||node.kind()!=PassiveNetwork.NodeKind.RESERVOIR||!node.inventory().rigid()||holdsNoFluid(node)||FluidThermodynamics.holdsPhase(seed,FluidThermodynamics.GAS))continue;
            var at=states.get(i);if(!(at.pressure()<seed.pressure()))continue;
            FluidThermodynamics.State own;
            try{own=model.equilibriumAtVolume(at.temperature(),at.pressure(),at.internalEnergy()-at.solidMoments().internalEnergy(at.temperature()),node.inventory().volume()-at.solidMoments().volume(),PhaseLayout.totalAmounts(at),checkpoint);}
            catch(IllegalArgumentException refused){continue;}
            if(own==null||!FluidThermodynamics.holdsPhase(own,FluidThermodynamics.GAS))continue;
            flashed[i]=true;if(result==null)result=new ArrayList<>(seeds);
            result.set(i,model.folded(own.withSolidState(seed.solids(),seed.solidMoments()),false,true));
        }
        return result;
    }
    /**
     * The outer phase check of a converged pass's point, node by node ({@link StepPhaseRules#phaseCheck}, owner
     * decisions D25 and D26): a phase leaves a node only when the solve empties it (the trace fold, which the
     * reconstruction has applied, and the vanishing rule of D38 C: under {@link FluidThermodynamics#VANISHING_SHARE} of the
     * node's fluid and at a smaller share than at the step's start, the solve's input states, {@link PassiveStepSolver.SolveConstants}), a phase the node's TP answer
     * holds and the node does not is added at the node's own split (a junction's PH answer, a vessel's closure,
     * {@link #vesselSplit}), and no populated phase set is swapped for another on a TP verdict. Never inside a residual or
     * Jacobian evaluation. One node per call, as one active-set change per pass; null when none changes.
     *
     * <p>{@code prepared}, when given, is the pass's per-node prepared temperature state (a flash at exactly that
     * temperature reuses its workspace). {@code foldedPhases}, when given, holds per node the phases ({@link PassiveStepSolver#phaseCode}
     * bits) the trace rule removed in this solve and those an own split refused (A85, the D26 amendment): the check does
     * not add them back and records there what its fold removes and its own split refuses, so the pass sequence stays
     * finite. A failed pass's last iterate is not checked here: it is only folded ({@link #foldedIterate}) and read for
     * whether it refutes a phase this check added ({@link PassiveStepSolver.Proposal}).
     *
     * <p>The nodes are checked from the lowest pressure up, so a run of junctions that must flash flashes from its
     * downstream end. A liquid stream reaching a junction that already holds vapour has a root there; a two-phase stream
     * reaching a junction laid out as a liquid below its bubble point has none (cold fuzz seed 757: vapour proposed at a
     * junction at 563 kPa, 24 % of its moles at 138 K, fed a liquid-only junction at 484 kPa and 162 K, and the pass
     * stalled on that junction's rows).
     */
    List<FluidThermodynamics.State> phaseCorrection(PassiveNetwork graph,List<FluidThermodynamics.State> states,Runnable checkpoint,FluidThermodynamics.Prepared[] prepared,int[] foldedPhases) {
        Integer[] order=new Integer[states.size()];for(int i=0;i<order.length;i++)order[i]=i;
        Arrays.sort(order,(a,b)->{int c=Double.compare(states.get(a).pressure(),states.get(b).pressure());return c!=0?c:Integer.compare(a,b);});
        for(int i:order) {
            var state=states.get(i);var node=graph.reservoirs().get(i);if(node.fixed())continue;
            FluidThermodynamics.State checked;
            try{checked=StepPhaseRules.phaseCheck(model,state,node.junction(),solver.constants.inputStates.get(i),foldedPhases,i,prepared==null?null:prepared[i],
                    node.junction()?null:start->vesselSplit(node,state,start,checkpoint),!node.junction()&&node.inventory().rigid(),!node.junction()&&node.inventory().open(),checkpoint);}
            catch(com.wormzjl.icheme.science.fluid.thermo.ThermoHold hold){throw hold.at(node.id());}
            if(checked==state)continue;
            var corrected=new ArrayList<>(states);corrected.set(i,checked);return corrected;
        }
        return null;
    }
    /**
     * On a failed Newton with nothing else to change: every junction of two phases, or of a gas that condenses, whose rows carry the stall ({@link #STALLED} of
     * the network's worst row at the iterate) at the flash of what the iterate gives it, at the iterate's pressure and
     * enthalpy, once per junction per solve ({@code restated}); null where none is (fault 58 of batch
     * 2026-12-23-test-world-hydroprocessing). A fitting takes its feed's state within a step, so where the first oil passes one
     * that held hot hydrogen its split runs over orders of magnitude of the heaviest cuts: Newton, which walks the split and the
     * mixing together, stalls on the phases' equilibrium with the amounts already near. The flash answers it at those amounts.
     * At its enthalpy, for the pressure of an iterate may stand below the fluid's vapour pressure: flashed at the iterate's
     * temperature, a fitting of water at 316 K and 0.078 bar started again as steam alone, 2.4 MJ/kg over what it held, and the
     * line hydrogen was to push that water out of held at every step size (fault 102 of the same batch).
     * A start only, as {@link #rootless}: the pass's rows decide the split.
     *
     * <p>So is a fitting of gas alone that does not hold its enthalpy as one: a valve opened wet gas at 40 °C into a fitting of steam at 95 °C, and no temperature of a gas
     * takes up what its water gives (the Newton went to 66 K and stayed there). Its flash condenses (batch 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md, section 22).</p>
     */
    List<FluidThermodynamics.State> stalled(StepEquations equations,double[] last,List<FluidThermodynamics.State> seeds,boolean[] restated,Runnable checkpoint) {
        List<FluidThermodynamics.State> states;double[] rows;
        try{states=equations.states(last);rows=equations.worstRows(last);}catch(IllegalArgumentException outsideDomain){return null;}
        double worst=0;for(double row:rows)worst=Math.max(worst,row);
        List<FluidThermodynamics.State> result=null;
        for(int i=0;i<seeds.size();i++) {
            if(restated[i]||equations.graph.reservoirs().get(i).kind()!=PassiveNetwork.NodeKind.JUNCTION||!(rows[i]>=STALLED*worst))continue;
            var at=states.get(i);int bits=FluidThermodynamics.phaseBits(at);boolean gas=Integer.bitCount(bits)<2;if(gas&&!(at.vaporVolume()>0))continue;
            FluidThermodynamics.State own;
            try{
                double[] n=PhaseLayout.totalAmounts(at);
                own=model.equilibriumPH(at.temperature(),at.pressure(),at.enthalpy()-at.solidMoments().enthalpy(at.temperature(),at.pressure()),n,checkpoint);
                if(own==null)own=model.flashTP(at.temperature(),at.pressure(),n,checkpoint);
            }
            catch(IllegalArgumentException refused){continue;}
            if(gas&&(FluidThermodynamics.phaseBits(own)&~bits)==0)continue;
            restated[i]=true;if(result==null)result=new ArrayList<>(seeds);
            result.set(i,own.withSolidState(at.solids(),at.solidMoments()));
        }
        if(result!=null)SolverDiagnostics.count(SolverDiagnostics.stalledFittings);
        return result;
    }
    /** The share of the network's worst row from which a junction's own rows carry a stall ({@link #stalled}). */
    private static final double STALLED=.1;
    /**
     * The check of a failed pass's last iterate, node by node (owner decisions D28 A' and D39): the iterate with the
     * phases it empties folded, by the trace fold and the vanishing rule against the step's start (the solve's input states, {@link PassiveStepSolver.SolveConstants}),
     * a phase that start does not hold against the pass's seed, which laid it out (fault 43 of batch 2026-12-23-test-world-hydroprocessing:
     * a drum of hydrogen laid out for 19 mol of oil that a 0.1 s step does not bring stalled with 0.004 mol left of it), one node per call; null when it empties none. A failed iterate is not a state: this trial layout neither reads nor
     * writes the A85 record and adds no phase, so no own split is formed and no hold is raised at a point the network
     * never reaches.
     */
    /** Whether {@code node} is a vessel whose wall is rigid (batch 2026-11-10-rigid-reservoir): its gas is judged by volume. */
    static boolean rigid(PassiveNetwork.Reservoir node){return node.kind()==PassiveNetwork.NodeKind.RESERVOIR&&!node.junction()&&node.inventory()!=null&&node.inventory().rigid();}
    /** Whether {@code node} is an open vessel, whose gas the share test judges by moles alone ({@code FluidThermodynamics.belowShare}). */
    static boolean open(PassiveNetwork.Reservoir node){return node.kind()==PassiveNetwork.NodeKind.RESERVOIR&&!node.junction()&&node.inventory()!=null&&node.inventory().open();}
    List<FluidThermodynamics.State> foldedIterate(PassiveNetwork graph,List<FluidThermodynamics.State> seeds,List<FluidThermodynamics.State> states) {
        for(int i=0;i<states.size();i++) {
            var state=states.get(i);var node=graph.reservoirs().get(i);if(node.fixed())continue;
            var from=solver.constants.inputStates.get(i);boolean rigid=rigid(node),open=open(node);
            int emptied=from==null?0:FluidThermodynamics.collapsing(from,state,rigid,open)|FluidThermodynamics.collapsing(seeds.get(i),state,rigid,open)&~FluidThermodynamics.phaseBits(from);
            var folded=model.folded(state,rigid,emptied);
            if(folded==state)continue;
            var corrected=new ArrayList<>(states);corrected.set(i,folded);return corrected;
        }
        return null;
    }
    /** The phases ({@link FluidThermodynamics#phaseBits}) a fitting is losing at {@code state}: under the vanishing share, and under the share they had at {@code from}, the
     * step's start, or, where that holds none, at {@code seed}, the pass's. */
    static int leaving(FluidThermodynamics.State from,FluidThermodynamics.State seed,FluidThermodynamics.State state) {
        int started=from==null?0:FluidThermodynamics.phaseBits(from);
        return ((from==null?0:FluidThermodynamics.vanishing(from,state))|FluidThermodynamics.vanishing(seed,state)&~started)&FluidThermodynamics.phaseBits(state);
    }
    /** {@code states} without the {@code phases} that leave, by node ({@link StepEquations.PhaseLeaves}): what they still hold joins the phases that stay. */
    List<FluidThermodynamics.State> without(List<FluidThermodynamics.State> states,int[] phases) {
        var result=new ArrayList<>(states);
        for(int i=0;i<phases.length;i++)if(phases[i]!=0)result.set(i,model.folded(states.get(i),false,phases[i]));
        return result;
    }
    /** Moves the phases {@code states} give back to a fitting the solve had struck them from ({@code struck}, by node) into {@code standing}: a converged
     * point's check gives them back, or a pass without them fails and they stand as before the strike. */
    static void givenBack(List<FluidThermodynamics.State> states,int[] struck,int[] standing) {
        for(int i=0;i<struck.length;i++){int back=FluidThermodynamics.phaseBits(states.get(i))&struck[i];struck[i]&=~back;standing[i]|=back;}
    }
    /** {@code seeds} with each fitting that has lost a phase to a strike since {@code before} as it was there: those phases stand from here on ({@link #givenBack}). */
    static List<FluidThermodynamics.State> unstruck(List<FluidThermodynamics.State> seeds,List<FluidThermodynamics.State> before,int[] struck,int[] standing) {
        var result=new ArrayList<>(seeds);
        for(int i=0;i<struck.length;i++)if((FluidThermodynamics.phaseBits(before.get(i))&struck[i])!=0)result.set(i,before.get(i));
        givenBack(before,struck,standing);
        return result;
    }
    /** What the solve has settled about each node's phases, for a pass's key: those folded for good, and those given back ({@link #givenBack}). */
    static int[] verdicts(int[] folded,int[] standing) {
        int[] codes=new int[folded.length];for(int i=0;i<codes.length;i++)codes[i]=folded[i]|standing[i]<<8;
        return codes;
    }
    /**
     * The seeds with every node of {@code nodes} that this solve has not laid out so before ({@code relaid}) at the flash of what
     * it holds, at its temperature and pressure; null where none is left (fault 43 of batch 2026-12-23-test-world-hydroprocessing).
     * A start only: the pass's rows decide the split, and its converged point's phase check the phases.
     */
    List<FluidThermodynamics.State> rootless(PassiveNetwork graph,List<FluidThermodynamics.State> seeds,BitSet nodes,boolean[] relaid,Runnable checkpoint) {
        List<FluidThermodynamics.State> result=null;
        for(int i=nodes.nextSetBit(0);i>=0;i=nodes.nextSetBit(i+1)) {
            if(relaid[i]||graph.reservoirs().get(i).fixed())continue;
            var seed=seeds.get(i);FluidThermodynamics.State own;
            try{own=model.flashTP(seed.temperature(),seed.pressure(),PhaseLayout.totalAmounts(seed),checkpoint);}
            catch(IllegalArgumentException refused){continue;}
            relaid[i]=true;if(result==null)result=new ArrayList<>(seeds);
            result.set(i,own.withSolidState(seed.solids(),seed.solidMoments()));
        }
        return result;
    }
    /**
     * Owner decision D26: a vessel's own split at a pass's point {@code state} ({@link InventoryEquilibrium#split}), from
     * {@code start}: the closure of what the point holds, its amounts and internal energy, the wall's work booked from its
     * bag volume, so the equilibrium of its energy and volume while the wall is taut and of its enthalpy at the ambient
     * pressure while slack; {@code null} where that closure fails.
     */
    private FluidThermodynamics.State vesselSplit(PassiveNetwork.Reservoir node,FluidThermodynamics.State state,FluidThermodynamics.State start,Runnable checkpoint) {
        double capacity=node.inventory().wallCapacity();
        return InventoryEquilibrium.split(model,start,node.inventory().with(PhaseLayout.totalAmounts(state),state.internalEnergy(),state.solids()),
                PhaseLayout.bagVolume(state,capacity),checkpoint);
    }
    /**
     * The pass's seeds with their trace phases folded ({@code FluidThermodynamics.folded}, decision D34); the list itself
     * when no seed holds one. Fixed nodes carry no unknowns and keep their boundary state.
     */
    List<FluidThermodynamics.State> foldedSeeds(PassiveNetwork graph,List<FluidThermodynamics.State> seeds) {
        List<FluidThermodynamics.State> result=null;
        for(int i=0;i<seeds.size();i++) {
            if(graph.reservoirs().get(i).fixed())continue;
            var seed=seeds.get(i);FluidThermodynamics.State folded;
            try{folded=model.folded(seed,graph.reservoirs().get(i).junction(),rigid(graph.reservoirs().get(i)));}
            catch(com.wormzjl.icheme.science.fluid.thermo.ThermoHold hold){throw hold.at(graph.reservoirs().get(i).id());}
            if(folded==seed)continue;
            if(result==null)result=new ArrayList<>(seeds);
            result.set(i,folded);
        }
        return result==null?seeds:result;
    }
    /** {@link #phaseFolded}, recording the folded phases ({@link PassiveStepSolver#phaseCode} bits) of each node in {@code foldedPhases}. */
    static boolean recordFolds(PassiveNetwork graph,List<FluidThermodynamics.State> solved,List<FluidThermodynamics.State> reconstructed,int[] foldedPhases,boolean[] dry) {
        if(!phaseFolded(graph,solved,reconstructed,dry))return false;
        for(int i=0;i<solved.size();i++)if(!graph.reservoirs().get(i).fixed()&&!dry[i])foldedPhases[i]|=phaseCode(solved.get(i))&~phaseCode(reconstructed.get(i))&7;
        return true;
    }
    /**
     * Whether the reconstruction folded away a phase the pass solved (decision D34): a node's restated state lacks a
     * hydrocarbon liquid, free water or gas phase its Newton state holds, or its gas lost its water vapour (a carried gas,
     * decision D41). The restatement ({@code ConservativeTransport.repartition}) keeps every phase whose booked amounts are
     * not all zero, so a phase it drops is a phase it folded.
     *
     * <p>A vessel the pass laid out dry ({@code dry}, decision D54) solved no phase: its entry in {@code solved} is its
     * placeholder, the ambient nitrogen charge of an empty vessel, not a Newton state. Liquid water booked into it gives a
     * restated state with no gas, which is no fold of the placeholder's: {@link #filled} alone lays a dry vessel out, at
     * the bag's resolution. Before, any such booking solved the pass again with the vessel laid out on it, 1.4e-30 mol
     * in defaults fuzz seed 358, whose temperature column was zero and its Jacobian singular.</p>
     */
    static boolean phaseFolded(PassiveNetwork graph,List<FluidThermodynamics.State> solved,List<FluidThermodynamics.State> reconstructed,boolean[] dry) {
        for(int i=0;i<solved.size();i++) {
            if(graph.reservoirs().get(i).fixed()||dry[i])continue;
            var before=solved.get(i);var after=reconstructed.get(i);
            if((PhaseLayout.activeBits(before)&~PhaseLayout.activeBits(after))!=0)return true;
        }
        return false;
    }
    /**
     * Whether the reconstruction gave a fluid to a node whose solved state holds none (hold class E3): a compound the
     * solved state has none of, booked as at least the trace share of the node's booked total. A smaller share is a
     * trace the next pass would omit again ({@code PhaseLayout.support}), so it is the node's state, not an appearance.
     * Only a node whose state holds solids alone reaches the share test. A junction always holds fluid, and so does a
     * dry vessel: its solved state is its placeholder, the ambient nitrogen charge, so what is booked into a dry vessel
     * is judged by {@link #filled} alone.
     */
    static boolean phaseAppeared(PassiveNetwork graph,List<FluidThermodynamics.State> solved,List<FluidThermodynamics.State> reconstructed) {
        for(int i=0;i<solved.size();i++) {
            var before=solved.get(i);var after=reconstructed.get(i);
            if(FluidThermodynamics.holdsFluid(before)||!FluidThermodynamics.holdsFluid(after))continue;
            double[] held=PhaseLayout.totalAmounts(before),booked=PhaseLayout.totalAmounts(after);double total=PhaseLayout.sum(booked);
            for(int c=0;c<held.length;c++)if(held[c]==0&&booked[c]>=PassiveIntervalSolver.TRACE_FLUSH_FRACTION*total)return true;
        }
        return false;
    }
    /**
     * Decision D54 (a bag can be emptied): {@code graph} with every vessel that runs dry within the step ({@code emptying})
     * standing as a junction that holds its stock. A vessel drained to nothing has no state of its own to solve for at the
     * step's end; what leaves it is what it held and what reached it, mixed (the junction's backward-Euler rows with the
     * stock as their held term), at the pressure its outlets drain it at, at most the ambient. The junction's buffer is
     * the vessel's inventory, its energy field the vessel's energy plus the ambient's work on its collapsing bag,
     * {@code U + P_ambient V_bag}; its continuity row gains the stock's mass over the step ({@link #emptyings}), and its
     * ports draw the bulk. The vessel's own record is untouched: the reconstruction books it to nothing
     * ({@link ConservativeTransport.Emptying}).
     */
    static PassiveNetwork emptyingGraph(PassiveNetwork graph,boolean[] emptying) {
        var nodes=new ArrayList<>(graph.reservoirs());
        for(int i=0;i<emptying.length;i++)if(emptying[i]) {
            var node=graph.reservoirs().get(i);var stock=node.inventory();
            double work=stock.wallWorkPressure()*PhaseLayout.bagVolume(node.state(),stock.wallCapacity());
            nodes.set(i,new PassiveNetwork.Reservoir(node.id(),node.elevation(),node.state(),PassiveNetwork.NodeKind.JUNCTION,
                    stock.with(stock.moles(),stock.internalEnergy()+work,stock.solids())));
        }
        var pipes=new ArrayList<PassiveNetwork.Pipe>(graph.pipes().size());
        for(var pipe:graph.pipes())pipes.add(emptying[pipe.first()]||emptying[pipe.second()]
                ?pipe.withPorts(emptying[pipe.first()]&&pipe.firstPort()!=PassiveNetwork.PhasePort.SPRAY?PassiveNetwork.PhasePort.BULK:pipe.firstPort(),emptying[pipe.second()]&&pipe.secondPort()!=PassiveNetwork.PhasePort.SPRAY?PassiveNetwork.PhasePort.BULK:pipe.secondPort()):pipe);
        return new PassiveNetwork(nodes,pipes,graph.scheduledTransfers());
    }
    /**
     * Decision D54: {@code seeds} with every vessel that {@code drained} adds to {@code emptying} seeded with its own start
     * state. A junction's seed is its own state, the phases of the stock it holds; the passes that failed before the
     * vessel was found running dry read diverged iterates and may have folded a phase out of its seed. A blanketed drum
     * of 2.9 m3 of nitrogen over 20 L of water, its gas folded by a failed 2 s pass, stood as a junction of water alone
     * at 83.8 kPa and was confirmed emptying; with its gas it stands at 104.7 kPa, above the ambient, and keeps its
     * contents (batch 2026-11-11-aqueous-solvents, FINAL_LANE_FIXES_REVIEW.md section 3).
     */
    static List<FluidThermodynamics.State> stockSeeds(PassiveNetwork graph,List<FluidThermodynamics.State> seeds,boolean[] drained,boolean[] emptying) {
        List<FluidThermodynamics.State> result=null;
        for(int i=0;i<drained.length;i++) {
            if(!drained[i]||emptying!=null&&emptying[i])continue;
            var own=graph.reservoirs().get(i).state();if(seeds.get(i)==own)continue;
            if(result==null)result=new ArrayList<>(seeds);
            result.set(i,own);
        }
        return result==null?seeds:result;
    }
    /** Per node of {@code graph}, what an emptying vessel, and a fitting stated {@code full} ({@link #full}), pass on over the step beyond what
     * arrives; null where there is neither. */
    ConservativeTransport.Emptying @Nullable [] emptyings(PassiveNetwork graph,boolean @Nullable [] emptying,ConservativeTransport.Emptying @Nullable [] full,double dt) {
        if(emptying==null)return full;
        var result=full==null?new ConservativeTransport.Emptying[graph.reservoirs().size()]:full.clone();
        for(int i=0;i<emptying.length;i++)if(emptying[i]) {
            var node=graph.reservoirs().get(i);var stock=node.inventory();
            result[i]=ConservativeTransport.Emptying.dry(solver.molarMass(stock.moles())+stock.solids().massKg(),
                    stock.wallWorkPressure()*PhaseLayout.bagVolume(node.state(),stock.wallCapacity()),dt);
        }
        return result;
    }
    /**
     * The fittings that end the step full, what each of them passes on, or null where {@code full}, the pass's own, stands: a fitting has one volume
     * ({@link PassiveNetwork#fittingVolume}), so a lighter fluid that arrives displaces what it holds. A buffer that kept its mass took 280 kg of
     * hydrogen out of a loop of 970 when its oil stopped, and the compressor lost its suction (batch 2026-12-23-test-world-hydroprocessing, fault 9).
     * A fitting is full where {@code states}, the pass's end, leave it over that volume; its continuity row then states the volume, solved with the
     * flows: behind a flow valve what is displaced sets what can arrive. What it was over its volume from before goes with the share
     * of its stock that is replaced: passed on at once it would ask a short step for more flow the shorter the step is.
     * A fitting whose own fluid only boils or expands keeps its mass: the buffer is a mixing lag, not a stock (decision D46), and a heater's line
     * would push tonnes of its crude out in one step. Nor is one that holds less than its volume filled up: sized on a gas, it mixes a liquid in the mass it finds.
     * <p>What it passes on is {@link #arrives}'s word: a gas fast enough carries what the fitting holds along. A slower one runs over the liquid, which
     * stands, and goes on as it came: no head for the liquid's height (at most rho g D, 2 kPa in a 0.2 m line) and no heat are asked of it. The fitting's
     * state is then what passes, its buffer what stands. Kept as one mixture, a fitting of 622 kg of water took 168 kg of the 0.063 kg/s of hydrogen
     * that filled a loop, 770 m3 of gas in 0.63 m3 (batch 2026-12-25-amine-absorption, package T).
     * <p>What it holds is the step's start state: a step that starts from a balance has the junctions of {@code graph} at what arrives there.
     * <p>A fitting that enters the solve standing ({@link #standing}) is read again at the point: one that would not be stated so now is stated as it
     * is, once a solve ({@code settled}). Where no more arrives than a gauge resolves, nothing speaks against its standing: it stays.
     * <p>At {@link #NO_FLOW} nothing arrives, and a fitting is not stated. The sign of 1e-38 kg/s chose which neighbour's fluid stood over the oil of one, and it showed
     * methane at 343 K over oil at 749, or a fluid no phase of which had a root (coking seed 441).</p>
     */
    ConservativeTransport.Emptying @Nullable [] full(PassiveNetwork graph,List<FluidThermodynamics.State> states,double[] flows,ConservativeTransport.Emptying @Nullable [] full,boolean[] settled,double dt,Runnable checkpoint) {
        ConservativeTransport.Emptying[] result=null;double[] areas=null;
        for(int i=0;i<states.size();i++) {
            boolean stood=ConservativeTransport.Emptying.stands(full,i);
            var node=graph.reservoirs().get(i);if(!node.junction()||node.inventory().placeholder()||full!=null&&full[i]!=null&&(!stood||settled[i])||ConservativeTransport.Emptying.empties(solver.emptyings,i))continue;
            if(areas==null)areas=PassiveNetwork.fittingAreas(graph);
            var held=contents(node,solver.constants.inputStates.get(i),checkpoint);var filled=filled(node,held,areas[i],dt);
            // The state of one that stands is what passes, not the mixture. It has no room for more while what it holds alone fills it, in a step of any length.
            var arriving=arriving(graph,i,states,flows);
            if(arriving==null||arriving.mass()<=(stood?full[i].least():NO_FLOW))continue;
            double ends=stood?OVERFULL*filled.stock()*held.volume()/held.mass()>=filled.volume()?Double.POSITIVE_INFINITY:0:filled.stock()*states.get(i).volume()/states.get(i).mass();
            var does=Arrives.MIXES;
            if(filled.volume()>0&&ends>OVERFULL*filled.volume()) {
                filled=swollen(filled,held,states.get(i),checkpoint);does=arrives(held,areas[i],arriving,filled,ends,states.get(i).pressure(),checkpoint);
            }
            if(does==Arrives.MIXES&&!stood||does==Arrives.PASSES&&(stood||settled[i]))continue;
            if(result==null)result=full==null?new ConservativeTransport.Emptying[states.size()]:full.clone();
            if(stood)settled[i]=true;
            result[i]=switch(does){case MIXES->null;case SWEEPS->filled;case PASSES->filled.standing(states.get(i),resolves(graph,i,states.get(i)));};
        }
        return result;
    }
    /**
     * {@code full} where the converged {@code flows} run back into the supply at the end of connection {@code end} what full fittings displace: the ends take that much less of
     * them, and it stays in those fittings as their stock, each keeping its share of it; null where no fitting whose flow comes to that supply displaces anything. The line then
     * stands at no flow and its line gives the pressure there. Shut instead, it leaves the set with more coming in than any flow takes out, and no root (batch
     * 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md: 0.95 kg/s of old nitrogen out of a compressor's discharge came round by the spillback to a suction header that
     * the supply feeds, and the make-up valve opened and closed until the solve gave up).
     * <p>Only a supply asks for this, for its pressure is fixed. A shut valve, a check valve or a full line lets the pressure before it rise, and the volume of what the
     * fitting ends with falls with it, so its own row already keeps what they do not take.</p>
     * <p>{@code before}, kg/s, is what ran back when this was last asked of the end (infinite: never). Null too where more than half of it still does and every fitting that
     * feeds the end was told then: what comes back is not theirs. One that filled up since asks anew, so the passes this takes are bounded.</p>
     */
    ConservativeTransport.Emptying @Nullable [] untaken(PassiveNetwork graph,List<FluidThermodynamics.State> states,double[] flows,ConservativeTransport.Emptying @Nullable [] full,int end,double before) {
        var back=graph.pipes().get(end);if(full==null||graph.reservoirs().get(flows[end]>0?back.second():back.first()).kind()!=PassiveNetwork.NodeKind.GENERATOR)return null;
        var reached=new java.util.ArrayDeque<Integer>();boolean[] comes=new boolean[states.size()];double[] displaced=new double[states.size()];double all=0;boolean falls=Math.abs(flows[end])<=before/2;
        int last=flows[end]>0?back.first():back.second();comes[last]=true;reached.add(last);
        while(!reached.isEmpty()) {
            int node=reached.poll();double arrives=0;
            for(int e=0;e<flows.length;e++)if(brings(graph,flows,e,node)) {
                var pipe=graph.pipes().get(e);int donor=pipe.first()==node?pipe.second():pipe.first();arrives+=Math.abs(flows[e]);
                if(!comes[donor]&&graph.reservoirs().get(donor).junction()){comes[donor]=true;reached.add(donor);}
            }
            if(full[node]!=null)all+=displaced[node]=full[node].passes(states.get(node),arrives);
            falls|=displaced[node]>0&&full[node].taken()==Double.POSITIVE_INFINITY;
        }
        if(!(all>0&&falls))return null;
        double share=Math.max(0,1-Math.abs(flows[end])*(1+UNTAKEN)/all);var result=full.clone();
        for(int i=0;i<displaced.length;i++)if(displaced[i]>0)result[i]=full[i].taken(share*displaced[i]);
        return result;
    }
    /** By this share more than what ran back stays, so that the end stands at nothing and not at the rounding of it. */
    private static final double UNTAKEN=1e-6;
    /** {@link #full} in a solve that no fitting entered standing. */
    ConservativeTransport.Emptying @Nullable [] full(PassiveNetwork graph,List<FluidThermodynamics.State> states,double[] flows,ConservativeTransport.Emptying @Nullable [] full,double dt,Runnable checkpoint) {
        return full(graph,states,flows,full,new boolean[states.size()],dt,checkpoint);
    }
    /**
     * {@code full} without the standing fittings that less reaches than a gauge resolves, for {@link #passing} to state on what arrives; null where there is none that was
     * not stated so in this solve ({@code overtaken}). {@code stated} is {@code full} as the pass had it, before its booking. Their rows lean on what passed last, and what is booked is what arrives alone. While the two are one fluid that is the
     * same; where another fluid comes the booked state is no equilibrium of the rows' temperature (batch 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md, section 22:
     * 0.035 kg/s of sour gas, 33 K colder than what stood over 20 g of water, was refused at every step size).
     */
    static ConservativeTransport.Emptying @Nullable [] overtaken(PassiveNetwork graph,double[] flows,ConservativeTransport.Emptying @Nullable [] full,ConservativeTransport.Emptying @Nullable [] stated,@Nullable Overtaken[] overtaken) {
        ConservativeTransport.Emptying[] result=null;if(full==null)return null;
        for(int i=0;i<full.length;i++) {
            if(overtaken[i]!=null||!ConservativeTransport.Emptying.stands(full,i))continue;
            double arrives=0;for(int e=0;e<flows.length;e++)if(brings(graph,flows,e,i))arrives+=Math.abs(flows[e]);
            if(!(arrives>0)||arrives>=full[i].least())continue;
            if(result==null)result=full.clone();
            result[i]=null;overtaken[i]=new Overtaken(flows.clone(),stated[i]);
        }
        return result;
    }
    /** A standing fitting before it was stated once more ({@link #overtaken}): the flows of then, and the gas that had gone over its liquid. */
    record Overtaken(double[] flows,ConservativeTransport.Emptying stood) {}
    /**
     * By connection, the plain lines to shut at the standing fittings that {@link #overtaken} stated once more and that no line brings anything now which brought it then; null for none. Stated
     * on the one side's fluid such a fitting draws the other's, and on the other's the first: each statement brings in what contradicts it, and the one flow that agrees with itself is none.
     * It stands with nothing arriving for this step, under the gas that went over it before ({@code full} is given that back: what the refused pass booked there is no gas). A tank full of dry gas beside a fitting with 1 g of water was refused at every step size, the gas going 0.001 g/s one way
     * and 0.15 the other (batch 2026-12-25-amine-absorption, CHECK_VALVE_CUT_PLAN.md section 18.5). A trickle that comes from one side is none of these.
     */
    static boolean @Nullable [] turned(PassiveNetwork graph,double[] flows,ConservativeTransport.Emptying @Nullable [] full,@Nullable Overtaken[] overtaken) {
        boolean[] result=null;if(full==null)return null;
        for(int i=0;i<full.length;i++) {
            if(overtaken[i]==null||!ConservativeTransport.Emptying.stands(full,i))continue;
            boolean arrives=false,still=false;
            for(int e=0;e<flows.length;e++)if(brings(graph,flows,e,i)){arrives=true;still|=brings(graph,overtaken[i].flows(),e,i);}
            if(!arrives||still)continue;
            for(int e=0;e<flows.length;e++) {
                var pipe=graph.pipes().get(e);if(pipe.first()!=i&&pipe.second()!=i||flows[e]==0||!(pipe.control() instanceof FlowControl.Passive))continue;
                if(result==null)result=new boolean[flows.length];
                result[e]=true;full[i]=overtaken[i].stood();
            }
        }
        return result;
    }
    /** Whether connection {@code edge} brings {@code node} anything at {@code flows}. */
    private static boolean brings(PassiveNetwork graph,double[] flows,int edge,int node) {
        var pipe=graph.pipes().get(edge);return flows[edge]!=0&&(flows[edge]>0?pipe.second():pipe.first())==node;
    }
    /** The fittings the step before left standing under what passes them, whose state is that and not what they hold: the first pass states them so again. Null for none. */
    ConservativeTransport.Emptying @Nullable [] standing(PassiveNetwork graph,double dt) {
        ConservativeTransport.Emptying[] result=null;double[] areas=null;
        for(int i=0;i<graph.reservoirs().size();i++) {
            var node=graph.reservoirs().get(i);if(!node.junction()||node.inventory().placeholder()||!apart(node,solver.constants.inputStates.get(i)))continue;
            if(areas==null)areas=PassiveNetwork.fittingAreas(graph);
            double volume=PassiveNetwork.fittingVolume(areas[i],model);if(!(volume>0))continue;
            if(result==null)result=new ConservativeTransport.Emptying[graph.reservoirs().size()];
            var passed=solver.constants.inputStates.get(i);result[i]=new ConservativeTransport.Emptying(PassiveNetwork.bufferMass(node,model),0,volume,0,dt).standing(passed,resolves(graph,i,passed));
        }
        return result;
    }
    /** The least flow, kg/s, a gauge resolves in a connection of the fitting {@code node} that holds {@code passed} ({@link NetworkReduction#resolutionFlow}). */
    private double resolves(PassiveNetwork graph,int node,FluidThermodynamics.State passed) {
        var at=graph.reservoirs().get(node);
        if(at.state()!=passed){var nodes=new ArrayList<>(graph.reservoirs());nodes.set(node,new PassiveNetwork.Reservoir(at.id(),at.elevation(),passed,at.kind(),at.inventory()));graph=new PassiveNetwork(nodes,graph.pipes(),graph.scheduledTransfers());}
        double least=Double.POSITIVE_INFINITY;var scratch=new com.wormzjl.icheme.science.fluid.transport.MixtureViscosity.Workspace();
        for(int edge=0;edge<graph.pipes().size();edge++){var pipe=graph.pipes().get(edge);if(pipe.first()==node||pipe.second()==node)least=Math.min(least,NetworkReduction.resolutionFlow(graph,model,edge,scratch));}
        return least>0&&least<Double.POSITIVE_INFINITY?least:Double.MIN_NORMAL;
    }
    /** Whether {@code state} of the fitting {@code node} is another fluid than its buffer: what passed over a liquid that stood. */
    private boolean apart(PassiveNetwork.Reservoir node,FluidThermodynamics.State state){return apart(model,node,state);}
    static boolean apart(FluidThermodynamics model,PassiveNetwork.Reservoir node,FluidThermodynamics.State state) {
        return !PassiveNetwork.unsized(node)&&PassiveStepSolver.shareMoved(model,node.inventory().moles(),PhaseLayout.totalAmounts(state))>APART;
    }
    /** What the fitting {@code node} holds, stated at the temperature and pressure of its {@code state}: that state itself but where it is what passes. */
    private FluidThermodynamics.State contents(PassiveNetwork.Reservoir node,FluidThermodynamics.State state,Runnable checkpoint) {
        if(!apart(node,state))return state;
        try{return model.flashTP(state.temperature(),state.pressure(),node.inventory().moles(),checkpoint).withSolids(node.inventory().solids());}
        catch(IllegalArgumentException refused){return state;}
    }
    /**
     * {@code states} with every fitting of {@code full} that stands and that {@code before} did not state so at what arrives there, from which the next pass
     * starts, a line of them from the first on; and one that stands no longer at what it holds. What arrives is then what {@code full} has pass it.
     */
    List<FluidThermodynamics.State> passing(PassiveNetwork graph,List<FluidThermodynamics.State> states,double[] flows,ConservativeTransport.Emptying[] full,ConservativeTransport.Emptying @Nullable [] before,Runnable checkpoint) {
        var result=new ArrayList<>(states);var due=new ArrayList<Integer>();
        for(int i=0;i<full.length;i++) {
            boolean stands=ConservativeTransport.Emptying.stands(full,i);if(stands==ConservativeTransport.Emptying.stands(before,i))continue;
            if(stands)due.add(i);else result.set(i,contents(graph.reservoirs().get(i),states.get(i),checkpoint));
        }
        while(!due.isEmpty()) {
            // Its suppliers first; a ring of them is entered anywhere.
            int next=0;while(next<due.size()&&suppliedBy(graph,due.get(next),flows,due))next++;
            int i=due.remove(next<due.size()?next:0);
            var arriving=arriving(graph,i,result,flows);if(arriving==null)continue;
            double scale=PhaseLayout.sum(PhaseLayout.totalAmounts(states.get(i)))/PhaseLayout.sum(arriving.moles());var n=arriving.moles().clone();for(int c=0;c<n.length;c++)n[c]*=scale;
            try{var passed=model.folded(model.flashTP(arriving.temperature(),states.get(i).pressure(),n,checkpoint),true);result.set(i,passed);full[i]=full[i].standing(passed,resolves(graph,i,passed));}
            catch(IllegalArgumentException refused){/* the pass finds it from its own state */}
        }
        return result;
    }
    /** Whether {@code flows} bring {@code node} anything from a fitting of {@code due}. */
    private static boolean suppliedBy(PassiveNetwork graph,int node,double[] flows,List<Integer> due) {
        for(int edge=0;edge<flows.length;edge++) {
            var pipe=graph.pipes().get(edge);if(flows[edge]==0||(flows[edge]>0?pipe.second():pipe.first())!=node)continue;
            int donor=flows[edge]>0?pipe.first():pipe.second();if(donor!=node&&due.contains(donor))return true;
        }
        return false;
    }
    /** The full fitting {@code start}, its stock at {@code held}, its largest connection of {@code area}, over a step of {@code dt} s ({@link #full}); its volume is 0 where no connection sizes it. */
    private ConservativeTransport.Emptying filled(PassiveNetwork.Reservoir start,FluidThermodynamics.State held,double area,double dt) {
        double stock=PassiveNetwork.bufferMass(start,model),volume=PassiveNetwork.fittingVolume(area,model);
        return new ConservativeTransport.Emptying(stock,0,volume,Math.max(0,stock*held.volume()/held.mass()-volume),dt);
    }
    /**
     * {@code filled} over its volume by what its own contents {@code held} swell to at the temperature and pressure of {@code end}, where that is
     * more: they keep their mass (decision D46), and only what arrives displaces them. A fitting of 1.4 t of water with 1.3 m3 of gas fell from 8.3 to 0.7 bar
     * when hydrogen reached its line; its own gas, and what came out of the water, took 16 m3, and a step of 1e-8 s was asked to push that out
     * (batch 2026-12-23-test-world-hydroprocessing, fault 96). Contents the flash cannot state there, near a critical point, say nothing: {@code filled} stands.
     */
    private ConservativeTransport.Emptying swollen(ConservativeTransport.Emptying filled,FluidThermodynamics.State held,FluidThermodynamics.State end,Runnable checkpoint) {
        FluidThermodynamics.State own;
        try{own=model.flashTP(end.temperature(),end.pressure(),PhaseLayout.totalAmounts(held),checkpoint).withSolids(held.solids());}
        catch(IllegalArgumentException refused){return filled;}
        double over=filled.stock()*own.volume()/own.mass()-filled.volume();
        return over>filled.over()?new ConservativeTransport.Emptying(filled.stock(),0,filled.volume(),over,filled.seconds()):filled;
    }
    /** The flow, kg/s, up to which a pass does not tell a flow from none: what it lets pass the wrong way through a one-way end. A gauge's flow is no such floor: a gas trickle under it empties a fitting of its water in minutes. */
    private static final double NO_FLOW=1e-10;
    /** What {@code arriving} does to a fitting that would end the step over its volume: mix with what it holds, carry that along, or pass over it. */
    enum Arrives { MIXES, SWEEPS, PASSES }
    /** What reaches a fitting: moles/s, kg/s, m3/s and its temperature, K, by mass. */
    private record Arriving(double[] moles,double mass,double volume,double temperature) {}
    private @Nullable Arriving arriving(PassiveNetwork graph,int node,List<FluidThermodynamics.State> states,double[] flows) {
        double[] arriving=null;double mass=0,volume=0,heat=0;
        for(int edge=0;edge<flows.length;edge++) {
            var pipe=graph.pipes().get(edge);if(flows[edge]==0||(flows[edge]>0?pipe.second():pipe.first())!=node)continue;
            var donor=states.get(flows[edge]>0?pipe.first():pipe.second());var end=PortEnd.drawn(graph,pipe,flows[edge]);double own=PortStreams.endMass(model,donor,end);
            if(!(own>0))continue;
            var moles=PortStreams.endMoles(model,donor,end);double rate=Math.abs(flows[edge]);
            if(arriving==null)arriving=new double[moles.length];
            for(int c=0;c<moles.length;c++)arriving[c]+=rate*moles[c]/own;
            mass+=rate;volume+=rate/PortStreams.endDensity(model,donor,end);heat+=rate*donor.temperature();
        }
        return arriving==null?null:new Arriving(arriving,mass,volume,heat/mass);
    }
    /**
     * What arrives at a fitting that holds {@code held} displaces that where the fitting would end the step over what {@code filled} takes ({@code ends}, m3)
     * and all it holds, were it what arrives, would take more room than its own fluid does by over a tenth of its volume, what a fitting is let stand over
     * that ({@link #OVERFULL}); both at the temperature the first comes with and the fitting's end {@code pressure}. It then brings gas for which there is
     * no room, whatever liquid comes with it. By volume, not by mass: the hydrogen in the wash water of a loop's cooler is a twelfth of the mass and 99 % of
     * the volume, and fittings of water, their own fluid by mass, took 221 kg of it (batch 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md, section 12).
     * Water that comes to a fitting of water and gas brings none: where that swells, its own gas expands, which keeps its mass. So does a fluid that boils,
     * for what comes after it takes the same room there.
     * <p>Fast enough to carry a liquid along, such a gas sweeps the fitting: hydrogen after a reactor's hot oil vapour is a twentieth as dense: thirteen
     * fittings took 52 kg of it in a cycle, and the loop's drum fell from 142 to 93 bar (batch 2026-12-23-test-world-hydroprocessing, fault 63). A slower gas
     * runs over or bubbles through the liquid and leaves it standing: 3 g/s of off gas into a DN50 line full of crude, whose valve is set to those 3 g/s,
     * would first have to push out the crude.
     */
    private Arrives arrives(FluidThermodynamics.State held,double area,@Nullable Arriving arriving,ConservativeTransport.Emptying filled,double ends,double pressure,Runnable checkpoint) {
        if(arriving==null||ends<=filled.ends(arriving.mass()))return Arrives.MIXES;
        double volume=arriving.volume(),density=arriving.mass()/volume,liquid=0,comes=density,own=held.mass()/held.volume();
        try {
            var there=model.flashTP(arriving.temperature(),pressure,arriving.moles(),checkpoint);var stock=model.flashTP(arriving.temperature(),pressure,PhaseLayout.totalAmounts(held),checkpoint).withSolids(held.solids());
            comes=there.mass()/there.volume();own=stock.mass()/stock.volume();
        } catch(IllegalArgumentException refused){/* as they stand */}
        if(!(filled.stock()*(1/comes-1/own)>(OVERFULL-1)*filled.volume()))return Arrives.MIXES;
        // The liquid's own density, not the mean: a buffer that keeps its mass counts many volumes of gas in one that is nearly all oil.
        for(int phase:new int[]{FluidThermodynamics.OIL,FluidThermodynamics.AQUEOUS})if(FluidThermodynamics.holdsPhase(held,phase))liquid=Math.max(liquid,PortStreams.phaseDensity(model,held,phase));
        double diameter=2*Math.sqrt(area/Math.PI),speed=volume/area;
        return speed*speed*density>SWEEP*SWEEP*PassiveStepSolver.GRAVITY*diameter*(liquid-density)?Arrives.SWEEPS:Arrives.PASSES;
    }
    /** From this change of a compound's mass share on, a fitting's state is another fluid than its buffer: far over what a step's booking leaves between them. */
    static final double APART=1e-4;
    /**
     * The superficial gas velocity, over sqrt(g D (rho_l - rho_g)/rho_g), from which a gas carries the liquid of a level pipe with it: the onset of slugs in
     * a pipe half full, {@code 0.5 alpha^1.5} at a gas share {@code alpha} of 0.5 (Wallis and Dobson 1973, Int. J. Multiphase Flow 1, 173).
     */
    static final double SWEEP=.177;
    /** How far over its volume a fitting is let stand, a tenth: stating it full costs the step a pass. */
    static final double OVERFULL=1.1;
    /**
     * {@code emptying} with every vessel released that a converged pass puts above the ambient (it holds contents at the
     * step's end after all), or null when none is. A vessel a converged pass of this solve has held at or below the ambient
     * is confirmed in {@code emptied} and never released again within the solve: whether a bag runs dry within the step is
     * decided once (a release that restored the vessel form after the phase correction laid out its last 3e-17 kg as two
     * phases cycled the pass sequence at every step size).
     */
    static boolean[] keptEmptying(PassiveNetwork graph,List<FluidThermodynamics.State> states,boolean[] emptying,boolean[] emptied) {
        boolean[] result=null;
        for(int i=0;i<emptying.length;i++) {
            if(!emptying[i]||emptied[i])continue;
            // A rigid vessel (batch 2026-11-10-rigid-reservoir) holds contents at any pressure above none.
            if(!(states.get(i).pressure()>graph.reservoirs().get(i).inventory().wallWorkPressure()*(1+1e-9))){emptied[i]=true;continue;}
            if(result==null)result=emptying.clone();
            result[i]=false;
        }
        return result;
    }
    /**
     * {@code emptying} with the vessels released that feed flow valve {@code edge}, which starts to regulate, where nothing else
     * feeds it ({@link InletPhase#starved}); null where none is. Their pass gave the valve all they held within the step, more
     * than its target, so at the target they hold contents at the step's end. Stated empty behind it, they have no root: a drum
     * of 2.16 kg stood to give 2.16 kg/s to a valve set to 1.56 for a step of 1 s, and {@link DeviceModes#openStarved} opened
     * the valve again, pass after pass (batch 2026-12-23-test-world-hydroprocessing, fault 21).
     */
    static boolean[] heldBack(PassiveNetwork graph,int edge,boolean[] emptying) {
        if(!InletPhase.starved(graph,edge,node->emptying[node]))return null;
        boolean[] result=null;
        for(int i=0;i<emptying.length;i++)if(emptying[i]) {
            var held=emptying.clone();held[i]=false;
            if(InletPhase.starved(graph,edge,node->held[node]))continue;
            if(result==null)result=emptying.clone();
            result[i]=false;
        }
        return result;
    }
    /** Whether this pass laid out a vessel dry. */
    static boolean anyDry(StepEquations equations){for(boolean dry:equations.dry)if(dry)return true;return false;}
    /** Whether a converged pass's reconstruction books a fluid into a vessel the pass laid out dry: more than none at the
     * bag's resolution ({@link PassiveStepSolver#holdsNoFluid}); a roundoff it receives stays booked and the vessel stays dry. */
    static boolean filled(StepEquations equations,ConservativeTransport.Projection projection) {
        for(int node=0;node<equations.dry.length;node++)
            if(equations.dry[node]&&!holdsNoFluid(projection.inventories().get(node),projection.states().get(node)))return true;
        return false;
    }
}
