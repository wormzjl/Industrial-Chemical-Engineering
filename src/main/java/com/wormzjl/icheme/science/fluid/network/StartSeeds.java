package com.wormzjl.icheme.science.fluid.network;

import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.GRAVITY;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.HOLDS_NOTHING;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.boundaryAllowed;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.dry;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.hasSolids;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.holdsNoFluidVessel;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.incidence;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.outOfDryEnd;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.phaseCode;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.saturated;
import com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.PassStart;
import com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.Seeded;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.solver.StepPhaseRules;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.thermo.NumericalBox;
import java.util.*;

/**
 * The start of a step solve's passes: the connection flows and actuator heads a pass starts from ({@link #startPoint}),
 * the node seeds of the first pass ({@link #initialPhaseSeeds}: each vessel's committed layout with what is about to
 * arrive, each junction laid out for its step's mixture, {@link #arrivingPhases}), and the junctions a vapour first
 * appears in seeded where their connections settle them ({@link #flashSeeds}; on a failed Newton, {@link #bubbleFlashes}). One per solver
 * ({@code PassiveStepSolver.seeding}), built with it; it reads the solver's carried point, balance law flows, solve
 * constants and laws through {@code solver} and holds no state of its own (S-01, batch 2026-11-13-codebase-review, D-S5:
 * moved out of the solver with every body unchanged but its qualifiers).
 */
final class StartSeeds {
    /** The solver whose passes this starts: its carried point, its balance law flows, its solve constants and its laws. */
    private final PassiveStepSolver solver;
    /** The solver's thermodynamics, the same object. */
    private final FluidThermodynamics model;
    StartSeeds(PassiveStepSolver solver,FluidThermodynamics model){this.solver=solver;this.model=model;}
    /**
     * A trial point for one pass, per node. A vessel is seeded with its own state, its committed layout (owner decision
     * D40 A): a reachable component it lacks ({@link PassiveStepSolver#reachableComponents}) enters as an entry trace of {@code 1e-12} of
     * its amount, restated in the phases it holds ({@link ConservativeTransport#repartition}) and placed by the layout's
     * own split; a phase what is about to arrive carries and the layout lacks enters with what arrives of it
     * ({@link #arrivingInVessel}). The seed was the TP flash of the inventory with up to a quarter of its mass of what
     * arrives: for a pool of pure methane at saturation fed CO2 that put 99 % of the moles in the vapour, 183 m3 in a 1 m3
     * tank. A junction is seeded with its own state, its owned holdup a small stock the backward-Euler rows move.
     *
     * <p>W3b deleted decision D10's water trace in a junction and D41's omitted arrival in a vessel: water is a component
     * of the reachable mask like any other, so a junction's layout carries it wherever it can arrive, and a hydrocarbon
     * trace in a water-full vessel is a component of its liquid, not a phase of its own. A junction's first pass admits
     * the phase that arrives ({@link #arrivingPhases}).
     */
    Seeded initialPhaseSeeds(PassiveNetwork graph,double dt,Runnable checkpoint,boolean[][] reachable,
                                     List<FlowControl.Mode> modes,boolean[] boundaryClosed) {
        int count=model.hydrocarbon.componentCount()+1,nodes=graph.reservoirs().size();
        // The flows every pass reads its statements off ({@link #startPoint}: the balance's or the carried point's).
        double[] flows=new double[graph.pipes().size()];startPoint(graph,modes,boundaryClosed,solver.identitiesOf(graph),null,flows,new double[flows.length],new boolean[flows.length],PassStart.NONE);
        var seeds=new ArrayList<FluidThermodynamics.State>(nodes);
        for(int nodeIndex=0;nodeIndex<nodes;nodeIndex++) {
            var node=graph.reservoirs().get(nodeIndex);var available=reachable[nodeIndex];
            var state=node.state();
            // A vessel that holds no fluid keeps its own state, which lays it out dry (decision D54, see dry); what arrives
            // in it is laid out by arrivingPhases.
            if(node.fixed()||node.junction()||holdsNoFluidVessel(node)){seeds.add(state);continue;}
            // This is only a trial guess and a basis. The accumulation equations still start from the exact original inventory.
            var n=PhaseLayout.totalAmounts(state);double total=Arrays.stream(n).sum();boolean changed=false;
            for(int i=0;i<count;i++)if(available[i]&&n[i]==0){n[i]=total*1e-12;changed=true;}
            try{seeds.add(changed?arrivingInVessel(graph,nodeIndex,ConservativeTransport.repartition(model,state,n,node.inventory().rigid()),flows,dt):state);}
            catch(com.wormzjl.icheme.science.fluid.thermo.ThermoHold hold){throw hold.at(graph.reservoirs().get(nodeIndex).id());}
        }
        return arrivingPhases(graph,seeds,modes,boundaryClosed,dt,checkpoint);
    }
    /**
     * Owner decision D40 A at a vessel's step start: its committed layout {@code seed}, and a phase that what is about to
     * arrive carries and the layout lacks laid out with what arrives of it, in its own phase: per inflow the stream its
     * donor end draws ({@link PortStreams#endStream}), at most a quarter of the vessel's mass over {@code dt}, at the vessel's
     * temperature and pressure: its gas into the vapour slot where the seed holds no gas, each of its liquids into a free
     * liquid slot where the seed holds no liquid of its label. The phases the vessel holds keep their committed amounts.
     * The seed itself where nothing arrives in a phase it lacks, or where its state refuses that phase (LNG let into a warm
     * gas boils). W3b deleted the steam the gas took beside arriving free water (Dalton at the free water's vapour
     * pressure): water is a component of the gas, and the layout seeds an empty slot's share at the equilibrium ratio
     * ({@link PhaseLayout#encode}).
     */
    private FluidThermodynamics.State arrivingInVessel(PassiveNetwork graph,int nodeIndex,FluidThermodynamics.State seed,double[] flows,double dt) {
        double[][] slots={seed.vaporAmounts(),seed.liquidAmounts(),seed.aqueousAmounts()};int n=slots[0].length;boolean added=false;
        for(int edge=0;edge<flows.length;edge++) {
            var pipe=graph.pipes().get(edge);double flow=flows[edge];
            if(!(Math.abs(flow)>0)||(flow>=0?pipe.second():pipe.first())!=nodeIndex||!boundaryAllowed(graph,pipe,flow))continue;
            var stream=PortStreams.endStream(model,graph.reservoirs().get(flow>=0?pipe.first():pipe.second()).state(),pipe.drawPort(flow),pipe.volume());
            if(stream==null)continue;
            // The stream is per kilogram of fluid; the start flows are the law's, delivered at their saturation ({@link #transported}).
            double mass=Math.min(seed.mass()*.25,dt*Math.abs(transported(graph,pipe,flow)));
            for(int label:new int[]{FluidThermodynamics.GAS,FluidThermodynamics.OIL,FluidThermodynamics.AQUEOUS}) {
                int from=stream.slot(label);if(from<0||FluidThermodynamics.holdsPhase(seed,label))continue;
                int to=label==FluidThermodynamics.GAS?FluidThermodynamics.State.VAPOR:freeLiquidSlot(slots);
                if(to<0||label!=FluidThermodynamics.GAS&&seed.slotVolume(to)>0)continue;
                double[] arriving=stream.amountsView(from);
                for(int c=0;c<n;c++)if(arriving[c]>0){slots[to][c]+=mass*arriving[c];added=true;}
            }
        }
        if(!added)return seed;
        try{return model.adoptingState(seed.temperature(),seed.pressure(),slots[0],slots[1],slots[2],null).withSolidState(seed.solids(),seed.solidMoments());}
        catch(IllegalArgumentException refused){return seed;}
    }
    /** A liquid slot of {@code slots} (vapour, liquid, aqueous) that holds nothing, -1 where both hold some. */
    private static int freeLiquidSlot(double[][] slots) {
        for(int slot:new int[]{FluidThermodynamics.State.LIQUID,FluidThermodynamics.State.AQUEOUS})if(!(PhaseLayout.sum(slots[slot])>0))return slot;
        return -1;
    }
    /**
     * Group L (A300-A303): {@code seeds} with every junction laid out for the phases the step's inflow leaves in it. A
     * fitting full of air that water reaches is full of water a few milliseconds later, and a pass is laid out for its
     * seeds' phases ({@link PhaseLayout}), so a junction seeded as its held gas has no unknown for the water its mixing
     * rows must hold: the residual sits in those rows, the trial temperatures leave the data and the step halves to its
     * floor (an 11 g air buffer receiving about 7 kg/s of water). Each junction's mixture over the step is its stock plus
     * what its connections deliver at the pass's start flows ({@link #startPoint}) over {@code dt}, each the stream its
     * donor end draws ({@link PortStreams#endMoles}), at the seed's pressure and the enthalpy of stock and deliveries, split as the
     * junction's own split is (D26, {@link StepPhaseRules#junctionSplit}: its rows closed from the engine's PH answer
     * at the mass-weighted temperature, fluid only, a starting basis booking no crystal, the seed keeping the junction's
     * own solids; from the TP flash there where the engine answers nothing, as for an empty bag; formed only where the
     * engine's answer holds a phase the seed lacks, and nothing taken where the closure fails or empties that phase) and
     * folded as the pass folds a junction (D34, D41). The stock is what
     * the junction's own rows mix (D46): its buffer's amounts and energy field, which is in enthalpy form, its solids'
     * enthalpy left out. Its property state can be another mixture (the balance states a junction as what is delivered
     * to it, {@code BalanceNet.seeded}), and that state's specific enthalpy over the buffer's amounts made a subcooled LNG buffer (134.35 K, 656 kPa, 27 kJ/kg apart) a
     * two-phase mixture at 139.97 K, 45 % vapour by volume, and no step converged (cold fuzz seed 583, E5). A junction
     * nothing reaches at the start flows is its stock alone: an island come to rest at its gas source's pressure had its
     * junctions stated as the 257 K CO2-rich gas the balance delivers to them, while each held 1.1 to 3.5 kg of the cold
     * two-phase mixture it had, and the pass laid out as a gas stalled on their enthalpy rows (cold fuzz seed 729). With the crystals
     * competing, the cold quick check's seeds 77 and 151 held E5 and six more ran out of wall time. The enthalpy carries
     * the latent heat a temperature mix leaves out: liquid water at 326.648 K reaching a pump suction held at its vapour
     * pressure (14.63 kPa, its saturation at 326.606 K) is liquid beside 6.6e-6 of its mass as steam, where the TP flash
     * at the mixed temperature made all of it steam, and the suction limit's row then had no vapour pressure to stand at
     * (bundled fuzz seed 889, hold E9). Where the seed is not laid out for that mixture ({@link #laidOutFor}), the seed
     * becomes the mixture at the seed's mass; a junction donor delivers its own updated seed, so a phase reaches a run of
     * junctions in one stage. A seed laid out for its mixture is kept to the bit; a rate-only solve holds a junction's
     * composition at its stock and this does nothing there.
     *
     * <p>A vessel that holds no fluid (decision D54) is laid out from what its connections deliver over {@code dt}, beside
     * its solids: the delivered amounts at the bag's own split (decision D26, {@link #emptyBagSplit}), at the ambient while
     * the bag is slack and at the capacity once what arrives overfills it, folded as a vessel; where the engine answers
     * nothing the network carries, the TP flash of the delivered amounts at their mass-weighted temperature and the
     * ambient (an isothermal let-down: LNG at 139 K and 1 atm is a vapour of several bag volumes beside CO2 frost, and a
     * pass laid out without the liquid cooled the vapour to its 90.69 K floor). One nothing reaches stays dry.
     */
    private Seeded arrivingPhases(PassiveNetwork graph,List<FluidThermodynamics.State> seeds,List<FlowControl.Mode> modes,
                                  boolean[] boundaryClosed,double dt,Runnable checkpoint) {
        if(solver.rateOnly||graph.reservoirs().stream().noneMatch(node->node.junction()&&!node.fixed()||holdsNoFluidVessel(node)))return new Seeded(seeds,null);
        int edges=graph.pipes().size();double[] flows=new double[edges];
        startPoint(graph,modes,boundaryClosed,solver.identitiesOf(graph),null,flows,new double[edges],new boolean[edges],PassStart.NONE);
        return arrivingPhases(graph,graph,seeds,flows,null,false,true,modes,boundaryClosed,dt,checkpoint);
    }
    /**
     * Group L again after a pass changed a device's mode (owner, 2026-11-25, batch 2026-11-24-test-world-desalter, option
     * (v1)): {@code seeds}, the changed pass's own states, with every junction and dry vessel laid out for its stock plus
     * what the next pass's flows deliver over {@code dt}, as {@link #arrivingPhases} lays out a solve's first pass. A pass's
     * phases are its seeds' ({@link PhaseLayout}), and the solve's first layout read the start flows of the modes it began
     * with: a brine line holding 1.15 kg of gas behind a shut flow valve was laid out as that gas, the pass that set the
     * valve regulating at 8.37 kg/s of 358.7 K water had no unknown for the water, and its Newton stalled at 111.7 K on the
     * junction's enthalpy row at every step size (run 40 of that batch). {@code start} is what the next pass starts from
     * (the balance's law flows, or the changed pass's own); {@code changed}, where not -1, is the connection whose mode
     * changed and whose new mode states a flow the start does not hold ({@link #changedFlows}). A seed laid out for its
     * mixture is kept to the bit. A closure brings nothing to any junction, so a connection closed by the change lays out
     * nothing: on the start's flows, which the closure stops, the column test world's feed valve closing at the column's
     * start laid H-101's passes, which hold gas behind it, out for 120 kg/s of crude, and every pass after stalled on
     * their equilibrium rows (run 43 of batch 2026-11-24-test-world-desalter). Where a closure turns a flow into another
     * branch, that branch's junctions are not laid out for it here.
     */
    Seeded changedArrivals(PassiveNetwork graph,List<FluidThermodynamics.State> seeds,double[] start,int changed,List<FlowControl.Mode> modes,
                           boolean[] boundaryClosed,double dt,Runnable checkpoint) {
        return changedArrivals(graph,graph,seeds,start,changed,modes,boundaryClosed,dt,checkpoint);
    }
    /** {@link #changedArrivals}, a take billed to the roots as {@code payers} holds them (the solve's own nodes,
     * {@link #bill}). */
    Seeded changedArrivals(PassiveNetwork graph,PassiveNetwork payers,List<FluidThermodynamics.State> seeds,double[] start,int changed,List<FlowControl.Mode> modes,
                           boolean[] boundaryClosed,double dt,Runnable checkpoint) {
        if(solver.rateOnly||graph.reservoirs().stream().noneMatch(node->node.junction()&&!node.fixed()||holdsNoFluidVessel(node)))return new Seeded(seeds,null);
        if(changed>=0&&(boundaryClosed[changed]||modes.get(changed)==FlowControl.Mode.CLOSED))return new Seeded(seeds,null);
        var flows=changed<0?start:changedFlows(graph,seeds,start,changed,modes,boundaryClosed);
        return arrivingPhases(graph,payers,seeds,flows,null,false,false,modes,boundaryClosed,dt,checkpoint);
    }
    /**
     * {@code start} with connection {@code changed}, which the change left open, at the flow its new mode states: a
     * regulating flow valve its target, and one opened from no flow its own law at its ends' pressures in {@code seeds} ({@link PassiveStepSolver#lawFlow}:
     * a flow valve carried shut whose new target opens it first stands VALVE_OPEN, and the fitting behind it was laid out as
     * the air it held); one that already flows keeps its start. Where that moves its flow, continuity carries the move along the
     * series run it sits on: a junction that one set connection reaches and that has one other open connection passes the
     * balance of its flows through that one (the junction's continuity row, its buffer pinned, D46). A junction with two or
     * more other open connections ends the run, as do a vessel and a boundary.
     */
    private double[] changedFlows(PassiveNetwork graph,List<FluidThermodynamics.State> seeds,double[] start,int changed,List<FlowControl.Mode> modes,boolean[] boundaryClosed) {
        double[] flows=start.clone();var pipe=graph.pipes().get(changed);var mode=modes.get(changed);
        if(mode==FlowControl.Mode.VALVE_REGULATING&&pipe.control() instanceof FlowControl.Valve valve&&!valve.pressureControl())
            flows[changed]=valve.targetMassFlow(PortStreams.endDensity(model,seeds.get(pipe.first()),pipe.firstPort(),pipe.volume()));
        else if(start[changed]==0) {
            var a=graph.reservoirs().get(pipe.first());var b=graph.reservoirs().get(pipe.second());
            double own=solver.lawFlow(graph,pipe,PortStreams.endPressure(model,a,pipe.firstPort(),seeds.get(pipe.first())),PortStreams.endPressure(model,b,pipe.secondPort(),seeds.get(pipe.second())));
            flows[changed]=boundaryAllowed(graph,pipe,own)?own:0;
        }
        if(flows[changed]==start[changed])return flows;
        int[][] nodeEdges=incidence(graph);boolean[] set=new boolean[flows.length];set[changed]=true;
        for(boolean moved=true;moved;) {
            moved=false;
            for(int node=0;node<nodeEdges.length;node++) {
                var reservoir=graph.reservoirs().get(node);if(!reservoir.junction()||reservoir.fixed())continue;
                int free=-1,open=0;boolean reached=false;double in=0;
                for(int edge:nodeEdges[node]) {
                    var p=graph.pipes().get(edge);if(p.first()==p.second())continue;
                    reached|=set[edge];
                    if(!set[edge]&&!boundaryClosed[edge]&&modes.get(edge)!=FlowControl.Mode.CLOSED){free=edge;open++;continue;}
                    in+=p.second()==node?flows[edge]:-flows[edge];
                }
                if(!reached||open!=1)continue;
                var p=graph.pipes().get(free);double q=p.second()==node?-in:in;
                flows[free]=boundaryAllowed(graph,p,q)?q:0;set[free]=true;moved=true;
            }
        }
        return flows;
    }
    /** {@link #arrivingPhases} at the law flows {@code flows}; {@code vesselsOnly} leaves the junctions, for a converged pass
     * whose junctions are solved; {@code seeds} itself where nothing is laid out. A connection the pass drew phases on
     * ({@code draws}, {@link StepEquations#draws}) delivers its drawn stream ({@link PortStreams#drawnStream}), what the booking books;
     * any other the stream of its end at a vanishing flow. The junctions {@link #flashSeeds} restated in the result travel
     * with it ({@link Seeded}). */
    Seeded arrivingPhases(PassiveNetwork graph,List<FluidThermodynamics.State> seeds,double[] flows,double[][] draws,boolean vesselsOnly,List<FlowControl.Mode> modes,
                                  boolean[] boundaryClosed,double dt,Runnable checkpoint) {
        return arrivingPhases(graph,graph,seeds,flows,draws,vesselsOnly,false,modes,boundaryClosed,dt,checkpoint);
    }
    /** {@link #arrivingPhases}, a take billed to the roots as {@code payers} holds them (the solve's own nodes, {@link #bill}). */
    Seeded arrivingPhases(PassiveNetwork graph,PassiveNetwork payers,List<FluidThermodynamics.State> seeds,double[] flows,double[][] draws,boolean vesselsOnly,List<FlowControl.Mode> modes,
                                  boolean[] boundaryClosed,double dt,Runnable checkpoint) {
        return arrivingPhases(graph,payers,seeds,flows,draws,vesselsOnly,false,modes,boundaryClosed,dt,checkpoint);
    }
    /** {@link #arrivingPhases}; {@code solveSeed} where {@code seeds} are the solve's first ({@link #initialPhaseSeeds}), the
     * balance's restatement among them ({@link #stocked}); a later pass's seeds are its own states. */
    private Seeded arrivingPhases(PassiveNetwork graph,PassiveNetwork payers,List<FluidThermodynamics.State> seeds,double[] flows,double[][] draws,boolean vesselsOnly,boolean solveSeed,
                                  List<FlowControl.Mode> modes,boolean[] boundaryClosed,double dt,Runnable checkpoint) {
        int nodes=graph.reservoirs().size();
        List<FluidThermodynamics.State> result=null;
        // The junctions still on their placeholder ({@link #taken}), and the nodes as they stand once one has taken what
        // reached it (null while none has).
        boolean[] guess=new boolean[nodes];for(int j=0;j<nodes;j++){var node=graph.reservoirs().get(j);guess[j]=node.junction()&&!node.fixed()&&node.inventory().placeholder();}
        List<PassiveNetwork.Reservoir> laid=null;
        // The takes in the order they were taken, and what each took from which donor (the bill's arrivals, {@link #bill}).
        List<Integer> order=new ArrayList<>();Map<Integer,List<Arrival>> arrivals=new HashMap<>();
        for(int round=0;round<=nodes;round++) {
            boolean changed=false;
            for(int j=0;j<nodes;j++) {
                var node=graph.reservoirs().get(j);var current=result==null?seeds:result;
                // A placeholder takes what first reaches it, and is then that arrival; one nothing reaches keeps its layout. A
                // converged pass's flows reach it too ({@code vesselsOnly}): a step's start flows may bring it nothing (the
                // line behind a pump that starts in the step) while the pass's own flows fill it.
                if(node.inventory().placeholder()) {
                    if(!guess[j])continue;
                    var used=new ArrayList<Arrival>();
                    var taken=taken(graph,j,current.get(j),current,flows,draws,guess,dt,checkpoint,used);if(taken==null)continue;
                    order.add(j);arrivals.put(j,used);
                    if(laid==null)laid=new ArrayList<>(graph.reservoirs());
                    if(result==null)result=new ArrayList<>(seeds);
                    laid.set(j,taken);result.set(j,taken.state());guess[j]=false;changed=true;continue;
                }
                boolean empty=holdsNoFluidVessel(node);if(!(node.junction()&&!node.fixed()&&!vesselsOnly||empty))continue;
                var seed=current.get(j);
                if(empty&&!dry(node,seed))continue;
                double[] n=node.inventory().moles().clone();double heldMass=solver.molarMass(n),mass=heldMass,weighted=heldMass*node.state().temperature(),heat=0;boolean arrives=false;
                for(int edge=0;edge<flows.length;edge++) {
                    var pipe=graph.pipes().get(edge);double flow=flows[edge];
                    if(!(Math.abs(flow)>0)||(flow>=0?pipe.second():pipe.first())!=j||!boundaryAllowed(graph,pipe,flow))continue;
                    // A placeholder holds the ambient, never a fluid (D55): it sends nothing until it has taken what reaches it.
                    int donor=flow>=0?pipe.first():pipe.second();if(guess[donor])continue;var stream=current.get(donor);var port=pipe.drawPort(flow);
                    var rates=draws==null?null:draws[edge];var drawn=rates==null?null:PortStreams.drawnStream(model,rates,stream,graph.reservoirs().get(donor).state());
                    double rate=Math.abs(transported(graph,pipe,flow)),delivered=dt*rate,streamMass=drawn!=null?1:PortStreams.endMass(model,stream,port,pipe.volume());double[] moles=drawn!=null?drawn:PortStreams.endMoles(model,stream,port,pipe.volume());
                    for(int c=0;c<n.length;c++)n[c]+=delivered*moles[c]/streamMass;
                    var through=solver.delivered(graph,pipe,drawn!=null?drawn[n.length]:PortStreams.endSpecificEnthalpy(model,stream,port,pipe.volume()),stream.temperature(),Math.copySign(rate,flow),checkpoint);
                    mass+=delivered;weighted+=delivered*through[1];arrives=true;
                    heat+=delivered*through[0];
                }
                if(empty) {
                    if(!arrives||!(mass>0))continue;
                    FluidThermodynamics.State delivered;
                    try{delivered=model.folded(model.flashTP(weighted/mass,PhaseLayout.AMBIENT_PRESSURE,n,checkpoint),false);}
                    catch(com.wormzjl.icheme.science.fluid.thermo.ThermoHold outside){continue;}
                    // What arrives may itself be nothing at the bag's resolution: the vessel then stays dry.
                    if(PhaseLayout.bagVolume(delivered,node.inventory().wallCapacity())<=HOLDS_NOTHING*node.inventory().volume())continue;
                    var own=emptyBagSplit(node,weighted/mass,n,heat,checkpoint);
                    if(result==null)result=new ArrayList<>(seeds);
                    var arrived=own==null?delivered:own;var held=node.inventory().solids();
                    result.set(j,held.empty()?arrived:arrived.withSolids(held));changed=true;continue;
                }
                // Where nothing arrives the mixture is the stock alone, which the seed must hold as well.
                if(!(heldMass>0))continue;
                // The stock as the junction's rows mix it (D46): the buffer's amounts and its energy field (enthalpy form), fluid only.
                var buffer=node.inventory();var at=node.state();
                double stock=buffer.internalEnergy()-buffer.solids().moments().enthalpy(at.temperature(),at.pressure());
                double scale=seed.mass()/mass,enthalpy=(stock+heat)*scale;
                for(int c=0;c<n.length;c++)n[c]*=scale;
                FluidThermodynamics.State engine;
                try{var split=model.equilibriumPH(weighted/mass,seed.pressure(),enthalpy,n,checkpoint);engine=split!=null?split:model.flashTP(weighted/mass,seed.pressure(),n,checkpoint);}
                catch(com.wormzjl.icheme.science.fluid.thermo.ThermoHold outside){continue;}
                // A cold solve's seed is the balance's upwind mixture (balanceStart), right for a junction the step flushes. One
                // that keeps at least half its stock over the step is stated by that stock: its seed is the stock's mixture
                // whatever it is laid out for (stocked).
                boolean stocked=solveSeed&&stocked(j,seed,seeds,heldMass,mass);
                if(!stocked&&laidOutFor(phaseCode(model.folded(engine,true)),phaseCode(seed)))continue;
                // The engine's answer is the start of the junction's own split, not its verdict (D26): its rows decide the phase.
                var own=StepPhaseRules.junctionSplit(model,n,enthalpy,solver.molarMass(n),seed.pressure(),engine,checkpoint);
                if(own==null)continue;
                var mixture=model.folded(own,true);
                if(!stocked&&laidOutFor(phaseCode(mixture),phaseCode(seed)))continue;
                if(result==null)result=new ArrayList<>(seeds);
                result.set(j,mixture.withSolidState(seed.solids(),seed.solidMoments()));changed=true;
            }
            if(!changed)break;
        }
        if(result==null)return new Seeded(seeds,null);
        if(laid==null)return flashSeeds(graph,modes,boundaryClosed,seeds,result,checkpoint);
        var restated=PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(laid,graph.pipes(),graph.scheduledTransfers()),model);
        var bill=bill(graph,payers,restated,order,arrivals,result,flows,draws,checkpoint);
        for(int j:bill.untaken())result.set(j,seeds.get(j));
        if(bill.untaken().size()==order.size()) {
            // Every take given back: the seeds are what they would have been had none been taken, the same list where nothing
            // else changed (a pass that reads them as a change would solve its own key again, an active-set cycle).
            boolean same=true;for(int j=0;j<nodes&&same;j++)same=result.get(j)==seeds.get(j);
            return same?new Seeded(seeds,null):flashSeeds(graph,modes,boundaryClosed,seeds,result,checkpoint);
        }
        // A vessel that paid starts the pass from its closed state, so its phases follow what it holds after the bill.
        for(var payer:bill.payers().entrySet())result.set(payer.getKey(),payer.getValue().state());
        var seeded=flashSeeds(bill.graph(),modes,boundaryClosed,seeds,result,checkpoint);
        return new Seeded(seeded.states(),seeded.flashRestated(),bill.graph(),bill.payers(),bill.records());
    }
    /** What a placeholder took through one connection ({@link #taken}): the connection, its donor, the mass it delivered over
     * dt and the stream's amounts per kilogram (mol/kg, fluid only). */
    record Arrival(int edge,int donor,double delivered,double[] perKg){}
    /** The least buffer a take writes, kg (Route D, D5): an unsized junction (no amounts, no energy) is minted free at the
     * next solve's entry ({@link PassiveNetwork#sizeJunctionHoldups}), so a placeholder whose root can pay less stays one. */
    static final double TAKE_FLOOR=1e-3;
    /** The most of what a vessel holds, per component, that one restatement's takes bill it (Route D, D5). */
    static final double TAKE_SHARE=.5;
    /**
     * What one restatement's takes bill (Route D, the owner's "Build donor pays" of 2026-11-29, batch
     * 2026-11-27-port-lines-and-desalter-unit, DONOR_PAYS_PLAN.md D2 to D7): {@code graph} with every placeholder it took
     * holding its buffer, the vessels that pay restated at what they hold after the bill ({@code payers}, by node), and the
     * take's boundary records: each fixed root's (an {@link ConservativeTransport.BoundaryTransfer.Kind#EXCHANGE}, as its own
     * outflow is booked), each vessel root's bag work, and each placeholder's ambient leaving at the junction
     * ({@link ConservativeTransport.BoundaryTransfer.Kind#FLUSH}). {@code untaken}: the placeholders it gave back (no root, a
     * root that cannot pay {@link #TAKE_FLOOR}, a vessel root that does not close).
     */
    record Bill(PassiveNetwork graph,Map<Integer,PassiveNetwork.Reservoir> payers,List<ConservativeTransport.BoundaryTransfer> records,Set<Integer> untaken){}
    /**
     * Bills the takes of one restatement ({@code order}, with the arrivals {@link #taken} summed) to their roots (D2): a
     * donor that is a vessel or a fixed node (as {@code payers} holds it, so a vessel a pass stands as an emptying junction is
     * still a vessel) is a root at its share of what arrived; a junction taken earlier in this restatement passes on its
     * roots at that share; an ordinary junction, whose buffer is pinned, is walked back along its inflows at {@code flows}
     * ({@link #walk}). Each take's buffer is what its roots' streams bring per kilogram (D3), at the mint's mass and energy
     * field ({@code restated}, the state it took), and its roots pay exactly that (D4). A vessel root pays at most
     * {@link #TAKE_SHARE} of each component it holds: one factor scales every buffer billed to it, and where its closure at
     * what it then holds fails the factor halves, at most three times, after which those placeholders are not taken (D5). A
     * buffer below {@link #TAKE_FLOOR} is not taken, nor is one that took from a placeholder given back.
     */
    private Bill bill(PassiveNetwork graph,PassiveNetwork payers,PassiveNetwork restated,List<Integer> order,Map<Integer,List<Arrival>> arrivals,
                      List<FluidThermodynamics.State> current,double[] flows,double[][] draws,Runnable checkpoint) {
        int nodes=graph.reservoirs().size(),components=graph.reservoirs().get(0).inventory().moles().length;
        var out=new HashSet<Integer>();double[] scale=new double[nodes];for(int j:order)scale[j]=1;int[] halvings=new int[nodes];
        double[] mass=new double[nodes],energy=new double[nodes];
        for(int j:order){mass[j]=PassiveNetwork.bufferMass(restated.reservoirs().get(j),model);energy[j]=restated.reservoirs().get(j).inventory().internalEnergy();}
        Map<Integer,Map<Integer,double[]>> roots;Map<Integer,FluidThermodynamics.State> closedStates;Map<Integer,PassiveNetwork.Inventory> closedInventories;Map<Integer,Double> works;
        while(true) {
            checkpoint.run();
            roots=new HashMap<>();boolean gave=false;
            for(int j:order){if(out.contains(j))continue;var r=rootsOf(graph,payers,j,arrivals.get(j),roots,out,current,flows,draws);if(r==null){out.add(j);gave=true;}else roots.put(j,r);}
            if(gave)continue;
            // D5: each vessel root's cap, one factor for every buffer billed to it.
            for(int r=0;r<nodes;r++) {
                var payer=payers.reservoirs().get(r);if(payer.fixed()||payer.kind()!=PassiveNetwork.NodeKind.RESERVOIR)continue;
                double[] full=new double[components];boolean billed=false;
                for(int j:order)if(!out.contains(j)&&roots.get(j).containsKey(r)){billed=true;var v=roots.get(j).get(r);for(int c=0;c<components;c++)full[c]+=mass[j]*v[1+c];}
                if(!billed)continue;
                double cap=1;var held=payer.inventory().moles();for(int c=0;c<components;c++)if(full[c]>0)cap=Math.min(cap,TAKE_SHARE*held[c]/full[c]);
                for(int j:order)if(!out.contains(j)&&roots.get(j).containsKey(r))scale[j]=Math.min(scale[j],cap);
            }
            for(int j:order)if(!out.contains(j)&&!(scale[j]*mass[j]>=TAKE_FLOOR)){out.add(j);gave=true;}
            if(gave)continue;
            // D6: each vessel root closed at what it holds after the bill.
            closedStates=new HashMap<>();closedInventories=new HashMap<>();works=new HashMap<>();Set<Integer> failed=new HashSet<>();
            for(int r=0;r<nodes;r++) {
                var payer=payers.reservoirs().get(r);if(payer.fixed()||payer.kind()!=PassiveNetwork.NodeKind.RESERVOIR)continue;
                double[] moles=payer.inventory().moles();double billEnergy=0;boolean billed=false;
                for(int j:order)if(!out.contains(j)&&roots.get(j).containsKey(r)){billed=true;var v=roots.get(j).get(r);for(int c=0;c<components;c++)moles[c]-=scale[j]*mass[j]*v[1+c];billEnergy+=scale[j]*energy[j]*v[0];}
                if(!billed)continue;
                for(int c=0;c<components;c++)if(moles[c]<0)moles[c]=0;
                var booked=payer.inventory().with(moles,payer.inventory().internalEnergy()-billEnergy,payer.inventory().solids());
                try {
                    var closed=ConservativeTransport.closeVessel(model,payer,payer.state(),booked,null,false,checkpoint);
                    closedStates.put(r,closed.state());closedInventories.put(r,booked.with(moles,booked.internalEnergy()-closed.work(),booked.solids()));works.put(r,closed.work());
                } catch(com.wormzjl.icheme.science.fluid.solver.SparseNewton.Nonconvergence|IllegalArgumentException refused){failed.add(r);}
            }
            if(failed.isEmpty())break;
            for(int r:failed) {
                boolean halve=halvings[r]<3;halvings[r]++;
                for(int j:order)if(!out.contains(j)&&roots.get(j).containsKey(r)){if(halve)scale[j]/=2;else out.add(j);}
            }
        }
        // The graph: each take's buffer at its scale, each one given back as it stood; the records.
        var nodesOut=new ArrayList<>(restated.reservoirs());var records=new ArrayList<ConservativeTransport.BoundaryTransfer>();
        double[][] fixedMoles=new double[nodes][];double[] fixedEnergy=new double[nodes];
        for(int j:order) {
            if(out.contains(j)){nodesOut.set(j,graph.reservoirs().get(j));continue;}
            double[] moles=new double[components];
            for(var root:roots.get(j).entrySet()) {
                var v=root.getValue();int r=root.getKey();
                for(int c=0;c<components;c++)moles[c]+=scale[j]*mass[j]*v[1+c];
                if(payers.reservoirs().get(r).fixed()) {
                    if(fixedMoles[r]==null)fixedMoles[r]=new double[components];
                    for(int c=0;c<components;c++)fixedMoles[r][c]+=scale[j]*mass[j]*v[1+c];fixedEnergy[r]+=scale[j]*energy[j]*v[0];
                }
            }
            var node=restated.reservoirs().get(j);
            nodesOut.set(j,new PassiveNetwork.Reservoir(node.id(),node.elevation(),node.state(),node.kind(),node.inventory().with(moles,scale[j]*energy[j],SolidInventory.EMPTY)));
            // D7: what the placeholder held, its ambient, leaves at the junction (a one-time flush of a node's gas).
            var held=graph.reservoirs().get(j).inventory();var gone=held.moles();for(int c=0;c<components;c++)gone[c]=-gone[c];
            records.add(new ConservativeTransport.BoundaryTransfer(node.id(),gone,-held.internalEnergy(),held.solids(),held.solids().empty()?0:-1,ConservativeTransport.BoundaryTransfer.Kind.FLUSH));
        }
        for(int r=0;r<nodes;r++)if(fixedMoles[r]!=null)records.add(new ConservativeTransport.BoundaryTransfer(payers.reservoirs().get(r).id(),fixedMoles[r],fixedEnergy[r]));
        var payersOut=new HashMap<Integer,PassiveNetwork.Reservoir>();
        for(var closed:closedStates.entrySet()) {
            int r=closed.getKey();var payer=payers.reservoirs().get(r);
            payersOut.put(r,new PassiveNetwork.Reservoir(payer.id(),payer.elevation(),closed.getValue(),payer.kind(),closedInventories.get(r)));
            double work=works.get(r);if(work!=0)records.add(new ConservativeTransport.BoundaryTransfer(payer.id(),new double[components],-work));
        }
        return new Bill(new PassiveNetwork(nodesOut,restated.pipes(),restated.scheduledTransfers()),payersOut,records,out);
    }
    /** What a vessel root's stream brings per kilogram of the components it holds ({@code perKg} from {@code from}): a seed's
     * trace of a component the vessel holds none of is no bill on it (D3); a fixed root's as it is. */
    private static double[] owned(PassiveNetwork payers,int d,double[] perKg,int from,int components) {
        var node=payers.reservoirs().get(d);double[] own=new double[from+components];System.arraycopy(perKg,0,own,0,from+components);
        if(node.fixed())return own;
        var held=node.inventory().moles();for(int c=0;c<components;c++)if(!(held[c]>0))own[from+c]=0;
        return own;
    }
    /** Whether node {@code d}, as {@code payers} holds it, pays for a take: a vessel or a fixed node (D2). */
    private static boolean payer(PassiveNetwork payers,int d){var node=payers.reservoirs().get(d);return node.fixed()||node.kind()==PassiveNetwork.NodeKind.RESERVOIR;}
    /** Adds a root's {@code share} and {@code factor} times the amounts per kilogram {@code perKg} (offset by {@code from}). */
    private static void add(Map<Integer,double[]> roots,int root,double share,double[] perKg,int from,double factor,int components) {
        var v=roots.computeIfAbsent(root,k->new double[1+components]);v[0]+=share;for(int c=0;c<components;c++)v[1+c]+=factor*perKg[from+c];
    }
    /** Take {@code j}'s roots (D2): per root, its share of the buffer [0] and what it brings per kilogram of the buffer [1..];
     * null where none is found or where it took from a placeholder given back. */
    private Map<Integer,double[]> rootsOf(PassiveNetwork graph,PassiveNetwork payers,int j,List<Arrival> arrivals,Map<Integer,Map<Integer,double[]>> roots,Set<Integer> out,
                                         List<FluidThermodynamics.State> current,double[] flows,double[][] draws) {
        int components=graph.reservoirs().get(0).inventory().moles().length;double mass=0;for(var a:arrivals)mass+=a.delivered();
        var found=new LinkedHashMap<Integer,double[]>();
        for(var a:arrivals) {
            double x=a.delivered()/mass;int d=a.donor();
            if(out.contains(d))return null;
            if(payer(payers,d))add(found,d,x,owned(payers,d,a.perKg(),0,components),0,x,components);
            else if(roots.containsKey(d)){for(var e:roots.get(d).entrySet())add(found,e.getKey(),x*e.getValue()[0],e.getValue(),1,x,components);}
            else if(graph.reservoirs().get(d).junction()) {
                var visited=new HashSet<Integer>();visited.add(j);visited.add(d);
                var walked=walk(graph,payers,d,visited,roots,out,current,flows,draws);
                if(walked!=null)for(var e:walked.entrySet())add(found,e.getKey(),x*e.getValue()[0],e.getValue(),1,x,components);
            }
        }
        double total=0;for(var v:found.values())total+=v[0];
        if(!(total>0))return null;
        for(var v:found.values())for(int k=0;k<v.length;k++)v[k]/=total;
        return found;
    }
    /** An ordinary junction {@code k}'s roots (D2): its inflows at {@code flows}, shares by transported rate, a payer's stream
     * per kilogram as it leaves the payer, recursively through junctions not yet {@code visited}; a placeholder gives nothing.
     * Null where none is found. */
    private Map<Integer,double[]> walk(PassiveNetwork graph,PassiveNetwork payers,int k,Set<Integer> visited,Map<Integer,Map<Integer,double[]>> roots,Set<Integer> out,
                                       List<FluidThermodynamics.State> current,double[] flows,double[][] draws) {
        int components=graph.reservoirs().get(0).inventory().moles().length;
        var edges=new ArrayList<Integer>();double rates=0;
        for(int edge=0;edge<flows.length;edge++) {
            var pipe=graph.pipes().get(edge);double flow=flows[edge];
            if(!(Math.abs(flow)>=ARRIVES)||(flow>=0?pipe.second():pipe.first())!=k||!boundaryAllowed(graph,pipe,flow))continue;
            edges.add(edge);rates+=Math.abs(transported(graph,pipe,flow));
        }
        if(!(rates>0))return null;
        var found=new LinkedHashMap<Integer,double[]>();
        for(int edge:edges) {
            var pipe=graph.pipes().get(edge);double flow=flows[edge];int d=flow>=0?pipe.first():pipe.second();
            double x=Math.abs(transported(graph,pipe,flow))/rates;
            if(out.contains(d))continue;
            if(payer(payers,d))add(found,d,x,owned(payers,d,perKg(graph,edge,d,current,flows,draws),0,components),0,x,components);
            else if(roots.containsKey(d)){for(var e:roots.get(d).entrySet())add(found,e.getKey(),x*e.getValue()[0],e.getValue(),1,x,components);}
            else if(graph.reservoirs().get(d).junction()&&!graph.reservoirs().get(d).inventory().placeholder()&&visited.add(d)) {
                var walked=walk(graph,payers,d,visited,roots,out,current,flows,draws);
                if(walked!=null)for(var e:walked.entrySet())add(found,e.getKey(),x*e.getValue()[0],e.getValue(),1,x,components);
            }
        }
        return found.isEmpty()?null:found;
    }
    /** The amounts per kilogram (mol/kg) of the stream connection {@code edge} draws from donor {@code d} at {@code flows},
     * as {@link #taken} reads it. */
    private double[] perKg(PassiveNetwork graph,int edge,int d,List<FluidThermodynamics.State> current,double[] flows,double[][] draws) {
        var pipe=graph.pipes().get(edge);double flow=flows[edge];int components=graph.reservoirs().get(0).inventory().moles().length;
        var stream=current.get(d);var port=pipe.drawPort(flow);
        var rates=draws==null?null:draws[edge];var drawn=rates==null?null:PortStreams.drawnStream(model,rates,stream,graph.reservoirs().get(d).state());
        double streamMass=drawn!=null?1:PortStreams.endMass(model,stream,port,pipe.volume());double[] moles=drawn!=null?drawn:PortStreams.endMoles(model,stream,port,pipe.volume());
        double[] perKg=new double[components];for(int c=0;c<components;c++)perKg[c]=moles[c]/streamMass;
        return perKg;
    }
    /** The least flow, kg/s, that brings something to a placeholder ({@link #taken}): a flow below it is still, as a fired
     * coil's ({@code FiredHeaters.STILL}) and a flare's ({@code Flares.NO_FLOW}). A shut line's start flows stand at 1e-33 to
     * 1e-9 kg/s of rounding (run 47 of batch 2026-11-24-test-world-desalter). */
    static final double ARRIVES=1e-6;
    /**
     * Junction {@code j}, a placeholder ({@link PassiveNetwork.Inventory#withPlaceholder}), as what reaches it at
     * {@code flows} (owner, 2026-11-25, option (z4) of batch 2026-11-24-test-world-desalter, the owner's "no nitrogen"):
     * the mixture of the streams its connections deliver at {@link #ARRIVES} or more from a node that is not a placeholder
     * (in {@code guess}), split at its seed's pressure on what they bring (their composition and enthalpy, a heated
     * connection's heat included), fluid only. Its buffer is then minted on that state, unsized here and sized by the
     * mint's rule ({@link PassiveNetwork#sizeJunctionHoldups}), no longer a placeholder, and {@link #bill} books it: the
     * buffer's roots pay for it and what the placeholder held leaves at the junction (Route D). Before, the placeholder's
     * ambient nitrogen washed out into the vessel downstream (finding (N)): H-101's passes held 812 kg of it at the feed's
     * opening. {@code used} receives each connection's arrival. Null where nothing reaches it or the split fails.
     */
    private PassiveNetwork.Reservoir taken(PassiveNetwork graph,int j,FluidThermodynamics.State seed,List<FluidThermodynamics.State> current,double[] flows,
                                           double[][] draws,boolean[] guess,double dt,Runnable checkpoint,List<Arrival> used) {
        var node=graph.reservoirs().get(j);double[] n=new double[node.inventory().moles().length];double mass=0,weighted=0,enthalpy=0;
        for(int edge=0;edge<flows.length;edge++) {
            var pipe=graph.pipes().get(edge);double flow=flows[edge];
            if(!(Math.abs(flow)>=ARRIVES)||(flow>=0?pipe.second():pipe.first())!=j||!boundaryAllowed(graph,pipe,flow))continue;
            int donor=flow>=0?pipe.first():pipe.second();if(guess[donor])continue;
            var stream=current.get(donor);var port=pipe.drawPort(flow);
            var rates=draws==null?null:draws[edge];var drawn=rates==null?null:PortStreams.drawnStream(model,rates,stream,graph.reservoirs().get(donor).state());
            double rate=Math.abs(transported(graph,pipe,flow)),delivered=dt*rate,streamMass=drawn!=null?1:PortStreams.endMass(model,stream,port,pipe.volume());
            double[] moles=drawn!=null?drawn:PortStreams.endMoles(model,stream,port,pipe.volume());
            if(!(delivered>0)||!(streamMass>0))continue;
            for(int c=0;c<n.length;c++)n[c]+=delivered*moles[c]/streamMass;
            double[] perKg=new double[n.length];for(int c=0;c<n.length;c++)perKg[c]=moles[c]/streamMass;used.add(new Arrival(edge,donor,delivered,perKg));
            var through=solver.delivered(graph,pipe,drawn!=null?drawn[n.length]:PortStreams.endSpecificEnthalpy(model,stream,port,pipe.volume()),stream.temperature(),Math.copySign(rate,flow),checkpoint);
            mass+=delivered;weighted+=delivered*through[1];enthalpy+=delivered*through[0];
        }
        if(!(mass>0))return null;
        // Per kilogram of what arrives: the split does not depend on how much a step brings.
        for(int c=0;c<n.length;c++)n[c]/=mass;
        double temperature=weighted/mass,h=enthalpy/mass;
        FluidThermodynamics.State engine;
        try{var split=model.equilibriumPH(temperature,seed.pressure(),h,n,checkpoint);engine=split!=null?split:model.flashTP(temperature,seed.pressure(),n,checkpoint);}
        catch(com.wormzjl.icheme.science.fluid.thermo.ThermoHold outside){return null;}
        var own=StepPhaseRules.junctionSplit(model,n,h,solver.molarMass(n),seed.pressure(),engine,checkpoint);
        var state=model.folded(own!=null?own:engine,true);
        return new PassiveNetwork.Reservoir(node.id(),node.elevation(),state,node.kind());
    }
    /**
     * Whether junction {@code j} of a cold solve is seeded by its stock: its {@code seed} is the balance's restatement
     * ({@link BalanceStart#balanceStart}), not its own state, and the step's start flows bring it no more than it holds
     * ({@code heldMass} of the mixture's {@code mass}). The balance states a junction as the mixture of what flows through
     * it; the backward-Euler rows state it as its stock and what arrives, and where the stock outweighs the arrivals the
     * two differ by the whole stock. The level loop's outlet junction (1 kg of water with 0.15 % of nitrogen, 72 % gas by
     * volume) stood behind a shut valve; the balance seeded it as the drum's liquid with 1e-7 of its volume as gas, its
     * rows asked for the stock back, and the Newton crossed to all vapour at every step size (batch
     * 2026-11-11-aqueous-solvents, FINAL_LANE_FIXES_REVIEW.md section 3). A seed starts a pass and decides nothing.
     */
    private boolean stocked(int j,FluidThermodynamics.State seed,List<FluidThermodynamics.State> seeds,double heldMass,double mass) {
        var supplyGraph=solver.constants.supplyGraph;
        return solver.balanceLawFlows!=null&&supplyGraph!=null&&j<supplyGraph.reservoirs().size()&&seed==seeds.get(j)
                &&seed!=supplyGraph.reservoirs().get(j).state()&&heldMass>=mass-heldMass;
    }
    /**
     * Decisions D54 and D26: an empty bag's own split of what arrives over a step, the amounts {@code n} with the enthalpy
     * {@code h} they bring (J, the network's datum). The engine's PH answer at the ambient pressure holds the phases; the
     * vessel's closure from it ({@link InventoryEquilibrium#split}, the wall's work booked from a zero volume) is the
     * equilibrium of that enthalpy at the ambient while the bag is slack and of its energy at the capacity once what
     * arrives overfills it; the PH answer itself where the closure leaves nothing. {@code null} where the engine answers
     * nothing the network carries.
     */
    private FluidThermodynamics.State emptyBagSplit(PassiveNetwork.Reservoir node,double t,double[] n,double h,Runnable checkpoint) {
        try {
            var answer=model.equilibriumPH(t,PhaseLayout.AMBIENT_PRESSURE,h,n,checkpoint);
            if(answer==null)return null;
            var start=model.folded(answer,false);
            var own=InventoryEquilibrium.split(model,start,node.inventory().with(n.clone(),h,SolidInventory.EMPTY),node.inventory().emptyBag(),checkpoint);
            return own==null?start:model.folded(own,false);
        }
        catch(IllegalArgumentException refused){return null;}
    }
    /**
     * The connection flows and actuator heads a pass with this active set starts from, the whole of
     * {@link StepEquations#buildInitial}'s edge half; it lives here because {@link OneWayClosures#closeIllegalStarts} reads it before the
     * equations exist. {@code seeds} may be {@code null} before this solve has any, which only a regulating valve reads.
     * {@code passStart}: what the pass before handed this one ({@link PassStart}); {@link PassStart#NONE} for every start
     * point but a pass's own.
     */
    void startPoint(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,
                            List<PassiveNetwork.Pipe.Identity> pipeIdentities,List<FluidThermodynamics.State> seeds,
                            double[] flows,double[] heads,boolean[] headSet,PassStart passStart) {
        boolean warmFlow=graph.reservoirs().stream().anyMatch(node->node.junction()||node.fixed())
                ||graph.pipes().stream().anyMatch(pipe->phaseCode(graph.reservoirs().get(pipe.first()).state())!=phaseCode(graph.reservoirs().get(pipe.second()).state()));
        // At a job start the previous point is the committed interval's endpoint; see {@link PassiveStepSolver#replayStart}.
        boolean previousAvailable=!passStart.lawFlowsFromBalance()&&solver.carriedPoint(graph,pipeIdentities);
        // The balance's law flows ({@link BalanceStart#balanceStart}) where this point has no history to start from (a solve without a
        // carried point balances first); each connection's own law on its ends' states on an island the balance leaves alone.
        double[] estimate=warmFlow&&!previousAvailable?(solver.balanceLawFlows!=null&&solver.balanceLawFlows.length==graph.pipes().size()?solver.balanceLawFlows:solver.lawFlows(graph)):null;
        for(int i=0;i<graph.pipes().size();i++) {
            var pipe=graph.pipes().get(i);var a=graph.reservoirs().get(pipe.first());var b=graph.reservoirs().get(pipe.second());
            if(boundaryClosed[i]||modes.get(i)==FlowControl.Mode.CLOSED)continue;
            if(previousAvailable){
                // A flow the connection's boundary forbids (into a generator, out of a void, a blocked way) is no state to
                // start from, however small: the pass loop tolerates one below 1e-10 kg/s at a converged point, and carried
                // into the next step a Newton that converges without an iteration kept it there for good. It starts at rest.
                flows[i]=boundaryAllowed(graph,pipe,solver.carry.lawFlows()[i])?solver.carry.lawFlows()[i]:0;heads[i]=solver.carry.heads()[i]/1e5;headSet[i]=true;
                if(modes.get(i)==FlowControl.Mode.VALVE_REGULATING&&pipe.control() instanceof FlowControl.Valve valve&&valve.pressureControl()) {
                    double predictedDrop=a.state().pressure()-(seeds==null?a.state():seeds.get(pipe.first())).pressure();
                    if(predictedDrop>0)flows[i]*=Math.clamp((a.state().pressure()-valve.targetPressure())/predictedDrop,0,1);
                    double rho=PortStreams.endDensity(model,a.state(),pipe.firstPort(),pipe.volume());
                    double column=PortStreams.columnDensity(model,a.state(),pipe.firstPort(),pipe.volume());
                    heads[i]=(PortStreams.columnEndPressure(model,a,pipe.firstPort(),a.state(),column)-PortStreams.columnEndPressure(model,b,pipe.secondPort(),b.state(),column)
                            -column*GRAVITY*(b.elevation()-a.elevation())
                            -pipe.pressureDrop(flows[i],rho,solver.endViscosity(pipe.first(),a.state(),pipe.firstPort(),pipe.volume())))/1e5;
                }
                continue;
            }
            if(!warmFlow)continue;
            // Decision D54: a dry end gives nothing, so an estimate out of one starts at rest (A190's rule for a carried flow).
            flows[i]=outOfDryEnd(graph,pipe,estimate[i])?0:estimate[i];
        }
        if(passStart.flashRestated()!=null&&seeds!=null)restateFlashFlows(graph,modes,boundaryClosed,seeds,flows,passStart.flashRestated());
        if(!hasSolids(graph)&&graph.pipes().stream().noneMatch(pipe->pipe.filter()!=null))return;
        int nodes=graph.reservoirs().size();int[][] nodeEdges=incidence(graph);
        boolean[] known=new boolean[graph.pipes().size()];
        for(int i=0;i<known.length;i++)known[i]=boundaryClosed[i]||modes.get(i)==FlowControl.Mode.CLOSED;
        for(int pass=0;pass<known.length;pass++) {
            boolean changed=false;
            for(int node=0;node<nodes;node++)if(graph.reservoirs().get(node).junction()) {
                int missing=-1;double net=0;boolean usable=true;
                for(int edge:nodeEdges[node]) {
                    if(!known[edge]){if(missing>=0){usable=false;break;}missing=edge;continue;}
                    var pipe=graph.pipes().get(edge);double q=flows[edge];boolean receiving=node==(q>=0?pipe.second():pipe.first());
                    double factor=receiving&&pipe.filter()!=null?1-PortStreams.solidShare(model,graph.reservoirs().get(q>=0?pipe.first():pipe.second()).state(),pipe.drawPort(q),pipe.volume()):1;
                    net+=receiving?Math.abs(q)*factor:-Math.abs(q);
                }
                if(!usable||missing<0)continue;
                var pipe=graph.pipes().get(missing);double q=pipe.first()==node?net:-net;
                if(node==(q>=0?pipe.second():pipe.first())&&pipe.filter()!=null){var donor=graph.reservoirs().get(q>=0?pipe.first():pipe.second()).state();q/=Math.max(1e-12,1-PortStreams.solidShare(model,donor,pipe.drawPort(q),pipe.volume()));}
                if(boundaryAllowed(graph,pipe,q)){flows[missing]=q;known[missing]=true;changed=true;}
            }
            if(!changed)break;
        }
    }
    /** The transported flow of connection {@code pipe} for the law's flow {@code lawFlow}: its saturation at the velocity
     * cap of the end it leaves, on that end's stream ({@link PassiveStepSolver#massFlowLimit}). */
    private double transported(PassiveNetwork graph,PassiveNetwork.Pipe pipe,double lawFlow) {
        if(pipe.control() instanceof FlowControl.Mover)return lawFlow;
        var donor=graph.reservoirs().get(lawFlow>=0?pipe.first():pipe.second()).state();
        return saturated(lawFlow,solver.massFlowLimit(pipe,donor,pipe.drawPort(lawFlow)));
    }
    /** The vapour bit of {@link FluidThermodynamics#phaseBits}. */
    private static final int VAPOUR_BITS=2;
    /**
     * The seeds {@code corrected} with every junction where a vapour first appears ({@link #flashes}) seeded just under
     * the pressure its connections settle it at ({@link #settledFlash}), its connections restarted there
     * ({@link #restateFlashFlows}); {@code point} is what the seeds were formed from: a converged pass's point for the
     * phase check's proposal ({@link PassiveStepSolver#phaseCorrection}), the step's seeds for what arrives ({@link #arrivingPhases}).
     *
     * <p>A junction holds no pressure of its own; its connections set it. The pressure a vapour first appears at is the
     * answer of a layout without it. A liquid-only layout carries its outflow at a liquid's density and velocity cap, so a
     * junction that must flash is left far below its bubble pressure. With the vapour there, the outflow is the mixture's,
     * much lighter, and the junction backs up until what leaves passes what arrives. Cold fuzz seed 509: LNG at 4.34 MPa
     * and 160 K enters through 0.1 m at its cap, 311.9 kg/s. As a liquid (377 kg/m3) the junction drains to 170 kPa, a
     * tenth of its bubble pressure. As the mixture its two 0.1 m outlets pass 311.9 kg/s only at about 206 kg/m3, which it
     * is at 1.24 MPa. Seeded at 170 kPa every step stalled; seed 170 is the same at 449 kPa against 0.92 MPa.
     *
     * <p>Only a vapour appearing in a junction that held none is restated. A liquid condensing in a gas junction makes the
     * outflow heavier, and the point's own pressure is the better start (cold fuzz seed 118: 98 such proposals).
     */
    Seeded flashSeeds(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,
                              List<FluidThermodynamics.State> point,List<FluidThermodynamics.State> corrected,Runnable checkpoint) {
        List<FluidThermodynamics.State> result=null;boolean[] flashRestated=null;
        for(int j=0;j<corrected.size();j++) {
            if(!flashes(graph,point,corrected,j))continue;
            var settled=settledFlash(graph,modes,boundaryClosed,result==null?corrected:result,j,point.get(j),checkpoint);
            if(settled==null)continue;
            if(result==null)result=new ArrayList<>(corrected);
            result.set(j,settled);
            if(flashRestated==null)flashRestated=new boolean[corrected.size()];
            flashRestated[j]=true;
        }
        return new Seeded(result==null?corrected:result,flashRestated);
    }
    /**
     * The start flows of the connections of every junction {@link #flashSeeds} restated: each one's own law at the
     * seeded end pressures ({@link PassiveStepSolver#lawFlow}), nothing in a direction its boundary forbids. A carried flow belongs to the
     * pressure the junction had: cold fuzz seed 170's junction went from 450 to 674 kPa, and the pass after it stalled
     * on the hydraulic rows of its three connections.
     */
    private void restateFlashFlows(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,List<FluidThermodynamics.State> seeds,double[] flows,boolean[] flashRestated) {
        var reservoirs=new ArrayList<PassiveNetwork.Reservoir>(graph.reservoirs().size());
        for(int i=0;i<graph.reservoirs().size();i++){var r=graph.reservoirs().get(i);reservoirs.add(r.fixed()?r:new PassiveNetwork.Reservoir(r.id(),r.elevation(),seeds.get(i),r.kind(),r.inventory()));}
        var g=new PassiveNetwork(reservoirs,graph.pipes(),graph.scheduledTransfers());
        for(int e=0;e<flows.length;e++) {
            var pipe=g.pipes().get(e);
            if(!(flashRestated[pipe.first()]||flashRestated[pipe.second()])||pipe.control() instanceof FlowControl.Mover)continue;
            if(boundaryClosed[e]||modes.get(e)==FlowControl.Mode.CLOSED)continue;
            double law=solver.lawFlow(g,pipe,PortStreams.endPressure(model,g,pipe,pipe.first()),PortStreams.endPressure(model,g,pipe,pipe.second()));
            flows[e]=boundaryAllowed(g,pipe,law)?law:0;
        }
    }
    /** Whether {@code corrected} gives junction {@code j} a vapour ({@link #VAPOUR_BITS}) that {@code point} holds none of. */
    private static boolean flashes(PassiveNetwork graph,List<FluidThermodynamics.State> point,List<FluidThermodynamics.State> corrected,int j) {
        var node=graph.reservoirs().get(j);
        if(!node.junction()||node.fixed()||corrected.get(j)==point.get(j))return false;
        int before=FluidThermodynamics.phaseBits(point.get(j));
        return (before&VAPOUR_BITS)==0&&(FluidThermodynamics.phaseBits(corrected.get(j))&~before&VAPOUR_BITS)!=0;
    }
    /** The pressure ratio of the march up from the pressure a vapour appears at, and its most steps. */
    private static final double FLASH_STEP=1.5;private static final int FLASH_STEPS=12;
    /**
     * Junction {@code j}'s flashed seed under the pressure its own balance settles it at, every other node held at
     * {@code states}. The balance is where the net inflow of its connections ({@link #netInflow}) vanishes: each at its
     * own law, saturated at the cap of the end it leaves, the junction the donor of what leaves at its own split there
     * ({@link StepPhaseRules#junctionSplit}: its amounts and enthalpy, from the trial below it). The net inflow falls
     * as the pressure rises: less arrives at a smaller drive, and what leaves is denser. So the root lies above the seed's
     * pressure where the flashed junction takes in more than it passes, and below the pressure its vapour vanishes at.
     * The march goes up by {@link #FLASH_STEP} (never past the highest pressure of a neighbour) and keeps the last trial
     * that still takes in more than it passes: within one step under the root, on the side where the vapour holds.
     * At the root itself a junction that barely flashes sits just under its bubble point, and the two-phase layout ends
     * there. Cold fuzz seed 592: LNG must pass 298 kg/s through 9.8e-3 m2 of outlets at about 304 kg/m3, against 356 as a
     * liquid; the root is 1.78 MPa, the bubble point about 1.86 MPa. Every step from the root walked off to an all-vapour
     * iterate. Seeded at 1.24 MPa, the march's last trial, the island is clean in 4 266 Newton iterations (5 153 on
     * 0.10.0, whose junction stayed a liquid at 552 kPa). Null where the seed passes what arrives already, or where no
     * trial keeps the vapour.
     */
    private FluidThermodynamics.State settledFlash(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,
                                                   List<FluidThermodynamics.State> states,int j,FluidThermodynamics.State before,Runnable checkpoint) {
        var seed=states.get(j);
        if(!(netInflow(graph,modes,boundaryClosed,states,j,seed)>0))return null;
        double[] n=PhaseLayout.totalAmounts(seed);int added=FluidThermodynamics.phaseBits(seed)&~FluidThermodynamics.phaseBits(before);
        double ceiling=0;
        for(var pipe:graph.pipes())if(pipe.first()==j||pipe.second()==j){int other=pipe.first()==j?pipe.second():pipe.first();ceiling=Math.max(ceiling,states.get(other).pressure());}
        var low=seed;
        for(int k=0;k<FLASH_STEPS;k++) {
            double p=Math.min(low.pressure()*FLASH_STEP,ceiling);if(!(p>low.pressure()))break;
            var trial=flashAt(n,seed,p,low,added,checkpoint);
            if(trial==null||!(netInflow(graph,modes,boundaryClosed,states,j,trial)>0))break;
            low=trial;
        }
        return low==seed?null:low;
    }
    /** The junction's own split of {@code seed}'s amounts {@code n} and enthalpy at pressure {@code p}, from {@code start},
     * folded as the pass folds a junction; null where it fails or no longer holds the {@code added} phases. */
    private FluidThermodynamics.State flashAt(double[] n,FluidThermodynamics.State seed,double p,FluidThermodynamics.State start,int added,Runnable checkpoint) {
        FluidThermodynamics.State own;
        try{own=StepPhaseRules.junctionSplit(model,n,seed.enthalpy(),seed.mass(),p,start,checkpoint);}
        catch(com.wormzjl.icheme.science.fluid.thermo.ThermoHold outside){return null;}
        if(own==null)return null;
        var folded=model.folded(own.withSolidState(seed.solids(),seed.solidMoments()),true);
        return (FluidThermodynamics.phaseBits(folded)&added)==added?folded:null;
    }
    /**
     * The junctions a failed pass's iterate {@code iterate} drives to the floor of the numerical box with no root as a
     * liquid (batch 2026-11-26-liquid-high-point, package (c1)): each junction laid out without a vapour in {@code seeds},
     * not yet flashed in this solve ({@code flashed}), that the iterate holds within one {@link #FLASH_STEP} of
     * {@link NumericalBox#MINIMUM_PRESSURE} and below the bubble pressure of what its seed holds is seeded with its vapour
     * at the root of its own balance among the iterate's other nodes ({@link #bubbleSeed}), its connections restarted there
     * ({@link #restateFlashFlows}).
     * Null where none is. The solver asks for it last on a failed pass, where nothing else changed the pass.
     *
     * <p>A line's high point that the column of its down leg pulls below the bubble pressure has no root as a liquid: a
     * full down leg needs it below zero absolute, so the Newton drives it to the box's floor (the box refuses a state
     * below 1 Pa; the line search's last iterate stood at 1.000 to 1.229 Pa). The unit case of the batch: water lifted
     * 24 m by a pump (0.02 m3/s, 50 m) and dropped 24 m into a vessel at 1 atm. Seeded liquid at the step's start pressure
     * (105 kPa, 309 K), the top was driven to 1.0 Pa at every step size and the line search stalled; only steps short
     * enough for a 0.020 mol stock of vapour to keep the seed two-phase converged (7.4e-5 s of a 0.1 s slice in 966
     * accepted steps). With the vapour the top stands at 3179 Pa and 298.19 K, 8.7 % vapour by volume, and its down leg's
     * column at 92 % of water's: the leg runs part full. The phase check of a converged pass ({@link #flashSeeds}) never
     * ran: no pass converged.
     *
     * <p>Read at any iterate below the bubble pressure, the flash fired beside the failure: water saturated with a
     * blanket's nitrogen stands at its bubble pressure, and the blanketed drum of {@code BlanketDrainWorldTest} flashed
     * 108 times (5543 PH splits) at iterates from 1 Pa to 3 MPa with no high point, and held on its wall budget under
     * load. On the floor, 4 times (289 splits), its drain line's top once the drum ran empty.
     */
    Seeded bubbleFlashes(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,List<FluidThermodynamics.State> seeds,
                         List<FluidThermodynamics.State> iterate,boolean[] flashed,Runnable checkpoint) {
        List<FluidThermodynamics.State> result=null,around=null;boolean[] restated=null;
        for(int j=0;j<seeds.size();j++) {
            var node=graph.reservoirs().get(j);var seed=seeds.get(j);
            if(flashed[j]||!node.junction()||node.fixed()||(FluidThermodynamics.phaseBits(seed)&VAPOUR_BITS)!=0||!(seed.mass()>0))continue;
            if(!(iterate.get(j).pressure()<NumericalBox.MINIMUM_PRESSURE*FLASH_STEP))continue;
            if(around==null)around=new ArrayList<>(iterate);
            var own=bubbleSeed(graph,modes,boundaryClosed,seed,around,j,iterate.get(j).pressure(),checkpoint);
            if(own==null)continue;
            flashed[j]=true;if(result==null){result=new ArrayList<>(seeds);restated=new boolean[seeds.size()];}
            result.set(j,own);restated[j]=true;around.set(j,own);
        }
        return result==null?null:new Seeded(result,restated);
    }
    /**
     * Junction {@code j}'s seed with its vapour, where its iterate's pressure {@code at} stands within one
     * {@link #FLASH_STEP} of the box's floor and below the bubble pressure of what its seed holds; null where it does not,
     * where no split holds the vapour, or where its balance brackets no root under the bubble pressure.
     * <ul>
     * <li>The bubble pressure: the lowest pressure between {@code at} and the seed's at which the seed's amounts and
     * enthalpy, split PH, hold no vapour ({@link ReleasePressure#lowest}, the suction floor's search).</li>
     * <li>The seed: its own split ({@link #flashAt}) at the root of its own balance under the bubble pressure, every other
     * node as the failed iterate holds it ({@code around}, {@link #netInflow}): the highest pressure at which it still
     * holds the vapour and takes in more than it passes, by bisection in ln P from a low end one {@link #FLASH_STEP} under
     * the bubble pressure (marched down by it until it takes in more, never below {@code at}) up to the bubble
     * pressure.</li>
     * </ul>
     * The other nodes are the iterate's, not the pass's seeds: the line of placeholders (batch package (z4)), laid out
     * afresh on the water that reached them at the nitrogen's 635 to 730 kPa, bracketed no root on its seeds in 13 of 13
     * tries (the top takes in from both sides at any pressure under its bubble pressure) and on the iterate's other nodes
     * every time, at 3176.7 Pa; on the line built on water the two agreed within 1 Pa.
     * In pure water the root lies within 0.2 Pa of the bubble pressure. Seeded one flash step under it instead, the top
     * held 99.9 % vapour by volume; the Newton's linear model of the down leg's column is flat there, it overshot past the
     * bubble pressure, the vapour collapsed and the matrix was singular. Where the balance takes in more up to the bubble
     * pressure, its root as a liquid lies above it, and where it passes more down to {@code at}, it has none under it:
     * neither is seeded.
     */
    private FluidThermodynamics.State bubbleSeed(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,FluidThermodynamics.State seed,
                                                 List<FluidThermodynamics.State> around,int j,double at,Runnable checkpoint) {
        if(!(at<NumericalBox.MINIMUM_PRESSURE*FLASH_STEP)||!(at<seed.pressure()))return null;
        double[] n=PhaseLayout.totalAmounts(seed);double h=seed.enthalpy();
        double bubble=ReleasePressure.lowest(p->ReleasePressure.vapourVolumeShare(engineSplit(n,h,seed,p,checkpoint)),p->0,at,seed.pressure(),MoverSuction.BUBBLE_WIDTH);
        if(!(bubble<Double.POSITIVE_INFINITY))return null;
        var low=vapourAt(n,seed,Math.max(at,bubble/FLASH_STEP),checkpoint);double net=inflowAround(graph,modes,boundaryClosed,around,j,low);
        for(int k=0;k<FLASH_STEPS&&low!=null&&low.pressure()>at&&!(net>0);k++) {
            low=vapourAt(n,seed,Math.max(at,low.pressure()/FLASH_STEP),checkpoint);net=inflowAround(graph,modes,boundaryClosed,around,j,low);
        }
        if(!(net>0))return null;
        var root=low;boolean bracketed=false;double lo=low.pressure(),hi=bubble;
        for(int k=0;k<200&&hi>lo*(1+MoverSuction.BUBBLE_WIDTH);k++) {
            double mid=Math.sqrt(lo*hi);var trial=vapourAt(n,seed,mid,checkpoint);double inflow=inflowAround(graph,modes,boundaryClosed,around,j,trial);
            if(inflow>0){root=trial;lo=mid;}
            else{hi=mid;bracketed|=!Double.isNaN(inflow);}
        }
        return bracketed?root:null;
    }
    /** {@link #netInflow} of junction {@code j} stated as {@code trial} in {@code around}; NaN where {@code trial} is null
     * or a connection's law refuses the state (a rejected trial, never a hold). */
    private double inflowAround(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,List<FluidThermodynamics.State> around,int j,FluidThermodynamics.State trial) {
        if(trial==null)return Double.NaN;
        try{return netInflow(graph,modes,boundaryClosed,around,j,trial);}catch(IllegalArgumentException refused){return Double.NaN;}
    }
    /** The engine's PH split of junction {@code seed}'s amounts {@code n} and enthalpy {@code h} at {@code p}, folded as a
     * junction; null where the engine answers nothing. */
    private FluidThermodynamics.State engineSplit(double[] n,double h,FluidThermodynamics.State seed,double p,Runnable checkpoint) {
        try{var answer=model.equilibriumPH(seed.temperature(),p,h,n,checkpoint);return answer==null?null:model.folded(answer,true);}
        catch(IllegalArgumentException refused){return null;}
    }
    /** The junction's own split ({@link #flashAt}) of {@code seed}'s amounts {@code n} at {@code p}, from the engine's PH
     * answer there, holding a vapour; null where either fails or holds none. */
    private FluidThermodynamics.State vapourAt(double[] n,FluidThermodynamics.State seed,double p,Runnable checkpoint) {
        var start=engineSplit(n,seed.enthalpy(),seed,p,checkpoint);
        if(start==null||(FluidThermodynamics.phaseBits(start)&VAPOUR_BITS)==0)return null;
        try{return flashAt(n,seed,p,start,VAPOUR_BITS,checkpoint);}catch(IllegalArgumentException refused){return null;}
    }
    /** The net mass inflow (kg/s) of junction {@code j} stated as {@code trial}, every other node as {@code states}: each open
     * connection at its law's flow on those end pressures ({@link PassiveStepSolver#lawFlow}), saturated at its donor's cap
     * ({@link #transported}), nothing in a direction its boundary forbids. */
    private double netInflow(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,List<FluidThermodynamics.State> states,int j,FluidThermodynamics.State trial) {
        var reservoirs=new ArrayList<PassiveNetwork.Reservoir>(graph.reservoirs().size());
        for(int i=0;i<graph.reservoirs().size();i++){var r=graph.reservoirs().get(i);reservoirs.add(r.fixed()?r:new PassiveNetwork.Reservoir(r.id(),r.elevation(),i==j?trial:states.get(i),r.kind(),r.inventory()));}
        var g=new PassiveNetwork(reservoirs,graph.pipes(),graph.scheduledTransfers());
        double net=0;
        for(int e=0;e<g.pipes().size();e++) {
            var pipe=g.pipes().get(e);if(pipe.first()!=j&&pipe.second()!=j)continue;
            var mode=modes.get(e);
            if(boundaryClosed[e]||mode==FlowControl.Mode.CLOSED||mode==FlowControl.Mode.INLET_WRONG_PHASE)continue;
            double law=solver.lawFlow(g,pipe,PortStreams.endPressure(model,g,pipe,pipe.first()),PortStreams.endPressure(model,g,pipe,pipe.second()));
            if(!boundaryAllowed(g,pipe,law))continue;
            double q=transported(g,pipe,law);
            net+=pipe.second()==j?q:-q;
        }
        return net;
    }
    /**
     * Whether a junction seed of phase code {@code seed} is laid out for its step's mixture of code {@code mixture}
     * ({@link #arrivingPhases}): the same hydrocarbon phases, liquid and gas, and every water phase of the mixture. A pass
     * cannot empty a phase, so a hydrocarbon phase the mixture lacks counts as much as one it holds and the seed does not:
     * the balance stated four junctions as the 215.5 K CO2-rich gas and liquid delivered to them while each held 3 to 14 g
     * of warm gas (stock enthalpy -10 to +44 kJ/kg against -131 to -136), and every step down to 1.1e-6 s started in a
     * layout its answer was not in (cold fuzz seed 994, E6). Water keeps the superset: a seed's water may be the entry
     * trace of decision D10, which a mixture nothing wet reaches lacks, and dropping it left the rows without the water the
     * reconstruction then booked (bundled fuzz seed 157, E4).
     */
    private static boolean laidOutFor(int mixture,int seed){return (mixture&2)==(seed&2)&&Integer.bitCount(mixture&5)==Integer.bitCount(seed&5);}
}
