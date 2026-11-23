package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * The fired coil's local solve (batch 2026-11-23-drum-island-hold, P2, FURNACE_OUTLET_PLAN.md section 4): the coil reads its
 * set enthalpy at the pressure its outlet has in the step, on a parabola sampled with its curve, and takes the heat that
 * puts its outlet fitting on the set point within the step. The rig: a wide-boiling mixture (equal masses of n-pentane and
 * three crude cuts) from a 10 bar supply at 380 K through a fired coil set to 520 K into a junction, then a short run to a
 * void at 3 bar. The coil's outlet flashes: at a fixed enthalpy its temperature moves with its pressure.
 */
class FiredCoilOutletTest {
    private static final Runnable NOOP=()->{};
    private static final FluidThermodynamics MODEL=com.wormzjl.icheme.fluid.support.FluidTestSupport.model(MaterialCatalog.bundled(),"icheme:refinery");
    private static final List<String> MIXTURE=List.of("N-pentane","crude_pc03","crude_pc05","crude_pc08");
    private static final long SUPPLY=1,FITTING=2,SINK=3,COIL=10,RUN=11;
    private static final double SET=520,INLET=380,SUPPLY_PRESSURE=10e5,SINK_PRESSURE=3e5,DUTY=1e8,DT=1;
    private static final PipeResistance.Geometry TUBE=new PipeResistance.Geometry(50,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final PipeResistance.Geometry LINE=new PipeResistance.Geometry(10,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);

    /** One m3 of the mixture at {@code t} and {@code p}. */
    private static FluidThermodynamics.State mixture(double t,double p) {
        var w=MODEL.molecularWeights();var n=new double[w.length];
        for(String id:MIXTURE)n[MODEL.components().indexOf(id)]=250/w[MODEL.components().indexOf(id)];
        var once=MODEL.flashTP(t,p,n,NOOP);
        for(int c=0;c<n.length;c++)n[c]/=once.volume();
        return MODEL.flashTP(t,p,n,NOOP);
    }
    private static PassiveNetwork rig(HeatLaw law,PassiveNetwork.Reservoir fitting,PipeResistance.Geometry tube) {
        var supply=new PassiveNetwork.Reservoir(SUPPLY,0,mixture(INLET,SUPPLY_PRESSURE),NodeKind.GENERATOR);
        var sink=new PassiveNetwork.Reservoir(SINK,0,mixture(SET,SINK_PRESSURE),NodeKind.VOID);
        return new PassiveNetwork(List.of(supply,fitting,sink),List.of(new PassiveNetwork.Pipe(COIL,0,1,tube).withHeat(law),new PassiveNetwork.Pipe(RUN,1,2,LINE)));
    }
    private static PassiveNetwork.Reservoir fitting(){return new PassiveNetwork.Reservoir(FITTING,0,mixture(SET,SINK_PRESSURE),NodeKind.JUNCTION);}
    private static PassiveIntervalSolver.Result interval(PassiveNetwork graph) {
        var settings=PassiveIntervalSolver.Settings.defaults();
        return new PassiveIntervalSolver(MODEL).solve(graph,5,settings,NOOP);
    }
    /** {@code graph} after {@code count} intervals of 5 s. */
    private static PassiveIntervalSolver.Result settled(PassiveNetwork graph,int count) {
        PassiveIntervalSolver.Result result=null;
        for(int i=0;i<count;i++){result=interval(result==null?graph:result.graph());
            var j=result.graph().reservoirs().get(1).state();
            System.out.printf(Locale.ROOT,"P2_SETTLE interval %d: fitting %.4f K at %.2f kPa, vapour %.4f of its volume, coil %.4f kg/s%n",i,j.temperature(),j.pressure()/1000,j.vaporVolume()/j.volume(),result.endpointFlows()[0]);}
        return result;
    }
    /** {@code graph} with its sink at {@code factor} times its pressure. */
    private static PassiveNetwork sinkAt(PassiveNetwork graph,double factor) {
        var nodes=new ArrayList<>(graph.reservoirs());var sink=nodes.get(2);
        nodes.set(2,new PassiveNetwork.Reservoir(SINK,0,mixture(SET,factor*sink.state().pressure()),NodeKind.VOID));
        return new PassiveNetwork(nodes,graph.pipes(),graph.scheduledTransfers());
    }
    /** {@code graph} with its fitting holding {@code mass} kg of the mixture at {@code t} and its own pressure. */
    private static PassiveNetwork fittingAt(PassiveNetwork graph,double t,double mass) {
        var nodes=new ArrayList<>(graph.reservoirs());var old=nodes.get(1);
        var state=mixture(t,old.state().pressure());
        nodes.set(1,new PassiveNetwork.Reservoir(FITTING,0,state,NodeKind.JUNCTION,PassiveNetwork.mintedJunction(state,mass)));
        return new PassiveNetwork(nodes,graph.pipes(),graph.scheduledTransfers());
    }
    private static double[] amounts(){return PhaseLayout.totalAmounts(mixture(INLET,SUPPLY_PRESSURE));}
    /** The set enthalpy of the mixture at {@code p}, J/kg, on a curve of its own at that pressure. */
    private static double setAt(double p){return curveAt(p).enthalpyAt(SET);}
    private static HeatCurve curveAt(double p){return HeatCurve.sample(MODEL,amounts(),p,SET-120,SET+30,HeatCurve.Films.DEFAULT,MODEL.defaultParticles(),NOOP);}
    private static double booked(List<BoundaryTransfer> boundaries) {
        double sum=0;for(var b:boundaries)if(b.kind()==BoundaryTransfer.Kind.HEAT&&b.nodeId()==COIL)sum+=b.totalEnergyJoule();
        return sum;
    }
    private static double inlet(PassiveNetwork graph){var s=graph.reservoirs().get(0).state();return s.enthalpy()/s.mass();}
    /** One planned step of {@code dt} from {@code graph} on the start flows {@code flows}, its energy closed. */
    private static PassiveStepSolver.Result step(PassiveStepSolver solver,PassiveNetwork graph,double[] flows) {
        var planned=solver.plan(graph,flows,NOOP);
        var result=solver.solve(planned,DT,NOOP);
        double before=0,after=0;
        for(int i=0;i<graph.reservoirs().size();i++)if(!graph.reservoirs().get(i).fixed()){before+=graph.reservoirs().get(i).inventory().internalEnergy();after+=result.inventories().get(i).internalEnergy();}
        System.out.printf(Locale.ROOT,"P2_LEDGER before %.6e J, external %.6e J, pump %.6e J, after %.6e J, gap %.3e J%n",before,result.externalEnergyJoule(),result.pumpWorkJoule(),after,before+result.externalEnergyJoule()+result.pumpWorkJoule()-after);
        assertEquals(before+result.externalEnergyJoule()+result.pumpWorkJoule(),after,1e-9*Math.max(1,Math.abs(after)),"the island's energy closes");
        return result;
    }

    /**
     * (1) The sink's pressure raised 30 % between two intervals: in the next step the fitting's pressure rises within the
     * step. The stream (the coil's heat less its fitting's share) is delivered within 0.05 K of the set point at the
     * fitting's end pressure, and the fitting itself ends there within 0.05 K. The law of the step's start pressure
     * would have delivered it at the temperature printed. (3) The booked heat is the row's: {@link StepEquations#sideHeat}
     * at the solved pressure, and the island's energy closes.
     */
    @Test void theStreamIsDeliveredAtTheSetPointAtTheStepsEndPressure() {
        var steady=settled(rig(new FiredCoil(SET,DUTY,1,0),fitting(),TUBE),6);
        var raised=sinkAt(steady.graph(),1.3);
        var solver=new PassiveStepSolver(MODEL);
        var result=step(solver,raised,steady.endpointFlows());
        double p0=raised.reservoirs().get(1).state().pressure(),p=result.states().get(1).pressure(),q=result.massFlows()[0];
        double heat=booked(result.boundaries())/DT,hIn=inlet(raised);
        var start=raised.reservoirs().get(1);double mass=PassiveNetwork.bufferMass(start,MODEL),held=start.inventory().internalEnergy()/mass;
        double truth=setAt(p),fit=Math.clamp(mass/DT*(truth-held),-q*(truth-hIn),q*(truth-hIn));
        var end=curveAt(p);
        double stream=end.temperatureAt(hIn+(heat-fit)/q),before=end.temperatureAt(setAt(p0)),fitting=result.states().get(1).temperature();
        System.out.printf(Locale.ROOT,"P2_MOVE fitting %.2f -> %.2f kPa (%+.2f kPa), %.4f kg/s, buffer %.3f kg; set enthalpy %.1f -> %.1f J/kg; heat %.1f W, fit %.1f W;"
                +" stream at %.4f K (the start pressure's law: %.4f K), fitting at %.4f K%n",p0/1000,p/1000,(p-p0)/1000,q,mass,setAt(p0),truth,heat,fit,stream,before,fitting);
        assertTrue(p-p0>30e3,"the fitting's pressure moves within the step");
        assertEquals(SET,stream,.05,"the stream at the set point at the end pressure");
        assertEquals(SET,fitting,.05,"the fitting on the set point within the step");
        // The booking reads the row's function at the solved pressure: the law on the coil's kept curve and parabola.
        var pipe=raised.pipes().get(0);var curve=solver.sideCurve(raised,pipe,0,NOOP);var line=solver.setLine(pipe,0);
        double row=new FiredCoil(SET,DUTY,1,0).heat(curve,hIn,q,line[1],line[2],p-line[0],mass/DT,held,solver.headroom(pipe.id()));
        var equations=solver.acceptedEquations();var point=solver.acceptedPoint();var solved=equations.states(point);
        double newton=solved.get(1).pressure(),own=equations.sideHeat(0,hIn,q,newton,Math.abs(q));
        System.out.printf(Locale.ROOT,"P2_ROW P0 %.2f kPa, slope %.6e J/kg/Pa, curvature %.6e J/kg/Pa2; law at the end state %.6f W, the row at the Newton's point (%.6f kPa) %.6f W, booked %.6f W, step %.6f s%n",
                line[0]/1000,line[1],line[2],row,newton/1000,own,heat,result.deltaTime());
        assertEquals(own,heat,1e-9*Math.abs(own),"the booked heat is the row's");
    }
    /**
     * (2) A steady coil: into its fitting, the heat is the start pressure's law's to the Newton's rounding; straight into a
     * void, whose pressure is the curve's, bit for bit.
     */
    @Test void aSteadyCoilTakesWhatTheStartPressuresLawGave() {
        var steady=settled(rig(new FiredCoil(SET,DUTY,1,0),fitting(),TUBE),6);
        var solver=new PassiveStepSolver(MODEL);
        var result=step(solver,steady.graph(),steady.endpointFlows());
        var graph=steady.graph();var pipe=graph.pipes().get(0);var curve=solver.sideCurve(graph,pipe,0,NOOP);
        double q=result.massFlows()[0],hIn=inlet(graph),heat=booked(result.boundaries())/DT,before=new FiredCoil(SET,DUTY,1,0).heat(curve,hIn,q);
        var line=solver.setLine(pipe,0);var start=graph.reservoirs().get(1);double mass=PassiveNetwork.bufferMass(start,MODEL);
        double newton=solver.acceptedEquations().states(solver.acceptedPoint()).get(1).pressure();
        System.out.printf(Locale.ROOT,"P2_STEADY fitting %.6f -> %.6f kPa (Newton %.6f kPa), %.6f K; buffer %.4f kg at %.4f J/kg, set %.4f J/kg; flow %.9f kg/s; heat %.6f W, the start pressure's law %.6f W, %+.3e of it; step %.6f s%n",
                start.state().pressure()/1000,result.states().get(1).pressure()/1000,newton/1000,result.states().get(1).temperature(),mass,start.inventory().internalEnergy()/mass,curve.enthalpyAt(SET),q,heat,before,(heat-before)/before,result.deltaTime());
        var equations=solver.acceptedEquations();
        System.out.printf(Locale.ROOT,"P2_STEADY line P0 %.6f kPa, b %.6e, c %.6e; the row at the Newton's pressure %.6f W, at the start pressure %.6f W, at P0+1 kPa %.6f W%n",line[0]/1000,line[1],line[2],
                equations.sideHeat(0,hIn,q,newton,Math.abs(q)),equations.sideHeat(0,hIn,q,start.state().pressure(),Math.abs(q)),equations.sideHeat(0,hIn,q,start.state().pressure()+1000,Math.abs(q)));
        // The start pressure's law is read on the pass's own curve: the row at the start pressure. The curve sampled again
        // here on the start graph is not the pass's (measured: its set enthalpy differs by 0.5 J/kg, 1.6e-6 of it).
        double law=equations.sideHeat(0,hIn,q,start.state().pressure(),Math.abs(q));
        assertEquals(law,heat,1e-6*law,"to the Newton's rounding");
        assertEquals(before,heat,1e-5*before,"and the law on a curve sampled again");
        // Straight into the void: the receiver stands at the curve's own pressure.
        var supply=graph.reservoirs().get(0);var sink=new PassiveNetwork.Reservoir(SINK,0,mixture(SET,SINK_PRESSURE),NodeKind.VOID);
        var direct=new PassiveNetwork(List.of(supply,sink),List.of(new PassiveNetwork.Pipe(COIL,0,1,TUBE).withHeat(new FiredCoil(SET,DUTY,1,0))));
        var other=new PassiveStepSolver(MODEL);var once=other.solve(direct,DT,NOOP);
        double flow=once.massFlows()[0],three=new FiredCoil(SET,DUTY,1,0).heat(other.sideCurve(direct,direct.pipes().get(0),0,NOOP),hIn,flow);
        System.out.printf(Locale.ROOT,"P2_VOID %.6f kg/s, booked %.9f J, the law's %.9f J%n",flow,booked(once.boundaries()),DT*three);
        assertEquals(DT*three,booked(once.boundaries()),0,"bit for bit");
    }
    /** (4) The fitting holds ten times what passes in a step and the sink's pressure is raised 30 %: the fitting ends the interval within 0.05 K of the set point. */
    @Test void aLargeFittingEndsTheIntervalOnTheSetPoint() {
        var first=settled(rig(new FiredCoil(SET,DUTY,1,0),fitting(),TUBE),3);
        double q=first.endpointFlows()[0];
        var large=fittingAt(first.graph(),first.graph().reservoirs().get(1).state().temperature(),10*q*DT);
        var steady=settled(large,4);
        var result=interval(sinkAt(steady.graph(),1.3));
        var j=result.graph().reservoirs().get(1);
        System.out.printf(Locale.ROOT,"P2_LARGE buffer %.3f kg (%.3f kg passing per step); fitting %.2f -> %.2f kPa, ends at %.4f K%n",
                PassiveNetwork.bufferMass(j,MODEL),q*DT,steady.graph().reservoirs().get(1).state().pressure()/1000,j.state().pressure()/1000,j.state().temperature());
        assertEquals(10*q*DT,PassiveNetwork.bufferMass(j,MODEL),1e-6*q*DT,"the buffer keeps its mass");
        assertEquals(SET,j.state().temperature(),.05);
    }
    /**
     * (5) A trickle into a fitting 100 K below the set point, holding a hundred times what passes in a step: the stream is
     * delivered at no more than twice its rise, and the fitting approaches the set point one way over the following intervals.
     */
    @Test void aTrickleIsGivenAtMostTwiceItsRise() {
        var trickle=new PipeResistance.Geometry(50,.01,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
        var steady=settled(rig(new FiredCoil(SET,DUTY,1,0),fitting(),trickle),3);
        double q=steady.endpointFlows()[0];
        var cold=fittingAt(steady.graph(),SET-100,100*q*DT);
        var solver=new PassiveStepSolver(MODEL);
        var result=step(solver,cold,steady.endpointFlows());
        double flow=result.massFlows()[0],hIn=inlet(cold),rise=setAt(result.states().get(1).pressure())-hIn,heat=booked(result.boundaries())/DT;
        System.out.printf(Locale.ROOT,"P2_TRICKLE %.6f kg/s, rise %.1f J/kg; heat %.4f W, %.6f of twice the rise; fitting %.4f -> %.4f K%n",
                flow,rise,heat,heat/(2*flow*rise),cold.reservoirs().get(1).state().temperature(),result.states().get(1).temperature());
        assertTrue(heat<=2*flow*rise*(1+1e-3),"at most twice the stream's rise");
        assertTrue(heat>=2*flow*rise*(1-1e-3),"and all of it while the fitting is far below");
        var graph=cold;double last=cold.reservoirs().get(1).state().temperature();
        for(int i=0;i<6;i++) {
            var next=interval(graph);double t=next.graph().reservoirs().get(1).state().temperature();
            System.out.printf(Locale.ROOT,"P2_TRICKLE interval %d: fitting %.4f K%n",i,t);
            assertTrue(t>=last-1e-6,"one way: "+last+" to "+t);
            assertTrue(t<=SET+.05,"never past the set point: "+t);
            last=t;graph=next.graph();
        }
    }
    /**
     * (6) The duty just above the stream's own demand (1.05 times it) and a cold fitting holding enough that its heat would
     * be about half the stream's: the fitting's heat is bounded by what the duty left over the stream's demand as the step
     * was planned (its headroom), so the step's heat is at most the duty plus the stream's own change inside the step, and
     * the fitting approaches the set point one way over the following steps. The form that planned the firing share on the
     * stream and the fitting together and left the fitting's heat free in the step gave 1.0082 and 1.0134 times the duty on
     * the same two cases (measured on this rig before the bound).
     */
    @Test void theDutyCapsTheStreamAndItsFittingTogether() {
        var steady=settled(rig(new FiredCoil(SET,DUTY,1,0),fitting(),TUBE),4);
        double q0=steady.endpointFlows()[0],hIn=inlet(steady.graph()),p0=steady.graph().reservoirs().get(1).state().pressure(),demand=q0*(setAt(p0)-hIn),duty=1.05*demand;
        var graph=steady.graph();var pipes=new ArrayList<>(graph.pipes());pipes.set(0,pipes.get(0).withHeat(new FiredCoil(SET,duty,1,0)));
        var lean=new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());
        for(double[] fitting:new double[][]{{2,500},{20,50}}) {
            var capped=fittingAt(lean,SET-fitting[0],fitting[1]);var solver=new PassiveStepSolver(MODEL);
            var planned=solver.plan(capped,steady.endpointFlows(),NOOP);var pipe=capped.pipes().get(0);
            var coil=(FiredCoil)planned.pipes().get(0).heat();double headroom=solver.headroom(pipe.id());
            var result=solver.solve(planned,DT,NOOP);
            double heat=booked(result.boundaries())/DT,q=result.massFlows()[0];
            var curve=solver.sideCurve(capped,pipe,0,NOOP);var line=solver.setLine(pipe,0);
            double p=solver.acceptedEquations().states(solver.acceptedPoint()).get(1).pressure();
            double stream=q*(coil.setEnthalpy(curve,line[1],line[2],p-line[0])-hIn),startStream=q0*(curve.enthalpyAt(SET)-hIn),change=stream-startStream;
            System.out.printf(Locale.ROOT,"P2_DUTY fitting %.0f K below, %.0f kg: demand %.1f W, duty %.1f W; firing %.6f, headroom %.1f W; in the step %.1f W (%.6f of the duty),"
                    +" the stream's own change %.1f W, the duty plus it %.1f W; flow %.4f -> %.4f kg/s, fitting %.3f -> %.3f kPa%n",
                    fitting[0],fitting[1],demand,duty,coil.firing(),headroom,heat,heat/duty,change,duty+change,q0,q,p0/1000,p/1000);
            assertEquals(1,coil.firing(),"the stream alone is within the duty");
            assertEquals(duty-startStream,headroom,1e-9*duty,"the headroom: the duty less the stream's start demand");
            assertTrue(heat<=(duty+change)*(1+1e-5),"at most the duty plus the stream's own change in the step");
            // The following steps, one interval of one step each: the fitting warms one way.
            var next=capped;double last=fitting(capped);
            for(int k=0;k<6;k++) {
                var r=new PassiveIntervalSolver(MODEL).solve(next,DT,PassiveIntervalSolver.Settings.defaults(),NOOP);
                double t=fitting(r.graph());
                System.out.printf(Locale.ROOT,"P2_DUTY step %d: fitting %.4f K, %d steps%n",k,t,r.acceptedSubsteps());
                assertTrue(t>=last-1e-6&&t<=SET+.05,"one way to the set point: "+last+" to "+t);
                last=t;next=r.graph();
            }
        }
    }
    private static double fitting(PassiveNetwork graph){return graph.reservoirs().get(1).state().temperature();}
    /** Two supplies' pipes into the fitting, then the run to the sink: {@code second} the second supply's connection. */
    private static PassiveNetwork twoInto(PassiveNetwork.Reservoir fitting,HeatLaw first,PassiveNetwork.Reservoir otherSupply,HeatLaw second) {
        var supply=new PassiveNetwork.Reservoir(SUPPLY,0,mixture(INLET,SUPPLY_PRESSURE),NodeKind.GENERATOR);
        var sink=new PassiveNetwork.Reservoir(SINK,0,mixture(SET,SINK_PRESSURE),NodeKind.VOID);
        var a=new PassiveNetwork.Pipe(COIL,0,1,TUBE).withHeat(first);
        var b=second==null?new PassiveNetwork.Pipe(COIL+2,3,1,TUBE):new PassiveNetwork.Pipe(COIL+2,3,1,TUBE).withHeat(second);
        return new PassiveNetwork(List.of(supply,fitting,sink,otherSupply),List.of(a,new PassiveNetwork.Pipe(RUN,1,2,LINE),b));
    }
    /**
     * (7) Two coils at one set point into one fitting holding ten times what passes in a step, the sink's pressure raised
     * 30 %: each coil takes its share of the fitting's heat by its flow, so the fitting ends each step within 0.05 K of the
     * set point and its miss keeps one sign from step to step. Each coil taking the whole of it would have left the misses
     * printed (computed from the first step's numbers, not run): opposite signs, the second the first times the buffer's
     * weight m/dt / (m/dt + In).
     */
    @Test void twoCoilsShareTheirFittingsHeat() {
        var otherSupply=new PassiveNetwork.Reservoir(SUPPLY+3,0,mixture(INLET,SUPPLY_PRESSURE),NodeKind.GENERATOR);
        var first=settled(twoInto(fitting(),new FiredCoil(SET,DUTY,1,0),otherSupply,new FiredCoil(SET,DUTY,1,0)),3);
        double in=first.endpointFlows()[0]+first.endpointFlows()[2];
        var steady=settled(fittingAt(first.graph(),fitting(first.graph()),10*in*DT),3);
        var next=sinkAt(steady.graph(),1.3);double held=next.reservoirs().get(1).inventory().internalEnergy()/PassiveNetwork.bufferMass(next.reservoirs().get(1),MODEL);
        double[] misses=new double[6];double pressure=0;
        for(int k=0;k<misses.length;k++) {
            var r=new PassiveIntervalSolver(MODEL).solve(next,DT,PassiveIntervalSolver.Settings.defaults(),NOOP);
            misses[k]=fitting(r.graph())-SET;if(k==0)pressure=r.graph().reservoirs().get(1).state().pressure();
            System.out.printf(Locale.ROOT,"P2_TWO step %d: fitting %+.5f K off the set point at %.3f kPa, coils %.4f and %.4f kg/s, %d steps%n",
                    k,misses[k],r.graph().reservoirs().get(1).state().pressure()/1000,r.endpointFlows()[0],r.endpointFlows()[2],r.acceptedSubsteps());
            next=r.graph();
        }
        var curve=curveAt(pressure);double cp=(curve.enthalpyAt(SET+1)-curve.enthalpyAt(SET-1))/2,weight=10*in/(10*in+in);
        double gap=held-curve.enthalpyAt(SET),whole1=-weight*gap,whole2=-weight*whole1;
        System.out.printf(Locale.ROOT,"P2_TWO the whole fit to each coil (computed): %+.4f K, then %+.4f K (start gap %.1f J/kg, %.1f J/kg per K)%n",whole1/cp,whole2/cp,gap,cp);
        for(int k=0;k<misses.length;k++) {
            assertEquals(0,misses[k],.05,"step "+k);
            if(k>0&&Math.abs(misses[k])>1e-3&&Math.abs(misses[k-1])>1e-3)assertEquals(Math.signum(misses[k-1]),Math.signum(misses[k]),"one sign: "+Arrays.toString(misses));
        }
    }
    /**
     * (8) A coil and an unheated stream at 450 K into one fitting that starts at 450 K: the coil's share of the fitting's
     * heat is its share of the inflow, so the fitting warms one way and ends between its start and the set point.
     */
    @Test void aCoilBesideAnUnheatedStreamWarmsItsFittingOneWay() {
        var otherSupply=new PassiveNetwork.Reservoir(SUPPLY+3,0,mixture(450,SUPPLY_PRESSURE),NodeKind.GENERATOR);
        var first=settled(twoInto(fitting(),new FiredCoil(SET,DUTY,1,0),otherSupply,null),2);
        double in=first.endpointFlows()[0]+first.endpointFlows()[2];
        var next=fittingAt(first.graph(),450,10*in*DT);double last=fitting(next);
        for(int k=0;k<6;k++) {
            var r=interval(next);double t=fitting(r.graph());
            System.out.printf(Locale.ROOT,"P2_MIXED interval %d: fitting %.4f K, coil %.4f kg/s, unheated %.4f kg/s%n",k,t,r.endpointFlows()[0],r.endpointFlows()[2]);
            assertTrue(t>=last-1e-6,"one way: "+last+" to "+t);
            assertTrue(t>450&&t<SET,"between its start and the set point: "+t);
            last=t;next=r.graph();
        }
    }
}
