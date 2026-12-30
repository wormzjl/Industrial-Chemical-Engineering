package com.wormzjl.icheme.science.fluid.network;

import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.GRAVITY;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.boreArea;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.boundaryAllowed;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.cakeResistance;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.holdsNoFluid;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.incidence;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.reopenBand;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.sameStates;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.saturated;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.saturationSlope;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.scaled;
import com.wormzjl.icheme.science.fluid.diagnostics.SolveWork;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.thermo.NumericalBox;
import java.util.*;

/**
 * The balance start of a step solve (owner decision of 2026-10-19, batch 2026-10-19-junction-seeding): the quasi-steady
 * balance of the island on its start states ({@link #balanceStart}, {@link BalanceNet} with its banded solve) and the
 * mint's round 0, the supplier composition ({@link #supplierSeeds}). One per solver ({@code PassiveStepSolver.balance}),
 * built with it; a {@link BalanceNet} is built per start. It reads the solver's constants, suction readings and laws through
 * {@code solver}; it holds no state of its own (S-01, batch 2026-11-13-codebase-review, D-S4: moved out of the solver
 * with every body unchanged but its qualifiers).
 */
final class BalanceStart {
    /** The solver this start belongs to: its solve constants and the laws and suction readings the balance states. */
    private final PassiveStepSolver solver;
    /** The solver's thermodynamics, the same object. */
    private final FluidThermodynamics model;
    BalanceStart(PassiveStepSolver solver,FluidThermodynamics model){this.solver=solver;this.model=model;}
    /**
     * Composition rounds of {@link #balanceStart}, at most: the junctions' upwind mixtures at the balanced flows move their
     * densities and caps, so the balance is solved once more on them; a round that moves no junction pressure by more than
     * 1e-6 of itself ends the rounds early.
     */
    static final int BALANCE_ROUNDS=2;
    /** The balance's result for one solve: the graph with its junctions at the balanced states, the law flows of every
     * open connection at the balanced ends, the passive connections the one-way law closes, the device modes it decided, whether
     * all of it converged and which connections' and which nodes' own sets did ({@link BalanceNet#converged(int)}; {@code settled}, true at a node in no set), which junctions it stated (an unknown or an anchored one; the others keep the state they came with), and
     * the receivers of the unknowns no source drives ({@link BalanceNet#rests}), which only the mint states. */
    record Start(PassiveNetwork graph,double[] lawFlows,boolean[] closed,List<FlowControl.Mode> modes,boolean converged,boolean[] balanced,boolean[] settled,boolean[] stated,double[][] rests,double[] transported) {
        /** The rest pressure of junction {@code node} on its state {@code state} ({@link BalanceNet#rests}): its lowest receiver's
         * end pressure and the head from it, on that state's density; NaN for a junction some source drives. */
        double rest(int node,FluidThermodynamics.State state) {
            double[] at=rests[node];if(at==null)return Double.NaN;
            double rho=state.volume()>0?state.mass()/state.volume():0,z=graph.reservoirs().get(node).elevation(),rest=Double.POSITIVE_INFINITY;
            for(int k=0;k<at.length;k+=2)rest=Math.min(rest,at[k]+rho*GRAVITY*(at[k+1]-z));
            return rest>0?rest:Double.NaN;
        }
    }
    /**
     * The mint's round 0 (owner decision of 2026-10-19 on t45's trace, {@code BRANCH_SELECTION_TRACE.md}): a minted
     * junction's first state is what reaches it, decision D55's supplier composition, not the placeholder (the island's
     * lowest-id boundary state, which put crude in a nitrogen header and water in a nitrogen loop, sized buffers 38 to 570
     * times too dense, and left the balance's two rounds on an iterate the cold rate seed then froze). A supplier is a node
     * that is not a junction and holds something; a void and a dry end send nothing ({@link PassiveStepSolver#boundaryAllowed}). Each
     * supplier joined to a junction sends the stream its end draws ({@link PortStreams#endMoles}) at the flow its static drive gives
     * against the ambient ({@link #supplyFlow}); the junction is the flow-weighted mixture of what reaches it, flashed at the
     * flow-weighted pressure of its suppliers' ends ({@link #seedAt}; the ambient put a liquid CO2 let-down below its triple point): the balance solves the pressures and restates every mixture at its balanced pressure
     * ({@link BalanceNet#seeded}), so D55's pressure bisection is not needed. A junction no supplier drives into takes it hop
     * by hop from the junctions that have it (a breadth-first sweep weighted by the flow that seeded them); one neither
     * reaches takes the streams of the suppliers joined to it, one share each, and the sweep runs again. A junction no
     * source reaches keeps the state it was built with ({@link NetworkReduction#atRest}).
     *
     * <p>Nothing comes through a line that is shut ({@link DeviceModes#shut}; batch 2026-12-23-test-world-hydroprocessing, fault 24): a
     * dead branch has no flow, so it keeps what it is seeded with, and a hydrogen branch held the wash water that stood behind a shut valve.
     * Nor does the sweep go backwards through a check valve.
     *
     * <p>A mover's suction line is seeded first, from the stream it draws (owner's fix A of F2): the junctions its supply
     * walk crosses ({@link InletPhase#walk}) take the stream of the supplier the walk ends at, as that end draws it
     * ({@link PortStreams#endStream}), neither flashed nor moved. A mover's target row converts its volume flow at its suction
     * junction's density, so that junction must hold what the mover draws (a pump under a vented LNG tank kept the 298 K
     * nitrogen placeholder, 1.1 kg/m3 for 447 kg/m3, and moved 0.006 kg/s for 2.24 kg/s).
     */
    List<FluidThermodynamics.State> supplierSeeds(PassiveNetwork graph,Runnable checkpoint) {
        int nodes=graph.reservoirs().size(),count=model.hydrocarbon.componentCount()+1;
        var states=new ArrayList<FluidThermodynamics.State>(nodes);
        for(var node:graph.reservoirs())states.add(node.junction()?node.state():null);
        double[][] amounts=new double[nodes][count];double[] mass=new double[nodes],heat=new double[nodes],tLow=new double[nodes],tHigh=new double[nodes],pressureSum=new double[nodes];
        boolean[] seeded=new boolean[nodes],drawn=new boolean[nodes],shut=solver.devices.shut(graph);double[] weight=new double[nodes];
        for(int e=0;e<graph.pipes().size();e++) {
            if(!(graph.pipes().get(e).control() instanceof FlowControl.Mover))continue;
            var walk=InletPhase.walk(graph,e);
            if(walk.via()<0||graph.reservoirs().get(walk.node()).junction())continue;
            boolean supplies=true;
            for(int k=0;k<walk.links().length&&supplies;k++){var link=graph.pipes().get(walk.links()[k]);supplies=boundaryAllowed(graph,link,link.first()==walk.donors()[k]?1:-1);}
            var supplier=graph.reservoirs().get(walk.node());var last=graph.pipes().get(walk.via());
            var seed=supplies?PortStreams.endStream(model,supplier.state(),PortEnd.at(graph,last,walk.node())):null;
            if(seed==null)continue;
            double q=supplyFlow(graph,last,walk.node());if(!(q>0))q=1;
            for(int k=-1;k<walk.links().length-1;k++) {
                int j=k<0?graph.pipes().get(e).first():walk.donors()[k];
                if(seeded[j])continue;
                states.set(j,seed);seeded[j]=drawn[j]=true;weight[j]=q;
            }
        }
        for(boolean driven:new boolean[]{true,false}) {
            Arrays.fill(mass,0);Arrays.fill(heat,0);Arrays.fill(pressureSum,0);Arrays.fill(tLow,Double.POSITIVE_INFINITY);Arrays.fill(tHigh,Double.NEGATIVE_INFINITY);
            for(var row:amounts)Arrays.fill(row,0);
            for(int e=0;e<shut.length;e++)for(int end=0;end<2&&!shut[e];end++) {
                var pipe=graph.pipes().get(e);int supplier=end==0?pipe.first():pipe.second(),junction=end==0?pipe.second():pipe.first();
                var s=graph.reservoirs().get(supplier);
                // A supplier whose end is dry (one holding no fluid, dryEnd) sends nothing: both flows below are zero.
                if(!graph.reservoirs().get(junction).junction()||seeded[junction]||s.junction())continue;
                double q=driven?supplyFlow(graph,pipe,supplier):boundaryAllowed(graph,pipe,end==0?1:-1)?1:0;
                if(!(q>0))continue;
                var port=pipe.portAt(supplier);var drawnEnd=PortEnd.of(s,port,pipe);double[] n=PortStreams.endMoles(model,s.state(),drawnEnd);double m=PortStreams.endMass(model,s.state(),drawnEnd);
                for(int c=0;c<count;c++)amounts[junction][c]+=q*n[c]/m;
                var through=solver.delivered(graph,pipe,PortStreams.endSpecificEnthalpy(model,s.state(),drawnEnd),s.state().temperature(),end==0?q:-q,checkpoint);
                heat[junction]+=q*through[0];pressureSum[junction]+=q*PortStreams.endPressure(model,s,port,s.state());
                mass[junction]+=q;tLow[junction]=Math.min(tLow[junction],through[1]);tHigh[junction]=Math.max(tHigh[junction],through[1]);
            }
            // Flashed at the flow-weighted pressure of what reaches it (a liquid CO2 let-down's junction stands above the triple
            // point, not at the ambient); the balance then solves the pressure and restates the mixture there.
            for(int j=0;j<nodes;j++)if(mass[j]>0&&seedAt(states,j,amounts[j],mass[j],heat[j],tLow[j],tHigh[j],pressureSum[j]/mass[j],checkpoint)){seeded[j]=true;weight[j]=mass[j];}
            // The sweep: hop by hop from the junctions seeded so far; a vessel that holds no fluid passes it through.
            for(boolean grew=true;grew;) {
                grew=false;var next=new boolean[nodes];
                Arrays.fill(mass,0);Arrays.fill(heat,0);Arrays.fill(pressureSum,0);Arrays.fill(tLow,Double.POSITIVE_INFINITY);Arrays.fill(tHigh,Double.NEGATIVE_INFINITY);
                for(var row:amounts)Arrays.fill(row,0);
                for(int j=0;j<nodes;j++) {
                    if(!graph.reservoirs().get(j).junction()||seeded[j])continue;
                    for(int k:sweepNeighbours(graph,shut,j)) {
                        if(!seeded[k])continue;var s=states.get(k);double w=weight[k];
                        double[] n=PhaseLayout.totalAmounts(s);for(int c=0;c<count;c++)amounts[j][c]+=w*n[c]/s.mass();
                        heat[j]+=w*(s.enthalpy()/s.mass());pressureSum[j]+=w*s.pressure();mass[j]+=w;
                        tLow[j]=Math.min(tLow[j],s.temperature());tHigh[j]=Math.max(tHigh[j],s.temperature());
                    }
                }
                for(int j=0;j<nodes;j++)if(mass[j]>0&&seedAt(states,j,amounts[j],mass[j],heat[j],tLow[j],tHigh[j],pressureSum[j]/mass[j],checkpoint)){next[j]=grew=true;weight[j]=mass[j];}
                for(int j=0;j<nodes;j++)seeded[j]|=next[j];
            }
        }
        return states;
    }
    /** The junctions one hop from junction {@code j} for {@link #supplierSeeds}' sweep: joined to it by a connection that lets a flow come from them, or
     * through one or more vessels that hold no fluid ({@link PassiveStepSolver#holdsNoFluid}: none of their own to send). */
    private static List<Integer> sweepNeighbours(PassiveNetwork graph,boolean[] shut,int j) {
        var found=new ArrayList<Integer>();var seen=new HashSet<Integer>();var open=new ArrayDeque<Integer>();open.add(j);seen.add(j);
        while(!open.isEmpty()) {
            int at=open.poll();
            for(int e=0;e<shut.length;e++) {
                if(shut[e])continue;
                var pipe=graph.pipes().get(e);int other=pipe.first()==at?pipe.second():pipe.second()==at?pipe.first():-1;
                if(other<0||pipe.blocked(pipe.first()==other?1:-1)||!seen.add(other))continue;
                var node=graph.reservoirs().get(other);
                if(node.junction())found.add(other);else if(holdsNoFluid(node))open.add(other);
            }
        }
        Collections.sort(found);return found;
    }
    /** {@link #supplierSeeds}' flash of junction {@code j}'s mixture (amounts and enthalpy summed over {@code mass}) at
     * {@code pressure}, per kilogram: the temperature at which the mixture has the mixed enthalpy, bisected within 20 K of
     * its streams' temperatures inside the numerical box (no data range narrows the window, owner rule of 2026-10-16).
     * False, the junction left as it was, where a flash is refused. */
    private boolean seedAt(List<FluidThermodynamics.State> states,int j,double[] amounts,double mass,double heat,double tLow,double tHigh,double pressure,Runnable checkpoint) {
        double[] y=new double[amounts.length];for(int c=0;c<y.length;c++)y[c]=amounts[c]/mass;
        try {
            var bracket=mixingBracket(model,y,heat,mass,tLow,tHigh,pressure,checkpoint);
            states.set(j,model.flashTP(.5*(bracket[0]+bracket[1]),pressure,y.clone(),checkpoint));
        } catch(IllegalArgumentException refused){return false;} // a rejected state: the numerical box, a phase hold
        return true;
    }
    /**
     * The mixing-enthalpy bisection, the one statement of it (S-08): the temperature bracket {lower, upper} (K) within 20 K of
     * the streams' temperatures {@code tLow}, {@code tHigh}, inside the numerical box, in which the mixture {@code y} (moles per
     * kilogram) at {@code pressure} has the specific enthalpy {@code heat/mass}: 60 halvings at most, to 1e-9 K. Each reader
     * ends it its own way: {@link #seedAt} flashes the midpoint, {@link BalanceNet#mixed} the nearer side. A refused flash
     * throws through.
     */
    static double[] mixingBracket(FluidThermodynamics model,double[] y,double heat,double mass,double tLow,double tHigh,double pressure,Runnable checkpoint) {
        double lower=Math.max(tLow-20,NumericalBox.MINIMUM_TEMPERATURE),upper=Math.min(tHigh+20,NumericalBox.MAXIMUM_TEMPERATURE);
        for(int k=0;k<60&&upper-lower>1e-9;k++) {
            double t=.5*(lower+upper);var point=model.flashTP(t,pressure,y.clone(),checkpoint);
            if(point.enthalpy()/point.mass()<heat/mass)lower=t;else upper=t;
        }
        return new double[]{lower,upper};
    }
    /**
     * The flow (kg/s, at least zero) supplier {@code supplier} sends into the junction at the other end of {@code pipe}
     * before anything is solved, as {@link PassiveStepSolver#initialMassFlow} reads a connection: a mover's suction flow out of its suction
     * end; otherwise the supplier's end pressure over the ambient, less its own end's column up to the junction, through
     * the connection's loss in its end stream, capped by the velocity limit. Zero where that direction is refused.
     */
    private double supplyFlow(PassiveNetwork graph,PassiveNetwork.Pipe pipe,int supplier) {
        boolean first=pipe.first()==supplier;
        if(!boundaryAllowed(graph,pipe,first?1:-1))return 0;
        var s=graph.reservoirs().get(supplier);var port=pipe.portAt(supplier);var end=PortEnd.of(s,port,pipe);
        if(pipe.control() instanceof FlowControl.Mover pump)
            return first?Math.min(PortStreams.suctionMassFlow(model,pump.targetVolumeFlow(),s.state(),end),solver.massFlowLimit(pipe,s.state(),end)):0;
        double rho=PortStreams.endDensity(model,s.state(),end),mu=solver.endViscosity(supplier,s.state(),end);
        double drive=PortStreams.endPressure(model,s,port,s.state())-PhaseLayout.AMBIENT_PRESSURE
                -PortStreams.columnDensity(model,s.state(),end)*GRAVITY*(graph.reservoirs().get(first?pipe.second():pipe.first()).elevation()-s.elevation());
        if(!(drive>0))return 0;
        double lo=0,hi=1;while(pipe.pressureDrop(hi,rho,mu)<drive&&hi<1e6)hi*=2;
        for(int j=0;j<50;j++){double mid=(lo+hi)/2;if(pipe.pressureDrop(mid,rho,mu)>drive)hi=mid;else lo=mid;}
        return saturated((lo+hi)/2,solver.massFlowLimit(pipe,s.state(),end));
    }
    /**
     * The balance start of one solve: rounds of (1) the quasi-steady balance of the island on its start states, the
     * minimum of the co-content (every junction's net inflow zero under every connection's own law: the loss inverted on
     * the drive in the donor's column, saturated at the donor's cap, nothing in a refused direction, a mover's rise or
     * prescribed flow, a filter's cake law) and (2) each junction's state as the upwind mixture of what the balanced flows
     * deliver, flashed at its balanced pressure (PH); then the law flow of every open connection (where the balance
     * converged, its own flow before the cap at the balanced ends; else the connection's law on the restated ends) and,
     * where the balance converged, the passive connections the one-way law leaves nothing to carry. A starting point only:
     * no inventory moves. Whether it converged is asked of the coupled set a connection lies in ({@link BalanceNet#converged(int)}).
     *
     * <p>A closure is read only off ends that balance. Cold fuzz seed 654 (B): a void placed at 101.3 kPa became the only
     * outlet of a run of three junctions at 99.0 kPa that two choked lines fed 0.10 kg/s, so the run must stand just over
     * the void and discharge into it. The balance ended unconverged with those 0.10 kg/s left in the run and its last
     * iterate still at 99.0 kPa, and the one-way law read off that iterate closed the void line for the solve. The run
     * then had no outlet, only inflows deep in saturation (slope about 1e-3) set its pressure, and every pass went to 13
     * to 15 MPa.
     */
    Start balanceStart(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,boolean[] keep,Runnable checkpoint) {return balanceStart(graph,modes,boundaryClosed,keep,checkpoint,graph,-1,Double.NaN);}
    /** {@link #balanceStart} with the junctions' buffers {@code buffers}: the solve's input graph; null for the mint, which has none yet. */
    Start balanceStart(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,boolean[] keep,Runnable checkpoint,PassiveNetwork buffers) {return balanceStart(graph,modes,boundaryClosed,keep,checkpoint,buffers,-1,Double.NaN);}
    /** {@link #balanceStart} with pressure valve {@code relief} passing {@code relieved} kg/s ({@link DeviceModes#relief}); -1 where none does. */
    Start balanceStart(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,boolean[] keep,Runnable checkpoint,PassiveNetwork buffers,int relief,double relieved) {return balanceStart(graph,modes,boundaryClosed,keep,checkpoint,buffers,relief,relieved,-1);}
    /** {@link #balanceStart} of the coupled sets at the ends of connection {@code scope} alone; -1 for the whole island. */
    Start balanceStart(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,boolean[] keep,Runnable checkpoint,PassiveNetwork buffers,int relief,double relieved,int scope) {
        int edges=graph.pipes().size();
        var current=graph;BalanceNet net=null;double[] p=null;
        for(int round=0;round<Math.max(1,BALANCE_ROUNDS);round++) {
            net=new BalanceNet(current,buffers,modes,boundaryClosed,checkpoint,solver.constants.heldOpenings,relief,relieved,scope);
            p=net.solve(checkpoint);
            if(net.count==0&&net.anchored==0)break;
            var next=net.seeded(p,checkpoint);
            if(next==null)break;
            boolean moved=false;
            for(int i=0;i<next.reservoirs().size()&&!moved;i++)if(next.reservoirs().get(i).junction())moved=Math.abs(next.reservoirs().get(i).state().pressure()-current.reservoirs().get(i).state().pressure())>1e-6*current.reservoirs().get(i).state().pressure();
            current=next;
            if(!moved)break;
        }
        double[] law=new double[edges],transported=new double[edges];boolean[] closed=new boolean[edges];
        for(int e=0;e<edges;e++) {
            var pipe=current.pipes().get(e);boolean converged=net.converged(e);
            if(boundaryClosed[e]||modes.get(e)==FlowControl.Mode.CLOSED||modes.get(e)==FlowControl.Mode.INLET_WRONG_PHASE)continue;
            double pa=PortStreams.endPressure(model,current,pipe,pipe.first()),pb=PortStreams.endPressure(model,current,pipe,pipe.second());
            if(net.suctionLimited[e])law[e]=net.prescribed[e];
            // A converged balance hands the pass the flows it balanced: each connection's own law flow at the balanced ends, in
            // the densities and columns the balance read, before the cap (a pass's edge unknown), zero where the balance carries
            // nothing. The connection's law read again on the restated states can reverse it. In island 1808 of the test world's
            // run 1 each heater coil falls 5 m into a junction 9.18 kPa above its inlet. The balance read the coil's two-phase
            // crude at 197 to 202 kg/m3 and carried +303 kg/s; the restated states read 161 to 166, under the 187 kg/m3 at which
            // the fall lifts that rise, and gave -424 kg/s. The junctions those flows leave took nothing, and the first pass
            // started from nitrogen buffers under crude seeds at residual 714 and held (FEED_STOP_REVIEW.md section 10).
            else if(converged){law[e]=net.lawFlow(e,net.endAt(e,0,p),net.endAt(e,1,p));transported[e]=net.flow(e,net.endAt(e,0,p),net.endAt(e,1,p));}
            else {
                // An unconverged balance's last iterate balances nothing: each connection's law on the restated ends, and a valve
                // whose flow or opening the balance states starts at what the balance gave it, not at its pipe's unthrottled law.
                boolean stated=pipe.control() instanceof FlowControl.Valve&&(!Double.isNaN(net.prescribed[e])||!Double.isNaN(net.fixedOpenings[e]));
                law[e]=stated?net.flow(e,pa,pb):solver.lawFlow(current,pipe,pa,pb);
            }
            if(!(pipe.control() instanceof FlowControl.Passive)||keep!=null&&keep[e]||!converged)continue;
            // A passive connection the balanced ends can only drive the way its boundary forbids carries nothing this solve
            // (the closure the one-way estimate and the start closures stated by hand). Only ends that balance state it: an
            // unconverged balance's last iterate is no state of the island, and the closure holds for the whole solve.
            var a=current.reservoirs().get(pipe.first());var b=current.reservoirs().get(pipe.second());
            double dz=b.elevation()-a.elevation(),difference=pa-pb,band=reopenBand(pa,pb);
            double forward=difference-PortStreams.columnDensity(model,a.state(),PortEnd.first(current,pipe))*GRAVITY*dz,reverse=difference-PortStreams.columnDensity(model,b.state(),PortEnd.second(current,pipe))*GRAVITY*dz;
            boolean fwd=boundaryAllowed(current,pipe,1),rev=boundaryAllowed(current,pipe,-1);
            if(forward>band&&!fwd&&!(reverse<-band&&rev)||reverse<-band&&!rev&&!(forward>band&&fwd)){closed[e]=true;law[e]=0;}
        }
        boolean[] stated=new boolean[current.reservoirs().size()];
        for(int i=0;i<stated.length;i++)stated[i]=current.reservoirs().get(i).junction()&&(net.unknown[i]>=0||!Double.isNaN(net.anchor[i])&&net.inScope(i));
        boolean[] balanced=new boolean[edges];for(int e=0;e<edges;e++)balanced[e]=net.states(e)&&net.converged(e);
        boolean[] settled=new boolean[stated.length];for(int i=0;i<settled.length;i++)settled[i]=net.set[i]<0||net.sets.get(net.set[i]).converged;
        // Where the balance did not converge, or a connection's law flow is not its own root, the transported flow is the law flow.
        for(int e=0;e<edges;e++)if(!balanced[e]||net.suctionLimited[e]||closed[e])transported[e]=law[e];
        return new Start(current,law,closed,List.copyOf(modes),net.converged,balanced,settled,stated,net.rests,transported);
    }
    /**
     * A junction's bulk density and density times velocity limit as a function of its own pressure: the PH equilibrium of what
     * it holds, linear in ln P between {@link #POINTS} points over the hull (a flashing LNG junction is vapour at 1 atm and
     * liquid at its bubble pressure, and its caps follow). A point is flashed when the search first reads beside it: with all of
     * them flashed beforehand these flashes were half the checks of a condensing steam line (batch
     * 2026-12-23-test-world-hydroprocessing, fault 21). A junction stated as one liquid reads it only below its flash, the first
     * point that holds no vapour: from there up it balances bit for bit on its stated data, as a junction does beside a point
     * the engine refuses.
     */
    static final class Table {
        static final int POINTS=5;private static final byte OPEN=0,VAPOUR=1,LIQUID=2,REFUSED=3;
        final double[] pressure=new double[POINTS];final double top;private final double[] rho=new double[POINTS],rhoV=new double[POINTS],moles;private final byte[] stands=new byte[POINTS];
        private final double temperature,enthalpy;private final boolean liquid;
        /** Of junction state {@code s}, which it does not keep: the cache is keyed weakly by it. */
        Table(FluidThermodynamics.State s,boolean liquid,double low,double top) {
            this.liquid=liquid;this.top=top;temperature=s.temperature();enthalpy=s.enthalpy();moles=PhaseLayout.totalAmounts(s);
            for(int k=0;k<POINTS;k++)pressure[k]=low*DeterministicMath.exp(DeterministicMath.log(top/low)*k/(POINTS-1));
        }
        /** The upper of the two points beside {@code p}. */
        private int above(double p){int k=1;while(k<POINTS-1&&pressure[k]<p)k++;return k;}
        /** Whether the junction reads this table at {@code p}, not its stated data; flashes the points beside {@code p}. */
        synchronized boolean reads(FluidThermodynamics model,double p,Runnable checkpoint) {
            int k=p<=pressure[0]?0:above(p);
            if(k>0&&(!flash(model,k-1,checkpoint)||liquid&&stands[k-1]==LIQUID))return false;
            return flash(model,k,checkpoint)&&!(liquid&&stands[k]==LIQUID&&(k==0||p>=pressure[k]));
        }
        private boolean flash(FluidThermodynamics model,int k,Runnable checkpoint) {
            if(stands[k]!=OPEN)return stands[k]!=REFUSED;
            // A two-phase junction reads the fluid phases first: with the crystals carried at every point cold seed 244
            // held 20 times with a 12 s job, on the rows of junctions holding vapour and near-pure carbon dioxide at 1 atm
            // (0 holds, 422 ms fluid-only). A point they refuse, the two-liquid window every LNG flash ends in, is carried:
            // with no table a junction read its stated density at every pressure, and under a line opened to a void it
            // fell from 980 to 225 kPa where its density carries the flow at about 1 MPa (cold seed 651's job 88 stalled).
            FluidThermodynamics.State at;SolveWork.hold();
            try{at=liquid?null:model.fluidPH(temperature,pressure[k],enthalpy,moles.clone(),checkpoint);
                if(at==null)at=model.equilibriumPH(temperature,pressure[k],enthalpy,moles.clone(),checkpoint);}
            catch(IllegalArgumentException outside){at=null;}
            finally{SolveWork.release();}
            if(at==null||!FluidThermodynamics.holdsFluid(at)){stands[k]=REFUSED;return false;}
            rho[k]=at.mass()/at.volume();rhoV[k]=rho[k]*model.velocityLimit(at);stands[k]=FluidThermodynamics.holdsPhase(at,FluidThermodynamics.GAS)?VAPOUR:LIQUID;return true;
        }
        /** The density at {@code p}, which {@link #reads}. */
        double density(double p){return at(rho,p);}
        /** The density times the velocity limit at {@code p}, which {@link #reads}. */
        double cap(double p){return at(rhoV,p);}
        private double at(double[] table,double p) {
            if(p<=pressure[0])return table[0];if(p>=pressure[POINTS-1])return table[POINTS-1];
            int k=above(p);double w=DeterministicMath.log(p/pressure[k-1])/DeterministicMath.log(pressure[k]/pressure[k-1]);return table[k-1]+w*(table[k]-table[k-1]);
        }
    }
    /**
     * The {@code stated} nodes in an order in which each stands after those that flow into it: edge {@code e} runs {@code from[e]} {@code to[e]}, both -1 without
     * a flow. A ring has none: it is followed once round from the first of its nodes that is asked for, which reads the one before it as it was, and
     * everything behind the ring still comes after all of it.
     */
    static int[] downstream(boolean[] stated,int[] from,int[] to,int[][] nodeEdges) {
        boolean[] waits=stated.clone();int[] order=new int[stated.length];int n=0;
        for(int j=0;j<stated.length;j++)n=place(j,waits,from,to,nodeEdges,order,n);
        return Arrays.copyOf(order,n);
    }
    private static int place(int j,boolean[] waits,int[] from,int[] to,int[][] nodeEdges,int[] order,int n) {
        if(!waits[j])return n;
        waits[j]=false;
        for(int e:nodeEdges[j])if(to[e]==j)n=place(from[e],waits,from,to,nodeEdges,order,n);
        order[n]=j;return n+1;
    }
    /** The balance of one island on its start states (decision D12's one-way estimate promoted, with every connection's mode): the junction pressures
     * at which every junction's net inflow vanishes, and the junctions' upwind mixtures at those pressures. */
    final class BalanceNet {
        final PassiveNetwork graph;final List<FlowControl.Mode> modes;final boolean[] closed;final int edges,nodes;final double[] fixedOpenings;
        /** The junctions' buffers, the solve's input graph ({@link #seeded}); null for the mint, which has none yet. */
        final PassiveNetwork buffers;
        /** The connections of {@link #deadEnds}, which carry nothing; the dead ends from the live junctions outward, each with its connection and the node before it. */
        final boolean[] dead;private List<int[]> deadEnds=List.of();
        /** {@code unknown}: per junction, its index in its set's rows, -1 for a node that holds its pressure or that nothing reaches. */
        final int[] unknown;final double[] anchor;int count,anchored,iterations,sweeps;boolean converged;
        /**
         * The unknowns in the sets nothing couples ({@link #number}; batch 2026-12-23-test-world-hydroprocessing, fault 20): two
         * junctions are of one set where an open connection's flow depends on both their pressures. A node that holds its pressure,
         * a shut line and a prescribed flow end a set. Each set is solved by itself, on its own merit and budget, so its root is the
         * one it has alone. Solved as one, a residue unit's idle let-down lines, 90 kg/s from their root, had the line search refuse
         * the steps of its reactor's effluent, no line of which reaches them: filled at 32 bar between a port at 150 and a drum at
         * 145 bar, where it balances at 149.2, that line held its island.
         */
        final int[] set;List<CoupledSet> sets=List.of();
        final double[][] rho,mu,cap,column,endP,filterR;final boolean[][] allowed;final boolean[] gas,mover;final double[] reference,prescribed;
        /** Per connection, its pump's suction floor once worked out ({@link #suctionFloor}); NaN before. */
        final double[] floors;
        /** Per node, the receivers of an unknown junction no source drives ({@link #rests()}): each one's end pressure and
         * elevation, in pairs; null for every other node. */
        final double[][] rests;
        /** Per unknown junction holding a liquid, its density as a function of its own pressure ({@link Table}); null for any other. */
        final Table[] tables;
        /** The tables keyed by the junction state they were built for (a mint's state is the first step's), each over its last hull. */
        static final Map<FluidThermodynamics.State,Table> TABLE_CACHE=Collections.synchronizedMap(new WeakHashMap<>());
        private final Runnable checkpoint;
        /** Per pump connection, whether the balance put it on its suction limit: its suction junction is anchored at the
         * liquid's bubble pressure ({@link MoverSuction#suctionFloors}) and the pump passes what the suction line delivers there. */
        final boolean[] suctionLimited,onLaw;final int[][] nodeEdges;final double[][] lastQ;
        /** Closed for this solve by a start closure, a blocked way or a refused inlet, never to reopen; {@code closed} also holds
         * the device modes the balance may revise (a closed valve). */
        final boolean[] hardClosed;double rhoMax,rises,zLow=Double.POSITIVE_INFINITY,zHigh=Double.NEGATIVE_INFINITY;
        double low,high,scale;
        /** The pressure valve whose flow is stated in place of its set pressure, -1 for none, and that flow in kg/s; the
         * connection whose own sets this balance solves and restates, -1 for the whole island. */
        final int relief,scope;final double relieved;
        /** With a {@link #scope}, the junctions this balance states: the coupled sets at its ends, and on through every junction a
         * regulating pressure valve holds, whose flow is what arrives: a meter's new flow goes on through the valve behind it. */
        private final boolean[] within;
        BalanceNet(PassiveNetwork graph,PassiveNetwork buffers,List<FlowControl.Mode> modes,boolean[] boundaryClosed,Runnable checkpoint,double[] fixedOpenings) {this(graph,buffers,modes,boundaryClosed,checkpoint,fixedOpenings,-1,Double.NaN,-1);}
        BalanceNet(PassiveNetwork graph,PassiveNetwork buffers,List<FlowControl.Mode> modes,boolean[] boundaryClosed,Runnable checkpoint,double[] fixedOpenings,int relief,double relieved,int scope) {
            this.scope=scope;within=new boolean[graph.reservoirs().size()];
            this.relief=Double.isNaN(relieved)?-1:relief;this.relieved=relieved;
            this.fixedOpenings=fixedOpenings.length==graph.pipes().size()?fixedOpenings.clone():new double[graph.pipes().size()];if(fixedOpenings.length!=graph.pipes().size())Arrays.fill(this.fixedOpenings,Double.NaN);
            this.buffers=buffers;
            tables=new Table[graph.reservoirs().size()];this.checkpoint=checkpoint;
            suctionLimited=new boolean[graph.pipes().size()];onLaw=new boolean[graph.pipes().size()];nodeEdges=incidence(graph);lastQ=new double[graph.pipes().size()][2];
            this.graph=graph;this.modes=modes;edges=graph.pipes().size();nodes=graph.reservoirs().size();dead=new boolean[edges];
            closed=new boolean[edges];hardClosed=new boolean[edges];unknown=new int[nodes];Arrays.fill(unknown,-1);set=new int[nodes];Arrays.fill(set,-1);anchor=new double[nodes];Arrays.fill(anchor,Double.NaN);rests=new double[nodes][];
            rho=new double[edges][2];mu=new double[edges][2];cap=new double[edges][2];column=new double[edges][2];endP=new double[edges][2];filterR=new double[edges][2];
            allowed=new boolean[edges][2];gas=new boolean[nodes];mover=new boolean[edges];reference=new double[nodes];prescribed=new double[edges];Arrays.fill(prescribed,Double.NaN);floors=new double[edges];Arrays.fill(floors,Double.NaN);
            for(int i=0;i<nodes;i++){var node=graph.reservoirs().get(i);var s=node.state();reference[i]=s.pressure();gas[i]=node.junction()&&s.condensedVolume()==0&&s.pressure()>0;}
            low=Double.POSITIVE_INFINITY;high=Double.NEGATIVE_INFINITY;scale=0;
            for(int i=0;i<nodes;i++){zLow=Math.min(zLow,graph.reservoirs().get(i).elevation());zHigh=Math.max(zHigh,graph.reservoirs().get(i).elevation());}
            for(int e=0;e<edges;e++) {
                var pipe=graph.pipes().get(e);var mode=modes.get(e);
                hardClosed[e]=boundaryClosed[e]||pipe.effectiveBlockedDirections()==3||mode==FlowControl.Mode.INLET_WRONG_PHASE;
                closed[e]=hardClosed[e]||mode==FlowControl.Mode.CLOSED;
                if(!closed[e])prepare(e,checkpoint);
            }
            // The unknowns: junctions a node that holds its pressure reaches through pressure-coupling connections (a
            // prescribed flow couples nothing), numbered breadth first so the Jacobian is banded; an anchored junction is a
            // held node; a junction nothing reaches (a sealed pocket) keeps its pressure.
            number();
            for(int i=0;i<nodes;i++)if(!Double.isNaN(anchor[i])){low=Math.min(low,anchor[i]);high=Math.max(high,anchor[i]);}
            if(!(high>=low)){low=Double.NaN;high=Double.NaN;return;}
            double margin=rhoMax*GRAVITY*(zHigh-zLow)+1;low=Math.max(low-margin-rises,1e-3*high);high+=margin+rises;
            for(int j=0;j<nodes;j++) {
                if(unknown[j]<0)continue;var s=graph.reservoirs().get(j).state();if(!FluidThermodynamics.holdsFluid(s))continue;
                // W3b: any liquid, water's among them (a single liquid of half water or more is labelled aqueous).
                boolean vapour=FluidThermodynamics.holdsPhase(s,FluidThermodynamics.GAS),anyLiquid=FluidThermodynamics.holdsPhase(s,FluidThermodynamics.OIL)||FluidThermodynamics.holdsPhase(s,FluidThermodynamics.AQUEOUS),liquid=!vapour&&anyLiquid;
                if(!liquid&&!(vapour&&anyLiquid))continue;
                // A liquid is a liquid from its stated pressure up. Below its bubble pressure it flashes and its density falls
                // sixty times, which the balance must see: read as a liquid, the junctions under a 1.35 MPa LNG line with a
                // 1.25 MPa bubble point fell to 1 atm still liquid and 40 K superheated, and flashing them one by one stalled
                // Newton (cold seed 907, whose start the crystal competition's 2 K of heat had made two-phase).
                double top=liquid?Math.min(high,s.pressure()):high;if(!(top>low))continue;
                var table=TABLE_CACHE.get(s);
                if(table==null||table.pressure[0]!=low||table.top!=top)TABLE_CACHE.put(s,table=new Table(s,liquid,low,top));
                tables[j]=table;
            }
        }
        /** The held data of open connection {@code e}: each end's density, viscosity, cap, column and end pressure, its one-way
         * rules and filter law, a mover's prescribed flow or rise, a regulating valve's anchor; the hull and scale grow with it. */
        private void prepare(int e,Runnable checkpoint) {
            var pipe=graph.pipes().get(e);var mode=modes.get(e);
            for(int dir=0;dir<2;dir++) {
                int donor=dir==0?pipe.first():pipe.second();var node=graph.reservoirs().get(donor);var end=PortEnd.at(graph,pipe,donor);var s=node.state();
                rho[e][dir]=PortStreams.endDensity(model,s,end);mu[e][dir]=solver.endViscosity(donor,s,end);cap[e][dir]=solver.massFlowLimit(pipe,s,end);
                column[e][dir]=PortStreams.columnDensity(model,s,end);allowed[e][dir]=boundaryAllowed(graph,pipe,dir==0?1:-1);
                endP[e][dir]=PortStreams.endPressure(model,graph,pipe,donor);
                if(pipe.filter()!=null){double loading=pipe.filter().loading();filterR[e][dir]=cakeResistance(pipe.filter(),solver.carrierViscosity(s,solver.particles(donor)),loading)/rho[e][dir];}
                rhoMax=Math.max(rhoMax,column[e][dir]);scale=Math.max(scale,cap[e][dir]);
                if(!node.junction()){low=Math.min(low,endP[e][dir]);high=Math.max(high,endP[e][dir]);}
            }
            if(pipe.control() instanceof FlowControl.Mover pump) {
                allowed[e][1]=false;var a=graph.reservoirs().get(pipe.first());
                // A pump that arrives on its suction limit is stated as the balance puts one there: its suction junction anchored at
                // the floor, the pump passing what arrives ({@link #solve} sets the flow once the island balances around it). Anchored
                // on the hydrocarbon floor alone, a water pump's suction was free again in the next round, the pump drew 72.6 kg/s
                // on its rise law and the junction fell to the hull's 101 Pa, stated as steam (PumpCavitationTest, starved suction).
                if(mode==FlowControl.Mode.PUMP_SUCTION_LIMIT&&a.junction()&&suctionFloor(e,checkpoint)<Double.POSITIVE_INFINITY){anchor[pipe.first()]=cavitationFloor(e,0);suctionLimited[e]=true;prescribed[e]=0;}
                else{mover[e]=true;onLaw[e]=mode==FlowControl.Mode.MOVER_LAW;}
                rises+=solver.riseLimit(graph,e,rho[e][0],a.state().pressure());
            } else if(pipe.control() instanceof FlowControl.Valve valve) {
                if(!valve.bare())allowed[e][1]=false;
                if(e==relief)prescribed[e]=Math.min(relieved,cap[e][0]);
                else if(mode==FlowControl.Mode.VALVE_REGULATING&&valve.pressureControl()&&graph.reservoirs().get(pipe.first()).junction())anchor[pipe.first()]=valve.targetPressure();
                else if(mode==FlowControl.Mode.VALVE_REGULATING&&!valve.pressureControl())prescribed[e]=solver.lines.target(e,valve,rho[e][0]);
            }
        }
        /** The suction limit of the pump on connection {@code e} with no flow ({@link MoverSuction#suctionLimitPressure},
         * owner decision D14 as W3B_NETWORK_PLAN.md section 17 restates it: p_v and the clean zone's edge); infinite where it
         * has none. One statement for a pump the balance puts on its suction limit and for one that arrives there, worked out
         * once per connection. The NPSH the pump's flow adds is {@link #cavitationFloor}'s. The water curve D59 (4) put beside it where
         * the junction held free water (BalanceNet.waterFloor) was lifted by the owner on 2026-11-11: every liquid's floor
         * is at its own enthalpy ({@link MoverSuction#releasePressure}), so water's is no longer a second one. */
        private double suctionFloor(int e,Runnable checkpoint) {
            if(!Double.isNaN(floors[e]))return floors[e];
            return floors[e]=solver.suctions.suctionLimitPressure(graph,e,0);
        }
        /** Owner decision D20 Q11 A in the balance: the suction limit of pump connection {@code e}
         * ({@link MoverSuction#suctionLimitPressure}) with its breakdown NPSH ({@link MoverSuction#breakdown}) at mass flow {@code massFlow}
         * (kg/s) on its suction end's density: the flow the balance gives it, its law's at the balanced pressures where it
         * decides the mode, its prescribed flow on its suction limit, none where it arrives there. The Newton's row reads the
         * same floor at its trial flow ({@link MoverSuction#suctionLimit}). */
        private double cavitationFloor(int e,double massFlow) {
            return solver.suctions.suctionLimitPressure(graph,e,solver.suctions.breakdown(graph,e,Math.max(0,massFlow)/rho[e][0]));
        }
        /** Whether junction {@code node} reads its table at {@code pressure}, not its stated data. */
        private boolean tabled(int node,double pressure){return tables[node]!=null&&tables[node].reads(model,pressure,checkpoint);}
        /** The unknowns: junctions a node that holds its pressure reaches through pressure-coupling connections, numbered breadth
         * first within their coupled set ({@link #sets}; a banded Jacobian each); an anchored junction is a held node; a junction
         * nothing reaches keeps its pressure. The unknowns no source drives get their rest pressures ({@link #rests}). */
        private void number() {
            Arrays.fill(unknown,-1);Arrays.fill(set,-1);anchored=0;
            var queue=new ArrayDeque<Integer>();boolean[] seen=new boolean[nodes];int[] order=new int[nodes];int n=0;
            for(int i=0;i<nodes;i++)if(!graph.reservoirs().get(i).junction()||!Double.isNaN(anchor[i])){seen[i]=true;queue.add(i);if(!Double.isNaN(anchor[i]))anchored++;}
            while(!queue.isEmpty()){int at=queue.remove();
                for(int e:nodeEdges[at]){if(closed[e]||!Double.isNaN(prescribed[e]))continue;var pipe=graph.pipes().get(e);int other=pipe.first()==at?pipe.second():pipe.first();
                    if(!seen[other]){seen[other]=true;order[n++]=other;queue.add(other);}}}
            count=n;var found=new ArrayList<int[]>();var reached=new boolean[nodes];for(int i=0;i<n;i++)reached[order[i]]=true;
            for(int i=0;i<n;i++) {
                if(set[order[i]]>=0)continue;
                set[order[i]]=found.size();queue.add(order[i]);int size=0;
                while(!queue.isEmpty()){int at=queue.remove();size++;
                    for(int e:nodeEdges[at]){if(!couples(e))continue;var pipe=graph.pipes().get(e);int other=pipe.first()==at?pipe.second():pipe.first();
                        if(reached[other]&&set[other]<0){set[other]=found.size();queue.add(other);}}}
                found.add(new int[size]);
            }
            int[] filled=new int[found.size()];
            for(int i=0;i<n;i++){int s=set[order[i]];unknown[order[i]]=filled[s];found.get(s)[filled[s]++]=order[i];}
            if(scope>=0) {
                Arrays.fill(within,false);
                for(int end:new int[]{graph.pipes().get(scope).first(),graph.pipes().get(scope).second()})if(set[end]>=0||!Double.isNaN(anchor[end])){within[end]=true;queue.add(end);}
                while(!queue.isEmpty()) {
                    int at=queue.remove();
                    for(int e:nodeEdges[at]){if(!couples(e))continue;var pipe=graph.pipes().get(e);int other=pipe.first()==at?pipe.second():pipe.first();
                        if(!within[other]&&(set[other]>=0||!Double.isNaN(anchor[other]))){within[other]=true;queue.add(other);}}
                }
                var own=new ArrayList<int[]>();
                for(var members:found){boolean in=within[members[0]];for(int i:members)if(in)set[i]=own.size();else{set[i]=-1;unknown[i]=-1;count--;}if(in)own.add(members);}
                found=own;
            }
            deadEnds();
            sets=new ArrayList<>();for(var members:found)sets.add(new CoupledSet(sets.size(),members));
            rests();
        }
        /**
         * The junctions one open connection alone reaches, and then those that one of them alone reaches: a dead end carries nothing
         * ({@link #flow}), and stands where its connection has no drive ({@link #standing}). As an unknown it has no slope there: its
         * flow goes with the root of its drive, so each full step landed as far beyond, and a reactor's shut bypass kept its
         * effluent's balance from ending (batch 2026-12-23-test-world-hydroprocessing). A mover's discharge stands on the mover's rise and stays an unknown.
         */
        private void deadEnds() {
            Arrays.fill(dead,false);var ends=new ArrayDeque<Integer>();var found=new ArrayList<int[]>();
            for(int i=0;i<nodes;i++)if(unknown[i]>=0)ends.add(i);
            while(!ends.isEmpty()) {
                int at=ends.remove(),way=-1;boolean one=true;
                for(int e:nodeEdges[at]){if(closed[e]||dead[e]||prescribed[e]==0)continue;one&=way<0&&couples(e)&&!mover[e];way=e;}
                if(way<0||!one)continue;
                var pipe=graph.pipes().get(way);int from=pipe.first()==at?pipe.second():pipe.first();if(from==at)continue;
                dead[way]=true;found.add(new int[]{at,way,from});if(unknown[from]>=0)ends.add(from);
            }
            Collections.reverse(found);deadEnds=found;
        }
        /** Puts the dead ends of set {@code of} where they stand, from the live junction outward: the pressure nearest their own at
         * which their connection has no drive the way it lets a flow through. */
        private void standing(CoupledSet of,double[] p) {
            for(int[] end:deadEnds) {
                int at=end[0],e=end[1],from=end[2];if(set[at]!=of.index)continue;
                var pipe=graph.pipes().get(e);int in=pipe.first()==from?0:1,out=1-in;
                double head=GRAVITY*(graph.reservoirs().get(at).elevation()-graph.reservoirs().get(from).elevation()),pressure=endAt(e,in,p);
                double least=allowed[e][in]?pressure-columnAt(e,in,from,pressure)*head:low,most=high;
                if(allowed[e][out]){most=pressure;for(int k=0;k<20;k++){double next=pressure-columnAt(e,out,at,most)*head;boolean stands=Math.abs(next-most)<=1e-12*Math.abs(most);most=next;if(stands)break;}}
                p[at]=Math.clamp(Math.max(least,Math.min(most,reference[at])),low,high);
            }
        }
        /** The density of connection {@code e}'s column on its end {@code dir}, at junction {@code node}, which stands at {@code pressure}. */
        private double columnAt(int e,int dir,int node,double pressure){return tabled(node,pressure)?tables[node].density(pressure):column[e][dir]*scale(node,pressure);}
        /**
         * The receivers of every unknown in a coupled set of them ({@link #sets}) that no source drives,
         * into {@link #rests}: a set is driven where one of its open connections carries a stated flow, or leads to an anchored
         * junction or to a node that may send into it ({@link PassiveStepSolver#boundaryAllowed}). One that is not, bounded by
         * closed devices, dry vessels and voids, which send nothing, has no inflow, so it carries nothing at any pressure up to its
         * lowest receiver's: the balance has a range of roots there, and the physical one is the top, where the set has drained
         * into that receiver ({@link Start#rest}: its end pressure and the head from it, on the junction's density). Only the mint
         * states it: solved, the test world's crude train
         * at the crude's opening (batch 2026-11-24-test-world-desalter, F6), two such sets between its stopped pumps, its empty
         * desalter and its brine void, fell to the hull's floor, a thousandth of the wash supply's 4 bar, 400 Pa, and the step's
         * Newton stood them on the numerical box's 1 Pa.
         */
        private void rests() {
            Arrays.fill(rests,null);
            if(count==0)return;
            boolean[] driven=new boolean[sets.size()];
            for(int at=0;at<nodes;at++) {
                if(unknown[at]<0)continue;
                for(int e:nodeEdges[at]){if(closed[e])continue;var pipe=graph.pipes().get(e);int other=pipe.first()==at?pipe.second():pipe.first();
                    if(!Double.isNaN(prescribed[e])){if(prescribed[e]!=0)driven[set[at]]=true;continue;}
                    if(unknown[other]<0&&(!Double.isNaN(anchor[other])||allowed[e][pipe.first()==other?0:1]))driven[set[at]]=true;}
            }
            double[][] receivers=new double[sets.size()][];
            for(int i=0;i<nodes;i++) {
                if(unknown[i]<0||driven[set[i]])continue;
                for(int e:nodeEdges[i]){if(closed[e]||!Double.isNaN(prescribed[e]))continue;var pipe=graph.pipes().get(e);int other=pipe.first()==i?pipe.second():pipe.first();
                    if(unknown[other]>=0)continue;var at=receivers[set[i]];int k=at==null?0:at.length;
                    at=receivers[set[i]]=at==null?new double[2]:Arrays.copyOf(at,k+2);at[k]=endP[e][pipe.first()==other?0:1];at[k+1]=graph.reservoirs().get(other).elevation();}
            }
            for(int i=0;i<nodes;i++)if(unknown[i]>=0&&!driven[set[i]])rests[i]=receivers[set[i]];
        }
        /** The net inflow of junction {@code node} through every open connection but {@code except}, at {@code p}. */
        private double inflowExcept(int node,int except,double[] p) {
            double net=0;
            for(int e:nodeEdges[node]){if(e==except||closed[e])continue;var pipe=graph.pipes().get(e);double q=flow(e,endAt(e,0,p),endAt(e,1,p));net+=pipe.second()==node?q:-q;}
            return net;
        }
        /** Whether connection {@code e}'s flow depends on the pressures of its ends: neither shut nor prescribed, nor a valve held shut. */
        private boolean couples(int e){return !closed[e]&&Double.isNaN(prescribed[e])&&fixedOpenings[e]!=0;}
        /** Whether junction {@code node} is this balance's to state. */
        boolean inScope(int node){return scope<0||within[node];}
        /** Whether connection {@code e} is this balance's to state: one of its junctions ({@link #within}) ends it, or it is the scope itself. */
        boolean states(int e){return scope<0||e==scope||within[graph.pipes().get(e).first()]||within[graph.pipes().get(e).second()];}
        /** Whether the pressures at connection {@code e}'s ends balance: the coupled set it lies in converged. A prescribed
         * flow asks the sets at both its ends; one between nodes that hold their pressures is stated by those. */
        boolean converged(int e) {
            var pipe=graph.pipes().get(e);
            for(int node:new int[]{pipe.first(),pipe.second()})if(set[node]>=0&&!sets.get(set[node]).converged)return false;
            return true;
        }
        /** One of {@link #sets}. */
        final class CoupledSet {
            final int index;
            /** Its junctions in the order of their rows ({@link #unknown}), and by node. */
            final int[] members,byNode;
            /** The open connections at its junctions, in the graph's order; and the half-width of its Jacobian. */
            final int[] edges;final int band;
            /** Whether its last solve met the tolerance. */
            boolean converged=true;
            CoupledSet(int index,int[] members) {
                this.index=index;this.members=members;byNode=members.clone();Arrays.sort(byNode);
                var at=new TreeSet<Integer>();int wide=0;
                for(int node:members)for(int e:nodeEdges[node])if(!closed[e]&&!dead[e])at.add(e);
                for(int e:at){var pipe=graph.pipes().get(e);if(set[pipe.first()]==index&&set[pipe.second()]==index)wide=Math.max(wide,Math.abs(unknown[pipe.first()]-unknown[pipe.second()]));}
                edges=at.stream().mapToInt(Integer::intValue).toArray();band=wide;
            }
        }
        private double scale(int node,double pressure){return unknown[node]>=0&&gas[node]?pressure/reference[node]:1;}
        /** The connection's flow at end pressures {@code pa}, {@code pb} (positive first to second): its law in the donor's
         * column and stream, saturated at the donor's cap, nothing in a refused direction; a mover's prescribed flow, or its
         * law with its rise one way. */
        double flow(int e,double pa,double pb){return flow(e,pa,pb,false);}
        /** {@link #flow}'s law flow before the cap: the root the inversion finds (a mover's own law flow, a prescribed flow as
         * stated), unsaturated; zero where {@link #flow} gives zero. What a pass's edge unknown is. */
        double lawFlow(int e,double pa,double pb){return flow(e,pa,pb,true);}
        /** What drove the last flow read, Pa. */
        private double drive;
        private double flow(int e,double pa,double pb,boolean law) {
            if(closed[e]||dead[e]||!Double.isNaN(fixedOpenings[e])&&fixedOpenings[e]==0)return 0;
            if(!Double.isNaN(prescribed[e]))return prescribed[e];
            var pipe=graph.pipes().get(e);
            double dz=graph.reservoirs().get(pipe.second()).elevation()-graph.reservoirs().get(pipe.first()).elevation();
            int a=pipe.first(),b=pipe.second();double area=pipe.minimumArea();
            boolean tableA=tabled(a,pa);
            double rhoA=tableA?tables[a].density(pa):rho[e][0]*scale(a,pa),capA=tableA?tables[a].cap(pa)*area:cap[e][0]*scale(a,pa),colA=tableA?rhoA:column[e][0]*scale(a,pa);
            double rise=mover[e]?solver.riseLimit(graph,e,rhoA,pa):0;
            double forward=pa-pb-colA*GRAVITY*dz+rise;drive=forward;
            if(forward>0&&mover[e]&&onLaw[e])return allowed[e][0]?curveFlow(e,forward-rise,rhoA,pa,mu[e][0],capA,law):0;
            if(forward>0)return allowed[e][0]?runFlow(e,0,forward,rhoA,mu[e][0],capA,law):0;
            if(mover[e])return 0;
            boolean tableB=tabled(b,pb);
            double rhoB=tableB?tables[b].density(pb):rho[e][1]*scale(b,pb),capB=tableB?tables[b].cap(pb)*area:cap[e][1]*scale(b,pb),colB=tableB?rhoB:column[e][1]*scale(b,pb);
            double reverse=pa-pb-colB*GRAVITY*dz;drive=-reverse;
            if(reverse<0)return allowed[e][1]?-runFlow(e,1,-reverse,rhoB,mu[e][1],capB,law):0;
            return 0;
        }
        /** The run's flow at drive {@code driving}: its law flow, saturated at {@code cap} unless {@code law}. */
        private double runFlow(int e,int dir,double driving,double rho,double mu,double cap,boolean law) {
            if(!(cap>0))return 0;
            if(filterR[e][dir]>0)return law?driving/filterR[e][dir]:saturated(driving/filterR[e][dir],cap);
            var pipe=graph.pipes().get(e);
            // Newton on the law from the last flow found on this end (a bracket grows from it), bisection where a step leaves the bracket.
            // The loss rises strictly with the flow, so the root is unique and the start only saves iterations. The bracket ends
            // the search only once it is closed: while it is open above, 1e-14 of an infinite bracket is no width, and the test
            // ended every search started under its root after one laminar step (a 1 cm line under 2.57 MPa read 1 484 kg/s where
            // its law gives 1.536, so the balance's residual at fixed pressures moved with the history of starts, cold seed 743).
            double lo=0,hi=Double.POSITIVE_INFINITY,q=lastQ[e][dir]>0?lastQ[e][dir]:cap;
            for(int k=0;k<60;k++) {
                var loss=pipe.loss(q,rho,mu);double restriction=Double.isNaN(fixedOpenings[e])?0:.5/(rho*boreArea(pipe)*boreArea(pipe))*(1/(fixedOpenings[e]*fixedOpenings[e])-1);double f=loss.pressureDrop()+restriction*q*q-driving;
                if(Math.abs(f)<=1e-12*driving)break;
                if(f>0)hi=q;else lo=q;
                double next=q-f/(loss.massFlowDerivative()+2*restriction*q);
                if(hi==Double.POSITIVE_INFINITY)q=next>lo?next:2*q;else q=next>lo&&next<hi?next:.5*(lo+hi);
                if(hi<Double.POSITIVE_INFINITY&&hi-lo<=1e-14*hi)break;
            }
            lastQ[e][dir]=q;
            return law?q:saturated(q,cap);
        }
        /**
         * The forward flow of mover connection {@code e} on its own law ({@code MOVER_LAW}, batch 2026-11-03-rotating-machinery)
         * at static drive {@code drive} (Pa: the end pressures less the column), with the suction at {@code rho} and
         * {@code pressure}: the law flow q of {@code loss(q) - drive - rise(saturated(q)) = 0}, the Newton's row, whose rise
         * reads the flow the velocity cap lets through. Unique because the loss rises with the law flow and the rise falls.
         * Newton from the last flow found, bisection where a step leaves the bracket, as {@link #runFlow}. Saturated at
         * {@code cap} unless {@code law}.
         */
        private double curveFlow(int e,double drive,double rho,double pressure,double mu,double cap,boolean law) {
            if(!(cap>0))return 0;
            var pipe=graph.pipes().get(e);
            double nominal=rho*((FlowControl.Mover)pipe.control()).targetVolumeFlow();
            double lo=0,hi=Double.POSITIVE_INFINITY,q=lastQ[e][0]>0?lastQ[e][0]:nominal>0?Math.min(cap,nominal):cap;
            for(int k=0;k<80;k++) {
                double moved=saturated(q,cap),rise=solver.lawRise(graph,e,moved/rho,rho,pressure);
                var loss=pipe.loss(q,rho,mu);double f=loss.pressureDrop()-drive-rise;
                if(Math.abs(f)<=1e-12*Math.max(Math.abs(drive),Math.abs(rise)))break;
                if(f>0)hi=q;else lo=q;
                double next=q-f/(loss.massFlowDerivative()-solver.lawRiseSlope(graph,e,moved/rho,rho,pressure)*saturationSlope(q,cap)/rho);
                if(hi==Double.POSITIVE_INFINITY)q=next>lo?next:2*q;else q=next>lo&&next<hi?next:.5*(lo+hi);
                if(hi<Double.POSITIVE_INFINITY&&hi-lo<=1e-14*hi)break;
            }
            lastQ[e][0]=q;
            return law?q:saturated(q,cap);
        }
        private double endAt(int e,int end,double[] p){var pipe=graph.pipes().get(e);int node=end==0?pipe.first():pipe.second();return unknown[node]>=0?p[node]:!Double.isNaN(anchor[node])?anchor[node]:endP[e][end];}
        double residual(CoupledSet of,double[] p,double[] residual,double[][] jacobian) {return residual(of,p,residual,jacobian,false);}
        /** {@link #residual}, its slopes {@code jacobian} those of the chords if {@code chord}: each flow over what drives it, 0 for a prescribed one. */
        private double residual(CoupledSet of,double[] p,double[] residual,double[][] jacobian,boolean chord) {
            Arrays.fill(residual,0);int band=of.band;
            for(int e:of.edges) {
                var pipe=graph.pipes().get(e);int a=pipe.first(),b=pipe.second();boolean ownA=set[a]==of.index,ownB=set[b]==of.index;
                double pa=endAt(e,0,p),pb=endAt(e,1,p),q=flow(e,pa,pb);
                if(ownA)residual[unknown[a]]-=q;
                if(ownB)residual[unknown[b]]+=q;
                if(jacobian==null)continue;double driven=drive;
                for(int end=0;end<2;end++) {
                    if(!(end==0?ownA:ownB))continue;int col=unknown[end==0?a:b];
                    // The slope over 1e-9 of the end pressure: over 1e-7 (0.32 Pa at 3.16 MPa) a line between neighbouring junctions carrying
                    // 2 g/s across 6 mPa was crossed through its zero flow, so its slope was a secant across the column's dead band and no
                    // Newton step descended (cold seed 729: 124 balances ended unconverged, 117 on the sweep budget; 7 over 1e-9). The
                    // inversion resolves 1e-12 of a drive, so 1e-9 of the pressure is still a thousand times its noise.
                    double at=end==0?pa:pb,delta=1e-9*Math.max(1,Math.abs(at));
                    double dq=chord?q==0||!Double.isNaN(prescribed[e])?0:(end==0?1:-1)*Math.abs(q)/driven:((end==0?flow(e,pa+delta,pb):flow(e,pa,pb+delta))-q)/delta;
                    if(ownA)jacobian[unknown[a]][col-unknown[a]+band]-=dq;
                    if(ownB)jacobian[unknown[b]][col-unknown[b]+band]+=dq;
                }
            }
            double merit=0;for(double r:residual)merit+=r*r;
            return .5*merit;
        }
        /**
         * One Gauss-Seidel sweep of set {@code of}: each junction is bisected on the sign of its net inflow inside the hull, except a sealed one
         * ({@link #still}), which keeps its pressure (t56's trace of cold seed 743): a junction between closed lines and a
         * one-way supply it stands above has no inflow at any pressure above that supply's, and the bisection put it on the
         * edge of that flat range, a liquid-full fitting at 4.96 MPa seeded as vapour at the supply's 485 kPa, where no step
         * converged. A sealed fitting holds its fluid and its pressure.
         * A set nothing leaves at its pressures is first moved as one ({@link #shift}).
         */
        void sweep(CoupledSet of,double[] p) {
            if(of.members.length>1)shift(of,p);
            for(int node:of.byNode) {
                if(still(node,p))continue;
                double lo=low,hi=high;
                for(int k=0;k<30&&hi-lo>1e-9*high;k++) {
                    double mid=.5*(lo+hi),net=0;p[node]=mid;
                    for(int e:nodeEdges[node]){if(closed[e])continue;var pipe=graph.pipes().get(e);double q=flow(e,endAt(e,0,p),endAt(e,1,p));net+=pipe.second()==node?q:-q;}
                    if(net>0)lo=mid;else hi=mid;
                }
                p[node]=.5*(lo+hi);
            }
        }
        /**
         * Moves every pressure of set {@code of} by one amount, where only stated flows cross its bounds at {@code p}: bisected on the
         * sign of the set's net inflow, which falls as they rise. A let-down line's three fittings at 0.23 bar, fed 0.11 kg/s and
         * emptying into drums at 1.01 bar that send nothing back, have no outflow until all three stand over the drums: the
         * Newton's matrix has no ground there, and one junction at a time they rose 2 Pa a sweep (batch 2026-12-23-test-world-hydroprocessing, fault 22).
         */
        private void shift(CoupledSet of,double[] p) {
            boolean fed=false;
            for(int e:of.edges) {
                var pipe=graph.pipes().get(e);if(set[pipe.first()]==set[pipe.second()])continue;
                if(!Double.isNaN(prescribed[e]))fed|=prescribed[e]!=0;else if(flow(e,endAt(e,0,p),endAt(e,1,p))!=0)return;
            }
            if(!fed)return;
            double least=Double.POSITIVE_INFINITY,most=Double.NEGATIVE_INFINITY;for(int i:of.members){least=Math.min(least,p[i]);most=Math.max(most,p[i]);}
            double lo=low-least,hi=high-most;if(!(hi>lo))return;
            double[] from=p.clone(),residual=new double[of.members.length];
            for(int k=0;k<40&&hi-lo>1e-9*high;k++) {
                double mid=.5*(lo+hi),net=0;for(int i:of.members)p[i]=from[i]+mid;
                residual(of,p,residual,null);for(double r:residual)net+=r;
                if(net>0)lo=mid;else hi=mid;
            }
            for(int i:of.members)p[i]=from[i]+.5*(lo+hi);
        }
        /** The junction pressures, set by set: a Newton on the banded Jacobian inside the hull, as far along each step as the step's own
         * inflow lasts ({@link #along}), a step on the chords where the slopes give none, a Gauss-Seidel sweep where neither gets
         * nearer; the best iterate when the set's budget runs out (its {@code converged} false). */
        double[] solve(Runnable checkpoint) {
            double[] p=solveOnce(checkpoint);
            // The balance decides no pump's mode (option F2 of START_HOLD_REVIEW.md, batch 2026-11-16-review-plant-sizing): a pump
            // starts on its law, or closed where it is vapour-locked (owner decision D16 A, {@link MoverSuction#vapourLocks}), and
            // the pass loop puts it on its suction limit ({@link DeviceModes#cavitates}, {@link DeviceModes#nextMode}, the row of
            // option D). Deciding it here anchored the suction at the floor and iterated the pump's delivery as what arrived there:
            // on a short crude suction line that swung between 0 and 1070 kg/s, and a round ended on a discharge junction drained
            // to the hull's 0.25 kPa, where a one-way valve passes nothing. The rounds below decide pressure valves only.
            int rounds=4;for(int e=0;e<edges;e++)if(graph.pipes().get(e).control() instanceof FlowControl.Valve valve&&valve.pressureControl()&&!hardClosed[e])rounds++;
            for(int round=0;round<rounds;round++) {
                boolean changed=false;
                for(int e=0;e<edges;e++) {
                    var pipe=graph.pipes().get(e);int a=pipe.first(),b=pipe.second();var mode=modes.get(e);
                    // Owner decision of 2026-10-19 (t46's trace of cold 271): the balance decides a pressure valve's mode on its balanced
                    // pressures as it decides a pump's, the pass loop's own transitions taken at the start. A closed back-pressure valve
                    // whose balanced inlet stands above its target with a forward drive regulates, its inlet anchored at the target (271:
                    // minted at 100.9 kPa the valve started closed, the closed network balanced at 1 125 kPa and pass 1 was singular);
                    // one that nothing reaches closes; one the open valve cannot relieve at its target opens; an open one whose inlet
                    // falls under the target regulates again. One that regulates passes what arrives at its inlet, not what its open pipe
                    // would from the target: a line metered at 1 kg/s started the pass at 855 through its valve, from which the
                    // Newton had no root (batch 2026-12-23-test-world-hydroprocessing). Its flow is stated once its inlet's side balances.
                    if(pipe.control() instanceof FlowControl.Valve valve&&valve.pressureControl()&&graph.reservoirs().get(a).junction()&&!hardClosed[e]&&e!=relief) {
                        double target=valve.targetPressure();
                        if(mode==FlowControl.Mode.CLOSED) {
                            double pa=endAt(e,0,p),pb=endAt(e,1,p),dz=graph.reservoirs().get(b).elevation()-graph.reservoirs().get(a).elevation();
                            double drive=pa-pb-PortStreams.columnDensity(model,graph.reservoirs().get(a).state(),PortEnd.first(graph,pipe))*GRAVITY*dz;
                            if(pa>target+.01&&drive>.01){closed[e]=false;modes.set(e,FlowControl.Mode.VALVE_REGULATING);prepare(e,checkpoint);anchor[a]=target;changed=true;}
                        } else if(mode==FlowControl.Mode.VALVE_REGULATING) {
                            double stated=prescribed[e],inflow=inflowExcept(a,e,p);prescribed[e]=Double.NaN;double pass=flow(e,target,endAt(e,1,p));
                            if(inflow<=0){modes.set(e,FlowControl.Mode.CLOSED);closed[e]=true;anchor[a]=Double.NaN;changed=true;}
                            else if(inflow>pass*(1+1e-9)){modes.set(e,FlowControl.Mode.VALVE_OPEN);anchor[a]=Double.NaN;changed=true;}
                            else{prescribed[e]=inflow;changed|=!(Math.abs(stated-inflow)<=1e-6*Math.max(1,scale));}
                        } else if(mode==FlowControl.Mode.VALVE_OPEN) {
                            double pa=endAt(e,0,p);
                            if(pa<target-.01&&flow(e,pa,endAt(e,1,p))>1e-10){modes.set(e,FlowControl.Mode.VALVE_REGULATING);anchor[a]=target;changed=true;}
                        }
                        continue;
                    }
                }
                if(!changed)break;
                number();p=solveOnce(checkpoint);
            }
            return p;
        }
        private double[] solveOnce(Runnable checkpoint) {
            double[] p=new double[nodes];
            for(int i=0;i<nodes;i++)p[i]=!Double.isNaN(anchor[i])?anchor[i]:graph.reservoirs().get(i).state().pressure();
            if(count==0||Double.isNaN(low)){converged=true;return p;}
            converged=true;
            for(var of:sets){for(int i:of.members)p[i]=Math.clamp(p[i],low,high);solve(of,p,checkpoint);converged&=of.converged;}
            return p;
        }
        /**
         * Moves set {@code of} from {@code p} along {@code step}, at most {@code limit} of it, to where the net inflows weighed with the
         * step have fallen to {@link #LEFT} of their sum here, or as far as the trials found it good; the inflows there go to {@code residual}. False, and
         * nothing moved, where no part of it is. A network's inflows are, but for its densities, the slope of one convex function of its pressures, so this
         * sum tells how far a step is good. The size of the inflows does not: two fittings a wide line joins have to rise
         * 2 bar together, and any step they took left some mismatch across that line, a few mPa of it, larger than what the step
         * had won, so they crept (batch 2026-12-23-test-world-hydroprocessing).
         */
        private boolean along(CoupledSet of,double[] p,double[] step,double limit,double[] residual) {
            double[] trial=p.clone(),inflow=new double[residual.length];double here=0;for(int i=0;i<step.length;i++)here-=residual[i]*step[i];
            if(!(here>0))return false;
            double near=0,far=limit,at=limit,atNear=here,atFar=0;
            for(int k=0;k<12;k++) {
                for(int i:of.members)trial[i]=Math.clamp(p[i]-at*step[unknown[i]],low,high);
                residual(of,trial,inflow,null);double there=0;for(int i=0;i<step.length;i++)there-=inflow[i]*step[i];
                if(Math.abs(there)<=LEFT*here||at==limit&&there>0){System.arraycopy(trial,0,p,0,nodes);System.arraycopy(inflow,0,residual,0,inflow.length);return true;}
                if(there>0){near=at;atNear=there;}else{far=at;atFar=there;}
                at=Math.clamp(atFar<0?near+(far-near)*atNear/(atNear-atFar):.5*(near+far),near+.1*(far-near),far-.1*(far-near));
            }
            if(!(near>0))return false;
            for(int i:of.members)p[i]=Math.clamp(p[i]-near*step[unknown[i]],low,high);
            residual(of,p,residual,null);return true;
        }
        private static final double LEFT=.5;
        private void solve(CoupledSet of,double[] p,Runnable checkpoint) {
            int count=of.members.length,band=of.band,sweeps=0,idle=0;double[] residual=new double[count];double bestMerit=residual(of,p,residual,null);double[] best=p.clone();
            // 1e-6 of the island's largest cap flow: a start, above the floor of a Newton on finite-difference slopes (1e-9 relative).
            double tolerance=1e-6*Math.max(1,scale);
            for(int iteration=0;iteration<30;iteration++) {
                checkpoint.run();
                if(maximum(residual)<=tolerance)break;
                iterations++;boolean moved=false;
                // The slopes first. A line at its cap has none, and a set that starts with one at its cap lies on a plateau: there
                // each flow over what drives it says how far the pressures are from the root.
                for(int form=0;form<2&&!moved;form++) {
                    double[][] jacobian=new double[count][2*band+1];residual(of,p,new double[count],jacobian,form==1);
                    double floor=0;for(int i=0;i<count;i++)floor=Math.max(floor,Math.abs(jacobian[i][band]));floor=Math.max(floor*1e-12,Double.MIN_NORMAL);
                    for(int i=0;i<count;i++)if(Math.abs(jacobian[i][band])<floor)jacobian[i][band]=-floor;
                    double[] step=solveBanded(jacobian,band,residual);if(step==null)continue;
                    moved=along(of,p,step,Math.min(1,.5*(high-low)/Math.max(maximum(step),Double.MIN_NORMAL)),residual);
                }
                double merit=0;for(double r:residual)merit+=.5*r*r;
                if(merit<bestMerit){bestMerit=merit;best=p.clone();idle=0;if(moved)continue;}
                else if(moved&&++idle<=4)continue;
                // Where no step helps (a cap or a one-way kink), or four came no nearer, one Gauss-Seidel sweep, and the Newton goes on
                // from there whether it improved or not: a set that starts with its outlets at their caps lies on a plateau no single
                // sweep leaves lower (cold seed 6, whose lines stood at 56 bar where they balance at 9 to 10). A sweep across a
                // choked junction's flat range can also walk away from a root the Newton has all but reached: a set that ends
                // unbalanced keeps the best point it stood at.
                if(++sweeps>12)break;this.sweeps++;idle=0;double[] was=p.clone();sweep(of,p);residual(of,p,residual,null);
                double largest=0;for(int i:of.members)largest=Math.max(largest,Math.abs(p[i]-was[i])/Math.max(1,Math.abs(was[i])));
                if(largest<1e-12)break;
            }
            of.converged=maximum(residual)<=tolerance;
            if(!of.converged){double merit=0;for(double r:residual)merit+=.5*r*r;if(bestMerit<merit)for(int i:of.members)p[i]=best[i];}
            rest(of,p);standing(of,p);
        }
        /**
         * A junction the hull's clamp holds on its bound with nothing flowing through it has no balance there: the bound is
         * the search's box, not a pressure. It moves back toward its own pressure as far as its connections still carry
         * nothing: to its own pressure, or to the edge of its no-flow range nearest it. Its flows stay zero, so no row changes.
         * A no-flow range has a zero merit at every point, so the Newton's first step into it is accepted where it lands, the
         * clamp included (defect 3 of batch 2026-11-11-drum-operation-holds: a leg's foot at 300 Pa, the hull's floor,
         * instead of its column's 52 kPa). A junction inside a no-flow band is a balance anywhere in it and stays: moved to the
         * band's edge, a cryogenic pocket two-phase near its dew point stalled the step (cold seed 65).
         */
        private void rest(CoupledSet of,double[] p) {
            for(int node:of.byNode) {
                if(p[node]>low&&p[node]<high||!still(node,p))continue;
                double own=Math.clamp(reference[node],low,high),near=p[node],far=own;
                p[node]=own;if(still(node,p))continue;
                for(int k=0;k<60&&Math.abs(far-near)>1e-12*Math.max(1,Math.abs(own));k++){double mid=.5*(near+far);p[node]=mid;if(still(node,p))near=mid;else far=mid;}
                p[node]=near;
            }
        }
        /** Whether no open connection of junction {@code node} carries anything at {@code p}: each is refused the way its drive
         * points, or has none (a sealed fitting, whose balance holds at its own pressure). */
        private boolean still(int node,double[] p) {
            for(int e:nodeEdges[node]){if(closed[e])continue;if(flow(e,endAt(e,0,p),endAt(e,1,p))!=0)return false;}
            return true;
        }
        /**
         * The graph with every balanced junction at its pressure and the upwind mixture of what the balanced flows deliver (PH
         * at that pressure); null when nothing moved. A junction nothing reaches mixes only its own buffer in its row, so it is
         * stated as that buffer let down at its own enthalpy (PH; {@link #held}); at the mint, which has no buffer yet, at its
         * temperature. t56b's trace of the whole cold seed 743 world: a sealed junction holding 2.25 kg of LNG and CO2 at
         * 4.96 MPa and 200.4 K, put on its 485 kPa supply's pressure, was restated at its old temperature, as vapour holding
         * about 1 MJ more than its buffer (0.34 m3), so its energy row had no root and every step stalled; at its own enthalpy
         * it is a two-phase mixture at 165 K, as the real liquid flashes.
         */
        PassiveNetwork seeded(double[] p,Runnable checkpoint) {
            double[] q=new double[edges];
            for(int e=0;e<edges;e++)q[e]=closed[e]?0:flow(e,endAt(e,0,p),endAt(e,1,p));
            var states=new ArrayList<FluidThermodynamics.State>(nodes);for(var node:graph.reservoirs())states.add(node.state());
            boolean any=false;int[] order=downstream(q);var sampled=new FluidThermodynamics.State[edges][2];
            for(int j:order) {
                // A stream or a mixture no flash answers leaves the junction as it is: a step refuses a trial there, and a fill has none to fall back on.
                var old=states.get(j);FluidThermodynamics.State next;try{next=mixture(j,q,p,states,sampled,checkpoint);}catch(IllegalArgumentException refused){next=null;}
                if(next==null)continue;
                // The junction's solids ride its fluid: the moments scale with the fluid mass the mixture is stated for.
                double oldFluid=old.mass()-old.solidMoments().mass(),ratio=oldFluid>0?next.mass()/oldFluid:1;var m=old.solidMoments();
                next=next.withSolidState(old.solids(),new SolidInventory.Moments(m.mass()*ratio,m.volume()*ratio,m.heatCapacity()*ratio));
                if(!sameStates(List.of(old),List.of(next))){states.set(j,next);any=true;}
            }
            if(!any)return null;
            var reservoirs=new ArrayList<PassiveNetwork.Reservoir>(nodes);
            for(int i=0;i<nodes;i++){var node=graph.reservoirs().get(i);reservoirs.add(states.get(i)==node.state()?node:new PassiveNetwork.Reservoir(node.id(),node.elevation(),states.get(i),node.kind(),node.inventory()));}
            return new PassiveNetwork(reservoirs,graph.pipes(),graph.scheduledTransfers());
        }
        /** Junction {@code j}'s fluid at its pressure: what the flows {@code q} (kg/s) deliver from {@code states}, or its own buffer where they
         * bring nothing; null where it already is that. {@code sampled} keeps, per connection end, the stream its heat side's curve was sampled on. */
        private FluidThermodynamics.State mixture(int j,double[] q,double[] p,List<FluidThermodynamics.State> states,FluidThermodynamics.State[][] sampled,Runnable checkpoint) {
            double pressure=!Double.isNaN(anchor[j])?anchor[j]:p[j];
            var old=states.get(j);int count=model.hydrocarbon.componentCount()+1;
            double[] amounts=new double[count];double mass=0,heat=0,weighted=0,tLow=Double.POSITIVE_INFINITY,tHigh=Double.NEGATIVE_INFINITY;
            for(int e=0;e<edges;e++) {
                var pipe=graph.pipes().get(e);double flow=q[e];
                if(!(Math.abs(flow)>0)||(flow>=0?pipe.second():pipe.first())!=j)continue;
                int donor=flow>=0?pipe.first():pipe.second();var stream=states.get(donor);var end=PortEnd.drawn(graph,pipe,flow);
                double rate=Math.abs(flow),streamMass=PortStreams.endMass(model,stream,end);double[] moles=PortStreams.endMoles(model,stream,end);
                if(!(streamMass>0))continue;
                for(int c=0;c<count;c++)amounts[c]+=rate*moles[c]/streamMass;
                var through=solver.delivered(graph,pipe,stream,sampled[e],flow,pressure,checkpoint);
                mass+=rate;heat+=rate*through[0];weighted+=rate*through[1];
                tLow=Math.min(tLow,through[1]);tHigh=Math.max(tHigh,through[1]);
            }
            // A junction that already holds the delivered mixture at that pressure is not flashed again (the second
            // round's unchanged junctions, a structure balanced once more): the flashes were the balance's cost.
            FluidThermodynamics.State next;
            if(mass>0){if(holdsMixture(old,amounts,mass,heat,pressure))return null;next=mixed(amounts,mass,heat,weighted/mass,tLow,tHigh,pressure,checkpoint);}
            else if(!(Math.abs(pressure-old.pressure())>1e-9*old.pressure()))return null;
            else if(buffers==null)return model.flashTP(old.temperature(),pressure,PhaseLayout.totalAmounts(old),checkpoint);
            else next=held(buffers.reservoirs().get(j).state(),pressure,checkpoint);
            if(next==null)return null;
            // At the junction's own scale (the mixture is stated per kilogram): the solid event integrator reads a junction's
            // populations against its state's volume, and the rate seed writes the state back into the step's graph.
            double oldFluid=old.mass()-old.solidMoments().mass(),newFluid=next.mass()-next.solidMoments().mass();
            return oldFluid>0&&newFluid>0?scaled(next,oldFluid/newFluid):next;
        }
        /**
         * The junctions this balance states, each after those that flow into it at the flows {@code q} (kg/s), so one round mixes them all. It was
         * mixed round after round, by number, until it came to rest: each round moved a ring's fluids on by one fitting and heated them once
         * more, and a gas loop's 15 junctions were flashed 80 times over, 12 s in one pass (batch 2026-12-23-test-world-hydroprocessing, fault 66). By number
         * alone a fitting was first mixed from one not filled yet: a wash water line met the nitrogen its placeholders show at 13 K, a point no
         * flash answers.
         */
        private int[] downstream(double[] q) {
            boolean[] stated=new boolean[nodes];int[] from=new int[edges],to=new int[edges];
            for(int j=0;j<nodes;j++)stated[j]=graph.reservoirs().get(j).junction()&&(unknown[j]>=0||!Double.isNaN(anchor[j])&&inScope(j));
            for(int e=0;e<edges;e++){var pipe=graph.pipes().get(e);boolean flows=Math.abs(q[e])>0;from[e]=!flows?-1:q[e]>0?pipe.first():pipe.second();to[e]=!flows?-1:q[e]>0?pipe.second():pipe.first();}
            return BalanceStart.downstream(stated,from,to,nodeEdges);
        }
        /** {@code buffer}'s fluid at {@code pressure} at its own enthalpy (PH), per kilogram; null where it holds no fluid. */
        private FluidThermodynamics.State held(FluidThermodynamics.State buffer,double pressure,Runnable checkpoint) {
            double mass=buffer.mass()-buffer.solidMoments().mass();if(!(mass>0))return null;
            double heat=buffer.enthalpy()-buffer.solidMoments().enthalpy(buffer.temperature(),buffer.pressure());
            return mixed(PhaseLayout.totalAmounts(buffer),mass,heat,buffer.temperature(),buffer.temperature(),buffer.temperature(),pressure,checkpoint);
        }
        /** Whether {@code old} already is the delivered mixture ({@code amounts} and {@code heat} over {@code mass}) at {@code pressure},
         * within 1e-6 of each per-kilogram amount, the specific enthalpy and the pressure: a start guess needs no closer a flash. */
        static boolean holdsMixture(FluidThermodynamics.State old,double[] amounts,double mass,double heat,double pressure) {
            double oldMass=old.mass()-old.solidMoments().mass();if(!(oldMass>0))return false;
            if(Math.abs(old.pressure()-pressure)>1e-6*pressure||Math.abs(old.enthalpy()/oldMass-heat/mass)>1e-6*Math.max(1,Math.abs(heat/mass)))return false;
            double[] n=PhaseLayout.totalAmounts(old);double total=0;for(int c=0;c<amounts.length;c++)total+=amounts[c]/mass;
            for(int c=0;c<amounts.length;c++)if(Math.abs(n[c]/oldMass-amounts[c]/mass)>1e-6*total)return false;
            return true;
        }
        /** The mixture per kilogram at {@code pressure} with the delivered specific enthalpy: the engine's PH answer, else a
         * temperature bisection inside the streams' window (20 K either side, inside the numerical box: no data range narrows a seed, owner rule of 2026-10-16).
         * The bisection ends on the bracket side whose state is nearer the delivered enthalpy. A fluid of one component has
         * no two-phase TP state at its own vapour pressure: its enthalpy jumps by the latent heat across the saturation, and the
         * midpoint's side is round-off. The engine answers it between the two (fault 21 of batch 2026-12-23-test-world-hydroprocessing:
         * steam that condenses in part was stated all liquid or all steam, a sixtyfold density either way). A pump suction the balance holds at its own liquid's vapour pressure ({@link MoverSuction#releasePressure})
         * is delivered the saturated liquid's enthalpy to round-off: the liquid side is that round-off away, the steam side the
         * latent heat. Bundled fuzz seed 889, while the floor read the junction's stated temperature: water arriving 0.06 K
         * warmer from the friction of its 309 kPa descent (1e-4 of it flashes there) was stated all steam, and the step's
         * junction held a steam stock no pass could empty. */
        private FluidThermodynamics.State mixed(double[] amounts,double mass,double heat,double tMix,double tLow,double tHigh,double pressure,Runnable checkpoint) {
            double[] y=new double[amounts.length];for(int c=0;c<y.length;c++)y[c]=amounts[c]/mass;
            var answer=model.equilibriumPH(tMix,pressure,heat/mass,y,checkpoint);
            if(answer!=null&&FluidThermodynamics.holdsFluid(answer))return model.folded(answer,true);
            var bracket=mixingBracket(model,y,heat,mass,tLow,tHigh,pressure,checkpoint);double lower=bracket[0],upper=bracket[1];
            var below=model.flashTP(lower,pressure,y.clone(),checkpoint);var above=model.flashTP(upper,pressure,y.clone(),checkpoint);
            double target=heat/mass;
            return model.folded(Math.abs(below.enthalpy()/below.mass()-target)<=Math.abs(above.enthalpy()/above.mass()-target)?below:above,true);
        }
    }
    private static double maximum(double[] values){double m=0;for(double v:values)m=Math.max(m,Math.abs(v));return m;}
    /** Banded Gaussian elimination without pivoting ({@code a} in band storage of half-width {@code band}, overwritten):
     * the solution of {@code a x = b}, or null at a row that was empty before the elimination. The balance's Jacobian is a weighted graph Laplacian (diagonally
     * dominant up to the gas scaling), which needs no pivoting. A pivot that vanishes against its row belongs to fittings that only each
     * other's pressures hold: a compressor's discharge line under a shut inlet, whose inflow does not answer to where it stands. It
     * takes a small one, so the step moves them together, as far as {@link BalanceNet#along} finds it good. The row is its own before the
     * elimination: the last of such a group cancels to rounding or to nothing at all, by its last bit, and stands on no ground either way. */
    private static double[] solveBanded(double[][] a,int band,double[] rightHandSide) {
        int n=rightHandSide.length;double[] b=rightHandSide.clone(),sizes=new double[n];
        for(int row=0;row<n;row++)for(double value:a[row])sizes[row]=Math.max(sizes[row],Math.abs(value));
        for(int column=0;column<n;column++) {
            double pivot=a[column][band],size=sizes[column];
            if(!(size>0))return null;
            if(!(Math.abs(pivot)>1e-12*size))a[column][band]=pivot=-1e-12*size;
            for(int row=column+1;row<=Math.min(n-1,column+band);row++) {
                double factor=a[row][column-row+band]/pivot;if(factor==0)continue;
                for(int k=column;k<=Math.min(n-1,column+band);k++)a[row][k-row+band]-=factor*a[column][k-column+band];
                b[row]-=factor*b[column];
            }
        }
        double[] x=new double[n];
        for(int row=n-1;row>=0;row--){double sum=b[row];for(int k=row+1;k<=Math.min(n-1,row+band);k++)sum-=a[row][k-row+band]*x[k];x[row]=sum/a[row][band];}
        return x;
    }
}
