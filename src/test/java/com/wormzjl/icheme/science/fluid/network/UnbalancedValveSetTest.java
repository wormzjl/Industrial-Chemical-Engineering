package com.wormzjl.icheme.science.fluid.network;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A gas header whose every way in and out is a flow valve (batch 2026-12-23-test-world-hydroprocessing, fault 24): two supplies
 * at 160 and 170 bar, an outlet into 150 bar and a branch into 158 bar that passes only where the header stands above it. Where
 * the set flows do not balance no pressure of the header gives them all, and the plant's header moves until one valve stands
 * wide open. The hydroprocessing unit's recycle header held its network for good in a feed outage: 1.264 kg/s came, its
 * quench valve asked for 1.53, and the reactor's own line was shut.
 */
class UnbalancedValveSetTest extends PortFixture {
    private static final PipeResistance.Geometry LINE=new PipeResistance.Geometry(5,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final UUID SENSOR=new UUID(7,9);
    private static final int FIRST=0,SECOND=1,OUTLET=2,BRANCH=3;

    private PassiveNetwork.Pipe valve(long id,int from,int to,double flow) {
        return new PassiveNetwork.Pipe(id,from,to,LINE,new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,flow,SENSOR,0));
    }
    private PassiveNetwork header(double first,double second,double outlet,double branch) {
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,nitrogenAt(160e5),PassiveNetwork.NodeKind.GENERATOR),new PassiveNetwork.Reservoir(2,0,nitrogenAt(170e5),PassiveNetwork.NodeKind.GENERATOR),
                PassiveNetwork.placeholderJunction(3,0,nitrogenAt(151e5)),PassiveNetwork.placeholderJunction(4,0,nitrogenAt(151e5)),
                new PassiveNetwork.Reservoir(5,0,nitrogenAt(150e5),PassiveNetwork.NodeKind.VOID),new PassiveNetwork.Reservoir(6,0,nitrogenAt(158e5),PassiveNetwork.NodeKind.VOID));
        var pipes=List.of(valve(11,0,2,first),valve(12,1,2,second),valve(13,3,4,outlet),valve(14,3,5,branch),new PassiveNetwork.Pipe(15,2,3,LINE));
        return PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model);
    }
    private PassiveIntervalSolver.Result run(double first,double second,double outlet) {
        var balanced=header(.6,.6,1.2,10);
        return run(balanced,balanced.reservoirs().get(5),header(first,second,outlet,10).pipes().subList(0,BRANCH),balanced.pipes().get(BRANCH));
    }
    /** Three slices of the valves {@code asked} and the branch {@code branch} to {@code end} after one of the balanced header, each of which commits whole. */
    private PassiveIntervalSolver.Result run(PassiveNetwork balanced,PassiveNetwork.Reservoir end,List<PassiveNetwork.Pipe> asked,PassiveNetwork.Pipe branch) {
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;var graph=balanced;
        for(int slice=0;slice<4;slice++) {
            if(slice==1) {
                var nodes=new ArrayList<>(graph.reservoirs());nodes.set(5,end);var pipes=new ArrayList<>(asked);pipes.add(branch);pipes.add(graph.pipes().getLast());
                graph=new PassiveNetwork(nodes,pipes,graph.scheduledTransfers());
            }
            solver.replayStart(graph,committed);committed=solver.solve(graph,1,PassiveIntervalSolver.Settings.defaults(),NOOP);graph=committed.graph();
            assertEquals(1,committed.advancedSeconds(),0,"slice "+slice+" commits whole");
        }
        return committed;
    }
    private static String describe(PassiveIntervalSolver.Result run) {
        return Arrays.toString(run.endpointFlows())+" "+run.endpointModes()+" header "+run.graph().reservoirs().get(3).state().pressure()+" Pa";
    }

    /** The outlet asks for more than the supplies bring: the header falls to the outlet's pressure and its valve stands open. */
    @Test void anOutletAskedForMoreThanComesStandsOpen() {
        var run=run(.6,.6,1.5);var flows=run.endpointFlows();
        assertEquals(1.2,flows[OUTLET],1e-6,describe(run));
        assertEquals(FlowControl.Mode.VALVE_OPEN,run.endpointModes().get(OUTLET),describe(run));
        assertEquals(0,flows[BRANCH],0,describe(run));
        assertTrue(run.graph().reservoirs().get(3).state().pressure()<150.5e5,"the header stands just over the outlet's 150 bar: "+describe(run));
    }

    /** The same with a piston compressor for the second supply: its displacement gives a flow, and no pressure of the header. */
    @Test void aCompressorsFlowIsAsSetAsAValves() {
        var balanced=header(.6,.6,1.2,10);var nodes=new ArrayList<>(balanced.reservoirs());nodes.set(1,new PassiveNetwork.Reservoir(2,0,nitrogenAt(140e5),PassiveNetwork.NodeKind.GENERATOR));
        double volume=.6/nitrogenAt(140e5).mass();var pipes=new ArrayList<>(balanced.pipes());pipes.set(SECOND,new PassiveNetwork.Pipe(12,1,2,LINE,new FlowControl.Compressor(volume,3)));
        var asked=new ArrayList<>(pipes.subList(0,BRANCH));asked.set(OUTLET,valve(13,3,4,1.5));
        var run=run(new PassiveNetwork(nodes,pipes),nodes.get(5),asked,pipes.get(BRANCH));var flows=run.endpointFlows();
        assertEquals(.6,flows[SECOND],.02,describe(run));
        assertEquals(flows[FIRST]+flows[SECOND],flows[OUTLET],1e-6,describe(run));
        assertEquals(FlowControl.Mode.VALVE_OPEN,run.endpointModes().get(OUTLET),describe(run));
        assertEquals(0,flows[BRANCH],0,describe(run));
    }

    /** The supplies are asked for more than the outlet takes: the header rises until the branch into the higher pressure takes the rest. */
    @Test void aHeaderWithMoreThanItsOutletTakesOpensItsBranch() {
        var run=run(.6,.6,1);var flows=run.endpointFlows();
        assertEquals(1,flows[OUTLET],1e-6,describe(run));
        assertEquals(.2,flows[BRANCH],1e-6,describe(run));
        assertTrue(run.graph().reservoirs().get(3).state().pressure()>158e5,"the header stands over the branch's 158 bar: "+describe(run));
    }

    /**
     * A third supply at 140 bar, asked for all it has, is shut by the header over it, and the other two bring more than the
     * outlet takes: the header rises to the weaker one, whose valve stands open and passes what is left.
     */
    @Test void aSupplyOfTooMuchGivesWay() {
        var weak=new PassiveNetwork.Reservoir(6,0,nitrogenAt(140e5),PassiveNetwork.NodeKind.GENERATOR);
        var committed=run(header(.6,.6,1.2,0),weak,header(.6,.6,1,0).pipes().subList(0,BRANCH),valve(14,5,2,10));var flows=committed.endpointFlows();
        assertEquals(.4,flows[FIRST],1e-6,describe(committed));assertEquals(.6,flows[SECOND],1e-6,describe(committed));assertEquals(1,flows[OUTLET],1e-6,describe(committed));
        assertEquals(0,flows[BRANCH],0,describe(committed));assertEquals(160e5,committed.graph().reservoirs().get(3).state().pressure(),.5e5,describe(committed));
    }
}
