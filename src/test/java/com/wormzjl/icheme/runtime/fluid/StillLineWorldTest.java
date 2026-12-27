package com.wormzjl.icheme.runtime.fluid;

import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.*;
import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.machine.CentrifugalPump;
import com.wormzjl.icheme.science.material.MaterialTestBasis;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * S48 of batch 2026-12-25-amine-absorption in placed blocks: a pump built with its line under an empty tank lifts once the tank
 * has liquid, and one whose line climbs over the tank's outlet on its way does not. The line's highest point comes from the blocks,
 * at a placement and at a load.
 */
class StillLineWorldTest {
    private static final double BORE=.05;
    /** A tank at 70 fed with water at 3 bar from above, {@code line} from its bottom outlet to a pump at 64, against 10 bar. */
    private static EventPathWorld plant(int[][] line) {
        var w=new EventPathWorld();var passive=new FlowControl.Passive();
        w.place(0,70,0,Kind.RESERVOIR,NORTH,BORE);
        for(var cell:line)w.place(cell[0],cell[1],0,Kind.PIPE,NORTH,passive,null,BORE);
        int x=line[line.length-1][0];
        w.place(x,64,-1,Kind.PUMP,NORTH,new FlowControl.Machine(new CentrifugalPump(.002,200,.7),1,true),null,BORE);
        w.place(x,64,-2,Kind.PIPE,NORTH,passive,null,BORE);
        w.place(x,64,-3,Kind.VOID,NORTH,passive,EventPathWorld.pure(MaterialTestBasis.NETWORK,298.15,10e5),BORE);
        w.runTo(600);
        w.place(0,71,0,Kind.PIPE,NORTH,passive,null,.02);
        w.place(0,72,0,Kind.GENERATOR,NORTH,passive,EventPathWorld.pure(MaterialTestBasis.NETWORK,298.15,3e5),.02);
        w.runTo(3000);w.assertKeptUp("a pump under a tank");
        return w;
    }
    private static IslandCoordinator.Snapshot island(EventPathWorld w) {
        return w.coordinator.snapshots().stream().filter(s->pump(s.graph())>=0).findFirst().orElseThrow();
    }
    private static int pump(PassiveNetwork graph){for(int e=0;e<graph.pipes().size();e++)if(graph.pipes().get(e).control() instanceof FlowControl.Machine)return e;return -1;}
    private static double crest(PassiveNetwork graph){return graph.pipes().stream().mapToDouble(PassiveNetwork.Pipe::crest).max().orElseThrow();}

    @Test void aPumpUnderATankLiftsOnceTheTankHasLiquid() {
        var s=island(plant(new int[][] {{0,69},{0,68},{0,67},{0,66},{0,65},{0,64}}));int pump=pump(s.graph());var r=s.lastResult().orElseThrow();
        System.out.println("STILL_LINE_WORLD modes="+r.endpointModes()+" flows="+Arrays.toString(r.averageMassFlows())+" "+s.status());
        assertEquals(PassiveNetwork.Pipe.NO_CREST,crest(s.graph()));
        assertTrue(r.averageMassFlows()[pump]>.1,"the pump lifts: "+r.endpointModes()+" "+Arrays.toString(r.averageMassFlows()));
    }

    @Test void aLineOverTheOutletKeepsItsGasAndALoadKnowsIt() {
        var w=plant(new int[][] {{0,69},{1,69},{2,69},{2,70},{2,71},{2,72},{3,72},{4,72},{4,71},{4,70},{4,69},{4,68},{4,67},{4,66},{4,65},{4,64}});
        var s=island(w);int pump=pump(s.graph());var r=s.lastResult().orElseThrow();
        System.out.println("STILL_LINE_WORLD over the outlet modes="+r.endpointModes()+" flows="+Arrays.toString(r.averageMassFlows())+" "+s.status());
        assertEquals(72,crest(s.graph()));
        assertEquals(FlowControl.Mode.CLOSED,r.endpointModes().get(pump));assertEquals(0,r.averageMassFlows()[pump]);
        var loaded=new EventPathWorld(1,w.ledger.snapshot(),w.entries());
        assertEquals(72,crest(island(loaded).graph()),"no save holds it: the load compiles it");
        loaded.runTo(loaded.ledger.onlineTick()+600);
        assertEquals(0,island(loaded).lastResult().orElseThrow().averageMassFlows()[pump]);assertEquals(72,crest(island(loaded).graph()));
    }
}
