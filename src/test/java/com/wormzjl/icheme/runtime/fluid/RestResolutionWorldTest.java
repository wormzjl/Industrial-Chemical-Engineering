package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.NetworkReduction;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.material.MaterialTestBasis;
import java.util.*;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.*;
import static org.junit.jupiter.api.Assertions.*;
import com.wormzjl.icheme.science.fluid.thermo.TestPhases;

/**
 * Owner decisions D42 and D43 (PHASE_PORTS_REVIEW.md "The certificate is the gauge: rest at 0.1 Pa, zero-flow loops, saved
 * crude cases (2026-10-13)"). Worlds whose sources tie exactly come to rest at a drive the solver's full precision never
 * settles: before the gauge they were solved at roundoff until the Newton failed and the island was held. With the rest
 * test reading drives and flows against 0.1 Pa they certify "STEADY: no flow" and are no longer stepped; their states are
 * kept to the last digit. Each world holds with the rest test of D19 (no band, working tree only; review, section 6).
 */
class RestResolutionWorldTest {
    private static final FluidDeviceSpec WATER=EventPathWorld.pure(MaterialTestBasis.NETWORK,298.15,101325);
    private static void assertAtRestAndCertified(EventPathWorld w,long device,String label) {
        w.assertKeptUp(label);
        var end=w.coordinator.snapshot(w.registry.owner(device));
        if(!end.status().startsWith("STEADY: no flow")) {
            System.out.println("REST_WORLD "+label+" status="+end.status()+" flows="+java.util.Arrays.toString(end.lastResult().map(r->r.averageMassFlows()).orElse(new double[0])));
            for(var node:end.graph().reservoirs())System.out.println("  node "+node.id()+" "+node.kind()+" z="+node.elevation()+" empty="+node.empty()+" P="+node.state().pressure()+" m="+node.state().mass());
            for(var pipe:end.graph().pipes())System.out.println("  pipe "+pipe.id()+" "+pipe.first()+"->"+pipe.second()+" ports="+pipe.firstPort()+"/"+pipe.secondPort());
        }
        assertTrue(end.status().startsWith("STEADY: no flow"),label+": "+end.status());
        for(double q:end.lastResult().orElseThrow().averageMassFlows())assertEquals(0.0,q,label+": nothing moves once certified");
        assertTrue(NetworkReduction.atRest(end.graph(),w.model),label+": the gauge reads no drive on the certified state");
    }
    /** Independent loops among the island's nodes that are not fixed boundaries. */
    private static int loops(PassiveNetwork graph) {
        int[] parent=new int[graph.reservoirs().size()];for(int i=0;i<parent.length;i++)parent[i]=i;int loops=0;
        for(var pipe:graph.pipes()) {
            if(graph.reservoirs().get(pipe.first()).fixed()||graph.reservoirs().get(pipe.second()).fixed())continue;
            int a=pipe.first(),b=pipe.second();while(parent[a]!=a)a=parent[a];while(parent[b]!=b)b=parent[b];
            if(a==b)loops++;else parent[Math.max(a,b)]=Math.min(a,b);
        }
        return loops;
    }

    /**
     * Family B, a tie (defaults seed 138 minimized, with its generator mirrored): two identical 1 atm water generators 2 m
     * up, on equal legs, feed one junction between two identical 1 atm nitrogen tanks on equal legs, fed through their
     * sides. Water falls 2 m and compresses both gases to about 120.86 kPa (1 atm plus the column to the tanks' water). The
     * drive halves every few seconds and within about a minute is below what a gauge reads: both generators then supply
     * equal halves of nothing, both tanks stand at the same pressure to the gauge. It held at tick 1363 on the
     * reconstruction's equation gate with the rest test of D19.
     */
    @Test void twoIdenticalGeneratorsOnOneJunctionComeToRestAtTheGauge() {
        var w=new EventPathWorld();w.runTo(236);
        w.place(-2,1,-1,Kind.PIPE,NORTH,.05);w.place(-1,0,-1,Kind.PIPE,NORTH,.05);w.place(0,0,-1,Kind.PIPE,NORTH,.05);
        long first=w.place(-2,2,-1,Kind.GENERATOR,NORTH,EventPathWorld.defaultControl(Kind.GENERATOR),WATER,.05);
        long south=w.place(0,0,0,Kind.RESERVOIR,NORTH,.05);w.place(0,0,-2,Kind.PIPE,NORTH,.05);
        long north=w.place(0,0,-3,Kind.RESERVOIR,NORTH,.05);w.place(-2,0,-1,Kind.PIPE,NORTH,.05);
        w.place(2,1,-1,Kind.PIPE,NORTH,.05);w.place(2,0,-1,Kind.PIPE,NORTH,.05);w.place(1,0,-1,Kind.PIPE,NORTH,.05);
        w.place(2,2,-1,Kind.GENERATOR,NORTH,EventPathWorld.defaultControl(Kind.GENERATOR),WATER,.05);
        w.runTo(4236);
        assertAtRestAndCertified(w,first,"two generators on one junction");
        var graph=w.coordinator.snapshot(w.registry.owner(first)).graph();
        var a=graph.reservoirs().stream().filter(n->n.id()==south).findFirst().orElseThrow().state();
        var b=graph.reservoirs().stream().filter(n->n.id()==north).findFirst().orElseThrow().state();
        assertTrue(TestPhases.waterVolume(a)>.1&&TestPhases.waterVolume(b)>.1,"both tanks took water before they came to rest: "+TestPhases.waterVolume(a)+", "+TestPhases.waterVolume(b)+" m3");
        // 1 atm plus a 2 m column of water at 997.05 kg/m3 (Region 1 at the state pressure; 120860 Pa at the retired 996.0).
        assertEquals(120880,a.pressure(),5,"1 atm plus the water column");
        assertEquals(a.pressure(),b.pressure(),NetworkReduction.REST_RESOLUTION,"the two tanks read the same on a gauge");
    }

    /**
     * Family C, a zero-flow loop (defaults seed 616 minimized, 11 blocks): a 1 atm water generator joins a ring of pipes that
     * hangs 2 m below it, with a 1 atm void a block above. The generator cannot lift water into the void at its own
     * pressure; around the ring the same water stands on both sides, so nothing drives a circulation. It held on its first
     * interval (Newton iteration limit) when the ring's roundoff circulation was solved.
     */
    @Test void aLoopWithNoNetDriveIsAtRest() {
        var w=new EventPathWorld();w.runTo(116);
        w.place(1,0,-2,Kind.PIPE,NORTH,.05);w.place(1,-2,-1,Kind.PIPE,NORTH,.05);w.place(1,-2,-2,Kind.PIPE,NORTH,.05);w.place(1,0,0,Kind.PIPE,NORTH,.05);
        long generator=w.place(-1,0,-1,Kind.GENERATOR,NORTH,EventPathWorld.defaultControl(Kind.GENERATOR),WATER,.05);
        w.place(1,1,0,Kind.VOID,NORTH,.05);w.place(1,-1,-1,Kind.PIPE,NORTH,.05);w.place(-1,0,0,Kind.PIPE,NORTH,.05);w.place(1,0,-1,Kind.PIPE,NORTH,.05);
        w.place(0,0,0,Kind.PIPE,NORTH,.05);w.place(1,-1,-2,Kind.PIPE,NORTH,.05);
        w.runTo(120);
        var formed=w.coordinator.observe(w.registry.owner(generator)).graph();
        assertTrue(loops(formed)>0,"the ring is a loop of the solved island");
        w.runTo(3116);
        assertAtRestAndCertified(w,generator,"a ring at rest");
    }

    /**
     * Card E9's world (defaults seed 47 minimized, 12 blocks): a 1 atm water generator and a 1 atm void at the same height,
     * joined through a small network that also rises to a nitrogen tank three blocks up. Nothing drives water from one to
     * the other, and the generator cannot lift it to the tank: rest from the start. It held when the junctions, a roundoff
     * away from balance (0.2 microPa), were solved and a roundoff flow booked more of a trace than its node held.
     */
    @Test void cardE9sWorldIsAtRest() {
        var w=new EventPathWorld();w.runTo(629);
        w.place(1,1,-1,Kind.PIPE,NORTH,.05);w.place(1,0,-2,Kind.PIPE,NORTH,.05);w.place(0,3,-1,Kind.RESERVOIR,NORTH,.05);
        long generator=w.place(0,0,-1,Kind.GENERATOR,NORTH,EventPathWorld.defaultControl(Kind.GENERATOR),WATER,.05);
        w.place(0,2,-1,Kind.PIPE,NORTH,.05);w.place(0,2,0,Kind.PIPE,NORTH,.05);w.place(0,3,0,Kind.PIPE,NORTH,.05);w.place(0,1,-1,Kind.PIPE,NORTH,.05);
        w.place(1,0,-4,Kind.VOID,NORTH,.05);w.place(1,0,-3,Kind.PIPE,NORTH,.05);w.place(0,1,0,Kind.PIPE,NORTH,.05);w.place(1,0,-1,Kind.PIPE,NORTH,.05);
        w.runTo(3629);
        assertAtRestAndCertified(w,generator,"card E9");
    }

    private static final double BORE=.25;
    private static PhysicalFluidTopology.Position cell(int x,int y){return new PhysicalFluidTopology.Position(EventPathWorld.DIM,x,y,0);}
    private static FlowControl meter(int x,int y,double set){return new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,1e5,set,.01,new UUID(3,x*100+y),1);}
    /**
     * Main ruling of 2026-12-28, U-400's loop as it stands before its oil: two drums built holding hydrogen at 104 bar, 27 and 64.8 m3, joined over a line 8 m up
     * whose five branches end at shut valves. The gas that came over stands some degrees off in the fittings, their columns add up to more than 0.1 Pa along the
     * path, and the solver finds no flow. Returns the valve at the top.
     */
    private static long charged(EventPathWorld w,long[] drums) {
        var passive=new FlowControl.Passive();int[][] branches={{0,66},{0,69},{3,72},{6,70},{6,67}};long top=0;
        for(int y=65;y<=72;y++){w.place(0,y,0,Kind.PIPE,NORTH,passive,null,BORE);w.place(6,y,0,Kind.PIPE,NORTH,passive,null,BORE);}
        for(int x=1;x<6;x++)w.place(x,72,0,Kind.PIPE,NORTH,passive,null,BORE);
        for(var at:branches) {
            long valve=w.place(at[0],at[1],-1,Kind.PIPE,NORTH,meter(at[0],at[1],0),null,.1);if(at[0]==3)top=valve;
            w.place(at[0],at[1],-2,Kind.VOID,NORTH,passive,EventPathWorld.pure(MaterialTestBasis.NITROGEN,298.15,101325),.1);
        }
        drums[0]=w.placeCharged(cell(0,62),List.of(new PhysicalFluidTopology.Port(cell(0,64),UP,PassiveNetwork.PhasePort.BULK)),27,3,false,new StartingCharge(Map.of("Hydrogen",99900.,"CarbonMonoxide",100.),318));
        drums[1]=w.placeCharged(cell(6,62),List.of(new PhysicalFluidTopology.Port(cell(6,64),UP,PassiveNetwork.PhasePort.BULK)),64.8,3,false,new StartingCharge(Map.of("Hydrogen",242157.,"CarbonMonoxide",242.4),318));
        return top;
    }
    private static double most(IslandCoordinator.Snapshot s){return Arrays.stream(s.lastResult().orElseThrow().endpointFlows()).map(Math::abs).max().orElse(0);}

    @Test void aChargedLoopRestsWithItsGasUnevenInTheFittings() {
        var w=new EventPathWorld();long[] drums=new long[2];charged(w,drums);w.runTo(1200);w.assertKeptUp("a charged loop");
        var s=w.coordinator.snapshot(w.registry.owner(drums[0]));
        assertTrue(s.status().startsWith("STEADY: no flow"),s.status());assertEquals(0,most(s));
        assertFalse(NetworkReduction.atRest(s.graph(),w.model),"its columns still read a drive: what the solver found decides");
        var a=s.graph().reservoirs().stream().filter(n->n.id()==drums[0]).findFirst().orElseThrow().state();
        var b=s.graph().reservoirs().stream().filter(n->n.id()==drums[1]).findFirst().orElseThrow().state();
        // Both columns are hydrogen's at 7.6 kg/m3 over 8 m, a degree apart: some 2 Pa.
        assertEquals(a.pressure(),b.pressure(),50,"one gas space");
    }

    @Test void aLoopAtRestWakesWhenItsValveOpens() {
        var w=new EventPathWorld();long[] drums=new long[2];long valve=charged(w,drums);w.runTo(1200);
        assertTrue(w.coordinator.snapshot(w.registry.owner(drums[0])).status().startsWith("STEADY: no flow"));
        var r=w.registry.registrations().get(valve);
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(valve,new WorldTopologyLedger.Registration(r.device().withControl(meter(3,72,.05)),r.spec(),r.revision()+1))),w.ledger.nextIdentity(),null);
        w.runTo(1800);w.assertKeptUp("a valve opened on a resting loop");
        assertTrue(most(w.coordinator.snapshot(w.registry.owner(drums[0])))>.04,"the valve passes its set");
    }

    @Test void aLoopAtRestWakesWhenANeighbourGives() {
        var w=new EventPathWorld();long[] drums=new long[2];charged(w,drums);w.runTo(1200);
        assertTrue(w.coordinator.snapshot(w.registry.owner(drums[0])).status().startsWith("STEADY: no flow"));
        w.place(3,73,0,Kind.GENERATOR,NORTH,new FlowControl.Passive(),EventPathWorld.pure(MaterialTestBasis.NITROGEN,298.15,110e5),.05);
        w.runTo(1800);w.assertKeptUp("a supply set on a resting loop");
        double drum=w.coordinator.snapshot(w.registry.owner(drums[0])).graph().reservoirs().stream().filter(n->n.id()==drums[0]).findFirst().orElseThrow().state().pressure();
        assertEquals(110e5,drum,.2e5,"the loop came to the supply's pressure");
    }
}
