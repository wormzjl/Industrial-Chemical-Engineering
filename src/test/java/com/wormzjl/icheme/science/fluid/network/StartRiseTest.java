package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.machine.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The rise a pass with no carried point starts a mover at ({@link FlowControl.Mover#startRise}, batch 2026-12-25-amine-absorption): what its law gives at its
 * start flow, from none to its rise at no flow, for every kind of mover.
 */
class StartRiseTest extends PortFixture {
    private static final PipeResistance.Geometry LINE=new PipeResistance.Geometry(1,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    /** A mover with the density (kg/m3) and the pressure (Pa) of a suction it is made for. */
    private record Case(FlowControl.Mover mover,double density,double pressure) {
        double at(double flow){return mover.startRise(flow,density,pressure,997,1.4);}
        double law(double flow){return mover.lawRise(flow,density,pressure,997,1.4);}
        double limit(){return mover.riseLimit(density,pressure,997,1.4);}
    }
    private static final List<Case> RUNNING=List.of(
            new Case(new FlowControl.Pump(.01,5e5),997,2e5),
            new Case(new FlowControl.Compressor(.1,3),23,21.8e5),
            new Case(new FlowControl.Compressor(.4094,3,true,0,0,900e3),23,21.8e5),
            new Case(new FlowControl.Machine(new CentrifugalPump(.01,50,.7),1,true),997,2e5),
            new Case(new FlowControl.Machine(new CentrifugalCompressor(.02,24400,CentrifugalCompressor.DEFAULT_EFFICIENCY),.9,true),12,1e6),
            new Case(new FlowControl.Machine(new VacuumPump(VacuumPump.Type.DRY_SCREW,300/3600.,2950),1,true),.1,1e4),
            new Case(new FlowControl.Ejector(new SteamEjector(.1),1e6,1),.1,1e4));

    /** Its run proves that a mover with no start flow starts at its rise limit, the lesser of a compressor's ratio and its motor's. */
    @Test void aMoverWithNoStartFlowStartsAtItsRiseLimit() {
        for(var c:RUNNING){assertTrue(c.limit()>0,c.toString());assertEquals(c.limit(),c.at(0),1e-9*c.limit(),c.toString());}
        var motor=RUNNING.get(2);assertTrue(motor.at(0)<2*motor.pressure(),"the motor stalls under the ratio's rise");
    }
    /** Its run proves that a mover starts on its law between no flow and what it moves, and past its limit for no flow back through it. */
    @Test void aMoverStartsOnItsLawAndNeverPastItsLimit() {
        for(var c:RUNNING) {
            double flow=.9*c.mover().targetVolumeFlow();if(c.mover() instanceof FlowControl.Ejector e)flow=.9*e.design().capacity(c.pressure(),1e6,1);
            assertEquals(c.law(flow),c.at(flow),0,c.toString());assertTrue(c.at(flow)>0&&c.at(flow)<c.limit(),c.toString());
            assertTrue(c.law(-flow)>c.limit()*(1-1e-12),c.toString());assertEquals(c.limit(),c.at(-flow),0,c+": a flow back through it");
        }
    }
    /** Its run proves that a mover whose start flow is its displacement or more starts at no rise, where its law asks for a discharge under its suction. */
    @Test void aMoverWithAStartFlowAtOrOverItsDisplacementStartsAtNone() {
        for(var c:RUNNING) {
            var mover=c.mover();boolean curve=mover instanceof FlowControl.Machine m&&!(m.law() instanceof VacuumPump);
            double moves=mover instanceof FlowControl.Ejector e?e.design().capacity(c.pressure(),1e6,1):mover.targetVolumeFlow();
            // A centrifugal machine still lifts at its rated flow: it is over what it moves where its curve ends.
            for(double flow:curve?new double[]{4*moves}:new double[]{moves,1.5*moves,100*moves}){assertTrue(c.law(flow)<0,c+" at "+flow);assertEquals(0,c.at(flow),0,c+" at "+flow);}
        }
    }
    /** Its run proves that a mover that does not turn starts at no rise. */
    @Test void aStoppedMoverStartsAtNone() {
        for(var stopped:List.<FlowControl.Mover>of(new FlowControl.Pump(.01,5e5,false),new FlowControl.Pump(0,5e5),new FlowControl.Compressor(.1,3,false),new FlowControl.Compressor(0,3,true,0,0,900e3),
                new FlowControl.Machine(new CentrifugalPump(.01,50,.7),0,true),new FlowControl.Machine(new CentrifugalPump(.01,50,.7),1,false),new FlowControl.Ejector(new SteamEjector(.1))))
            for(double flow:new double[]{0,.005,1})assertEquals(0,stopped.startRise(flow,23,21.8e5,997,1.4),0,stopped.toString());
    }
    /** Its run proves that a pass with no carried point starts a mover on its law at the start flow, that one with a carried point keeps the rise it carries, and that a closed mover has none. */
    @Test void aCarriedRiseIsKept() {
        FluidThermodynamics.State from=nitrogenAt(21.8e5),to=nitrogenAt(40e5);
        var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,from,PassiveNetwork.NodeKind.GENERATOR),new PassiveNetwork.Reservoir(2,0,to,PassiveNetwork.NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10,0,1,LINE,new FlowControl.Compressor(.1,3))));
        var solver=new PassiveStepSolver(model);var solved=solver.solve(graph,1,NOOP);assertEquals(FlowControl.Mode.MOVER_LAW,solved.modes().getFirst());
        double[] flows=new double[1],rises=new double[1];boolean[] set=new boolean[1];
        start(solver,graph,FlowControl.Mode.MOVER_LAW,List.of(from,to),flows,rises,set);
        assertTrue(set[0]);assertEquals(solver.carry.lawFlows()[0],flows[0],0,"the carried flow");assertEquals(solved.devicePressureChanges()[0]/1e5,rises[0],0,"the carried rise");

        solver.carry=PassiveStepSolver.CarriedPoint.none();rises[0]=0;set[0]=false;
        start(solver,graph,FlowControl.Mode.MOVER_LAW,List.of(from,to),flows,rises,set);
        assertTrue(set[0]);assertEquals(solver.startRise(graph,0,flows[0],from)/1e5,rises[0],0,"its law at its start flow");
        rises[0]=0;set[0]=false;start(solver,graph,FlowControl.Mode.CLOSED,List.of(from,to),flows,rises,set);
        assertFalse(set[0]);assertEquals(0,rises[0],0,"a closed mover");
    }
    private static void start(PassiveStepSolver solver,PassiveNetwork graph,FlowControl.Mode mode,List<FluidThermodynamics.State> seeds,double[] flows,double[] rises,boolean[] set) {
        solver.seeding.startPoint(graph,List.of(mode),new boolean[1],solver.identitiesOf(graph),seeds,flows,rises,set,PassiveStepSolver.PassStart.NONE);
    }
}
