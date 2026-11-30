package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.state.ParticleSize;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The trace flush covers solids (batch 2026-11-30-trace-floor, WP3; {@code PassiveIntervalSolver.TRACE_FLUSH_FRACTION}): a
 * population under 1e-24 of its node's mass (its fluid's and its solids') is removed at an accepted step and booked on the
 * node's FLUSH boundary, leaving the node; a population above it stays. Coking random seed 441's junctions carried
 * populations of 1.5e-74 to 2.5e-28 kg that decayed and were never removed (REMAINING_HOLDS_REVIEW.md).
 *
 * <p>The rig: a vessel, a junction and a second vessel of nitrogen at one pressure and height, joined by two pipes, at rest.
 * The vessel and the junction each hold 1 kg of nitrogen with 1e-30 kg of the demo particle and 1e-3 kg of coke. A node
 * holding a flushable solid is not at rest (decision D16), so the island steps and the flush runs.
 */
class TraceFlushSolidsTest {
    private static final Runnable NOOP=()->{};
    private final FluidThermodynamics model=FluidTestSupport.networkModel();
    private final double[] mw=model.molecularWeights();
    private final int nitrogen=model.components().indexOf("Nitrogen");
    private final SolidInventory.Key trace=new SolidInventory.Key("icheme:demo_particle",new ParticleSize("0.0001"));
    private final SolidInventory.Key bulk=new SolidInventory.Key("icheme:coke",new ParticleSize("0.0001"));

    private SolidInventory solids(double traceKg,double bulkKg) {
        var list=new ArrayList<SolidInventory.Population>();
        if(traceKg>0)list.add(new SolidInventory.Population(model.solids.require("icheme:demo_particle"),trace.size(),traceKg));
        if(bulkKg>0)list.add(new SolidInventory.Population(model.solids.require("icheme:coke"),bulk.size(),bulkKg));
        return new SolidInventory(list);
    }
    /** {@code kg} of nitrogen at 298.15 K and 1 atm with {@code solids}. */
    private FluidThermodynamics.State nitrogen(double kg,SolidInventory solids) {
        double[] n=new double[mw.length];n[nitrogen]=kg/mw[nitrogen];
        var state=model.flashTP(298.15,101325,n,NOOP);
        return solids.empty()?state:state.withSolids(solids);
    }
    private PassiveNetwork rig(SolidInventory vesselSolids,SolidInventory junctionSolids) {
        var geometry=new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
        return new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,nitrogen(1,vesselSolids)),
                new PassiveNetwork.Reservoir(2,0,nitrogen(1,junctionSolids),PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(3,0,nitrogen(1,SolidInventory.EMPTY))),
                List.of(new PassiveNetwork.Pipe(8,0,1,geometry),new PassiveNetwork.Pipe(9,1,2,geometry)));
    }
    private static List<ConservativeTransport.BoundaryTransfer> at(PassiveIntervalSolver.Result result,long node) {
        return result.boundaries().stream().filter(b->b.nodeId()==node).toList();
    }
    private static double solidKg(PassiveNetwork graph,SolidInventory.Key key) {
        double kg=0;for(var node:graph.reservoirs())kg+=node.inventory().solids().mass(key);return kg;
    }

    @Test void aSolidTraceIsFlushedFromAVesselAndAJunctionAndBookedLeavingThem() {
        assertTrue(nitrogen>=0,"the package has nitrogen");
        // The junction sized before the interval (as a compile sizes it), so that its buffer is the one the ledger reads.
        var before=PassiveNetwork.sizeJunctionHoldups(rig(solids(1e-30,1e-3),solids(1e-30,1e-3)),model);
        var result=new PassiveIntervalSolver(model).solve(before,5,PassiveIntervalSolver.Settings.defaults(),NOOP);
        assertTrue(result.advancedSeconds()>0,"the interval commits");
        var after=result.graph();
        for(int i=0;i<2;i++) {
            var node=after.reservoirs().get(i);
            assertEquals(0,node.inventory().solids().mass(trace),"node "+node.id()+": the trace is gone from the inventory");
            assertEquals(0,node.state().solids().mass(trace),"node "+node.id()+": and from the state");
            assertTrue(node.inventory().solids().mass(bulk)>0,"node "+node.id()+": the coke stays");
            assertTrue(node.state().solids().mass(bulk)>0,"node "+node.id()+": in its state too");
            var booked=at(result,node.id()).stream().filter(b->b.kind()==ConservativeTransport.BoundaryTransfer.Kind.FLUSH).toList();
            assertEquals(1,booked.size(),"node "+node.id()+": one FLUSH boundary");
            var flush=booked.getFirst();
            assertEquals(-1,flush.solidDirection(),"node "+node.id()+": the removed solids leave the node");
            assertTrue(flush.solids().mass(trace)>0,"node "+node.id()+": the boundary carries the trace");
            assertEquals(0,flush.solids().mass(bulk),"node "+node.id()+": and not the coke");
            for(double n:flush.moles())assertEquals(0.0,n,"node "+node.id()+": no fluid component was flushed");
            assertEquals(0.0,flush.totalEnergyJoule(),"node "+node.id()+": the removal books no energy");
        }
        assertTrue(at(result,3).isEmpty(),"the vessel without solids books nothing");
        // The interval's solid ledger: owned after = owned before - what the FLUSH boundaries carried out, per population.
        for(var key:List.of(trace,bulk)) {
            double out=0;for(var b:result.boundaries())out+=b.solidDirection()*b.solids().mass(key);
            double a=solidKg(before,key),b=solidKg(after,key);
            assertEquals(a+out,b,1e-12*Math.max(a,Double.MIN_NORMAL),key.material()+" ledger");
        }
        // A one-time removal is not a rate: the interval is not certified.
        var summary=new IslandCertificate.Summary(new IslandCertificate.Interval(0,100,before,result),mw);
        assertTrue(summary.flushed);
        var issued=IslandCertificate.issue(summary,CertificatePolicy.defaults());
        // The node solids changed too, a refusal the certificate reads first; either way none is issued.
        assertNull(issued.certificate(),"refused: "+issued.refusal());assertNotNull(issued.refusal());
    }

    @Test void aVesselHoldingOnlySolidsIsFlushedByTheSameShareOfItsOwnMass() {
        // 1 kg of coke and 1e-30 kg of the demo particle in a closed 1 m3 vessel holding no fluid (D54: its state is the
        // ambient), alone: its mass is its solids', and the same share of it is the bound.
        var empty=PassiveNetwork.emptyVessel(1,0,1,model);var stock=solids(1e-30,1);
        var vessel=new PassiveNetwork.Reservoir(1,0,empty.state().withSolids(stock),PassiveNetwork.NodeKind.RESERVOIR,empty.inventory().with(new double[mw.length],0,stock));
        var before=new PassiveNetwork(List.of(vessel),List.of());
        var result=new PassiveIntervalSolver(model).solve(before,5,PassiveIntervalSolver.Settings.defaults(),NOOP);
        var after=result.graph().reservoirs().getFirst();
        assertEquals(0,after.inventory().solids().mass(trace),"the trace is gone");
        assertEquals(1,after.inventory().solids().mass(bulk),1e-12,"the coke stays");
        var flush=at(result,1).stream().filter(b->b.kind()==ConservativeTransport.BoundaryTransfer.Kind.FLUSH).toList();
        assertEquals(1,flush.size());assertEquals(1e-30,flush.getFirst().solids().mass(trace),1e-42);
    }
}
