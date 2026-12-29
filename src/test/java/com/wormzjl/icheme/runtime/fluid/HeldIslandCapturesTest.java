package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Objects;
import java.util.zip.GZIPInputStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Hold gates from the players' captures: each island here held in a world and was fixed (batch
 * 2026-12-04-test-world-pump-control, HOLD_2056_REVIEW.md section 10). A capture under {@code /fluid/held/<name>/} is a held
 * island cut out of its save with the save's own codec ({@code tools/load-hold/HeldCaptureScratchTest.java} writes it; its
 * packs are gzipped): at the online tick before the island's retry, the island's checkpoint, the islands that hold its
 * exchangers' partner sides (the reads the retry takes), the cut desalter of a port node among them, and the world facts of
 * those devices. The test reloads it as a server starts (one synchronous worker, factor 4), runs the world to the retry, and
 * asserts the held island commits its slice with no hold, then checks one physical outcome.
 */
class HeldIslandCapturesTest {
    /** The captures were saved on the compound list before the amines: on the list of today a load drops their state, and with it the held pass. */
    private static final MaterialCatalog SAVED_ON=FluidTestSupport.beforeTheAmines();
    /** The crude outlet of the captures' desalter, unit 24. */
    private static final long CRUDE=DesalterCut.identity(24,DesalterCut.Nozzle.OIL,true);
    @BeforeEach void theDataOfTheSaves(){MaterialRuntime.publish(SAVED_ON);}
    @AfterEach void reset(){EventPathWorld.time=SimulationTime.ONLINE;MaterialRuntime.reset();}

    private static InputStream resource(String path) {
        return Objects.requireNonNull(HeldIslandCapturesTest.class.getResourceAsStream(path),path);
    }
    /** Capture {@code name}'s world, reloaded exactly (its core record and packs, as a world load reads them). */
    private static EventPathWorld reload(String name) throws IOException {
        EventPathWorld.time=SimulationTime.of(4);
        var model=EventPathWorld.timed(FluidThermodynamics.forNetwork(SAVED_ON,FluidPresetCatalog.NETWORK_PACKAGE));
        var base="/fluid/held/"+name+"/";
        CompoundTag core;
        try(var in=resource(base+"icheme_fluid_core.dat")){core=NbtIo.readCompressed(in,NbtAccounter.unlimitedHeap()).getCompound("data");}
        var packs=new HashMap<Long,byte[]>();
        for(long pack:core.getLongArray("Packs"))try(var in=new GZIPInputStream(resource(base+"icheme_fluid/fluid-"+pack+".pack.gz"))){packs.put(pack,in.readAllBytes());}
        var loaded=FluidCheckpointStore.memory(new FluidCheckpointCodec.Image(core,packs)).load(core,key->key.on(model));
        assertEquals(FluidCheckpointStore.Route.EXACT,loaded.route(),"the capture loads as saved, its state kept: "+loaded.reason());
        var world=new EventPathWorld(1,loaded.world().orElseThrow(),loaded.checkpoint().islands(),SAVED_ON,model,java.util.List.of());
        world.separators(ElectricStores.Settings.DEFAULT);
        return world;
    }
    /** Runs {@code world} to {@code island}'s retry and returns the island after it: its slice committed, no hold published. */
    private static IslandCoordinator.Snapshot retry(EventPathWorld world,long island) {
        var held=world.coordinator.observe(island);
        assertTrue(held.status().startsWith("HELD"),"the capture holds the island held: "+held.status());
        long retryAt=held.clock().retryAtTick();
        while(world.ledger.onlineTick()<=retryAt+1&&world.held.stream().noneMatch(h->h.island()==island)&&world.coordinator.observe(island).clock().committedTick()==held.clock().committedTick())world.tick();
        var after=world.coordinator.observe(island);
        assertEquals(java.util.List.of(),world.held.stream().filter(h->h.island()==island).toList(),"no hold");
        assertFalse(after.status().startsWith("HELD"),after.status());
        assertTrue(after.clock().committedTick()>held.clock().committedTick(),"the retry commits its slice");
        var result=after.lastResult().orElseThrow();
        assertTrue(result.acceptedSubsteps()>0,"accepted substeps");
        return after;
    }
    private static double sum(double[] values){return Arrays.stream(values).sum();}
    private static PassiveNetwork.Reservoir node(PassiveNetwork graph,long id){return graph.reservoirs().stream().filter(n->n.id()==id).findFirst().orElseThrow(()->new AssertionError("no node "+id));}
    /** The committed average mass flow of the pipe from node {@code from} to node {@code to}, kg/s (positive from to to). */
    private static double flow(IslandCoordinator.Snapshot island,long from,long to) {
        var graph=island.graph();var flows=island.lastResult().orElseThrow().averageMassFlows();
        for(int i=0;i<graph.pipes().size();i++){var p=graph.pipes().get(i);
            if(graph.reservoirs().get(p.first()).id()==from&&graph.reservoirs().get(p.second()).id()==to)return flows[i];}
        throw new AssertionError("no pipe "+from+" to "+to);
    }

    /** Island 1801, the owner's fired heater (FEED_STOP_REVIEW.md sections 8 and 9): held on a Phase/device active-set cycle
     * of a stalled Newton search until a later converged pass replaced the carried point (commit d84b81da0). Its retry
     * commits the 40-tick slice from 8 800. */
    @Test void heaterIslandCommitsItsSlice() throws IOException {
        var world=reload("owner-1801");
        var after=retry(world,1801);
        assertEquals(8840,after.clock().committedTick(),"the slice 8 800 to 8 840 commits whole");
        assertEquals(8.0,after.lastResult().orElseThrow().advancedSeconds(),1e-9,"8 s of process at factor 4");
        // The desalter's outlet plan feeds the heater 128.81 kg/s: its account holds the one cycle's credit of 161.009 kg/s it was
        // saved with, and an outlet gives at most what leaves a quarter of a cycle behind (batch 2026-12-23-desalter-rest; the
        // whole account, 161.0 kg/s, before). A capture without the desalter's facts or its nozzle logs fed 0 or 338.7 kg/s and
        // committed too.
        assertEquals(161.009/1.25,flow(after,CRUDE,13),.129,"the feed runs at the desalter's planned outlet rate");
    }

    /** Island 1808, probe run 1's fired heater (FEED_STOP_REVIEW.md section 10): its first pass started with both coil inlets
     * reversed, from the law read again on restated states, until a converged balance handed the pass its own law flows (form
     * A, commit 2b0903dd3). The crude runs forward through both coils and every junction takes it. */
    @Test void heaterCoilsRunForwardAndEveryJunctionTakesCrude() throws IOException {
        var world=reload("run1-1808");
        var after=retry(world,1808);
        // Each coil's inlet pipe falls 5 m from its feed junction to the coil (nodes 13 to 4 and 15 to 6 of the review).
        assertTrue(flow(after,-715,19)>0,"the first coil's inlet runs forward: "+flow(after,-715,19)+" kg/s");
        assertTrue(flow(after,-717,22)>0,"the second coil's inlet runs forward: "+flow(after,-717,22)+" kg/s");
        var junctions=after.graph().reservoirs().stream().filter(n->n.kind()==PassiveNetwork.NodeKind.JUNCTION).toList();
        assertEquals(15,junctions.size());
        assertTrue(junctions.stream().noneMatch(n->n.inventory().placeholder()),"every junction has taken what reached it");
    }

    /** Island 1808 again, cut without island 1796, so its coil exchanger reads its partner side stopped (STOPPED_PARTNER_REVIEW.md):
     * the side moves no heat. Its retry held at every step size: in the whole world's retry with the partner still, the feed
     * valve's change from its open pass to regulation found no converged regulated balance, and the regulated pass started on the
     * choked outlet valve's plateau (a law flow of 6 686 kg/s at a cap of 674). Each law flow past its cap now starts at its
     * transported flow (PassiveStepSolver.offPlateau). */
    @Test void heaterSolvesWithItsExchangerPartnerStopped() throws IOException {
        var world=reload("run1-1808-stopped");
        var after=retry(world,1808);
        assertEquals(0,ExchangerCoupling.heat(after.lastResult().orElseThrow(),-4611686018427387888L),"the exchanger's crude side moves no heat");
        // The cut desalter's plan, read back on the logs as the cut holds them, sets the feed valve's target at 77.61 kg/s: the logs
        // hold no credit, so the account of 155.213 kg/s over a cycle leaves over two (batch 2026-12-23-desalter-rest; over one
        // before, at which the held pass regulated too).
        assertEquals(155.213/2,flow(after,CRUDE,13),.078,"the feed runs at the feed valve's target");
        assertTrue(flow(after,-715,19)>0&&flow(after,-717,22)>0,"both coils run forward");
    }

    /** Island 2056, the owner's naphtha tank (HOLD_2056_REVIEW.md): the pass loop counted the start's regime though the closure
     * solved it with its trace vapour folded, and refused the tank's own split as a phase cycle at every retry (form A,
     * commit aac489ad4). The open tank keeps its oil, water and the trace of vapour its equilibrium holds. */
    @Test void openTankKeepsItsTraceVapour() throws IOException {
        var world=reload("report-2056");
        var after=retry(world,2056);
        var tank=node(after.graph(),1838).state();
        assertTrue(sum(tank.liquidAmountsView())>0&&sum(tank.aqueousAmountsView())>0,"oil and water");
        double vapour=sum(tank.vaporAmountsView());
        assertEquals(.643,vapour,.643*.01,"the trace of vapour the tank's equilibrium holds, about 0.643 mol");
    }
}
