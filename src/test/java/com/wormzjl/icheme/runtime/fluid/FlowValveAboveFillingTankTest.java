package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.material.MaterialTestBasis;
import com.wormzjl.icheme.science.material.TiaJuanaTestCatalog;
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A mass-flow valve above a tank that fills from below (batch 2026-12-08-flow-valve-pocket-hold, step P0): hold-fuzz seed
 * 156's world with its flow valve, block for block and tick for tick, at the game's default time factor and budgets.
 *
 * <p>A crude generator (353.5 K, 348.7 kPa) fills the lower tank (y = 1) through a 0.01 m pipe under it. Above that tank a
 * 2 kg/s flow valve faces down: it passes flow only from the 0.1 m pipe above it (y = 3, beside the upper tank and under an
 * upright pump, which the game lays as a plain pipe) into the lower tank. Nothing feeds the upper side, so the valve
 * carries nothing and the upper tank stays empty while the lower tank fills; the line along z at y = 0 runs to two voids.
 *
 * <p>The blocks, controls, specs and online ticks are those {@code HoldFuzzTest.world}, {@code device} and
 * {@code flowValves} (tools/unified-thermo-port-forms/hold-fuzz-bundled/) draw for seed 156, written out here; each
 * device is registered as {@code HoldFuzzTest.World.place} registers it.
 *
 * <p>Before the fix the island held at online tick 2,861, "Substep refinement exhausted: Phase/device active-set cycle"
 * (SEED156_HOLD_REVIEW.md, batch 2026-12-08-valve-law): the junction above the valve was minted on 5.85 kg of the
 * generator's crude that no flow delivered. The fix (O4, batch 2026-12-08-flow-valve-pocket-hold): every junction the
 * mint leaves undriven is a placeholder holding the ambient, whatever it was built on.
 */
class FlowValveAboveFillingTankTest {
    static final int COMPONENTS=MaterialTestBasis.NETWORK+1,NITROGEN=MaterialTestBasis.NITROGEN;
    /** HoldFuzzTest.CRUDE: the Tia Juana feed of the network package, on the harness's axis. */
    static final double[] CRUDE=Arrays.copyOf(TiaJuanaTestCatalog.thermo("icheme:tjl20_methane_nitrogen").crudeFeed(TiaJuanaTestCatalog.ASSAY_ID).moleFractions(),COMPONENTS);
    /** HoldFuzzTest.FLOW_SENSOR. */
    static final UUID SENSOR=new UUID(0x7661_6c76_655f_6c61L,0x77_5f73_7465_7030L);
    /** The online tick the run ends at: past the stored hold (2,861), before the harness's first target edit (4,234). */
    static final long END=3400;
    /** A flow at or below this, kg/s, is no flow. */
    static final double NO_FLOW=1e-9;

    @AfterEach void reset(){EventPathWorld.time=SimulationTime.ONLINE;}

    static FluidDeviceSpec nitrogenTank(){double[] n=new double[COMPONENTS];n[NITROGEN]=1;return new FluidDeviceSpec(1,298.15,101325,n);}
    static PhysicalFluidTopology.Position at(int x,int y,int z){return new PhysicalFluidTopology.Position(EventPathWorld.DIM,x,y,z);}
    static int axis(PhysicalFluidTopology.Direction facing){var back=switch(facing){case DOWN->UP;case UP->DOWN;case NORTH->SOUTH;case SOUTH->NORTH;case WEST->EAST;case EAST->WEST;};return 1<<facing.ordinal()|1<<back.ordinal();}
    /** Registers {@code device} with {@code spec} (a pipe's: the world's 1 m3 nitrogen charge) as HoldFuzzTest.World.place does. */
    static long submit(EventPathWorld w,PhysicalFluidTopology.Device device,FluidDeviceSpec spec) {
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(device.id(),new WorldTopologyLedger.Registration(device,spec!=null?spec:FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG),0))),device.id()+1,null);
        return device.id();
    }
    static long block(EventPathWorld w,int x,int y,int z,Kind kind,PhysicalFluidTopology.Direction facing,double bore,FluidDeviceSpec spec) {
        long id=w.ledger.nextIdentity();
        return submit(w,PhysicalFluidTopology.Device.builder(id,at(x,y,z),kind,facing,new PipeResistance.Geometry(1,bore,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive()).build(),spec);
    }
    /** A straight pipe joined along {@code facing} carrying {@code control}: the flow valve, and the upright pump (no control). */
    static long inline(EventPathWorld w,int x,int y,int z,PhysicalFluidTopology.Direction facing,double bore,FlowControl control) {
        long id=w.ledger.nextIdentity();
        return submit(w,PhysicalFluidTopology.Device.builder(id,at(x,y,z),Kind.PIPE,facing,new PipeResistance.Geometry(1,bore,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),control).build().withJoints(axis(facing)),null);
    }

    /** The world run to {@code end}: the upper and lower tanks' identities, the flow valve's largest committed flow and where. */
    record Run(EventPathWorld w,long upper,long lower,double most,String where) {}
    static Run run(long end) {
        EventPathWorld.time=SimulationTime.of(SimulationTime.DEFAULT_FACTOR);
        var w=new EventPathWorld();
        w.runTo(397);block(w,0,0,2,Kind.GENERATOR,NORTH,.01,new FluidDeviceSpec(1,353.5195514436079,348651.4015822029,CRUDE.clone()));
        w.runTo(427);long upper=block(w,0,3,0,Kind.RESERVOIR,NORTH,.02,nitrogenTank());
        w.runTo(585);block(w,0,0,-1,Kind.PIPE,NORTH,.01,null);
        w.runTo(588);block(w,0,0,-2,Kind.VOID,NORTH,.01,nitrogenTank());
        // pump[0.01,500kPa] facing UP: no in-line mover fits upright, so the straight pipe without its mover.
        w.runTo(643);inline(w,0,4,1,UP,.1,new FlowControl.Passive());
        block(w,0,0,1,Kind.PIPE,NORTH,.01,null);
        w.runTo(920);inline(w,0,2,1,DOWN,.1,new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,2.0,SENSOR,1));
        w.runTo(930);long lower=block(w,0,1,1,Kind.RESERVOIR,NORTH,.1,nitrogenTank());
        w.runTo(937);block(w,0,0,0,Kind.VOID,EAST,.02,nitrogenTank());
        w.runTo(1234);block(w,0,3,1,Kind.PIPE,NORTH,.1,null);
        double most=0;String where="";
        while(w.held.isEmpty()&&w.ledger.onlineTick()<end) {
            w.tick();
            for(var s:w.coordinator.observe()) {
                if(s.lastResult().isEmpty())continue;var r=s.lastResult().get();var pipes=r.graph().pipes();var flows=r.averageMassFlows();
                for(int i=0;i<pipes.size()&&i<flows.length;i++)
                    if(pipes.get(i).control() instanceof FlowControl.ControlValve v&&v.massControl()&&Math.abs(flows[i])>most){most=Math.abs(flows[i]);where="island "+s.id()+" at tick "+w.ledger.onlineTick();}
            }
        }
        return new Run(w,upper,lower,most,where);
    }
    /** No hold; the flow valve never carried flow; the upper tank holds nothing. */
    static void assertQuiet(Run run) {
        var w=run.w();
        assertTrue(w.held.isEmpty(),"holds at "+w.held);
        for(var s:w.coordinator.observe())assertFalse(s.status().startsWith("HELD"),"island "+s.id()+": "+s.status());
        assertTrue(run.most()<=NO_FLOW,"the flow valve carried "+run.most()+" kg/s, "+run.where());
        PassiveNetwork.Reservoir tank=null;
        for(var s:w.coordinator.observe())for(var node:s.graph().reservoirs())if(node.id()==run.upper())tank=node;
        assertNotNull(tank,"the upper tank is on an island");
        assertTrue(tank.empty(),"the upper tank holds "+tank.state().mass()+" kg");
    }
    /** Every island's nodes and its last committed flows, for the record. */
    static void print(Run run) {
        for(var s:run.w().coordinator.observe()) {
            System.out.println("POCKET island "+s.id()+" committed="+s.clock().committedTick()+" status="+s.status());
            var g=s.graph();
            for(var n:g.reservoirs())System.out.println("POCKET   node id="+n.id()+" "+n.kind()+" z="+n.elevation()+" P="+n.state().pressure()+" T="+n.state().temperature()+" m="+n.state().mass()
                    +" placeholder="+n.inventory().placeholder()+" empty="+n.empty());
            double[] flows=s.lastResult().map(PassiveIntervalSolver.Result::averageMassFlows).orElse(new double[0]);
            for(int i=0;i<g.pipes().size();i++){var p=g.pipes().get(i);System.out.println("POCKET   pipe "+g.reservoirs().get(p.first()).id()+"->"+g.reservoirs().get(p.second()).id()+" "+p.control()+" flow="+(i<flows.length?flows[i]:Double.NaN));}
        }
    }

    @Test void flowValveAboveFillingTankCarriesNothingWithoutAHold() {
        var run=run(END);print(run);
        assertQuiet(run);
        // The junction above the valve (the valve line's upstream end) is a placeholder: no flow reached it, so it holds the
        // ambient, the network's nitrogen, and no fluid of the island (batch 2026-12-08-flow-valve-pocket-hold, O4).
        boolean seen=false;
        for(var s:run.w().coordinator.observe()) {
            var g=s.graph();var compounds=run.w().coordinator.model(s.id()).compounds();int nitrogen=compounds.indexOf(com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.NITROGEN);
            for(var p:g.pipes()) {
                if(!(p.control() instanceof FlowControl.ControlValve))continue;
                var above=g.reservoirs().get(p.first());seen=true;
                assertTrue(above.junction(),"the valve's upstream end is a junction: "+above.kind());
                assertTrue(above.inventory().placeholder(),"the junction above the valve is a placeholder");
                double[] moles=above.inventory().moles();
                for(int c=0;c<moles.length;c++){int k=c;if(c!=nitrogen)assertEquals(0,moles[c],()->"the junction above the valve holds compound "+k+(k<compounds.size()?" "+compounds.get(k):""));}
            }
        }
        assertTrue(seen,"the flow valve is on an island");
    }

    /** The online tick the end-state run ends at: the world without the valve stood full at 13,161; a margin past it. */
    static final long FULL_END=20_000;
    /** A flow at or below this, kg/s, into the lower tank is a stopped fill. */
    static final double STOPPED=1e-6;

    /**
     * The fill's end: the lower tank stops filling (expected by the diagnosis at about 2.3 to 2.4 bar, the generator then
     * passing about 0.8 kg/s to the void), the valve still passes nothing and the upper tank stays empty.
     */
    @Test void fillEndsWithTheValvePassingNothing() {
        var run=run(FULL_END);print(run);
        assertQuiet(run);
        boolean seen=false;
        for(var s:run.w().coordinator.observe()) {
            var g=s.graph();int tank=-1;
            for(int i=0;i<g.reservoirs().size();i++)if(g.reservoirs().get(i).id()==run.lower())tank=i;
            if(tank<0)continue;seen=true;
            double[] flows=s.lastResult().orElseThrow().averageMassFlows();
            for(int i=0;i<g.pipes().size();i++){var p=g.pipes().get(i);if(p.first()!=tank&&p.second()!=tank)continue;
                assertTrue(Math.abs(flows[i])<=STOPPED,"the line "+g.reservoirs().get(p.first()).id()+"->"+g.reservoirs().get(p.second()).id()+" at the lower tank carries "+flows[i]+" kg/s");}
            System.out.println("POCKET lower tank P="+g.reservoirs().get(tank).state().pressure()+" Pa (expected by the diagnosis 2.3e5 to 2.4e5)");
        }
        assertTrue(seen,"the lower tank is on an island");
    }
}
