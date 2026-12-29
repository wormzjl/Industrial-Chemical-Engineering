package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.machine.CentrifugalPump;
import com.wormzjl.icheme.science.plant.port.CheckLaw;
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * What an interval tells of a port asked for ({@link PortAnswer}; batch 2026-12-25-amine-absorption, CHECK_VALVE_CUT_PLAN.md step 1): the slope of the
 * line's pressure in its flow, from one solution on the last step's factors, against the same step solved twice more with the port's pressure (its valve
 * wide open) or its flow (its valve regulating) moved a little to either side.
 */
class PortSlopeTest extends PortFixture {
    private static final double BAR=1e5,OPEN=1000;
    private static final long PORT=1;

    @AfterEach void counters(){SolverDiagnostics.ENABLED=false;SolverDiagnostics.reset();}

    /** A line behind one port. {@code told}: the flow its valve regulates to, kg/s; {@code step}: the interval's one step, s; {@code least}: what the slope may miss by, a share. */
    private record Line(String name,PassiveNetwork graph,double told,double step,double least) {
        PassiveNetwork.Reservoir port(){return graph.reservoirs().getFirst();}
        boolean gives(){return port().kind()==PassiveNetwork.NodeKind.GENERATOR;}
        /** The port's connection, the first of the graph. */
        int edge(){return 0;}
    }
    private static PipeResistance.Geometry line(double length,double bore){return new PipeResistance.Geometry(length,bore,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);}
    private static FlowControl worked(){return new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,1,PortPlan.COLUMN_SENSOR,0);}
    private PassiveNetwork.Reservoir gives(long id,FluidThermodynamics.State state){return new PassiveNetwork.Reservoir(id,0,state,PassiveNetwork.NodeKind.GENERATOR);}
    private PassiveNetwork.Reservoir takes(long id,double pressure){return new PassiveNetwork.Reservoir(id,0,NetworkReduction.ambient(model,pressure),PassiveNetwork.NodeKind.VOID);}
    private PassiveNetwork.Reservoir fitting(long id){return PassiveNetwork.placeholderJunction(id,0,nitrogenAt(2*BAR));}
    private PassiveNetwork minted(List<PassiveNetwork.Reservoir> nodes,PassiveNetwork.Pipe... pipes){return PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,List.of(pipes)),model);}

    private List<Line> lines() {
        var pump=new CentrifugalPump(.02,50,.7,1475);
        return List.of(
                new Line("a pipe behind the port",minted(List.of(gives(PORT,waterSupply(3*BAR)),fitting(2),takes(3,2*BAR)),
                        new PassiveNetwork.Pipe(11,0,1,line(5,.05),worked()),new PassiveNetwork.Pipe(12,1,2,line(50,.05))),3,.2,.02),
                new Line("a pump before the port",minted(List.of(takes(PORT,5.5*BAR),gives(2,waterSupply(1.5*BAR)),fitting(3),fitting(4)),
                        new PassiveNetwork.Pipe(11,3,0,line(5,.1),worked()),new PassiveNetwork.Pipe(12,1,2,line(5,.1)),new PassiveNetwork.Pipe(13,2,3,line(5,.1),new FlowControl.Machine(pump,1,true))),10,.2,.02),
                new Line("a vessel behind the port",minted(List.of(gives(PORT,waterSupply(2.05*BAR)),fitting(2),new PassiveNetwork.Reservoir(3,0,waterUnderNitrogen(.7,2*BAR))),
                        new PassiveNetwork.Pipe(11,0,1,line(1,.05),worked()),new PassiveNetwork.Pipe(12,1,2,line(3,.05))),2,2,.02),
                // The gas the port gives thins as its pressure falls, which the answer leaves out: a share of the loss over the pressure, 1 in 30.
                new Line("a gas line behind the port",minted(List.of(gives(PORT,nitrogenAt(3*BAR)),fitting(2),takes(3,2.9*BAR)),
                        new PassiveNetwork.Pipe(11,0,1,line(5,.05),worked()),new PassiveNetwork.Pipe(12,1,2,line(50,.05))),.05,.2,.04));
    }
    /** A flow valve of 2 kg/s from 10 bar before the port. */
    private Line valved() {
        return new Line("a flow valve before the port",minted(List.of(takes(PORT,2*BAR),gives(2,waterSupply(10*BAR)),fitting(3),fitting(4)),
                new PassiveNetwork.Pipe(11,3,0,line(5,.05),worked()),new PassiveNetwork.Pipe(12,1,2,line(5,.05)),
                new PassiveNetwork.Pipe(13,2,3,line(5,.05),new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,2,new UUID(7,7),0))),1,.2,.02);
    }
    /** The port's plan at {@code pressure} and {@code flow}. */
    private PortPlan plan(Line line,double pressure,double flow) {
        var state=line.port().state();
        var plan=line.gives()?new PortPlan(PORT,PORT,flow,state.temperature(),line.port().inventory().moles()):new PortPlan(PORT,PORT,flow,0,null);
        return plan.at(pressure).asking();
    }
    private PassiveIntervalSolver.Result solve(PassiveIntervalSolver solver,PassiveNetwork graph,double step,PortPlan plan) {
        var result=solver.solve(graph,step,new PassiveIntervalSolver.Settings(step,step,1024),NOOP,step,Map.of(),Map.of(PORT,plan));
        assertEquals(step,result.advancedSeconds(),1e-12);
        return result;
    }
    /** The pressure on the line's side of the port's valve. */
    private static double at(Line line,double port,PassiveIntervalSolver.Result result){return port+(line.gives()?-1:1)*result.endpointHeads()[line.edge()];}

    /** The slope by two more solves of the step from {@code graph}. */
    private double reference(Line line,PassiveNetwork graph,double pressure,double flow,boolean open) {
        double[] q=new double[2],p=new double[2];double step=open?200:1e-3*flow;
        for(int k=0;k<2;k++) {
            double moved=k==0?-step:step,port=pressure+(open?moved:0),set=flow+(open?0:moved);
            var result=solve(new PassiveIntervalSolver(model),graph,line.step(),plan(line,port,set));
            assertEquals(open?FlowControl.Mode.VALVE_OPEN:FlowControl.Mode.VALVE_REGULATING,result.endpointModes().get(line.edge()),line.name());
            q[k]=Math.abs(result.endpointFlows()[line.edge()]);p[k]=at(line,port,result);
        }
        return Math.abs((p[1]-p[0])/(q[1]-q[0]));
    }
    /** The line's graph after its first intervals with the port's valve wide open or regulating; a vessel's as built, for it never settles. */
    private PassiveNetwork settled(Line line,double pressure,double flow) {
        var graph=line.graph();if(graph.reservoirs().getLast().kind()==PassiveNetwork.NodeKind.RESERVOIR)return graph;
        var solver=new PassiveIntervalSolver(model);
        for(int slice=0;slice<6;slice++)graph=solve(solver,graph,line.step(),plan(line,pressure,flow)).graph();
        return graph;
    }

    @Test void theSlopeIsTheOneTwoMoreSolvesGive() {
        double worst=0;
        for(var line:lines())for(boolean open:new boolean[]{true,false}) {
            double pressure=line.port().state().pressure(),flow=open?OPEN:line.told();
            var graph=settled(line,pressure,flow);
            var result=solve(new PassiveIntervalSolver(model),graph,line.step(),plan(line,pressure,flow));
            var answer=result.portAnswers().get(PORT);String what=line.name()+(open?", wide open: ":", regulating: ")+answer;
            assertNotNull(answer,what);assertTrue(answer.flow()>0,what);
            assertEquals(Math.abs(result.endpointFlows()[line.edge()]),answer.flow(),0,what);
            assertEquals(at(line,pressure,result),answer.pressure(),1e-9*pressure,what);
            // No height between them: the next fitting's own pressure.
            var next=result.graph().pipes().get(line.edge());int far=line.gives()?next.second():next.first();
            assertEquals(result.graph().reservoirs().get(far).state().pressure(),answer.still(),1,what);
            double reference=reference(line,graph,pressure,flow,open),off=Math.abs(answer.slope()/reference-1);
            System.out.println("PORT_SLOPE "+what+" reference="+reference+" off="+off);
            assertEquals(reference,answer.slope(),line.least()*reference,what);worst=Math.max(worst,off);
        }
        System.out.println("PORT_SLOPE worst="+worst);
    }

    /** A flow valve before the port holds its flow whatever the port's pressure: the check valve's law reads it as such. Told less than its set, it stands wide open and the line rises to its source. */
    @Test void aRegulatingValvesLineHoldsItsFlow() {
        var line=valved();double pressure=2*BAR;
        var graph=settled(line,pressure,OPEN);
        var answer=solve(new PassiveIntervalSolver(model),graph,line.step(),plan(line,pressure,OPEN)).portAnswers().get(PORT);
        System.out.println("PORT_SLOPE "+line.name()+", wide open: "+answer);
        assertEquals(2,answer.flow(),1e-6);
        assertTrue(answer.slope()*answer.flow()/2>CheckLaw.HOLDS*answer.pressure(),"holds its flow: "+answer);
        graph=settled(line,pressure,line.told());
        answer=solve(new PassiveIntervalSolver(model),graph,line.step(),plan(line,pressure,line.told())).portAnswers().get(PORT);
        double reference=reference(line,graph,pressure,line.told(),false);
        System.out.println("PORT_SLOPE "+line.name()+", regulating: "+answer+" reference="+reference);
        assertEquals(reference,answer.slope(),line.least()*reference,answer.toString());
        assertTrue(answer.pressure()>9*BAR,answer.toString());
    }

    /** On a solver kept from interval to interval, as a network's is, whose factors may be of an interval before: within the half the chord test allows, and how often a Jacobian more was needed. */
    @Test void aKeptSolverAnswersOnItsOwnFactors() {
        SolverDiagnostics.reset();int asked=0;double worst=0;String at="";
        for(var line:lines())for(boolean open:new boolean[]{true,false}) {
            var solver=new PassiveIntervalSolver(model);var graph=line.graph();double pressure=line.port().state().pressure();
            for(int slice=0;slice<10;slice++) {
                // The flow or the pressure moves by a tenth halfway.
                double port=open&&slice>4?pressure+(line.gives()?.005:-.005)*pressure:pressure,flow=open?OPEN:slice>4?1.1*line.told():line.told();
                // One step fills the vessel by a good part of what drives it: later ones pass less than they are told.
                if(slice>0&&graph.reservoirs().getLast().kind()==PassiveNetwork.NodeKind.RESERVOIR)break;
                var before=graph;SolverDiagnostics.ENABLED=true;var result=solve(solver,graph,line.step(),plan(line,port,flow));SolverDiagnostics.ENABLED=false;graph=result.graph();
                var answer=result.portAnswers().get(PORT);
                if(answer==null)continue;
                asked++;
                double reference=reference(line,before,port,flow,open),off=Math.abs(answer.slope()/reference-1);
                if(off>worst){worst=off;at=line.name()+(open?", wide open":", regulating")+", slice "+slice;}
                assertEquals(reference,answer.slope(),.5*reference,line.name()+(open?", wide open":", regulating")+", slice "+slice+": "+answer);
            }
        }
        long answers=SolverDiagnostics.portAnswers.sum(),jacobians=SolverDiagnostics.portAnswerJacobians.sum();
        System.out.println("PORT_SLOPE kept solver: asked="+asked+" worst="+worst+" at "+at+", answers="+answers+" with a Jacobian more="+jacobians);
        assertTrue(asked>0);assertEquals(asked,answers);
    }

    /** Asking reads the interval and moves nothing in it; a port nobody asks tells nothing. */
    @Test void askingMovesNothing() {
        for(var line:lines()) {
            double pressure=line.port().state().pressure();var asking=plan(line,pressure,line.told());
            var quiet=new PortPlan(asking.node(),asking.valve(),asking.massTarget(),asking.temperature(),asking.moles()).at(pressure);
            var told=solve(new PassiveIntervalSolver(model),line.graph(),line.step(),asking);var silent=solve(new PassiveIntervalSolver(model),line.graph(),line.step(),quiet);
            assertEquals(Set.of(PORT),told.portAnswers().keySet(),line.name());assertTrue(silent.portAnswers().isEmpty(),line.name());
            assertArrayEquals(silent.endpointFlows(),told.endpointFlows(),0,line.name());assertArrayEquals(silent.endpointHeads(),told.endpointHeads(),0,line.name());
            for(int i=0;i<line.graph().reservoirs().size();i++)
                assertArrayEquals(silent.graph().reservoirs().get(i).inventory().moles(),told.graph().reservoirs().get(i).inventory().moles(),0,line.name()+", node "+i);
        }
    }
}
