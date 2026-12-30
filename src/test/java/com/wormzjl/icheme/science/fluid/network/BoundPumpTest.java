package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.machine.CentrifugalPump;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A pump bound by the gas at its suction (batch 2026-12-25-amine-absorption, COLUMN_FAULTS_REVIEW.md section 14): a hydrocracker's recycle pump under a column at 2.5 bar,
 * against 135 bar, with a leg of cold water before it. The first oil at 560 K boils the water. On its law the pump pulls its suction under the vapour pressure, on its
 * suction limit its head on what stands there is short of the 135 bar: it passes nothing and stands. That is a state, and the step commits it.
 */
class BoundPumpTest extends PortFixture {
    private static final UUID SENSOR=new UUID(7,11);
    private static final int PUMP=3,TEE=3;

    private static PipeResistance.Geometry line(double length,double diameter){return new PipeResistance.Geometry(length,diameter,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);}
    private FluidThermodynamics.State water(double temperature,double pressure){var n=new double[mw.length];n[water]=1;return model.flashTP(temperature,pressure,n,NOOP);}
    /** Equal moles of three cuts, a diesel's. */
    private FluidThermodynamics.State oil(double pressure) {
        var n=new double[mw.length];for(var cut:List.of("crude_pc08","crude_pc09","crude_pc10"))n[model.components().indexOf(cut)]=1;return model.flashTP(560,pressure,n,NOOP);
    }
    /** 0 the supply, 1 before its valve, 2 a fitting, 3 the pump's tee, 4 a dead leg with a bleed held at {@code BLEED}, 5 the discharge, 6 what the pump gives into, 7 the bleed's drain. */
    private static PassiveNetwork leg(List<FluidThermodynamics.State> states,double asked,CentrifugalPump law,PassiveNetwork.Reservoir end,PassiveNetwork.Reservoir drain) {
        double[] z={0,0,4,2,5,3};var nodes=new ArrayList<PassiveNetwork.Reservoir>();
        for(int k=0;k<6;k++)nodes.add(new PassiveNetwork.Reservoir(1+k,z[k],states.get(k),k==0?PassiveNetwork.NodeKind.GENERATOR:PassiveNetwork.NodeKind.JUNCTION));
        nodes.add(end);nodes.add(drain);
        return new PassiveNetwork(nodes,List.of(new PassiveNetwork.Pipe(11,0,1,line(1,.2)),new PassiveNetwork.Pipe(12,1,2,line(4,.2),new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,asked,SENSOR,0)),
                new PassiveNetwork.Pipe(13,2,3,line(2,.2)),new PassiveNetwork.Pipe(14,3,5,line(1,.2),new FlowControl.Machine(law,1,true)),new PassiveNetwork.Pipe(15,2,4,line(1,.1)),
                new PassiveNetwork.Pipe(16,4,7,line(5,.1),new FlowControl.ControlValve(FlowControl.ValveSource.PRESSURE,2.065e5,SENSOR,0)),new PassiveNetwork.Pipe(17,5,6,line(20,.15))));
    }
    private PassiveNetwork.Reservoir end(double z,double pressure){return new PassiveNetwork.Reservoir(7,z,nitrogenAt(pressure),PassiveNetwork.NodeKind.VOID);}
    private PassiveNetwork.Reservoir drain(){return new PassiveNetwork.Reservoir(8,0,nitrogenAt(1.05e5),PassiveNetwork.NodeKind.VOID);}
    /** {@code slices} slices of {@code seconds}, each of which commits whole. */
    private List<PassiveIntervalSolver.Result> run(PassiveNetwork graph,int slices,double seconds) {
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;var runs=new ArrayList<PassiveIntervalSolver.Result>();
        for(int slice=0;slice<slices;slice++) {
            solver.replayStart(graph,committed);committed=solver.solve(graph,seconds,PassiveIntervalSolver.Settings.defaults(),NOOP);graph=committed.graph();runs.add(committed);
            assertEquals(seconds,committed.advancedSeconds(),0,"slice "+slice+" commits whole");
        }
        return runs;
    }

    /** Hot oil comes on a leg of water: the pump stands bound while the water boils, runs for a while, and stands again. No slice is refused.
     * The slices are 4 s: steam comes and goes in the tee within some seconds, and a step taken on the pressure and flow model moves when; the ends of 20 s slices missed all of it. */
    @Test void aPumpOnBoilingWaterStandsBoundAndHoldsNothing() {
        var cold=water(330,2.39e5);var runs=run(leg(List.of(oil(2.53e5),oil(2.53e5),cold,cold,oil(2.39e5),water(330,136e5)),60,new CentrifugalPump(.053,2010,.757,2950),end(20,134.5e5),drain()),40,4);
        assertTrue(runs.stream().anyMatch(run->run.graph().reservoirs().get(TEE).state().vaporVolume()>0),"steam stands in the tee");
        assertTrue(runs.stream().anyMatch(run->run.endpointModes().get(PUMP)==FlowControl.Mode.CLOSED&&run.endpointFlows()[PUMP]==0),"the pump stands");
        for(var run:runs)assertTrue(run.averageMassFlows()[PUMP]>=0,"nothing runs back through it");
    }

    /** A pump that takes more than comes passes what comes, on its suction limit, slice after slice: that is a root, and it is not shut. */
    @Test void aPumpThatOutrunsItsSupplyStaysOnItsSuctionLimit() {
        var warm=water(340,2.5e5);
        for(var run:run(leg(List.of(warm,warm,warm,warm,warm,water(340,20e5)),23,new CentrifugalPump(.05,230,.75,2950),end(6,20e5),drain()),3,20)) {
            assertEquals(FlowControl.Mode.PUMP_SUCTION_LIMIT,run.endpointModes().get(PUMP));assertEquals(23,run.endpointFlows()[PUMP],1e-6);
        }
    }

    /** A bleed that holds 2.065 bar lets nothing in: under that pressure, with its drain's gas coming back, it is found so; over it, or with gas going out, it is not. */
    @Test void aBleedUnderItsSetLetsNothingBack() {
        var warm=water(340,2.5e5);var graph=leg(List.of(warm,warm,warm,warm,warm,warm),23,new CentrifugalPump(.05,230,.75,2950),end(6,20e5),drain());int bleed=5;
        var modes=new ArrayList<>(List.of(FlowControl.Mode.PASSIVE,FlowControl.Mode.VALVE_REGULATING,FlowControl.Mode.PASSIVE,FlowControl.Mode.PUMP_SUCTION_LIMIT,FlowControl.Mode.PASSIVE,FlowControl.Mode.VALVE_OPEN,FlowControl.Mode.PASSIVE));
        var states=new ArrayList<>(graph.reservoirs().stream().map(PassiveNetwork.Reservoir::state).toList());boolean[] closed=new boolean[modes.size()];
        assertFalse(DeviceModes.letsBack(graph,modes,closed,bleed,-.1,states),"over its set");
        states.set(4,water(340,.5e5));
        assertTrue(DeviceModes.letsBack(graph,modes,closed,bleed,-.1,states));
        assertFalse(DeviceModes.letsBack(graph,modes,closed,bleed,.1,states),"it lets out");
        assertFalse(DeviceModes.letsBack(graph,modes,closed,1,-.1,states),"a flow valve holds no pressure");
        modes.set(bleed,FlowControl.Mode.CLOSED);assertFalse(DeviceModes.letsBack(graph,modes,closed,bleed,-.1,states),"shut");
    }
}
