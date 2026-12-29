package com.wormzjl.icheme.science.fluid.network;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A gas main on which every valve has a set flow (batch 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md section 44): four supplies at
 * 150, 80, 40 and 25 bar, each behind a check valve, and one user at 22 bar. A flow valve passes at most its set. The main stands where the supplies over its pressure
 * bring what the user takes: at the user, whose valve stands open, where all of them bring less than it asks for; else at the weakest
 * supply that is still needed, whose valve stands open and passes the rest.
 */
class StandingValveTest extends PortFixture {
    private static final PipeResistance.Geometry LINE=new PipeResistance.Geometry(5,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final UUID SENSOR=new UUID(7,9);
    private static final double[] BAR={150,80,40,25},SETS={1.8,.4,.5,1.1};
    private static final int MAIN=8,USER=4;

    private static PassiveNetwork.Pipe valve(int edge,double flow) {
        return new PassiveNetwork.Pipe(101+edge,edge==USER?MAIN:4+edge,edge==USER?MAIN+1:MAIN,LINE,new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,flow,SENSOR,0));
    }
    private PassiveNetwork main(double[] sets,double user) {
        var nodes=new ArrayList<PassiveNetwork.Reservoir>();
        for(int k=0;k<4;k++)nodes.add(new PassiveNetwork.Reservoir(1+k,0,nitrogenAt(BAR[k]*1e5),PassiveNetwork.NodeKind.GENERATOR));
        for(int k=0;k<4;k++)nodes.add(PassiveNetwork.placeholderJunction(11+k,0,nitrogenAt(BAR[k]*1e5)));
        nodes.add(PassiveNetwork.placeholderJunction(20,0,nitrogenAt(23e5)));nodes.add(new PassiveNetwork.Reservoir(30,0,nitrogenAt(22e5),PassiveNetwork.NodeKind.VOID));
        var pipes=new ArrayList<PassiveNetwork.Pipe>();for(int k=0;k<5;k++)pipes.add(valve(k,k==USER?user:sets[k]));
        for(int k=0;k<4;k++)pipes.add(new PassiveNetwork.Pipe(111+k,k,4+k,List.of(LINE),new FlowControl.Passive(),0,null,PassiveNetwork.PhasePort.BULK,PassiveNetwork.PhasePort.BULK,2));
        return PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model);
    }
    /**
     * Three slices of the main on {@code sets} and {@code user}; where {@code before} is not NaN, after one in which the strongest supply, set to all a user of {@code before} asks for, has the
     * main at its own pressure and the others shut. In each slice no valve is over its set, the main passes on what it gets, and every valve is as in the first.
     */
    private PassiveIntervalSolver.Result run(double[] sets,double user,double before) {
        boolean pressed=!Double.isNaN(before);var graph=pressed?main(new double[]{10,sets[1],sets[2],sets[3]},before):main(sets,user);
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;List<FlowControl.Mode> modes=null;
        for(int slice=pressed?0:1;slice<4;slice++) {
            if(slice==1&&pressed) {
                assertEquals(List.of(FlowControl.Mode.VALVE_OPEN,FlowControl.Mode.CLOSED,FlowControl.Mode.CLOSED,FlowControl.Mode.CLOSED),committed.endpointModes().subList(0,USER),describe(committed));
                var pipes=new ArrayList<>(graph.pipes());for(int k=0;k<5;k++)pipes.set(k,valve(k,k==USER?user:sets[k]));graph=new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());
            }
            solver.replayStart(graph,committed);committed=solver.solve(graph,1,PassiveIntervalSolver.Settings.defaults(),NOOP);graph=committed.graph();
            assertEquals(1,committed.advancedSeconds(),0,"slice "+slice+" commits whole");
            if(slice==0)continue;
            var flows=committed.endpointFlows();double in=0;
            for(int k=0;k<5;k++){double set=k==USER?user:sets[k];assertTrue(flows[k]<=set*(1+1e-8),"valve "+k+" is over its set of "+set+": "+describe(committed));if(k<USER)in+=flows[k];}
            assertEquals(in,flows[USER],1e-7,describe(committed));
            if(modes==null)modes=List.copyOf(committed.endpointModes());
            assertEquals(modes,committed.endpointModes(),"slice "+slice);
        }
        return committed;
    }
    private static String describe(PassiveIntervalSolver.Result run) {
        return Arrays.toString(run.endpointFlows())+" "+run.endpointModes()+" main "+run.graph().reservoirs().get(MAIN).state().pressure()+" Pa";
    }
    private static void passes(PassiveIntervalSolver.Result run,double... flows){for(int k=0;k<flows.length;k++)assertEquals(flows[k],run.endpointFlows()[k],1e-6,"valve "+k+": "+describe(run));}

    /** The supplies bring less than the user asks for: each gives its set, and the user's valve stands open. */
    @Test void aUserStandsWhereItsSuppliesBringLess() {
        var run=run(SETS,5,Double.NaN);passes(run,1.8,.4,.5,1.1,3.8);
        assertEquals(FlowControl.Mode.VALVE_OPEN,run.endpointModes().get(USER),describe(run));
    }

    /** They could bring more than it takes: the weakest one stands open with what is left, or is shut, and no other passes more than its set for it. */
    @Test void theWeakestSupplyNeededGivesTheRest() {
        passes(run(SETS,2.9,Double.NaN),1.8,.4,.5,.2,2.9);
        passes(run(SETS,2.5,Double.NaN),1.8,.4,.3,0,2.5);
        passes(run(new double[]{1,1,1,1},2.5,Double.NaN),1,1,.5,0,2.5);
    }

    /** The strongest supply had the main at its pressure and the others shut, and gives its set and no more: the main falls, and the others come back. */
    @Test void aSupplyThatStoodAloneGivesNoMoreThanItsSet() {
        var run=run(SETS,5,1.4);passes(run,1.8,.4,.5,1.1,3.8);
        assertEquals(FlowControl.Mode.VALVE_REGULATING,run.endpointModes().get(0),describe(run));assertEquals(FlowControl.Mode.VALVE_OPEN,run.endpointModes().get(USER),describe(run));
        passes(run(SETS,2.9,1.4),1.8,.4,.5,.2,2.9);
    }

    /** With the other supplies set to nothing the strongest gives its set and the user stands with that. */
    @Test void aSupplyAloneGivesItsSet() {
        passes(run(new double[]{1.8,0,0,0},2.9,Double.NaN),1.8,0,0,0,1.8);
    }
}
