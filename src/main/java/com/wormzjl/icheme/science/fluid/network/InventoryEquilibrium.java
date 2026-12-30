package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.solver.*;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.thermo.ThermoHold;
import java.util.*;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/** Refreshes a derived state from conserved inventory before an interval, never inside a network residual. */
public final class InventoryEquilibrium {
    private InventoryEquilibrium() {}
    /**
     * An island after its refresh: {@code graph}, the island itself where nothing moved; {@code boundaries}, the ambient's
     * work on the bags whose crystals froze or melted (decision D54, booked at the vessel as the step's transport books
     * it); {@code converted}, whether any stock changed (a crystal froze or melted, or a stock's sizes of one solid were
     * merged), in which case the island is not at rest.
     */
    public record Refreshed(PassiveNetwork graph,List<ConservativeTransport.BoundaryTransfer> boundaries,boolean converted) {
        public Refreshed{boundaries=List.copyOf(boundaries);}
        /** A graph a run starts from as it is, booking nothing: a solid-event segment's first (its interval's start was
         * refreshed). */
        static Refreshed as(PassiveNetwork graph){return new Refreshed(graph,List.of(),false);}
    }
    /**
     * The island's states from what it holds, at an interval or solid-event segment start: each vessel's state closed to
     * its inventory ({@link #solve}), then its crystals equilibrated with its fluid ({@link VesselCrystals}, owner decision
     * D23: the one place crystal mass moves), and every stock reduced to one size per solid (D23, amended 2026-10-15:
     * {@link SolidInventory#oneSizePerSolid}): the vessels, the junction buffers and the filter cakes. A stock already
     * holding one size per solid, a vessel at its crystal equilibrium and an island of fluids only keep every bit.
     */
    public static Refreshed refresh(PassiveNetwork graph,FluidThermodynamics model,Runnable checkpoint){return refresh(graph,model,checkpoint,node->true,null);}
    /**
     * The refresh an island's rest test reads (owner decision D23 (6)): {@link #refresh} of the nodes whose stock may
     * convert ({@link #mayConvert}); every other node is left as it is, with no closure and no checkpoint. An island that
     * is not at rest completes it ({@link #completed}), so a node it leaves loses nothing. Before the free water's ice
     * (WP4) it ran on packages with crystals only; with the ice on every package, the test is the vessel's.
     */
    public static Refreshed conversions(PassiveNetwork graph,FluidThermodynamics model,Runnable checkpoint) {
        return refresh(graph,model,checkpoint,node->mayConvert(node,model),null);
    }
    /**
     * The interval start's refresh of {@code graph} after its rest test (owner decision D37, simplification S3: one
     * refresh per interval start): the nodes {@code conversions} refreshed are its own, every other vessel is restated
     * from what it holds (decision D36), so each node is closed once; its boundaries follow the conversions' own. It is
     * {@link #refresh} of {@code graph} where the conversions changed no stock (the same closures of the same states) and
     * of the conversions' graph where they did (a refreshed vessel keeps every bit).
     */
    public static Refreshed completed(PassiveNetwork graph,Refreshed conversions,FluidThermodynamics model,Runnable checkpoint) {
        return refresh(graph,model,checkpoint,node->!mayConvert(node,model),conversions);
    }
    /**
     * Whether a refresh may convert {@code node}'s stock: a vessel or junction buffer holding solids (a crystal may melt or
     * grow, a solid's sizes merge), or a vessel in which a crystal may be present ({@link VesselCrystals#competes}). A
     * vessel holding no solids converts only by a crystal forming in it: none where water is above its melting line and
     * the package's crystals above their ceiling. A fixed node never converts. A junction holding no solids does not convert
     * here: its buffer freezes only in the settle where the step refinement is exhausted ({@link JunctionCrystals#settle}).
     */
    static boolean mayConvert(PassiveNetwork.Reservoir node,FluidThermodynamics model) {
        if(node.fixed()||node.empty())return false;
        if(!node.inventory().solids().empty())return true;
        return !node.junction()&&VesselCrystals.competes(model,node.inventory(),node.state());
    }
    /** {@link #refresh} of the {@code visited} nodes of {@code graph}; every other node is {@code done}'s (or, null, the
     * graph's own), whose boundaries come first. */
    private static Refreshed refresh(PassiveNetwork graph,FluidThermodynamics model,Runnable checkpoint,Predicate<PassiveNetwork.Reservoir> visited,
                                     Refreshed done) {
        var nodes=new ArrayList<PassiveNetwork.Reservoir>();var boundaries=new ArrayList<ConservativeTransport.BoundaryTransfer>();
        var base=done==null?graph:done.graph();
        boolean changed=base!=graph,converted=false;
        if(done!=null){boundaries.addAll(done.boundaries());converted=done.converted();}
        for(int i=0;i<graph.reservoirs().size();i++) {
            var node=graph.reservoirs().get(i);
            if(!visited.test(node)){nodes.add(base.reservoirs().get(i));continue;}
            checkpoint.run();PassiveNetwork.Reservoir refreshed;
            // A committed inventory whose phases the network holds on names its node, directly or through the failed
            // closure such a hold stopped; see ThermoHold.
            try{refreshed=refresh(node,model,boundaries,checkpoint);}
            catch(com.wormzjl.icheme.science.fluid.thermo.ThermoHold hold){throw hold.at(node.id());}
            catch(SparseNewton.Nonconvergence failure){throw failure.at(node.id());}
            changed|=refreshed!=node;converted|=refreshed.inventory()!=node.inventory();nodes.add(refreshed);
        }
        var pipes=base.pipes();List<PassiveNetwork.Pipe> merged=null;
        for(int i=0;i<pipes.size();i++) {
            var filter=pipes.get(i).filter();if(filter==null)continue;
            var cake=filter.captured().oneSizePerSolid();if(cake==filter.captured())continue;
            if(merged==null)merged=new ArrayList<>(pipes);
            merged.set(i,pipes.get(i).withFilter(new InlineFilter(filter.capacity(),filter.cleanResistance(),cake,filter.energyJoule(),filter.stoppedAtCapacity())));
        }
        if(merged!=null)changed=converted=true;
        return new Refreshed(changed?new PassiveNetwork(nodes,merged==null?pipes:merged,graph.scheduledTransfers()):graph,boundaries,converted);
    }
    /** One node of {@link #refresh}; the ambient's work on a vessel whose bag moved is added to {@code boundaries}. */
    private static PassiveNetwork.Reservoir refresh(PassiveNetwork.Reservoir node,FluidThermodynamics model,List<ConservativeTransport.BoundaryTransfer> boundaries,
                                                    Runnable checkpoint) {
        if(node.fixed()||node.empty())return node;
        var inventory=node.inventory();var solids=inventory.solids().oneSizePerSolid();
        if(solids!=inventory.solids())inventory=inventory.with(inventory.moles(),inventory.internalEnergy(),solids);
        if(node.junction()) {
            // A junction's buffer is a stock of its solids; its state carries the same populations at its own amount scale.
            if(inventory==node.inventory())return node;
            var held=node.state().solids();
            var state=held.empty()?node.state():node.state().withSolids(solids.scale(held.massKg()/solids.massKg()));
            return new PassiveNetwork.Reservoir(node.id(),node.elevation(),state,node.kind(),inventory);
        }
        FluidThermodynamics.State state=null;RuntimeException unclosed=null;
        try{state=solve(model,node.state(),inventory,Double.NaN,checkpoint);}
        catch(SparseNewton.Nonconvergence|ThermoHold failure) {
            // A fluid far past a crystal's saturation (it arrived within the interval, D23 (5)) may have no fluid-only state
            // the network carries: the crystal test states the vessel from its inventory, or the failure stands. It stands
            // at once where no crystal may be present (VesselCrystals.competes): warm water holding no ice cannot freeze.
            if(!VesselCrystals.competes(model,inventory,node.state()))throw failure;
            unclosed=failure;
        }
        var settled=state!=null?VesselCrystals.settle(model,inventory,state,checkpoint):VesselCrystals.settle(model,inventory,node.state(),false,checkpoint);
        if(state==null){if(settled==null)throw unclosed;state=settled.state();}
        if(settled!=null) {
            state=settled.state();inventory=settled.inventory();
            if(settled.wallWork()!=0)boundaries.add(new ConservativeTransport.BoundaryTransfer(node.id(),new double[inventory.moles().length],settled.wallWork()));
        }
        return state==node.state()&&inventory==node.inventory()?node:new PassiveNetwork.Reservoir(node.id(),node.elevation(),state,node.kind(),inventory);
    }
    /** The state of a vessel's inventory, with the wall work of a step booked from the bag volume {@code workFrom}
     * ({@link PhaseLayout#balanceRows}; {@code NaN}: none). */
    static FluidThermodynamics.State solve(FluidThermodynamics model,FluidThermodynamics.State previous,PassiveNetwork.Inventory inventory,
                                           double workFrom,Runnable checkpoint) {
        var n=inventory.moles();if(Arrays.stream(n).sum()==0)return close(model,previous,inventory,null,workFrom,checkpoint);
        var old=PhaseLayout.totalAmounts(previous);boolean changedBasis=false;
        if(n.length!=old.length||n.length!=model.hydrocarbon.componentCount()+1)throw new IllegalArgumentException("Inventory equilibrium basis mismatch");
        for(int c=0;c<n.length;c++)changedBasis|=(n[c]==0)!=(old[c]==0)||Math.abs(n[c]-old[c])>1e-12+1e-10*Math.max(n[c],old[c]);
        // Decision D34: the phase set each pass below is laid out for has its trace phases folded; a candidate that ends
        // with a phase below the trace share is restated folded (the regime test) and its last split is folded by
        // repartition, so this energy-volume flash returns no trace phase either. Owner decision D40 A: the vessel starts
        // from its own state, an inventory that moved restated in the phases it holds (repartition), not from a TP flash of
        // its amounts at its last temperature and pressure, which ignores its volume.
        var state=(changedBasis?ConservativeTransport.repartition(model,previous,n,inventory.rigid()):model.folded(previous,false,inventory.rigid())).withSolids(inventory.solids());
        // Owner decision D59 (2): a vessel that holds no fluid at the bag's resolution holds a residue, booked exactly in its
        // inventory, and no fluid state to close: it is stated at its flash with its solids, at the temperature and pressure
        // it had. Random fuzz seed 707 booked 1e-42 mol of crude and 1e-84 mol of water vapour into an empty 1 m3 tank; the
        // closure's Newton, differencing that water with a step 1e19 times the vessel's contents, found no finite trial at
        // any step size.
        if(PassiveStepSolver.holdsNoFluid(inventory,state))return state;
        return passes(model,state,new Closure(){
            @Override public FluidThermodynamics.State close(FluidThermodynamics.State start){return InventoryEquilibrium.close(model,start,inventory,null,workFrom,checkpoint);}
            @Override public FluidThermodynamics.State laidOut(FluidThermodynamics.State start){return InventoryEquilibrium.laidOut(model,start,inventory);}
            @Override public FluidThermodynamics.State iterate(FluidThermodynamics.State start,double[] variables){return layout(model,laidOut(start),null).decode(variables,0);}
            @Override public FluidThermodynamics.State split(FluidThermodynamics.State start){return InventoryEquilibrium.split(model,start,inventory,workFrom,checkpoint);}
            @Override public boolean rigid(){return inventory.rigid();}
            @Override public boolean open(){return inventory.open();}
            @Override public FluidThermodynamics.State gasSpace(FluidThermodynamics.State start,FluidThermodynamics.State iterate){return InventoryEquilibrium.gasSpace(model,start,iterate,inventory,checkpoint);}
        },checkpoint);
    }
    /**
     * Batch 2026-11-16-solute-reaction-system, WPS-2 (owner decision D40 A amended, 2026-11-18: "A, closure stage"): the gas
     * space of a rigid vessel whose closure failed short of its wall. {@code iterate}, the failed closure's last iterate, holds
     * less than the wall's volume (its fluid and its solids, {@link FluidThermodynamics.State#volume}): the liquid no longer
     * fills the wall at any pressure the Newton reached. The seed is the vessel's own energy-volume equilibrium on the
     * inventory's targets ({@link FluidThermodynamics#equilibriumAtVolume}): its amounts, its internal energy less the solids'
     * at {@code start}'s temperature, the wall's volume less the solids', warm-started at {@code start}'s temperature and
     * pressure (never the iterate's: it stands at the pressure floor), with the inventory's solids, folded as a rigid
     * vessel's. Null where the iterate fills the wall, the equilibrium does not converge, or its answer holds no gas.
     */
    static FluidThermodynamics.State gasSpace(FluidThermodynamics model,FluidThermodynamics.State start,FluidThermodynamics.State iterate,PassiveNetwork.Inventory inventory,
                                              Runnable checkpoint) {
        double wall=PhaseLayout.capacityVolume(inventory.wallCapacity());
        if(!(iterate.volume()<wall))return null;
        var solids=inventory.solids();var moments=solids.moments();double t=start.temperature();
        FluidThermodynamics.State answer;
        try{answer=model.equilibriumAtVolume(t,start.pressure(),inventory.internalEnergy()-moments.internalEnergy(t),wall-moments.volume(),inventory.moles(),checkpoint);}
        catch(SparseNewton.Nonconvergence|IllegalArgumentException failed){return null;}
        if(answer==null)return null;
        var seed=model.folded(answer.withSolids(solids),false,true);
        return (FluidThermodynamics.phaseBits(seed)&GAS)!=0?seed:null;
    }
    /** The gas's bit among {@link FluidThermodynamics#phaseBits}. */
    private static final int GAS=2;
    /**
     * A vessel's closure in the phase layout of a state: the inner step of the pass loop ({@link #passes}). The vessel's
     * own ({@link #close}: its fluid and inert solids at what it holds), or the crystal refresh's joint closure (its fluid
     * beside its crystals, their amounts unknowns, {@code VesselCrystals}, decision D30).
     */
    interface Closure {
        /** Whether the vessel's wall is rigid (batch 2026-11-10-rigid-reservoir): its crossings hold its volume. */
        default boolean rigid(){return false;}
        /** Whether the vessel is open: its wall is never taut, so its crossings stand at its pressure, its ambient. */
        default boolean open(){return false;}
        /** The vessel closed, laid out with {@code start}'s phases ({@link #laidOut}); a {@link SparseNewton.Nonconvergence},
         * with its last iterate where it has one, where it stops short. */
        FluidThermodynamics.State close(FluidThermodynamics.State start);
        /** The layout {@link #close} solves from {@code start}: {@code start} itself, or for the vessel's own closure its
         * phases under the vanishing share folded ({@link InventoryEquilibrium#laidOut}). The pass loop keys its cycle test on it. */
        default FluidThermodynamics.State laidOut(FluidThermodynamics.State start){return start;}
        /** The fluid at {@code variables}, an iterate of {@link #close} from {@code start}, as its layout decodes it. */
        FluidThermodynamics.State iterate(FluidThermodynamics.State start,double[] variables);
        /** The vessel's own split from {@code start} (owner decision D26, {@link InventoryEquilibrium#split}): the closure;
         * {@code null} where it stops short (owner decision D40 A: a failed closure proposes nothing). */
        FluidThermodynamics.State split(FluidThermodynamics.State start);
        /** The gas space of a rigid vessel whose closure from {@code start} failed short of its wall at {@code iterate}
         * ({@link InventoryEquilibrium#gasSpace}, WPS-2); null where the closure proposes none: the crystal refresh's joint
         * closure (owner decision D40 A as it stood). */
        default FluidThermodynamics.State gasSpace(FluidThermodynamics.State start,FluidThermodynamics.State iterate){return null;}
    }
    /**
     * The vessel's equilibrium from {@code state}: {@code closure} solved in a phase layout, and the layout decided by the
     * outer phase check (owner decisions D25 and D26, {@link StepPhaseRules#phaseCheck}). A phase leaves only when
     * the closure empties it (the trace fold of its point, and the vanishing rule of owner decision D38 C: under 1e-6 of
     * the vessel's fluid amount and at a smaller share than in {@code state}); where the TP answer finds a phase missing,
     * the vessel is seeded at its own split, the closure started from the vessel's own state at the crossing (owner
     * decision D40 A), and no populated phase set is swapped for another on a TP verdict. A failed closure's last iterate
     * is no state (D28 A', D39, D40 A): it is only folded by the same two rules and proposes nothing. A phase the check
     * removed from a converged answer, or the own split refused, is not added again within this solve (A85), and a
     * layout closed twice (its regime as {@link Closure#laidOut} states it) is the cycle that refuses the solve. One rule for a vessel's own closure ({@link #solve}) and for
     * the crystal refresh's joint closure (decision D30).
     *
     * <p>D40 A amended (WPS-2, owner 2026-11-18: "A, closure stage"): a rigid vessel whose pass holds no gas, whose closure
     * failed and whose folded iterate keeps the pass's phases, while the iterate stands short of the wall, is seeded once at
     * its gas space ({@link Closure#gasSpace}): the liquid no longer fills the wall at any positive pressure (a coked tank's
     * shrink past its compressibility's margin over its bubble line), so the vessel opens a gas at its bubble pressure. Gas
     * the solve removed (the A85 record) is not seeded. One seed per solve; where the seeded passes fail too, the failure
     * that stands is the first, the closure's stall, never the cycle or the limit the seed led to.</p>
     *
     * <p>The second recorded exception (batch 2026-11-26-liquid-high-point, (c1); owner 2026-11-26: "Accept (A)", widened
     * by "Accept (A2)") is a junction's flash in the network's pass loop ({@link StartSeeds#bubbleFlashes}). It is asked
     * last on a failed pass, after the drained seeds and before the regulators. It fires only on a junction the failed
     * iterate drove below 1.5 Pa (the box's 1 Pa floor times the flash step). It seeds only at the bracketed root of the
     * junction's own balance under its bubble pressure, that balance read with the failed iterate's other nodes as they
     * stand in it (A2). The failed iterate is never a state: no node is seeded at it, and no root means no seed.</p>
     */
    static FluidThermodynamics.State passes(FluidThermodynamics model,FluidThermodynamics.State state,Closure closure,Runnable checkpoint) {
        SparseNewton.Nonconvergence[] first={null};
        try{return passes(model,state,closure,first,checkpoint);}
        catch(SparseNewton.Nonconvergence|IllegalArgumentException later){if(first[0]!=null)throw first[0];throw later;}
    }
    /** {@link #passes}; {@code first} receives the failure a gas space was seeded on. */
    private static FluidThermodynamics.State passes(FluidThermodynamics model,FluidThermodynamics.State state,Closure closure,SparseNewton.Nonconvergence[] first,Runnable checkpoint) {
        var seen=new HashSet<String>();int[] excluded={0};var from=state;
        UnaryOperator<FluidThermodynamics.State> own=closure::split;
        for(int pass=0;pass<16;pass++) {
            // The cycle is a layout the closure solves twice: keyed on what it lays out, not on the state it starts from. A
            // start whose phase lies under the vanishing share is solved without it (laidOut), so a check that seeds that
            // phase back above the share starts a layout not yet solved (hold 2056 of the test world, HOLD_2056_REVIEW.md:
            // an open naphtha tank restated with its vapour at 9.99e-7 of its moles was closed as LA, its own split seeded
            // LGA at 1.89e-6, and that seed was refused as a repeat of the start's LGA before it was closed).
            checkpoint.run();if(!seen.add(regime(closure.laidOut(state))))throw new SparseNewton.Nonconvergence("Inventory equilibrium phase cycle");
            FluidThermodynamics.State candidate;
            try{candidate=closure.close(state);}
            catch(SparseNewton.Nonconvergence failure) {
                if(failure.lastVariables()==null)throw failure;
                // Decisions D28 A', D39 and D40 A: a failed closure's last iterate is a trial layout, not a state: the phases it
                // empties are folded, and it proposes nothing (two recorded exceptions: the rigid gas space below, and a
                // junction's flash in the pass loop, StartSeeds#bubbleFlashes, batch 2026-11-26-liquid-high-point (A2)). Laid out again with the solids of the pass's state (the vessel's
                // own closure: its inventory's).
                var iterate=closure.iterate(state,failure.lastVariables());
                var checked=model.folded(iterate,false,closure.rigid(),closure.open(),from);
                if(regime(checked).equals(regime(state))) {
                    // WPS-2 (D40 A amended): a rigid vessel's liquid that no longer fills its wall opens its gas space, once.
                    var space=first[0]==null&&closure.rigid()&&(FluidThermodynamics.phaseBits(state)&GAS)==0&&(excluded[0]&GAS)==0?closure.gasSpace(state,iterate):null;
                    if(space==null)throw failure;
                    com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.count(com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.phaseSeeds);
                    first[0]=failure;state=space;continue;
                }
                // What a failed closure folds joins the A85 record (t38 form B, 2026-10-18): the check of the answer without
                // it may not propose it again within this closure, else the regime it was folded from repeats and the
                // closure refuses as a cycle before anything decided the phase (the vessel's own closure has no proposal
                // and refutation of its own; the network's pass loop decides at its level, D39 B).
                excluded[0]|=FluidThermodynamics.phaseBits(state)&~FluidThermodynamics.phaseBits(checked);
                state=checked.withSolids(state.solids());continue;
            }
            if(candidate==state)return state;
            var checked=StepPhaseRules.phaseCheck(model,candidate,false,from,excluded,0,null,own,closure.rigid(),closure.open(),checkpoint);
            if(checked!=candidate){state=checked;continue;}
            return candidate;
        }
        throw new SparseNewton.Nonconvergence("Inventory equilibrium phase limit");
    }
    /**
     * The tolerance to which a vessel's stated state matches its inventory, on the vessel's own equations (component
     * balances over the node's amount, energy, the wall; {@link PhaseLayout#wallClosure}): two orders below the step
     * Newton's 1e-9, so a lag between what a vessel holds and what its state says can never grow to the step's tolerance
     * (review "Hold class E6, grid overshoot (G2)": carried at zero iterations, it did, and the tanks of the extreme grid
     * passed their generator once it jumped). It holds the conservation rows; the equilibrium rows are held to the step's
     * tolerance ({@link #closureNorm}).
     */
    public static final double CLOSURE=1e-11;
    /**
     * The closure's measure of a residual, held to {@link #CLOSURE} (hold fix 6, 2026-11-24), by row kind in
     * {@link PhaseLayout#wallClosure}'s order: the first {@code conservation} rows ({@link PhaseLayout#conservationRows}: the
     * component balances, the energy, the wall, the solids) to {@link #CLOSURE}, which is what G2 needs, and the equilibrium
     * rows after them to the step Newton's own tolerance ({@link PassiveStepSolver#NEWTON_TOLERANCE}), weighted by
     * {@code CLOSURE / NEWTON_TOLERANCE}. A fugacity row at 1e-9 moves no quantity anything reads, and the step accepts it on
     * the same rows; at 1e-11 it lies at the difference Jacobian's floor: cold seed 629's crystal tank stood at 1.0003e-11 on
     * its second equilibrium row, every conservation row under 1e-13, its line search without descent, and the step was refused
     * twenty times down to 1e-17 s.
     */
    static double closureNorm(double[] residual,int conservation) {
        double weight=CLOSURE/PassiveStepSolver.NEWTON_TOLERANCE,maximum=0;
        for(int row=0;row<residual.length;row++) {
            double value=residual[row];if(!Double.isFinite(value))return Double.POSITIVE_INFINITY;
            maximum=Math.max(maximum,row<conservation?Math.abs(value):weight*Math.abs(value));
        }
        return maximum;
    }
    /**
     * Decision D36, G2: the vessel's state at what it holds. Its inventory (amounts, internal energy) and its capacity
     * are the conserved truth and fix temperature, pressure and volume through the equation of state and the wall
     * (decision D54, {@link PhaseLayout#wallRow}), so the energy and wall equations are solved in the phase layout of
     * {@code state} and from it, to {@link #CLOSURE}, and the result is given exactly the inventory's amounts
     * ({@link ConservativeTransport#repartition}). A state already within the closure is returned as it is (an island at
     * rest stays bit for bit). The phase set is {@code state}'s less any phase the restatement folds away (decision D34),
     * the vessel then closed again without it; whether the set holds is the caller's question. A vessel holding dry
     * solids only is at the temperature its energy gives the solids, at {@code state}'s pressure. The equilibrium it is
     * closed to is the one the step solves the vessel with: {@code support}, the frozen phase support of the step's own
     * layout for this node, or, when null, the support the next solve derives from {@code state} (closed in full
     * equilibrium instead, a crude tank at rest stood 0.71 Pa above the truncated equilibrium the step states, and the
     * gate refused every step). {@code workFrom}: the bag volume a step started from ({@link PhaseLayout#bagVolume}) when
     * {@code inventory}'s energy is the step's booked energy before the wall's work; the closed state then holds that
     * energy less {@code P_ambient (V_bag - workFrom)}. {@code NaN}: the inventory's energy is the state's.
     */
    public static FluidThermodynamics.State close(FluidThermodynamics model,FluidThermodynamics.State state,PassiveNetwork.Inventory inventory,byte[] support,
                                                  double workFrom,Runnable checkpoint) {
        var n=inventory.moles();double energy=inventory.internalEnergy(),volume=inventory.wallCapacity();
        if(Arrays.stream(n).sum()==0) {
            if(inventory.solids().empty())throw new IllegalArgumentException("Empty inventory has no initialized thermodynamic state");
            if(inventory.solids().volume()>inventory.volume())throw new IllegalArgumentException("Dry solids exceed vessel capacity");
            double temperature=com.wormzjl.icheme.science.material.SolidMaterialCatalog.SolidMaterial.REFERENCE_TEMPERATURE+energy/inventory.solids().moments().heatCapacity();
            return model.solidState(temperature,state.pressure(),inventory.solids());
        }
        state=laidOut(model,state,inventory);
        var layout=layout(model,state,support).atAmbient(inventory.ambient());var x=layout.encode(state);
        double[] residual=new double[layout.size()];layout.residual(state,n,energy,volume,workFrom,residual,0,x);
        int conservation=layout.conservationRows();
        if(closureNorm(residual,conservation)<=CLOSURE)return state;
        var solved=SparseNewton.solve(layout.wallClosure(n,energy,volume,workFrom,f->closureNorm(f,conservation)),x,new SparseNewton.Settings(SparseNewton.ITERATIONS,CLOSURE,1e-6,24),checkpoint);
        var closed=ConservativeTransport.repartition(model,layout.decode(solved.variables(),0),n,inventory.rigid());
        // The restatement applies the flash's trace-phase rule (decision D34), so a phase the closure left as a trace is
        // folded away and the vessel is closed again without it, in the folded state's own layout (decision D30). Folded
        // and only checked, a liquid-full LNG tank whose closure left its last bubble just under the trace share missed
        // its volume by that bubble (1.9e-8 against the 1e-8 check) and its step was refused at every size. A fold only
        // removes a phase, so this ends; a step whose reconstruction folded a phase is solved again from the folded state.
        if(!regime(closed).equals(regime(state))) {
            try{return close(model,closed,inventory,null,workFrom,checkpoint);}
            // Its iterate is one of the folded layout, which a caller decoding in the layout of {@code state} cannot read.
            catch(SparseNewton.Nonconvergence failure){throw new SparseNewton.Nonconvergence(failure.getMessage(),null,failure.phaseHold());}
        }
        x=layout.encode(closed);residual=new double[layout.size()];
        layout.residual(closed,n,energy,volume,workFrom,residual,0,x);
        if(norm(residual)>1e-8)throw new SparseNewton.Nonconvergence("Inventory closure does not meet full equation closure");
        return closed;
    }
    /**
     * The layout {@link #close} solves from {@code state}. A fluid phase of the start below the vanishing share of its vessel
     * ({@code FluidThermodynamics.nothing}) is below what the closure resolves: its size would be decided by rows at rounding
     * (an open tank's 2 mL bubble at its bubble point, 4e-8 of its moles, left the Newton without descent). It folds by D34's
     * rule before the layout, nothing leaving the vessel, and comes back only through the outer phase check, whose refusal of
     * a phase under the share (D39 B) is the hysteresis (batch 2026-11-16-solute-reaction-system, WPD-2). The pass loop keys
     * its cycle test on this layout ({@link Closure#laidOut}).
     */
    static FluidThermodynamics.State laidOut(FluidThermodynamics model,FluidThermodynamics.State state,PassiveNetwork.Inventory inventory) {
        int below=FluidThermodynamics.nothing(state,inventory.rigid(),inventory.open());
        return below==0?state:model.folded(state,inventory.rigid(),below);
    }
    /**
     * Owner decision D26: a vessel's own split, the seed of a phase the outer phase check adds
     * ({@link StepPhaseRules#phaseCheck}): its closure ({@link #close}) at {@code inventory}, from {@code start} (a
     * state holding the phases to lay the vessel out with), the wall's work booked from the bag volume {@code workFrom}:
     * the equilibrium of its energy and volume while the wall is taut, of its enthalpy at the ambient pressure while
     * slack. The split answers by where the closure went: a phase it drove under the trace share is not in it, and the
     * check refuses that phase for the solve, as it refuses one the closure is driving to nothing
     * ({@code FluidThermodynamics.vanishing}). {@code null} where the closure stops short of its tolerance or refuses the
     * state: a failed closure proposes nothing (owner decision D40 A; its last iterate standing as the split put all of a
     * liquid-full slush tank's 14 420 mol in the vapour slot and every later pass failed).
     */
    static FluidThermodynamics.State split(FluidThermodynamics model,FluidThermodynamics.State start,PassiveNetwork.Inventory inventory,double workFrom,
                                           Runnable checkpoint) {
        try{return close(model,start,inventory,null,workFrom,checkpoint);}
        catch(SparseNewton.Nonconvergence|IllegalArgumentException failed){return null;}
    }
    /**
     * The vessel's own layout of {@code state} under {@code support}, or under the support the model's trace truncation
     * policy gives {@code state} (what the next solve's first pass lays the vessel out with) when it is null or no longer
     * fits {@code state}: a reconstruction that folded a phase (decision D34) or restated a phase appearance as its flash
     * hands over a state the pass loop solves again, laid out from it.
     */
    private static PhaseLayout layout(FluidThermodynamics model,FluidThermodynamics.State state,byte[] support) {
        return new PhaseLayout(model,state,null,null,support!=null&&fits(support,state)?support:PhaseLayout.support(model,state,null,null));
    }
    /** Whether every component {@code state} holds has a slot under {@code support} that {@code state} holds. */
    private static boolean fits(byte[] support,FluidThermodynamics.State state) {
        double[] n=state.totals();if(support.length!=n.length)return false;
        int active=PhaseLayout.activeBits(state);
        for(int c=0;c<n.length;c++) {
            if(support[c]==0){if(n[c]>0)return false;continue;}
            if((support[c]&~active)!=0)return false;
        }
        return true;
    }
    /** The storage slots a state holds ({@link PhaseLayout#activeBits}), as a word. */
    static String regime(FluidThermodynamics.State state) {
        int bits=PhaseLayout.activeBits(state);
        return ((bits&PhaseLayout.LIQUID)!=0?"L":"")+((bits&PhaseLayout.VAPOR)!=0?"G":"")+((bits&PhaseLayout.AQUEOUS)!=0?"A":"");
    }
    private static double norm(double[] values){double maximum=0;for(double value:values){if(!Double.isFinite(value))return Double.POSITIVE_INFINITY;maximum=Math.max(maximum,Math.abs(value));}return maximum;}
}
