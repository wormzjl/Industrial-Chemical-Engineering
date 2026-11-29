package com.wormzjl.icheme.science.fluid.network;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A placeholder that something reaches keeps its buffer (owner's option (a) of batch 2026-11-27-port-lines-and-desalter-unit,
 * CLOSURE-1): across every interval, the one in which it is reached too, the island's amounts per component and its
 * inventories' energy change only by the interval's boundary transfers, to 1e-12 relative as the GameTest's
 * {@code COMPONENT_LEDGER} (energy 1e-10, its {@code ENERGY_LEDGER}). Before, the reached placeholder's buffer was minted
 * again on the arriving state with nothing booked: on the line below 19.012 kg of water appeared and its 0.8028 mol of
 * nitrogen vanished in the slice it was reached (the final lane's closure failures, CLOSURE-0).
 */
class PlaceholderTakeClosureTest extends PortFixture {
    private static final PipeResistance.Geometry PIPE=new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final PipeResistance.Geometry LOOP=new PipeResistance.Geometry(5,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final com.wormzjl.icheme.science.machine.CentrifugalPump PUMP=new com.wormzjl.icheme.science.machine.CentrifugalPump(.02,50,.7,1475);
    private static final UUID SENSOR=new UUID(0x7a34706c6863L,2);

    /** {@link PlaceholderJunctionTest}'s line: water at 358.7 K and 1.8 bar 1 m above two fittings built on 1 atm nitrogen,
     * minted while a void stood in the supply's place, behind a shut flow valve into a void. */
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

    /** The amounts and inventory energy of the nodes that are not boundaries, per component, then energy last. */
    private double[] held(PassiveNetwork graph) {
        double[] sum=new double[mw.length+1];
        for(var node:graph.reservoirs()) {
            if(node.fixed())continue;var n=node.inventory().moles();
            for(int c=0;c<n.length;c++)sum[c]+=n[c];
            sum[mw.length]+=node.inventory().internalEnergy();
        }
        return sum;
    }

    /** One interval's closure against its boundaries: the worst component (mol over max(1, held)) and the energy (over
     * max(1, held, energy through)); index 2 the nitrogen the boundaries took out (mol). */
    private double[] closure(double[] before,double[] after,PassiveIntervalSolver.Result result) {
        double[] in=new double[mw.length+1];double through=Math.abs(result.pumpWorkJoule());
        for(var transfer:result.boundaries()) {
            var m=transfer.moles();for(int c=0;c<m.length;c++)in[c]+=m[c];
            in[mw.length]+=transfer.totalEnergyJoule();through+=Math.abs(transfer.totalEnergyJoule());
        }
        in[mw.length]+=result.pumpWorkJoule();
        double components=0;for(int c=0;c<mw.length;c++)components=Math.max(components,Math.abs(after[c]-before[c]-in[c])/Math.max(1,before[c]));
        double energy=Math.abs(after[mw.length]-before[mw.length]-in[mw.length])/Math.max(1,Math.max(Math.abs(before[mw.length]),through));
        return new double[]{components,energy,-in[nitrogen]};
    }

    @Test void aReachedPlaceholderKeepsItsBufferAndItsNitrogenLeavesWithTheStream() {
        var graph=line();
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;
        for(int slice=0;slice<5;slice++) {
            solver.replayStart(graph,committed);
            var result=solver.solve(graph,.1,PassiveIntervalSolver.Settings.defaults(),NOOP);committed=result;graph=result.graph();
        }
        for(int node=1;node<=2;node++)assertTrue(graph.reservoirs().get(node).inventory().placeholder(),"fitting "+node+" is a placeholder before the opening");
        double nitrogenBuilt=held(graph)[nitrogen];
        var pipes=new ArrayList<>(graph.pipes());
        pipes.set(2,pipes.get(2).withControl(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,2,SENSOR,2)));
        graph=new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());
        double worst=0,worstEnergy=0,nitrogenOut=0;
        for(int slice=0;slice<20;slice++) {
            var before=held(graph);
            solver.replayStart(graph,committed);
            var result=solver.solve(graph,.1,PassiveIntervalSolver.Settings.defaults(),NOOP);committed=result;graph=result.graph();
            assertEquals(.1,result.advancedSeconds(),0,"open slice "+slice+": the whole slice commits");
            var after=held(graph);var c=closure(before,after,result);
            worst=Math.max(worst,c[0]);worstEnergy=Math.max(worstEnergy,c[1]);nitrogenOut+=c[2];
            if(slice<3)System.out.println("PLACEHOLDER_REACHED slice="+slice+" placeholders="+graph.reservoirs().get(1).inventory().placeholder()+","+graph.reservoirs().get(2).inventory().placeholder()
                    +" heldWaterKg="+before[water]*mw[water]+"->"+after[water]*mw[water]+" heldN2Mol="+before[nitrogen]+"->"+after[nitrogen]+" N2OutMol="+c[2]+" closure="+c[0]+" energyClosure="+c[1]);
        }
        double nitrogenLeft=held(graph)[nitrogen];
        System.out.println("PLACEHOLDER_REACHED nitrogenBuiltMol="+nitrogenBuilt+" nitrogenToVoidMol="+nitrogenOut+" nitrogenLeftMol="+nitrogenLeft+" worstClosure="+worst+" worstEnergy="+worstEnergy);
        for(int node=1;node<=2;node++)assertFalse(graph.reservoirs().get(node).inventory().placeholder(),"fitting "+node+" lost its mark");
        assertTrue(worst<=1e-12,"the components close across every interval, the reached one too: worst "+worst);
        assertTrue(worstEnergy<=1e-10,"the energy closes across every interval: worst "+worstEnergy);
        assertEquals(nitrogenBuilt,nitrogenOut+nitrogenLeft,1e-12*nitrogenBuilt,"the fittings' nitrogen leaves through the void or stands in them");
    }

    /**
     * The GameTest's closed loop in small: a 1 m3 tank placed empty, a ring of three fittings built on its ambient behind a
     * stopped pump (tank, fitting, pump, fitting, fitting, tank), the tank charged with water from a 3 bar supply through a
     * flow valve, the pump then started and the supply then shut. Every interval closes.
     */
    @Test void aRingBuiltOnAnEmptyTankClosesEveryIntervalWhenItIsCharged() {
        double[] n=new double[mw.length];n[water]=1;
        var supply=model.flashTP(298.15,3e5,n,NOOP);
        var tank=PassiveNetwork.emptyVessel(2,0,1,model);var ambient=tank.state();
        var built=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,supply,PassiveNetwork.NodeKind.GENERATOR),tank,
                PassiveNetwork.placeholderJunction(3,0,ambient),PassiveNetwork.placeholderJunction(4,0,ambient),PassiveNetwork.placeholderJunction(5,0,ambient)),
                List.of(new PassiveNetwork.Pipe(10,0,1,List.of(PIPE),new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,10,SENSOR,1)),
                        new PassiveNetwork.Pipe(11,1,2,LOOP),new PassiveNetwork.Pipe(12,2,3,LOOP,new FlowControl.Machine(PUMP,0,true)),
                        new PassiveNetwork.Pipe(13,3,4,LOOP),new PassiveNetwork.Pipe(14,4,1,LOOP)));
        var graph=PassiveNetwork.mintJunctions(built,model);
        int marked=0;for(int node=2;node<=4;node++)if(graph.reservoirs().get(node).inventory().placeholder())marked++;
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;
        double worst=0,worstEnergy=0;int refused=0;
        for(int slice=0;slice<30;slice++) {
            if(slice==10||slice==20) {
                var pipes=new ArrayList<>(graph.pipes());
                if(slice==10)pipes.set(2,pipes.get(2).withControl(new FlowControl.Machine(PUMP,1,true)));
                else pipes.set(0,pipes.get(0).withControl(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,0,SENSOR,2)));
                graph=new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());
            }
            var before=held(graph);
            solver.replayStart(graph,committed);
            var result=solver.solve(graph,.1,PassiveIntervalSolver.Settings.defaults(),NOOP);committed=result;graph=result.graph();
            assertEquals(.1,result.advancedSeconds(),0,"slice "+slice+": the whole slice commits");
            refused+=result.rejectedSubsteps();
            var c=closure(before,held(graph),result);worst=Math.max(worst,c[0]);worstEnergy=Math.max(worstEnergy,c[1]);
        }
        int left=0;for(int node=2;node<=4;node++)if(graph.reservoirs().get(node).inventory().placeholder())left++;
        double ringFlow=committed.endpointFlows()[2];
        System.out.println("PLACEHOLDER_RING mintedPlaceholders="+marked+" placeholdersLeft="+left+" ringFlowKgS="+ringFlow+" heldWaterKg="+held(graph)[water]*mw[water]
                +" refusedSteps="+refused+" worstClosure="+worst+" worstEnergy="+worstEnergy);
        assertEquals(3,marked,"the ring's fittings are minted as placeholders: no source drives them behind the stopped pump");
        assertEquals(0,left,"the circulating water reached every fitting");
        assertTrue(ringFlow>1,"the ring circulates: "+ringFlow+" kg/s");
        assertTrue(worst<=1e-12,"the components close across every interval: worst "+worst);
        assertTrue(worstEnergy<=1e-10,"the energy closes across every interval: worst "+worstEnergy);
    }
}
