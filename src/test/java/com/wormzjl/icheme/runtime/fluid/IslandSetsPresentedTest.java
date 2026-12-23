package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.EAST;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Code base review R1: an island presented on the world list with one axis map for the whole island is, part by part, what
 * each part padded alone gives, bit for bit; and an instrument reads the observations of the stored last result, which the
 * presentation carries unchanged, so its read builds no snapshot.
 */
class IslandSetsPresentedTest {
    @AfterEach void counters(){FluidRuntimeDiagnostics.ENABLED=false;FluidRuntimeDiagnostics.reset();}

    @Test void aPresentedIslandIsEachOfItsPartsPaddedAloneAndAnInstrumentReadsTheStoredResult() {
        var w=new EventPathWorld();
        w.place(0,64,0,Kind.GENERATOR,EAST,FluidDeviceSpec.nitrogen(w.catalog),.05);
        w.place(1,64,0,Kind.PIPE,EAST,.05);long sink=w.place(2,64,0,Kind.VOID,EAST,FluidDeviceSpec.nitrogen(w.catalog),.05);
        w.runTo(400);
        long island=w.registry.owner(sink);var from=w.coordinator.model(island);
        assertNotEquals(w.model.compounds(),from.compounds(),"the island carries its own compound list");
        var stored=w.coordinator.observe(island);var last=stored.lastResult().orElseThrow();
        var shown=new IslandSets.Presented().of(stored,from,w.model);
        for(int i=0;i<stored.graph().reservoirs().size();i++)
            assertEquals(bits(IslandSets.paddedNode(stored.graph().reservoirs().get(i),from,w.model)),bits(shown.graph().reservoirs().get(i)),"node "+i);
        var result=shown.lastResult().orElseThrow();
        // A generator to a void books no boundary transfer (its ends are reservoirs); any there is checked.
        for(int i=0;i<last.boundaries().size();i++)
            assertArrayEquals(IslandSets.boundary(last.boundaries().get(i),from,w.model).moles(),result.boundaries().get(i).moles(),"boundary "+i);
        assertFalse(last.pipeTransfers().isEmpty());
        for(int i=0;i<last.pipeTransfers().size();i++) {
            var t=last.pipeTransfers().get(i);var u=result.pipeTransfers().get(i);
            assertTrue(Arrays.deepEquals(IslandSets.stream(t.forward(),from,w.model).phaseMoles(),u.forward().phaseMoles()),"forward "+i);
            assertTrue(Arrays.deepEquals(IslandSets.stream(t.reverse(),from,w.model).phaseMoles(),u.reverse().phaseMoles()),"reverse "+i);
        }
        assertSame(last.observations(),result.observations(),"the presentation carries the observations as stored");
        assertSame(last.observations(),w.coordinator.lastResult(island).orElseThrow().observations());
        FluidRuntimeDiagnostics.reset();FluidRuntimeDiagnostics.ENABLED=true;
        w.coordinator.lastResult(island);
        assertEquals(0L,(long)FluidRuntimeDiagnostics.sample().get("islandSnapshots"),"an instrument's read builds no snapshot");
    }
    /**
     * Every read of an island that stands presents the same padded graph and interval (batch 2026-12-23-codebase-optimization);
     * a preview's own graph does not take their place; a new graph, a new interval or an island let go is padded again.
     */
    @Test void anIslandThatStandsIsPaddedOnce() {
        var w=new EventPathWorld();
        w.place(0,64,0,Kind.GENERATOR,EAST,FluidDeviceSpec.nitrogen(w.catalog),.05);
        w.place(1,64,0,Kind.PIPE,EAST,.05);long sink=w.place(2,64,0,Kind.VOID,EAST,FluidDeviceSpec.nitrogen(w.catalog),.05);
        w.runTo(400);
        long island=w.registry.owner(sink);var from=w.coordinator.model(island);var presented=new IslandSets.Presented();
        var stored=w.coordinator.observe(island);var last=stored.lastResult().orElseThrow();
        assertNotEquals(0,stored.payloadGeneration());
        var first=presented.of(stored,from,w.model);var again=presented.of(w.coordinator.observe(island),from,w.model);
        assertSame(first.graph(),again.graph());assertSame(first.lastResult().orElseThrow(),again.lastResult().orElseThrow());
        assertEquals(last.graph()==stored.graph(),first.lastResult().orElseThrow().graph()==first.graph(),"an interval that ends on the island's graph ends on its padded graph");
        // A preview: another graph, the stored interval, no payload generation.
        var moved=new PassiveNetwork(stored.graph().reservoirs(),stored.graph().pipes(),stored.graph().scheduledTransfers());
        var preview=presented.of(new IslandCoordinator.Snapshot(island,stored.revision(),moved,stored.clock(),stored.lastResult(),"PREVIEW",Map.of(),stored.certificate(),0),from,w.model);
        assertNotSame(first.graph(),preview.graph());assertEquals("PREVIEW",preview.status());
        assertSame(first.lastResult().orElseThrow(),preview.lastResult().orElseThrow());
        assertSame(first.graph(),presented.of(stored,from,w.model).graph(),"the stored graph is still kept");
        // Another stored graph and no interval.
        var other=presented.of(new IslandCoordinator.Snapshot(island,stored.revision(),moved,stored.clock(),Optional.empty(),"READY",Map.of(),Optional.empty(),stored.payloadGeneration()+1),from,w.model);
        assertNotSame(first.graph(),other.graph());assertTrue(other.lastResult().isEmpty());
        var kept=presented.of(stored,from,w.model);presented.forget(island);
        assertNotSame(kept.graph(),presented.of(stored,from,w.model).graph(),"an island let go is padded again");
    }
    /** A node's state and inventory, bit for bit. */
    private static String bits(PassiveNetwork.Reservoir n) {
        var s=n.state();
        return n.id()+":"+Double.doubleToLongBits(s.temperature())+","+Double.doubleToLongBits(s.pressure())+","+Arrays.toString(s.vaporAmountsView())+Arrays.toString(s.liquidAmountsView())+Arrays.toString(s.aqueousAmountsView())
                +(s.vaporPhase()==null?"-":Arrays.toString(s.vaporPhase().logFugacityView()))+(s.liquidPhase()==null?"-":Arrays.toString(s.liquidPhase().logFugacityView()))
                +"|"+Arrays.toString(n.inventory().moles())+","+Double.doubleToLongBits(n.inventory().internalEnergy());
    }
}
