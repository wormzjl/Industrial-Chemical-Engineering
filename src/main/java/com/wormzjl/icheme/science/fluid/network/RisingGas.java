package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.solver.SparseNewton;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.*;

/**
 * Gas rises through a line at rest and the liquid over it comes down (batch 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md
 * section 32). A step moves one stream one way through a line, so a leg under a liquid line that was built on gas kept it: the
 * pump at its end stayed on gas.
 *
 * <p>The rule, after each accepted step: through a plain line that lets fluid by both ways, whose lower node gives gas and whose
 * higher node gives liquid, a gas bubble that fills the bore climbs at {@code U = 0.35 sqrt(g D (rho_l - rho_g) / rho_l)}
 * ({@link #CLIMB}). Where the line's own flow is slower than that, {@code rho_g A U dt} of gas goes up and the same mass of liquid comes
 * down, no more than the two nodes have. Between level nodes the gas goes to the one with the smaller share of it, until the shares
 * are equal. A line that climbs over both its ends lets nothing by, and a leg over its line keeps its gas.
 *
 * <p>Equal masses, where a real line changes equal volumes: a fitting's buffer has a fixed mass, not a volume. So a vessel gives its
 * liquid and takes gas, as in {@link StillLines}, and never its gas: a fitting sized on liquid would draw the mass of its liquid, some
 * hundred times what its line holds, and empty a drum of its gas.
 *
 * <p>A fixed node, a tower, a vessel drawn as a bulk, a fitting with solids and one whose state is what passes over its contents
 * ({@link PhaseActiveSet#apart}) take no part.
 *
 * <p>Booking: each stream takes its own amounts and its enthalpy from one node to the other, and stands in the interval's transfers as
 * the line's two directions, so the tag pass moves its contents and no meter reads it. A vessel is stated at what it then holds,
 * as a step states it; only the wall's work of one that breathes crosses the island's boundary.
 */
final class RisingGas {
    /** The climb of a long bubble in a vertical bore over {@code sqrt(g D)}: Dumitrescu 1943 (0.351), Davies and Taylor 1950 (0.328, measured 0.33 to 0.35). */
    static final double CLIMB=.35;
    /** The share of a node's volume below which its gas, its liquid or its difference from a level one is none: what a pump on 1 bar does
     * not read ({@code GasEntrainment}'s clean zone, 1.05 %). The gas a saturated liquid frees as its vessel's pressure falls stays under it. */
    static final double LEAST=.01;
    private RisingGas() {}

    /** The island after its exchanges, the streams that passed per connection and the work of its vessels' walls. */
    record Risen(PassiveNetwork graph,List<PipeTransfer> transfers,List<ConservativeTransport.BoundaryTransfer> boundaries) {}
    /** One line's exchange: the nodes by their place in the graph, what each gives, and how much of it, kg. */
    private record Due(int low,int high,FluidThermodynamics.State gas,FluidThermodynamics.State liquid,double mass) {}

    /** What passes in {@code dt} seconds after a step that ended in {@code graph} with {@code flows}, kg/s by connection; null where nothing does. */
    static Risen after(PassiveNetwork graph,double[] flows,double dt,FluidThermodynamics model,Runnable checkpoint) {
        ArrayList<PassiveNetwork.Reservoir> nodes=null;var transfers=new ArrayList<PipeTransfer>();var boundaries=new ArrayList<ConservativeTransport.BoundaryTransfer>();
        for(int e=0;e<graph.pipes().size();e++) {
            var held=nodes==null?graph.reservoirs():nodes;
            var due=due(held,graph.pipes().get(e),flows[e],dt,model);if(due==null)continue;
            checkpoint.run();
            var work=new ArrayList<ConservativeTransport.BoundaryTransfer>();
            var low=restated(held.get(due.low),due.gas,due.liquid,due.mass,model,work,checkpoint);
            var high=low==null?null:restated(held.get(due.high),due.liquid,due.gas,due.mass,model,work,checkpoint);
            if(high==null)continue;
            if(nodes==null)nodes=new ArrayList<>(graph.reservoirs());
            nodes.set(due.low,low);nodes.set(due.high,high);boundaries.addAll(work);
            var pipe=graph.pipes().get(e);boolean up=pipe.first()==due.low;
            var gas=PipeTransfer.of(pipe.id(),due.gas,due.mass,true).forward();var liquid=PipeTransfer.of(pipe.id(),due.liquid,due.mass,true).forward();
            transfers.add(new PipeTransfer(pipe.id(),up?gas:liquid,up?liquid:gas));
            SolverDiagnostics.count(SolverDiagnostics.risingGasExchanges);
        }
        return nodes==null?null:new Risen(new PassiveNetwork(nodes,graph.pipes(),graph.scheduledTransfers()),transfers,boundaries);
    }
    /** Whether gas would rise anywhere in {@code graph} with nothing flowing: such an island is not at rest. */
    static boolean due(PassiveNetwork graph,FluidThermodynamics model) {
        for(var pipe:graph.pipes())if(due(graph.reservoirs(),pipe,0,Double.POSITIVE_INFINITY,model)!=null)return true;
        return false;
    }
    private static Due due(List<PassiveNetwork.Reservoir> nodes,PassiveNetwork.Pipe pipe,double flow,double dt,FluidThermodynamics model) {
        if(!pipe.bothWays()||pipe.heat()!=null||pipe.filter()!=null)return null;
        var a=nodes.get(pipe.first());var b=nodes.get(pipe.second());
        // The cheap questions first: most lines hold one phase at both ends.
        if(!FluidThermodynamics.holdsVapor(a.state())&&!FluidThermodynamics.holdsVapor(b.state())||!FluidThermodynamics.holdsLiquid(a.state())&&!FluidThermodynamics.holdsLiquid(b.state()))return null;
        if(!takesPart(a,pipe.firstPort(),pipe,model)||!takesPart(b,pipe.secondPort(),pipe,model))return null;
        double za=height(a,b,pipe),zb=height(b,a,pipe);
        if(pipe.crest()>Math.max(za,zb))return null;
        double ga=gasShare(a),gb=gasShare(b);
        boolean level=za==zb,first=level?ga>gb:za<zb;
        int low=first?pipe.first():pipe.second(),high=first?pipe.second():pipe.first();double gl=first?ga:gb,gh=first?gb:ga;
        // One fluid over its critical temperature is no liquid that falls, whichever it is stated as.
        if(!(gl>LEAST)||!(gh<1-LEAST)||level&&!(gl-gh>LEAST)||nodes.get(high).state().dense())return null;
        var gas=given(nodes.get(low),pipe.portAt(low),pipe,FluidThermodynamics.GAS,model);var liquid=given(nodes.get(high),pipe.portAt(high),pipe,FluidThermodynamics.AQUEOUS,model);
        if(gas==null||liquid==null)return null;
        double rg=gas.mass()/gas.volume(),rl=liquid.mass()/liquid.volume();if(!(rl>rg))return null;
        double area=pipe.minimumArea(),climb=CLIMB*Math.sqrt(PassiveStepSolver.GRAVITY*Math.sqrt(4*area/Math.PI)*(rl-rg)/rl);
        if(flow!=0) {
            int from=flow>0?pipe.first():pipe.second();var end=PortEnd.of(nodes.get(from),pipe.portAt(from),pipe);
            if(Math.abs(flow)>=climb*area*PortStreams.endDensity(model,nodes.get(from).state(),end))return null;
        }
        double most=Math.min(available(nodes.get(low),gas,model),nodes.get(high).junction()?available(nodes.get(high),liquid,model):available(nodes.get(high),liquid,gas,available(nodes.get(low),gas,model)));
        if(level)most=Math.min(most,evening(nodes.get(low),nodes.get(high),gas,liquid,most,model));
        return most>0?new Due(low,high,gas,liquid,Math.min(most,rg*area*climb*dt)):null;
    }
    /** The mass, up to {@code most}, that brings the shares of gas of two level nodes together, each phase at the density it has where it comes from. */
    private static double evening(PassiveNetwork.Reservoir low,PassiveNetwork.Reservoir high,FluidThermodynamics.State gas,FluidThermodynamics.State liquid,double most,FluidThermodynamics model) {
        double g=gas.volume()/gas.mass(),l=liquid.volume()/liquid.mass(),a=volume(low,model),b=volume(high,model),x=gasShare(low)*a,y=gasShare(high)*b,from=0,to=most;
        for(int i=0;i<40;i++) {
            double m=.5*(from+to);
            if((x-m*g)/(a-m*(g-l))>(high.junction()?(y+m*g)/(b+m*(g-l)):0))from=m;else to=m;
        }
        return to;
    }
    /** What {@code node}'s contents fill at its state, m3. */
    private static double volume(PassiveNetwork.Reservoir node,FluidThermodynamics model){return mass(node,model)*node.state().volume()/node.state().mass();}
    /** Whether {@code node} may give the line one phase and take the other: a sized fitting of fluid alone, a vessel whose {@code port} draws liquid. */
    private static boolean takesPart(PassiveNetwork.Reservoir node,PassiveNetwork.PhasePort port,PassiveNetwork.Pipe pipe,FluidThermodynamics model) {
        if(node.fixed()||node.empty()||node.inventory().tower()!=null)return false;
        if(!node.junction())return node.kind()==PassiveNetwork.NodeKind.RESERVOIR&&port!=PassiveNetwork.PhasePort.BULK&&FluidThermodynamics.holdsLiquid(node.state())&&PhaseDraw.leading(model,node.state(),PortEnd.of(node,port,pipe))!=FluidThermodynamics.GAS;
        return !node.inventory().placeholder()&&node.inventory().solids().empty()&&!PassiveNetwork.unsized(node)&&!PhaseActiveSet.apart(model,node,node.state());
    }
    /** Where the line meets {@code node}: a vessel's nozzle, where the compile names one and it can only be this vessel's. */
    private static double height(PassiveNetwork.Reservoir node,PassiveNetwork.Reservoir other,PassiveNetwork.Pipe pipe) {
        return node.junction()||!other.junction()||pipe.nozzle()==PassiveNetwork.Pipe.NO_CREST?node.elevation():pipe.nozzle();
    }
    /** The gas in what {@code node} gives the line, by volume: a vessel's none. */
    private static double gasShare(PassiveNetwork.Reservoir node){return node.junction()?node.state().vaporVolume()/node.state().volume():0;}
    /** What {@code node} gives the line of its gas ({@code phase} the gas) or of its liquid, the heavier of two in a fitting; null where it gives none. */
    private static FluidThermodynamics.State given(PassiveNetwork.Reservoir node,PassiveNetwork.PhasePort port,PassiveNetwork.Pipe pipe,int phase,FluidThermodynamics model) {
        boolean gas=phase==FluidThermodynamics.GAS;
        var drawn=node.junction()?gas?PassiveNetwork.PhasePort.VAPOR:PassiveNetwork.PhasePort.BOOT_WATER:port;
        var stream=PortStreams.endStream(model,node.state(),PortEnd.of(node,drawn,pipe));
        return stream!=null&&(gas?!FluidThermodynamics.holdsLiquid(stream):!FluidThermodynamics.holdsVapor(stream))?stream:null;
    }
    /** What {@code node} holds, kg: a fitting's state is one of its fluid, at no amount of its own. */
    private static double mass(PassiveNetwork.Reservoir node,FluidThermodynamics model){return node.junction()?PassiveNetwork.bufferMass(node,model):node.state().mass();}
    /** What a fitting has of its phase {@code out}, kg, and no more of any compound than it has of that. */
    private static double available(PassiveNetwork.Reservoir node,FluidThermodynamics.State out,FluidThermodynamics model){return within(node,out,out.mass()/node.state().mass()*mass(node,model));}
    private static double within(PassiveNetwork.Reservoir node,FluidThermodynamics.State out,double most) {
        double[] own=node.inventory().moles(),gives=PhaseLayout.totalAmounts(out);
        for(int c=0;c<own.length;c++)if(gives[c]>0)most=Math.min(most,own[c]/gives[c]*out.mass());
        return most;
    }
    /** The most of its {@code liquid} a vessel gives for {@code rises} kg of {@code gas}: the parts {@link StillLines#ROOM} says of the liquid and of the space over it, and none where all that gas does not fit there. */
    private static double available(PassiveNetwork.Reservoir vessel,FluidThermodynamics.State liquid,FluidThermodynamics.State gas,double rises) {
        double space=vessel.inventory().volume()-vessel.state().condensedVolume()-vessel.inventory().solids().volume();
        if(rises*gas.volume()/gas.mass()*(gas.pressure()/vessel.state().pressure())>StillLines.ROOM*space)return 0;
        return within(vessel,liquid,StillLines.ROOM*liquid.mass());
    }
    /** {@code node} with {@code mass} of {@code in} for the same of {@code out}; null where its new state is refused. */
    private static PassiveNetwork.Reservoir restated(PassiveNetwork.Reservoir node,FluidThermodynamics.State out,FluidThermodynamics.State in,double mass,FluidThermodynamics model,
                                                     List<ConservativeTransport.BoundaryTransfer> work,Runnable checkpoint) {
        double[] own=node.inventory().moles(),gives=PhaseLayout.totalAmounts(out),takes=PhaseLayout.totalAmounts(in);double a=mass/out.mass(),b=mass/in.mass();
        // The most a fitting gives of a compound is all it has, to the last bit but one.
        for(int c=0;c<own.length;c++)own[c]=Math.max(0,own[c]-a*gives[c])+b*takes[c];
        double energy=node.inventory().internalEnergy()-a*out.enthalpy()+b*in.enthalpy();var state=node.state();
        try {
            if(node.junction()) {
                var next=model.equilibriumPH(state.temperature(),state.pressure(),energy,own.clone(),checkpoint);
                return next==null?null:new PassiveNetwork.Reservoir(node.id(),node.elevation(),next,node.kind(),node.inventory().with(own,energy,SolidInventory.EMPTY));
            }
            // As a step states a vessel ({@link ConservativeTransport}): what it holds is booked, its temperature and pressure follow.
            double capacity=node.inventory().wallCapacity(),from=PhaseLayout.bagVolume(state,capacity);var booked=node.inventory().with(own,energy,node.inventory().solids());
            var next=InventoryEquilibrium.solve(model,state,booked,from,checkpoint);double moved=PhaseLayout.bagVolume(next,capacity)-from;
            if(moved!=0) {
                double done=node.inventory().ambient()*moved;booked=booked.with(own,energy-done,node.inventory().solids());
                work.add(new ConservativeTransport.BoundaryTransfer(node.id(),new double[own.length],-done));
            }
            return new PassiveNetwork.Reservoir(node.id(),node.elevation(),next,node.kind(),booked);
        } catch(IllegalArgumentException|SparseNewton.Nonconvergence refused){return null;}
    }
}
