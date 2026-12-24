package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.TestPhases;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A junction minted where no source drives it holds a placeholder, not a fluid, and takes what first reaches it (owner,
 * 2026-11-25, option (z4) of batch 2026-11-24-test-world-desalter, the owner's "no nitrogen"). H-101's passes were minted
 * while V-101 stood empty, on its ambient nitrogen; at the feed's opening their 812 kg of it had to leave through the
 * coils and the valve with the first crude. Here: water at 358.7 K and 1.8 bar 1 m above two fittings in series, built
 * on 1 atm nitrogen as the compile builds a junction on an empty vessel's ambient ({@link PassiveNetwork#placeholderJunction})
 * and minted while the supply sent nothing, a flow valve shut, a void.
 */
class PlaceholderJunctionTest extends PortFixture {
    private static final PipeResistance.Geometry PIPE=new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final UUID SENSOR=new UUID(0x7a34706c6863L,1);

    /** The line minted while its supply sends nothing (a void in the generator's place, as V-101 stood empty), then with the
     * generator in that place: what the mint left on the placeholder stays so. */
    private PassiveNetwork line() {
        double[] n=new double[mw.length];n[water]=1;
        var generator=model.flashTP(358.7,180000,n,NOOP);var air=nitrogenAt(101325);
        var minted=PassiveNetwork.mintJunctions(new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,1,air,PassiveNetwork.NodeKind.VOID),
                PassiveNetwork.placeholderJunction(2,0,air),PassiveNetwork.placeholderJunction(3,0,air),new PassiveNetwork.Reservoir(4,0,air,PassiveNetwork.NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10,0,1,PIPE),new PassiveNetwork.Pipe(11,1,2,PIPE),
                        new PassiveNetwork.Pipe(12,2,3,List.of(PIPE),new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,0,SENSOR,1)))),model);
        var nodes=new ArrayList<>(minted.reservoirs());nodes.set(0,new PassiveNetwork.Reservoir(1,1,generator,PassiveNetwork.NodeKind.GENERATOR));
        return new PassiveNetwork(nodes,minted.pipes(),minted.scheduledTransfers());
    }

    @Test void aPlaceholderTakesWhatFirstReachesItAndItsNitrogenNeverLeaves() {
        var graph=line();
        for(int node=1;node<=2;node++)assertTrue(graph.reservoirs().get(node).inventory().placeholder(),"fitting "+node+" is minted as a placeholder");
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;
        for(int slice=0;slice<5;slice++) {
            solver.replayStart(graph,committed);
            var result=solver.solve(graph,.1,PassiveIntervalSolver.Settings.defaults(),NOOP);committed=result;graph=result.graph();
            assertEquals(.1,result.advancedSeconds(),0,"shut slice "+slice+": the whole slice commits");
        }
        // The shut line's start flows are rounding: they bring nothing.
        for(int node=1;node<=2;node++)assertTrue(graph.reservoirs().get(node).inventory().placeholder(),"fitting "+node+" is still a placeholder behind the shut valve");
        var pipes=new ArrayList<>(graph.pipes());
        pipes.set(2,pipes.get(2).withControl(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,2,SENSOR,2)));
        graph=new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());
        double nitrogenToVoid=0,waterToVoid=0;int refused=0;
        for(int slice=0;slice<20;slice++) {
            solver.replayStart(graph,committed);
            var result=solver.solve(graph,.1,PassiveIntervalSolver.Settings.defaults(),NOOP);committed=result;graph=result.graph();
            assertEquals(.1,result.advancedSeconds(),0,"open slice "+slice+": the whole slice commits");
            refused+=result.rejectedSubsteps();
            for(var transfer:result.boundaries())if(transfer.nodeId()==4){nitrogenToVoid-=transfer.moles()[nitrogen];waterToVoid-=transfer.moles()[water]*mw[water];}
        }
        var line=new StringBuilder();
        for(int node=1;node<=2;node++) {
            var reservoir=graph.reservoirs().get(node);var state=reservoir.state();
            double share=TestPhases.waterLiquid(state)*mw[water]/state.mass();
            line.append(" fitting").append(node).append("=").append(share).append("@").append(state.temperature()).append("K,N2=").append(reservoir.inventory().moles()[nitrogen]);
            assertFalse(reservoir.inventory().placeholder(),"fitting "+node+" took what reached it");
            assertEquals(0,reservoir.inventory().moles()[nitrogen],0,"fitting "+node+" holds no nitrogen");
            assertTrue(share>.99,"fitting "+node+" holds water: liquid water share "+share);
        }
        System.out.println("PLACEHOLDER_JUNCTION nitrogenToVoidMol="+nitrogenToVoid+" waterToVoidKg="+waterToVoid+line+" refusedSteps="+refused);
        assertEquals(0,nitrogenToVoid,0,"no nitrogen reaches the void");
        assertEquals(2,waterToVoid/2,.1,"the valve passes its 2 kg/s of water");
    }

    /**
     * A desalter unit's outlet port (batch 2026-11-26-desalter-unit, step 5): its line's first boundary is the port's
     * generator, standing at the ambient at the vessel's set ({@link NetworkReduction#ambient}, 10 bar here) behind its port
     * valve, shut until its account first gives. The junctions minted behind it are placeholders; once its plan restates it
     * on what it gives (water) and its valve opens, they take that and none of the port's nitrogen reaches the void.
     */
    @Test void aShutPortGeneratorLeavesItsLineToPlaceholders() {
        double[] n=new double[mw.length];n[water]=1;
        var given=model.flashTP(358.7,1e6,n,NOOP);var port=NetworkReduction.ambient(model,1e6);var air=nitrogenAt(101325);
        var minted=PassiveNetwork.mintJunctions(new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,1,port,PassiveNetwork.NodeKind.GENERATOR),
                PassiveNetwork.placeholderJunction(2,0,port),PassiveNetwork.placeholderJunction(3,0,port),new PassiveNetwork.Reservoir(4,0,air,PassiveNetwork.NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10,0,1,List.of(PIPE),new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,0,PortPlan.COLUMN_SENSOR,1)),
                        new PassiveNetwork.Pipe(11,1,2,PIPE),new PassiveNetwork.Pipe(12,2,3,PIPE))),model);
        for(int node=1;node<=2;node++)assertTrue(minted.reservoirs().get(node).inventory().placeholder(),"fitting "+node+" is minted as a placeholder behind the shut port");
        var nodes=new ArrayList<>(minted.reservoirs());nodes.set(0,new PassiveNetwork.Reservoir(1,1,given,PassiveNetwork.NodeKind.GENERATOR));
        var pipes=new ArrayList<>(minted.pipes());
        pipes.set(0,pipes.get(0).withControl(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,2,PortPlan.COLUMN_SENSOR,2)));
        var graph=new PassiveNetwork(nodes,pipes,minted.scheduledTransfers());
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;double nitrogenToVoid=0,waterToVoid=0;
        for(int slice=0;slice<20;slice++) {
            solver.replayStart(graph,committed);
            var result=solver.solve(graph,.1,PassiveIntervalSolver.Settings.defaults(),NOOP);committed=result;graph=result.graph();
            assertEquals(.1,result.advancedSeconds(),0,"slice "+slice+": the whole slice commits");
            for(var transfer:result.boundaries())if(transfer.nodeId()==4){nitrogenToVoid-=transfer.moles()[nitrogen];waterToVoid-=transfer.moles()[water]*mw[water];}
        }
        for(int node=1;node<=2;node++) {
            var reservoir=graph.reservoirs().get(node);
            assertFalse(reservoir.inventory().placeholder(),"fitting "+node+" took what reached it");
            assertEquals(0,reservoir.inventory().moles()[nitrogen],0,"fitting "+node+" holds no nitrogen");
        }
        System.out.println("PLACEHOLDER_PORT nitrogenToVoidMol="+nitrogenToVoid+" waterToVoidKg="+waterToVoid);
        assertEquals(0,nitrogenToVoid,0,"none of the port's nitrogen reaches the void");
        assertEquals(2,waterToVoid/2,.1,"the port valve passes its 2 kg/s of water");
    }

    /**
     * Fault 101 of batch 2026-12-23-test-world-hydroprocessing: the first step after a port valve opens onto its empty line starts from the
     * rate solve's flows, the valve at its target. The fittings had taken their arrivals by the time the start was read, the rate solve's
     * point no longer read as this step's own, and a valve set for 3 kg/s started at the 813 its wide-open line would pass.
     */
    @Test void aValveOntoAnEmptyLineStartsItsStepAtItsTarget() {
        double[] n=new double[mw.length];n[water]=1;
        var given=model.flashTP(358.7,1e6,n,NOOP);var port=NetworkReduction.ambient(model,1e6);var air=nitrogenAt(101325);
        var minted=PassiveNetwork.mintJunctions(new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,1,port,PassiveNetwork.NodeKind.GENERATOR),
                PassiveNetwork.placeholderJunction(2,0,port),PassiveNetwork.placeholderJunction(3,0,port),new PassiveNetwork.Reservoir(4,0,air,PassiveNetwork.NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10,0,1,List.of(PIPE),new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,0,PortPlan.COLUMN_SENSOR,1)),
                        new PassiveNetwork.Pipe(11,1,2,PIPE),new PassiveNetwork.Pipe(12,2,3,PIPE))),model);
        var nodes=new ArrayList<>(minted.reservoirs());nodes.set(0,new PassiveNetwork.Reservoir(1,1,given,PassiveNetwork.NodeKind.GENERATOR));
        var pipes=new ArrayList<>(minted.pipes());
        pipes.set(0,pipes.get(0).withControl(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,2,PortPlan.COLUMN_SENSOR,2)));
        var solver=new PassiveIntervalSolver(model);
        var seeded=solver.coldRateSeed(new PassiveNetwork(nodes,pipes,minted.scheduledTransfers()),NOOP);
        for(int node=1;node<=2;node++)assertTrue(seeded.reservoirs().get(node).inventory().placeholder(),"fitting "+node+" has taken nothing yet");
        var result=solver.implicit.solve(seeded,.1,NOOP,null);var equations=solver.implicit.acceptedEquations();double[] start=equations.initial();
        // The other lines' law flows stand over it: the rate solve passed the fittings' nitrogen near the velocity cap.
        assertEquals(2,start[equations.edgeOffset],1e-6,"the valve starts at its target");
        for(int edge=0;edge<3;edge++)assertEquals(2,result.massFlows()[edge],1e-6,"connection "+edge);
    }

    @Test void aJunctionASourceDrivesIsNoPlaceholder() {
        double[] n=new double[mw.length];n[water]=1;
        var generator=model.flashTP(358.7,180000,n,NOOP);var air=nitrogenAt(101325);
        var graph=PassiveNetwork.mintJunctions(new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,1,generator,PassiveNetwork.NodeKind.GENERATOR),
                PassiveNetwork.placeholderJunction(2,0,air),new PassiveNetwork.Reservoir(3,0,air,PassiveNetwork.NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10,0,1,PIPE),new PassiveNetwork.Pipe(11,1,2,PIPE))),model);
        assertFalse(graph.reservoirs().get(1).inventory().placeholder(),"the fitting the generator drives is minted on what it sends");
    }

    /** A junction no source drives is a placeholder whatever it was built on: here a fluid the island holds (an air-filled
     * tank's air, ConvertersTest's fittings), between two voids and behind a shut flow valve (batch
     * 2026-12-08-flow-valve-pocket-hold, O4; before, it kept that fluid as its guess and was no placeholder). */
    @Test void aJunctionNoSourceDrivesIsAPlaceholderWhateverItWasBuiltOn() {
        var air=nitrogenAt(101325);
        var graph=PassiveNetwork.mintJunctions(new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,1,air,PassiveNetwork.NodeKind.VOID),
                new PassiveNetwork.Reservoir(2,0,air,PassiveNetwork.NodeKind.JUNCTION),new PassiveNetwork.Reservoir(3,0,air,PassiveNetwork.NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10,0,1,PIPE),new PassiveNetwork.Pipe(11,1,2,List.of(PIPE),new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,0,SENSOR,1)))),model);
        assertTrue(graph.reservoirs().get(1).inventory().placeholder(),"a fitting no source drives, built on a fluid, is a placeholder");
    }

    @Test void aCarriedJunctionKeepsItsMark() {
        var graph=line();
        var carried=PassiveNetwork.withJunctionStates(graph,graph,model);
        for(int node=1;node<=2;node++)assertTrue(carried.reservoirs().get(node).inventory().placeholder(),"fitting "+node+" keeps its mark across a replacement of the same lines");
    }
}
