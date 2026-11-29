package com.wormzjl.icheme.science.fluid.network;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The take's sources pay for it (Route D, the owner's "Build donor pays" of 2026-11-29, batch
 * 2026-11-27-port-lines-and-desalter-unit, DONOR_PAYS_PLAN.md, kill gates G1 to G4): a placeholder that something
 * reaches takes what reaches it (option (z4)), and its roots pay for its buffer while its ambient leaves at the junction
 * ({@code StartSeeds.bill}). Each gate asserts that placeholders exist at the mint, that the take fired inside a checked
 * interval with a bill above zero equal to the buffers it wrote, and that every interval closes from its dispatched graph
 * against its boundaries and pump work, per component to 1e-12 relative as the GameTest's {@code COMPONENT_LEDGER} and in
 * energy to 1e-10, its {@code ENERGY_LEDGER}: the campaign's closure, every interval alone. Before, the reached
 * placeholder's buffer was minted again with nothing booked: on the line below 19.012 kg of water appeared and its
 * 0.8028 mol of nitrogen vanished in the slice it was reached (CLOSURE-0: closure 1055.3 per component, 47.5 in energy).
 */
class PlaceholderTakeClosureTest extends PortFixture {
    private static final PipeResistance.Geometry PIPE=new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final PipeResistance.Geometry LOOP=new PipeResistance.Geometry(5,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final PipeResistance.Geometry STUB=new PipeResistance.Geometry(1,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final PipeResistance.Geometry RISER=new PipeResistance.Geometry(30,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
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
     * max(1, held, energy through)). */
    private double[] closure(double[] before,double[] after,PassiveIntervalSolver.Result result) {
        double[] in=new double[mw.length+1];double through=Math.abs(result.pumpWorkJoule());
        for(var transfer:result.boundaries()) {
            var m=transfer.moles();for(int c=0;c<m.length;c++)in[c]+=m[c];
            in[mw.length]+=transfer.totalEnergyJoule();through+=Math.abs(transfer.totalEnergyJoule());
        }
        in[mw.length]+=result.pumpWorkJoule();
        double components=0;for(int c=0;c<mw.length;c++)components=Math.max(components,Math.abs(after[c]-before[c]-in[c])/Math.max(1,before[c]));
        double energy=Math.abs(after[mw.length]-before[mw.length]-in[mw.length])/Math.max(1,Math.max(Math.abs(before[mw.length]),through));
        return new double[]{components,energy};
    }

    /** What one interval's takes moved: the placeholders it took, the ambient they held (mol, J), its FLUSH records (mol, J)
     * and the buffers it wrote (kg). */
    record Take(int taken,double[] ambient,double ambientEnergy,double[] flushed,double flushedEnergy,double buffers){}
    private Take take(PassiveNetwork before,PassiveNetwork after,PassiveIntervalSolver.Result result) {
        int taken=0;double[] ambient=new double[mw.length],flushed=new double[mw.length];double ambientEnergy=0,flushedEnergy=0,buffers=0;
        for(int i=0;i<before.reservoirs().size();i++) {
            var b=before.reservoirs().get(i);var a=after.reservoirs().get(i);
            if(!b.junction()||!b.inventory().placeholder()||a.inventory().placeholder())continue;
            taken++;var n=b.inventory().moles();for(int c=0;c<n.length;c++)ambient[c]+=n[c];ambientEnergy+=b.inventory().internalEnergy();buffers+=mass(a.inventory().moles());
        }
        for(var boundary:result.boundaries())if(boundary.kind()==ConservativeTransport.BoundaryTransfer.Kind.FLUSH){var n=boundary.moles();for(int c=0;c<n.length;c++)flushed[c]+=n[c];flushedEnergy+=boundary.totalEnergyJoule();}
        return new Take(taken,ambient,ambientEnergy,flushed,flushedEnergy,buffers);
    }
    /** The net mass (kg) node {@code id} gained over the interval beyond what its connections carried in: for a fixed node, what
     * its records brought in less what its own connections carried out (what it paid); for a vessel, minus what it paid. */
    private double paid(PassiveNetwork before,PassiveNetwork after,long id,PassiveIntervalSolver.Result result) {
        int node=-1;for(int i=0;i<after.reservoirs().size();i++)if(after.reservoirs().get(i).id()==id)node=i;
        double carried=0;var flows=result.averageMassFlows();
        for(int e=0;e<flows.length;e++){var pipe=after.pipes().get(e);if(pipe.first()==node)carried-=flows[e]*result.advancedSeconds();if(pipe.second()==node)carried+=flows[e]*result.advancedSeconds();}
        if(after.reservoirs().get(node).fixed()) {
            double in=0;for(var b:result.boundaries())if(b.nodeId()==id&&b.kind()==ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE)in+=mass(b.moles());
            return in+carried;
        }
        return mass(before.reservoirs().get(node).inventory().moles())+carried-mass(after.reservoirs().get(node).inventory().moles());
    }
    /** The take's three checks of one interval: a bill above zero, equal to the buffers; the ambient's FLUSH records equal to
     * what the placeholders held. */
    private void checkTake(String name,Take take,double paid) {
        assertTrue(take.buffers()>0,name+": the take wrote buffers");
        assertEquals(take.buffers(),paid,1e-6*take.buffers(),name+": the roots paid exactly the buffers ("+paid+" kg against "+take.buffers()+" kg)");
        for(int c=0;c<mw.length;c++)assertEquals(-take.ambient()[c],take.flushed()[c],1e-12*Math.max(1e-30,Math.abs(take.ambient()[c])),name+": component "+c+" of the ambient leaves by its FLUSH record");
        assertEquals(-take.ambientEnergy(),take.flushedEnergy(),1e-12*Math.max(1,Math.abs(take.ambientEnergy())),name+": the ambient's energy leaves with it");
    }
    private static int marked(PassiveNetwork graph){int m=0;for(var node:graph.reservoirs())if(node.junction()&&node.inventory().placeholder())m++;return m;}

    /** G1: the line, a fixed root. The generator pays the two buffers by its record, the fittings' nitrogen leaves by the
     * FLUSH records, and every interval closes, the one in which the fittings are reached too. */
    @Test void g1TheLineIsPaidForByItsGenerator() {
        var graph=line();
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;
        for(int slice=0;slice<5;slice++) {
            solver.replayStart(graph,committed);
            var result=solver.solve(graph,.1,PassiveIntervalSolver.Settings.defaults(),NOOP);committed=result;graph=result.graph();
        }
        assertEquals(2,marked(graph),"both fittings are placeholders before the opening");
        double nitrogenBuilt=held(graph)[nitrogen];
        var pipes=new ArrayList<>(graph.pipes());
        pipes.set(2,pipes.get(2).withControl(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,2,SENSOR,2)));
        graph=new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());
        double worst=0,worstEnergy=0,flushedNitrogen=0;int takes=0;
        for(int slice=0;slice<20;slice++) {
            var start=graph;var before=held(graph);
            solver.replayStart(graph,committed);
            var result=solver.solve(graph,.1,PassiveIntervalSolver.Settings.defaults(),NOOP);committed=result;graph=result.graph();
            assertEquals(.1,result.advancedSeconds(),0,"open slice "+slice+": the whole slice commits");
            var c=closure(before,held(graph),result);worst=Math.max(worst,c[0]);worstEnergy=Math.max(worstEnergy,c[1]);
            var take=take(start,graph,result);flushedNitrogen+=take.flushed()[nitrogen];
            if(take.taken()>0) {
                takes++;double paid=paid(start,graph,1,result);
                System.out.println("TAKE_G1 slice="+slice+" taken="+take.taken()+" buffersKg="+take.buffers()+" generatorPaidKg="+paid+" ambientN2Mol="+take.ambient()[nitrogen]
                        +" flushedN2Mol="+take.flushed()[nitrogen]+" closure="+c[0]+" energyClosure="+c[1]);
                checkTake("G1 slice "+slice,take,paid);
            }
        }
        System.out.println("TAKE_G1 nitrogenBuiltMol="+nitrogenBuilt+" flushedMol="+flushedNitrogen+" nitrogenLeftMol="+held(graph)[nitrogen]+" worstClosure="+worst+" worstEnergy="+worstEnergy);
        assertTrue(takes>=1,"the take fired in a checked interval");
        assertEquals(0,marked(graph),"both fittings took what reached them");
        assertTrue(worst<=1e-12,"the components close across every interval, the take's too: worst "+worst);
        assertTrue(worstEnergy<=1e-10,"the energy closes across every interval: worst "+worstEnergy);
        assertEquals(-nitrogenBuilt,flushedNitrogen,1e-12*nitrogenBuilt,"the fittings' nitrogen leaves by the FLUSH records");
    }

    /** {@code LiquidHighPointTest}'s placeholder line into an empty 200 m3 vessel at pump {@code pump}: three stopped slices,
     * then {@code slices} started; every interval checked. Returns the top, the flow and the takes. */
    private void highPoint(String name,com.wormzjl.icheme.science.machine.CentrifugalPump pump,int slices,double flow,double flowBound) {
        var receiver=PassiveNetwork.emptyVessel(7,0,200,model);var built=receiver.state();
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,waterSupply(1.5e5),PassiveNetwork.NodeKind.GENERATOR),PassiveNetwork.placeholderJunction(2,0,built),PassiveNetwork.placeholderJunction(3,0,built),
                PassiveNetwork.placeholderJunction(4,24,built),PassiveNetwork.placeholderJunction(5,6,built),PassiveNetwork.placeholderJunction(6,0,built),receiver);
        var pipes=List.of(new PassiveNetwork.Pipe(11,0,1,LOOP),new PassiveNetwork.Pipe(12,1,2,LOOP,new FlowControl.Machine(pump,0,true)),
                new PassiveNetwork.Pipe(13,2,3,RISER),new PassiveNetwork.Pipe(14,3,4,RISER),new PassiveNetwork.Pipe(15,4,5,LOOP),new PassiveNetwork.Pipe(16,5,6,LOOP));
        var graph=PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model);
        int minted=marked(graph);
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;
        double worst=0,worstEnergy=0,buffers=0,paidTotal=0;int takes=0;
        for(int slice=0;slice<3+slices;slice++) {
            if(slice==3){var started=new ArrayList<>(graph.pipes());started.set(1,started.get(1).withControl(new FlowControl.Machine(pump,1,true)));graph=new PassiveNetwork(graph.reservoirs(),started,graph.scheduledTransfers());}
            var start=graph;var before=held(graph);
            solver.replayStart(graph,committed);
            var result=solver.solve(graph,.1,PassiveIntervalSolver.Settings.defaults(),NOOP);committed=result;graph=result.graph();
            assertEquals(.1,result.advancedSeconds(),0,name+" slice "+slice+": the whole slice commits");
            var c=closure(before,held(graph),result);worst=Math.max(worst,c[0]);worstEnergy=Math.max(worstEnergy,c[1]);
            var take=take(start,graph,result);
            if(take.taken()>0) {
                takes++;double paid=paid(start,graph,1,result);buffers+=take.buffers();paidTotal+=paid;
                System.out.println("TAKE_G2 "+name+" slice="+slice+" taken="+take.taken()+" buffersKg="+take.buffers()+" generatorPaidKg="+paid+" closure="+c[0]+" energyClosure="+c[1]);
                checkTake("G2 "+name+" slice "+slice,take,paid);
            }
        }
        var top=graph.reservoirs().get(3).state();double end=committed.endpointFlows()[5];
        System.out.println("TAKE_G2 "+name+" minted="+minted+" left="+marked(graph)+" buffersKg="+buffers+" paidKg="+paidTotal+" top="+top.pressure()+"Pa vapour="+top.vaporVolume()
                +" flow="+end+" worstClosure="+worst+" worstEnergy="+worstEnergy);
        assertEquals(4,minted,name+": the four fittings past the supply's are minted as placeholders (the supply drives the first at the mint)");
        assertTrue(takes>=1,name+": the take fired in a checked interval");
        assertEquals(0,marked(graph),name+": every fitting took what reached it");
        assertTrue(worst<=1e-12,name+": the components close across every interval: worst "+worst);
        assertTrue(worstEnergy<=1e-10,name+": the energy closes across every interval: worst "+worstEnergy);
        assertEquals(3170,top.pressure(),60,name+": the top stands at water's vapour pressure");
        assertEquals(flow,end,flowBound,name+": the siphon's flow");
    }

    /** G2: the high-point line at the rig's pump and at a pump whose siphon runs at 25 kg/s (TRACE-26's run 3), a fixed root:
     * the supply pays for the five fittings, and the line reaches {@code main}'s siphon. */
    @Test void g2TheHighPointLineIsPaidForByItsSupplyAtBothPumps() {
        highPoint("rig",PUMP,80,42.8,.2);
        highPoint("slow",new com.wormzjl.icheme.science.machine.CentrifugalPump(.0125,26,.7,1475),150,24.97,.3);
    }

    /**
     * G3: CLOSURE-1's ring, a vessel root that is short. A 1 m3 tank placed empty, a ring of three fittings built on its
     * ambient behind a stopped pump (tank, fitting, pump, fitting, fitting, tank), the tank charged with water at 10 kg/s
     * from a 3 bar supply through a flow valve, the pump started at slice 10 and the supply shut at slice 20. The tank
     * pays at most half of what it holds: the fittings take smaller buffers, the pump primes and the ring circulates.
     */
    @Test void g3TheRingIsPaidForByItsShortTank() {
        double[] n=new double[mw.length];n[water]=1;
        var supply=model.flashTP(298.15,3e5,n,NOOP);
        var tank=PassiveNetwork.emptyVessel(2,0,1,model);var ambient=tank.state();
        var built=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,supply,PassiveNetwork.NodeKind.GENERATOR),tank,
                PassiveNetwork.placeholderJunction(3,0,ambient),PassiveNetwork.placeholderJunction(4,0,ambient),PassiveNetwork.placeholderJunction(5,0,ambient)),
                List.of(new PassiveNetwork.Pipe(10,0,1,List.of(PIPE),new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,10,SENSOR,1)),
                        new PassiveNetwork.Pipe(11,1,2,LOOP),new PassiveNetwork.Pipe(12,2,3,LOOP,new FlowControl.Machine(PUMP,0,true)),
                        new PassiveNetwork.Pipe(13,3,4,LOOP),new PassiveNetwork.Pipe(14,4,1,LOOP)));
        var graph=PassiveNetwork.mintJunctions(built,model);
        int minted=marked(graph);
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;
        double worst=0,worstEnergy=0;int refused=0,takes=0;
        for(int slice=0;slice<30;slice++) {
            if(slice==10||slice==20) {
                var pipes=new ArrayList<>(graph.pipes());
                if(slice==10)pipes.set(2,pipes.get(2).withControl(new FlowControl.Machine(PUMP,1,true)));
                else pipes.set(0,pipes.get(0).withControl(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,0,SENSOR,2)));
                graph=new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());
            }
            var start=graph;var before=held(graph);
            solver.replayStart(graph,committed);
            var result=solver.solve(graph,.1,PassiveIntervalSolver.Settings.defaults(),NOOP);committed=result;graph=result.graph();
            assertEquals(.1,result.advancedSeconds(),0,"slice "+slice+": the whole slice commits");
            refused+=result.rejectedSubsteps();
            var c=closure(before,held(graph),result);worst=Math.max(worst,c[0]);worstEnergy=Math.max(worstEnergy,c[1]);
            var take=take(start,graph,result);
            if(take.taken()>0) {
                takes++;double paid=paid(start,graph,2,result);
                System.out.println("TAKE_G3 slice="+slice+" taken="+take.taken()+" buffersKg="+take.buffers()+" perFittingKg="+take.buffers()/take.taken()+" tankPaidKg="+paid
                        +" tankBeforeKg="+mass(start.reservoirs().get(1).inventory().moles())+" tankAfterKg="+mass(graph.reservoirs().get(1).inventory().moles())+" refused="+result.rejectedSubsteps()+" closure="+c[0]+" energyClosure="+c[1]);
                checkTake("G3 slice "+slice,take,paid);
            }
        }
        double ringFlow=committed.endpointFlows()[2];
        System.out.println("TAKE_G3 minted="+minted+" left="+marked(graph)+" ringFlowKgS="+ringFlow+" heldWaterKg="+held(graph)[water]*mw[water]
                +" refusedSteps="+refused+" worstClosure="+worst+" worstEnergy="+worstEnergy);
        assertEquals(3,minted,"the ring's fittings are minted as placeholders: no source drives them behind the stopped pump");
        assertTrue(takes>=1,"the take fired in a checked interval");
        assertEquals(0,marked(graph),"the circulating water reached every fitting");
        assertTrue(ringFlow>1,"the pump primes and the ring circulates: "+ringFlow+" kg/s");
        assertTrue(worst<=1e-12,"the components close across every interval: worst "+worst);
        assertTrue(worstEnergy<=1e-10,"the energy closes across every interval: worst "+worstEnergy);
    }

    /**
     * G4: a carbon dioxide loop on the GameTest's numbers ({@code DenseFluidGameTests}' closed loop): a 1 m3 tank placed empty
     * and charged from a 9 MPa, 295 K CO2 generator through a 1 m line throughout, and a ring tank, fitting, pump, fitting,
     * heater tube (wall 365 K), fitting, cooler tube (wall 285 K), fitting, tank, its fittings built on the tank's ambient.
     * The bore (0.1 m), the in-line pump's design and the tubes' 1 m2 are this rig's, not the GameTest's (not read). The
     * tank pays for the ring's buffers, a heated buffer's whole energy field included (D4); every interval closes. 120
     * slices: on the take as built the ring runs 27.7 kg/s against 80.1 kg of buffers, a 2.89 s transit, so three transits
     * need the take (slice 11) plus 8.7 s (the baseline, DONOR_PAYS_REVIEW.md, 2026-11-29).
     */
    @Test void g4ACarbonDioxideLoopIsPaidForByItsTank() {
        int co2=index("CarbonDioxide");
        double[] n=new double[mw.length];n[co2]=1;
        var charge=model.flashTP(295,9e6,n,NOOP);
        var tank=PassiveNetwork.emptyVessel(2,0,1,model);var ambient=tank.state();
        double[] hot=new double[8],cold=new double[8];Arrays.fill(hot,365);Arrays.fill(cold,285);
        var heater=new HeatSide(1,HeatCurve.Films.DEFAULT,hot,0,0,0,1);var cooler=new HeatSide(1,HeatCurve.Films.DEFAULT,cold,0,0,0,1);
        var built=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,charge,PassiveNetwork.NodeKind.GENERATOR),tank,
                PassiveNetwork.placeholderJunction(3,0,ambient),PassiveNetwork.placeholderJunction(4,0,ambient),PassiveNetwork.placeholderJunction(5,0,ambient),PassiveNetwork.placeholderJunction(6,0,ambient)),
                List.of(new PassiveNetwork.Pipe(10,0,1,STUB),new PassiveNetwork.Pipe(11,1,2,LOOP),new PassiveNetwork.Pipe(12,2,3,LOOP,InlineMovers.design(.1,true)),
                        new PassiveNetwork.Pipe(13,3,4,LOOP).withHeat(heater),new PassiveNetwork.Pipe(14,4,5,LOOP).withHeat(cooler),new PassiveNetwork.Pipe(15,5,1,LOOP)));
        var graph=PassiveNetwork.mintJunctions(built,model);
        int minted=marked(graph);
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;
        double worst=0,worstEnergy=0;int takes=0,afterTake=0;double transit=Double.NaN;
        for(int slice=0;slice<120;slice++) {
            var start=graph;var before=held(graph);
            solver.replayStart(graph,committed);
            var result=solver.solve(graph,.1,PassiveIntervalSolver.Settings.defaults(),NOOP);committed=result;graph=result.graph();
            assertEquals(.1,result.advancedSeconds(),0,"slice "+slice+": the whole slice commits");
            var c=closure(before,held(graph),result);worst=Math.max(worst,c[0]);worstEnergy=Math.max(worstEnergy,c[1]);
            var take=take(start,graph,result);
            if(take.taken()>0) {
                takes++;double paid=paid(start,graph,2,result);
                var tankBefore=start.reservoirs().get(1);var tankAfter=graph.reservoirs().get(1);
                System.out.println("TAKE_G4 slice="+slice+" taken="+take.taken()+" buffersKg="+take.buffers()+" tankPaidKg="+paid+" tankBeforeKg="+mass(tankBefore.inventory().moles())
                        +" tankAfterKg="+mass(tankAfter.inventory().moles())+" tankT="+tankBefore.state().temperature()+"->"+tankAfter.state().temperature()+"K closure="+c[0]+" energyClosure="+c[1]);
                // The share: each buffer against the take as built (the baseline's 27.78, 27.79, 1.00, 23.54 kg), and D5's cap.
                double[] base={27.7846,27.7857,1.0,23.5423};var share=new StringBuilder();
                for(int node=2;node<=5;node++)share.append(String.format(Locale.ROOT," n%d=%.4fkg/%.4f",node,mass(graph.reservoirs().get(node).inventory().moles()),mass(graph.reservoirs().get(node).inventory().moles())/base[node-2]));
                System.out.println("TAKE_G4 share"+share+" cap="+Math.min(1,.5*mass(tankBefore.inventory().moles())/80.1126)+" tankAfter="+tankAfter.state().pressure()+"Pa vapour="+tankAfter.state().vaporVolume()+" liquid="+tankAfter.state().condensedVolume());
                checkTake("G4 slice "+slice,take,paid);
            }
            if(takes>0&&marked(graph)==0) {
                afterTake++;double flow=Math.abs(result.endpointFlows()[2]),buffers=0;
                for(int node=2;node<=5;node++)buffers+=mass(graph.reservoirs().get(node).inventory().moles());
                transit=flow>0?buffers/flow:Double.NaN;
            }
            if(slice>=9&&slice<=14||slice%10==9)System.out.println("TAKE_G4 slice="+slice+" steps="+result.acceptedSubsteps()+"/"+result.rejectedSubsteps()+" reasons="+result.rejectionReasons()+" pump="+result.endpointModes().get(2)+" tankKg="+mass(graph.reservoirs().get(1).inventory().moles())+" vapour="+graph.reservoirs().get(1).state().vaporVolume()+" tank="+graph.reservoirs().get(1).state().pressure()+"Pa/"+graph.reservoirs().get(1).state().temperature()+"K flows="+Arrays.toString(result.endpointFlows())+" left="+marked(graph));
        }
        System.out.println("TAKE_G4 minted="+minted+" left="+marked(graph)+" afterTakeSlices="+afterTake+" transitS="+transit+" worstClosure="+worst+" worstEnergy="+worstEnergy);
        assertEquals(4,minted,"the ring's fittings are minted as placeholders: no source drives the ring of an empty tank");
        assertTrue(takes>=1,"the take fired in a checked interval");
        assertEquals(0,marked(graph),"the circulating CO2 reached every fitting");
        assertTrue(afterTake*.1>=3*transit,"at least three ring transits after the take: "+afterTake+" slices, transit "+transit+" s");
        assertTrue(worst<=1e-12,"the components close across every interval: worst "+worst);
        assertTrue(worstEnergy<=1e-10,"the energy closes across every interval: worst "+worstEnergy);
    }
}
