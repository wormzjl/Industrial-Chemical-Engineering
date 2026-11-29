package com.wormzjl.icheme.science.fluid.network;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A vessel that holds nothing and stays empty over a step changes by nothing in the step controller's eyes (batch
 * 2026-11-27-port-lines-and-desalter-unit, FILL-1 step 0). The controller read an empty vessel's mass after the step from
 * its state, the ambient's (a 1 m3 state, 1.1454 kg of nitrogen), and before it from its inventory (0): a change of
 * 1.1454 / (900 kg/m3 * V) whatever the step, 0.1296 for the 0.0098 m3 vessels here, over the 5 % cap, so every step of
 * FILL-0's probe P1 at factor 1 was refused or taken at the transition floor and the interval hit its substep limit in its
 * first slice (1,014 steps over 0.0174 s).
 *
 * Rig: water at 358.7 K and 1.8 bar 1 m up; two empty closed vessels of 0.0098175 m3 (0.05 s * A * 100 m/s for a 0.05 m
 * bore) in series on 1 m pipes; a shut flow valve; a void. Expected (FILL-0, P1f at four times the volume): the first
 * vessel fills slack at the supply line's free flow, about 41 kg/s, and turns taut at about 9.5 kg within 0.3 s; the
 * second stays empty until then (a slack vessel stands at the ambient), fills next and stands taut at the supply's
 * pressure; every slice commits whole, nothing reaches the void, and the ledger closes.
 */
class EmptyVesselStepTest extends PortFixture {
    private static final PipeResistance.Geometry PIPE=new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final UUID SENSOR=new UUID(0x656d707479L,1);

    @Test void anEmptyVesselThatStaysEmptyDoesNotHoldTheStep() {
        double capacity=PassiveStepSolver.holdupTau(model.time())*Math.PI*.05*.05/4*100;
        double[] n=new double[mw.length];n[water]=1;
        var supply=model.flashTP(358.7,180000,n,NOOP);
        var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,1,supply,PassiveNetwork.NodeKind.GENERATOR),
                PassiveNetwork.emptyVessel(2,0,capacity,1e-3,model),PassiveNetwork.emptyVessel(3,0,capacity,1e-3,model),new PassiveNetwork.Reservoir(4,0,nitrogenAt(101325),PassiveNetwork.NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10,0,1,PIPE),new PassiveNetwork.Pipe(11,1,2,PIPE),
                        new PassiveNetwork.Pipe(12,2,3,List.of(PIPE),new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,0,SENSOR,1))));
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;
        double[] start=owned(graph);double startEnergy=ownedEnergy(graph),in[]=new double[mw.length],inEnergy=0;
        int accepted=0,refused=0;boolean secondEmptyWhileFirstSlack=false;
        for(int slice=0;slice<10;slice++) {
            solver.replayStart(graph,committed);
            var result=solver.solve(graph,.1,PassiveIntervalSolver.Settings.defaults(),NOOP);committed=result;graph=result.graph();
            assertEquals(.1,result.advancedSeconds(),0,"slice "+slice+" commits whole");
            accepted+=result.acceptedSubsteps();refused+=result.rejectedSubsteps();
            for(var t:result.boundaries()){var m=t.moles();if(t.nodeId()==4)for(double x:m)assertEquals(0,x,0,"nothing reaches the void");for(int c=0;c<m.length;c++)in[c]+=m[c];inEnergy+=t.totalEnergyJoule();}
            if(slice==0)secondEmptyWhileFirstSlack=graph.reservoirs().get(2).empty();
        }
        var held=owned(graph);
        for(int c=0;c<mw.length;c++)assertEquals(0,(held[c]-start[c]-in[c])/Math.max(1,start[c]+Math.abs(in[c])),1e-12,"component "+c+" closes");
        assertEquals(0,(ownedEnergy(graph)-startEnergy-inEnergy)/Math.max(1,Math.abs(inEnergy)),1e-10,"energy closes");
        double first=mass(graph.reservoirs().get(1).inventory().moles()),second=mass(graph.reservoirs().get(2).inventory().moles());
        System.out.println("EMPTY_VESSEL_STEP first="+first+" kg second="+second+" kg capacity="+capacity+" m3 steps="+accepted+"/"+refused+" secondEmptyAfterSlice0="+secondEmptyWhileFirstSlack);
        assertTrue(secondEmptyWhileFirstSlack,"the second vessel is still empty after the first slice");
        assertEquals(capacity*supply.mass()/supply.volume(),first,.01*first,"the first vessel holds its volume of the supply's water");
        assertEquals(first,second,.01*first,"the second fills as the first did");
        assertTrue(accepted<100,"the steps are not held at the transition floor: "+accepted);
    }
}
