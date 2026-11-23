package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 2026-11-23-drum-island-hold (H2): a bare valve standing open is a plain line for the start closures
 * ({@link OneWayClosures#closeIllegalStarts}) and for the reopening of a closed run ({@link OneWayClosures#reopenable}).
 * The owner's island vented its header to a sink at 101 325 Pa; a flare's open tip (102 742.7 Pa) and a hand valve into
 * an empty open tank (102 614.9 Pa) stood above the header, and each was closed after a converged Newton in every step.
 */
class BareValveStartClosureTest {
    private final FluidThermodynamics model=com.wormzjl.icheme.fluid.support.FluidTestSupport.networkModel();
    private static final double Y=-60;
    private static final int FEED=0,HEADER=1,SINK=2,TIP=3,TANK=4;
    private static final int TO_SINK=1,TO_TIP=2,TO_TANK=3;

    /** A generator, a header junction, a sink at 101 325 Pa, a flare tip at 102 742.7 Pa and an empty open tank whose
     * surface stands at 102 614.9 Pa, all at y -60; the tip's and the tank's lines carry bare valves. */
    private PassiveNetwork island(double feedPressure) {
        var nodes=List.of(new PassiveNetwork.Reservoir(1,Y,NetworkReduction.ambient(model,feedPressure),PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2,Y,NetworkReduction.ambient(model,101500),PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(3,Y,NetworkReduction.ambient(model,101325),PassiveNetwork.NodeKind.VOID),
                new PassiveNetwork.Reservoir(4,Y,NetworkReduction.ambient(model,102742.7),PassiveNetwork.NodeKind.VOID),
                PassiveNetwork.emptyVessel(5,Y,50,12,true,model));
        var line=new PipeResistance.Geometry(5,.1,.000045,0);
        var tip=new FlowControl.ControlValve(FlowControl.ValveSource.FLARE,200000,1,.01,FlowControl.ControlValve.FLARE_SENSOR,0);
        var hand=new FlowControl.ControlValve(FlowControl.ValveSource.NONE,200000,1,.01,null,0);
        assertTrue(tip.bare()&&hand.bare(),"an open tip and a valve lacking its components regulate nothing");
        return new PassiveNetwork(nodes,List.of(new PassiveNetwork.Pipe(10,FEED,HEADER,line,new FlowControl.Passive()),new PassiveNetwork.Pipe(11,HEADER,SINK,line,new FlowControl.Passive()),
                new PassiveNetwork.Pipe(12,HEADER,TIP,line,tip),new PassiveNetwork.Pipe(13,HEADER,TANK,line,hand)));
    }
    private static PassiveNetwork withFeed(PassiveNetwork graph,PassiveNetwork.Reservoir feed) {
        var nodes=new ArrayList<>(graph.reservoirs());nodes.set(FEED,feed);
        return new PassiveNetwork(nodes,graph.pipes());
    }

    @Test void linesIntoHigherBoundariesAreClosedBeforeTheFirstPass() {
        var solver=new PassiveIntervalSolver(model);var settings=PassiveIntervalSolver.Settings.defaults();
        var graph=island(102000);
        // The first interval: no solve accepted on this structure yet, so the pass loop closes what its points show.
        var first=solver.solve(graph,20,settings,()->{});
        assertEquals(20,first.advancedSeconds(),1e-9);
        assertTrue(first.averageMassFlows()[TO_SINK]>.01,"the header vents to the sink: "+first.averageMassFlows()[TO_SINK]);
        assertEquals(0,first.averageMassFlows()[TO_TIP],0,"nothing comes out of the tip's void");
        assertEquals(0,first.averageMassFlows()[TO_TANK],0,"nothing comes out of the empty tank");
        double header=first.graph().reservoirs().get(HEADER).state().pressure();
        assertTrue(header<102614.9,"the header stands below the tank's surface and the tip: "+header);
        // The second interval, on the carried solver: both lines are closed from the start point, one pass a step.
        SolverDiagnostics.reset();SolverDiagnostics.ENABLED=true;PassiveIntervalSolver.Result second;
        try{second=solver.solve(first.graph(),20,settings,()->{});}finally{SolverDiagnostics.ENABLED=false;}
        assertEquals(20,second.advancedSeconds(),1e-9);
        assertEquals(0,second.rejectedSubsteps(),"no step is refused");
        assertEquals(second.acceptedSubsteps(),SolverDiagnostics.activeSetPasses.sum(),"one pass a step: no closure is left for a converged pass to find");
        assertEquals(0,second.averageMassFlows()[TO_TIP],0);assertEquals(0,second.averageMassFlows()[TO_TANK],0);
        assertEquals(first.averageMassFlows()[TO_SINK],second.averageMassFlows()[TO_SINK],1e-6*first.averageMassFlows()[TO_SINK],"the vent is the same");
    }

    /** A start closure is a statement about the start point. Where the step's own end states drive the line the allowed
     * way, the step is solved again with the line open: the feed raised to 110 kPa lifts the header above the tip. */
    @Test void aLineClosedAtTheStartOpensWithinTheStepThatDrivesIt() {
        var solver=new PassiveIntervalSolver(model);var settings=PassiveIntervalSolver.Settings.defaults();
        var first=solver.solve(island(102000),20,settings,()->{});
        var raised=withFeed(first.graph(),new PassiveNetwork.Reservoir(1,Y,NetworkReduction.ambient(model,110000),PassiveNetwork.NodeKind.GENERATOR));
        var second=solver.solve(raised,20,settings,()->{});
        assertEquals(20,second.advancedSeconds(),1e-9);
        double header=second.graph().reservoirs().get(HEADER).state().pressure();
        assertTrue(header>102742.7,"the header stands above the tip: "+header);
        assertTrue(second.averageMassFlows()[TO_TIP]>.01,"the tip takes its share: "+second.averageMassFlows()[TO_TIP]);
        assertTrue(second.averageMassFlows()[TO_TANK]>.01,"and the tank fills: "+second.averageMassFlows()[TO_TANK]);
    }
}
