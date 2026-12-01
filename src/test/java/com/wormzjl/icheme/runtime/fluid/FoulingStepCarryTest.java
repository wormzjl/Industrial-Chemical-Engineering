package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.integrity.FoulingLaw;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.*;

/**
 * A heat side's deposit step keeps its line (batch 2026-12-01-fouling-step-cold-restart, FOULING_STEP_CARRY_PLAN.md): a
 * restate at a level step narrows the side's bore by 0.1 mm and fouls its law's coefficients, and the replacement still
 * carries the island's junction states and committed interval, on the event path as {@code FluidWorldAuthority.restate}
 * submits it. Before, the replacement started its line as an empty nitrogen line at 298.15 K.
 */
class FoulingStepCarryTest {
    private static final FluidThermodynamics MODEL=FluidTestSupport.networkModel();
    private static final double STEP=FoulingLaw.STEP;
    private static PhysicalFluidTopology.Position at(int x,int y,int z){return new PhysicalFluidTopology.Position(EventPathWorld.DIM,x,y,z);}
    private static PhysicalFluidTopology.Port port(PhysicalFluidTopology.Position cell,PhysicalFluidTopology.Direction face,PhysicalFluidTopology.ConnectionRole role){return new PhysicalFluidTopology.Port(cell,face,PassiveNetwork.PhasePort.BULK,role);}
    /** A heat side's device from {@code in} to {@code out} (as {@code ExchangerCouplingTest.side}). */
    private static PhysicalFluidTopology.Device side(long id,PhysicalFluidTopology.Position in,PhysicalFluidTopology.Position out,PipeResistance.Geometry passage,HeatUnit heat) {
        var ports=List.of(port(in,WEST,PhysicalFluidTopology.ConnectionRole.INLET),port(out,EAST,PhysicalFluidTopology.ConnectionRole.OUTLET));
        return PhysicalFluidTopology.Device.builder(id,in,Kind.HEAT_SIDE,NORTH,passage,new FlowControl.Passive()).ports(ports).heat(heat).build();
    }
    private static WorldTopologyLedger.Edit placed(PhysicalFluidTopology.Device device){return new WorldTopologyLedger.Edit(device.id(),new WorldTopologyLedger.Registration(device,FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG),0));}
    /** Water at {@code temperature} K and {@code pressure} Pa: a generator's or a void's spec. */
    private static FluidDeviceSpec water(double temperature,double pressure){var w=FluidDeviceSpec.water(EventPathWorld.CATALOG);return w.withCharge(temperature,pressure,w.composition());}
    /** Device {@code id}'s registration queued again at revision + 1, as {@code FluidWorldAuthority.restate} queues it. */
    private static void restate(EventPathWorld world,long id) {
        var r=world.ledger.active().get(id);
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(r.device(),r.spec(),Math.addExact(r.revision(),1)))),world.ledger.nextIdentity(),null);
    }
    private static int index(PassiveNetwork graph,long side) {
        for(int i=0;i<graph.pipes().size();i++)if(graph.pipes().get(i).id()==PhysicalFluidTopology.sideIdentity(side))return i;
        throw new AssertionError("no passage of side "+side);
    }
    private static PassiveNetwork.Pipe passage(PassiveNetwork graph,long side){return graph.pipes().get(index(graph,side));}
    /** Side {@code side}'s mass flow in island {@code s}'s committed interval, kg/s. */
    private static double flow(IslandCoordinator.Snapshot s,long side){var r=s.lastResult().orElseThrow();return r.averageMassFlows()[index(r.graph(),side)];}
    private static double[] shares(FluidThermodynamics.State state) {
        double[] n=state.totals().clone();double total=0;for(double x:n)total+=x;for(int i=0;i<n.length;i++)n[i]/=total;return n;
    }
    /**
     * The island holding {@code side}, run until its line is steady: certified ({@code STEADY}: it commits no more intervals
     * until a view or a fence materialises it), or {@code count} intervals with flow through the side committed and the
     * side's flow moved by less than 1e-4 of itself over the last one.
     */
    private static long settle(EventPathWorld world,long side,int count) {
        long seen=-1;int intervals=0;double last=Double.NaN;boolean steady=false;
        for(int t=0;t<20_000&&!steady;t++) {
            world.tick();
            Long island=world.registry.owner(side);if(island==null)continue;
            var s=world.coordinator.observe(island);
            if(s.lastResult().isEmpty()||flow(s,side)<=0)continue;
            if(s.status().startsWith("STEADY")){steady=true;continue;}
            if(s.clock().committedTick()==seen)continue;
            seen=s.clock().committedTick();intervals++;double now=flow(s,side);
            steady=intervals>=count&&Math.abs(now-last)<1e-4*now;last=now;
        }
        assertTrue(steady,"the line settles: "+intervals+" intervals with flow");
        assertTrue(world.held.isEmpty(),"no hold while it settles: "+world.held);
        return world.registry.owner(side);
    }
    /** The island before the restate, as last seen before the event applied (on the world list), and the one after it. */
    private record Step(IslandCoordinator.Snapshot before,PassiveNetwork beforeOnWorld,IslandCoordinator.Snapshot after,PassiveNetwork afterOnWorld) {}
    /** Sets the walls' facts of {@code sides} to one deposit step, restates them, and ticks until the event has applied. */
    private static Step step(EventPathWorld world,long island,long... sides) {
        var facts=new HashMap<Long,WorldTopologyLedger.IntegrityFacts>();for(long s:sides)facts.put(s,new WorldTopologyLedger.IntegrityFacts(0,STEP,false));
        world.ledger.integrity(facts);
        for(long s:sides)restate(world,s);
        return applied(world,island,sides[0]);
    }
    /**
     * Ticks until {@code side} is no longer held by {@code island}. Before: {@code island} as last seen before that tick,
     * materialised to the online tick as a view reads it (a certified island's graph is its certificate's, which the fence
     * replays). After: the replacement as it was installed, read between the event and the tick's solves (the replacement's
     * first one-tick slice completes in that same tick).
     */
    private static Step applied(EventPathWorld world,long island,long side) {
        IslandCoordinator.Snapshot before=null;PassiveNetwork onWorld=null;
        IslandCoordinator.Snapshot[] after=new IslandCoordinator.Snapshot[1];PassiveNetwork[] afterOnWorld=new PassiveNetwork[1];
        var solves=world.beforeSolves;
        world.beforeSolves=()->{Long now=world.registry.owner(side);if(after[0]==null&&now!=null&&now!=island){after[0]=world.coordinator.observe(now);afterOnWorld[0]=world.worldGraph(after[0]);}solves.run();};
        try {
            for(int t=0;t<5_000&&Objects.equals(world.registry.owner(side),island);t++){before=world.coordinator.snapshot(island);onWorld=world.worldGraph(before);world.tick();}
        } finally {world.beforeSolves=solves;}
        assertNotNull(before);
        Long now=world.registry.owner(side);assertNotNull(now);assertNotEquals(island,(long)now,"the restate replaced the island");
        assertTrue(world.ledger.events().isEmpty(),"the restate applied");
        assertNotNull(after[0],"the replacement seen as installed");assertEquals((long)now,after[0].id());
        return new Step(before,onWorld,after[0],afterOnWorld[0]);
    }
    /** Every junction of the replacement holds what the same junction held before, to 1e-9 K and in the same shares: no nitrogen at 298.15 K. */
    private static void assertJunctionsCarried(Step step) {
        int junctions=0;
        for(var node:step.afterOnWorld().reservoirs()) {
            if(!node.junction())continue;junctions++;
            var old=step.beforeOnWorld().reservoirs().stream().filter(n->n.id()==node.id()).findFirst().orElseThrow();
            assertEquals(old.state().temperature(),node.state().temperature(),1e-9,"junction "+node.id()+" keeps its temperature");
            assertTrue(node.state().temperature()>300,"junction "+node.id()+" holds the hot line, not the 298.15 K placeholder: "+node.state().temperature());
            assertArrayEquals(shares(old.state()),shares(node.state()),1e-12,"junction "+node.id()+" keeps its composition");
        }
        assertTrue(junctions>0,"the line has junctions");
    }
    /** After 200 ticks more: no hold, the island keeps up, and the side carries a little less than before, within 1 %. */
    private static void assertRunsOn(EventPathWorld world,long side,double before) {
        for(int t=0;t<200;t++)world.tick();
        assertTrue(world.held.isEmpty(),"no hold after the step: "+world.held);
        var s=world.coordinator.snapshot(world.registry.owner(side));
        assertTrue(world.ledger.onlineTick()-s.clock().committedTick()<s.clock().cadenceTicks(),"the island keeps up: committed "+s.clock().committedTick()+" at "+world.ledger.onlineTick());
        double now=flow(s,side);
        System.out.printf(Locale.ROOT,"fouling step on side %d: %.6f -> %.6f kg/s (%.4f %%)%n",side,before,now,100*(now-before)/before);
        assertTrue(now<before,"the narrowed passage carries less: "+before+" -> "+now);
        assertEquals(before,now,.01*before,"within 1 %");
    }

    /**
     * Plan test 1: water at 85 °C from a 1.3 bar generator through an air cooler's process side, its fans off, into a 1 atm
     * void. One deposit step on the side's wall restates it: the replacement carries the line's junctions and its committed
     * interval, the side's passage 0.1 mm narrower and its films fouled, and the line runs on.
     */
    @Test void aDepositStepKeepsTheLinesContentsAndItsCommittedInterval() {
        var world=new EventPathWorld();
        var shape=com.wormzjl.icheme.science.equipment.EquipmentShape.unit(com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.AIR_COOLER,3,6,
                com.wormzjl.icheme.science.equipment.EquipmentShape.Heading.SOUTH,4);
        var definition=HeatSides.of(shape).getFirst();
        var unit=new HeatUnit(HeatSides.Unit.AIR_COOLER,HeatSides.Side.PROCESS,definition.area(),0).withControl(HeatUnit.Control.OFF.withShare(0));
        world.place(0,0,0,Kind.GENERATOR,EAST,water(358.15,130_000),.05);world.place(1,0,0,Kind.PIPE,EAST,.05);
        long cooler=world.ledger.nextIdentity();world.registry.submit(List.of(placed(side(cooler,at(2,0,0),at(4,0,0),definition.passage(),unit))),cooler+1,null);
        world.place(5,0,0,Kind.PIPE,EAST,.05);world.place(6,0,0,Kind.VOID,EAST,water(300,101_325),.05);
        long island=settle(world,cooler,10);
        double clean=passage(world.coordinator.observe(island).graph(),cooler).minimumDiameter();
        var step=step(world,island,cooler);
        double before=flow(step.before(),cooler);
        assertTrue(step.after().lastResult().isPresent(),"the committed interval is carried");
        var own=passage(step.after().graph(),cooler);
        assertEquals(clean-1e-4,own.minimumDiameter(),1e-12,"the passage is 0.1 mm narrower");
        assertEquals(HeatSides.AIR.fouled(STEP),((AirCooled)own.heat()).air(),"its films behind one deposit step");
        assertEquals(own.identity(),passage(step.after().lastResult().orElseThrow().graph(),cooler).identity(),"the carried interval holds the new passage");
        assertJunctionsCarried(step);
        assertRunsOn(world,cooler,before);
    }
    /**
     * Plan test 2: a fired heater's convection coil and radiant coil in series, partners of each other (as
     * {@code HeatSideTopologyTest.aHeatersConvectionCoilTakesTheRadiantCoilsFlueGas}), both stepped at once: both carry. The
     * radiant coil's law is unchanged and its bore narrows; the convection coil's conductance falls to area / (1/U + 5e-5).
     */
    @Test void aFiredHeatersCoilsKeepTheirLineThroughADepositStep() {
        var world=new EventPathWorld();
        var passage=HeatSides.heaterPassage(10,1);var outlet=.2;
        world.place(0,0,0,Kind.GENERATOR,EAST,water(323.15,1_000_000),.05);world.place(1,0,0,Kind.PIPE,EAST,.05);
        long convection=world.ledger.nextIdentity(),radiant=convection+1;
        var convectionUnit=new HeatUnit(HeatSides.Unit.FIRED_HEATER,HeatSides.Side.CONVECTION,200,radiant).withControl(new HeatUnit.Control(HeatUnit.Mode.FIRING,393.15,0,1));
        var radiantUnit=new HeatUnit(HeatSides.Unit.FIRED_HEATER,HeatSides.Side.RADIANT,200,convection).withControl(new HeatUnit.Control(HeatUnit.Mode.FIRING,393.15,0,1));
        world.registry.submit(List.of(placed(side(convection,at(2,0,0),at(4,0,0),passage,convectionUnit)),placed(side(radiant,at(6,0,0),at(8,0,0),passage,radiantUnit))),radiant+1,null);
        world.place(5,0,0,Kind.PIPE,EAST,outlet);world.place(9,0,0,Kind.PIPE,EAST,outlet);world.place(10,0,0,Kind.VOID,EAST,water(300,990_000),.05);
        long island=settle(world,radiant,10);
        assertEquals(island,(long)world.registry.owner(convection),"one line");
        var cleanGraph=world.coordinator.observe(island).graph();
        var cleanRadiant=passage(cleanGraph,radiant);var cleanConvection=(ConvectionCoil)passage(cleanGraph,convection).heat();
        var step=step(world,island,convection,radiant);
        double before=flow(step.before(),radiant);
        assertTrue(step.after().lastResult().isPresent(),"the committed interval is carried");
        var hot=passage(step.after().graph(),radiant);var warm=passage(step.after().graph(),convection);
        assertEquals(cleanRadiant.minimumDiameter()-1e-4,hot.minimumDiameter(),1e-12,"the radiant coil's passage is 0.1 mm narrower");
        assertEquals(cleanRadiant.heat().shape(),hot.heat().shape(),"the radiant coil's law holds no deposit");
        assertEquals(passage.diameter()-1e-4,warm.minimumDiameter(),1e-12,"the convection coil's passage is 0.1 mm narrower");
        double u=cleanConvection.conductance()/200;
        assertEquals(200/(1/u+STEP),((ConvectionCoil)warm.heat()).conductance(),1e-9,"the convection coil's conductance behind the deposit");
        var carried=step.after().lastResult().orElseThrow().graph();
        assertEquals(hot.identity(),passage(carried,radiant).identity());assertEquals(warm.identity(),passage(carried,convection).identity());
        assertJunctionsCarried(step);
        assertRunsOn(world,radiant,before);
    }
    /**
     * Plan test 3: the same air cooler line; an edit that sets the side's controller (another registration, not a restate)
     * still starts its line again with no committed interval (today's rule, kept: this batch's scope is the deposit step).
     */
    @Test void aHeatSidesNewControlStillStartsItsLineAgain() {
        var world=new EventPathWorld();
        var shape=com.wormzjl.icheme.science.equipment.EquipmentShape.unit(com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.AIR_COOLER,3,6,
                com.wormzjl.icheme.science.equipment.EquipmentShape.Heading.SOUTH,4);
        var definition=HeatSides.of(shape).getFirst();
        var unit=new HeatUnit(HeatSides.Unit.AIR_COOLER,HeatSides.Side.PROCESS,definition.area(),0).withControl(HeatUnit.Control.OFF.withShare(0));
        world.place(0,0,0,Kind.GENERATOR,EAST,water(358.15,130_000),.05);world.place(1,0,0,Kind.PIPE,EAST,.05);
        long cooler=world.ledger.nextIdentity();world.registry.submit(List.of(placed(side(cooler,at(2,0,0),at(4,0,0),definition.passage(),unit))),cooler+1,null);
        world.place(5,0,0,Kind.PIPE,EAST,.05);world.place(6,0,0,Kind.VOID,EAST,water(300,101_325),.05);
        long island=settle(world,cooler,10);
        var r=world.ledger.active().get(cooler);
        var controlled=side(cooler,at(2,0,0),at(4,0,0),definition.passage(),unit.withControl(new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE,338.15,0,1)));
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(cooler,new WorldTopologyLedger.Registration(controlled,r.spec(),r.revision()+1))),world.ledger.nextIdentity(),null);
        var step=applied(world,island,cooler);
        assertFalse(PassiveNetwork.sameLines(step.before().graph(),step.after().graph()),"a new controller is another line");
        assertTrue(step.after().lastResult().isEmpty(),"a side's new control starts its line again");
    }
    /** Plan test 4: the rule itself, on a compiled line through a heat side, clean and one step fouled. */
    @Test void aRestatedPipeIsTheSameLineOnlyAsTheSameFitting() {
        var stub=new PipeResistance.Geometry(1,.05,.000045,0);
        var unit=new HeatUnit(HeatSides.Unit.EXCHANGER,HeatSides.Side.TUBE,450,0);var tubes=HeatSides.tubePassage(.5,2);
        var devices=List.of(PhysicalFluidTopology.Device.builder(1,at(8,0,10),Kind.GENERATOR,EAST,stub,new FlowControl.Passive()).build(),
                PhysicalFluidTopology.Device.builder(20,at(9,0,10),Kind.PIPE,EAST,stub,new FlowControl.Passive()).build(),
                PhysicalFluidTopology.Device.builder(10,at(10,0,10),Kind.HEAT_SIDE,NORTH,tubes,new FlowControl.Passive())
                        .ports(List.of(port(at(10,0,10),WEST,PhysicalFluidTopology.ConnectionRole.INLET),port(at(0,2,0),EAST,PhysicalFluidTopology.ConnectionRole.OUTLET))).heat(unit).build(),
                PhysicalFluidTopology.Device.builder(30,at(1,2,0),Kind.PIPE,EAST,stub,new FlowControl.Passive()).build(),
                PhysicalFluidTopology.Device.builder(2,at(2,2,0),Kind.VOID,EAST,stub,new FlowControl.Passive()).build());
        var source=new PassiveNetwork.Reservoir(1,0,state(358.15,150_000),PassiveNetwork.NodeKind.GENERATOR);
        var states=Map.of(1L,source,2L,new PassiveNetwork.Reservoir(2,2,state(300,101_325),PassiveNetwork.NodeKind.VOID));
        var clean=PhysicalFluidTopology.compile(devices,states,Map.of(),source.state(),Set.of(),Map.of(),Set.of(),Map.of()).islands().getFirst().graph();
        var fouled=PhysicalFluidTopology.compile(devices,states,Map.of(),source.state(),Set.of(),Map.of(),Set.of(),Map.of(10L,1)).islands().getFirst().graph();
        long id=PhysicalFluidTopology.sideIdentity(10);
        assertEquals(PassiveNetwork.sameLines(clean,fouled),PassiveNetwork.sameLines(clean,fouled,Set.of()),"an empty set is the two-graph rule");
        assertEquals(PassiveNetwork.sameLines(clean,clean),PassiveNetwork.sameLines(clean,clean,Set.of()));
        assertFalse(PassiveNetwork.sameLines(clean,fouled),"a deposit step is another line by itself");
        assertTrue(PassiveNetwork.sameLines(clean,fouled,Set.of(id)),"restated, the narrowed and fouled passage is the same line");
        assertFalse(PassiveNetwork.sameLines(clean,fouled,Set.of(PhysicalFluidTopology.sideIdentity(11))),"another pipe's restate excuses nothing");
        var p=passage(fouled,10);var g=p.sections().getFirst();
        var longer=with(fouled,rebuilt(p,List.of(new PipeResistance.Geometry(g.length()+1,g.diameter(),g.roughness(),g.minorLoss(),g.channels())),p.heat()));
        assertFalse(PassiveNetwork.sameLines(clean,longer,Set.of(id)),"another length is another fitting");
        var otherLaw=with(fouled,rebuilt(p,p.sections(),new HeatUnit(HeatSides.Unit.AIR_COOLER,HeatSides.Side.PROCESS,450,0).heatSide()));
        assertFalse(PassiveNetwork.sameLines(clean,otherLaw,Set.of(id)),"another law is another fitting");
        assertTrue(PassiveNetwork.sameLines(clean,with(fouled,rebuilt(p,p.sections(),p.heat())),Set.of(id)),"the rebuilt pipe itself is the same fitting");
        // The swap: the restated pipe from the other graph, every other pipe and node as it was.
        assertSame(clean,PassiveNetwork.onPipes(clean,fouled,Set.of()));
        var swapped=PassiveNetwork.onPipes(clean,fouled,Set.of(id));
        for(int i=0;i<clean.pipes().size();i++)assertSame(clean.pipes().get(i).id()==id?fouled.pipes().get(i):clean.pipes().get(i),swapped.pipes().get(i));
        assertEquals(clean.reservoirs(),swapped.reservoirs());
        assertTrue(PassiveNetwork.sameLines(swapped,fouled),"the old graph on the new pipe is the same lines");
    }
    private static FluidThermodynamics.State state(double temperature,double pressure) {
        double[] n=new double[MODEL.componentCount()];n[n.length-1]=1;
        n[n.length-1]/=MODEL.flashTP(temperature,pressure,n,()->{}).volume();
        return MODEL.flashTP(temperature,pressure,n,()->{});
    }
    private static PassiveNetwork.Pipe rebuilt(PassiveNetwork.Pipe p,List<PipeResistance.Geometry> sections,HeatLaw heat) {
        return new PassiveNetwork.Pipe(p.id(),p.first(),p.second(),sections,p.control(),p.blockedDirections(),p.filter(),p.firstPort(),p.secondPort(),p.forbiddenDirections(),p.observationPoints(),p.actuatorArea(),heat,p.reactionHeat());
    }
    private static PassiveNetwork with(PassiveNetwork graph,PassiveNetwork.Pipe pipe) {
        var pipes=new ArrayList<>(graph.pipes());pipes.replaceAll(p->p.id()==pipe.id()?pipe:p);
        return new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());
    }
}
