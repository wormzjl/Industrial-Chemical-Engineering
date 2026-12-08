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
    record Run(EventPathWorld w,long upper,long lower,double most,String where,List<Sample> samples,double massDrop) {}
    /**
     * The lower tank at one tick, from its island's committed graph and last result: the net flow into it and the
     * generator's flow (kg/s), its pressure (Pa), mass (kg), liquid volume (m3) and level (m, the liquid's share of its
     * volume over its level height), its liquid's density (kg/m3), the feed junction's pressure (Pa) and elevation (m), the
     * tank's elevation, and the feed line's loss at the flow into the tank (Pa, {@link PipeResistance#pressureDrop} on the
     * tank's liquid).
     */
    record Sample(long tick,double inflow,double generator,double tankPressure,double mass,double liquid,double level,double rho,
                  double junctionPressure,double junctionZ,double tankZ,double loss,double lineRho) {
        /** The static head from the junction to the tank's liquid surface: the feed line (junction to the tank's bottom) on
         * the junction's stream, which stands in it ({@code StepEquations.columnEnds}: the donor's column), and the tank's
         * level on its liquid. */
        double head(){return lineRho*PassiveStepSolver.GRAVITY*(tankZ-junctionZ)+rho*PassiveStepSolver.GRAVITY*level;}
        /** P(feed junction) - P(tank) - that head. */
        double residual(){return junctionPressure-tankPressure-head();}
        /** The same on the tank's liquid alone, rho g (surface - z_junction). */
        double oneDensityResidual(){return junctionPressure-tankPressure-rho*PassiveStepSolver.GRAVITY*(tankZ+level-junctionZ);}
    }
    static final long[] SAMPLES={5_000,10_000,15_000,20_000};
    static Sample sample(EventPathWorld w,long lower) {
        for(var s:w.coordinator.observe()) {
            var g=s.graph();int tank=-1;
            for(int i=0;i<g.reservoirs().size();i++)if(g.reservoirs().get(i).id()==lower)tank=i;
            if(tank<0||s.lastResult().isEmpty())continue;
            var model=w.coordinator.model(s.id());double[] flows=s.lastResult().get().averageMassFlows();var node=g.reservoirs().get(tank);var st=node.state();
            double inflow=0,generator=0,junctionP=Double.NaN,junctionZ=Double.NaN,loss=Double.NaN,lineRho=Double.NaN;
            double liquid=st.condensedVolume(),level=liquid/node.inventory().volume()*node.inventory().levelHeight();
            double rho=liquid>0?model.liquidMass(st)/liquid:Double.NaN;
            for(int i=0;i<g.pipes().size();i++) {
                var p=g.pipes().get(i);
                if(g.reservoirs().get(p.first()).kind()==PassiveNetwork.NodeKind.GENERATOR)generator+=flows[i];
                if(p.first()!=tank&&p.second()!=tank)continue;
                double into=p.second()==tank?flows[i]:-flows[i];inflow+=into;
                int other=p.second()==tank?p.first():p.second();
                if(p.control() instanceof FlowControl.Passive&&g.reservoirs().get(other).junction()) {
                    var js=g.reservoirs().get(other).state();junctionP=js.pressure();junctionZ=g.reservoirs().get(other).elevation();lineRho=js.mass()/js.volume();
                    double mu=model.phaseViscosity(st,com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.OIL,new com.wormzjl.icheme.science.fluid.transport.MixtureViscosity.Workspace(),null,model.defaultParticles());
                    loss=0;if(Math.abs(into)>0&&rho>0)for(var section:p.sections())loss+=PipeResistance.pressureDrop(section,Math.abs(into),rho,mu);
                }
            }
            return new Sample(w.ledger.onlineTick(),inflow,generator,st.pressure(),st.mass(),liquid,level,rho,junctionP,junctionZ,node.elevation(),loss,lineRho);
        }
        return null;
    }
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
        double most=0,lastMass=Double.NaN,massDrop=0;String where="";var samples=new ArrayList<Sample>();
        while(w.held.isEmpty()&&w.ledger.onlineTick()<end) {
            w.tick();
            for(var s:w.coordinator.observe()) {
                for(var n:s.graph().reservoirs())if(n.id()==lower){double m=n.empty()?0:n.state().mass();if(lastMass==lastMass)massDrop=Math.max(massDrop,lastMass-m);lastMass=m;}
                if(s.lastResult().isEmpty())continue;var r=s.lastResult().get();var pipes=r.graph().pipes();var flows=r.averageMassFlows();
                for(int i=0;i<pipes.size()&&i<flows.length;i++)
                    if(pipes.get(i).control() instanceof FlowControl.ControlValve v&&v.massControl()&&Math.abs(flows[i])>most){most=Math.abs(flows[i]);where="island "+s.id()+" at tick "+w.ledger.onlineTick();}
            }
            for(long t:SAMPLES)if(w.ledger.onlineTick()==t){var sample=sample(w,lower);if(sample!=null){samples.add(sample);System.out.println("POCKET sample "+sample+" residual="+sample.residual()+" head="+sample.head()+" oneDensityResidual="+sample.oneDensityResidual());}}
        }
        return new Run(w,upper,lower,most,where,samples,massDrop);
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

    /** The online tick the end-state run ends at. */
    static final long FULL_END=20_000;
    /** The flow into the lower tank at the end, as a share of the generator's flow, below which the fill is at its tail. */
    static final double TAIL_SHARE=.005;
    /** The hydrostatic balance's tolerance, as a share of the static head ({@link Sample#head}). */
    static final double BALANCE_SHARE=.01;
    /** The largest fall of the lower tank's mass from one tick to the next that is rounding, kg. */
    static final double MASS_ROUNDING=1e-6;

    /**
     * The fill's end. A fill against a compressing, condensing vapour space approaches its end asymptotically, so the
     * flow into the lower tank decays and does not stop: it decays monotonically over ticks 5,000 to 20,000, ends below
     * 0.5 % of the generator's flow, and the feed junction stands over the tank by the static head to the tank's surface
     * plus the feed line's loss at that flow, within 1 % of the head; the tank's mass never falls; the valve still passes
     * nothing and the upper tank stays empty. The head is the feed line's 1 m on the junction's stream, which stands in it
     * (crude with 7.7 % vapour by volume at 2.3 bar, 770 kg/m3, measured), and the tank's level on its settled liquid
     * (834 kg/m3): on the liquid alone the residual is -622 Pa against a 6 Pa loss (measured at tick 20,000). The
     * diagnosis expected 2.3 to 2.4 bar with a 1 m head; the tank stands at 2.149 bar under 1.87 m.
     */
    @Test void fillEndsWithTheValvePassingNothing() {
        var run=run(FULL_END);print(run);
        System.out.println("POCKET largest mass fall "+run.massDrop()+" kg");
        assertQuiet(run);
        var s=run.samples();
        assertEquals(SAMPLES.length,s.size(),"a sample at every sampled tick");
        for(int i=1;i<s.size();i++)assertTrue(s.get(i).inflow()<s.get(i-1).inflow(),"the flow into the lower tank decays: "+s.get(i-1).inflow()+" kg/s at "+s.get(i-1).tick()+", "+s.get(i).inflow()+" at "+s.get(i).tick());
        var end=s.getLast();
        assertTrue(end.inflow()>=0&&end.inflow()<TAIL_SHARE*end.generator(),"the flow into the lower tank at the end, "+end.inflow()+" kg/s, is below 0.5 % of the generator's "+end.generator());
        assertTrue(end.inflow()<s.get(1).inflow(),"below its value at tick 10,000");
        assertEquals(end.loss(),end.residual(),BALANCE_SHARE*end.head(),"the hydrostatic balance: residual "+end.residual()+" Pa against the line's loss "+end.loss()+" Pa, head "+end.head()+" Pa");
        assertTrue(run.massDrop()<=MASS_ROUNDING,"the lower tank's mass never falls: largest fall "+run.massDrop()+" kg");
    }
}
