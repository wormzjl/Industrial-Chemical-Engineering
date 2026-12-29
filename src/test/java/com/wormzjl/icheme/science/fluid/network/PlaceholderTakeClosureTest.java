package com.wormzjl.icheme.science.fluid.network;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A take is a mint (owner, 2026-11-29, batch 2026-11-27-port-lines-and-desalter-unit, BOOKED_TAKE_PLAN.md step 3, the
 * parent's restatement): a placeholder that something reaches takes what its source held at the step's start (TAKE-FILL),
 * and the take is booked at the fitting, one record of what the buffer holds less the ambient it replaces
 * ({@code StartSeeds.minted}); it charges no source, no fixed node, no vessel, no port. Each gate asserts that placeholders
 * exist at the mint, that the take fired inside a checked interval, that each taken fitting's record and its ambient sum to
 * its buffer, that no vessel's inventory and no fixed node's record moved by the take (each equals what its pipes carried),
 * that no fitting holds a component its sources did not hold at the slice's start, and that every interval closes from its
 * dispatched graph against its boundaries and pump work, per component to 1e-12 relative and in energy to 1e-10, as the
 * GameTest's ledgers and the campaign's closure read it. Before (CLOSURE-0), the reached placeholder's buffer was minted
 * with nothing booked: on the line below 19.012 kg of water appeared and its 0.8028 mol of nitrogen vanished.
 */
class PlaceholderTakeClosureTest extends PortFixture {
    private static final PipeResistance.Geometry PIPE=new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final PipeResistance.Geometry LOOP=new PipeResistance.Geometry(5,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final PipeResistance.Geometry STUB=new PipeResistance.Geometry(1,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final PipeResistance.Geometry RISER=new PipeResistance.Geometry(30,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final com.wormzjl.icheme.science.machine.CentrifugalPump PUMP=new com.wormzjl.icheme.science.machine.CentrifugalPump(.02,50,.7,1475);
    private static final UUID SENSOR=new UUID(0x7a34706c6863L,2);

    /** {@link PlaceholderJunctionTest}'s line: water at 358.7 K and 1.8 bar 1 m above two fittings built on 1 atm nitrogen,
     * minted while a void stood in the supply's place, behind a shut flow valve into a void; {@code port}: the supply's run
     * a port's valve ({@link FlowControl.ControlValve#port}). */
    private PassiveNetwork line(boolean port) {
        double[] n=new double[mw.length];n[water]=1;
        var generator=model.flashTP(358.7,180000,n,NOOP);var air=nitrogenAt(101325);
        var supply=port?new PassiveNetwork.Pipe(10,0,1,List.of(PIPE),FlowControl.ControlValve.port()):new PassiveNetwork.Pipe(10,0,1,PIPE);
        var minted=PassiveNetwork.mintJunctions(new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,1,air,PassiveNetwork.NodeKind.VOID),
                PassiveNetwork.placeholderJunction(2,0,air),PassiveNetwork.placeholderJunction(3,0,air),new PassiveNetwork.Reservoir(4,0,air,PassiveNetwork.NodeKind.VOID)),
                List.of(supply,new PassiveNetwork.Pipe(11,1,2,PIPE),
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

    /** What one interval's takes moved: the fittings it took (start indices), their records at the fittings (kg), the
     * ambient they held (kg) and the buffers they hold after (kg). */
    record Take(List<Integer> fittings,double recordKg,double ambientKg,double buffersKg){int taken(){return fittings.size();}}
    private Take take(PassiveNetwork start,PassiveNetwork after,PassiveIntervalSolver.Result result) {
        var fittings=new ArrayList<Integer>();double record=0,ambient=0,buffers=0;
        for(int i=0;i<start.reservoirs().size();i++) {
            var b=start.reservoirs().get(i);var a=after.reservoirs().get(i);
            if(!b.junction()||!b.inventory().placeholder()||a.inventory().placeholder())continue;
            fittings.add(i);ambient+=mass(b.inventory().moles());buffers+=mass(a.inventory().moles());
            for(var boundary:result.boundaries())if(boundary.nodeId()==b.id())record+=mass(boundary.moles());
        }
        return new Take(fittings,record,ambient,buffers);
    }
    /** What node {@code index} gained over the interval beyond what its connections carried in (kg): for a fixed node its
     * records less what its connections carried out, for a vessel its change less what they carried in and its own records.
     * Zero where the take charged nothing to it. */
    private double charged(PassiveNetwork before,PassiveNetwork after,int index,PassiveIntervalSolver.Result result) {
        long id=after.reservoirs().get(index).id();double carried=0;var flows=result.averageMassFlows();
        for(int e=0;e<flows.length;e++){var pipe=after.pipes().get(e);if(pipe.first()==index)carried-=flows[e]*result.advancedSeconds();if(pipe.second()==index)carried+=flows[e]*result.advancedSeconds();}
        double own=0;for(var b:result.boundaries())if(b.nodeId()==id)own+=mass(b.moles());
        if(after.reservoirs().get(index).fixed())return own+carried;
        return mass(after.reservoirs().get(index).inventory().moles())-mass(before.reservoirs().get(index).inventory().moles())-carried-own;
    }
    /** The components the slice's sources held at its start: every node that is not a placeholder and not a void. */
    private boolean[] sources(PassiveNetwork start) {
        boolean[] held=new boolean[mw.length];
        for(var node:start.reservoirs()) {
            if(node.kind()==PassiveNetwork.NodeKind.VOID||node.junction()&&node.inventory().placeholder())continue;
            var n=node.fixed()?com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(node.state()):node.inventory().moles();
            for(int c=0;c<mw.length;c++)if(n[c]>0)held[c]=true;
        }
        return held;
    }
    /** The take's checks of one interval: each taken fitting's record and its ambient sum to its buffer; no vessel and no
     * fixed node is charged by it; no taken fitting holds a component its sources did not hold. */
    private void checkTake(String name,PassiveNetwork start,PassiveNetwork after,PassiveIntervalSolver.Result result,Take take) {
        assertTrue(take.buffersKg()>0,name+": the take wrote buffers");
        for(int j:take.fittings()){long id=start.reservoirs().get(j).id();int records=0;
            for(var b:result.boundaries())if(b.nodeId()==id){records++;assertEquals(ConservativeTransport.BoundaryTransfer.Kind.MINT,b.kind(),name+": fitting "+id+"'s record is a MINT");}
            assertEquals(1,records,name+": fitting "+id+" holds one take record");}
        assertEquals(take.buffersKg(),take.recordKg()+take.ambientKg(),1e-9*take.buffersKg(),name+": the fittings' records and their ambient sum to their buffers");
        for(int i=0;i<after.reservoirs().size();i++) {
            var node=after.reservoirs().get(i);if(node.junction())continue;
            double scale=Math.max(1,mass(node.fixed()?com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(node.state()):node.inventory().moles()));
            assertEquals(0,charged(start,after,i,result),1e-9*scale,name+": node "+node.id()+" ("+node.kind()+") is charged nothing by the take");
        }
        var sources=sources(start);
        for(int j:take.fittings()){var n=after.reservoirs().get(j).inventory().moles();double total=Arrays.stream(n).sum();
            for(int c=0;c<mw.length;c++)if(!sources[c])assertFalse(n[c]>1e-12*total,name+": fitting "+after.reservoirs().get(j).id()+" holds component "+c+" ("+n[c]+" mol) its sources did not hold");}
    }
    private static int marked(PassiveNetwork graph){int m=0;for(var node:graph.reservoirs())if(node.junction()&&node.inventory().placeholder())m++;return m;}

    /** G1 and G5: the line, its two fittings taken at the opening of the flow valve; {@code port}: the supply is a port,
     * planned for the interval as a unit plans its outlet. */
    private void lineGate(String name,boolean port) {
        var graph=line(port);
        Map<Long,PortPlan> plans=new HashMap<>();
        if(port){double[] n=new double[mw.length];n[water]=1;plans.put(1L,new PortPlan(1,1,2,358.7,n));}
        var settings=PassiveIntervalSolver.Settings.defaults();
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;
        for(int slice=0;slice<5;slice++) {
            solver.replayStart(graph,committed);
            var result=solver.solve(graph,.1,settings,NOOP,settings.initialStep(),Map.of(),plans);committed=result;graph=result.graph();
        }
        assertEquals(2,marked(graph),name+": both fittings are placeholders before the opening");
        double nitrogenBuilt=held(graph)[nitrogen];
        var pipes=new ArrayList<>(graph.pipes());
        pipes.set(2,pipes.get(2).withControl(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,2,SENSOR,2)));
        graph=new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());
        double worst=0,worstEnergy=0,declared=0;int takes=0;
        for(int slice=0;slice<20;slice++) {
            var start=graph;var before=held(graph);
            solver.replayStart(graph,committed);
            var result=solver.solve(graph,.1,settings,NOOP,settings.initialStep(),Map.of(),plans);committed=result;graph=result.graph();
            assertEquals(.1,result.advancedSeconds(),0,name+" open slice "+slice+": the whole slice commits");
            var c=closure(before,held(graph),result);worst=Math.max(worst,c[0]);worstEnergy=Math.max(worstEnergy,c[1]);
            var take=take(start,graph,result);
            if(take.taken()>0) {
                takes++;declared+=take.recordKg();
                System.out.println("TAKE_"+name+" slice="+slice+" taken="+take.taken()+" buffersKg="+take.buffersKg()+" recordKg="+take.recordKg()+" ambientKg="+take.ambientKg()
                        +" supplyCharged="+charged(start,graph,0,result)+" closure="+c[0]+" energyClosure="+c[1]);
                checkTake(name+" slice "+slice,start,graph,result,take);
            }
        }
        System.out.println("TAKE_"+name+" nitrogenBuiltMol="+nitrogenBuilt+" nitrogenLeftMol="+held(graph)[nitrogen]+" declaredKg="+declared+" worstClosure="+worst+" worstEnergy="+worstEnergy);
        assertTrue(takes>=1,name+": the take fired in a checked interval");
        assertEquals(0,marked(graph),name+": both fittings took what reached them");
        assertEquals(0,held(graph)[nitrogen],0,name+": the fittings' nitrogen left with the take's record");
        assertTrue(worst<=1e-12,name+": the components close across every interval, the take's too: worst "+worst);
        assertTrue(worstEnergy<=1e-10,name+": the energy closes across every interval: worst "+worstEnergy);
    }
    /** G1: the line from a generator; the take is declared at the two fittings, the generator charged nothing. */
    @Test void g1TheLineIsMintedAtItsFittings(){lineGate("G1",false);}
    /** G5: the same line from a port (a generator its interval plans, behind the port's valve): the take is declared at the
     * fittings, and the port's record over the take's interval is exactly what its valve carried. */
    @Test void g5APortRootedLineIsMintedAtItsFittings(){lineGate("G5",true);}

    /** {@code LiquidHighPointTest}'s placeholder line into an empty 200 m3 vessel at pump {@code pump}: three stopped slices,
     * then {@code slices} started; every interval checked. */
    private void highPoint(String name,com.wormzjl.icheme.science.machine.CentrifugalPump pump,int slices,double flow,double flowBound) {
        var receiver=PassiveNetwork.emptyVessel(7,0,200,model);var built=receiver.state();
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,waterSupply(1.5e5),PassiveNetwork.NodeKind.GENERATOR),PassiveNetwork.placeholderJunction(2,0,built),PassiveNetwork.placeholderJunction(3,0,built),
                PassiveNetwork.placeholderJunction(4,24,built),PassiveNetwork.placeholderJunction(5,6,built),PassiveNetwork.placeholderJunction(6,0,built),receiver);
        var pipes=List.of(new PassiveNetwork.Pipe(11,0,1,LOOP),new PassiveNetwork.Pipe(12,1,2,LOOP,new FlowControl.Machine(pump,0,true)),
                new PassiveNetwork.Pipe(13,2,3,RISER),new PassiveNetwork.Pipe(14,3,4,RISER),new PassiveNetwork.Pipe(15,4,5,LOOP),new PassiveNetwork.Pipe(16,5,6,LOOP));
        var graph=PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model);
        int minted=marked(graph);
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;
        double worst=0,worstEnergy=0,declared=0;int takes=0;
        for(int slice=0;slice<3+slices;slice++) {
            if(slice==3){var started=new ArrayList<>(graph.pipes());started.set(1,started.get(1).withControl(new FlowControl.Machine(pump,1,true)));graph=new PassiveNetwork(graph.reservoirs(),started,graph.scheduledTransfers());}
            var start=graph;var before=held(graph);
            solver.replayStart(graph,committed);
            var result=solver.solve(graph,.1,PassiveIntervalSolver.Settings.defaults(),NOOP);committed=result;graph=result.graph();
            assertEquals(.1,result.advancedSeconds(),0,name+" slice "+slice+": the whole slice commits");
            var c=closure(before,held(graph),result);worst=Math.max(worst,c[0]);worstEnergy=Math.max(worstEnergy,c[1]);
            var take=take(start,graph,result);
            if(take.taken()>0) {
                takes++;declared+=take.recordKg();
                System.out.println("TAKE_G2 "+name+" slice="+slice+" taken="+take.taken()+" buffersKg="+take.buffersKg()+" recordKg="+take.recordKg()+" closure="+c[0]+" energyClosure="+c[1]);
                checkTake("G2 "+name+" slice "+slice,start,graph,result,take);
            }
        }
        var top=graph.reservoirs().get(3).state();double end=committed.endpointFlows()[5];
        System.out.println("TAKE_G2 "+name+" minted="+minted+" left="+marked(graph)+" declaredKg="+declared+" top="+top.pressure()+"Pa vapour="+top.vaporVolume()
                +" flow="+end+" worstClosure="+worst+" worstEnergy="+worstEnergy);
        assertEquals(4,minted,name+": the four fittings past the supply's are minted as placeholders (the supply drives the first at the mint)");
        assertTrue(takes>=1,name+": the take fired in a checked interval");
        assertEquals(0,marked(graph),name+": every fitting took what reached it");
        assertTrue(worst<=1e-12,name+": the components close across every interval: worst "+worst);
        assertTrue(worstEnergy<=1e-10,name+": the energy closes across every interval: worst "+worstEnergy);
        assertEquals(3170,top.pressure(),60,name+": the top stands at water's vapour pressure");
        assertEquals(flow,end,flowBound,name+": the siphon's flow");
    }

    /** G2: the high-point line at the rig's pump and at a pump whose siphon runs at 25 kg/s (TRACE-26's run 3): the four
     * fittings are declared, the supply charged nothing, and the line reaches {@code main}'s siphon. */
    @Test void g2TheHighPointLineIsMintedAtItsFittingsAtBothPumps() {
        highPoint("rig",PUMP,80,42.8,.2);
        highPoint("slow",new com.wormzjl.icheme.science.machine.CentrifugalPump(.0125,26,.7,1475),150,24.97,.3);
    }

    /**
     * A pump the last interval left standing fills the line behind it from its first pass, and a step refused after it did starts again where it started: the shorter
     * one that follows it is the step a solver takes that never tried the long one (batch 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md section 21).
     */
    @Test void aRefusedStepsTakeLeavesTheNextStepWhereItStarted() {
        var receiver=PassiveNetwork.emptyVessel(6,0,200,model);var built=receiver.state();
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,waterSupply(1.5e5),PassiveNetwork.NodeKind.GENERATOR),PassiveNetwork.placeholderJunction(2,0,built),PassiveNetwork.placeholderJunction(3,0,built),
                PassiveNetwork.placeholderJunction(4,2,built),PassiveNetwork.placeholderJunction(5,2,built),receiver);
        var pipes=List.of(new PassiveNetwork.Pipe(11,0,1,LOOP),new PassiveNetwork.Pipe(12,1,2,LOOP,new FlowControl.Machine(PUMP,0,true)),
                new PassiveNetwork.Pipe(13,2,3,LOOP),new PassiveNetwork.Pipe(14,3,4,LOOP),new PassiveNetwork.Pipe(15,4,5,LOOP));
        var graph=PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model);
        var committed=new PassiveIntervalSolver(model).solve(graph,.1,PassiveIntervalSolver.Settings.defaults(),NOOP);graph=committed.graph();
        assertEquals(3,marked(graph),"the line behind the standing pump is empty");
        var started=new ArrayList<>(graph.pipes());started.set(1,started.get(1).withControl(new FlowControl.Machine(PUMP,1,true)));
        graph=new PassiveNetwork(graph.reservoirs(),started,graph.scheduledTransfers());
        var solver=new PassiveStepSolver(model);solver.replayStart(graph,committed);
        step(solver,graph,.4);var after=step(solver,graph,.1);
        var fresh=new PassiveStepSolver(model);fresh.replayStart(graph,committed);var alone=step(fresh,graph,.1);
        assertTrue(alone.massFlows()[1]>1,"the pump runs: "+alone.massFlows()[1]+" kg/s");
        assertArrayEquals(alone.massFlows(),after.massFlows(),1e-7,"the short step after the long one");
        for(int i=0;i<nodes.size();i++)assertEquals(alone.states().get(i).pressure(),after.states().get(i).pressure(),1e-3,"node "+i);
        for(int i=2;i<5;i++)assertEquals(0,alone.inventories().get(i).moles()[nitrogen],0,"fitting "+i+" holds the water that reached it");
    }

    /** One step as the interval solver takes it: again with the line it left shut open, where the end it found opens that. */
    private static PassiveStepSolver.Result step(PassiveStepSolver solver,PassiveNetwork graph,double dt) {
        var result=solver.solve(graph,dt,NOOP);var shut=solver.reopenable(graph,result);
        if(shut.isEmpty())return result;
        solver.reopenNext(shut);return solver.solve(graph,dt,NOOP);
    }

    /**
     * G3: CLOSURE-1's ring behind a vessel that holds little. A 1 m3 tank placed empty, a ring of three fittings built on its
     * ambient behind a stopped pump (tank, fitting, pump, fitting, fitting, tank), the tank charged with water at 10 kg/s
     * from a 3 bar supply through a flow valve, the pump started at slice 10 and the supply shut at slice 20. The fittings
     * take full buffers of the tank's water (39.1538 kg each, TAKE-FILL's probe), declared at the fittings; the tank is
     * charged nothing; the pump primes and the ring circulates at the probe's 49.4309 kg/s.
     */
    @Test void g3TheRingIsMintedAtItsFittings() {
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
                takes++;
                var buffers=new StringBuilder();for(int j:take.fittings())buffers.append(' ').append(mass(graph.reservoirs().get(j).inventory().moles()));
                System.out.println("TAKE_G3 slice="+slice+" taken="+take.taken()+" buffersKg="+take.buffersKg()+" each="+buffers+" recordKg="+take.recordKg()+" tankCharged="+charged(start,graph,1,result)
                        +" tankBeforeKg="+mass(start.reservoirs().get(1).inventory().moles())+" tankAfterKg="+mass(graph.reservoirs().get(1).inventory().moles())+" refused="+result.rejectedSubsteps()+" closure="+c[0]+" energyClosure="+c[1]);
                checkTake("G3 slice "+slice,start,graph,result,take);
                for(int j:take.fittings())assertEquals(39.1538,mass(graph.reservoirs().get(j).inventory().moles()),1e-3,"G3: fitting "+graph.reservoirs().get(j).id()+" takes a full buffer of the tank's water");
            }
        }
        double ringFlow=committed.endpointFlows()[2];
        System.out.println("TAKE_G3 minted="+minted+" left="+marked(graph)+" ringFlowKgS="+ringFlow+" heldWaterKg="+held(graph)[water]*mw[water]
                +" refusedSteps="+refused+" worstClosure="+worst+" worstEnergy="+worstEnergy);
        assertEquals(3,minted,"the ring's fittings are minted as placeholders: no source drives them behind the stopped pump");
        assertTrue(takes>=1,"the take fired in a checked interval");
        assertEquals(0,marked(graph),"the circulating water reached every fitting");
        assertEquals(49.4309,ringFlow,1e-3,"the pump primes and the ring circulates at TAKE-FILL's probe's flow: "+ringFlow+" kg/s");
        assertTrue(worst<=1e-12,"the components close across every interval: worst "+worst);
        assertTrue(worstEnergy<=1e-10,"the energy closes across every interval: worst "+worstEnergy);
    }

    /**
     * G4: a carbon dioxide loop on the GameTest's numbers ({@code DenseFluidGameTests}' closed loop): a 1 m3 tank placed empty
     * and charged from a 9 MPa, 295 K CO2 generator through a 1 m line throughout, and a ring tank, fitting, pump, fitting,
     * heater tube (wall 365 K), fitting, cooler tube (wall 285 K), fitting, tank, its fittings built on the tank's ambient.
     * The bore (0.1 m), the in-line pump's design and the tubes' 1 m2 are this rig's, not the GameTest's (not read). The
     * take is declared at the fittings, the tank charged nothing; every interval closes. 120 slices: on the take as built
     * the ring runs 27.7 kg/s against 80.1 kg of buffers, a 2.89 s transit, so three transits need the take (slice 11) plus
     * 8.7 s (the baseline, DONOR_PAYS_REVIEW.md, 2026-11-29).
     */
    @Test void g4ACarbonDioxideLoopIsMintedAtItsFittings() {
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
                takes++;
                var tankBefore=start.reservoirs().get(1);var tankAfter=graph.reservoirs().get(1);
                var buffers=new StringBuilder();for(int j:take.fittings())buffers.append(' ').append(mass(graph.reservoirs().get(j).inventory().moles()));
                System.out.println("TAKE_G4 slice="+slice+" taken="+take.taken()+" buffersKg="+take.buffersKg()+" each="+buffers+" recordKg="+take.recordKg()+" tankCharged="+charged(start,graph,1,result)
                        +" tankBeforeKg="+mass(tankBefore.inventory().moles())+" tankAfterKg="+mass(tankAfter.inventory().moles())+" tankT="+tankBefore.state().temperature()+"->"+tankAfter.state().temperature()+"K closure="+c[0]+" energyClosure="+c[1]);
                checkTake("G4 slice "+slice,start,graph,result,take);
            }
            if(takes>0&&marked(graph)==0) {
                afterTake++;double flow=Math.abs(result.endpointFlows()[2]),buffers=0;
                for(int node=2;node<=5;node++)buffers+=mass(graph.reservoirs().get(node).inventory().moles());
                transit=flow>0?buffers/flow:Double.NaN;
            }
            if(slice%10==9)System.out.println("TAKE_G4 slice="+slice+" tank="+graph.reservoirs().get(1).state().pressure()+"Pa/"+graph.reservoirs().get(1).state().temperature()+"K flows="+Arrays.toString(result.endpointFlows())+" left="+marked(graph));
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
