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
 * <p>This test stays red until the fix of the pocket hold: on today's code the island holds at online tick 2,861,
 * "Substep refinement exhausted: Phase/device active-set cycle" (SEED156_HOLD_REVIEW.md, batch 2026-12-08-valve-law).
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

    @Test void flowValveAboveFillingTankCarriesNothingWithoutAHold() {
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
        w.runTo(930);block(w,0,1,1,Kind.RESERVOIR,NORTH,.1,nitrogenTank());
        w.runTo(937);block(w,0,0,0,Kind.VOID,EAST,.02,nitrogenTank());
        w.runTo(1234);block(w,0,3,1,Kind.PIPE,NORTH,.1,null);
        double most=0;String where="";
        while(w.held.isEmpty()&&w.ledger.onlineTick()<END) {
            w.tick();
            for(var s:w.coordinator.observe()) {
                if(s.lastResult().isEmpty())continue;var r=s.lastResult().get();var pipes=r.graph().pipes();var flows=r.averageMassFlows();
                for(int i=0;i<pipes.size()&&i<flows.length;i++)
                    if(pipes.get(i).control() instanceof FlowControl.ControlValve v&&v.massControl()&&Math.abs(flows[i])>most){most=Math.abs(flows[i]);where="island "+s.id()+" at tick "+w.ledger.onlineTick();}
            }
        }
        assertTrue(w.held.isEmpty(),"holds at "+w.held);
        for(var s:w.coordinator.observe())assertFalse(s.status().startsWith("HELD"),"island "+s.id()+": "+s.status());
        assertTrue(most<=NO_FLOW,"the flow valve carried "+most+" kg/s, "+where);
        PassiveNetwork.Reservoir tank=null;
        for(var s:w.coordinator.observe())for(var node:s.graph().reservoirs())if(node.id()==upper)tank=node;
        assertNotNull(tank,"the upper tank is on an island");
        assertTrue(tank.empty(),"the upper tank holds "+tank.state().mass()+" kg");
    }
}
